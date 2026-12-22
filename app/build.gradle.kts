import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.northstar"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.northstar"
        minSdk = 29
        targetSdk = 36
        versionCode = 33
        versionName = "0.6.6"
    }

    // Release signing from a local, unversioned file (keystore/keystore.properties)
    val signingProps = rootProject.file("keystore/keystore.properties").takeIf { it.exists() }?.let { f ->
        Properties().apply { f.inputStream().use { load(it) } }
    }
    signingConfigs {
        if (signingProps != null) create("release") {
            storeFile = file(signingProps.getProperty("storeFile"))
            storePassword = signingProps.getProperty("storePassword")
            keyAlias = signingProps.getProperty("keyAlias")
            keyPassword = signingProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        // Optimized build for field tests on the tablet (no keystore needed): like release, signed with the debug key,
        // so it installs over a debug build. Debug builds run Compose noticeably slower (menus open late).
        create("fieldtest") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
        // Test app for the region overlays, installed next to Northstar (own id and data). Its packs are built with
        // tools/overlays/build_pack.py into src/overlaytest/assets/overlays (not in the repo).
        create("overlaytest") {
            initWith(getByName("fieldtest"))
            applicationIdSuffix = ".overlaytest"
            versionNameSuffix = "-byways1"
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Unit tests run on the JVM: Android calls in tested code (e.g. Log) return defaults
    testOptions { unitTests.isReturnDefaultValues = true }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":module-api"))
    // Feature modules (switched on/off in Menu → Modules)
    implementation(project(":modules:recording"))
    implementation(project(":modules:ridelog"))
    implementation(project(":modules:autostart"))
    implementation(project(":modules:remote"))
    implementation(project(":modules:brouter"))
    implementation(project(":modules:graphhopper"))
    implementation(project(":modules:group"))
    implementation(project(":modules:publiclands"))
    implementation(project(":modules:overlays"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.coroutines.android)
    debugImplementation(libs.compose.ui.tooling)

    // Map engine
    implementation(libs.mapsforge.core)
    implementation(libs.mapsforge.map)
    implementation(libs.mapsforge.map.reader)
    implementation(libs.mapsforge.themes)
    implementation(libs.mapsforge.map.android)
    implementation(libs.androidsvg)

    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.launcher)
    testImplementation(libs.coroutines.test)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Fuzz tests: a few hundred inputs per build; a deep run with -Pfuzz.iterations=20000
    systemProperty("fuzz.iterations", providers.gradleProperty("fuzz.iterations").getOrElse("200"))
    // Local (unversioned) test data – map files for the map fuzz test
    systemProperty("northstar.testdata", rootProject.file("testdata").absolutePath)
}
