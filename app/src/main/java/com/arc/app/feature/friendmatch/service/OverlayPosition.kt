package com.arc.app.feature.friendmatch.service

import android.content.Context
import androidx.core.content.edit

data class OverlayPosition(val x: Int, val y: Int)

/** Keeps the whole window on screen, also after a rotation or when the panel grows. */
internal fun OverlayPosition.clampedTo(
    screenWidth: Int,
    screenHeight: Int,
    windowWidth: Int,
    windowHeight: Int,
) = OverlayPosition(
    x = x.coerceIn(0, (screenWidth - windowWidth).coerceAtLeast(0)),
    y = y.coerceIn(0, (screenHeight - windowHeight).coerceAtLeast(0)),
)

/** Two integers and nothing else: this file is eligible for Android backup. */
class OverlayPositionStore(context: Context) {
    private val preferences = context.getSharedPreferences("fm_overlay_position", Context.MODE_PRIVATE)

    fun load() = OverlayPosition(preferences.getInt(KEY_X, 0), preferences.getInt(KEY_Y, DEFAULT_Y))

    fun save(position: OverlayPosition) = preferences.edit {
        putInt(KEY_X, position.x)
        putInt(KEY_Y, position.y)
    }

    private companion object {
        const val KEY_X = "x"
        const val KEY_Y = "y"
        const val DEFAULT_Y = 200
    }
}
