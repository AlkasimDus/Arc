plugins {
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.kotlinAndroid)
}

android {
    namespace = "com.nova.gms.assistant.testing"
    compileSdk = 35
}

dependencies {
    implementation(project(":core-model"))
    implementation(project(":core-diagnostics"))
    implementation(libs.core.ktx)
}
