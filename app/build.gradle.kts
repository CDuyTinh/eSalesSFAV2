import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    // Destinations are @Serializable types (navigation/Route.kt).
    alias(libs.plugins.kotlin.serialization)
    // Reads app/google-services.json (Firebase project esalesv2) for FCM.
    alias(libs.plugins.google.services)
    // Ships the profile :baselineprofile generates (src/release/generated).
    alias(libs.plugins.baselineprofile)
    // Screenshot tests: ./gradlew :app:recordRoborazziDebug / :app:verifyRoborazziDebug
    alias(libs.plugins.roborazzi)
}

// The reference images live with the code, so a change to a screen shows up in
// review as a changed picture.
roborazzi {
    outputDir.set(file("src/screenshots"))
}

/**
 * A release's version, from the tag CI builds it for: -PreleaseVersion=1.4.2
 * gives versionName "1.4.2" and versionCode 10402 (major × 10000 + minor ×
 * 100 + patch), so each later tag installs over the one before and the
 * server's sfa_version_* settings can name it. Null on a developer's machine,
 * which builds 1.0 (1).
 */
val releaseVersion: String? = providers.gradleProperty("releaseVersion").orNull

fun versionCodeOf(version: String): Int {
    val (major, minor, patch) = Regex("""(\d+)\.(\d{1,2})\.(\d{1,2})""").matchEntire(version)?.destructured
        ?: error("releaseVersion is major.minor.patch with minor and patch below 100, not \"$version\"")
    return major.toInt() * 10_000 + minor.toInt() * 100 + patch.toInt()
}

/** The release signing key, read where the build runs; never in git. */
data class ReleaseKey(val storeFile: String, val storePassword: String, val keyAlias: String, val keyPassword: String)

/**
 * From local.properties on a developer's machine (release.storeFile,
 * release.storePassword, release.keyAlias, release.keyPassword), or from the
 * environment on CI (RELEASE_STORE_FILE ... RELEASE_KEY_PASSWORD, set from
 * GitHub Secrets). Null when either is incomplete.
 */
val releaseKey: ReleaseKey? = run {
    val props = Properties().apply {
        val f = rootProject.file("local.properties")
        if (f.exists()) f.inputStream().use { stream -> load(stream) }
    }
    fun value(property: String, env: String): String? = props.getProperty(property) ?: System.getenv(env)
    ReleaseKey(
        storeFile = value("release.storeFile", "RELEASE_STORE_FILE") ?: return@run null,
        storePassword = value("release.storePassword", "RELEASE_STORE_PASSWORD") ?: return@run null,
        keyAlias = value("release.keyAlias", "RELEASE_KEY_ALIAS") ?: return@run null,
        keyPassword = value("release.keyPassword", "RELEASE_KEY_PASSWORD") ?: return@run null,
    )
}

android {
    // Robolectric reads the merged resources: the Compose UI tests check what the
    // screens actually say.
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    namespace = "com.tinhcd.myesalessfa"
    compileSdk { version = release(37) }

    defaultConfig {
        applicationId = "com.tinhcd.myesalessfa"
        minSdk = 26
        targetSdk = 37
        versionCode = releaseVersion?.let { versionCodeOf(it) } ?: 1
        versionName = releaseVersion ?: "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // The Maps key, from local.properties like every other key here (or
        // MAPS_API_KEY on CI), so it never reaches git. Empty is a working
        // build with a blank grey map rather than a failing one: a missing key
        // must not stop someone compiling the other nine screens.
        val props = Properties().apply {
            val f = rootProject.file("local.properties")
            if (f.exists()) f.inputStream().use { stream -> load(stream) }
        }
        manifestPlaceholders["mapsApiKey"] = props.getProperty("maps.apiKey") ?: System.getenv("MAPS_API_KEY") ?: ""
    }

    signingConfigs {
        releaseKey?.let { key ->
            create("release") {
                storeFile = file(key.storeFile)
                storePassword = key.storePassword
                keyAlias = key.keyAlias
                keyPassword = key.keyPassword
            }
        }
    }

    buildTypes {
        release {
            // R8: shrinks, optimises and obfuscates the code, then drops the
            // resources nothing uses any more. The libraries bring their own keep
            // rules; the app's are in proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The release key where it is configured. Elsewhere (the CI check
            // builds debug only) the debug key, so the build still configures
            // and the benchmark types the profile plugin derives from this one
            // install; but never for a versioned release, which a tester would
            // install and then be unable to update from the real key.
            signingConfig = signingConfigs.findByName("release")
                ?: if (releaseVersion != null) {
                    error("A versioned release needs the release key: RELEASE_STORE_FILE ... RELEASE_KEY_PASSWORD")
                } else {
                    signingConfigs.getByName("debug")
                }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        // The sign-in screen shows the build number, which is the first thing
        // support asks a rep for.
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(project(":domain"))
    implementation(project(":core"))
    // :data is present only so Hilt can see the bindings in di/. Screens must
    // talk to :domain interfaces — ArchitectureTest enforces that.
    implementation(project(":data"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.barcode)
    implementation(libs.androidx.glance.appwidget)
    // Installs the Baseline Profile on a sideloaded APK, where no store does it.
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))
    implementation(libs.androidx.paging.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    // The report menu's illustrations, kept as the legacy app's SVG files.
    implementation(libs.coil.svg)
    implementation(libs.play.services.maps)
    implementation(libs.maps.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)
    // SavedStateHandle(route) for ViewModels that read their destination with toRoute().
    testImplementation(libs.androidx.navigation.testing)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.preview.scanner)
    testImplementation(libs.composable.preview.scanner)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
