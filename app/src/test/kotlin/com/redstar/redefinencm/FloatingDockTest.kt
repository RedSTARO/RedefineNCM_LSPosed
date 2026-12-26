package com.redstar.redefinencm

import android.animation.ValueAnimator
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RelativeLayout
import androidx.core.graphics.ColorUtils
import androidx.viewpager2.widget.ViewPager2
import com.facebook.react.views.scroll.ReactScrollView
import com.facebook.react.views.view.ReactViewGroup
import com.netease.cloudmusic.dsl.container.view.MixContainerRecyclerView
import com.netease.cloudmusic.main.hint.BottomTabGuideBubbleContainer
import com.netease.cloudmusic.module.minibar.widget.MiniBarContainer
import com.netease.cloudmusic.theme.ui.NavigationTabLayout
import com.netease.cloudmusic.ui.HackyDrawerLayout
import com.netease.cloudmusic.ui.topheader.TopHeaderLayout
import com.reactnativepagerview.NestedScrollableHost
import com.shopify.reactnative.flash_list.AutoLayoutView
import java.time.Duration
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w800dp-h840dp-mdpi")
class FloatingDockTest {
    @Before fun hostIds() {
        applyHostIdFixtures()
    }

    @Test fun placementFitsSafeInsetsPhoneAndWideWindows() {
        val phone = requireNotNull(dockPlacement(375, 800, 1f, 1f, 5, 0, 0, 24))
        assertEquals(DockPlacement(351, 12, 12, 32, 24), phone)
        val wide = requireNotNull(dockPlacement(800, 840, 1f, 1f, 5, 18, 24, 0))
        assertEquals(DockPlacement(420, 30, 344, 8), wide)
        assertTrue(wide.moves)
        val largeText = requireNotNull(dockPlacement(600, 800, 1f, 2f, 5, 0, 0, 0))
        assertFalse(largeText.moves)
        assertTrue(largeText.width >= 560)
        assertNull(dockPlacement(375, 800, 1f, 2f, 5, 0, 0, 0))
        assertNull(dockPlacement(960, 240, 1f, 1f, 5, 0, 0, 24))
    }

    @Test fun nativeViewsFitInPlaceAndRestoreWithoutResettingNativeState() = withHost { h ->
        h.dock.resume()
        assertEquals(800, h.nav.width) // Off by default.
        h.enable(true)
        val width = h.nav.width
        val x = h.nav.translationX
        val lift = (h.nav.layoutParams as RelativeLayout.LayoutParams).bottomMargin
        assertTrue(width in 280 until 800)
        assertTrue(lift >= 8)
        assertTrue(x > 0f && x + width < h.root.width)
        assertEquals(x, h.mini.translationX, 0f)
        assertEquals(width, h.mini.width)
        assertEquals(width, h.background.width)
        assertEquals(x, h.background.translationX, 0f)
        assertEquals(h.nav.bottom, h.background.bottom)
        assertEquals(h.divider.bottom, h.nav.top)
        assertEquals(h.stack.bottom, h.nav.top)
        assertEquals(h.root.height, h.pager.bottom)
        assertTrue(h.pager.bottom > h.nav.bottom)
        assertEquals(54 + lift, h.feed.paddingBottom)
        assertFalse(h.feed.clipToPadding)
        assertEquals(800, h.pager.width)
        assertSame(h.root, h.nav.parent)
        assertSame(h.stack, h.mini.parent)
        assertSame(h.originalBackground, h.nav.background)
        assertSame(h.firstTab, h.nav.getChildAt(0))
        assertTrue(h.firstTab.isSelected)
        assertEquals("native first tab", h.firstTab.contentDescription)

        // Native player-return animation owns Y; dynamic tabs can change native sizing.
        h.nav.translationY = 14f
        h.stack.translationY = 10f
        h.nav.layoutParams.height = 70
        h.header.setPadding(0, 0, 0, 70)
        h.arrange()
        assertEquals(0, h.header.paddingBottom)
        assertEquals(70 + lift, h.feed.paddingBottom)
        h.enable(false)
        assertEquals(800, h.nav.width)
        assertEquals(800, h.mini.width)
        assertEquals(70, h.nav.height)
        assertEquals(70, h.header.paddingBottom)
        assertEquals(0, h.feed.paddingBottom)
        assertTrue(h.feed.clipToPadding)
        assertEquals(0, (h.nav.layoutParams as RelativeLayout.LayoutParams).bottomMargin)
        assertEquals(0f, h.nav.translationX, 0f)
        assertEquals(14f, h.nav.translationY, 0f)
        assertEquals(10f, h.stack.translationY, 0f)
    }

