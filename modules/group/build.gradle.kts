plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

// Module "Group ride": other riders over LoRa (Meshtastic nodes, Bluetooth LE), quick messages, meeting points.
android {
    namespace = "app.northstar.group"
    compileSdk = 37
    defaultConfig { minSdk = 29 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Unit tests run on the JVM: Android calls in tested code (e.g. Log) return defaults
    testOptions { unitTests.isReturnDefaultValues = true }
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":module-api"))
    implementation(libs.activity.compose)
    implementation(libs.zxing.core)
    // Its own zxing core is replaced by the newer one above
    implementation(libs.zxing.embedded) { isTransitive = false }

    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.withType<Test>().configureEach { useJUnitPlatform() }
