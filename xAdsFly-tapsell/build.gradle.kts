plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.farad.xadsfly.tapsell"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        minSdk = 24
    }
}

dependencies {
    api(project(":xAdsFly-core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.tapsell.core)
    implementation(libs.tapsell.legacy)
}
