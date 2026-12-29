package com.redstar.redefinencm

import android.app.Activity
import android.widget.SeekBar
import com.redstar.redefinencm.playback.Action
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vi0.s
import ji0.s as s948

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HostTransportTest {
    class Player : Activity() {
        val calls = mutableListOf<String>()
        var bar: SeekBar? = null
        var failAfterNext = false
        fun tb() { calls += if (s.a.d().isPaused) "play" else "pause" }
        fun c6() { calls += "previous" }
        fun o3() {
            calls += "next"
            if (failAfterNext) error("already sent")
        }
        fun hg(): SeekBar? = bar
        protected fun qb(value: SeekBar) {
            check(value === bar)
            calls += "seek:${value.progress}"
        }
    }

    class Incompatible : Activity() {
        fun tb() = true
        fun c6(arg: Boolean) = arg
        fun hg() = "not a seek bar"
        protected fun qb(value: SeekBar) = value.progress
        companion object { @JvmStatic fun o3() = Unit }
    }

    class Conflicting : Activity() {
        fun Jf(): SeekBar? = null
        fun Ff(): SeekBar? = null
        fun eb() = Unit
        fun ii() = Unit
        fun na() = Unit
    }

    // The renamed 9.6.48 accessors: lb/ei/Da/jb/Ff and the ji0 state singleton.
    class Renamed : Activity() {
        val calls = mutableListOf<String>()
        lateinit var bar: SeekBar
        fun lb() {
            val paused = s948.a.d().isPaused
            s948.a.d().isPaused = !paused
            calls += if (paused) "play" else "pause"
        }
        fun ei() { calls += "previous" }
        fun Da() { calls += "next" }
        fun Ff(): SeekBar = bar
        protected fun jb(value: SeekBar) {
            check(value === bar)
            calls += "seek:${value.progress}"
        }
    }

    class Song(val filterMusicId: Long, val duration: Int)

    open class Base950 : Activity() {
        val calls = mutableListOf<String>()
        var positionLabel = 0
        protected fun eb() {
            val player = rh0.s.a.d()
            calls += if (player.isPaused) "play" else "pause"
            player.isPaused = !player.isPaused
        }
        protected fun na() { calls += "next" }
        fun S9(value: Int) { positionLabel = value }
    }

    class Player950 : Base950() {
        lateinit var bar: SeekBar
        var currentMusic: Song? = Song(42, 95_000)
        fun Jf(): SeekBar = bar
        fun ii() { calls += "previous" }
        protected fun bb(value: SeekBar) { calls += "seek:${value.progress}" }
        fun tb() { calls += "wrong toggle" }
        fun Da() { calls += "wrong next" }
        fun c6() { calls += "wrong previous" }
    }

    private val owner = Robolectric.buildActivity(Player::class.java).setup()
    private val page = owner.get()
    private val transport = HostTransport(page)
    private val service = s.a.d()
    private val bar = SeekBar(page).apply { max = 65_000; page.bar = this }

    @After fun close() {
        service.isPaused = true
        service.durationMs = 65_000
        owner.pause().stop().destroy()
    }

    @Test fun toggleDirectionIsCheckedAgainAtSubmission() {
        service.isPaused = true
        assertEquals(setOf(Action.PLAY, Action.PREVIOUS, Action.NEXT, Action.SEEK), transport.supported())
        assertTrue(transport.submit(Action.PLAY, null))
        service.isPaused = false
        assertFalse(transport.submit(Action.PLAY, null))
        assertTrue(Action.PAUSE in transport.supported())
        assertTrue(transport.submit(Action.PAUSE, null))
        service.isPaused = true
        assertFalse(transport.submit(Action.PAUSE, null))
        assertEquals(listOf("play", "pause"), page.calls)
    }

    @Test fun directCallsAreNotReplayedAfterFailure() {
        assertTrue(transport.submit(Action.PREVIOUS, null))
        assertTrue(transport.submit(Action.NEXT, null))
        page.failAfterNext = true
        assertFalse(transport.submit(Action.NEXT, null))
        assertEquals(listOf("previous", "next", "next"), page.calls)
    }

    @Test fun seekUsesLiveBarAndExactMilliseconds() {
        assertTrue(transport.submit(Action.SEEK, 12_345L))
        page.bar = SeekBar(page).apply { max = 65_000 }
        assertTrue(transport.submit(Action.SEEK, 65_000L))
        assertTrue(transport.submit(Action.SEEK, 0L))
        assertEquals(12_345, bar.progress)
        assertEquals(listOf("seek:12345", "seek:65000", "seek:0"), page.calls)
    }

    @Test fun invalidTargetsAndUnavailableControlsDoNotChangeProgress() {
        bar.progress = 123
        for (action in Action.entries - Action.SEEK) assertFalse(transport.submit(action, 0L))
        for (target in listOf(null, -1L, 65_001L, Long.MAX_VALUE)) assertFalse(transport.submit(Action.SEEK, target))
        fun unavailable() {
            assertFalse(Action.SEEK in transport.supported())
            assertFalse(transport.submit(Action.SEEK, 22L))
        }
        service.durationMs = 70_000
        unavailable()
        service.durationMs = bar.max
        bar.isEnabled = false
        unavailable()
        bar.isEnabled = true
        page.bar = null
        unavailable()
        assertEquals(123, bar.progress)
        assertTrue(page.calls.isEmpty())
    }

    @Test fun unrelatedSignaturesFailClosed() {
        val other = Robolectric.buildActivity(Incompatible::class.java).setup()
        try {
            val incompatible = HostTransport(other.get())
            assertTrue(incompatible.supported().isEmpty())
            for (action in Action.entries) assertFalse(incompatible.submit(action, if (action == Action.SEEK) 0L else null))
        } finally {
            other.pause().stop().destroy()
        }
    }

    @Test fun ambiguousBarSignaturesDoNotPermitGuessingACommandFamily() {
        val other = Robolectric.buildActivity(Conflicting::class.java).setup()
        try {
            assertTrue(HostTransport(other.get()).supported(42).isEmpty())
        } finally { other.pause().stop().destroy() }
    }

    @Test fun renamedMembersStillDrivePlaybackControls() {
        service.isPaused = false // Both providers exist in tests. Only the matching one may win.
        s948.a.d().isPaused = true
        val other = Robolectric.buildActivity(Renamed::class.java).setup()
        val renamed = other.get()
        renamed.bar = SeekBar(renamed).apply { max = 65_000 }
        val transport = HostTransport(renamed)
        try {
            assertEquals(setOf(Action.PLAY, Action.PREVIOUS, Action.NEXT, Action.SEEK), transport.supported())
            assertTrue(transport.submit(Action.PLAY, null))
            assertTrue(transport.submit(Action.PAUSE, null))
            assertTrue(transport.submit(Action.PREVIOUS, null))
            assertTrue(transport.submit(Action.NEXT, null))
            renamed.bar.progress = 12_345
            assertTrue(transport.submit(Action.SEEK, 12_345L))
            assertEquals(listOf("play", "pause", "previous", "next", "seek:12345"), renamed.calls)
            assertEquals(12_345, renamed.bar.progress)
        } finally {
            s948.a.d().isPaused = true
            s948.a.d().durationMs = 65_000
            other.pause().stop().destroy()
        }
    }

    @Test fun currentPlayerUsesOneCommandFamilyAndRechecksPageDurationBeforeSeeking() {
        val other = Robolectric.buildActivity(Player950::class.java).setup()
        val player = other.get()
        player.bar = SeekBar(player).apply { max = 95_000 }
        val transport = HostTransport(player)
        try {
            assertEquals(setOf(Action.PLAY, Action.NEXT, Action.PREVIOUS, Action.SEEK), transport.supported(42))
            assertTrue(transport.submit(Action.PLAY, null))
            assertFalse(transport.submit(Action.PLAY, null))
            assertTrue(transport.submit(Action.PAUSE, null))
            assertTrue(transport.submit(Action.NEXT, null))
            assertTrue(transport.submit(Action.PREVIOUS, null))
            assertTrue(transport.submit(Action.SEEK, 23_001L, 42))
            transport.restoreProgress(42, 30_012L)
            assertEquals(30_012, player.positionLabel)
            assertFalse(transport.submit(Action.SEEK, 1L))
            for (stale in listOf(null, Song(43, 95_000), Song(42, 60_000))) {
                player.currentMusic = stale
                assertFalse(Action.SEEK in transport.supported(42))
                assertFalse(transport.submit(Action.SEEK, 8_000L, 42))
                transport.restoreProgress(42, 8_000L)
            }
            assertEquals(30_012, player.bar.progress)
            assertEquals(listOf("play", "pause", "next", "previous", "seek:23001"), player.calls)
        } finally {
            rh0.s.a.d().isPaused = true
            other.pause().stop().destroy()
        }
    }
}
