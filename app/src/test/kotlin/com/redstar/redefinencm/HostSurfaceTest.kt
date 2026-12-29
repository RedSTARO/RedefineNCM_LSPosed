package com.redstar.redefinencm

import android.app.Activity
import android.content.pm.ActivityInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.RelativeLayout
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.redstar.redefinencm.lyrics.LyricsRepository
import com.redstar.redefinencm.lyrics.LyricsState
import com.redstar.redefinencm.playback.AndroidPlaybackPort
import com.redstar.redefinencm.playback.ClockAnchor
import com.redstar.redefinencm.playback.Media
import com.redstar.redefinencm.playback.PlaybackConnection
import com.redstar.redefinencm.playback.Sample
import com.redstar.redefinencm.playback.Selection
import com.redstar.redefinencm.playback.TrackSnapshot
import com.redstar.redefinencm.playback.Transport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w375dp-h812dp-port-mdpi")
class HostSurfaceTest {
    @Before fun hostIds() {
        applyHostIdFixtures()
    }

    @Test fun disabledPlayerAndUnrelatedReactScreensLeaveNoOverlay() {
        val owner = Robolectric.buildActivity(Activity::class.java).setup().windowFocusChanged(true)
        val activity = owner.get()
        val parent = activity.window.decorView as FrameLayout
        val before = parent.childCount
        fun checkLayers() {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            val surface = HostSurface(activity, activity.resources, Route(), scope,
                LyricsRepository { _, _ -> error("No external requests") },
                { throw it })
            try {
                surface.start()
                surface.update(null)
                assertEquals(before, parent.childCount)
                owner.windowFocusChanged(false)
                assertEquals(before, parent.childCount)
                owner.windowFocusChanged(true)
                assertEquals(before, parent.childCount)
            } finally { surface.close() }
            assertEquals(before, parent.childCount)
        }
        try {
            Options(player = false).save(activity)
            checkLayers()
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun observesOnlyActiveLocalSessionsAndDropsReleasedTokens() {
        val sessions = ProcessSessions()
        val session = MediaSession(RuntimeEnvironment.getApplication(), "local")
        try {
            assertTrue(sessions.activeTokens().isEmpty())
            session.isActive = true
            repeat(2) { sessions.update(session, true) }
            assertEquals(listOf(session.sessionToken), sessions.activeTokens())
            session.isActive = false
            assertTrue(sessions.activeTokens().isEmpty())
            sessions.update(session, false)
            session.isActive = true
            sessions.update(session, true)
            sessions.update(session, false)
            assertTrue(sessions.activeTokens().isEmpty())
        } finally { session.release() }
    }

    @Test fun delayedWindowFocusMountsOnePanelAndSessionLossRestoresNativePlayer() {
        val owner = Robolectric.buildActivity(Activity::class.java).setup().windowFocusChanged(false)
        val activity = owner.get()
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        val root = RelativeLayout(activity).apply {
            id = 0x7f0929e9
            addView(RelativeLayout(activity).apply { id = 0x7f092a36 })
        }
        activity.setContentView(root)
        val content = activity.findViewById<FrameLayout>(android.R.id.content)
        val session = MediaSession(activity, "local")
        val host = shadowOf(session.controller)
        val route = Route().apply { expanded = true }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val surface = HostSurface(activity, activity.resources, route, scope,
            LyricsRepository { _, _ -> error("No external requests") },
            { throw it })
        val connection = PlaybackConnection(surface::update)
        try {
            Options(netease = false).save(activity)
            host.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "测试")
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "local")
                .putString("lyrics", "[00:01.00]一\n[00:04.00]二").build())
            host.setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 1500, 1f)
                .setActions(PlaybackState.ACTION_PLAY).build())
            surface.start()
            connection.attach(AndroidPlaybackPort(session.controller, true))
            assertFalse(ShadowDialog.getLatestDialog()?.isShowing == true)
            // The native player is hidden before its first draw, never mid-entrance.
            assertEquals(View.INVISIBLE, root.visibility)
            owner.windowFocusChanged(true)
            shadowOf(Looper.getMainLooper()).idle()
            val slot = content.getChildAt(0)
            assertEquals(View.INVISIBLE, root.visibility)
            assertFalse(ShadowDialog.getLatestDialog()?.isShowing == true)
            // Rotation belongs to the shared window policy and not to player attachment.
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_LOCKED, activity.requestedOrientation)
            connection.refresh()
            assertSame(slot, content.getChildAt(0))
            slot.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            slot.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
            assertFalse(route.expanded)
            assertTrue(slot.isShown)
            host.executeOnSessionDestroyed()
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(slot.parent)
            assertTrue(root.isShown)
            assertFalse(activity.isFinishing)
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_LOCKED, activity.requestedOrientation)
            assertTrue(host.callbacks.isEmpty())
        } finally {
            connection.detach()
            surface.close()
            assertFalse(scope.isActive)
            session.release()
            owner.pause().stop().destroy()
        }
    }

    @Test fun preHiddenNativePlayerIsRestoredWhenTheReplacementNeverMounts() {
        val owner = Robolectric.buildActivity(Activity::class.java).setup().windowFocusChanged(false)
        val activity = owner.get()
        val root = RelativeLayout(activity).apply {
            id = 0x7f0929e9
            addView(RelativeLayout(activity).apply { id = 0x7f092a36 })
        }
        activity.setContentView(root)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val surface = HostSurface(activity, activity.resources, Route(), scope,
            LyricsRepository { _, _ -> error("No external requests") }, { throw it })
        try {
            surface.start()
            // Without window focus the mount stays pending; the native player is already
            // hidden so the entrance animation cannot flash it.
            assertEquals(View.INVISIBLE, root.visibility)
            owner.windowFocusChanged(false)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1, (activity.findViewById<FrameLayout>(android.R.id.content)).childCount)
        } finally {
            surface.close()
        }
        assertEquals(View.VISIBLE, root.visibility)
        assertTrue(root.isShown)
        owner.pause().stop().destroy()
    }

    @Test fun routesFollowOnlyTheRecreatedWindowAndDoNotSurviveProcessDeath() {
        val first = Robolectric.buildActivity(Activity::class.java).setup()
        val second = Robolectric.buildActivity(Activity::class.java).setup()
        val restored = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val routes = PlayerRoutes()
            val lyrics = routes.bind(first.get()).apply { expanded = true; playback = true }
            val original = routes.bind(second.get()).apply { native = true }
            val one = Bundle().also { routes.save(first.get(), it) }
            val two = Bundle().also { routes.save(second.get(), it) }
            assertEquals(1, one.size())
            assertEquals(1, two.size())
            val restarted = PlayerRoutes()
            restarted.restore(restored.get(), one)
            assertNull(restarted[restored.get()])
            lyrics.expanded = false
            routes.restore(restored.get(), one)
            assertNotSame(lyrics, routes[restored.get()])
            assertFalse(routes[restored.get()]?.playback == true)
            assertTrue(routes[restored.get()]?.expanded == true)
            assertFalse(routes[restored.get()]?.native == true)
            routes.restore(first.get(), two)
            val fallback = routes[first.get()]
            assertNotSame(original, fallback)
            assertTrue(routes[first.get()]?.native == true)
            routes.restore(first.get(), one) // Already consumed by the other window.
            assertSame(fallback, routes[first.get()])
        } finally {
            first.pause().stop().destroy()
            second.pause().stop().destroy()
            restored.pause().stop().destroy()
        }
    }

    @Test fun privateComposeStateRestoresOnRemountWithoutChangingHostViewOwners() {
        val owner = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = owner.get()
        val parent = activity.findViewById<FrameLayout>(android.R.id.content)
        val host = parent.findViewTreeLifecycleOwner()
        var state: Bundle? = null
        try {
            repeat(2) { pass ->
                val layer = ModuleLayer(activity, activity.resources, state) { throw it }
                try {
                    lateinit var control: MutableIntState
                    layer.render { control = rememberSaveable { mutableIntStateOf(0) } }
                    parent.addView(layer.view, -1, 80)
                    assertEquals(if (pass == 0) 0 else 128, control.intValue)
                    control.intValue = 128
                    layer.setResumed(false)
                    assertEquals(Lifecycle.State.STARTED, layer.lifecycle.currentState)
                    state = checkNotNull(layer.saveState())
                    assertSame(host, parent.findViewTreeLifecycleOwner())
                } finally { layer.close() }
            }
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun pausedVisiblePlayerKeepsItsSlotAndRebindsWhenHostReplacesContent() {
        val owner = Robolectric.buildActivity(Activity::class.java).setup().windowFocusChanged(true)
        val activity = owner.get()
        val parent = activity.findViewById<FrameLayout>(android.R.id.content)
        fun newRoot() = RelativeLayout(activity).apply {
            id = 0x7f0929e9
            addView(RelativeLayout(activity).apply { id = 0x7f092a36 })
        }
        val old = newRoot()
        activity.setContentView(old)
        Options(netease = false, motion = false).save(activity)
        val route = Route().apply { expanded = true }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val surface = HostSurface(activity, activity.resources, route, scope,
            LyricsRepository { _, _ -> error("No external requests") }, { throw it })
        try {
            surface.start()
            surface.update(TrackSnapshot(Selection(1, 1, "42"), Sample(Media("42", "测试", null, 60_000L,
                songId = 42L), null, ClockAnchor(0L, null, 0f, Transport.PAUSED), emptySet())))
            val initial = parent.getChildAt(0) as FrameLayout
            val layer = checkNotNull(initial.getChildAt(0).findViewTreeLifecycleOwner())
            owner.windowFocusChanged(false)
            surface.setResumed(false)
            assertSame(initial, parent.getChildAt(0))
            assertEquals(Lifecycle.State.STARTED, layer.lifecycle.currentState)
            surface.setResumed(true)
            owner.windowFocusChanged(true)
            assertEquals(Lifecycle.State.RESUMED, layer.lifecycle.currentState)
            val next = newRoot()
            activity.setContentView(next)
            activity.window.decorView.viewTreeObserver.dispatchOnGlobalLayout()
            assertEquals(Lifecycle.State.DESTROYED, layer.lifecycle.currentState)
            assertNull(initial.parent)
            assertEquals(View.VISIBLE, old.visibility)
            assertEquals(View.INVISIBLE, next.visibility)
            assertEquals(2, parent.childCount)
            assertSame(next, parent.getChildAt(1))
            assertTrue(route.expanded)
            surface.close()
            assertEquals(1, parent.childCount)
            assertTrue(next.isShown)
        } finally {
            surface.close()
            Options().save(activity)
            owner.pause().stop().destroy()
        }
    }

    @Test fun androidParserProjectsTtmlOnWorkerWithoutHostXmlServices() = runBlocking {
        val xml = """<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="1s" end="4s">
            <span begin="1s" end="2s">歌</span><span begin="2s" end="4s">词</span>
            </p></div></body></tt>"""
        val repo = LyricsRepository { _, _ -> error("No network") }
        val result = repo.load(null, xml, false, false, true, false) as LyricsState.Timed
        val line = result.document.groups.single().mainLine
        assertEquals("歌词", line.mainText.trim())
        assertEquals(1000L, line.sourceStartTimeMs)
        assertEquals(2, line.words.count { it.text.isNotBlank() })
    }
}