    @Test fun originalViewsShareOuterRoundCornersWithoutChangingTheSeamOrDrawables() = withHost { h ->
        h.useInlineMiniShadow()
        val original = h.nav.outlineProvider
        val miniBackground = h.miniRow.background
        h.dock.resume()
        h.enable(true)

        fun shape(view: View): Rect {
            assertTrue(view.clipToOutline)
            val outline = Outline().also { view.outlineProvider.getOutline(view, it) }
            assertTrue(outline.canClip())
            assertEquals(24f, outline.radius, 0f)
            return Rect().also { assertTrue(outline.getRect(it)) }
        }
        val width = h.nav.width
        assertEquals(Rect(0, -49, width, 54), shape(h.nav))
        assertEquals(Rect(0, 20, width, 123), shape(h.mini))
        assertEquals(Rect(0, -49, width, 54), shape(h.background))
        assertSame(h.originalBackground, h.nav.background)
        assertSame(miniBackground, h.miniRow.background)
        assertSame(h.mini, h.miniRow.parent)

        h.mini.visibility = View.GONE
        h.arrange()
        assertFalse(h.mini.clipToOutline)
        assertEquals(Rect(0, 0, width, 54), shape(h.nav))
        h.enable(false)
        assertFalse(h.nav.clipToOutline)
        assertFalse(h.background.clipToOutline)
        assertSame(original, h.nav.outlineProvider)
    }

    @Test fun roundingDoesNotOverwriteTheOriginalSkinOutline() = withHost { h ->
        h.nav.outlineProvider = ViewOutlineProvider.BOUNDS
        h.nav.clipToOutline = true
        h.dock.resume()
        h.enable(true)
        assertSame(ViewOutlineProvider.BOUNDS, h.nav.outlineProvider)
        assertNull(h.nav.foreground)
        assertNull(h.mini.foreground)
        h.enable(false)
        assertSame(ViewOutlineProvider.BOUNDS, h.nav.outlineProvider)
        assertTrue(h.nav.clipToOutline)
    }

