package com.arc.app.feature.friendmatch.service

import org.junit.Assert.assertEquals
import org.junit.Test

/** ARC-33, ARC-45 — where the overlay rests, in both orientations. */
class OverlayPositionTest {

    private val portrait = OverlayBounds(screenWidth = 1080, screenHeight = 2400, windowWidth = 180, windowHeight = 200)
    private val landscape = OverlayBounds(screenWidth = 2400, screenHeight = 1080, windowWidth = 180, windowHeight = 200)

    @Test
    fun `the window stays on screen`() {
        val bounds = OverlayBounds(screenWidth = 1000, screenHeight = 500, windowWidth = 300, windowHeight = 200)
        assertEquals(OverlayPosition(0, 0), OverlayPosition(-50, -50).clampedTo(bounds))
        assertEquals(OverlayPosition(700, 300), OverlayPosition(5_000, 5_000).clampedTo(bounds))
        assertEquals(OverlayPosition(20, 30), OverlayPosition(20, 30).clampedTo(bounds))
        // Larger than the screen: pin it to the corner instead of throwing.
        val tooLarge = OverlayBounds(screenWidth = 100, screenHeight = 100, windowWidth = 300, windowHeight = 300)
        assertEquals(OverlayPosition(0, 0), OverlayPosition(9, 9).clampedTo(tooLarge))
    }

    @Test
    fun `it starts on the right, the bubble two thirds down and the panel at the top`() {
        assertEquals(OverlayPosition(900, 1430), OverlayDock().restIn(portrait, isExpanded = false))
        assertEquals(OverlayPosition(900, 0), OverlayDock().restIn(portrait, isExpanded = true))
        assertEquals("the same place in landscape", OverlayPosition(2220, 572), OverlayDock().restIn(landscape, isExpanded = false))
    }

    @Test
    fun `a drop goes to the nearer side`() {
        fun sideAt(x: Int) = OverlayDock().droppedAt(OverlayPosition(x, 0), portrait, isExpanded = false).isRight
        assertEquals(listOf(false, false, true, true), listOf(0, 450, 451, 900).map(::sideAt))
    }

    @Test
    fun `bubble and panel keep their own height`() {
        val moved = OverlayDock()
            .droppedAt(OverlayPosition(0, 1100), portrait, isExpanded = false)
            .droppedAt(OverlayPosition(0, 550), portrait, isExpanded = true)
        assertEquals(OverlayDock(isRight = false, bubble = 0.5f, panel = 0.25f), moved)
        assertEquals(OverlayPosition(0, 440), moved.restIn(landscape, isExpanded = false))
        assertEquals("a full-height window has no height to remember", 0f,
            OverlayDock().droppedAt(OverlayPosition(0, 0), portrait.copy(windowHeight = 2400), isExpanded = false).bubble)
    }
}
