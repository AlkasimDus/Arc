package com.nova.gms.assistant.diagnostics

import java.io.File

/**
 * Best-effort root detection.
 *
 * This is a HEURISTIC. It cannot be definitive on every build, and it is
 * deliberately conservative: it reports "not detected" unless one of the
 * known su/magisk/SuperSU indicator files is present. The installer never
 * depends on this; it is only informational.
 */
object RootDetection {
    private val knownMarkers = listOf(
        "/system/xbin/su",
        "/system/bin/su",
        "/system/xbin/supersu",
        "/sbin/su",
        "/su/bin",
        "/su/xbin",
        "/sbin/magisk",
        "/magisk/.system_root",
        "/system/etc/init.d/99su",
        "/system/xbin/busybox",
    )

    fun detect(): Boolean = knownMarkers.any { File(it).exists() }

    fun detectedPaths(): List<String> = knownMarkers.filter { File(it).exists() }
}
