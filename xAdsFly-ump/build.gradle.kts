plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.farad.xadsfly.ump"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        minSdk = 24
    }
}

dependencies {
    api(project(":xAdsFly-core"))
    implementation(libs.google.ump)
}
