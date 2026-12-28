package com.redstar.redefinencm

import android.app.Activity
import com.netease.cloudmusic.meta.MusicInfo
import com.redstar.redefinencm.playback.ClockAnchor
import com.redstar.redefinencm.playback.Media
import com.redstar.redefinencm.playback.Sample
import com.redstar.redefinencm.playback.Selection
import com.redstar.redefinencm.playback.TrackSnapshot
import com.redstar.redefinencm.playback.Transport
import mi0.m1
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression coverage for the 9.6.48 player-page adaptation that HostPlayerButtonsTest does
 * not exercise: the like and mode entries must dispatch exactly once through a confirmed host
 * method, the lyric heart must bind the lyric source constant, and a missing entry or a
 * throwing entry must report failure instead of a silent no-op or a replayed dispatch.
 *
 * The host bindings mirror the confirmed entries: 9.6.43 tf(mi0.m1)/P3/wf and
 * 9.6.48 Ue(ai0.k1)/v3/Xe with no P3. The like animation lock stays a public getter here;
 * the field shape is covered by the existing StarOnly fixture.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w390dp-h844dp-port-mdpi")
class HostPlayerCompatibilityTest {
    @Before fun hostIds() = applyHostIdFixtures()

    class Music(var musicId: Long = 53L, var matchedMusicId: Long = 0L)
    class Operator(var isStar: Boolean = false, var hideLikeAndCountView: Boolean = false)
    class Control(var playMode: Int = 1)
    class Component(var isLikeAnimFinished: Boolean = true)

    class Page {
        val musicInfoState = Music()
        val playerOperatorState = Operator()
        val playerControlState = Control()
    }

    /** Shared host surface: page state, current song, network gate and the queue entry. */
    open class CompatHost : Activity() {
        val calls = mutableListOf<String>()
        val song = MusicInfo()
        var currentMusic: MusicInfo? = song
        val page = Page()
        var isNetworkActive = true
        fun k0(): Page = page
        fun showPlayerListDialog() { calls += "queue" }
    }

    /** 9.6.43 keeps the like animation lock in a public getter; later builds keep a field. */
    open class LockedHost : CompatHost() {
        val component = Component()
        fun og(): Component = component
    }

    // ---- like entry fixtures ----

    /** All three entries coexist; the legacy toggle must win and nothing else may fire. */
    class AllFavoriteHost : LockedHost() {
        protected fun tf(source: m1) { calls += "star:${source.name}" }
        fun Ue(source: ai0.k1) { calls += "ue:${source.name}" }
        fun setStar(star: Boolean) { calls += "setStar:$star" }
    }

    /** Later build: the source enum entry is gone and the single click enters Ue. */
    class ClickFavoriteHost : LockedHost() {
        protected fun Ue(source: ai0.k1) { calls += "ue:${source.name}" }
    }

    class FailingFavoriteHost : LockedHost() {
        protected fun Ue(source: ai0.k1) { calls += "ue:${source.name}"; error("dispatch failed") }
        fun setStar(star: Boolean) { calls += "setStar:$star" }
    }

    /** setStar only: it refreshes the Redux state and the view, not a business entry. */
    class SetStarOnlyHost : LockedHost() {
        fun setStar(star: Boolean) { calls += "setStar:$star" }
    }

    /** Lock present but every dispatch entry renamed away. */
    class NoEntryHost : LockedHost()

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
        val page = Page()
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

    @Test fun likeWithoutAnyDispatchEntryIsNotReadyAndRequestRefuses() {
        val owner = Robolectric.buildActivity(NoEntryHost::class.java).setup()
        try {
            val api = HostPlayerButtons(owner.get())
            val buttons = checkNotNull(api.read(item))
            assertFalse(buttons.canFavorite)
            assertFalse(api.request(item, buttons, PageAction.FAVORITE, false))
            assertTrue(owner.get().calls.isEmpty())
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun likePrefersTheLegacyToggleAndNeverDoubleDispatches() {
        val owner = Robolectric.buildActivity(AllFavoriteHost::class.java).setup()
        try {
            val api = HostPlayerButtons(owner.get())
            val buttons = checkNotNull(api.read(item))
            assertTrue(buttons.canFavorite)
            assertTrue(api.request(item, buttons, PageAction.FAVORITE, false))
            assertEquals(listOf("star:Vinyl"), owner.get().calls)
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun lyricHeartBindsTheLyricSourceAndCoverHeartBindsTheCoverSource() {
        val owner = Robolectric.buildActivity(ClickFavoriteHost::class.java).setup()
        try {
            val api = HostPlayerButtons(owner.get())
            val cover = checkNotNull(api.read(item))
            assertTrue(api.request(item, cover, PageAction.FAVORITE, false))
            val lyric = checkNotNull(api.read(item))
            assertTrue(api.request(item, lyric, PageAction.FAVORITE, true))
            assertEquals(listOf("ue:a", "ue:b"), owner.get().calls)
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun throwingFavoriteIsNotRetriedAsAStoreUpdate() {
        val owner = Robolectric.buildActivity(FailingFavoriteHost::class.java).setup()
        try {
            val api = HostPlayerButtons(owner.get())
            val buttons = checkNotNull(api.read(item))
            assertFalse(api.request(item, buttons, PageAction.FAVORITE, false))
            assertEquals(listOf("ue:a"), owner.get().calls)
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun setStarOnlyHostIsNotReadyBecauseItIsNotABusinessEntry() {
        val owner = Robolectric.buildActivity(SetStarOnlyHost::class.java).setup()
        try {
            val api = HostPlayerButtons(owner.get())
            val buttons = checkNotNull(api.read(item))
            // setStar refreshes the Redux state and the view only; without tf or Ue the
            // heart must stay disabled instead of reporting a false success.
            assertFalse(buttons.canFavorite)
            assertFalse(api.request(item, buttons, PageAction.FAVORITE, false))
            assertTrue(owner.get().calls.isEmpty())
        } finally { owner.pause().stop().destroy() }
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
