package com.nova.gms.assistant

import android.content.Context
import com.nova.gms.assistant.diagnostics.DeviceDetector
import com.nova.gms.assistant.diagnostics.PackageInventory
import com.nova.gms.assistant.installer.InstallSteps
import com.nova.gms.assistant.testing.CompatibilityTestEngine
import com.nova.gms.assistant.installer.ReadinessChecker

/**
 * Lazy-initialized composition root shared by every screen/view-model.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val deviceDetector = DeviceDetector(appContext)
    val packageInventory = PackageInventory(appContext)
    val testEngine = CompatibilityTestEngine(appContext)

    fun readiness(deviceProfile: com.nova.gms.assistant.model.DeviceProfile,
                  inventory: com.nova.gms.assistant.model.PackageInventory) =
        ReadinessChecker(deviceProfile, inventory).run()

    fun defaultSteps() = InstallSteps.all()

    val logStore = com.nova.gms.assistant.data.LogStore(appContext)
}
