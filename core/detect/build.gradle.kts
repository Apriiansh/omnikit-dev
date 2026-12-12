plugins {
    alias(libs.plugins.omnikit.android.library)
}

android {
    namespace = "dev.omnikit.core.detect"
}

dependencies {
    testImplementation(libs.junit4)
}
