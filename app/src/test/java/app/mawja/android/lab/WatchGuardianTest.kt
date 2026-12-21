package app.mawja.android.lab

import app.mawja.android.lab.WatchGuardian.Event
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WatchGuardianTest {
    @Test
    fun `nudges after an autoplay streak, then respects the cooldown`() {
        val g = WatchGuardian(autoplayStreak = 3, cooldownMs = 1000)
        assertThat(g.onEvent(Event.Started(0, false))).isFalse()
        assertThat(g.onEvent(Event.Started(10, true))).isFalse()
        assertThat(g.onEvent(Event.Started(20, true))).isFalse()
        assertThat(g.onEvent(Event.Started(30, true))).isTrue()
        repeat(3) { assertThat(g.onEvent(Event.Started(40L + it, true))).isFalse() }
    }

    @Test
    fun `choosing a video resets the streak`() {
        val g = WatchGuardian(autoplayStreak = 2)
        g.onEvent(Event.Started(0, true))
        g.onEvent(Event.UserChose(5))
        assertThat(g.onEvent(Event.Started(10, true))).isFalse()
    }

    @Test
    fun `a long session triggers once and a real pause resets it`() {
        val g = WatchGuardian(sessionMs = 100, cooldownMs = 10_000)
        g.onEvent(Event.Started(0, false))
        assertThat(g.onEvent(Event.Started(150, false))).isTrue()
        g.onEvent(Event.Paused(200, 20 * 60_000L))
        assertThat(g.onEvent(Event.Started(300, false))).isFalse()
    }

    @Test
    fun `a long quick run of shorts swipes suggests a break`() {
        val g = WatchGuardian(swipeRun = 5, swipeWindowMs = 1000, cooldownMs = 10_000, sessionMs = 1_000_000)
        repeat(4) { assertThat(g.onEvent(Event.ShortSwiped(it * 10L))).isFalse() }
        assertThat(g.onEvent(Event.ShortSwiped(50))).isTrue()
        // The run starts over after a nudge, and the cooldown holds.
        repeat(5) { assertThat(g.onEvent(Event.ShortSwiped(60L + it))).isFalse() }
    }

    @Test
    fun `slow swipes outside the window do not add up`() {
        val g = WatchGuardian(swipeRun = 3, swipeWindowMs = 100, sessionMs = 1_000_000)
        assertThat(g.onEvent(Event.ShortSwiped(0))).isFalse()
        assertThat(g.onEvent(Event.ShortSwiped(200))).isFalse()
        assertThat(g.onEvent(Event.ShortSwiped(400))).isFalse()
        assertThat(g.onEvent(Event.ShortSwiped(600))).isFalse()
    }

    @Test
    fun `choosing a video clears the swipe run`() {
        val g = WatchGuardian(swipeRun = 3, swipeWindowMs = 10_000, sessionMs = 1_000_000)
        g.onEvent(Event.ShortSwiped(0))
        g.onEvent(Event.ShortSwiped(10))
        g.onEvent(Event.UserChose(20))
        assertThat(g.onEvent(Event.ShortSwiped(30))).isFalse()
    }
}
