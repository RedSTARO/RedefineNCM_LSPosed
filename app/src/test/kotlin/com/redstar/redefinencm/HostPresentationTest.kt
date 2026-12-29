package com.redstar.redefinencm

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Looper
import android.os.SystemClock
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ViewFlipper
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HostPresentationTest {
    class Song(val filterMusicId: Long = 52, val duration: Int = 230_015) {
        val musicName = "Track"
        val singerName = "Singer"
        val albumCoverUrl = "album-$filterMusicId"
        val localAlbumCoverUrl = ""
    }

    object Service {
        var song: Song? = null
        @JvmStatic fun getPlayingMusicInfo() = song
        @JvmStatic fun getPlayingMusicInfoFilterId() = song?.filterMusicId ?: 0L
    }

    fun interface Tick { fun a(position: Int, duration: Int, playing: Boolean) }
    class Timer {
        val listeners = arrayListOf<Tick>()
        fun c(tick: Tick) { listeners.add(tick) }
        fun b(tick: Tick) { listeners.remove(tick) }
        fun fire(ms: Int) = listeners.forEach { it.a(ms, 230_015, true) }
    }

    object Client {
        var song: Song? = null
        var currentTime = 0
        var isPlaying = false
        var timer = Timer()
        @JvmStatic fun q7() = this
        fun h6() = song
        fun w() = timer
    }

    // A later build renames the client utility and its accessors; the same shapes must resolve.
    object RenamedClient {
        var song: Song? = null
        var at = 0
        var playing = false
        val timer = Timer948()
        @JvmStatic fun q7() = this
        fun j6() = song
        fun getCurrentTime() = at
        fun isPlaying() = playing
        fun y() = timer
    }

    class Timer948 {
        val listeners = mutableListOf<Tick>()
        fun c(listener: Tick) { listeners.add(listener) }
        fun a(listener: Tick) { listeners.remove(listener) }
    }

    class Timer950 {
        val listeners = mutableListOf<Tick>()
        fun f(listener: Tick) { listeners.add(listener) }
        fun e(listener: Tick) { listeners.remove(listener) }
        fun b() = false
        fun c(position: Int) = position
    }

    object Client950 {
        val timer = Timer950()
        @JvmStatic fun r7() = this
        fun i6() = Song()
        fun getCurrentTime() = 14_553
        fun isPlaying() = true
        fun x() = timer
    }

    class LyricClock {
        @Suppress("ClassName") // The native listener is j$a.
        interface a {
            fun onLrcTimerUpdate(position: Int, id: Long)
            fun onLrcTimerUpdate(position: Int, id: Long, sampledAt: Long)
        }

        val listeners = linkedMapOf<a, Long>()
        fun d() = 1.25f
        fun b(id: Long, listener: a) { listeners[listener] = id }
        fun h(listener: a) { listeners.remove(listener) }

        companion object {
            val clock = LyricClock()
            @JvmStatic fun c() = clock
        }
    }

    class Hierarchy(var actualImageDrawable: Drawable? = null)
    class Disc(activity: Activity) : ImageView(activity) { val hierarchy = Hierarchy() }
    class Player : Activity() {
        val disc by lazy { Disc(this) }
        val flipper by lazy { ViewFlipper(this).apply { addView(FrameLayout(context).apply { addView(disc) }) } }
        var reads = 0
        fun D4(): ViewFlipper { reads++; return flipper }
    }

    class RenamedPlayer : Activity() {
        val disc by lazy { Disc(this) }
        val flipper by lazy { ViewFlipper(this).apply { addView(FrameLayout(context).apply { addView(disc) }) } }
        fun h4(): ViewFlipper = flipper
    }

    private lateinit var player: Player
    private lateinit var reader: HostPresentation

    @Before fun setup() {
        Service.song = Song()
        Client.song = Song()
        Client.timer = Timer()
        Client.currentTime = 32_107
        Client.isPlaying = true
        LyricClock.clock.listeners.clear()
        player = Robolectric.buildActivity(Player::class.java).setup().get()
        reader = HostPresentation(player, Service::class.java, Client::class.java, LyricClock::class.java)
    }

    @Test fun readsExactHostMillisecondsWithoutProjectingTimeOrTouchingArtworkOnTicks() {
        assertEquals(HostPresentation.Sample(52, 32_107, 230_015, true, null, "Track", "Singer"), reader.read())
        Client.currentTime = 15_002
        repeat(3) { assertEquals(15_002L, reader.positionMs(52)) }
        assertEquals(1, player.reads)
        Client.isPlaying = false
        assertEquals(false, reader.read()?.playing)
        Client.currentTime = -1
        assertNull(reader.positionMs(52))
        Client.currentTime = 240_000
        assertNull(reader.read()?.positionMs)
    }

    @Test fun staleUiCannotSupplyPositionOrPlayStateAndServiceIsMandatory() {
        Service.song = Song(71)
        assertNull(reader.positionMs(52))
        assertNull(reader.positionMs(71))
        val sample = checkNotNull(reader.read())
        assertEquals(71L, sample.songId)
        assertNull(sample.playing)
        assertNull(sample.positionMs)
        Service.song = null
        assertNull(reader.read())
        assertNull(HostPresentation(player, null, null).read())
        assertNull(HostPresentation(player, null, null).observePosition { _, _ -> fail() })
    }

    @Test fun acceptsOnlyCompletedMatchingCoverNeverRecyclesTheHostsImage() {
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        player.disc.hierarchy.actualImageDrawable = BitmapDrawable(player.resources, bitmap)
        assertNull(reader.read()?.artwork)
        player.disc.tag = "album-52"
        assertSame(bitmap, reader.read()?.artwork)
        Service.song = Song(79)
        Client.song = Service.song
        assertNull(reader.read()?.artwork)
        assertFalse(bitmap.isRecycled)
        player.disc.tag = "album-79"
        bitmap.recycle()
        assertNull(reader.read()?.artwork)
    }

    @Test fun observesWithoutChangingOtherListenersAndRejectsLateEvents() {
        val timer = Client.timer
        val other = Tick { _, _, _ -> }
        timer.c(other)
        val events = mutableListOf<Pair<Long, Long>>()
        val connection = checkNotNull(reader.observePosition { song, ms ->
            assertSame(Looper.getMainLooper(), Looper.myLooper())
            events += song to ms
        })
        timer.fire(10_513)
        timer.fire(-1)
        timer.fire(300_000)
        shadowOf(Looper.getMainLooper()).idle()
        timer.fire(11_512)
        Service.song = Song(70)
        shadowOf(Looper.getMainLooper()).idle()
        Client.song = Service.song
        timer.fire(133)
        connection.close()
        connection.close()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(52L to 10_513L), events)
        assertSame(other, timer.listeners.single())
    }

    @Test fun retainsNativeUptimeAndRateForPresentationNotCallbackDeliveryTime() {
        val events = mutableListOf<Triple<Long, Long, Float>>()
        val connection = checkNotNull(reader.observeLyricClock(52L) { ms, at, speed ->
            events += Triple(ms, at, speed)
        })
        val callback = LyricClock.clock.listeners.keys.single()
        val sampledAt = SystemClock.uptimeMillis()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(85))
        callback.onLrcTimerUpdate(5_000, 52L, sampledAt)
        connection.close()
        callback.onLrcTimerUpdate(6_000, 52L, sampledAt + 80)
        assertEquals(listOf(Triple(5_000L, sampledAt, 1.25f)), events)
    }

    @Test fun keylessLyricDeliveryStillAdvancesTheTimeline() {
        RenamedClient.song = null
        RenamedClient.playing = true
        val reader = HostPresentation(player, Service::class.java, RenamedClient::class.java, LyricClock::class.java)
        val events = mutableListOf<Triple<Long, Long, Float>>()
        val connection = checkNotNull(reader.observeLyricClock(52L) { ms, at, speed ->
            events += Triple(ms, at, speed)
        })
        val callback = LyricClock.clock.listeners.keys.single()
        val sampledAt = SystemClock.uptimeMillis()
        callback.onLrcTimerUpdate(4_500, sampledAt)
        assertEquals(listOf(Triple(4_500L, sampledAt, 1.25f)), events)
        connection.close()
    }

    @Test fun renamedClientStillSuppliesUiMatchAndPosition() {
        RenamedClient.song = Song()
        RenamedClient.at = 9_001
        RenamedClient.playing = true
        val reader = HostPresentation(player, Service::class.java, RenamedClient::class.java, LyricClock::class.java)
        assertEquals(9_001L, reader.positionMs(52))
        assertEquals(true, reader.read()?.playing)
        assertEquals(9_001L, reader.positionMs(52))
        val connection = checkNotNull(reader.observePosition { _, _ -> })
        assertEquals(1, RenamedClient.timer.listeners.size)
        connection.close()
        assertTrue(RenamedClient.timer.listeners.isEmpty())
    }

    @Test fun currentClientSubscribesToTypedTimerAndDropsPendingCallbacksAfterClosing() {
        val reader = HostPresentation(player, Service::class.java, Client950::class.java, null)
        assertEquals(14_553L, reader.read()?.positionMs)
        val positions = mutableListOf<Long>()
        val connection = checkNotNull(reader.observePosition { _, ms -> positions += ms })
        val callback = Client950.timer.listeners.single()
        callback.a(15_000, 230_015, true)
        shadowOf(Looper.getMainLooper()).idle()
        callback.a(16_000, 230_015, true)
        connection.close()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(15_000L), positions)
        assertTrue(Client950.timer.listeners.isEmpty())
    }

    @Test fun renamedDiscAccessorStillReadsOnlyDeliveredBitmap() {
        val other = Robolectric.buildActivity(RenamedPlayer::class.java).setup().get()
        RenamedClient.song = Song()
        val reader = HostPresentation(other, Service::class.java, RenamedClient::class.java, LyricClock::class.java)
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        other.disc.hierarchy.actualImageDrawable = BitmapDrawable(other.resources, bitmap)
        assertNull(reader.read()?.artwork)
        other.disc.tag = "album-52"
        assertSame(bitmap, reader.read()?.artwork)
    }

    @Test fun nativeLyricTicksAdvanceWithNoUiClockAndRejectStaleSamples() {
        Client.song = null // The service can supply lyric time while the UI timer is not bound.
        val events = mutableListOf<Long>()
        val first = checkNotNull(reader.observeLyricPosition(52L, events::add))
        val callback = LyricClock.clock.listeners.keys.single()
        val sampledAt = SystemClock.uptimeMillis()
        assertEquals(52L, LyricClock.clock.listeners[callback])
        assertNull(reader.positionMs(52L))
        callback.onLrcTimerUpdate(4_500, 52L, sampledAt - 1)
        callback.onLrcTimerUpdate(4_750, 53L, sampledAt)
        callback.onLrcTimerUpdate(-10, 52L, sampledAt)
        callback.onLrcTimerUpdate(5_000, 52L, sampledAt)
        callback.onLrcTimerUpdate(7_003, 52L, sampledAt + 2)
        callback.onLrcTimerUpdate(6_001, 52L, sampledAt + 1)
        Service.song = Song(53)
        callback.onLrcTimerUpdate(8_600, 52L, sampledAt + 3)
        val next = checkNotNull(reader.observeLyricPosition(53L, events::add))
        val nextCallback = LyricClock.clock.listeners.keys.last()
        first.close()
        first.close()
        assertSame(nextCallback, LyricClock.clock.listeners.keys.single())
        Service.song = Song(52) // A → B → A must not revive the earlier subscription.
        callback.onLrcTimerUpdate(9_000, 52L, sampledAt + 4)
        next.close()
        assertTrue(LyricClock.clock.listeners.isEmpty())
        assertEquals(listOf(5_000L, 7_003L), events)
    }
}
