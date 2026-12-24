package com.arc.app.feature.friendmatch.data.session

import android.app.Application
import android.net.ConnectivityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionRecoverySignalsTest {

    @Test
    fun `only a return counts, not the state at the start`() {
        val app: Application = RuntimeEnvironment.getApplication()
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        val network = connectivity.activeNetwork!!
        val foreground = MutableStateFlow(true)
        val scope = CoroutineScope(Dispatchers.Unconfined)
        var signals = 0
        scope.launch { sessionRecoverySignals(app, foreground).collect { signals++ } }

        val callback = shadowOf(connectivity).networkCallbacks.single()
        callback.onAvailable(network)
        assertEquals("the network that was already there", 0, signals)
        callback.onAvailable(network)
        assertEquals(1, signals)
        foreground.value = false
        assertEquals(1, signals)
        foreground.value = true
        assertEquals(2, signals)

        scope.cancel()
        assertEquals("no callback is left behind", 0, shadowOf(connectivity).networkCallbacks.size)
    }
}
