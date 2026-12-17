plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

// Module "Offline routing": routes to the destination from the BRouter app (installed separately) on the device.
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
        // BRouter's service interface (btools.routingapp.IBRouterService)
        aidl = true
    }
}

dependencies {
    implementation(project(":module-api"))
    implementation(libs.activity.compose)

    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.withType<Test>().configureEach { useJUnitPlatform() }
