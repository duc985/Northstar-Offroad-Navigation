plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

// Module "Offline routing": routes to the destination on the device, computed by the built-in BRouter engine.
android {
    namespace = "app.northstar.brouter"
    compileSdk = 37
    defaultConfig { minSdk = 29 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Unit tests run on the JVM: Android calls in tested code (e.g. Log) return defaults
    testOptions { unitTests.isReturnDefaultValues = true }
    buildFeatures {
        compose = true
        // Service in a process of its own (IRoutingService)
        aidl = true
    }
}

dependencies {
    implementation(project(":module-api"))
    implementation(libs.activity.compose)
    implementation(libs.brouter.core)
    implementation(libs.brouter.mapaccess)
    // For CurvyModel: its base classes come from these
    implementation(libs.brouter.expressions)
    implementation(libs.brouter.codec)
    implementation(libs.brouter.util)

    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.launcher)
}

// The made-up road network is shared with the other fixtures
android.sourceSets["test"].resources.srcDir(rootProject.file("core/src/test/resources/fixtures"))

tasks.withType<Test>().configureEach { useJUnitPlatform() }
