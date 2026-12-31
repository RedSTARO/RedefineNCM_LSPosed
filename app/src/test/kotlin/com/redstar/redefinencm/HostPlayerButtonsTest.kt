package com.redstar.redefinencm

import android.app.Activity
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RelativeLayout
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import com.leejlredstar.redefinencm.kmp.ui.component.playModeIcon
import com.netease.cloudmusic.meta.MusicInfo
import com.netease.cloudmusic.module.player.redux.meta.PlayerPageState
import com.netease.cloudmusic.ui.component.LyricCommentComponent
import com.netease.cloudmusic.ui.component.PlayerCommentComponent
import com.netease.cloudmusic.ui.component.PlayerStarComponent
import com.redstar.redefinencm.lyrics.LyricsRepository
import com.redstar.redefinencm.playback.ClockAnchor
import com.redstar.redefinencm.playback.Media
import com.redstar.redefinencm.playback.Sample
import com.redstar.redefinencm.playback.Selection
import com.redstar.redefinencm.playback.TrackSnapshot
import com.redstar.redefinencm.playback.Transport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import mi0.m1
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Real attached controls stay under the invisible player root. The host owns their listeners. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w390dp-h844dp-port-mdpi")
class HostPlayerButtonsTest {
    @Before fun hostIds() {
        applyHostIdFixtures()
        activity.bind(root)
        activity.setContentView(root)
    }

    open class HostBase : Activity() {
        val calls = mutableListOf<String>()
        val song = MusicInfo()
        var currentMusic: MusicInfo? = song
        @JvmField val page = PlayerPageState()
        var unavailable = false
        var isNetworkActive = true
        fun k0(): PlayerPageState = if (unavailable) error("state not ready") else page
        fun showPlayerListDialog() { calls += "queue" }
    }

    open class Base : HostBase() {
        fun P3() { calls += "cycle"; page.playerControlState.playMode += 1 }
    }

    /** Later builds move the cycle to v3; the store still moves so detection works. */
    open class ModeOnly : HostBase() {
        fun v3() { calls += "v3"; page.playerControlState.playMode += 1 }
    }

    class Player : Base() {
        val supportFragmentManager = Any()
        fun tb() { calls += "toggle" }
        fun c6() { calls += "previous" }
        fun o3() { calls += "next" }
        lateinit var component: PlayerStarComponent
        lateinit var comments: PlayerCommentComponent
        lateinit var lyricComments: LyricCommentComponent
        lateinit var lyricButton: ImageView
        val heartTargets = mutableListOf<View>()
        val commentTargets = mutableListOf<View>()
        val analytics = mutableListOf<Boolean>()
        var debounce = false
        private var q1: ((Boolean) -> Unit)? = null

        fun bind(root: RelativeLayout) {
            fun button() = ImageView(this).also { root.addView(it) }
            component = PlayerStarComponent(button().apply {
                setOnClickListener { calls += "unexpected direct cover click" }
            })
            fun comment(lyrics: Boolean) = button().apply {
                setOnClickListener {
                    commentTargets += it
                    q1?.invoke(lyrics)
                    if (!debounce && !song.intercepted) calls += "comments:$lyrics"
                }
            }
            comments = PlayerCommentComponent(comment(false))
            lyricButton = comment(true)
            lyricComments = LyricCommentComponent(lyricButton)
        }

        fun installCommentClickAnalytics() { q1 = { analytics += it } }
        fun getLikeBtnClickListener(source: m1) = View.OnClickListener {
            heartTargets += it
            calls += "star:${source.name}"
        }
        fun wf() { calls += "hint" }
    }

