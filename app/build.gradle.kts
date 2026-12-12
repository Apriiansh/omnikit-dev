plugins {
    alias(libs.plugins.omnikit.android.application)
    alias(libs.plugins.omnikit.android.compose)
    alias(libs.plugins.omnikit.android.hilt)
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
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    testImplementation(libs.junit4)
}
