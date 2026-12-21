/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.orbit

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OrbitCryptoTest {
    @Test
    fun qrPayloadRoundTrips() {
        val offer = OrbitQrOffer(OrbitCrypto.newOfferId(), OrbitCrypto.newCode())
        val text = OrbitCrypto.qrPayload(offer)
        assertThat(text).startsWith("MAWJA-ORBIT/1;o=")
        assertThat(OrbitCrypto.parseQr(text)).isEqualTo(offer)
        assertThat(OrbitCrypto.parseQr("  $text\n")).isEqualTo(offer)
    }

    @Test
    fun foreignOrBrokenQrIsRejected() {
        val id = OrbitCrypto.newOfferId()
        assertThat(OrbitCrypto.parseQr(null)).isNull()
        assertThat(OrbitCrypto.parseQr("https://example.com")).isNull()
        assertThat(OrbitCrypto.parseQr("MAWJA-ORBIT/2;o=$id;c=123456")).isNull()
        assertThat(OrbitCrypto.parseQr("MAWJA-ORBIT/1;o=$id;c=12345")).isNull()
        assertThat(OrbitCrypto.parseQr("MAWJA-ORBIT/1;o=short;c=123456")).isNull()
        assertThat(OrbitCrypto.parseQr("MAWJA-ORBIT/1;o=$id;c=123456;x=1")).isNull()
        assertThat(OrbitCrypto.parseQr("MAWJA-ORBIT/1;c=123456;o=$id")).isEqualTo(OrbitQrOffer(id, "123456"))
    }

    @Test
    fun codesAreSixDigitsAndIdsAreSixteenChars() {
        repeat(200) {
            assertThat(OrbitCrypto.isValidCode(OrbitCrypto.newCode())).isTrue()
            assertThat(OrbitCrypto.isValidOfferId(OrbitCrypto.newOfferId())).isTrue()
        }
        assertThat(OrbitCrypto.normalizeCode(" 123 4-56 ")).isEqualTo("123456")
        assertThat(OrbitCrypto.isValidCode("12a456")).isFalse()
    }

    @Test
    fun bothSidesDeriveTheSameKeysAndTagsVerify() {
        val offerer = OrbitCrypto.newKeyPair()
        val answerer = OrbitCrypto.newKeyPair()
        val pubA = OrbitCrypto.encodePublicKey(offerer.public)
        val pubB = OrbitCrypto.encodePublicKey(answerer.public)
        val offerId = OrbitCrypto.newOfferId()
        val code = "042917"

        val sharedA = OrbitCrypto.sharedSecret(offerer.private, pubB)!!
        val sharedB = OrbitCrypto.sharedSecret(answerer.private, pubA)!!
        assertThat(sharedA).isEqualTo(sharedB)

        val keysA = OrbitCrypto.deriveKeys(sharedA, offerId, code, pubA, pubB)
        val keysB = OrbitCrypto.deriveKeys(sharedB, offerId, code, pubA, pubB)
        assertThat(keysA.pairKey).isEqualTo(keysB.pairKey)
        assertThat(keysA.pairKey).hasLength(32)
        assertThat(keysA.pairKey).isNotEqualTo(keysA.confirmKey)

        val tagB = OrbitCrypto.confirmTag(keysB.confirmKey, OrbitCrypto.ROLE_ANSWER, offerId, pubA, pubB)
        assertThat(OrbitCrypto.verifyConfirm(keysA.confirmKey, OrbitCrypto.ROLE_ANSWER, offerId, pubA, pubB, tagB)).isTrue()
        // A tag is bound to its role: the answer's tag cannot be replayed as the offer's.
        assertThat(OrbitCrypto.verifyConfirm(keysA.confirmKey, OrbitCrypto.ROLE_OFFER, offerId, pubA, pubB, tagB)).isFalse()
        assertThat(OrbitCrypto.verifyConfirm(keysA.confirmKey, OrbitCrypto.ROLE_ANSWER, offerId, pubA, pubB, null)).isFalse()
    }

    @Test
    fun wrongCodeOrSwappedKeyBreaksTheConfirmation() {
        val offerer = OrbitCrypto.newKeyPair()
        val answerer = OrbitCrypto.newKeyPair()
        val intruder = OrbitCrypto.newKeyPair()
        val pubA = OrbitCrypto.encodePublicKey(offerer.public)
        val pubB = OrbitCrypto.encodePublicKey(answerer.public)
        val pubM = OrbitCrypto.encodePublicKey(intruder.public)
        val offerId = OrbitCrypto.newOfferId()

        val shared = OrbitCrypto.sharedSecret(answerer.private, pubA)!!
        val answer = OrbitCrypto.deriveKeys(shared, offerId, "111111", pubA, pubB)
        val tag = OrbitCrypto.confirmTag(answer.confirmKey, OrbitCrypto.ROLE_ANSWER, offerId, pubA, pubB)

        val wrongCode = OrbitCrypto.deriveKeys(OrbitCrypto.sharedSecret(offerer.private, pubB)!!, offerId, "111112", pubA, pubB)
        assertThat(OrbitCrypto.verifyConfirm(wrongCode.confirmKey, OrbitCrypto.ROLE_ANSWER, offerId, pubA, pubB, tag)).isFalse()

        // The offerer computing with an intruder's key in place of the answerer's gets different keys.
        val swapped = OrbitCrypto.deriveKeys(OrbitCrypto.sharedSecret(offerer.private, pubM)!!, offerId, "111111", pubA, pubM)
        assertThat(OrbitCrypto.verifyConfirm(swapped.confirmKey, OrbitCrypto.ROLE_ANSWER, offerId, pubA, pubM, tag)).isFalse()
    }

    @Test
    fun malformedPeerKeyIsRejected() {
        val own = OrbitCrypto.newKeyPair()
        assertThat(OrbitCrypto.decodePublicKey("not-a-key")).isNull()
        assertThat(OrbitCrypto.sharedSecret(own.private, "AAAA")).isNull()
        assertThat(OrbitCrypto.decodePublicKey(OrbitCrypto.encodePublicKey(own.public))).isNotNull()
    }
}
