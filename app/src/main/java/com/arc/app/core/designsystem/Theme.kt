package com.arc.app.core.designsystem

import androidx.compose.runtime.Composable
import com.arc.app.ui.theme.ArcDarkScheme
import com.arc.app.ui.theme.ArcLightScheme
import com.arc.app.ui.theme.ArcTheme as ArcBrandTheme

/**
 * Arc theme entry point — delegates to the canonical brand tokens in
 * `com.arc.app.ui.theme` (docs/design/ui.md §2). Dark-first, dynamic color
 * disabled; internal scheme aliases remain for ThemeColorsTest guards.
 */
internal val LightColors get() = ArcLightScheme
internal val DarkColors get() = ArcDarkScheme

@Composable
fun ArcTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    ArcBrandTheme(darkTheme = darkTheme, content = content)
}
