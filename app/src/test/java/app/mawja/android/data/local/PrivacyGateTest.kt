package app.mawja.android.data.local

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PrivacyGateTest {
    private fun gate(
        deepMawja: Boolean,
        historyPaused: Boolean = false,
        scrobbleDuringDeepMawja: Boolean = false,
    ) = PrivacyGate(
        deepMawjaActive = { deepMawja },
        watchHistoryPaused = { historyPaused },
        scrobbleDuringDeepMawja = { scrobbleDuringDeepMawja },
    )

    @Test
    fun `scrobbling runs while Deep Flow is off`() =
        runTest {
            assertThat(gate(deepMawja = false).allowsScrobbling()).isTrue()
        }

    @Test
    fun `Deep Flow stops scrobbling by default`() =
        runTest {
            assertThat(gate(deepMawja = true).allowsScrobbling()).isFalse()
        }

    @Test
    fun `Deep Flow scrobbles when the user chose to`() =
        runTest {
            assertThat(gate(deepMawja = true, scrobbleDuringDeepMawja = true).allowsScrobbling()).isTrue()
        }

    @Test
    fun `the gate reports both settings as they are`() =
        runTest {
            val gate = gate(deepMawja = true, historyPaused = true)

            assertThat(gate.isDeepMawjaActive()).isTrue()
            assertThat(gate.isWatchHistoryPaused()).isTrue()
        }
}