    private val owner = Robolectric.buildActivity(Player::class.java).setup().windowFocusChanged(true)
    private val activity = owner.get()
    private val calls = activity.calls
    private val key = Selection(1, 1, "53")
    private val item = TrackSnapshot(key, Sample(Media("53", "测试", "艺人", 65_000L, songId = 53L),
        null, ClockAnchor(12_000L, null, 0f, Transport.PAUSED), emptySet()))
    private val route = Route()
    private var verify: suspend (Selection) -> Boolean = { it == key }
    private var presentation: HostPresentation? = null
    private val surface by lazy {
        HostSurface(activity, activity.resources, route,
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            LyricsRepository { _, _ -> error("no network") },
            { throw it }, verifySelection = { verify(it) }, presentation = presentation)
    }
    private val reader = HostPlayerButtons(activity)
    private val root = RelativeLayout(activity).apply {
        id = 0x7f0929e9
        addView(RelativeLayout(activity).apply { id = 0x7f092a36 })
    }
    private val operator = activity.page.playerOperatorState
    private val control = activity.page.playerControlState
    private val flags = activity.song.config
    private fun state(lyrics: Boolean = false) = checkNotNull(reader.read(item, lyrics = lyrics))

    @After fun close() {
        surface.close()
        pm0.c.store = null
        owner.pause().stop().destroy()
    }

