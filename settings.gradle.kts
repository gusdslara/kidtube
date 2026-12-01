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
        // NewPipeExtractor (YouTube search and streams without an API key)
        maven("https://jitpack.io") {
            content { includeGroupByRegex("com\\.github\\.[Tt]eam[Nn]ew[Pp]ipe.*") }
        }
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "KidTube"
include(":app")
include(":core:model", ":core:common", ":core:database", ":core:datastore", ":core:youtube", ":core:data", ":core:download")
include(":core:designsystem", ":core:ui", ":core:player", ":core:network")
include(":feature:home", ":feature:parents", ":feature:remote")
include(":feature:phone", ":feature:tv")
include(":gl-updater")
