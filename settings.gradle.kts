pluginManagement {
    repositories {
        maven {
            url = uri("https://maven.myket.ir")
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupAndSubgroups("androidx.databinding")
            }
        }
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
        maven {
            url = uri("https://maven.myket.ir")
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx\\..*")
                includeGroupAndSubgroups("ir.tapsell")
                includeGroupAndSubgroups("org.chromium.net")
            }
        }
        google()
        mavenCentral()
        maven {
            url = uri("https://ads.maven.yandex.net/")
            content {
                includeGroup("com.yandex.android")
                includeGroupAndSubgroups("com.yandex.ads")
            }
        }
        maven {
            url = uri("https://jitpack.io")
        }
    }
}

rootProject.name = "AdsFly"
include(":app")
include(":xAdsFly-core")
include(":xAdsFly-admob")
include(":xAdsFly-tapsell")
include(":xAdsFly-yandex")
include(":xAdsFly-ump")
