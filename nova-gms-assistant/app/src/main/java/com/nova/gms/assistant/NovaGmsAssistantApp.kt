package com.nova.gms.assistant

import android.app.Application

/**
 * Composition root. Nothing here touches the system partition, nothing here
 * performs an install — this is just the graph wiring.
 */
class NovaGmsAssistantApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
