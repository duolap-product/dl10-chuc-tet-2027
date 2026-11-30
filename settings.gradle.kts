pluginManagement {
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
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Pangle (TikTok for Business) SDK & AdMob Mediation Adapter
        maven { url = uri("https://artifact.bytedance.com/repository/pangle/") }
    }
}

rootProject.name = "Chúc Tết 2027 - Đếm ngược & Tử vi"
include(":app")
