package com.redstar.redefinencm

import android.app.Presentation
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.os.SystemClock
import android.view.MotionEvent
import android.view.PixelCopy
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.test.platform.app.InstrumentationRegistry
import com.leejlredstar.redefinencm.kmp.ui.theme.RedefineNCMTheme
import com.redstar.redefinencm.lyrics.LyricsRepository
import com.redstar.redefinencm.lyrics.LyricsState
import com.redstar.redefinencm.playback.*
import com.redstar.redefinencm.ui.PlayerScreen
import com.redstar.settings.LAUNCHER
import com.redstar.settings.ModuleActivity
import com.redstar.settings.request
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Private, own-content-only display. Never mirror the phone or alter the user's rotation lock. */
class PlayerDisplayTest {
    private class Owner : SavedStateRegistryOwner {
        override val lifecycle = LifecycleRegistry(this)
        private val controller = SavedStateRegistryController.create(this)
        override val savedStateRegistry get() = controller.savedStateRegistry
        init {
            controller.performAttach()
            controller.performRestore(null)
            lifecycle.currentState = Lifecycle.State.RESUMED
        }
    }

    @Test fun widePlayerShowsOneTransportAndTapsTheSourceTimestamp() = checkPlayer(900, 430)

    @Test fun unfoldedLandscapeScrollsPastBothEdges() = checkPlayer(2364, 1672, densityDpi = 440)

    @Test fun portraitDeckAndLyricsShareFourSongActions() = checkPlayer(390, 844)

