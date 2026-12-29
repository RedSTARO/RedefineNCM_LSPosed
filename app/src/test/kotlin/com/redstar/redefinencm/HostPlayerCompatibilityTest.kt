package com.redstar.redefinencm

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import com.netease.cloudmusic.meta.MusicInfo
import com.netease.cloudmusic.module.player.redux.meta.PlayerPageState
import com.netease.cloudmusic.ui.component.PlayerStarComponent
import com.redstar.redefinencm.playback.ClockAnchor
import com.redstar.redefinencm.playback.Media
import com.redstar.redefinencm.playback.Sample
import com.redstar.redefinencm.playback.Selection
import com.redstar.redefinencm.playback.TrackSnapshot
import com.redstar.redefinencm.playback.Transport
import mi0.m1
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The enum and page accessor move across builds. The native listener factory stays typed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w390dp-h844dp-port-mdpi")
class HostPlayerCompatibilityTest {
    @Before fun hostIds() = applyHostIdFixtures()

    /** Shared host surface: page state, current song, network gate and the queue entry. */
    open class SongHost : Activity() {
        val calls = mutableListOf<String>()
        val currentMusic = MusicInfo()
        @JvmField val page = PlayerPageState()
        var isNetworkActive = true
        fun showPlayerListDialog() { calls += "queue" }
    }

    open class CompatHost : SongHost() {
        fun k0() = page
    }

    open class HeartHost : SongHost() {
        private lateinit var star: PlayerStarComponent
        val targets = mutableListOf<View>()
        val factories = mutableListOf<String>()
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val button = ImageView(this).apply { setOnClickListener { calls += "direct" } }
            star = PlayerStarComponent(button)
            setContentView(button)
        }

