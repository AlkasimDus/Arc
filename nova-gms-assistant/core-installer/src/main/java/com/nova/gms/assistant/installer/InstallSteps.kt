package com.nova.gms.assistant.installer

import com.nova.gms.assistant.model.CompatibilityStatus
import com.nova.gms.assistant.model.InstallStep

/**
 * The guided installation workflow.
 *
 * The workflow is INTENTIONALLY user-driven: the app never installs, flashes,
 * uninstalls, or modifies the system partition on the user's behalf. Every
 * step is either manual (user action) or a checked action that the user
 * explicitly completes. The UI shows progress that reflects what the user
 * has ACTUALLY done, never what was attempted.
 */
object InstallSteps {
    fun all(): List<InstallStep> = listOf(
        InstallStep(
            id = "backup",
            title = "Backup your data",
            description = "Before any package installation, back up photos, contacts and documents. This is your safety net.",
            manual = true,
            guidance = "Use Huawei Cloud / AppGallery backup / Google Drive (or an SD card) to back up your photos, contacts and documents.",
        ),
        InstallStep(
            id = "uninstall-legacy-gms",
            title = "Uninstall conflicting legacy GMS",
            description = "If any official-looking Google packages are installed, they must be uninstalled before microG can install cleanly.",
            manual = true,
            guidance = "Settings > Apps & services > Search 'Google' / 'Play Store' / 'Google Play Services' > Uninstall. Do NOT uninstall HMS, AppGallery or system tools.",
        ),
        InstallStep(
            id = "download-microg",
            title = "Download microG (-hw builds)",
            description = "Download microG Services and microG Companion (-hw builds) from the official microG sources.",
            manual = true,
            guidance = "Either search 'microG' in Huawei AppGallery (Me > Search > microG) or download the -hw APKs from ${ExpectedHashes.RELEASE_URL}.",
        ),
        InstallStep(
            id = "verify-signatures",
            title = "Verify signature and digest",
            description = "Verify the downloaded APK's sha256 against the documented value below. Do NOT install anything that does not match.",
            manual = true,
            guidance = "Expected sha256 for microG Services (-hw): ${ExpectedHashes.MICROG_SERVICES_HW_SHA256}. Expected sha256 for microG Companion (-hw): ${ExpectedHashes.MICROG_COMPANION_HW_SHA256}. Use the in-app verifier (Dashboard > Verify APK file) if possible.",
        ),
        InstallStep(
            id = "install-microg-services",
            title = "Install microG Services",
            description = "Install com.google.android.gms-252432036-hw.apk (or the current equivalent).",
            manual = true,
            guidance = "User-side install via a trusted file source. Unknown-sources permission may need to be granted; grant it ONLY to the browser or file manager you used. Never grant it to unknown apps.",
        ),
        InstallStep(
            id = "install-microg-companion",
            title = "Install microG Companion",
            description = "Install com.android.vending-84022636-hw.apk (or the current equivalent).",
            manual = true,
            guidance = "Required alongside microG Services — Companion is what supplies the account-registration UI and install helper.",
        ),
        InstallStep(
            id = "microg-settings",
            title = "Configure microG Services",
            description = "Open microG Services and enable background services (the only supported setup).",
            manual = true,
            guidance = "Open microG Services > Settings > enable 'Background services'. Tick both checkboxes if prompted.",
        ),
        InstallStep(
            id = "reboot",
            title = "Reboot the device",
            description = "Reboot the phone. Without reboot everything may be unpredictable (per microG docs).",
            manual = true,
            guidance = "Power off, then power back on. Do not skip this step.",
        ),
        InstallStep(
            id = "install-aurora",
            title = "Install Aurora Store",
            description = "Aurora Store is the original-source Play Store replacement for HMS devices.",
            manual = true,
            guidance = "Download Aurora Store from https://aurora.needrom.dev/ or from Huawei AppGallery, then install it.",
        ),
        InstallStep(
            id = "aurora-configure",
            title = "Configure Aurora Store",
            description = "Point Aurora Store at microG for app installs.",
            manual = true,
            guidance = "Open Aurora Store > Settings > Installer method > microG installer.",
        ),
        InstallStep(
            id = "verify-signin",
            title = "Sign in with Google",
            description = "Run the microG self-check and sign in with your Google account.",
            manual = true,
            guidance = "Open microG Services > Self-Check, then sign in via Aurora Store or any Google app. NEVER enter your Google password anywhere other than the Google account screen Google itself shows.",
        ),
        InstallStep(
            id = "battery-optimization",
            title = "Disable battery optimization",
            description = "Per microG docs, microG Services needs background permission.",
            manual = true,
            guidance = "Settings > Apps > microG Services > Battery > Unrestricted (and disable any system-level battery saver for microG).",
        ),
        InstallStep(
            id = "run-tests",
            title = "Run compatibility tests",
            description = "Open the Tests screen and run all tests. Failures are recorded, never hidden.",
            manual = true,
            guidance = "Use the Compatibility Tests screen from the navigation bar.",
        ),
    )

    fun reset(): List<InstallStep> = all()
}
