/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.orbit

import app.mawja.android.sync.crypto.SyncBytes
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OrbitSealTest {
    private val key = ByteArray(32) { it.toByte() }
    private val seal = OrbitSeal(key)

    @Test
    fun sealedMessageOpensWithTheSameKey() {
        val env = seal.seal("dev-a", "dev-b", OrbitSlots.HANDOFF, 7L, "hello مدار".toByteArray())
        assertThat(String(OrbitSeal(key.copyOf()).open(env)!!)).isEqualTo("hello مدار")
        assertThat(env.cipher).doesNotContain("hello")
    }

    @Test
    fun everyHeaderFieldIsBound() {
        val env = seal.seal("dev-a", "dev-b", OrbitSlots.REMOTE, 7L, byteArrayOf(1, 2, 3))
        assertThat(seal.open(env.copy(from = "dev-x"))).isNull()
        assertThat(seal.open(env.copy(to = "dev-x"))).isNull()
        assertThat(seal.open(env.copy(slot = OrbitSlots.DOWNLOAD))).isNull()
        assertThat(seal.open(env.copy(seq = 8L))).isNull()
    }

    @Test
    fun tamperedOrForeignMessagesDoNotOpen() {
        val env = seal.seal("a", "b", OrbitSlots.CLIP, 1L, byteArrayOf(9, 9, 9, 9))
        val bytes = SyncBytes.b64urlDecode(env.cipher)
        bytes[0] = (bytes[0].toInt() xor 1).toByte()
        assertThat(seal.open(env.copy(cipher = SyncBytes.b64urlEncode(bytes)))).isNull()
        assertThat(seal.open(env.copy(mac = env.mac.reversed()))).isNull()
        assertThat(seal.open(env.copy(nonce = "AAAA"))).isNull()
        assertThat(seal.open(env.copy(cipher = "!!"))).isNull()
        assertThat(OrbitSeal(ByteArray(32)).open(env)).isNull()
    }

    @Test
    fun noncesAreFreshPerMessage() {
        val one = seal.seal("a", "b", OrbitSlots.CLIP, 1L, byteArrayOf(1))
        val two = seal.seal("a", "b", OrbitSlots.CLIP, 1L, byteArrayOf(1))
        assertThat(one.nonce).isNotEqualTo(two.nonce)
        assertThat(one.cipher).isNotEqualTo(two.cipher)
    }
}
