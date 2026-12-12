plugins {
    alias(libs.plugins.omnikit.android.library)
    alias(libs.plugins.omnikit.android.compose)
    alias(libs.plugins.omnikit.android.hilt)
}

android {
    namespace = "dev.omnikit.feature.home"
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:detect"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
}
