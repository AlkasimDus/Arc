/*
 * Root build script.
 *
 * Intentionally minimal: all real configuration lives in the per-module
 * build.gradle.kts files. Plugin versions are declared once, in the
 * version catalog (gradle/libs.versions.toml), so every module stays
 * consistent and the catalog is the single source of truth.
 *
 * NOTE: no `plugins {}` block here. A root block that puts AGP / the Kotlin
 * plugin on the classpath (with apply false) makes every library module
 * fail to resolve `com.android.library` — "the plugin is already on the
 * classpath with an unknown version" — because the module requests the
 * same plugin with a version. Modules therefore apply their own plugins
 * directly via catalog aliases.
 */