    private fun mount(lyrics: Boolean = false): List<SemanticsNode> {
        Options(motion = false, netease = false).save(activity)
        route.expanded = lyrics
        surface.start()
        surface.update(item)
        assertEquals(View.INVISIBLE, root.visibility)
        assertTrue(root.isAttachedToWindow)
        assertTrue(calls.isEmpty())
        val slot = (root.parent as FrameLayout).getChildAt(0) as FrameLayout
        val metrics = activity.resources.displayMetrics
        fun spec(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
        // As in HostSongTest, lay out a real first frame without idling the animation clock.
        slot.measure(spec(metrics.widthPixels), spec(metrics.heightPixels))
        slot.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
        val compose = slot.getChildAt(0) as ComposeView
        val tree = (compose.getChildAt(0) as RootForTest).semanticsOwner.rootSemanticsNode
        fun visit(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::visit)
        return visit(tree)
    }

    private fun List<SemanticsNode>.node(label: String) = single {
        it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
    }
    private fun List<SemanticsNode>.action(label: String): () -> Boolean {
        val node = node(label)
        assertFalse("$label has no hit area", node.boundsInRoot.isEmpty)
        assertFalse("$label disabled", SemanticsProperties.Disabled in node.config)
        return checkNotNull(node.config[SemanticsActions.OnClick].action)
    }

    private fun checkDeck() {
        val nodes = mount()
        assertEquals(ToggleableState.Off, nodes.node("喜欢").config[SemanticsProperties.ToggleableState])
        assertEquals(Role.Button, nodes.node("列表循环").config[SemanticsProperties.Role])
        assertNull(nodes.node("列表循环").config.getOrNull(SemanticsProperties.ToggleableState))
        assertEquals("切换播放模式", nodes.node("列表循环").config[SemanticsActions.OnClick].label)
        assertNull(nodes.node("列表循环").config.getOrNull(SemanticsActions.OnLongClick))
        for (label in listOf("喜欢", "播放队列", "评论", "列表循环")) nodes.action(label)()
        assertEquals(listOf("star:Vinyl", "queue", "comments:false", "cycle", "hint"), calls)
        assertSame(activity.component.likeBtn, activity.heartTargets.single())
        assertSame(activity.comments.commentBtn, activity.commentTargets.single())
        assertEquals(false, state().favorite)
        assertEquals(PlayMode.SHUFFLE, state().mode)
        assertTrue(route.playback && !route.native)
    }

    @Test fun portraitUsesAttachedNativeControlsWithoutOptimisticState() = checkDeck()

    @Test fun transportUsesNativeFunctionsEvenWhenSessionOffersNoCommandsAndRejectsLateActions() {
        val song = HostPresentationTest.Song(53, 65_000)
        HostPresentationTest.Service.song = song
        HostPresentationTest.Client.song = song
        HostPresentationTest.Client.currentTime = 7_001
        HostPresentationTest.Client.isPlaying = false
        vi0.s.a.d().isPaused = true
        presentation = HostPresentation(activity, HostPresentationTest.Service::class.java,
            HostPresentationTest.Client::class.java)
        val nodes = mount()
        nodes.action("播放")()
        nodes.action("上一首")()
        nodes.action("下一首")()
        assertEquals(listOf("toggle", "previous", "next"), calls)
        val gate = CompletableDeferred<Boolean>()
        verify = { gate.await() }
        nodes.action("下一首")()
        HostPresentationTest.Service.song = HostPresentationTest.Song(54)
        gate.complete(true)
        assertEquals(3, calls.size)
    }

    @Test @Config(qualifiers = "zh-rCN-w900dp-h430dp-land-mdpi")
    fun landscapeKeepsAllFourActionsIndependentOfTransport() = checkDeck()

    private fun checkShuffleDeck() {
        control.playMode = PlayMode.SHUFFLE.value
        val nodes = mount()
        val longPress = nodes.node("随机播放").config[SemanticsActions.OnLongClick]
        assertEquals("打开随机播放设置", longPress.label)
        checkNotNull(longPress.action)()
        assertEquals(listOf("shuffle-settings"), calls)
        nodes.action("随机播放")()
        assertEquals(listOf("shuffle-settings", "cycle", "hint"), calls)
        assertTrue(route.playback && !route.native)
    }

    @Test fun shuffleLongPressOpensOnlyTheHostSheet() = checkShuffleDeck()

    @Test @Config(qualifiers = "zh-rCN-w900dp-h430dp-land-mdpi")
    fun landscapeShuffleLongPressOpensOnlyTheHostSheet() = checkShuffleDeck()

    @Test fun shuffleSettingsRequireLiveShuffleAndTheSameOccurrence() {
        for (mode in PlayMode.entries) {
            control.playMode = mode.value
            assertEquals(mode == PlayMode.SHUFFLE, state().allows(PageAction.SHUFFLE_SETTINGS))
        }
        control.playMode = PlayMode.SHUFFLE.value
        val expected = state()
        assertFalse(reader.request(item.copy(selection = key.copy(occurrence = 2)), expected, PageAction.SHUFFLE_SETTINGS, false))
        control.playMode = PlayMode.LIST_LOOP.value
        assertFalse(reader.request(item, expected, PageAction.SHUFFLE_SETTINGS, false))
        assertFalse(reader.request(item, state(), PageAction.SHUFFLE_SETTINGS, false))
        assertTrue(calls.isEmpty())
    }

    private fun checkIsland(compact: Boolean = false) {
        operator.isStar = true
        control.playMode = 2
        val nodes = mount(lyrics = true)
        val labels = listOf("已喜欢", "播放队列", "评论", "随机播放")
        val bounds = labels.map { nodes.node(it).boundsInRoot }
        assertTrue(bounds.zipWithNext().all { (a, b) -> a.right <= b.left && a.center.y == b.center.y })
        // d35a420: the action strip is separate from the playback card, not four small icons in it.
        bounds.forEach { assertEquals(if (compact) 48f else 56f, it.height, 1f) }
        if (!compact) {
            assertTrue(bounds.all { it.width > 56f })
            assertTrue(bounds.zipWithNext().all { (a, b) -> b.left - a.right <= 3f })
        }
        assertEquals(ToggleableState.On, nodes.node("已喜欢").config[SemanticsProperties.ToggleableState])
        assertEquals(Role.Button, nodes.node("随机播放").config[SemanticsProperties.Role])
        checkNotNull(nodes.node("随机播放").config[SemanticsActions.OnLongClick].action)()
        assertEquals(listOf("shuffle-settings"), calls)
        calls.clear()
        labels.forEach { nodes.action(it)() }
        assertEquals(listOf("star:Lyric", "queue", "comments:true", "cycle", "hint"), calls)
        assertSame(activity.component.likeBtn, activity.heartTargets.single())
        assertSame(activity.lyricButton, activity.commentTargets.single())
        assertTrue(route.expanded)
    }

    @Test fun lyricsIslandUsesKmpOrderAndLyricSourceArguments() = checkIsland()

    @Test @Config(qualifiers = "zh-rCN-w320dp-h680dp-port-mdpi")
    fun compactLyricsIslandUsesTheSameOrderAndActions() = checkIsland(compact = true)

    @Test @Config(qualifiers = "zh-rCN-w608dp-h860dp-port-mdpi")
    fun unfoldedPortraitLyricsKeepTheConnectedIsland() = checkIsland()

    @Test fun displayedControlsFollowTheStoreAndResourceRulesInsteadOfLocalToggles() {
        val initial = state()
        assertEquals(PageButtons(key, false, PlayMode.LIST_LOOP, true, true, true, true, songId = 53L), initial)
        for ((i, mode) in PlayMode.entries.withIndex()) {
            control.playMode = i + 1
            assertEquals(mode, state().mode)
        }
        control.playMode = 1
        operator.isStar = true
        assertFalse(reader.request(item, initial, PageAction.FAVORITE, false))
        assertEquals(true, state().favorite)
        val updated = state()
        activity.component.isLikeAnimFinished = false
        assertFalse(reader.request(item, updated, PageAction.FAVORITE, false))
        assertFalse(state().canFavorite)
        activity.component.isLikeAnimFinished = true
        activity.isNetworkActive = false
        assertFalse(state().canFavorite || state().canComment)
        assertTrue(state().canChangeMode && state().canOpenQueue)
        activity.isNetworkActive = true
        flags.disableOpenPlayList = true
        flags.starHide = true
        flags.commitHide = true
        assertFalse(state().canOpenQueue || state().canFavorite || state().canComment)
        assertTrue(state().canChangeMode)
        assertFalse(reader.request(item, updated, PageAction.QUEUE, false))
        assertTrue(calls.isEmpty())
    }

    @Test fun everyKnownModeHasItsOwnVectorSilhouette() {
        val vectors = PlayMode.entries.map(::playModeIcon)
        assertEquals(PlayMode.entries.size, vectors.map { it.root }.distinct().size)
        assertEquals("Repeat", playModeIcon(PlayMode.LIST_LOOP).name)
        assertEquals("RepeatOne", playModeIcon(PlayMode.SINGLE_LOOP).name)
        assertEquals("Shuffle", playModeIcon(PlayMode.SHUFFLE).name)
        assertEquals("Infinite", playModeIcon(PlayMode.INFINITE).name)
    }

    @Test fun modeObservationIsPostedDeduplicatedAndRemovedOnClose() {
        val store = object : wc2.l {
            val observers = mutableListOf<(Any) -> Unit>()
            override fun a(listener: (Any) -> Unit) { observers += listener }
            override fun b(listener: (Any) -> Unit) { observers.remove(listener) }
            override fun k0(): Any = activity.page
            fun commit(value: Int) {
                control.playMode = value
                observers.forEach { it(k0()) }
            }
        }
        pm0.c.store = store
        val commits = mutableListOf<PlayMode?>()
        val observer = checkNotNull(reader.observeMode { commits += state().mode })
        val main = shadowOf(Looper.getMainLooper())
        store.commit(PlayMode.LIST_LOOP.value)
        main.idle()
        assertTrue(commits.isEmpty())
        store.commit(PlayMode.SHUFFLE.value)
        store.commit(PlayMode.SINGLE_LOOP.value)
        assertTrue("Do not run under the store's read lock", commits.isEmpty())
        main.idle()
        assertEquals(listOf(PlayMode.SINGLE_LOOP), commits)
        store.commit(PlayMode.INFINITE.value)
        observer.close()
        observer.close()
        main.idle()
        assertEquals(listOf(PlayMode.SINGLE_LOOP), commits)
        assertTrue(store.observers.isEmpty())
    }

    @Test fun submittedCommentsCanStillBeDebouncedOrInterceptedByTheNativeListener() {
        val expected = state()
        fun request() = reader.request(item, expected, PageAction.COMMENTS, false)
        activity.debounce = true
        assertTrue(request())
        activity.debounce = false
        activity.song.intercepted = true
        assertTrue(request())
        assertEquals(listOf(activity.comments.commentBtn, activity.comments.commentBtn), activity.commentTargets)
        assertTrue(calls.isEmpty())
        activity.song.intercepted = false
        assertTrue(request())
        assertEquals(listOf("comments:false"), calls)
    }

    @Test fun nativeCommentClickAnalyticsDoesNotDisableVinylComments() {
        activity.installCommentClickAnalytics()
        mount().action("评论")()
        assertEquals(listOf(false), activity.analytics)
        assertEquals(listOf("comments:false"), calls)
    }

    @Test fun nativeCommentClickAnalyticsDoesNotDisableLyricComments() {
        activity.installCommentClickAnalytics()
        mount(lyrics = true).action("评论")()
        assertEquals(listOf(true), activity.analytics)
        assertEquals(listOf("comments:true"), calls)
    }

    @Test fun commentClickSurvivesAnUnrelatedModeAndFavoriteUpdateDuringVerification() {
        val comment = mount().action("评论")
        val gate = CompletableDeferred<Boolean>()
        verify = { gate.await() }
        comment()
        operator.isStar = true
        control.playMode = PlayMode.SINGLE_LOOP.value
        surface.discovered() // publish the unrelated state changes before verification completes
        gate.complete(true)
        assertEquals(listOf("comments:false"), calls)
    }

    @Test fun commentClickRechecksNativeVisibilityEvenBeforeUiRefresh() {
        val expected = state()
        operator.isStar = true
        control.playMode = PlayMode.SINGLE_LOOP.value
        assertTrue(reader.request(item, expected, PageAction.COMMENTS, false))
        flags.commitHide = true
        assertFalse(reader.request(item, expected, PageAction.COMMENTS, false))
        assertEquals(listOf("comments:false"), calls)
    }

    @Test fun musicCommentChoiceStillBlocksDisplayAndInFlightClick() {
        val slim = SlimStore(activity)
        val guarded = HostPlayerButtons(activity, slim)
        val expected = checkNotNull(guarded.read(item))
        assertTrue(expected.canComment)
        slim.setChoice(56, true)
        val blocked = checkNotNull(guarded.read(item))
        assertFalse(blocked.canComment)
        assertTrue(blocked.canOpenQueue)
        assertFalse(guarded.request(item, expected, PageAction.COMMENTS, false))
        assertTrue(calls.isEmpty())
        slim.setChoice(56, false)
        assertTrue(guarded.request(item, expected, PageAction.COMMENTS, false))
        assertEquals(listOf("comments:false"), calls)
    }

    @Test fun modeSwitchWithoutHintStillChangesModeAndKeepsQueue() {
        // Later builds drop the legacy icon sync; the cycle alone must still switch and the
        // remaining buttons must stay enabled.
        val other = Robolectric.buildActivity(Base::class.java).setup()
        try {
            val api = HostPlayerButtons(other.get())
            val buttons = checkNotNull(api.read(item))
            assertTrue(buttons.canChangeMode)
            assertFalse(buttons.canFavorite || buttons.canComment)
            assertTrue(api.request(item, buttons, PageAction.MODE, false))
            assertEquals(listOf("cycle"), other.get().calls)
            // The cycle moved the store, so the queue click must re-read the deck first.
            val fresh = checkNotNull(api.read(item))
            assertTrue(api.request(item, fresh, PageAction.QUEUE, false))
            assertEquals(listOf("cycle", "queue"), other.get().calls)
        } finally { other.pause().stop().destroy() }
    }

    @Test fun bothHeartsRespectTheLiveCoverAnimationLockAndNeedABoundListener() {
        val expected = state()
        val cover = activity.component
        fun blocked() {
            for (lyrics in listOf(false, true)) {
                assertFalse(state(lyrics).canFavorite)
                assertTrue(state(lyrics).canComment)
                assertFalse(reader.request(item, expected, PageAction.FAVORITE, lyrics))
            }
        }
        cover.isLikeAnimFinished = false
        blocked()
        cover.isLikeAnimFinished = true
        cover.likeBtn.isEnabled = false
        blocked()
        cover.likeBtn.isEnabled = true
        cover.likeBtn.setOnClickListener(null)
        blocked()
        assertTrue(activity.heartTargets.isEmpty())
        assertTrue(calls.isEmpty())
    }

    @Test fun disabledLyricCommentsCannotFallThroughToTheEnabledCover() {
        val expected = state(lyrics = true)
        assertTrue(expected.canComment)
        activity.lyricButton.isEnabled = false
        assertFalse(state(lyrics = true).canComment)
        assertFalse(reader.request(item, expected, PageAction.COMMENTS, true))
        assertTrue(activity.commentTargets.isEmpty())
        assertTrue(reader.request(item, state(), PageAction.COMMENTS, false))
        assertSame(activity.comments.commentBtn, activity.commentTargets.single())
        assertEquals(listOf("comments:false"), calls)
    }

    @Test fun detachedNonClickableOrUnboundCoverCannotSubmitAComment() {
        val expected = state()
        val button = activity.comments.commentBtn
        fun blocked() {
            assertFalse(state().canComment)
            assertFalse(reader.request(item, expected, PageAction.COMMENTS, false))
            assertTrue(state().canFavorite)
        }
        button.isClickable = false
        blocked()
        button.isClickable = true
        root.removeView(button)
        blocked()
        root.addView(button)
        assertTrue(state().canComment)
        button.setOnClickListener(null)
        blocked()
        assertTrue(activity.commentTargets.isEmpty())
        assertTrue(calls.isEmpty())
    }

    @Test fun throwingLyricCommentIsNotReplayedOnTheCoverOrRetried() {
        val expected = state(lyrics = true)
        activity.lyricButton.setOnClickListener {
            calls += "submitted"
            error("native listener failed after dispatch")
        }
        assertFalse(reader.request(item, expected, PageAction.COMMENTS, true))
        assertEquals(listOf("submitted"), calls)
        assertTrue(activity.commentTargets.isEmpty())
    }

    @Test fun commandResolvesReboundComponentsEvenWhenOlderViewsAreStillAttached() {
        val cover = state()
        val lyrics = state(lyrics = true)
        val oldHeart = activity.component.likeBtn
        val oldComment = activity.comments.commentBtn
        val oldLyric = activity.lyricButton
        activity.bind(root)
        assertTrue(oldHeart.isAttachedToWindow && oldComment.isAttachedToWindow && oldLyric.isAttachedToWindow)
        assertTrue(reader.request(item, cover, PageAction.FAVORITE, false))
        assertTrue(reader.request(item, cover, PageAction.COMMENTS, false))
        assertTrue(reader.request(item, lyrics, PageAction.COMMENTS, true))
        assertSame(activity.component.likeBtn, activity.heartTargets.single())
        assertEquals(listOf(activity.comments.commentBtn, activity.lyricButton), activity.commentTargets)
        assertEquals(listOf("star:Vinyl", "comments:false", "comments:true"), calls)
    }

    @Test fun viewsAttachedToAnotherActivityAreNotValidTargets() {
        val expected = state()
        val other = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val button = ImageView(other.get()).apply { setOnClickListener { calls += "foreign" } }
            other.get().setContentView(button)
            assertTrue(button.isAttachedToWindow)
            activity.component = PlayerStarComponent(button)
            activity.comments = PlayerCommentComponent(button)
            assertFalse(state().canFavorite || state().canComment)
            assertFalse(reader.request(item, expected, PageAction.COMMENTS, false))
            assertFalse(reader.request(item, expected, PageAction.FAVORITE, false))
            assertTrue(calls.isEmpty())
        } finally { other.pause().stop().destroy() }
    }

