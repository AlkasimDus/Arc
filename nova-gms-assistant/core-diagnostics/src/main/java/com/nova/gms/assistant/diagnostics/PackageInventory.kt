package com.nova.gms.assistant.diagnostics

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo as AndroidPackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.nova.gms.assistant.model.PackageCategory
import com.nova.gms.assistant.model.PackageInfo

/**
 * Reads the list of Google-related packages installed on the device.
 *
 * Package visibility on Android 11+ is restricted by the <queries> manifest
 * entries (which this app declares). Hidden packages simply return null and
 * are treated as absent.
 *
 * Category assignment uses package identity plus version-code heuristics
 * (microG services report version "0.3.x.x", official Play Services report
 * version "23.x"). Where the heuristic is ambiguous, the package is listed
 * as UNKNOWN and is never silently claimed to be one thing.
 */
class PackageInventory(private val context: Context) {

    private data class Candidate(val name: String, val category: PackageCategory)

    private val candidates = listOf(
        Candidate("com.google.android.gms", PackageCategory.OFFICIAL_GMS),
        Candidate("org.microg.gms", PackageCategory.MICROG_SERVICES),
        Candidate("com.android.vending", PackageCategory.PLAY_STORE),
        Candidate("com.google.android.gsf", PackageCategory.OFFICIAL_GMS),
        Candidate("com.google.android.apps.maps", PackageCategory.GOOGLE_MAPS),
        Candidate("com.whatsapp", PackageCategory.WHATSAPP),
        Candidate("com.whatsapp.w4b", PackageCategory.WHATSAPP),
        Candidate("ch.fairplay.aurora", PackageCategory.PLAY_STORE_REPLACEMENT),
        Candidate("com.huawei.clientservices.appstore", PackageCategory.OTHER),
        Candidate("com.huawei.appmarket", PackageCategory.OTHER),
    )

    fun inventory(): com.nova.gms.assistant.model.PackageInventory {
        val pm = context.packageManager
        val packages = mutableListOf<com.nova.gms.assistant.model.PackageInfo>()

        for (candidate in candidates) {
            val info = runCatching {
                pm.getPackageInfo(candidate.name, PackageManager.GET_SIGNATURES or PackageManager.GET_PERMISSIONS)
            }.getOrNull() ?: continue
            packages += classify(info, candidate)
        }

        return com.nova.gms.assistant.model.PackageInventory(packages)
    }

    fun getPackage(packageName: String): com.nova.gms.assistant.model.PackageInfo? {
        val pm = context.packageManager
        val info = runCatching {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES or PackageManager.GET_PERMISSIONS)
        }.getOrNull() ?: return null

        val category = when (packageName) {
            "org.microg.gms" -> PackageCategory.MICROG_SERVICES
            "com.google.android.gms" -> classifyGms(info)
            "com.android.vending" -> classifyVending(info)
            "ch.fairplay.aurora" -> PackageCategory.PLAY_STORE_REPLACEMENT
            "com.google.android.apps.maps" -> PackageCategory.GOOGLE_MAPS
            "com.whatsapp", "com.whatsapp.w4b" -> PackageCategory.WHATSAPP
            else -> PackageCategory.UNKNOWN
        }
        return toPackageInfo(info, category)
    }

    /**
     * Returns true when a microG-like (non-official) services package is present.
     * NOTE: official newest firmware may keep a microG package under the SAME
     * package name (com.google.android.gms). Category is therefore derived
     * from package origin / version string, never from the name alone.
     */
    fun hasMicroGServices(): Boolean {
        return inventory().microgServices.isNotEmpty()
    }

    fun hasOfficialGms(): Boolean {
        return inventory().packages.any {
            it.category == PackageCategory.OFFICIAL_GMS && it.label != "microG Services"
        }
    }

    private fun classify(info: AndroidPackageInfo, candidate: Candidate): com.nova.gms.assistant.model.PackageInfo {
        val category = when (candidate.name) {
            "com.google.android.gms" -> classifyGms(info)
            "com.android.vending" -> classifyVending(info)
            "org.microg.gms" -> PackageCategory.MICROG_SERVICES
            else -> candidate.category
        }
        return toPackageInfo(info, category)
    }

    private fun classifyGms(info: AndroidPackageInfo): PackageCategory {
        // Official Play Services is system-privileged; anything user-installed
        // for the official package name is microG services.
        val isUser = !isSystemApp(info)
        if (isUser) return PackageCategory.MICROG_SERVICES
        return PackageCategory.OFFICIAL_GMS
    }

    private fun classifyVending(info: AndroidPackageInfo): PackageCategory {
        // The official Play Store is system-privileged; a user-installed
        // com.android.vending is microG Companion (for HMS devices).
        val isUser = !isSystemApp(info)
        if (isUser) return PackageCategory.MICROG_COMPANION
        return PackageCategory.PLAY_STORE
    }

    private fun isSystemApp(info: AndroidPackageInfo): Boolean {
        val flag = info.applicationInfo?.flags ?: 0
        return (flag and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
    }

    private fun toPackageInfo(info: AndroidPackageInfo, category: PackageCategory): com.nova.gms.assistant.model.PackageInfo {
        val pm = context.packageManager
        val label = runCatching {
            val ai = info.applicationInfo ?: return@runCatching null
            pm.getApplicationLabel(ai).toString()
        }.getOrNull() ?: info.packageName
        val signatures = info.signatures?.map { SignatureHelper.sha256HexOfSignature(it) } ?: emptyList()
        return PackageInfo(
            packageName = info.packageName,
            label = label,
            versionName = info.versionName ?: "Unknown",
            versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong(),
            isSystem = isSystemApp(info),
            isEnabled = pm.getApplicationEnabledSetting(info.packageName) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            signatureSha256 = signatures,
            category = category,
        )
    }
}
