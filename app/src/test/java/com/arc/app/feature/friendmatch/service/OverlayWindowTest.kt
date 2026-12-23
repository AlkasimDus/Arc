package com.arc.app.feature.friendmatch.service

import android.content.Context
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
import org.robolectric.annotation.Config

/** ARC-33 — flags, single instance, bounds and stored position of the overlay window. */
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

    @Test
    fun `dragging follows the finger, stays on screen and is remembered`() {
        positions.save(OverlayPosition(10, 20))
        window.show()
        val root = manager.views.single()
        fun touch(action: Int, x: Float, y: Float) =
            MotionEvent.obtain(0L, 0L, action, x, y, 0).also { root.dispatchTouchEvent(it) }.recycle()

        touch(MotionEvent.ACTION_DOWN, 100f, 100f)
        touch(MotionEvent.ACTION_MOVE, 110f, 100f)
        assertEquals("no drag has started yet", 10, manager.params.x)
        window.startDrag()
        touch(MotionEvent.ACTION_MOVE, 140f, 160f)
        assertEquals(OverlayPosition(40, 80), OverlayPosition(manager.params.x, manager.params.y))
        touch(MotionEvent.ACTION_MOVE, -5_000f, -5_000f)
        assertEquals(OverlayPosition(0, 0), OverlayPosition(manager.params.x, manager.params.y))
        touch(MotionEvent.ACTION_UP, 130f, 130f)
        assertEquals(OverlayPosition(30, 50), positions.load())

        touch(MotionEvent.ACTION_DOWN, 100f, 100f)
        touch(MotionEvent.ACTION_MOVE, 200f, 200f)
        assertEquals("the drag ended when the finger lifted", 30, manager.params.x)
    }

    @Test
    fun `only the position is written to disk`() {
        positions.save(OverlayPosition(1, 2))
        val stored = context.getSharedPreferences("fm_overlay_position", Context.MODE_PRIVATE).all
        assertEquals(mapOf("x" to 1, "y" to 2), stored)
    }

    @Test
    @Config(sdk = [36])
    fun `the flags hold on the target sdk`() = `the window carries every protective flag`()
}
