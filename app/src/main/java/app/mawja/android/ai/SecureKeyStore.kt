/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ai

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Seals a small secret (the member's own Gemini key) with an AES-256-GCM key that lives in the
 * Android Keystore and never leaves it. The sealed text ("iv:ciphertext", Base64) is what goes into
 * app-private preferences, so a copied preferences file or a backup holds nothing readable.
 * Platform API only (API 23+), no extra dependency. Every call fails soft to null.
 */
internal object SecureKeyStore {
    private const val PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "mawja_cloud_ai_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER)
        store.load(null)
        val existing = store.getKey(ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec
                .Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build(),
        )
        return generator.generateKey()
    }

    fun seal(plain: String): String? =
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val sealed = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + SEPARATOR + Base64.encodeToString(sealed, Base64.NO_WRAP)
        } catch (e: Exception) {
            null
        }

    fun open(sealed: String): String? =
        try {
            val at = sealed.indexOf(SEPARATOR)
            if (at <= 0) {
                null
            } else {
                val iv = Base64.decode(sealed.substring(0, at), Base64.NO_WRAP)
                val body = Base64.decode(sealed.substring(at + 1), Base64.NO_WRAP)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
                String(cipher.doFinal(body), Charsets.UTF_8)
            }
        } catch (e: Exception) {
            null
        }

    private const val SEPARATOR = ':'
}
