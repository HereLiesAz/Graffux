pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}

plugins {
    // Resolves a matching JetBrains Runtime toolchain for the hot-reload preview module when not
    // launched from an IDE that already bundles one (see tools/hotreload-preview/build.gradle.kts).
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        exclusiveContent {
            forRepository { maven("https://raw.githubusercontent.com/HereLiesAz/AzNavRail/update-maven/") }
            filter {
                includeModule("com.github.HereLiesAz.AzNavRail", "aznavrail-updates-compat")
                includeModule("com.github.HereLiesAz.AzNavRail", "aznavrail-updates-play-compat")
            }
        }
        google()
        mavenCentral()
        maven {
            url = uri("https://jitpack.io")
            content {
                includeGroup("com.github.HereLiesAz.AzNavRail")
                includeGroup("com.github.HereLiesAz.convey")
                includeGroup("com.github.HereLiesAz.Conveyance")
            }
        }
    }
}
rootProject.name = "Graffux"
include(":app")
include(":core:common", ":core:domain", ":core:data", ":core:nativebridge", ":core:design", ":core:engine", ":core:ml")
include(":feature:editor")
include(":tools:hotreload-preview")
include(":desktop")
