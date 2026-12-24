package com.arc.app.feature.home.components

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.arc.app.feature.home.ui.components.EmptyPitch
import com.arc.app.feature.home.ui.components.ErrorHome
import com.arc.app.feature.home.ui.components.HomeComponentTags
import com.arc.app.feature.home.ui.components.OfflineRetryBanner
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A11y and interaction for the offline banner, error state and empty pitch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
class HomeStateComponentsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `offline banner carries a TalkBack description and a 48dp retry`() {
        val clicks = mutableListOf<String>()
        compose.setContent { OfflineRetryBanner(onRetry = { clicks += "retry" }) }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("You're offline. Showing saved content.").assertExists()
        compose.onNodeWithTag(HomeComponentTags.OfflineRetry).assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(HomeComponentTags.OfflineRetry)
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("retry"), clicks)
    }

    @Test
    fun `error state offers headline body and a 48dp orange retry`() {
        val clicks = mutableListOf<String>()
        compose.setContent { ErrorHome(onRetry = { clicks += "retry" }) }
        compose.waitForIdle()

        compose.onNodeWithText("Something went wrong").assertExists()
        compose.onNodeWithText("We couldn't load your home feed. Check your connection and try again.")
            .assertExists()
        compose.onNodeWithContentDescription("Retry").assertExists()
        compose.onNodeWithTag(HomeComponentTags.ErrorRetry).assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(HomeComponentTags.ErrorRetry)
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("retry"), clicks)
    }

    @Test
    fun `empty pitch shows line art card muted copy and a 48dp retry`() {
        val clicks = mutableListOf<String>()
        compose.setContent { EmptyPitch(onRetry = { clicks += "retry" }) }
        compose.waitForIdle()

        compose.onNodeWithTag(HomeComponentTags.EmptyPitch).assertExists()
        compose.onNodeWithText("No matches on the pitch").assertExists()
        compose.onNodeWithText("Tournaments and friendlies you join will show up here.").assertExists()
        compose.onNodeWithTag(HomeComponentTags.EmptyRetry).assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(HomeComponentTags.EmptyRetry)
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("retry"), clicks)
    }
}
