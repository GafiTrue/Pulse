pluginManagement {
    repositories {
        google()
        // AGP also resolves release lint tooling through the plugin repositories.
        maven("https://repo1.maven.org/maven2")
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Sonatype's canonical Central endpoint, with the same published coordinates.
        maven("https://repo1.maven.org/maven2")
    }
}
rootProject.name = "Pulse"
include(":app")