    @Test fun repeatedTouchesWhileCheckingSubmitOneHeartDespiteAnUnrelatedModeCommit() {
        val nodes = mount(lyrics = true)
        val gate = CompletableDeferred<Boolean>()
        var checks = 0
        verify = { checks++; gate.await() }
        val click = nodes.action("喜欢")
        click()
        click()
        nodes.action("评论")()
        assertEquals(1, checks)
        assertTrue(calls.isEmpty())
        control.playMode = PlayMode.SHUFFLE.value
        surface.discovered()
        gate.complete(true)
        assertEquals(listOf("star:Lyric"), calls)
        assertSame(activity.component.likeBtn, activity.heartTargets.single())
        assertEquals(false, state().favorite)
    }

    @Test fun neitherActionCanMoveToAnotherSongWhileTheControllerIsBeingChecked() {
        val nodes = mount()
        for (label in listOf("喜欢", "评论")) {
            val gate = CompletableDeferred<Boolean>()
            var started = false
            verify = { started = true; gate.await() }
            nodes.action(label)()
            assertTrue(started)
            activity.song.filterMusicId = 54
            activity.page.musicInfoState.musicId = 54
            gate.complete(true)
            activity.song.filterMusicId = 53
            activity.page.musicInfoState.musicId = 53
            surface.discovered()
        }
        assertTrue(calls.isEmpty())
        assertTrue(activity.heartTargets.isEmpty() && activity.commentTargets.isEmpty())
    }

