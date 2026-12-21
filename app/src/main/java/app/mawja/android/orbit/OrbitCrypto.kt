/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.orbit

import app.mawja.android.sync.crypto.SyncBytes
import app.mawja.android.sync.crypto.SyncCrypto
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** What an Orbit QR code carries: the pairing offer to answer and the 6-digit code shown beside it. */
data class OrbitQrOffer(
    val offerId: String,
    val code: String,
)

/**
 * Orbit pairing cryptography (plain JCE, so it runs in JVM tests). Two devices on the same Mawja
 * account agree on a key with ECDH P-256; the 6-digit code, which travels only through the QR code
 * or the screen, salts the key derivation and both sides prove they hold it with HMAC tags, so a
 * swapped public key in the account's storage makes the pairing fail instead of silently succeed.
 */
object OrbitCrypto {
    const val QR_PREFIX = "MAWJA-ORBIT/1"
    const val CODE_DIGITS = 6
    const val PAIR_KEY_LEN = 32
    private const val OFFER_ID_BYTES = 12

    const val ROLE_OFFER = "offer"
    const val ROLE_ANSWER = "answer"

    private val SALT_LABEL = "mawja-orbit/1 salt".toByteArray(Charsets.US_ASCII)
    private val INFO_PAIR = "mawja-orbit/1 pair".toByteArray(Charsets.US_ASCII)
    private val INFO_CONFIRM = "mawja-orbit/1 confirm".toByteArray(Charsets.US_ASCII)

    private val random = SecureRandom()
    private val offerIdPattern = Regex("^[A-Za-z0-9_-]{16}$")
    private val codePattern = Regex("^[0-9]{6}$")

    fun newKeyPair(): KeyPair =
        KeyPairGenerator
            .getInstance("EC")
            .apply { initialize(ECGenParameterSpec("secp256r1"), random) }
            .generateKeyPair()

    /** The public key as X.509 SubjectPublicKeyInfo bytes, base64url. */
    fun encodePublicKey(key: PublicKey): String = SyncBytes.b64urlEncode(key.encoded)

    /** Parses a peer's public key; null when it is not a P-256 key. */
    fun decodePublicKey(encoded: String): PublicKey? =
        runCatching {
            val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(SyncBytes.b64urlDecode(encoded)))
            (key as? ECPublicKey)?.takeIf { it.params.curve.field.fieldSize == 256 }
        }.getOrNull()

    /** The raw ECDH shared secret; null when the peer key is malformed. */
    fun sharedSecret(
        own: PrivateKey,
        peerPublic: String,
    ): ByteArray? {
        val peer = decodePublicKey(peerPublic) ?: return null
        return runCatching {
            KeyAgreement.getInstance("ECDH").run {
                init(own)
                doPhase(peer, true)
                generateSecret()
            }
        }.getOrNull()
    }

    /** A uniformly random 6-digit code. */
    fun newCode(): String = random.nextInt(1_000_000).toString().padStart(CODE_DIGITS, '0')

    fun newOfferId(): String = SyncBytes.b64urlEncode(SyncCrypto.randomBytes(OFFER_ID_BYTES))

    fun isValidCode(code: String?): Boolean = code != null && codePattern.matches(code)

    fun isValidOfferId(id: String?): Boolean = id != null && offerIdPattern.matches(id)

    /** Keeps only the digits of a typed code ("123 456" -> "123456"). */
    fun normalizeCode(typed: String): String = typed.filter { it in '0'..'9' }

    fun qrPayload(offer: OrbitQrOffer): String = "$QR_PREFIX;o=${offer.offerId};c=${offer.code}"

    /** Reads `MAWJA-ORBIT/1;o=<offerId>;c=<code>`; null for anything else. */
    fun parseQr(text: String?): OrbitQrOffer? {
        val parts = text?.trim()?.split(';') ?: return null
        if (parts.size != 3 || parts[0] != QR_PREFIX) return null
        val fields = parts.drop(1).associate { it.substringBefore('=', "") to it.substringAfter('=', "") }
        val offerId = fields["o"]
        val code = fields["c"]
        if (!isValidOfferId(offerId) || !isValidCode(code)) return null
        return OrbitQrOffer(offerId!!, code!!)
    }

    /** Both derived keys of a pairing: [pairKey] seals messages, [confirmKey] signs the handshake. */
    class PairKeys(
        val pairKey: ByteArray,
        val confirmKey: ByteArray,
    )

    /**
     * Derives the pairing keys from the ECDH secret. The salt binds the offer id and the code; the
     * info binds both public keys in offer-then-answer order, so either side computes the same keys.
     */
    fun deriveKeys(
        shared: ByteArray,
        offerId: String,
        code: String,
        offerPublic: String,
        answerPublic: String,
    ): PairKeys {
        val salt = sha256(SALT_LABEL, offerId.toByteArray(Charsets.UTF_8), byteArrayOf(0), code.toByteArray(Charsets.UTF_8))
        val transcript = transcript(offerId, offerPublic, answerPublic)
        val prk = SyncCrypto.hkdfExtract(salt, shared)
        val pair = SyncCrypto.hkdfExpand(prk, INFO_PAIR + transcript, PAIR_KEY_LEN)
        val confirm = SyncCrypto.hkdfExpand(prk, INFO_CONFIRM + transcript, PAIR_KEY_LEN)
        prk.fill(0)
        return PairKeys(pair, confirm)
    }

    /** The handshake tag [role] sends: HMAC over the role, the offer id and both public keys. */
    fun confirmTag(
        confirmKey: ByteArray,
        role: String,
        offerId: String,
        offerPublic: String,
        answerPublic: String,
    ): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(confirmKey, "HmacSHA256"))
        mac.update(role.toByteArray(Charsets.US_ASCII))
        mac.update(0.toByte())
        mac.update(transcript(offerId, offerPublic, answerPublic))
        return SyncBytes.b64urlEncode(mac.doFinal())
    }

    fun verifyConfirm(
        confirmKey: ByteArray,
        role: String,
        offerId: String,
        offerPublic: String,
        answerPublic: String,
        tag: String?,
    ): Boolean {
        if (tag.isNullOrEmpty()) return false
        val expected = confirmTag(confirmKey, role, offerId, offerPublic, answerPublic)
        return MessageDigest.isEqual(expected.toByteArray(Charsets.US_ASCII), tag.toByteArray(Charsets.US_ASCII))
    }

    private fun transcript(
        offerId: String,
        offerPublic: String,
        answerPublic: String,
    ): ByteArray = "$offerId|$offerPublic|$answerPublic".toByteArray(Charsets.UTF_8)

    private fun sha256(vararg parts: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        parts.forEach { digest.update(it) }
        return digest.digest()
    }
}
