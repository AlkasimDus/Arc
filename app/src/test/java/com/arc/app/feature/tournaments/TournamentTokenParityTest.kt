package com.arc.app.feature.tournaments

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.arc.app.feature.home.ui.theme.HomeSpacing
import com.arc.app.feature.home.ui.theme.HomeType
import com.arc.app.feature.tournaments.ui.TT
import com.arc.app.ui.theme.ArcSpacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ARC-75 (T-QA) — Home-token parity for the tournaments surfaces.
 *
 * Fonts (ticket: "tokens match Home: Sora/Inter fonts"): Home's frozen token
 * set (feature/home/ui/theme/HomeTokens.kt) pairs Sora headers with Inter
 * body text from bundled variable fonts. The tournaments UI tokens (TT in
 * TournamentUi.kt, "Bundled Arc fonts aligned with Home") must resolve to
 * the very same font families — asserted by direct FontFamily equality
 * against HomeType, so a drift to a system fallback or a different bundled
 * face fails here.
 *
 * Nav (ticket: "80dp nav"): HomeSpacing.BottomBarHeight and the app shell's
 * ArcSpacing.BottomNavHeight (applied in ArcAppShell via
 * Modifier.height(ArcSpacing.BottomNavHeight)) must both be exactly 80.dp,
 * and a NavigationBar laid out with that token must measure 80.dp.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TournamentTokenParityTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun tournamentHeadersUseTheHomeSoraFamily() {
        // Same bundled Sora family instance-by-resource as Home's Greeting.
        assertEquals(HomeType.Greeting.fontFamily, TT.T1.fontFamily)
        assertEquals(HomeType.Greeting.fontSize, TT.T1.fontSize)
        assertEquals(HomeType.Greeting.lineHeight, TT.T1.lineHeight)
        assertEquals(FontWeight.Bold, TT.T1.fontWeight)
    }

    @Test
    fun tournamentBodyUsesTheHomeInterFamily() {
        // Same bundled Inter family as Home's Body text.
        assertEquals(HomeType.Body.fontFamily, TT.B2.fontFamily)
        assertEquals(HomeType.Body.fontSize, TT.B2.fontSize)
        assertEquals(HomeType.Body.lineHeight, TT.B2.lineHeight)
    }

    @Test
    fun soraAndInterAreDistinctBundledFamiliesNotSystemFallbacks() {
        assertNotEquals(TT.T1.fontFamily, TT.B1.fontFamily)
        assertNotEquals(TT.T1.fontFamily, FontFamily.SansSerif)
        assertNotEquals(TT.B1.fontFamily, FontFamily.SansSerif)
        assertNotEquals(TT.T1.fontFamily, FontFamily.Default)
        assertNotEquals(TT.B1.fontFamily, FontFamily.Default)
    }

    @Test
    fun bottomNavTokensMatchHomeAtExactly80dp() {
        assertEquals(80.dp, ArcSpacing.BottomNavHeight)
        assertEquals(HomeSpacing.BottomBarHeight, ArcSpacing.BottomNavHeight)
        assertEquals(80.dp, HomeSpacing.BottomBarHeight)
    }

    @Test
    fun bottomNavRendersAtExactly80dp() {
        compose.setContent {
            MaterialTheme {
                NavigationBar(
                    modifier = Modifier
                        .height(ArcSpacing.BottomNavHeight)
                        .testTag("bottom_nav"),
                ) {
                    NavigationBarItem(
                        selected = true,
                        onClick = { },
                        icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                        label = { Text("Tournaments") },
                    )
                }
            }
        }
        compose.onNodeWithTag("bottom_nav").assertHeightIsEqualTo(80.dp)
    }
}
