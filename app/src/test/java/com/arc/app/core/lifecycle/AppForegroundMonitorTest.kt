package com.arc.app.core.lifecycle

import android.app.Activity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppForegroundMonitorTest {

    class RotatingActivity : Activity() {
        override fun isChangingConfigurations() = true
    }

    private val monitor = AppForegroundMonitor()

    @Test
    fun `it follows the first and the last visible screen`() {
        val first = Robolectric.buildActivity(Activity::class.java).get()
        val second = Robolectric.buildActivity(Activity::class.java).get()
        assertFalse(monitor.isForeground.value)
        monitor.onActivityStarted(first)
        // Android starts the next screen before it stops the previous one.
        monitor.onActivityStarted(second)
        monitor.onActivityStopped(first)
        assertTrue(monitor.isForeground.value)
        monitor.onActivityStopped(second)
        assertFalse(monitor.isForeground.value)
    }

    @Test
    fun `rotating is not leaving`() {
        val rotating = Robolectric.buildActivity(RotatingActivity::class.java).get()
        monitor.onActivityStarted(rotating)
        monitor.onActivityStopped(rotating)
        assertTrue(monitor.isForeground.value)
    }
}
