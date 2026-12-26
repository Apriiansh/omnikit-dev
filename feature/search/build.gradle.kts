plugins {
    alias(libs.plugins.omnikit.android.library)
    alias(libs.plugins.omnikit.android.compose)
    alias(libs.plugins.omnikit.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "dev.omnikit.feature.search"
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:detect"))
    implementation(project(":core:data"))
    implementation(project(":core:telemetry"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.appsearch)
    implementation(libs.androidx.appsearch.local.storage)
    implementation(libs.androidx.concurrent.futures.ktx)
    implementation(libs.mlkit.genai.embedding)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.pdfbox.android)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
