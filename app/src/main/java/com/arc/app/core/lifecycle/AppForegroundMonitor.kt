package com.arc.app.core.lifecycle

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether any Arc screen is visible. Registered in `ArcApp.onCreate`, before the first activity
 * starts; registering later would miss that start and count from the wrong number.
 */
@Singleton
class AppForegroundMonitor @Inject constructor() : Application.ActivityLifecycleCallbacks {

    private val _isForeground = MutableStateFlow(false)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

    private var started = 0

    override fun onActivityStarted(activity: Activity) {
        started++
        _isForeground.value = true
    }

    override fun onActivityStopped(activity: Activity) {
        started = (started - 1).coerceAtLeast(0)
        // A rotation stops and restarts the same screen; that is not leaving the app.
        if (started == 0 && !activity.isChangingConfigurations) _isForeground.value = false
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
