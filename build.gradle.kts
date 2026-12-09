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
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.roborazzi) apply false
    // Applied here too: the root project holds the report merged from every module.
    alias(libs.plugins.kover)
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
val kotlinStdlib = libs.versions.kotlinStdlib.get()
allprojects {
    configurations.configureEach {
        // Not detekt's own classpath: it runs its own, newer Kotlin compiler in a
        // separate worker, and never meets the app's code as compiled classes.
        if (!name.startsWith("detekt")) {
            resolutionStrategy {
                force("org.jetbrains.kotlin:kotlin-stdlib:$kotlinStdlib")
            }
        }
    }
}

// Static analysis on every module: ./gradlew detekt (add --auto-correct to fix
// formatting). Rules: detekt's defaults, ktlint's formatting rules and the
// Compose rules, adjusted in config/detekt/detekt.yml. Findings that predate
// the tool are listed in each module's detekt-baseline.xml, so the build fails
// on new ones only.
subprojects {
    apply(plugin = "dev.detekt")
    extensions.configure<dev.detekt.gradle.extensions.DetektExtension> {
        buildUponDefaultConfig.set(true)
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        baseline.set(file("detekt-baseline.xml"))
        parallel.set(true)
    }
    dependencies {
        "detektPlugins"(rootProject.libs.detekt.ktlint.wrapper)
        "detektPlugins"(rootProject.libs.compose.rules.detekt)
    }
}

// Test coverage with Kover, one report for the whole app:
//   ./gradlew koverHtmlReportUnit     build/reports/kover/htmlUnit/index.html
//   ./gradlew koverLogUnit            the line coverage, printed
// "unit" is each Android module's debug unit tests and :domain's JVM tests;
// release unit tests would run the same tests a second time. :baselineprofile
// is left out: it holds device journeys, not tests of the app.
val coveredModules = listOf(":app", ":core", ":data", ":domain")
dependencies {
    coveredModules.forEach { kover(project(it)) }
}
kover {
    currentProject {
        createVariant("unit") {}
    }
    reports {
        filters {
            excludes {
                // Generated: Hilt and Dagger, Room's DAO implementations,
                // resources, build constants, Compose's lambda singletons and
                // kotlinx.serialization serializers.
                classes(
                    "*_Factory", "*_Factory\$*", "*_MembersInjector", "*_Provide*Factory*",
                    "Hilt_*", "*_HiltModules*", "*_HiltComponents*", "Dagger*", "*_GeneratedInjector",
                    "hilt_aggregated_deps.*", "dagger.hilt.internal.*",
                    "*_Impl", "*_Impl\$*",
                    "*.R", "*.R\$*", "*.BuildConfig",
                    "*ComposableSingletons*", "*\$\$serializer",
                )
                annotatedBy("androidx.compose.ui.tooling.preview.Preview")
            }
        }
        // Floors just under where the numbers stand (2026-12), so coverage can rise
        // but not slip: the app as a whole, and the business rules on their own
        // (set in :domain below).
        verify {
            rule("Whole app") { minBound(32) }
        }
    }
}
subprojects {
    if (path !in coveredModules) return@subprojects
    apply(plugin = "org.jetbrains.kotlinx.kover")
    extensions.configure<kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension> {
        currentProject {
            createVariant("unit") {
                if (path == ":domain") add("jvm") else add("debug")
            }
        }
        if (path == ":domain") {
            reports {
                verify {
                    rule("Business rules") { minBound(70) }
                }
            }
        }
    }
}