    @Test fun modeCycleUsesLaterBuildEntryWhenEarlierOneIsGone() {
        val other = Robolectric.buildActivity(ModeOnly::class.java).setup()
        try {
            val api = HostPlayerButtons(other.get())
            val buttons = checkNotNull(api.read(item))
            assertTrue(buttons.canChangeMode)
            assertTrue(api.request(item, buttons, PageAction.MODE, false))
            assertEquals(listOf("v3"), other.get().calls)
        } finally { other.pause().stop().destroy() }
    }

    @Test fun coldSessionExposesQueueAndModeWithoutTreatingMetadataAsTheCurrentSong() {
        val full = state()
        activity.currentMusic = null
        activity.page.musicInfoState.musicId = 0
        val empty = state()
        assertEquals(PageButtons(key, null, PlayMode.LIST_LOOP, false, true, false, true), empty)
        assertFalse(reader.request(item, full, PageAction.FAVORITE, false))
        assertFalse(reader.request(item, empty, PageAction.COMMENTS, false))
        assertTrue(reader.request(item, empty, PageAction.QUEUE, false))
        assertTrue(reader.request(item, empty, PageAction.MODE, false))
        assertEquals(listOf("queue", "cycle", "hint"), calls)
        val unsynced = item.copy(sample = item.sample.copy(media = item.sample.media!!.copy(songId = null)))
        assertEquals(empty.copy(mode = PlayMode.SHUFFLE, canOpenShuffleSettings = true), reader.read(unsynced))
        activity.page.musicInfoState.musicId = 17
        assertNull(reader.read(item))
        activity.currentMusic = activity.song
        activity.page.musicInfoState.musicId = 53
        assertEquals(full.copy(mode = PlayMode.SHUFFLE, canOpenShuffleSettings = true), state())
        assertFalse(reader.request(item, empty, PageAction.MODE, false))
    }

