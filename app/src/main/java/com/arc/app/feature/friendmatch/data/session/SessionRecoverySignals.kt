package com.arc.app.feature.friendmatch.data.session

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/** Moments when waiting out a backoff is pointless: Arc is visible again, or a network came up. */
internal fun sessionRecoverySignals(
    context: Context,
    isForeground: StateFlow<Boolean>,
): Flow<Unit> = merge(
    isForeground.drop(1).filter { it }.map { },
    networkAvailable(context),
)

private fun networkAvailable(context: Context): Flow<Unit> = callbackFlow {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    // Registering reports the current network straight away. That is not a recovery.
    var isInitialReport = connectivity.activeNetwork != null
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!isInitialReport) trySend(Unit)
            isInitialReport = false
        }
    }
    connectivity.registerDefaultNetworkCallback(callback)
    awaitClose { connectivity.unregisterNetworkCallback(callback) }
}
