package com.arc.app.feature.friendmatch.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.roundToInt

interface OverlayWindow {
    val isShowing: Boolean

    /** @return false when Android refused the window. Showing a shown window does nothing. */
    fun show(): Boolean

    /** Safe to call at any time, any number of times. */
    fun hide()
}

/**
 * Owns the single overlay window. Main thread only.
 *
 * [createView] builds the content for each show and gets thrown away on hide, so no view, and no
 * text inside one, outlives the moment it was visible.
 */
class SecureOverlayWindow(
    private val context: Context,
    private val positions: OverlayPositionStore,
    private val windowManager: WindowManager = context.getSystemService(WindowManager::class.java),
    private val createView: (Context) -> View,
) : OverlayWindow {

    private var root: OverlayRoot? = null
    private var dragAnchor: OverlayPosition? = null
    private val params = WindowManager.LayoutParams()

    override val isShowing: Boolean get() = root != null

    @SuppressLint("RtlHardcoded")
    override fun show(): Boolean {
        if (root != null) return true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val view = OverlayRoot(context, onFinger = ::onFinger).apply {
            // On the root, because that is where Compose looks for them.
            val owner = OverlayViewOwner()
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            addOnAttachStateChangeListener(owner)
            // Drops taps that arrive through another app's window lying on top (tapjacking).
            filterTouchesWhenObscured = true
            addView(createView(context))
            // Posted: the window must not be moved from inside its own layout pass.
            addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> view.post(::keepOnScreen) }
        }
        val start = positions.load()
        params.apply {
            type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            flags = BASE_FLAGS or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            format = PixelFormat.TRANSLUCENT
            width = WindowManager.LayoutParams.WRAP_CONTENT
            height = WindowManager.LayoutParams.WRAP_CONTENT
            // Absolute, so that x grows to the right in right-to-left languages too.
            gravity = Gravity.TOP or Gravity.LEFT
            title = "ArcMatchOverlay"
            x = start.x
            y = start.y
        }
        return try {
            windowManager.addView(view, params)
            root = view
            true
        } catch (_: RuntimeException) {
            // BadTokenException when the permission has just gone, SecurityException on some OEMs.
            view.removeAllViews()
            false
        }
    }

    override fun hide() {
        val view = root ?: return
        root = null
        dragAnchor = null
        // Immediate, so the content is detached before this returns rather than a frame later.
        runCatching { windowManager.removeViewImmediate(view) }
        view.removeAllViews()
    }

    /** From now on the window follows the finger that is down, until it lifts. */
    fun startDrag() {
        val finger = root?.finger ?: return
        dragAnchor = OverlayPosition(finger.x - params.x, finger.y - params.y)
    }

    private fun onFinger(finger: OverlayPosition, isLifted: Boolean) {
        val anchor = dragAnchor ?: return
        moveTo(OverlayPosition(finger.x - anchor.x, finger.y - anchor.y))
        if (isLifted) {
            dragAnchor = null
            positions.save(OverlayPosition(params.x, params.y))
        }
    }

    fun setFocusable(focusable: Boolean) {
        val notFocusable = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        val flags = if (focusable) params.flags and notFocusable.inv() else params.flags or notFocusable
        if (flags == params.flags) return
        params.flags = flags
        update()
    }

    /** Call on rotation: eFootball is landscape, so the window usually has to move. */
    fun keepOnScreen() = moveTo(OverlayPosition(params.x, params.y))

    private fun moveTo(target: OverlayPosition) {
        val view = root ?: return
        val screen = context.resources.displayMetrics
        val position = target.clampedTo(screen.widthPixels, screen.heightPixels, view.width, view.height)
        if (position.x == params.x && position.y == params.y) return
        params.x = position.x
        params.y = position.y
        update()
    }

    private fun update() {
        val view = root ?: return
        // The system may already have removed the window, for example after a permission change.
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private companion object {
        /** FLAG_SECURE is defense-in-depth only: it does not stop every way to capture a screen. */
        const val BASE_FLAGS = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_SECURE
    }
}

/**
 * Caps the size, so that the overlay can never cover the game, and reports the finger in screen
 * coordinates. A gesture inside the content only sees coordinates relative to the window, and those
 * stop changing as soon as the window moves along.
 */
@SuppressLint("ViewConstructor")
private class OverlayRoot(
    context: Context,
    private val onFinger: (OverlayPosition, isLifted: Boolean) -> Unit,
) : FrameLayout(context) {

    /** Where the finger is, or null when none is down. */
    var finger: OverlayPosition? = null
        private set

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val position = OverlayPosition(event.rawX.roundToInt(), event.rawY.roundToInt())
        val isLifted = event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        finger = position.takeUnless { isLifted }
        onFinger(position, isLifted)
        return super.dispatchTouchEvent(event)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val screen = resources.displayMetrics
        val maxWidth = minOf((MAX_WIDTH_DP * screen.density).roundToInt(), (screen.widthPixels * 0.9f).roundToInt())
        val maxHeight = (screen.heightPixels * 0.8f).roundToInt()
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST),
        )
    }

    private companion object {
        const val MAX_WIDTH_DP = 320
    }
}

internal fun composeOverlayView(context: Context, content: @Composable () -> Unit): View =
    ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        setContent(content)
    }

/**
 * Compose needs lifecycle and saved-state owners that only an activity normally provides. This one
 * lives as long as the window is attached, and restores and saves nothing.
 */
private class OverlayViewOwner : SavedStateRegistryOwner, View.OnAttachStateChangeListener {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    init {
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    override fun onViewAttachedToWindow(v: View) {
        registry.currentState = Lifecycle.State.RESUMED
    }

    override fun onViewDetachedFromWindow(v: View) {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}
