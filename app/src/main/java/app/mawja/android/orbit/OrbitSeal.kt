/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.orbit

import app.mawja.android.sync.crypto.SyncBytes
import app.mawja.android.sync.crypto.SyncCrypto
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** One sealed Orbit message as it is stored: the clear header, the nonce, ciphertext and tag. */
data class OrbitEnvelope(
    val from: String,
    val to: String,
    val slot: String,
    val seq: Long,
    val nonce: String,
    val cipher: String,
    val mac: String,
)

/**
 * Seals Orbit messages between two paired devices: AES-256-GCM with the header as associated data,
 * then an HMAC-SHA256 over header, nonce and ciphertext (checked first, in constant time). Both
 * keys come from the pairing key by HKDF, so the pairing key itself never touches a message.
 */
class OrbitSeal(
    pairKey: ByteArray,
) {
    init {
        require(pairKey.size == OrbitCrypto.PAIR_KEY_LEN) { "pair key must be 32 bytes" }
    }

    private val encKey = SyncCrypto.hkdf(pairKey, SALT, INFO_ENC)
    private val macKey = SyncCrypto.hkdf(pairKey, SALT, INFO_MAC)

    fun seal(
        from: String,
        to: String,
        slot: String,
        seq: Long,
        plaintext: ByteArray,
    ): OrbitEnvelope {
        val header = header(from, to, slot, seq)
        val nonce = SyncCrypto.randomNonce()
        val cipher = SyncCrypto.seal(encKey, nonce, plaintext, header)
        val mac = mac(header, nonce, cipher)
        return OrbitEnvelope(from, to, slot, seq, SyncBytes.b64urlEncode(nonce), SyncBytes.b64urlEncode(cipher), SyncBytes.b64urlEncode(mac))
    }

    /** The plaintext, or null when the envelope was altered, sealed with another key, or malformed. */
    fun open(envelope: OrbitEnvelope): ByteArray? {
        val header = header(envelope.from, envelope.to, envelope.slot, envelope.seq)
        val nonce = runCatching { SyncBytes.b64urlDecode(envelope.nonce) }.getOrNull() ?: return null
        val cipher = runCatching { SyncBytes.b64urlDecode(envelope.cipher) }.getOrNull() ?: return null
        val tag = runCatching { SyncBytes.b64urlDecode(envelope.mac) }.getOrNull() ?: return null
        if (nonce.size != SyncCrypto.NONCE_LEN || cipher.size < SyncCrypto.TAG_LEN) return null
        if (!MessageDigest.isEqual(mac(header, nonce, cipher), tag)) return null
        return runCatching { SyncCrypto.open(encKey, nonce, cipher, header) }.getOrNull()
    }

    private fun mac(
        header: ByteArray,
        nonce: ByteArray,
        cipher: ByteArray,
    ): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(macKey, "HmacSHA256"))
        mac.update(header)
        mac.update(0.toByte())
        mac.update(nonce)
        mac.update(cipher)
        return mac.doFinal()
    }

    companion object {
        private val SALT = "mawja-orbit/1 seal".toByteArray(Charsets.US_ASCII)
        private val INFO_ENC = "mawja-orbit/1 enc".toByteArray(Charsets.US_ASCII)
        private val INFO_MAC = "mawja-orbit/1 mac".toByteArray(Charsets.US_ASCII)

        fun header(
            from: String,
            to: String,
            slot: String,
            seq: Long,
        ): ByteArray = "mawja-orbit/1|$from|$to|$slot|$seq".toByteArray(Charsets.UTF_8)
    }
}