    @Test fun stoppedControllerNeedsBothPageIdsAndNeverBindsTheDisplayedTitleAsAnId() {
        val page = item.copy(selection = Selection(-1, 1, null), sample = item.sample.copy(
            media = Media(null, "12345", "艺人", 65_000)))
        val stopped = Selection(4, 2, null)
        assertNull(reader.read(page))
        assertNull(reader.read(page, key))
        val bound = checkNotNull(reader.read(page, stopped))
        assertEquals(53L, bound.songId)
        assertEquals(stopped, bound.controller)
        assertTrue(bound.canFavorite && bound.canOpenQueue && bound.canChangeMode && bound.canComment)
        assertTrue(reader.request(page, bound, PageAction.QUEUE, false))
        activity.song.filterMusicId = 27
        assertNull(reader.read(page, stopped))
        activity.page.musicInfoState.musicId = 27
        assertFalse(reader.request(page, bound, PageAction.FAVORITE, false))
        assertEquals(27L, reader.read(page, stopped)?.songId)
        activity.currentMusic = null
        val empty = checkNotNull(reader.read(page, stopped))
        assertFalse(empty.canFavorite || empty.canComment)
        assertTrue(empty.canOpenQueue && empty.canChangeMode)
        assertEquals(listOf("queue"), calls)
    }

