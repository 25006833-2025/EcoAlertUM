import java.util.Properties
import java.io.FileInputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.services)
}

val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")

if (localPropertiesFile.exists()) {
    FileInputStream(localPropertiesFile).use {
        localProperties.load(it)
    }
}

// Live Firestore data is on by default (debug and release).
// Put USE_LIVE_DATA=false in local.properties to use bundled mock data.
val useLiveData = localProperties
    .getProperty("USE_LIVE_DATA", "true")
    .equals("true", ignoreCase = true)

// Local Mock AI toggle, disabled by default.
val useMockAi = localProperties
    .getProperty("USE_MOCK_AI", "false")
    .equals("true", ignoreCase = true)

// Google Maps key, kept out of Git (see README "Google Maps API Key Setup"). Empty means a grey Map tab.
val mapsApiKey: String = localProperties.getProperty("MAPS_API_KEY", "")
android {
    namespace = "com.ecoalertum.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ecoalertum.android"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        // Diambil secara automatik dari local.properties untuk Google Maps
        manifestPlaceholders["MAPS_API_KEY"] = mapsApiKey

        // Live Firestore data (needs a signed-in UM user).
        buildConfigField("boolean", "USE_LIVE_DATA", useLiveData.toString())

        // Local Mock AI toggle, disabled by default.
        buildConfigField("boolean", "USE_MOCK_AI", useMockAi.toString())

        // Local Firebase emulators (10.0.2.2). Only the debug build type turns this on.
        buildConfigField("boolean", "USE_FIREBASE_EMULATORS", "false")

        // Show the real Firebase error code under the friendly message (debug and userTest only).
        buildConfigField("boolean", "SHOW_ERROR_DETAILS", "false")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "USE_FIREBASE_EMULATORS", "true")
            buildConfigField("boolean", "SHOW_ERROR_DETAILS", "true")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // APK for user testing on students' phones, installed without the Play Store.
        // Uses the real Firebase project: USE_FIREBASE_EMULATORS is false, so no useEmulator() calls.
        // Signed with the local debug key (no keystore or password in the repo).
        create("userTest") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            isDebuggable = false
            versionNameSuffix = "-usertest"
            matchingFallbacks += listOf("release")
            // Fixed for this build, whatever local.properties says.
            buildConfigField("boolean", "USE_LIVE_DATA", "true")
            buildConfigField("boolean", "USE_MOCK_AI", "false")
            buildConfigField("boolean", "USE_FIREBASE_EMULATORS", "false")
            // Testers can screenshot the real error code.
            buildConfigField("boolean", "SHOW_ERROR_DETAILS", "true")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        // False positive: MainActivity is a ComponentActivity, not a FragmentActivity, so the old
        // Fragment 1.1.0 pulled in by Play Services never handles the permission result.
        disable += "InvalidFragmentVersionForActivityResult"
    }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.navigation.compose)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.storage)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.functions)
    implementation(libs.firebase.messaging)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.play.services.location)
    implementation(libs.coil.compose)
    implementation("com.google.maps.android:maps-compose:4.4.1")
    implementation("com.google.android.gms:play-services-maps:18.2.0")

}

// A user-test APK without the Maps key shows a grey Map tab on students' phones, so stop the build.
// Override for a quick build without the map: ./gradlew assembleUserTest -PallowMissingMapsKey=true
val allowMissingMapsKey = providers.gradleProperty("allowMissingMapsKey").orNull == "true"
tasks.matching { it.name == "preUserTestBuild" }.configureEach {
    doFirst {
        if (mapsApiKey.isBlank() && !allowMissingMapsKey) {
            throw GradleException(
                "MAPS_API_KEY is missing from local.properties, so the Map tab would be grey. " +
                    "Add the shared key (README, Google Maps API Key Setup), or pass -PallowMissingMapsKey=true."
            )
        }
    }
}
