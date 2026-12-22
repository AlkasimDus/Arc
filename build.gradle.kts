// Arc — root build file (AGP 9 + built-in Kotlin; see docs/06-architecture.md)
// NOTE: no org.jetbrains.kotlin.android plugin — AGP 9 compiles Kotlin natively.
// Declaring the compose-compiler / serialization plugins (Kotlin 2.4.21) here aligns KGP.

// Build outputs live on LOCAL disk (/var/tmp), not the network-mounted workspace:
// thousands of small intermediate files over JuiceFS stalled earlier builds.
allprojects {
    layout.buildDirectory = file("/var/tmp/earena-build/${project.name}")
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}
