package com.redstar.redefinencm

import android.app.Presentation
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.os.Handler
import android.view.PixelCopy
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** HWUI pixel test on a private display: no mirroring or changes to the physical display. */
class DockOutlineDisplayTest {
    @Test fun twoOriginalRowsPaintOneRoundedSilhouetteAndRestoreTheirCorners() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val handler = Handler(context.mainLooper)
        val manager = checkNotNull(context.getSystemService(DisplayManager::class.java))
        val page = Color.rgb(22, 44, 66)
        val miniColor = Color.rgb(214, 71, 90)
        val navColor = Color.rgb(44, 135, 212)
        val x = 40
        val miniY = 24
        val shadow = 20
        val miniHeight = 69
        val width = 240
        val navY = miniY + miniHeight
        val navHeight = 54

        ImageReader.newInstance(320, 240, PixelFormat.RGBA_8888, 2).use { sink ->
            sink.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, handler)
            val display = checkNotNull(manager.createVirtualDisplay("Dock outline test", 320, 240, 160, sink.surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION))
            var panel: Presentation? = null
            lateinit var root: FrameLayout
            lateinit var mini: DockOutline
            lateinit var nav: DockOutline
            try {
                instrumentation.runOnMainSync {
                    val dialog = Presentation(context, display.display, android.R.style.Theme_Material_NoActionBar)
                    panel = dialog
                    val window = checkNotNull(dialog.window)
                    window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
                    root = FrameLayout(dialog.context).apply {
                        clipChildren = false
                        setBackgroundColor(page)
                    }
                    fun View.place(y: Int, height: Int) {
                        root.addView(this, FrameLayout.LayoutParams(width, height).apply { leftMargin = x; topMargin = y })
                    }
                    val upper = FrameLayout(dialog.context).apply {
                        // The real legacy mini also has a non-interactive shadow above its painted row.
                        addView(View(context).apply { setBackgroundColor(Color.BLACK) }, FrameLayout.LayoutParams(width, shadow))
                        addView(View(context).apply { setBackgroundColor(miniColor) },
                            FrameLayout.LayoutParams(width, miniHeight - shadow).apply { topMargin = shadow })
                        place(miniY, miniHeight)
                    }
                    val lower = View(dialog.context).apply { setBackgroundColor(navColor); place(navY, navHeight) }
                    mini = DockOutline(upper).apply { clip(width, shadow, miniHeight + navHeight, 24f) }
                    nav = DockOutline(lower).apply { clip(width, shadow - miniHeight, navHeight, 24f) }
                    dialog.setContentView(root)
                    dialog.show()
                    window.setLayout(320, 240)
                }

                fun readPixels(check: (Bitmap, Int, Int) -> Unit) {
                    val origin = IntArray(2)
                    var image: Bitmap? = null
                    val completed = LinkedBlockingQueue<Int>(1)
                    val window = checkNotNull(panel?.window)
                    repeat(30) {
                        instrumentation.runOnMainSync {
                            val decor = window.decorView
                            if (decor.width > 0 && decor.height > 0 && root.isLaidOut) {
                                root.getLocationInWindow(origin)
                                image = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
                                PixelCopy.request(window, checkNotNull(image), { completed.add(it) }, handler)
                            }
                        }
                        val bitmap = image
                        if (bitmap != null) {
                            try {
                                if (completed.poll(3, TimeUnit.SECONDS) == PixelCopy.SUCCESS) {
                                    check(bitmap, origin[0], origin[1])
                                    return
                                }
                            } finally {
                                bitmap.recycle()
                                image = null
                            }
                        }
                        Thread.sleep(25)
                    }
                    error("No drawn frame on the test display")
                }

                val top = miniY + shadow
                val bottom = navY + navHeight - 1
                readPixels { pixels, l, t ->
                    fun pixel(px: Int, py: Int) = pixels.getPixel(l + px, t + py)
                    val filledMini = pixel(x + width / 2, top + 2)
                    val filledNav = pixel(x + width / 2, bottom - 2)
                    val behind = pixel(x - 3, top + 2)
                    assertTrue(filledMini != filledNav && filledMini != behind && filledNav != behind)
                    for (edge in listOf(x + 1, x + width - 2)) {
                        assertEquals(behind, pixel(edge, top + 1))
                        assertEquals(behind, pixel(edge, bottom - 1))
                        assertEquals(filledMini, pixel(edge, navY - 1))
                        assertEquals(filledNav, pixel(edge, navY + 1))
                    }
                }
                instrumentation.runOnMainSync { mini.restore(); nav.restore() }
                instrumentation.waitForIdleSync()
                // Wait on the two following frames, not on unrelated device activity.
                val resetFrame = LinkedBlockingQueue<Unit>(1)
                instrumentation.runOnMainSync {
                    root.postOnAnimation { root.postOnAnimation { resetFrame.offer(Unit) } }
                }
                checkNotNull(resetFrame.poll(3, TimeUnit.SECONDS))
                readPixels { pixels, l, t ->
                    assertEquals(pixels.getPixel(l + x + width / 2, t + top + 1), pixels.getPixel(l + x + 1, t + top + 1))
                    assertEquals(pixels.getPixel(l + x + width / 2, t + bottom - 1), pixels.getPixel(l + x + 1, t + bottom - 1))
                }
            } finally {
                instrumentation.runOnMainSync { panel?.dismiss() }
                display.release()
            }
        }
    }
}
