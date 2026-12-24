package com.arc.app.core.designsystem

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalContext
import com.arc.app.ui.theme.ArcDarkScheme
import com.arc.app.ui.theme.ArcLightScheme
import com.arc.app.ui.theme.ArcTheme as ArcBrandTheme

/** The user's app appearance choice. */
enum class ArcAppearance(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("System");

    fun resolvesToDark(systemIsDark: Boolean): Boolean = when (this) {
        LIGHT -> false
        DARK -> true
        SYSTEM -> systemIsDark
    }

    companion object {
        internal fun fromStoredValue(value: String?): ArcAppearance =
            entries.firstOrNull { it.name == value } ?: LIGHT
    }
}

/** Composition-scoped appearance state shared by both Settings entry points. */
data class ArcAppearanceController internal constructor(
    val selected: ArcAppearance,
    val select: (ArcAppearance) -> Unit,
)

val LocalArcAppearance = staticCompositionLocalOf {
    ArcAppearanceController(ArcAppearance.LIGHT) { }
}

/** Local, non-sensitive UI preference; SharedPreferences also avoids a startup flash. */
internal object ArcAppearanceStore {
    const val PREFERENCES_NAME = "arc_appearance"
    const val KEY_APPEARANCE = "appearance"

    fun read(context: Context): ArcAppearance = ArcAppearance.fromStoredValue(
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getString(KEY_APPEARANCE, null),
    )

    fun write(context: Context, appearance: ArcAppearance) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APPEARANCE, appearance.name)
            .apply()
    }
}

/**
 * Arc theme entry point. A fresh install resolves to Light; the stored Light / Dark /
 * System choice is applied synchronously and survives process restarts. Dynamic color
 * remains disabled so the Arc brand tokens are stable.
 */
internal val LightColors get() = ArcLightScheme
internal val DarkColors get() = ArcDarkScheme

@Composable
fun ArcTheme(
    darkTheme: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val selectedState = remember(context) { mutableStateOf(ArcAppearanceStore.read(context)) }
    val selectedAppearance = selectedState.value
    val systemIsDark = isSystemInDarkTheme()
    val resolvedDarkTheme = darkTheme ?: selectedAppearance.resolvesToDark(systemIsDark)
    val selectAppearance: (ArcAppearance) -> Unit = remember(context, selectedState) {
        { appearance ->
            if (selectedState.value != appearance) {
                selectedState.value = appearance
                ArcAppearanceStore.write(context, appearance)
            }
        }
    }
    val appearanceController = remember(selectedAppearance, selectAppearance) {
        ArcAppearanceController(selectedAppearance, selectAppearance)
    }

    ArcBrandTheme(darkTheme = resolvedDarkTheme) {
        CompositionLocalProvider(LocalArcAppearance provides appearanceController) {
            content()
        }
    }
}
