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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven {
            url = uri("https://maven-central.storage-download.googleapis.com/maven2")
        }
        mavenCentral()
    }
}

rootProject.name = "CyberMux"

include(":app")
include(":core:model")
include(":core:security")
include(":core:localization")
include(":core:designsystem")
include(":core:database")
include(":core:network")
include(":vpn:config")
include(":vpn:scanner")
include(":vpn:engines")
include(":feature:home")
include(":feature:cleanip")
include(":feature:cloudflare")
include(":feature:aether")
include(":feature:tor")
include(":feature:ai")
include(":feature:admin")
include(":feature:settings")
include(":feature:telegram")
include(":feature:psiphon")
