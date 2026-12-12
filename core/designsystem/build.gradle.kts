plugins {
    alias(libs.plugins.omnikit.android.library)
    alias(libs.plugins.omnikit.android.compose)
}

android {
    namespace = "dev.omnikit.core.designsystem"
}

dependencies {
    implementation(libs.androidx.core.ktx)
    api(libs.androidx.compose.material.icons)
}