    @Test fun rejectUnknownStatesAndMismatchedActivityReduxAndControllerIds() {
        val music = activity.page.musicInfoState
        music.musicId = 17
        assertNull(reader.read(item))
        music.matchedMusicId = 53
        assertTrue(state().canFavorite)
        activity.song.filterMusicId = 17
        assertNull(reader.read(item))
        activity.song.filterMusicId = 53
        operator.hideLikeAndCountView = true
        control.playMode = 99
        val buttons = state()
        assertNull(buttons.favorite)
        assertNull(buttons.mode)
        assertFalse(buttons.canFavorite || buttons.canChangeMode)
        assertTrue(buttons.canOpenQueue && buttons.canComment)
        assertNull(reader.read(item.copy(selection = key.copy(session = -1))))
        assertNull(reader.read(item.copy(sample = item.sample.copy(media = item.sample.media!!.copy(songId = null)))))
        activity.unavailable = true
        assertNull(reader.read(item))
        assertTrue(calls.isEmpty())
    }

    @Test fun noCallAfterPodcastSwitchOrStaleStoreDuringControllerCheck() {
        val nodes = mount()
        val podcast = FrameLayout(activity).apply { id = 0x7f092ad5 }
        root.addView(podcast)
        nodes.action("播放队列")()
        podcast.visibility = View.GONE
        val gate = CompletableDeferred<Boolean>()
        verify = { gate.await() }
        nodes.action("喜欢")()
        operator.isStar = true // would now undo an external change
        gate.complete(true)
        assertTrue(calls.isEmpty())
    }

