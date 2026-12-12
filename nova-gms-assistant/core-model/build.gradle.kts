plugins {
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.kotlinAndroid)
}

android {
    namespace = "com.nova.gms.assistant.model"
    compileSdk = 35
}

dependencies {
    implementation(libs.core.ktx)
}
