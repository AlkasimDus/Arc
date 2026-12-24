import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Arc app module — single-module, package-by-feature (docs/06-architecture.md A1)
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val friendMatchScreenshotDirectory = layout.buildDirectory
    .dir("reports/friend-match-screenshots")

android {
    namespace = "com.arc.app"
    // Compose BOM 2026.12.00 / material3 1.5.0 / core 1.19.1 AAR metadata requires
    // compileSdk 37.1+; android-37.2 installed, so compile-only 37.2.
    // targetSdk stays 36 (runtime behavior unchanged), minSdk 24 (PRD §NFR).
    // AGP 9.5.3 minor-API DSL (old setters removed in AGP 10).
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    // Feature-scoped resources for the Home tab (HOMEPAGE-SPEC v1 logo & placeholders)
    sourceSets {
        getByName("main") {
            res.srcDir("src/main/java/com/arc/app/feature/home/ui/res")
        }
    }

    defaultConfig {
        applicationId = "com.arc.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        // Publishable keys only — protected by RLS; never a secret (docs/06-architecture.md §8)
        buildConfigField("String", "SUPABASE_URL", "\"https://krqhbunzsyzooghthhwt.supabase.co\"")
        buildConfigField(
            "String",
            "SUPABASE_ANON_KEY",
            "\"eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImtycWhidW56c3l6b29naHRoaHd0Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTczNzQwODksImV4cCI6MjExMjk1MDA4OX0.iCMJE8cpbOPPPc_Lsc97ACf83K8sMeQH8bK3hiPzRhI\""
        )
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            // Stage 9b: Robolectric needs merged manifest + resources on the JVM
            isIncludeAndroidResources = true
            all {
                // TEMP (ARC-52 debug): print full assertion messages to the console.
                it.testLogging { container ->
                    container.showStandardStreams = true
                    container.exceptionFormat =
                        org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                }
                // Serve Robolectric's android-all jar from ext4: reads of ~/.m2
                // on JuiceFS FUSE stall the test worker in D-state.
                it.systemProperty("robolectric.offline", "true")
                it.systemProperty("robolectric.dependency.dir", "/var/tmp/robolectric-deps")
                it.systemProperty(
                    "friendmatch.screenshotDir",
                    friendMatchScreenshotDirectory.get().asFile.absolutePath,
                )
                it.systemProperty(
                    "home.screenshotDir",
                    layout.buildDirectory.dir("reports/home-screenshots").get().asFile.absolutePath,
                )
                // Cap worker heap + lean GC: this 2 GB box leaves ~950 MB for
                // gradle daemon + test worker combined; anything bigger and the
                // kernel OOM killer takes a process mid-suite.
                it.maxHeapSize = "300m"
                // The hosted CI runner has more headroom; keep the lean local limit.
                val metaspace = if (System.getenv("CI") == "true") "384m" else "160m"
                it.jvmArgs("-XX:+UseSerialGC", "-XX:MaxMetaspaceSize=$metaspace")
            }
        }
    }
}

// Built-in Kotlin (AGP 9): compiler options live at project level, not android.kotlinOptions
kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

dependencies {
    // UI — Compose via BOM (Stage 5 design system)
    implementation(platform(libs.compose.bom))
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    debugImplementation(libs.compose.ui.tooling)

    // Navigation (5-tab shell, docs/04 §1)
    implementation(libs.navigation.compose)

    // Lifecycle / UDF (docs/06 A3)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)

    // DI (docs/06 A6)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    // Local storage (docs/06 A5)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)

    // Backend — supabase-kt only (docs/06 A4)
    // Ktor engine (supabase-kt ships ktor-client-core without one)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.auth)
    implementation(libs.supabase.realtime)
    implementation(libs.supabase.storage)
    implementation(libs.kotlinx.serialization.json)

    // Avatar loading and caching (ARC-31)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    // Tests (docs/06 §9) — Stage 9: JVM contract suite + Robolectric UI tests
    testImplementation(libs.junit)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.kotlinx.coroutines.test)
}