    @Test fun floatingEdgePreservesSkinAndOnlyUsesTheTwoVisibleRows() = withHost { h ->
        val skin = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.WHITE, Color.GRAY))
        h.background.background = skin
        h.nav.background = null
        h.divider.visibility = View.GONE
        h.dock.resume()
        assertNull(h.nav.foreground)
        h.enable(true)
        val navRim = requireNotNull(h.nav.foreground)
        val miniRim = requireNotNull(h.mini.foreground)
        h.dock.pause()
        h.dock.resume()
        h.arrange()
        assertSame(navRim, h.nav.foreground)
        assertSame(miniRim, h.mini.foreground)
        assertSame(skin, h.background.background)
        assertNull(h.nav.background)
        assertNull(h.background.foreground)
        assertNull(h.divider.foreground)
        assertEquals(View.GONE, h.divider.visibility)
        h.mini.visibility = View.GONE
        h.arrange()
        assertSame(navRim, h.nav.foreground)
        assertNull(h.mini.foreground)
        h.enable(false)
        assertNull(h.nav.foreground)
        assertSame(skin, h.background.background)
    }

    @Test fun eitherNativeForegroundOwnsTheWholeRimAndSurvivesRestore() = withHost { h ->
        val skin = ColorDrawable(Color.TRANSPARENT)
        h.mini.foreground = skin
        h.dock.resume()
        h.enable(true)
        assertSame(skin, h.mini.foreground)
        assertNull(h.nav.foreground)
        h.mini.foreground = null
        h.arrange()
        assertNotNull(h.nav.foreground)
        assertNotNull(h.mini.foreground)
        h.nav.foreground = skin
        h.arrange()
        assertNull(h.mini.foreground)
        assertSame(skin, h.nav.foreground)
        h.dock.close()
        assertSame(skin, h.nav.foreground)
    }

    @Test fun strokesAlignAcrossTheSeamAndContrastOnBothLightAndDarkSkins() = withHost { h ->
        h.useInlineMiniShadow()
        h.dock.resume()
        h.enable(true)
        // Capture the actual drawing commands even in Robolectric's non-rasterizing ARM mode.
        fun strokes(view: View, y: Int): List<Pair<RectF, Int>> {
            val result = mutableListOf<Pair<RectF, Int>>()
            requireNotNull(view.foreground).draw(object : Canvas() {
                override fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float,
                    rx: Float, ry: Float, paint: Paint) {
                    assertEquals(Paint.Style.STROKE, paint.style)
                    assertEquals(1f, paint.strokeWidth, 0f)
                    assertEquals(24f - left, rx, 0f)
                    assertEquals(rx, ry, 0f)
                    result += RectF(left, top + y, right, bottom + y) to paint.color
                }
            })
            return result
        }
        val lines = strokes(h.nav, h.mini.height)
        assertEquals(strokes(h.mini, 0), lines)
        assertEquals(listOf(RectF(0.5f, 20.5f, h.nav.width - 0.5f, 122.5f),
            RectF(1.5f, 21.5f, h.nav.width - 1.5f, 121.5f)), lines.map { it.first })
        for (base in listOf(Color.BLACK, Color.rgb(32, 32, 32), Color.GRAY, Color.WHITE)) {
            val (dark, light) = lines.map { ColorUtils.compositeColors(it.second, base) }
            assertTrue(ColorUtils.calculateContrast(light, dark) >= 3.0)
        }
        h.mini.visibility = View.GONE
        h.arrange()
        assertEquals(0.5f, strokes(h.nav, 0).first().first.top, 0f)
    }

    @Test fun landscapeUsesTheSpaceBesideTheDockWithoutBuryingTheLastItem() = withHost { h ->
        h.height = 540
        h.arrange()
        val formerBottom = h.pager.bottom
        h.feed.scrollTo(0, 10_000)
        val endBefore = h.feed.scrollY
        h.feed.scrollTo(0, 0)
        h.dock.resume()
        h.enable(true)
        assertEquals(540, h.pager.bottom)
        assertTrue(h.pager.bottom > formerBottom)
        assertTrue(h.nav.translationX > 100f)

        // The area that was the fixed black band is now genuinely touchable page content.
        h.tap(40f, formerBottom + 12f)
        h.finishMotion()
        assertEquals(1, h.contentClicks)
        assertEquals(12f, h.nav.translationX, 0f)
        h.feed.scrollTo(0, 10_000)
        assertEquals(endBefore + 8, h.feed.scrollY)
        val lastItemBottom = h.feedContent.height - h.naturalTail - h.feed.scrollY
        assertEquals(h.nav.top - h.naturalTail, lastItemBottom)
        assertTrue(lastItemBottom <= h.mini.top + h.stack.top)
    }

    @Test fun unsafeDoubleFlowKeepsItsViewportWithoutLeavingStalePadding() = withHost { h ->
        h.dock.resume()
        h.enable(true)
        h.tap(40f)
        h.finishMotion()
        val left = h.nav.translationX
        h.feed.doubleFlow = true
        h.arrange()
        assertTrue(h.nav.width < h.root.width)
        assertEquals(left, h.nav.translationX, 0f)
        // Unknown/loading scroll structure must not recreate the full-width band.
        assertEquals(0, h.header.paddingBottom)
        assertEquals(h.root.height, h.pager.bottom)
        assertEquals(0, h.feed.paddingBottom)
        assertTrue(h.dock.tracksTaps)
        h.feed.doubleFlow = false
        h.arrange()
        assertEquals(0, h.header.paddingBottom)
        assertEquals(left, h.nav.translationX, 0f)
    }

    @Test fun extraGuestGuideOnlyAddsScrollableClearanceWhilePresent() = withHost { h ->
        h.dock.resume()
        h.enable(true)
        assertEquals(54 + 8, h.feed.paddingBottom)
        h.guide.visibility = View.VISIBLE
        h.arrange()
        assertEquals(h.root.width, h.guide.width)
        assertEquals(0f, h.guide.translationX, 0f)
        assertEquals(h.root.height, h.pager.bottom)
        assertEquals(54 + 8 + h.stack.height, h.feed.paddingBottom)
        h.guide.visibility = View.GONE
        h.arrange()
        assertEquals(54 + 8, h.feed.paddingBottom)
    }

    @Test fun switchingToMineReservesOnlyTheTerminalListAndRestoresThePreviousPage() = withHost { h ->
        h.dock.resume()
        h.enable(true)
        val right = h.nav.translationX
        val (outer, list) = h.showMine()
        assertEquals(right, h.nav.translationX, 0f)
        assertEquals(h.root.height, h.pager.bottom)
        assertEquals(0, h.feed.paddingBottom)
        assertEquals(0, outer.paddingBottom)
        assertEquals(20 + 54 + 8, list.paddingBottom)
        assertFalse(list.clipToPadding)
        assertTrue(outer.clipToPadding)
        h.enable(false)
        assertEquals(20, list.paddingBottom)
        assertTrue(list.clipToPadding)
    }

    @Test fun movesOnTouchDownAndKeepsOriginalDispatchAndClickTargets() = withHost { h ->
        h.dock.resume()
        h.enable(true)
        val right = h.nav.translationX
        // Touching the other half moves the dock the moment the finger lands.
        val beforeTap = h.contentClicks
        h.tap(40f)
        h.finishMotion()
        val left = h.nav.translationX
        assertTrue(left < right)
        assertEquals(left, h.mini.translationX, 0f)
        assertEquals(beforeTap + 1, h.contentClicks)

        // The physical dock controls stay native and don't change sides.
        h.tap(left + 20, h.nav.top + 20f)
        h.tap(left + 20, h.stack.top + h.mini.top + 20f)
        h.finishMotion()
        assertEquals(left, h.nav.translationX, 0f)
        assertEquals(1, h.tabClicks)
        assertEquals(1, h.miniClicks)
        assertEquals(beforeTap + 1, h.contentClicks)

        // Touching the half it already occupies keeps it in place.
        h.tap(40f)
        h.finishMotion()
        assertEquals(left, h.nav.translationX, 0f)

        // Touching the right half brings it back.
        h.tap(750f)
        h.finishMotion()
        assertEquals(right, h.nav.translationX, 0f)
    }

    @Test fun theDockStartsMovingOnTouchDownBeforeAnyLift() = withHost { h ->
        h.dock.resume()
        h.enable(true)
        val right = h.nav.translationX
        h.touchDown(40f)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60))
        assertTrue("the dock must begin moving on touch-down", h.nav.translationX < right)
        h.finishMotion()
        assertEquals(h.nav.translationX, h.mini.translationX, 0f)
        assertEquals(h.nav.translationX, h.background.translationX, 0f)
    }

    @Test fun focusAndNativeOverlaysSuspendTapObservationWithoutFlashingBack() = withHost { h ->
        h.dock.resume()
        h.enable(true)
        h.tap(40f)
        h.finishMotion()
        val left = h.nav.translationX
        h.panel.visibility = View.VISIBLE
        h.tap(750f)
        h.panel.visibility = View.INVISIBLE
        val nearTap = FrameLayout.LayoutParams(100, 220, Gravity.TOP or Gravity.RIGHT)
        h.overlay.addView(View(h.activity), nearTap)
        h.arrange()
        h.tap(750f)
        h.overlay.removeAllViews()
        h.launchOverlay.addView(View(h.activity), FrameLayout.LayoutParams(nearTap))
        h.arrange()
        h.tap(750f)
        h.launchOverlay.removeAllViews()
        h.focus(false)
        h.tap(750f)
        h.focus(true)
        h.finishMotion()
        assertEquals(left, h.nav.translationX, 0f)

        h.dock.pause()
        assertEquals(left, h.nav.translationX, 0f)
        h.tap(750f)
        h.dock.resume()
        assertEquals(left, h.nav.translationX, 0f)
        h.width = 375
        h.arrange()
        val center = h.nav.translationX
        h.tap(330f)
        h.finishMotion()
        assertEquals(center, h.nav.translationX, 0f)
        assertEquals(375, h.root.width)
        assertEquals((375 - h.nav.width) / 2f, center, 1f)

        // Host switches to a native vertical rail. Don't overwrite its new layout.
        h.nav.orientation = LinearLayout.VERTICAL
        h.nav.layoutParams = RelativeLayout.LayoutParams(100, -1)
        h.arrange()
        assertEquals(100, h.nav.width)
        assertEquals(0f, h.nav.translationX, 0f)
        assertEquals(54, h.header.paddingBottom)
    }

    @Test fun unrelatedOverlaysDoNotSwallowRealTouchesAndNativeYOffsetsDoNotFreezeX() = withHost { h ->
        h.dock.resume()
        h.enable(true)
        val right = h.nav.translationX
        h.overlay.addView(View(h.activity), 40, 40)
        h.launchOverlay.addView(View(h.activity).apply { alpha = 0f }, -1, -1)
        h.nav.translationY = 0.5f
        h.arrange()

        h.tap(45f, flags = MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED)
        h.finishMotion()
        val left = h.nav.translationX
        assertTrue(left < right)
        assertEquals(0.5f, h.nav.translationY, 0f)
        assertEquals(1, h.contentClicks)

        // A system volume/touch overlay may mark the whole host window obscured while
        // the page still receives the gesture. The passive dock must follow anyway.
        h.tap(750f, flags = MotionEvent.FLAG_WINDOW_IS_OBSCURED)
        h.finishMotion()
        assertEquals(right, h.nav.translationX, 0f)
        h.tap(750f, flags = MotionEvent.FLAG_CANCELED)
        h.finishMotion()
        assertEquals(right, h.nav.translationX, 0f)
        assertEquals(0.5f, h.nav.translationY, 0f)
    }

    @Test fun scrollbarSizedColumnStillFindsTheNestedMinePager() = withHost { h ->
        val outer = ReactViewGroup(h.activity)
        val column = ReactViewGroup(h.activity)
        val host = NestedScrollableHost(h.activity)
        // Device layout reports 2364 px for the page and 2362 px for the RN column.
        outer.addView(column, ViewGroup.LayoutParams(798, 500))
        column.addView(host, ViewGroup.LayoutParams(798, 500))
        outer.layout(0, 0, 800, 500)
        column.layout(0, 0, 798, 500)
        host.layout(0, 0, 798, 500)
        assertSame(host, outer.findRnPager(7))
    }

    @Test fun aTapOpeningNativeUiRemembersItsSideBeforeFocusReturns() = withHost { h ->
        h.dock.resume()
        h.enable(true)
        val right = h.nav.translationX
        h.tap(45f, afterNativeUp = { h.focus(false) })
        h.focus(true)
        h.finishMotion()
        assertTrue(h.nav.translationX < right)
        assertEquals(1, h.contentClicks)
    }

    @Test fun theDockFollowsTheTouchedHalfOnTouchDown() = withHost { h ->
        h.dock.resume()
        h.enable(true)
        val right = h.nav.translationX
        // The side is decided by where the finger lands, not where it lifts or drags.
        h.tapDrift(60f, 320f)
        h.finishMotion()
        val left = h.nav.translationX
        assertTrue("a left landing must move the dock left", left < right)
        h.tapDrift(760f, 480f)
        h.finishMotion()
        assertEquals(right, h.nav.translationX, 0f)
    }

    @Test fun aRetiredShortcutIntentIsIgnoredAndFocusLossDoesNotDisarmTheMainDock() = withHost { h ->
        val activity = h.activity
        Options(floatingDock = true).save(activity)
        val runtime = HostRuntime(activity.application, activity.resources, ProcessSessions()).apply {
            floatingDockAvailable = true
        }
        try {
            val owner = activity.packageName
            activity.intent = Intent("$owner.REDEFINE_SETTINGS").setComponent(ComponentName(owner, MAIN_ACTIVITY))
            runtime.onActivityResumed(activity)
            assertEquals("$owner.REDEFINE_SETTINGS", activity.intent.action)
            h.arrange()
            val dock = requireNotNull(runtime.dockForTouch(activity))
            h.focus(false)
            assertSame(dock, runtime.dockForTouch(activity))
        } finally {
            runtime.onActivityDestroyed(activity)
        }
    }

    @Test fun fullWidthTabHintKeepsItsAnchorAndThenRestoresThePreviousSide() = withHost { h ->
        h.dock.resume()
        h.enable(true)
        h.tap(40f)
        h.finishMotion()
        val left = h.nav.translationX
        assertTrue(left > 0f)
        h.hintFrame.addView(View(h.activity), 44, 24)
        h.arrange()
        assertEquals(800, h.nav.width)
        assertNull(h.nav.foreground)
        assertNull(h.mini.foreground)
        assertEquals(0f, h.nav.translationX, 0f)
        assertFalse(h.dock.tracksTaps)
        h.hintFrame.removeAllViews()
        h.arrange()
        assertTrue(h.nav.width < 800)
        assertNotNull(h.nav.foreground)
        assertNotNull(h.mini.foreground)
        assertTrue(h.dock.tracksTaps)
        assertEquals(left, h.nav.translationX, 0f)
    }

    @Test fun retargetsFromTheCurrentPositionAndHonorsDisabledAnimators() = withHost { h ->
        // Robolectric otherwise advances its clock implicitly at every requested vsync.
        ShadowChoreographer.setPaused(true)
        try {
            h.dock.resume()
            h.enable(true)
            val right = h.nav.translationX
            h.tap(40f)
            val looper = shadowOf(Looper.getMainLooper())
            repeat(5) { looper.idleFor(Duration.ofMillis(16)) }
            val between = h.nav.translationX
            assertTrue("Expected an in-flight position in (12, $right), got $between", between > 12f && between < right)
            assertEquals(between, h.mini.translationX, 0f)
            h.tap(750f)
            assertEquals(between, h.nav.translationX, 0f)
            repeat(30) { looper.idleFor(Duration.ofMillis(16)) }
            assertEquals(right, h.nav.translationX, 0f)
            ReflectionHelpers.callStaticMethod<Void>(ValueAnimator::class.java, "setDurationScale",
                ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType, 0f))
            h.tap(40f)
            assertEquals(12f, h.nav.translationX, 0f)
        } finally {
            ReflectionHelpers.callStaticMethod<Void>(ValueAnimator::class.java, "setDurationScale",
                ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType, 1f))
            ShadowChoreographer.setPaused(false)
        }
    }

    private inline fun withHost(test: (Host) -> Unit) {
        val controller = Robolectric.buildActivity(com.netease.cloudmusic.activity.MainActivity::class.java)
            .setup().windowFocusChanged(true)
        val host = Host(controller.get(), onFocus = { controller.windowFocusChanged(it) })
        try { test(host) } finally {
            host.dock.close()
            Options().save(host.activity)
            controller.pause().stop().destroy()
        }
    }

    private class Host(val activity: Activity, private val onFocus: (Boolean) -> Unit) {
        private val decor = activity.window.decorView
        val root = RelativeLayout(activity).apply { id = 0x7f091fd1; clipChildren = false }
        val header = TopHeaderLayout(activity).apply { id = 0x7f094b9b; setPadding(0, 0, 0, 54) }
        val pager = ViewPager2(activity).apply { id = MAIN_PAGER }
        private val frame = FrameLayout(activity)
        val feed = MixContainerRecyclerView(activity).apply { id = 0x7f092156 }
        val naturalTail = 49
        val feedContent = FrameLayout(activity)
        val nav = NavigationTabLayout(activity).apply { id = 0x7f09062a }
        val stack = LinearLayout(activity).apply { id = 0x7f092128; orientation = LinearLayout.VERTICAL }
        val mini = MiniBarContainer(activity).apply { id = 0x7f092127; orientation = LinearLayout.VERTICAL }
        val miniRow = LinearLayout(activity).apply {
            id = 0x7f09213a
            setBackgroundColor(Color.DKGRAY)
            setOnClickListener { miniClicks++ }
        }
        val guide = View(activity).apply { visibility = View.GONE }
        val firstTab = View(activity).apply {
            isSelected = true
            contentDescription = "native first tab"
            setOnClickListener { tabClicks++ }
        }
        val originalBackground = ColorDrawable(Color.DKGRAY)
        val background = View(activity).apply { id = 0x7f0924c5 }
        val divider = View(activity).apply { id = 0x7f09062b }
        val panel = FrameLayout(activity).apply { id = 0x7f091fdb; visibility = View.INVISIBLE }
        val overlay = FrameLayout(activity).apply { id = 0x7f091fd5 }
        val launchOverlay = FrameLayout(activity).apply { id = 0x7f090011 }
        val hintFrame = FrameLayout(activity)
        val dock = FloatingDock(activity)
        var contentClicks = 0
        var tabClicks = 0
        var miniClicks = 0
        var height = 840
        var width: Int
            get() = root.layoutParams.width
            set(value) { root.layoutParams = root.layoutParams.apply { width = value } }
        private var time = 1_000L

        init {
            val drawer = HackyDrawerLayout(activity).apply { id = 0x7f091fcf }
            val video = FrameLayout(activity).apply { id = 0x7f091fd3; addView(root, 800, -1) }
            drawer.addView(video, -1, -1)
            drawer.addView(panel, 250, -1)
            activity.setContentView(FrameLayout(activity).apply {
                addView(drawer, -1, -1)
                addView(launchOverlay, -1, -1)
            })
            nav.background = originalBackground
            nav.addView(firstTab, LinearLayout.LayoutParams(0, -1, 1f))
            repeat(2) { nav.addView(View(activity), LinearLayout.LayoutParams(0, -1, 1f)) }
            feedContent.addView(View(activity).apply { setOnClickListener { contentClicks++ } }, -1, 1600)
            feedContent.addView(View(activity), FrameLayout.LayoutParams(-1, naturalTail).apply { topMargin = 1600 })
            feed.addView(feedContent, -1, -2)
            val discovery = FrameLayout(activity).apply {
                addView(FrameLayout(activity).apply { id = 0x7f091063; visibility = View.GONE })
                addView(FrameLayout(activity).apply { id = 0x7f090f34; addView(feed, -1, -1) }, -1, -1)
            }
            frame.addView(discovery, -1, -1)
            pager.addView(ViewPager2.RecyclerViewImpl(activity).apply {
                id = MAIN_LIST
                addView(frame, -1, -1)
            }, -1, -1)
            header.addView(pager, -1, -1)
            root.addView(header, RelativeLayout.LayoutParams(-1, -1))
            root.addView(View(activity).apply { id = 0x7f0924c6; visibility = View.GONE },
                RelativeLayout.LayoutParams(100, -1))
            root.addView(View(activity).apply { id = 0x7f0924bf; visibility = View.GONE }, anchored(104))
            root.addView(background, anchored(54))
            root.addView(divider, aboveNav(1))
            root.addView(nav, anchored(54))
            root.addView(stack, aboveNav(-2))
            stack.addView(guide, -1, 28)
            stack.addView(mini, -1, 49)
            mini.addView(miniRow, -1, 49)
            root.addView(overlay, RelativeLayout.LayoutParams(-1, -1))
            root.addView(BottomTabGuideBubbleContainer(activity).apply { addView(hintFrame, -1, -2) }, anchored(54))
            arrange()
        }

        private fun anchored(height: Int) = RelativeLayout.LayoutParams(-1, height)
            .apply { addRule(RelativeLayout.ALIGN_PARENT_BOTTOM) }
        private fun aboveNav(height: Int) = RelativeLayout.LayoutParams(-1, height)
            .apply { addRule(RelativeLayout.ABOVE, nav.id) }

        fun useInlineMiniShadow() {
            mini.layoutParams.height = 69
            mini.addView(View(activity).apply { id = 0x7f09521b }, 0, LinearLayout.LayoutParams(-1, 20))
            arrange()
        }

        fun showMine(): Pair<ReactScrollView, ReactScrollView> {
            fun rn(child: View) = ReactViewGroup(activity).apply { addView(child, -1, -1) }
            fun nativePager(page: View) = NestedScrollableHost(activity).apply {
                addView(ViewPager2(activity).apply {
                    addView(ViewPager2.RecyclerViewImpl(activity).apply {
                        addView(FrameLayout(activity).apply { addView(page, -1, -1) }, -1, -1)
                    }, -1, -1)
                }, -1, -1)
            }
            val list = ReactScrollView(activity).apply {
                setPadding(0, 0, 0, 20)
                addView(ReactViewGroup(activity).apply { addView(AutoLayoutView(activity), -1, 1400) }, -1, -2)
            }
            val body = rn(nativePager(rn(rn(nativePager(rn(rn(list)))))))
            val outer = ReactScrollView(activity).apply { addView(rn(body), -1, 700) }
            frame.removeAllViews()
            frame.addView(FrameLayout(activity).apply {
                id = MINE_PROXY
                addView(FrameLayout(activity).apply {
                    id = 0x7f09304b
                    addView(FrameLayout(activity).apply { id = 0x7f09303f; addView(rn(outer), -1, -1) }, -1, -1)
                }, -1, -1)
            }, -1, -1)
            arrange()
            return outer to list
        }

        fun arrange() {
            // Consume the second pass requested by the existing views' new geometry.
            repeat(3) {
                decor.measure(MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
                decor.layout(0, 0, 800, height)
                decor.viewTreeObserver.dispatchOnGlobalLayout()
            }
        }

        fun enable(enabled: Boolean) {
            Options(floatingDock = enabled).save(activity)
            shadowOf(Looper.getMainLooper()).idle()
            arrange()
        }

        fun focus(focused: Boolean) = onFocus(focused)
        fun finishMotion() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))

        fun tap(x: Float, y: Float = 160f, elapsed: Long = 65L, flags: Int = 0, afterNativeUp: () -> Unit = {}) {
            send(time, time, MotionEvent.ACTION_DOWN, x, y, flags)
            send(time, time + elapsed, MotionEvent.ACTION_UP, x, y, flags, afterNativeUp)
            time += elapsed + 100L
        }

        fun tapDrift(x: Float, toX: Float, y: Float = 160f, elapsed: Long = 400L) {
            send(time, time, MotionEvent.ACTION_DOWN, x, y)
            send(time, time + elapsed, MotionEvent.ACTION_UP, toX, y)
            time += elapsed + 100L
        }

        fun touchDown(x: Float, y: Float = 160f) {
            send(time, time, MotionEvent.ACTION_DOWN, x, y)
            time += 100L
        }

        private fun send(
            down: Long, whenMs: Long, action: Int, x: Float, y: Float, flags: Int = 0, afterNative: () -> Unit = {},
        ) {
            val origin = IntArray(2).also(root::getLocationOnScreen)
            val event = MotionEvent.obtain(down, whenMs, action, 1,
                arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }),
                arrayOf(MotionEvent.PointerCoords().apply {
                    this.x = x + origin[0]; this.y = y + origin[1]; pressure = 1f; size = 1f
                }), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, flags)
            try {
                dock.beforeTouch(event)
                activity.dispatchTouchEvent(event)
                afterNative()
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) dock.afterTouch()
                shadowOf(Looper.getMainLooper()).idle()
            } finally { event.recycle() }
        }
    }
}
