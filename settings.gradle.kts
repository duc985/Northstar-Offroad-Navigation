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
        // Mapsforge is no longer published to Maven Central since 0.26, BRouter never was
        maven("https://jitpack.io") {
            content { includeGroup("com.github.mapsforge.mapsforge"); includeGroup("com.github.abrensch.brouter") }
        }
    }
}

rootProject.name = "northstar"
include(":core", ":module-api", ":app", ":modules:recording", ":modules:ridelog", ":modules:autostart", ":modules:remote", ":modules:brouter", ":modules:graphhopper", ":modules:group", ":modules:publiclands", ":modules:overlays", ":modules:camera")

// Field test for controlling Insta360 cameras – an app of its own, not part of Northstar
include(":cameratest")
project(":cameratest").projectDir = file("tools/cameratest")

// Field test for messages of an iPhone on the tablet – also an app of its own
include(":phonetest")
project(":phonetest").projectDir = file("tools/phonetest")
