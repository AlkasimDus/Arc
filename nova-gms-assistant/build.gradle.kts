/*
 * Root build script.
 *
 * Intentionally minimal: all real configuration lives in the per-module
 * build.gradle.kts files. Plugin versions are declared here once, in the
 * version catalog (gradle/libs.versions.toml), so every module stays
 * consistent and the catalog is the single source of truth.
 */
plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.kotlinAndroid) apply false
}

// Global configuration shared by all modules can be added here.
