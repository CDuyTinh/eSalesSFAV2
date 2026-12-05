package com.tinhcd.myesalessfa.screenshots

import android.app.Application
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tinhcd.myesalessfa.testing.NativeGraphicsRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sergio.sastre.composable.preview.scanner.android.AndroidComposablePreviewScanner
import sergio.sastre.composable.preview.scanner.android.AndroidPreviewInfo
import sergio.sastre.composable.preview.scanner.core.preview.ComposablePreview

/**
 * Every @Preview in the app, drawn and compared with its picture in
 * app/src/screenshots: a change to a screen fails the build until the picture
 * is recorded again, so it shows up in review as a changed image.
 *
 * Drawn as the previews are written, light and in Vietnamese, on a phone-sized
 * screen. The screens a rep sees most are drawn twice more: dark, and in English.
 *
 * Record:  ./gradlew :app:recordRoborazziDebug     (CI does: see screenshots.yml)
 * Compare: ./gradlew :app:verifyRoborazziDebug
 * Without either, the test draws nothing and passes.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = PHONE_VI)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewScreenshotTest(private val shot: Shot) {

    @get:Rule
    val nativeGraphics = NativeGraphicsRule()

    // Half size keeps the pictures small in git and still readable; a change of
    // under 1% of the pixels (anti-aliasing) does not count as a change. Made in
    // the test, inside Robolectric's sandbox, which RoborazziOptions needs.
    private fun options() = RoborazziOptions(
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5),
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f),
    )

    @Test
    fun screenshot() {
        shot.variant.qualifiers?.let(RuntimeEnvironment::setQualifiers)
        shot.preview.captureRoboImage(filePath = "src/screenshots/${shot.name}.png", roborazziOptions = options())
    }

    class Shot(val preview: ComposablePreview<AndroidPreviewInfo>, val variant: Variant) {
        /** LoginScreen_Login, LoginScreen_Login_dark: the file, then the preview. */
        val name: String = buildString {
            append(preview.declaringClass.substringAfterLast('.').removeSuffix("Kt"))
            append('_').append(preview.methodName.removeSuffix("Preview"))
            preview.previewIndex?.let { append('_').append(it) }
            append(variant.suffix)
        }

        override fun toString() = name
    }

    enum class Variant(val suffix: String, val qualifiers: String?) {
        AS_WRITTEN("", null),
        DARK("_dark", "+night"),
        ENGLISH("_en", "+en"),
    }

    companion object {
        /** Sign-in, Overview, the route and the account screen: light, dark and English. */
        private val IN_EVERY_VARIANT = setOf("LoginPreview", "DashboardPreview", "RoutePreview", "AccountPreview")

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun shots(): List<Shot> = AndroidComposablePreviewScanner()
            .scanPackageTrees("com.tinhcd.myesalessfa")
            .includePrivatePreviews()
            .getPreviews()
            .flatMap { preview ->
                val variants = if (preview.methodName in IN_EVERY_VARIANT) Variant.entries else listOf(Variant.AS_WRITTEN)
                variants.map { Shot(preview, it) }
            }
            .sortedBy { it.name }
    }
}

/** Vietnamese, on a Pixel 5-sized screen (393 x 851 dp, 440 dpi). */
private const val PHONE_VI = "vi-w393dp-h851dp-normal-long-notround-any-440dpi-keyshidden-nonav"
