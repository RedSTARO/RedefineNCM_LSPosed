package com.redstar.redefinencm

import android.app.Activity
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HostLyricsTest {
    class MusicInfo(val filterMusicId: Long)
    enum class LyricState { Lyric_Showing, Lyric_Loading, Lyric_Reset, Lyric_Loaded_Or_Update, Lyric_Local_Miss }

    class RawData(
        var musicId: Long = 52L,
        var lrc: String? = "[00:07.00]line",
        var yrc: String? = "[7000,800](7000,800,0)line",
        var lrcTranslateLyric: String? = "[00:07.00]lrc translation",
        var yrcTranslateLyric: String? = "[00:07.00]yrc translation",
        var lrcRomeLyric: String? = "[00:07.00]lrc roman",
        var yrcRomeLyric: String? = "[00:07.00]yrc roman",
        var lyricInfoType: LyricState = LyricState.Lyric_Loaded_Or_Update,
        var isLyricValid: Boolean = true,
        var lyricUserOffset: Long = -1L,
    )

    object Cache {
        var lookup: (Long) -> RawData? = { null }
        @JvmStatic fun x0(id: Long): RawData? {
            check(Looper.myLooper() !== Looper.getMainLooper())
            return lookup(id)
        }
        @JvmStatic fun w0(path: String): RawData = error("Unexpected path: $path")
    }

    class LyricInfo(var rawData: RawData?, var musicId: Long = 52L, var isUnScrolling: Boolean = false)

    open class CommonLyric(@JvmField protected val mLyricInfo: LyricInfo, var musicId: Long = mLyricInfo.musicId) {
        private var offsetTime: Long = 0L
        var userLyricOffsetTime: Long = 0L
        fun offset(value: Long) { offsetTime = value }
    }

    class PlayerLyric(info: LyricInfo) : CommonLyric(info)

    open class LyricView(activity: Activity) : View(activity) {
        var lyric: CommonLyric? = null
        var lyricInfo: LyricInfo? = null
        var lrcState = LyricState.Lyric_Showing
    }

    class PlayerLyricView(activity: Activity) : LyricView(activity)

    class Player : Activity() {
        @Suppress("unused") // Read through the same exact field signature as the host.
        private var C2: LyricView? = null
        var currentMusic: MusicInfo? = MusicInfo(52L)
        fun setView(view: LyricView?) { C2 = view }
    }

    class ModernPlayer : Activity() {
        @Suppress("unused") private val C2 = false
        private var x2: LyricView? = null
        val currentMusic = MusicInfo(52L)
        fun setView(view: LyricView?) { x2 = view }
    }

    class AmbiguousPlayer : Activity() {
        var C2: LyricView? = null
        var x2: LyricView? = null
        val currentMusic = MusicInfo(52L)
    }

    class Player950 : Activity() {
        var x2: FrameLayout? = null
        var z2: LyricView? = null
        val currentMusic = MusicInfo(52L)
    }

    private val owner = Robolectric.buildActivity(Player::class.java).setup()
    private val activity = owner.get()
    private val root = FrameLayout(activity)
    private val data = RawData()
    private val info = LyricInfo(data)
    private val bound = PlayerLyric(info)
    private val view = PlayerLyricView(activity).apply {
        lyric = bound
        lyricInfo = info
    }
    private val types = HostLyrics.Types(Player::class.java, LyricView::class.java, MusicInfo::class.java,
        LyricInfo::class.java, LyricState::class.java, RawData::class.java, CommonLyric::class.java,
        PlayerLyricView::class.java, PlayerLyric::class.java)
    private val reader = HostLyrics(activity, types)

    init {
        activity.setContentView(root)
        root.addView(view)
        activity.setView(view)
    }

    @After fun close() {
        Cache.lookup = { null }
        owner.pause().stop().destroy()
    }

    @Test fun readsAlreadyBoundYrcAndSidecarsEvenWhenTheOriginalRootIsHidden() {
        root.visibility = View.INVISIBLE // PlayerSlot leaves the original tree attached.
        assertTrue(view.isAttachedToWindow)
        data.lrc = null // A loaded YRC-only track is still a source.
        val value = reader.read(52L)
        assertEquals(HostLyricPayload("", data.yrc!!, data.lrcTranslateLyric!!, data.yrcTranslateLyric!!,
            data.lrcRomeLyric!!, data.yrcRomeLyric!!), value)
        data.yrc = "[3000,100](3000,100,0)updated"
        assertEquals("[7000,800](7000,800,0)line", value?.yrc)
        assertEquals(data.yrc, reader.read(52L)?.yrc)
    }

    @Test fun rejectsMissingOrStalePageAndModelIdentities() {
        assertNull(reader.read(0L))
        assertNull(reader.read(53L))
        activity.currentMusic = null
        assertNull(reader.read(52L))
        activity.currentMusic = MusicInfo(53L)
        assertNull(reader.read(52L))
        activity.currentMusic = MusicInfo(52L)
        bound.musicId = 53L
        assertNull(reader.read(52L))
        bound.musicId = 52L
        info.musicId = 53L
        assertNull(reader.read(52L))
        info.musicId = 52L
        data.musicId = 53L
        assertNull(reader.read(52L))
        data.musicId = 52L
        view.lyricInfo = LyricInfo(data) // A new load for the same ID has not bound yet.
        assertNull(reader.read(52L))
        view.lyricInfo = info
        assertNotNull(reader.read(52L))
    }

    @Test fun modernViewWinsOverBooleanC2ButStillRequiresCurrentBoundSong() {
        val other = Robolectric.buildActivity(ModernPlayer::class.java).setup()
        try {
            val page = other.get()
            val actual = PlayerLyricView(page).apply { lyric = bound; lyricInfo = info }
            page.setContentView(actual)
            page.setView(actual)
            val modern = HostLyrics(page, types.copy(player = ModernPlayer::class.java))
            assertEquals(data.yrc, modern.read(52L)?.yrc)
            data.musicId = 53L
            assertNull(modern.read(52L))
            data.musicId = 52L
            page.setView(null)
            assertNull(modern.read(52L))
        } finally { other.pause().stop().destroy() }
    }

    @Test fun twoTypedPageFieldsAreAmbiguousEvenWhenOneIsAttached() {
        val other = Robolectric.buildActivity(AmbiguousPlayer::class.java).setup()
        try {
            val page = other.get()
            val actual = PlayerLyricView(page).apply { lyric = bound; lyricInfo = info }
            page.setContentView(actual)
            page.C2 = actual
            assertNull(HostLyrics(page, types.copy(player = AmbiguousPlayer::class.java)).read(52L))
        } finally { other.pause().stop().destroy() }
    }

    @Test fun currentViewUsesTheOnlyTypedFieldAndNotItsContainer() {
        val other = Robolectric.buildActivity(Player950::class.java).setup()
        try {
            val page = other.get()
            val actual = PlayerLyricView(page).apply { lyric = bound; lyricInfo = info }
            page.setContentView(actual)
            page.z2 = actual
            assertEquals(data.yrc, HostLyrics(page, types.copy(player = Player950::class.java)).read(52L)?.yrc)
        } finally { other.pause().stop().destroy() }
    }

    @Test fun unboundViewCanUseOnlyValidMatchingLocalLyricsWithoutTimeShifts() = runBlocking {
        view.lrcState = LyricState.Lyric_Reset
        val reader = HostLyrics(activity, types.copy(cache = Cache::class.java))
        suspend fun cached(id: Long = 52L) = reader.readCached(id) {}
        var reads = 0
        Cache.lookup = { id ->
            assertEquals(52L, id)
            reads++
            data
        }
        assertNull(cached(0L))
        assertNull(cached(53L))
        assertEquals(0, reads)
        assertEquals(data.yrc, cached()?.yrc)
        data.musicId = 53L
        assertNull(cached())
        data.musicId = 52L
        data.lyricInfoType = LyricState.Lyric_Local_Miss
        assertNull(cached())
        data.lyricInfoType = LyricState.Lyric_Loaded_Or_Update
        data.isLyricValid = false
        assertNull(cached())
        data.isLyricValid = true
        data.lyricUserOffset = 200L
        assertNull(cached())
        data.lyricUserOffset = 0L
        data.lrc = "[offset: -120]\n[00:07]line"
        assertNull(cached())
        data.lrc = "[offset: 0]\n[00:07]line"
        assertEquals(data.lrc, cached()?.lrc)
        Cache.lookup = { activity.currentMusic = MusicInfo(53L); data }
        assertNull(cached())
    }

    @Test fun waitForPageBindingOnlyWhenNeededAndNeverTrustTheEventAlone() = runBlocking {
        val reader = HostLyrics(activity, types.copy(cache = Cache::class.java))
        var reads = 0
        Cache.lookup = { reads++; data }
        activity.currentMusic = null
        assertNull(reader.readCached(52) { activity.currentMusic = MusicInfo(53) })
        assertEquals(0, reads)
        assertEquals(data.lrc, reader.readCached(52) { activity.currentMusic = MusicInfo(52) }?.lrc)
        assertEquals(1, reads)
        assertNotNull(reader.readCached(52) { error("already bound") })
    }

    @Test fun onlyUsesTheCurrentAttachedViewAndIgnoresUnreadyOrUnsupportedHostState() {
        assertNotNull(reader.read(52L))
        assertNull(HostLyrics(activity).read(52L)) // Not the exact production class.
        assertNull(HostLyrics(activity, types.copy(raw = String::class.java)).read(52L)) // Wrong signature.
        for (state in listOf(LyricState.Lyric_Loading, LyricState.Lyric_Reset)) {
            view.lrcState = state
            assertNull(reader.read(52L))
        }
        view.lrcState = LyricState.Lyric_Showing
        view.lyric = null
        assertNull(reader.read(52L))
        view.lyric = bound
        info.isUnScrolling = true
        assertNull(reader.read(52L))
        info.isUnScrolling = false
        activity.setView(null)
        assertNull(reader.read(52L))
        activity.setView(view)
        root.removeView(view)
        assertNull(reader.read(52L))
        root.addView(view)
        assertNotNull(reader.read(52L))
        activity.finish()
        assertNull(reader.read(52L))
    }

    @Test fun rejectsNonzeroEffectiveOffsetAndMissingOrOversizePayloads() {
        bound.offset(150L)
        assertNull(reader.read(52L))
        bound.userLyricOffsetTime = -150L
        assertNotNull(reader.read(52L))
        bound.offset(0L)
        assertNull(reader.read(52L))
        bound.userLyricOffsetTime = 0L
        info.rawData = null
        assertNull(reader.read(52L))
        info.rawData = data
        data.yrc = null
        assertNotNull(reader.read(52L)) // Ordinary line-timed LRC.
        data.lrc = "   "
        assertNull(reader.read(52L)) // Supplements alone are not a primary lyric.
        data.lrc = "[00:07.00]line"
        data.yrcRomeLyric = "a".repeat(512 * 1024)
        assertNull(reader.read(52L)) // Total size, including optional strings, is bounded.
    }

    @Test fun failsClosedOffTheMainThread() {
        val read = FutureTask { reader.read(52L) }
        Thread(read).start()
        assertNull(read.get(5L, TimeUnit.SECONDS))
    }
}
