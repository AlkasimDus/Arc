package com.arc.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.auth.ArcAuthGate
import dagger.hilt.android.AndroidEntryPoint

/**
 * Single-activity host (docs/06-architecture.md §3).
 * All navigation lives in Compose — [ArcAppShell] owns the NavHost + bottom bar.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            ArcTheme {
                // Session gate (SCR-01 core): Splash → Log in / Sign up → shell.
                ArcAuthGate()
            }
        }
    }
}
