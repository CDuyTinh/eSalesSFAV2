// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.baselineprofile) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.google.services) apply false
}

// Every Compose module: the classes declared stable in compose-stability.conf,
// and compiler reports on request:
//   ./gradlew :app:compileReleaseKotlin :core:compileReleaseKotlin -PcomposeReports
// writes build/compose_compiler/ in each Compose module: per composable whether
// it can be skipped, per class whether Compose treats it as stable, and totals.
val stabilityConfig = layout.projectDirectory.file("compose-stability.conf")
subprojects {
    pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose") {
        extensions.configure<org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension> {
            stabilityConfigurationFiles.add(stabilityConfig)
            if (providers.gradleProperty("composeReports").isPresent) {
                val dir = layout.buildDirectory.dir("compose_compiler")
                reportsDestination.set(dir)
                metricsDestination.set(dir)
            }
        }
    }
}

// AGP 9.2.1 compiles with Kotlin 2.2.0, which refuses to read class metadata
// newer than 2.3.0. Left alone, transitive dependencies drag kotlin-stdlib up
// to 2.4.0 and every file that touches `Unit` fails to compile. Pinning the
// stdlib keeps the whole graph inside what the compiler can actually read.
allprojects {
    configurations.configureEach {
        resolutionStrategy {
            force("org.jetbrains.kotlin:kotlin-stdlib:${libs.versions.kotlinStdlib.get()}")
        }
    }
}