    @Test fun callbacksCannotOutliveTheFocusOrOccurrenceEvenWhenTheIdReturns() {
        val nodes = mount()
        owner.windowFocusChanged(false)
        nodes.action("播放队列")()
        owner.windowFocusChanged(true)
        val old = nodes.action("评论")
        verify = { true }
        surface.update(item.copy(selection = Selection(1, 2, "54"), sample = item.sample.copy(
            media = item.sample.media!!.copy(id = "54", songId = 54))))
        surface.update(item.copy(selection = key.copy(occurrence = 3)))
        old()
        surface.update(null)
        assertTrue(root.isShown)
        assertTrue(calls.isEmpty())
    }

    @Test fun sessionLossCancelsACommentDispatchedFromAnAttachedControl() {
        // Compose 1.12 reads the click sound from the attached node. Start the real gesture
        // while it is attached, then deliver the pending result after the page is removed.
        val nodes = mount()
        val pending = CompletableDeferred<Boolean>()
        var verifying = false
        verify = { verifying = true; pending.await() }
        nodes.action("评论")()
        assertTrue(verifying)
        surface.update(null)
        pending.complete(true)
        assertTrue(root.isShown)
        assertTrue(calls.isEmpty())
    }

    @Test fun sessionRecheckAndPendingActionAreCancelledOnClose() {
        val nodes = mount()
        verify = { false }
        nodes.action("播放队列")()
        val gate = CompletableDeferred<Boolean>()
        var started = false
        verify = { started = true; gate.await() }
        nodes.action("喜欢")()
        assertTrue(started)
        surface.close()
        gate.complete(true)
        assertTrue(calls.isEmpty())
        assertTrue(root.isShown)
    }
}
