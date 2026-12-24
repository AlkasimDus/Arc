package com.arc.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.arc.app.core.image.arcImageLoader
import com.arc.app.core.lifecycle.AppForegroundMonitor
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * Application entry — Hilt component root (docs/06-architecture.md A6).
 */
@HiltAndroidApp
class ArcApp : Application(), SingletonImageLoader.Factory {

    @Inject lateinit var foregroundMonitor: AppForegroundMonitor

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(foregroundMonitor)
    }

    /** Called once, when the first image is shown. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = arcImageLoader(context)
}
