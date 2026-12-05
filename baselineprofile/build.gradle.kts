// Generates the app's Baseline Profile and measures what it buys.
//
// Run on a phone (API 28+) with the rep signed in, so the journeys reach the
// screens a rep actually opens:
//   ./gradlew :app:generateBaselineProfile        writes app/src/release/generated/
//   ./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest
// The second prints cold-start times with and without the profile.
//
// Over wireless debugging, a connection that drops for a moment fails the Gradle
// task even though the phone carries on. The same run, detached from adb, with
// the results left on the phone (Git Bash: export MSYS_NO_PATHCONV=1 first):
//   ./gradlew :app:assembleBenchmarkRelease :baselineprofile:assembleBenchmarkRelease
//   adb install -r app/build/outputs/apk/benchmarkRelease/app-benchmarkRelease.apk
//   adb install -r baselineprofile/build/outputs/apk/benchmarkRelease/baselineprofile-benchmarkRelease.apk
//   adb shell "nohup am instrument -w -r -e class com.tinhcd.myesalessfa.baselineprofile.StartupBenchmark
//     com.tinhcd.myesalessfa.baselineprofile/androidx.test.runner.AndroidJUnitRunner > /data/local/tmp/bench.out 2>&1 &"
//   adb shell cat /data/local/tmp/bench.out     # done once it ends in INSTRUMENTATION_CODE
// (-w matters: UI Automator needs the instrumenting shell alive until the end.)
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.tinhcd.myesalessfa.baselineprofile"
    compileSdk { version = release(37) }

    defaultConfig {
        // Profiles are captured on API 28+; older phones still receive them.
        minSdk = 28
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":app"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

// The connected phone, not a Gradle-managed emulator: the journeys need a
// signed-in rep, which only a real session on a real device has.
baselineProfile {
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.junit)
    implementation(libs.androidx.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
