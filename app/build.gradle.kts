plugins {
    alias(libs.plugins.omnikit.android.application)
    alias(libs.plugins.omnikit.android.compose)
    alias(libs.plugins.omnikit.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "dev.omnikit.app"

    defaultConfig {
        applicationId = "dev.omnikit.app"
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures {
        buildConfig = true
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("full") {
            dimension = "distribution"
            applicationIdSuffix = ".full"
            buildConfigField("boolean", "YOUTUBE_ENABLED", "true")
            buildConfigField("String", "FLAVOR_LABEL", "\"Full\"")
        }
        create("play") {
            dimension = "distribution"
            buildConfigField("boolean", "YOUTUBE_ENABLED", "false")
            buildConfigField("String", "FLAVOR_LABEL", "\"Play\"")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:detect"))
    implementation(project(":core:data"))
    implementation(project(":core:storage"))
    implementation(project(":core:jobs"))
    implementation(project(":core:telemetry"))
    implementation(project(":feature:home"))
    implementation(project(":feature:activity"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:image"))
    implementation(project(":feature:pdf"))
    implementation(project(":feature:ocr"))
    implementation(project(":feature:media"))
    implementation(project(":feature:downloader"))
    implementation(project(":feature:search"))
    implementation(project(":feature:watermark"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit4)
}
