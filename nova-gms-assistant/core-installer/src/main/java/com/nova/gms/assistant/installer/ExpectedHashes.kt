package com.nova.gms.assistant.installer

/**
 * Published, documented component identity values.
 *
 * These come directly from the official microG release page for
 * v0.3.18.252432 (Nov 12, 2026), verified by hand against github.com/microg/GmsCore/releases.
 * If the release ever changes, this file must be updated BEFORE the
 * installer uses it — never silently.
 */
object ExpectedHashes {
    const val RELEASE_URL = "https://github.com/microg/GmsCore/releases/tag/v0.3.18.252432"

    const val MICROG_SERVICES_HW = "com.google.android.gms-252432036-hw.apk"
    const val MICROG_SERVICES_HW_SHA256 = "6707c9e124bd81c073d701028fcfe86ce6a6a444ddd1b33c46979bbafbb99959"
    const val MICROG_SERVICES_HW_BYTES = 95445667L

    const val MICROG_COMPANION_HW = "com.android.vending-84022636-hw.apk"
    const val MICROG_COMPANION_HW_SHA256 = "290a86f23e51cd9dabc3dd23270fa3251434b890c5a11825c728bf21abfe7969"
    const val MICROG_COMPANION_HW_BYTES = 4214195L

    /** GPG detached signatures ship as .asc files next to the apks. */
    const val GPG_SIG_NOTE = "Each -hw.apk in the release ships together with a matching .asc detached signature. Verify with `gpg --verify com.google.android.gms-252432036-hw.apk.asc com.google.android.gms-252432036-hw.apk` after retrieving the project maintainer's public key from the microG GitHub organization. Do NOT skip this."
}
