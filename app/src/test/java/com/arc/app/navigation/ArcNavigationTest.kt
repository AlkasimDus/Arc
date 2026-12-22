package com.arc.app.navigation

import com.arc.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 9a — locks the 5-tab shell contract (docs/04-ui-ux-spec.md §1, approved):
 * exactly five top-level destinations, unique routes, documented order,
 * unique label resources, one distinct icon each. Pure JVM, no Android runtime.
 */
class ArcNavigationTest {

    @Test
    fun `exactly five top-level destinations`() {
        assertEquals(5, topLevelDestinations.size)
    }

    @Test
    fun `routes are unique and in documented order`() {
        val routes = topLevelDestinations.map { it.route }
        assertEquals(listOf("home", "tournaments", "friendlies", "chat", "profile"), routes)
        assertEquals("routes must be unique", routes.size, routes.distinct().size)
    }

    @Test
    fun `labels are unique non-zero resources in documented order`() {
        val labels = topLevelDestinations.map { it.labelRes }
        assertEquals(
            listOf(
                R.string.nav_home,
                R.string.nav_tournaments,
                R.string.nav_friendlies,
                R.string.nav_chat,
                R.string.nav_profile,
            ),
            labels,
        )
        assertEquals("labelRes must be unique", labels.size, labels.toSet().size)
        labels.forEach { assertTrue("labelRes must be non-zero", it != 0) }
    }

    @Test
    fun `home is first — it is the navigation start destination`() {
        assertTrue(
            "first top-level destination must be Home (NavHost startDestination)",
            topLevelDestinations.first() is TopLevelDestination.Home,
        )
    }

    @Test
    fun `every destination carries a distinct icon`() {
        val iconNames = topLevelDestinations.map { it.icon.name }
        assertEquals("icons must be distinct per tab", 5, iconNames.toSet().size)
        iconNames.forEach { assertTrue("icon name must be non-blank", it.isNotBlank()) }
    }
}
