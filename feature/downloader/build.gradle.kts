import java.util.Properties

plugins {
    alias(libs.plugins.omnikit.android.library)
    alias(libs.plugins.omnikit.android.compose)
    alias(libs.plugins.omnikit.android.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.chaquopy)
}

android {
    namespace = "dev.omnikit.feature.downloader"

    defaultConfig {
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }
}

val localProps =
    Properties().apply {
        val f = rootProject.file("local.properties")
        if (f.exists()) f.inputStream().use(::load)
    }

chaquopy {
    defaultConfig {
        version = "3.11"
        localProps.getProperty("chaquopy.buildPython")?.takeIf { it.isNotBlank() }?.let { py ->
            buildPython(py)
        }
        pip {
            install("yt-dlp")
        }
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:jobs"))
    implementation(project(":core:storage"))
    implementation(project(":core:data"))
    implementation(project(":core:detect"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit4)
}
