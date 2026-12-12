plugins {
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.kotlinAndroid)
}

android {
    namespace = "com.nova.gms.assistant.diagnostics"
    compileSdk = 35
}

dependencies {
    implementation(project(":core-model"))
    implementation(libs.core.ktx)
}
