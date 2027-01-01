import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.northstar"
    compileSdk = 37

    defaultConfig {
        // The code keeps the namespace app.northstar. Never change the id again: Android would treat it as a new app
        applicationId = "io.github.duc985.northstar"
        minSdk = 29
        targetSdk = 36
        versionCode = 42
        versionName = "0.7.6.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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

    // F-Droid: no dependency block encrypted for Google in the APK, and nothing in it that depends on the build folder
    // (builds from the source zip have no git), so that F-Droid can rebuild exactly the same APK
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    buildTypes {
        release {
            vcsInfo.include = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        // Optimized build for field tests on the tablet: like release and signed with the release key, so a tester can later
        // update to a release or the F-Droid version. Without keystore/ it falls back to the debug key.
        // Debug builds run Compose noticeably slower (menus open late).
        create("fieldtest") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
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
    implementation(project(":modules:camera"))
    implementation(project(":modules:phone"))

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

    // Device tests: only through tools/device-tests.sh, see below
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.uiautomator)
}

// The made-up road network of the routing tests
android.sourceSets["androidTest"].assets.srcDir(rootProject.file("core/src/test/resources/fixtures/routing"))

// Gradle's own device test tasks uninstall Northstar afterwards – on a rider's tablet with all maps and tracks – and
// can't restart the app between two tests. tools/device-tests.sh runs the tests, on emulators only.
tasks.matching { it.name.startsWith("connected") && it.name.endsWith("AndroidTest") }.configureEach {
    doFirst { throw GradleException("Use tools/device-tests.sh (emulator only): this task would delete Northstar's maps and tracks from the device") }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Fuzz tests: a few hundred inputs per build; a deep run with -Pfuzz.iterations=20000
    systemProperty("fuzz.iterations", providers.gradleProperty("fuzz.iterations").getOrElse("200"))
    // Local (unversioned) test data – map files for the map fuzz test
    systemProperty("northstar.testdata", rootProject.file("testdata").absolutePath)
}
