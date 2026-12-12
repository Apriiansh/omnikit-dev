plugins {
    alias(libs.plugins.omnikit.android.library)
    alias(libs.plugins.omnikit.android.hilt)
}

android {
    namespace = "dev.omnikit.core.jobs"
}

dependencies {
    api(project(":core:data"))
    api(project(":core:detect"))
    implementation(project(":core:telemetry"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
}
