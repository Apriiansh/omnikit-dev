plugins {
    alias(libs.plugins.omnikit.android.library)
    alias(libs.plugins.omnikit.android.hilt)
}

android {
    namespace = "dev.omnikit.core.telemetry"
}

dependencies {
    implementation(libs.sentry.android)
    implementation(libs.posthog.android)
}