        // Neither zero-argument method may be invoked when looking up the live component.
        fun makeStar(): PlayerStarComponent { calls += "factory"; return star }
        fun readStar(): PlayerStarComponent { calls += "getter"; return star }
        fun heart() = star.likeBtn
        protected fun listener(source: Enum<*>): View.OnClickListener {
            factories += source.name
            return View.OnClickListener {
                targets += it
                calls += "star:${source.name}"
            }
        }
    }

    class LegacyHeart : HeartHost() {
        fun k0() = page
        fun getLikeBtnClickListener(source: m1) = listener(source)
    }

    class ModernHeart : HeartHost() {
        fun e0() = page
        fun getLikeBtnClickListener(source: ai0.k1) = listener(source)
    }

    // A further rename, including enum package and order, must not require a name table.
    enum class Source { Lyric, Other, Vinyl }
    class RenamedHeart : HeartHost() {
        fun renamed() = page
        fun k0(): Any { calls += "wrong page"; return page }
        fun getLikeBtnClickListener(source: Source) = listener(source)
    }

    // These old methods are traps: none may be used as a fallback, even after an exception.
    open class DecoyHost : HeartHost() {
        fun k0() = page
        protected fun tf(source: m1) { calls += "tf:${source.name}" }
        fun Ue(source: ai0.k1) { calls += "ue:${source.name}" }
        fun setStar(star: Boolean) { calls += "setStar:$star" }
    }

    class FactoryHost : DecoyHost() {
        var missing = false
        var failFactory = false
        var failClick = false
        fun getLikeBtnClickListener(source: m1): View.OnClickListener? {
            val handler = listener(source)
            if (missing) return null
            if (failFactory) error("factory failed")
            return View.OnClickListener {
                handler.onClick(it)
                if (failClick) error("submitted then threw")
            }
        }
    }

    class NoEntryHost : HeartHost() { fun k0() = page }
    enum class WrongSource { Vinyl, Other }
    class WrongSourceHost : DecoyHost() {
        fun getLikeBtnClickListener(source: WrongSource) = listener(source)
    }
    class AmbiguousHeart : DecoyHost() {
        private val otherStar: PlayerStarComponent? = null
        fun getLikeBtnClickListener(source: m1) = listener(source)
    }
    class AmbiguousPage : DecoyHost() {
        fun e0(): PlayerPageState { calls += "other page"; return page }
        fun getLikeBtnClickListener(source: m1) = listener(source)
    }

    // ---- mode entry fixtures ----

    /** Both cycle entries exist; the legacy P3 is asynchronous and does not move the store here. */
    class BothModeHost : CompatHost() {
        fun P3() { calls += "cycle" }
        fun v3() { calls += "v3"; page.playerControlState.playMode += 1 }
        fun wf() { calls += "hint" }
    }

    /** 9.6.48: P3 is gone, the public v3 cycles and the optional Xe syncs the icon. */
    class NewModeHost : CompatHost() {
        fun v3() { calls += "v3"; page.playerControlState.playMode += 1 }
        fun Xe() { calls += "hint" }
    }

    class ModernShuffleHost : Activity() {
        val currentMusic = MusicInfo()
        @JvmField val page = PlayerPageState()
        val supportFragmentManager = Any()
        val settings = mutableListOf<lz0.b>()
        var failRoute = false
        var cycles = 0
        fun e0() = page
        fun v3() { cycles++ }
    }

    /** P3 exists but throws; v3 would work. The throw must not be replayed on v3. */
    class ThrowingModeHost : CompatHost() {
        fun P3() { error("cycle boom") }
        fun v3() { calls += "v3"; page.playerControlState.playMode += 1 }
        fun wf() { calls += "hint" }
    }

    /** Legacy 9.6.43 cycle with the wf icon sync. */
    class LegacyModeHost : CompatHost() {
        fun P3() { calls += "cycle"; page.playerControlState.playMode += 1 }
        fun wf() { calls += "hint" }
    }

    private val key = Selection(1, 1, "53")
    private val item = TrackSnapshot(key, Sample(Media("53", "测试", "艺人", 65_000L, songId = 53L),
        null, ClockAnchor(12_000L, null, 0f, Transport.PAUSED), emptySet()))

    private fun <T : HeartHost> withHeart(type: Class<T>, test: (T, HostPlayerButtons) -> Unit) {
        val owner = Robolectric.buildActivity(type).setup()
        try { test(owner.get(), HostPlayerButtons(owner.get())) }
        finally { owner.pause().stop().destroy() }
    }

    @Test fun missingOrAmbiguousHeartNeverFallsBackToOldCommandsOrViewUpdates() {
        for (type in listOf(NoEntryHost::class.java, DecoyHost::class.java, WrongSourceHost::class.java,
            AmbiguousHeart::class.java)) withHeart(type) { host, api ->
            val buttons = checkNotNull(api.read(item))
            assertTrue(buttons.canOpenQueue)
            assertFalse(type.simpleName, buttons.canFavorite)
            assertFalse(api.request(item, buttons, PageAction.FAVORITE, false))
            assertTrue(host.factories.isEmpty())
            assertTrue(host.calls.isEmpty())
        }
    }

    @Test fun twoTypedPageAccessorsAreNotGuessedFromTheirNames() {
        withHeart(AmbiguousPage::class.java) { host, api ->
            assertNull(api.read(item))
            assertTrue(host.calls.isEmpty())
        }
    }

    @Test fun allBuildsDispatchOnceWithTheNamedSourceAndTheLiveCoverButton() {
        for (type in listOf(LegacyHeart::class.java, ModernHeart::class.java, RenamedHeart::class.java,
            FactoryHost::class.java)) withHeart(type) { host, api ->
            val cover = checkNotNull(api.read(item))
            assertTrue(type.simpleName, cover.canFavorite)
            assertTrue(host.factories.isEmpty())
            assertTrue(api.request(item, cover, PageAction.FAVORITE, false))
            val lyric = checkNotNull(api.read(item, lyrics = true))
            assertTrue(api.request(item, lyric, PageAction.FAVORITE, true))
            assertEquals(listOf("Vinyl", "Lyric"), host.factories)
            assertEquals(listOf("star:Vinyl", "star:Lyric"), host.calls)
            assertEquals(2, host.targets.size)
            host.targets.forEach { assertSame(host.heart(), it) }
            assertEquals(false, api.read(item)?.favorite)
        }
    }

    @Test fun nullFactoryResultAndExceptionsNeverReplayAsAnotherClickOrSetStar() {
        withHeart(FactoryHost::class.java) { host, api ->
            val buttons = checkNotNull(api.read(item, lyrics = true))
            assertTrue(buttons.canFavorite)
            fun click() = api.request(item, buttons, PageAction.FAVORITE, true)
            host.missing = true
            assertFalse(click())
            host.missing = false
            host.failFactory = true
            assertFalse(click())
            assertTrue(host.calls.isEmpty())
            host.failFactory = false
            host.failClick = true
            assertFalse(click())
            assertEquals(listOf("Lyric", "Lyric", "Lyric"), host.factories)
            assertEquals(listOf("star:Lyric"), host.calls)
            assertSame(host.heart(), host.targets.single())
        }
    }

    @Test fun modeCycleDispatchesOnceWhenBothOldAndNewEntriesExist() {
        val owner = Robolectric.buildActivity(BothModeHost::class.java).setup()
        try {
            val api = HostPlayerButtons(owner.get())
            val buttons = checkNotNull(api.read(item))
            assertTrue(buttons.canChangeMode)
            assertTrue(api.request(item, buttons, PageAction.MODE, false))
            // P3 is dispatched once; the asynchronous v3 is not replayed alongside it.
            assertEquals(listOf("cycle", "hint"), owner.get().calls)
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun modeCycleUsesTheNewEntryWithOptionalHintOnLaterBuilds() {
        val owner = Robolectric.buildActivity(NewModeHost::class.java).setup()
        try {
            val api = HostPlayerButtons(owner.get())
            val buttons = checkNotNull(api.read(item))
            assertTrue(buttons.canChangeMode)
            assertTrue(api.request(item, buttons, PageAction.MODE, false))
            assertEquals(listOf("v3", "hint"), owner.get().calls)
            assertEquals(PlayMode.SHUFFLE, api.read(item)?.mode)
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun modeCycleFailureDoesNotReplayTheOtherEntry() {
        val owner = Robolectric.buildActivity(ThrowingModeHost::class.java).setup()
        try {
            val api = HostPlayerButtons(owner.get())
            val buttons = checkNotNull(api.read(item))
            assertTrue(buttons.canChangeMode)
            assertFalse(api.request(item, buttons, PageAction.MODE, false))
            // The throwing P3 is not retried on v3, and no icon sync runs after the failure.
            assertTrue(owner.get().calls.isEmpty())
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun modernShuffleUsesMatchingOptionsAndNeverCyclesOrRetriesOnFailure() {
        val owner = Robolectric.buildActivity(ModernShuffleHost::class.java).setup()
        try {
            val host = owner.get()
            val api = HostPlayerButtons(host)
            val control = host.page.playerControlState
            assertFalse(checkNotNull(api.read(item)).canOpenShuffleSettings)
            control.playMode = PlayMode.SHUFFLE.value
            val before = checkNotNull(api.read(item))
            assertTrue(before.canOpenShuffleSettings)
            fun open() = api.request(item, before, PageAction.SHUFFLE_SETTINGS, false)
            assertTrue(open())
            assertTrue(open())
            assertEquals(2, host.settings.size)
            assertTrue(host.settings.first() !== host.settings.last())
            host.failRoute = true
            assertFalse(open())
            control.playMode = PlayMode.SINGLE_LOOP.value
            assertFalse(open())
            assertEquals(3, host.settings.size)
            assertEquals(0, host.cycles)
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun staleModeDeckIsRefusedAfterTheStoreMoves() {
        val owner = Robolectric.buildActivity(LegacyModeHost::class.java).setup()
        try {
            val host = owner.get()
            val api = HostPlayerButtons(host)
            val stale = checkNotNull(api.read(item))
            host.page.playerControlState.playMode = PlayMode.SHUFFLE.value
            assertFalse(api.request(item, stale, PageAction.MODE, false))
            assertTrue(host.calls.isEmpty())
            val fresh = checkNotNull(api.read(item))
            assertTrue(api.request(item, fresh, PageAction.MODE, false))
            assertEquals(listOf("cycle", "hint"), host.calls)
        } finally { owner.pause().stop().destroy() }
    }
}
