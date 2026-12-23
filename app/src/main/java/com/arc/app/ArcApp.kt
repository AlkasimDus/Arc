package com.arc.app

import android.app.Application
import com.arc.app.core.lifecycle.AppForegroundMonitor
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * Application entry — Hilt component root (docs/06-architecture.md A6).
 */
@HiltAndroidApp
class ArcApp : Application() {

    @Inject lateinit var foregroundMonitor: AppForegroundMonitor

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(foregroundMonitor)
    }
}
