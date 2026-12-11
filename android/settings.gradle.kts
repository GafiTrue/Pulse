pluginManagement {
    repositories {
        google()
        // AGP resolves release lint tooling through the plugin repositories as well.
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Apache-listed Central mirror first to avoid CDN throttling on CI runners.
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
    }
}
rootProject.name = "Pulse"
include(":app")
