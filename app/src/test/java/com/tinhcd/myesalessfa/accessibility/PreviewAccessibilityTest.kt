package com.tinhcd.myesalessfa.accessibility

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import sergio.sastre.composable.preview.scanner.android.AndroidComposablePreviewScanner
import sergio.sastre.composable.preview.scanner.android.AndroidPreviewInfo
import sergio.sastre.composable.preview.scanner.core.preview.ComposablePreview

/**
 * Every @Preview in the app, checked the way TalkBack and a thumb meet it:
 * everything that can be tapped says what it is (a text or a description, so a
 * screen reader does not announce a bare "button"), and its touch area is at
 * least 48 by 48 dp, the size Android's accessibility guidelines ask for. The
 * touch area counts the expansion Compose gives a smaller clickable.
 *
 * Reads the semantics tree only, so it runs on any machine, Windows included;
 * colour contrast is left to the screenshots and to review.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = PHONE)
class PreviewAccessibilityTest(private val preview: ComposablePreview<AndroidPreviewInfo>) {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `everything tappable is labelled and big enough`() {
        compose.setContent {
            // As Android Studio draws a preview: no live maps, no auto-prompts.
            CompositionLocalProvider(LocalInspectionMode provides true) { preview() }
        }
        val density = compose.density

        val problems = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            // Scrolled out of the preview: nothing to tap there.
            .filter { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
            .mapNotNull { node ->
                val where = with(density) {
                    node.boundsInRoot.let { "at (${it.left.toDp().value.toInt()}, ${it.top.toDp().value.toInt()}) dp" }
                }
                val role = node.config.getOrNull(SemanticsProperties.Role)?.let { " ($it)" }.orEmpty()
                val touch = node.touchBoundsInRoot
                val smallest = with(density) { minOf(touch.width, touch.height).toDp() }
                when {
                    node.label() == null -> "a tappable$role $where says nothing a screen reader can read"
                    smallest < MIN_TOUCH - 0.5.dp -> "\"${node.label()}\" $where is ${smallest.value.toInt()} dp across, under 48"
                    else -> null
                }
            }

        assertTrue("$preview:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    /** What TalkBack would read for the node: its description, its text, or what is typed in it. */
    private fun SemanticsNode.label(): String? = listOfNotNull(
        config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "),
        config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text },
        config.getOrNull(SemanticsProperties.EditableText)?.text,
    ).joinToString(" ").trim().ifEmpty { null }

    companion object {
        private val MIN_TOUCH = 48.dp

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun previews(): List<ComposablePreview<AndroidPreviewInfo>> = AndroidComposablePreviewScanner()
            .scanPackageTrees("com.tinhcd.myesalessfa")
            .includePrivatePreviews()
            .getPreviews()
    }
}

/** A Pixel 5-sized screen, as the screenshot tests draw on. */
private const val PHONE = "w393dp-h851dp-normal-long-notround-any-440dpi-keyshidden-nonav"
