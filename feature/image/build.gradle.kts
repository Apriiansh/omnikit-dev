plugins {
    alias(libs.plugins.omnikit.android.library)
    alias(libs.plugins.omnikit.android.compose)
    alias(libs.plugins.omnikit.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "dev.omnikit.feature.image"
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:jobs"))
    implementation(project(":core:storage"))
    implementation(project(":core:data"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.mlkit.subject.segmentation)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    testImplementation(libs.junit4)
}
