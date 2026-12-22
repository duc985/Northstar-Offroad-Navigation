pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Mapsforge is no longer published to Maven Central since 0.26
        maven("https://jitpack.io") {
            content { includeGroup("com.github.mapsforge.mapsforge") }
        }
    }
}

rootProject.name = "northstar"
include(":core", ":module-api", ":app", ":modules:recording", ":modules:ridelog", ":modules:autostart", ":modules:remote", ":modules:brouter", ":modules:graphhopper", ":modules:group", ":modules:publiclands", ":modules:overlays")