    @Test fun standaloneModuleResolvesBothRoutesAndReadsPlayerAndTabSettings() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val pm = app.packageManager
        val pkg = app.packageName
        val settings = ModuleActivity::class.java.name
        val manager = Intent("com.redstar.lsposed.action.MODULE_SETTINGS").setPackage(pkg)
        val lsposed = Intent(Intent.ACTION_MAIN).setPackage(pkg).addCategory("de.robv.android.xposed.category.MODULE_SETTINGS")
        for (intent in listOf(manager, lsposed)) {
            val activity = requireNotNull(pm.queryIntentActivities(intent, PackageManager.GET_META_DATA).single().activityInfo)
            assertEquals(settings, activity.name)
            assertTrue(activity.exported)
            assertEquals(1, requireNotNull(activity.metaData).getInt("com.redstar.lsposed.API"))
        }
        val alias = ComponentName(pkg, "$pkg.RedStarLauncher")
        assertEquals(settings, pm.getActivityInfo(alias, PackageManager.MATCH_DISABLED_COMPONENTS).targetActivity)
        val launcher = Intent(Intent.ACTION_MAIN).setPackage(pkg).addCategory(Intent.CATEGORY_LAUNCHER)
        val visible = pm.queryIntentActivities(launcher, 0).any { it.activityInfo?.name == alias.className }
        // Read the same provider as the standalone activity; leave real switches and the alias untouched.
        val rows = request(app, pkg).rows.associateBy { it.key }
        assertEquals(visible.toString(), rows.getValue(LAUNCHER).value)
        for (key in listOf("player", "lyrics", "motion")) assertEquals("toggle", rows.getValue(key).type)
        val mode = rows.getValue("tabs.mode")
        assertEquals("choice", mode.type)
        assertEquals(setOf("allow", "deny"), mode.options.map { it.first }.toSet())
    }

    /** Opt in on a dedicated device with the signed client installed and LSPosed configured.
     * The operator starts the client normally. Never launch it, change options or play audio here. */
    @Test fun officialHostAcknowledgesTheSettingsPage() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("checkHost") == "true")
        val runner = InstrumentationRegistry.getInstrumentation()
        val app = runner.targetContext
        val hostUid = app.packageManager.getPackageUid(HOST_CODE, 0)
        val page = request(app, app.packageName)
        assertEquals("No read grant: ${page.status}", PackageManager.PERMISSION_GRANTED,
            app.checkUriPermission(settingsUri, -1, hostUid, READ_SETTINGS))
        assertEquals(PackageManager.PERMISSION_DENIED, app.checkUriPermission(settingsUri, -1,
            hostUid, Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
        val prefs = app.getSharedPreferences("ncm.sync", android.content.Context.MODE_PRIVATE)
        val snapshot = SettingsSnapshot(app)
        val received = java.util.concurrent.CountDownLatch(1)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "received" && snapshot.received == snapshot.revision) received.countDown()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        try {
            if (snapshot.received != snapshot.revision) {
                runner.sendStatus(1, android.os.Bundle().apply { putString("stream", "Ready for official host launch\n") })
                assertTrue("Waiting for a host report", received.await(35, TimeUnit.SECONDS))
            }
            assertEquals("网易云已读取设置", request(app, app.packageName).status)
            // Instrumentation stops the provider process immediately after the last assertion.
            // Drain pending apply() writes without changing any preferences before it does so.
            assertTrue(prefs.edit().commit())
        } finally {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    private fun checkPlayer(width: Int, height: Int, densityDpi: Int = 160) {
        val portrait = height > width
        val unfolded = densityDpi == 440
        val expanded = mutableStateOf(false)
        val nativeRequested = LinkedBlockingQueue<Boolean>()
        val artwork = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888).also {
            val canvas = Canvas(it)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(90f, 0f, 350f, 480f, 0xff1b2449.toInt(), 0xff0e8291.toInt(), Shader.TileMode.CLAMP)
            canvas.drawPaint(paint)
            paint.shader = null
            paint.color = 0xffffd083.toInt()
            canvas.drawCircle(289f, 181f, 77f, paint)
            paint.color = 0xff133d4f.toInt()
            canvas.drawCircle(60f, 630f, 380f, paint)
            paint.color = 0xff0f2d42.toInt()
            canvas.drawCircle(475f, 572f, 300f, paint)
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val selection = Selection(1, 1, "test")
        val sample = Sample(Media("test", "Night Crossing", "Northbound", 60_000), 1,
            ClockAnchor(6_000, SystemClock.elapsedRealtime(), 1f, Transport.PAUSED), Action.entries.toSet())
        val track = TrackSnapshot(selection, sample)
        val displayed = mutableStateOf(track)
        val buttons = mutableStateOf(PageButtons(selection, false, PlayMode.LIST_LOOP, true, true, true, true))
        val taps = LinkedBlockingQueue<PageAction>()
        val position = mutableStateOf<Long?>(6_000)
        // Enough local lines to exercise both physical edges, the footer and a wrapped group.
        val text = if (unfolded) """
            [00:00.00]暮色落下来
            [00:00.60]沿着旧堤岸
            [00:01.20]看见远处的白帆
            [00:01.80]晚霞染红了海面
            [00:02.40]一只海鸟飞过
            [00:03.00]渡口的灯亮了
            [00:04.00]风从水面吹来
            [00:07.00]船向北方开
            [00:10.00]月亮落在身后
            [00:13.00]穿过山间的雾
            [00:16.00]我们等到潮水漫过石阶
            [00:19.00]远处亮起了星星
            [00:22.00]在港湾的另一头
            [00:25.00]回头望见岸边最后一盏微微亮起的灯
            [00:28.00]一切都安静了
        """.trimIndent() else "[00:01.00]渡口的灯亮了\n[00:04.00]风从水面吹来\n[00:07.00]船向北方开\n[00:10.00]月亮落在身后"
        val lyrics = runBlocking {
            LyricsRepository { _, _ -> error("No network") }.load(null, text,
                false, false, false, false) as LyricsState.Timed
        }
        val events = LinkedBlockingQueue<Triple<Selection, Action, Long?>>()
        val manager = checkNotNull(app.getSystemService(DisplayManager::class.java))
        ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2).use { sink ->
            sink.setOnImageAvailableListener({ it.acquireLatestImage()?.close() },
                android.os.Handler(app.mainLooper))
            val display = checkNotNull(manager.createVirtualDisplay("Player UI test", width, height, densityDpi,
                sink.surface, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION))
            var window: Presentation? = null
            var owner: Owner? = null
            lateinit var view: ComposeView
            try {
                instrumentation.runOnMainSync {
                    val panel = Presentation(app, display.display)
                    window = panel
                    val lifecycle = Owner()
                    owner = lifecycle
                    view = ComposeView(panel.context).apply {
                        setViewTreeLifecycleOwner(lifecycle)
                        setViewTreeSavedStateRegistryOwner(lifecycle)
                        setContent {
                            RedefineNCMTheme {
                                PlayerScreen(displayed.value, artwork, lyrics, position, expanded.value,
                                    motion = unfolded, showLyrics = true, onFullLyrics = { expanded.value = it },
                                    onClose = { fail("Unexpected close") }, onRetry = { fail("Unexpected lyric retry") },
                                    onAction = { key, action, target -> events.add(Triple(key, action, target)) },
                                    onOriginal = { nativeRequested.add(true) }, buttons = buttons.value,
                                    onPageAction = { taps.add(it) })
                            }
                        }
                    }
                    panel.setContentView(view)
                    panel.show()
                }
                val boxes = mutableMapOf<String, MutableList<Rect>>()
                val activeLyrics = mutableMapOf<String, Rect>()
                fun visit(node: SemanticsNode) {
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach {
                        val label = it.removeSuffix("（已静音）")
                        val bounds = node.boundsInRoot
                        if (!bounds.isEmpty) {
                            boxes.getOrPut(label) { mutableListOf() }.add(bounds)
                            if (node.config.getOrNull(SemanticsProperties.Selected) == true) activeLyrics[label] = bounds
                        }
                    }
                    node.config.getOrNull(SemanticsProperties.Text)?.forEach {
                        // Only the waiting-for-session button has text; the header uses an icon.
                        if (it.text == "本次使用原播放器" && !node.boundsInRoot.isEmpty) {
                            boxes.getOrPut("原生回退按钮") { mutableListOf() }.add(node.boundsInRoot)
                        }
                    }
                    node.children.forEach(::visit)
                }
                fun snapshot() = instrumentation.runOnMainSync {
                    boxes.clear()
                    activeLyrics.clear()
                    val root = view.getChildAt(0) as? RootForTest
                    root?.semanticsOwner?.unmergedRootSemanticsNode?.let(::visit)
                }
                fun await(vararg labels: String) {
                    val deadline = SystemClock.uptimeMillis() + 5_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        snapshot()
                        if (labels.all { it in boxes }) return
                        SystemClock.sleep(50)
                    }
                    fail("Missing ${labels.toList()} in ${view.width}x${view.height}: $boxes")
                }
                fun single(label: String) = checkNotNull(boxes[label]?.singleOrNull()) {
                    "Expected a single $label in ${view.width}x${view.height}: $boxes"
                }
                fun awaitActiveLine(line: String, centerY: Float? = null): Rect {
                    val deadline = SystemClock.uptimeMillis() + 5_000
                    var arrived = false
                    while (SystemClock.uptimeMillis() < deadline) {
                        snapshot()
                        val rect = activeLyrics[line]
                        if (rect != null && centerY == null) return rect
                        // A spring can cross its destination before settling. Do not mistake the
                        // first visible or partially clipped frame of the entrance for its rest Y.
                        val near = rect != null && centerY != null && kotlin.math.abs(rect.center.y - centerY) <= 1f
                        if (near && arrived) return checkNotNull(rect)
                        arrived = near
                        SystemClock.sleep(50)
                    }
                    throw AssertionError("Expected active line $line in ${width}x$height: $activeLyrics")
                }
                fun checkLiveLyrics() {
                    val coverCenter = if (unfolded) single("Night Crossing 的封面").center.y else null
                    val originalCenter = awaitActiveLine("风从水面吹来", coverCenter).center.y
                    val thirdBefore = single("船向北方开").center.y
                    // Cross the boundary on an ordinary forward tick, not a synthetic seek.
                    instrumentation.runOnMainSync { position.value = 7_150L }
                    val thirdAfter = awaitActiveLine("船向北方开", originalCenter).center.y
                    assertTrue("Playback progress must scroll the next line into place", thirdAfter < thirdBefore)
                    assertEquals(originalCenter, thirdAfter, 2f)
                    instrumentation.runOnMainSync { position.value = 6_050L }
                    assertEquals(originalCenter, awaitActiveLine("风从水面吹来", originalCenter).center.y, 2f)
                    assertTrue(events.isEmpty()) // A host time update never dispatches transport.
                }
                fun tap(label: String, longPress: Boolean = false) {
                    val point = single(label).center
                    val down = SystemClock.uptimeMillis()
                    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        if (longPress && action == MotionEvent.ACTION_UP) {
                            // Wait for the long-press handler before releasing the physical gesture.
                            assertEquals(PageAction.SHUFFLE_SETTINGS, taps.poll(5, TimeUnit.SECONDS))
                        }
                        instrumentation.runOnMainSync {
                            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
                            try { view.dispatchTouchEvent(event) } finally { event.recycle() }
                        }
                    }
                    // The player may be animating indefinitely. Each caller awaits the specific
                    // callback or next semantic state with a timeout instead of global idleness.
                }
                fun capture(name: String) {
                    if (InstrumentationRegistry.getArguments().getString("capture") != "true") return
                    // Only this test-owned window with local fixtures, never the physical display.
                    SystemClock.sleep(500)
                    val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    val result = LinkedBlockingQueue<Int>()
                    PixelCopy.request(checkNotNull(window?.window), image, { result.add(it) }, android.os.Handler(app.mainLooper))
                    assertEquals(PixelCopy.SUCCESS, result.poll(3, TimeUnit.SECONDS))
                    File(app.cacheDir, "$name.png").outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                }
                fun checkActions(island: Boolean) {
                    val labels = listOf("喜欢", "播放队列", "评论", "列表循环")
                    await(*labels.toTypedArray())
                    if (island) assertTrue(labels.map(::single).zipWithNext().all { (a, b) -> a.right <= b.left })
                    labels.zip(PageAction.entries).forEach { (label, expected) ->
                        tap(label)
                        assertEquals(expected, taps.poll(3, TimeUnit.SECONDS))
                    }
                    assertTrue(taps.isEmpty() && events.isEmpty())
                    instrumentation.runOnMainSync {
                        buttons.value = buttons.value.copy(favorite = true, mode = PlayMode.SHUFFLE,
                            canOpenShuffleSettings = true)
                    }
                    await("已喜欢", "随机播放")
                    tap("随机播放", longPress = true)
                    assertTrue("release must not cycle mode", taps.isEmpty())
                    tap("随机播放")
                    assertEquals(PageAction.MODE, taps.poll(3, TimeUnit.SECONDS))
                    assertTrue(taps.isEmpty() && events.isEmpty())
                }
                if (portrait) {
                    await("正在播放", "播放进度", "歌词", "播放")
                    capture("deck")
                    tap("播放")
                    assertEquals(Triple(selection, Action.PLAY, null), events.poll(3, TimeUnit.SECONDS))
                    tap("歌词")
                    await("正在播放歌词", "收起歌词", "收起播放控制", "风从水面吹来")
                    checkLiveLyrics()
                    checkActions(island = true)
                    capture("lyrics")
                    tap("收起播放控制")
                    await("Night Crossing，播放控制", "船向北方开")
                    tap("船向北方开")
                    assertEquals(Triple(selection, Action.SEEK, 7_000L), events.poll(3, TimeUnit.SECONDS))
                    await("Night Crossing，播放控制")
                    tap("Night Crossing，播放控制")
                    await("收起播放控制", "已喜欢", "随机播放")
                    tap("收起歌词")
                    await("收起播放页", "已喜欢", "随机播放")
                    tap("随机播放", longPress = true)
                    assertTrue(taps.isEmpty() && events.isEmpty())
                } else {
                    await("船向北方开", "播放进度")
                    val pane = single("歌词")
                    assertTrue(single("播放").right <= pane.left)
                    assertTrue(single("播放进度").right <= pane.left)
                    assertTrue(pane.contains(single("船向北方开").center))
                    checkLiveLyrics()
                    checkActions(island = false)
                    capture(if (unfolded) "unfolded" else "wide")
                    if (unfolded) {
                        val active = awaitActiveLine("风从水面吹来")
                        val pitch = single("船向北方开").center.y - active.center.y
                        val cover = single("Night Crossing 的封面")
                        assertEquals(0f, pane.top, 1f)
                        assertEquals(view.height.toFloat(), pane.bottom, 1f)
                        assertEquals(cover.center.y, active.center.y, 2f)
                        assertTrue("Unexpected line pitch: $pitch", pitch in 132f..165f)
                        assertTrue("No text below the footer", single("在港湾的另一头").bottom > single("播放队列").bottom)
                        instrumentation.sendStatus(1, android.os.Bundle().apply {
                            putString("stream", "Lyrics: ${pane.height}px, pitch ${pitch}px, focus ${active.center.y}px, cover ${cover.center.y}px\n")
                        })
                        instrumentation.runOnMainSync { position.value = 25_400L }
                        val wrapped = awaitActiveLine("回头望见岸边最后一盏微微亮起的灯", cover.center.y)
                        assertTrue("Expected two wrapped rows: $wrapped", wrapped.height > 1.5f * pitch)
                        assertTrue(single("在港湾的另一头").bottom <= wrapped.top + 1f)
                        assertTrue(wrapped.bottom <= single("一切都安静了").top + 1f)
                        instrumentation.runOnMainSync { position.value = 6_050L }
                        awaitActiveLine("风从水面吹来", cover.center.y)
                        if (InstrumentationRegistry.getArguments().getString("captureMotion") == "true") {
                            captureLyricMotion(checkNotNull(window), width, height) { time ->
                                instrumentation.runOnMainSync { position.value = time }
                            }
                            instrumentation.runOnMainSync { position.value = 6_050L }
                            awaitActiveLine("风从水面吹来", cover.center.y)
                        }
                    }
                    tap("船向北方开")
                    assertEquals(Triple(selection, Action.SEEK, 7_000L), events.poll(3, TimeUnit.SECONDS))
                }
                assertTrue(events.isEmpty())
                assertTrue(nativeRequested.isEmpty())
                await("本次使用原播放器")
                assertFalse("设置" in boxes)
                assertFalse("原生回退按钮" in boxes)
                tap("本次使用原播放器")
                assertTrue(nativeRequested.poll(3, TimeUnit.SECONDS) == true)
                assertTrue(nativeRequested.isEmpty() && events.isEmpty() && taps.isEmpty())
                val page = Selection(-1, 1, null)
                val playingButtons = buttons.value
                instrumentation.runOnMainSync {
                    displayed.value = TrackSnapshot(page, Sample(
                        Media(null, "测试歌曲", "测试艺人", 60_000), null,
                        ClockAnchor(4_500, null, 0f, Transport.UNKNOWN), emptySet()))
                }
                await("原生回退按钮")
                assertFalse("播放" in boxes || "暂停" in boxes)
                instrumentation.runOnMainSync {
                    buttons.value = PageButtons(page, null, PlayMode.LIST_LOOP, false, true, false, true,
                        controller = Selection(2, 1, null))
                }
                await("原生回退按钮", "播放队列", "列表循环", "喜欢", "评论")
                if (!portrait) {
                    assertTrue(single("列表循环").right <= single("原生回退按钮").left)
                    assertTrue(single("喜欢").left >= single("原生回退按钮").right)
                }
                tap("播放队列")
                assertEquals(PageAction.QUEUE, taps.poll(3, TimeUnit.SECONDS))
                tap("列表循环")
                assertEquals(PageAction.MODE, taps.poll(3, TimeUnit.SECONDS))
                tap("原生回退按钮")
                assertTrue(nativeRequested.poll(3, TimeUnit.SECONDS) == true)
                instrumentation.runOnMainSync {
                    displayed.value = track
                    buttons.value = playingButtons
                }
                await("播放", "播放进度", "本次使用原播放器")
                assertFalse("原生回退按钮" in boxes)
                assertTrue(nativeRequested.isEmpty() && events.isEmpty() && taps.isEmpty())
            } finally {
                try {
                    instrumentation.runOnMainSync {
                        window?.dismiss()
                        owner?.lifecycle?.currentState = Lifecycle.State.DESTROYED
                    }
                } finally { display.release() }
            }
        }
    }

    /** Opt-in silent evidence from this test's private surface only, never the device display.
     * Stream the samples to disk so capturing a long transition only needs one bitmap. */
    private fun captureLyricMotion(panel: Presentation, width: Int, height: Int, tick: (Long) -> Unit) {
        val output = File(panel.context.cacheDir, "lyric-motion.zip")
        val image = Bitmap.createBitmap(width / 2, height / 2, Bitmap.Config.ARGB_8888)
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val result = LinkedBlockingQueue<Int>()
        java.util.zip.ZipOutputStream(output.outputStream().buffered()).use { frames ->
            frames.setLevel(0)
            val start = SystemClock.uptimeMillis()
            while (true) {
                val elapsed = SystemClock.uptimeMillis() - start
                if (elapsed > 5_200) break
                // Cross the 7s and 10s boundaries on ordinary clock samples rather than seeks.
                tick(6_450L + elapsed)
                PixelCopy.request(checkNotNull(panel.window), image, { result.add(it) }, handler)
                assertEquals(PixelCopy.SUCCESS, result.poll(3, TimeUnit.SECONDS))
                frames.putNextEntry(java.util.zip.ZipEntry("$elapsed.jpg"))
                assertTrue(image.compress(Bitmap.CompressFormat.JPEG, 94, frames))
                frames.closeEntry()
                val remaining = 33L - (SystemClock.uptimeMillis() - start - elapsed)
                if (remaining > 0) SystemClock.sleep(remaining)
            }
        }
    }
}
