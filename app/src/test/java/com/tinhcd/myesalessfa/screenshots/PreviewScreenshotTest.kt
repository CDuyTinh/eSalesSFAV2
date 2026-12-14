package com.tinhcd.myesalessfa.screenshots

import android.app.Application
import android.content.res.Configuration
import com.github.takahirom.roborazzi.RoborazziComposeCaptureOption
import com.github.takahirom.roborazzi.RoborazziComposeOptions
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.background
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.fontScale
import com.github.takahirom.roborazzi.inspectionMode
import com.github.takahirom.roborazzi.locale
import com.github.takahirom.roborazzi.size
import com.github.takahirom.roborazzi.uiMode
import com.tinhcd.myesalessfa.testing.NativeGraphicsRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import sergio.sastre.composable.preview.scanner.android.AndroidComposablePreviewScanner
import sergio.sastre.composable.preview.scanner.android.AndroidPreviewInfo
import sergio.sastre.composable.preview.scanner.core.preview.ComposablePreview
import java.util.concurrent.TimeUnit

/**
 * Every @Preview in the app, drawn and compared with its picture in
 * app/src/screenshots: a change to a screen fails the build until the picture
 * is recorded again, so it shows up in review as a changed image.
 *
 * Drawn as the previews are written, light and in Vietnamese, on a phone-sized
 * screen. The screens a rep sees most are drawn three times more: dark, in English,
 * and with the font at 200%, the largest Android offers.
 *
 * Record:  ./gradlew :app:recordRoborazziDebug     (CI does: see screenshots.yml)
 * Compare: ./gradlew :app:verifyRoborazziDebug
 * Without either, the test draws nothing and passes.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = PHONE)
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

    /**
     * The preview's own size and background, and the variant's language and
     * theme. Not the preview library's options: they set the locale to English
     * when the @Preview names none, and redo the configuration, which drops the
     * dark theme.
     *
     * Drawn in inspection mode, as Android Studio draws a preview: what never
     * settles, like the pulsing ring round the outlet being visited, holds
     * still there, so a picture comes out the same on every run.
     */
    private fun composeOptions(): RoborazziComposeOptions {
        val info = shot.preview.previewInfo
        val nightMode = if (shot.variant.dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        return RoborazziComposeOptions.Builder()
            .size(
                widthDp = info.widthDp.takeIf { it > 0 } ?: PHONE_WIDTH_DP,
                heightDp = info.heightDp.takeIf { it > 0 } ?: PHONE_HEIGHT_DP,
            )
            .background(showBackground = info.showBackground, backgroundColor = info.backgroundColor)
            .locale(shot.variant.locale)
            .uiMode(nightMode or Configuration.UI_MODE_TYPE_NORMAL)
            .apply { if (shot.variant.fontScale != 1f) fontScale(shot.variant.fontScale) }
            .inspectionMode(true)
            .addOption(SettleAnimations)
            .build()
    }

    @Test
    fun screenshot() {
        shot.preview.captureRoboImage(
            filePath = "src/screenshots/${shot.name}.png",
            roborazziOptions = options(),
            roborazziComposeOptions = composeOptions(),
        )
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

    enum class Variant(val suffix: String, val locale: String, val dark: Boolean, val fontScale: Float = 1f) {
        AS_WRITTEN("", "vi", dark = false),
        DARK("_dark", "vi", dark = true),
        ENGLISH("_en", "en", dark = false),

        // Vietnamese, whose words run longer than the English ones.
        LARGE_FONT("_font200", "vi", dark = false, fontScale = 2f),
    }

    /**
     * Lets entrance animations finish before the picture is taken: the route's
     * cards come in one after another, and a picture of the first frame shows an
     * empty list. Robolectric's clock is simulated, so every run waits the same
     * two seconds and draws the same frame.
     */
    private object SettleAnimations : RoborazziComposeCaptureOption {
        override fun beforeCapture() {
            ShadowLooper.idleMainLooper(SETTLE_SECONDS, TimeUnit.SECONDS)
        }

        override fun afterCapture() = Unit
    }

    companion object {
        /** Sign-in, Overview, the route and the account screen: light, dark, English and at 200% font. */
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

/** A Pixel 5-sized screen (393 x 851 dp, 440 dpi); language and theme come per picture. */
private const val PHONE = "w393dp-h851dp-normal-long-notround-any-440dpi-keyshidden-nonav"
private const val PHONE_WIDTH_DP = 393
private const val PHONE_HEIGHT_DP = 851
private const val SETTLE_SECONDS = 2L
