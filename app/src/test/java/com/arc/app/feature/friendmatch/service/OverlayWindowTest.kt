package com.arc.app.feature.friendmatch.service

import android.content.Context
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** ARC-33, ARC-45 — flags, single instance, size, docking and stored position of the overlay window. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OverlayWindowTest {

    private class RecordingWindowManager(real: WindowManager) : WindowManager by real {
        val views = mutableListOf<View>()
        var refusal: RuntimeException? = null
        lateinit var params: WindowManager.LayoutParams

        override fun addView(view: View, params: ViewGroup.LayoutParams) {
            refusal?.let { throw it }
            views += view
            this.params = params as WindowManager.LayoutParams
        }

        override fun updateViewLayout(view: View, params: ViewGroup.LayoutParams) = Unit

        override fun removeViewImmediate(view: View) {
            views -= view
        }
    }

    private val context: Context = RuntimeEnvironment.getApplication()
    private val manager = RecordingWindowManager(context.getSystemService(WindowManager::class.java))
    private val positions = OverlayPositionStore(context)
    private val window = SecureOverlayWindow(context, positions, manager) { TextView(it) }

    private fun has(flag: Int) = manager.params.flags and flag != 0

    @Test
    fun `the window carries every protective flag`() {
        assertTrue(window.show())
        assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, manager.params.type)
        assertTrue(has(WindowManager.LayoutParams.FLAG_SECURE))
        assertTrue(has(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL))
        assertTrue(has(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE))
        assertTrue(manager.views.single().filterTouchesWhenObscured)
    }

    @Test
    fun `it takes focus only while text is entered`() {
        window.show()
        window.setFocusable(true)
        assertFalse(has(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE))
        assertTrue("still secure", has(WindowManager.LayoutParams.FLAG_SECURE))
        window.setFocusable(false)
        assertTrue(has(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE))

        window.setFocusable(true)
        window.hide()
        window.show()
        assertTrue("a new window starts without focus", has(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE))
    }

    @Test
    fun `showing twice adds one window and hiding twice is harmless`() {
        repeat(3) { assertTrue(window.show()) }
        assertEquals(1, manager.views.size)
        repeat(3) { window.hide() }
        assertEquals(0, manager.views.size)
        assertFalse(window.isShowing)
    }

    @Test
    fun `hiding throws the content away`() {
        window.show()
        val root = manager.views.single() as ViewGroup
        assertEquals(1, root.childCount)
        window.hide()
        assertEquals(0, root.childCount)
    }

    @Test
    fun `a refused window is reported and not kept`() {
        manager.refusal = WindowManager.BadTokenException("permission denied")
        assertFalse(window.show())
        assertFalse(window.isShowing)
        manager.refusal = null
        assertTrue("it can be tried again", window.show())
    }

    private fun position() = OverlayPosition(manager.params.x, manager.params.y)

    private fun touch(action: Int, x: Float, y: Float) = MotionEvent.obtain(0L, 0L, action, x, y, 0).also {
        manager.views.single().dispatchTouchEvent(it)
    }.recycle()

    /** Long enough for the window to have slid to its side. */
    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)

    @Test
    @Config(qualifiers = "w400dp-h800dp-mdpi")
    fun `dragging follows the finger, snaps to the nearer side and is remembered`() {
        positions.save(OverlayDock(isRight = false, bubble = 0.1f))
        window.show()
        assertEquals(OverlayPosition(0, 80), position())

        touch(MotionEvent.ACTION_DOWN, 100f, 100f)
        touch(MotionEvent.ACTION_MOVE, 110f, 100f)
        assertEquals("no drag has started yet", OverlayPosition(0, 80), position())
        window.startDrag()
        touch(MotionEvent.ACTION_MOVE, 140f, 160f)
        assertEquals(OverlayPosition(30, 140), position())
        touch(MotionEvent.ACTION_MOVE, -5_000f, -5_000f)
        assertEquals("it stays on screen", OverlayPosition(0, 0), position())
        touch(MotionEvent.ACTION_UP, 410f, 420f)
        settle()
        assertEquals(OverlayPosition(400, 400), position())
        assertEquals(OverlayDock(isRight = true, bubble = 0.5f), positions.load())

        touch(MotionEvent.ACTION_DOWN, 100f, 100f)
        touch(MotionEvent.ACTION_MOVE, 200f, 200f)
        assertEquals("the drag ended when the finger lifted", OverlayPosition(400, 400), position())
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp-mdpi")
    fun `a drop near the left side goes back to it`() {
        window.show()
        touch(MotionEvent.ACTION_DOWN, 400f, 520f)
        window.startDrag()
        touch(MotionEvent.ACTION_MOVE, 150f, 520f)
        touch(MotionEvent.ACTION_UP, 150f, 520f)
        settle()
        assertEquals(OverlayPosition(0, 520), position())
        assertFalse(positions.load().isRight)
    }

    /** As large as the window lets it be. */
    private fun fill(): View {
        SecureOverlayWindow(context, positions, manager) { View(it) }.show()
        return manager.views.single().apply { measure(0, 0) }
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp-mdpi")
    fun `in portrait it takes at most 340 dp by 72 percent`() =
        fill().run { assertEquals(340 to 576, measuredWidth to measuredHeight) }

    @Test
    @Config(qualifiers = "w800dp-h400dp-land-mdpi")
    fun `in landscape it takes at most 340 dp by 60 percent`() =
        fill().run { assertEquals(340 to 240, measuredWidth to measuredHeight) }

    @Test
    @Config(qualifiers = "w320dp-h500dp-mdpi")
    fun `a narrow phone keeps 32 dp of the game visible`() = assertEquals(288, fill().measuredWidth)

    @Test
    @Config(qualifiers = "w400dp-h800dp-mdpi")
    fun `the open panel rests in its own place`() {
        window.show()
        assertEquals("65 percent down the right side", OverlayPosition(400, 520), position())
        window.setExpanded(true)
        window.keepOnScreen()
        assertEquals("top right", OverlayPosition(400, 0), position())
        window.setExpanded(false)
        window.keepOnScreen()
        assertEquals(OverlayPosition(400, 520), position())
    }

    @Test
    fun `folding the panel gives up the focus`() {
        window.show()
        window.setExpanded(true)
        window.setFocusable(true)
        window.setExpanded(false)
        assertTrue(has(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE))
        assertTrue(has(WindowManager.LayoutParams.FLAG_SECURE))
    }

    @Test
    fun `only a side and two heights are written to disk`() {
        positions.save(OverlayDock(isRight = false, bubble = 0.5f, panel = 0.25f))
        val stored = context.getSharedPreferences("fm_overlay_position", Context.MODE_PRIVATE).all
        assertEquals(mapOf("is_right" to false, "bubble" to 0.5f, "panel" to 0.25f), stored)
        assertEquals(OverlayDock(isRight = false, bubble = 0.5f, panel = 0.25f), positions.load())
    }

    @Test
    @Config(sdk = [36])
    fun `the flags hold on the target sdk`() = `the window carries every protective flag`()
}
