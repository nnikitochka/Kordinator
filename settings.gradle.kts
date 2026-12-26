pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "kordinator"

include(":kordinator-main")

include("kordinator-api")
include(":kordinator-domain")
include(":kordinator-repositories")
include(":kordinator-persistence")

include(":kordinator-model")
include(":kordinator-application")
include(":kordinator-http")
