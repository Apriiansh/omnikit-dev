pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "omnikit-dev"

include(":app")
include(":core:designsystem")
include(":core:detect")
include(":core:data")
include(":core:storage")
include(":core:jobs")
include(":core:telemetry")
include(":feature:home")
include(":feature:activity")
include(":feature:settings")
include(":feature:image")
include(":feature:pdf")
include(":feature:ocr")
include(":feature:media")
include(":feature:downloader")
include(":feature:search")
include(":feature:watermark")
