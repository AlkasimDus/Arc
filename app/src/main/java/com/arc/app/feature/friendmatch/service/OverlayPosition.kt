package com.arc.app.feature.friendmatch.service

import android.content.Context
import androidx.core.content.edit
import kotlin.math.roundToInt

data class OverlayPosition(val x: Int, val y: Int)

/** The screen and the window on it, in pixels. */
internal data class OverlayBounds(
    val screenWidth: Int,
    val screenHeight: Int,
    val windowWidth: Int,
    val windowHeight: Int,
) {
    val maxX: Int get() = (screenWidth - windowWidth).coerceAtLeast(0)
    val maxY: Int get() = (screenHeight - windowHeight).coerceAtLeast(0)
}

/** Keeps the whole window on screen, also after a rotation or when the panel grows. */
internal fun OverlayPosition.clampedTo(bounds: OverlayBounds) =
    OverlayPosition(x = x.coerceIn(0, bounds.maxX), y = y.coerceIn(0, bounds.maxY))

/**
 * Where the overlay rests: a side of the screen, and how far down the free height, from 0 to 1.
 * Fractions instead of pixels, because Arc is portrait and eFootball is landscape.
 *
 * The defaults are those of ui.md §6: the bubble two thirds down the right edge, the panel at the
 * top right.
 */
data class OverlayDock(
    val isRight: Boolean = true,
    val bubble: Float = 0.65f,
    val panel: Float = 0f,
)

internal fun OverlayDock.restIn(bounds: OverlayBounds, isExpanded: Boolean) = OverlayPosition(
    x = if (isRight) bounds.maxX else 0,
    y = (bounds.maxY * if (isExpanded) panel else bubble).roundToInt(),
)

/** The nearer side wins; the other surface keeps its own height. */
internal fun OverlayDock.droppedAt(position: OverlayPosition, bounds: OverlayBounds, isExpanded: Boolean): OverlayDock {
    val height = if (bounds.maxY == 0) 0f else position.y.toFloat() / bounds.maxY
    return OverlayDock(
        isRight = position.x * 2 > bounds.maxX,
        bubble = if (isExpanded) bubble else height,
        panel = if (isExpanded) height else panel,
    )
}

/** A side and two heights, nothing else: this file is eligible for Android backup. */
class OverlayPositionStore(context: Context) {
    private val preferences = context.getSharedPreferences("fm_overlay_position", Context.MODE_PRIVATE)

    fun load(): OverlayDock {
        val default = OverlayDock()
        return OverlayDock(
            isRight = preferences.getBoolean(KEY_IS_RIGHT, default.isRight),
            bubble = preferences.getFloat(KEY_BUBBLE, default.bubble).coerceIn(0f, 1f),
            panel = preferences.getFloat(KEY_PANEL, default.panel).coerceIn(0f, 1f),
        )
    }

    fun save(dock: OverlayDock) = preferences.edit {
        putBoolean(KEY_IS_RIGHT, dock.isRight)
        putFloat(KEY_BUBBLE, dock.bubble)
        putFloat(KEY_PANEL, dock.panel)
    }

    private companion object {
        const val KEY_IS_RIGHT = "is_right"
        const val KEY_BUBBLE = "bubble"
        const val KEY_PANEL = "panel"
    }
}
