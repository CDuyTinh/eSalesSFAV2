package com.tinhcd.myesalessfa.accessibility

import android.app.Application
import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import com.tinhcd.myesalessfa.core.ui.theme.MyeSalesTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import sergio.sastre.composable.preview.scanner.android.AndroidComposablePreviewScanner
import sergio.sastre.composable.preview.scanner.android.AndroidPreviewInfo
import sergio.sastre.composable.preview.scanner.core.preview.ComposablePreview
import java.lang.reflect.Proxy
import java.util.Locale

/**
 * Every @Preview, light and dark: each piece of text stands out from what is
 * behind it by WCAG's AA measure, 4.5:1, or 3:1 for large text (24 sp, or
 * 18.7 sp bold). Disabled controls are exempt, as WCAG exempts them.
 *
 * What is behind a text is read from the layout tree rather than from pixels,
 * so the test runs without Robolectric's native graphics, Windows included.
 * Going out from the text: what its own node paints, then at each step the
 * siblings drawn before it that cover it, then the parent. A paint is a
 * Modifier.background, which is also how a Surface, a Card, a Button or a
 * Scaffold paints its container, or a drawBehind that fills the whole node, as
 * a top app bar does. A see-through paint is laid over the next one out, a
 * gradient counts as each of its colours, and Modifier.alpha fades the text.
 * Where nothing paints, the text sits on the theme's background, as on the
 * window in the app. Text that a later sibling paints over is not seen.
 *
 * Skipped, since the colour under them cannot be told: text over a gradient
 * that is partly see-through (a scrim over a photo), over a picture, or drawn
 * with a brush.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = PHONE)
class PreviewContrastTest(private val case: Case) {

    @get:Rule
    val compose = createComposeRule()

    // The colour of a Modifier.background is readable only through its
    // inspector information, which Compose records while this flag is on.
    @Before
    fun recordModifierDetails() {
        isDebugInspectorInfoEnabled = true
    }

    @After
    fun stopRecording() {
        isDebugInspectorInfoEnabled = false
    }

    @Test
    fun `every text stands out from its background`() {
        var window = Color.Unspecified
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply {
                val night = if (case.dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
            }
            CompositionLocalProvider(LocalInspectionMode provides true, LocalConfiguration provides configuration) {
                MyeSalesTheme(darkTheme = case.dark) { window = MaterialTheme.colorScheme.background }
                case.preview()
            }
        }

        val problems = compose.onAllNodes(hasTextLayout, useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f && !it.isDisabled() }
            .flatMap { node -> node.problems(window) }
            .distinct()

        assertTrue("$case:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    private fun SemanticsNode.problems(window: Color): List<String> {
        val layout = textLayout() ?: return emptyList()
        val style = layout.layoutInput.style
        val area = boundsInRoot
        if (style.brush != null || layoutInfo.isPaintedOver(area)) return emptyList()
        val behind = layoutInfo.backdrop(area, window) ?: return emptyList()
        val fade = layoutInfo.fade()
        val needed = if (style.isLarge()) LARGE_TEXT_RATIO else TEXT_RATIO
        val text = layout.layoutInput.text
        val inks = listOf(style.color) + text.spanStyles.map { it.item.color }.filter { it.isSpecified }
        return inks.distinct().mapNotNull { ink ->
            val faded = ink.takeOrElse { Color.Black }.let { it.copy(alpha = it.alpha * fade) }
            val (ratio, under) = behind.map { contrast(faded.compositeOver(it), it) to it }.minBy { it.first }
            if (ratio + ROUNDING >= needed) {
                null
            } else {
                "\"${text.text.take(TEXT_SHOWN)}\" is ${ink.hex()} on ${under.hex()}: " +
                    "${"%.2f".format(Locale.ROOT, ratio)}:1, under $needed:1"
            }
        }
    }

    private fun SemanticsNode.textLayout(): TextLayoutResult? {
        val results = mutableListOf<TextLayoutResult>()
        config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.firstOrNull()
    }

    /** Disabled here or in a control around it: WCAG asks no contrast of an inactive control. */
    private fun SemanticsNode.isDisabled(): Boolean =
        generateSequence(this) { it.parent }.any { SemanticsProperties.Disabled in it.config }

    /**
     * The colours [area] may be drawn on: one for a plain paint, one per colour
     * of a gradient, each with the see-through paints nearer the text laid
     * over it. Null when that cannot be told.
     */
    private fun LayoutInfo.backdrop(area: Rect, window: Color): List<Color>? {
        val seeThrough = mutableListOf<Color>()
        for (paint in paintsUnder(area)) {
            val colours = paint ?: return null
            when {
                colours.size == 1 && colours[0].alpha < 1f -> seeThrough += colours[0]
                colours.any { it.alpha < 1f } -> return null
                else -> return colours.map { seeThrough.over(it) }
            }
        }
        return listOf(seeThrough.over(window))
    }

    /** These see-through paints, nearest first, laid over [base]. */
    private fun List<Color>.over(base: Color): Color = foldRight(base) { paint, under -> paint.compositeOver(under) }

    /** Paints under [area], nearest first: this node's, then out through earlier siblings and parents. */
    private fun LayoutInfo.paintsUnder(area: Rect): Sequence<List<Color>?> = sequence {
        yieldAll(paints())
        var node = this@paintsUnder
        while (true) {
            val parent = node.parentInfo ?: break
            val siblings = parent.children()
            siblings.take(siblings.indexOf(node)).asReversed()
                .filter { it.covers(area) }
                .forEach { yieldAll(it.paints()) }
            yieldAll(parent.paints())
            node = parent
        }
    }

    /** A sibling drawn after this node, or after a node around it, covers [area] with an opaque paint. */
    private fun LayoutInfo.isPaintedOver(area: Rect): Boolean =
        generateSequence(this) { it.parentInfo }.any { node ->
            val siblings = node.parentInfo?.children().orEmpty()
            siblings.drop(siblings.indexOf(node) + 1).any { sibling ->
                sibling.covers(area) && sibling.paints().any { paint -> paint?.all { it.alpha >= 1f } == true }
            }
        }

    /** The nodes laid out in this one, in the order they are drawn. */
    private fun LayoutInfo.children(): List<LayoutInfo> =
        (javaClass.getMethod("getChildrenInfo").invoke(this) as List<*>).filterIsInstance<LayoutInfo>()

    private fun LayoutInfo.covers(area: Rect): Boolean = isPlaced && coordinates.boundsInRoot().covers(area)

    /** This rectangle reaches [other]'s edges on every side, give or take half a pixel. */
    private fun Rect.covers(other: Rect): Boolean =
        left <= other.left + EDGE && top <= other.top + EDGE && right >= other.right - EDGE && bottom >= other.bottom - EDGE

    /**
     * What this node paints under its content, the one nearest the content
     * first, each as its colours: one for a plain colour, the stops of a
     * gradient, null for a brush whose colours cannot be read.
     */
    private fun LayoutInfo.paints(): List<List<Color>?> = getModifierInfo()
        .mapNotNull { it.modifier as? InspectableValue }
        .map { value ->
            val property = { name: String -> value.inspectableElements.firstOrNull { it.name == name }?.value }
            when (value.nameFallback) {
                "background" -> (property("color") as? Color)?.let(::listOf)
                    ?: colours(property("brush") as? Brush, property("alpha") as? Float ?: 1f)
                "drawBehind" -> fillOf(property("onDraw"))?.let(::listOf) ?: SKIP
                else -> SKIP
            }
        }
        .filter { it !== SKIP }
        .reversed()

    /** A brush's colours: a gradient keeps them in a private list, read here by name. */
    private fun colours(brush: Brush?, alpha: Float): List<Color>? = when (brush) {
        null -> null
        is SolidColor -> listOf(brush.value)
        else -> runCatching {
            brush.javaClass.getDeclaredField("colors").apply { isAccessible = true }.get(brush) as List<*>
        }.getOrNull()?.filterIsInstance<Color>()?.takeIf { it.isNotEmpty() }
    }?.map { it.copy(alpha = it.alpha * alpha) }

    /**
     * The colour a drawBehind block fills this node with, if it does: the block
     * is run against a canvas that only notes each rectangle covering the
     * whole node and the colour it is painted in.
     */
    @Suppress("UNCHECKED_CAST")
    private fun LayoutInfo.fillOf(onDraw: Any?): Color? {
        val block = onDraw as? DrawScope.() -> Unit ?: return null
        val size = Size(width.toFloat(), height.toFloat())
        var fill: Color? = null
        val canvas = Proxy.newProxyInstance(Canvas::class.java.classLoader, arrayOf(Canvas::class.java)) { _, method, args ->
            val corners = args?.filterIsInstance<Float>()?.take(4)
            val paint = args?.lastOrNull() as? Paint
            if (method.name in FILLS && paint != null && corners?.size == 4) {
                val (left, top, right, bottom) = corners
                if (Rect(left, top, right, bottom).covers(Rect(Offset.Zero, size))) fill = paint.color
            }
            null
        } as Canvas
        // A block that draws text or a picture needs a real canvas underneath; it
        // fills nothing this can read, and is taken as painting no background.
        return runCatching { CanvasDrawScope().draw(density, LayoutDirection.Ltr, canvas, size, block) }
            .map { fill }
            .getOrNull()
    }

    /** Opacity from Modifier.alpha on the text or anything around it. */
    private fun LayoutInfo.fade(): Float = generateSequence(this) { it.parentInfo }
        .flatMap { node -> node.getModifierInfo().mapNotNull { it.modifier as? InspectableValue } }
        .filter { it.nameFallback == "graphicsLayer" }
        .mapNotNull { value -> value.inspectableElements.firstOrNull { it.name == "alpha" }?.value as? Float }
        .fold(1f) { opacity, alpha -> opacity * alpha }

    class Case(val preview: ComposablePreview<AndroidPreviewInfo>, val dark: Boolean) {
        override fun toString() = "$preview${if (dark) " (dark)" else ""}"
    }

    companion object {
        private const val TEXT_RATIO = 4.5f
        private const val LARGE_TEXT_RATIO = 3f

        /** A ratio WCAG would print as 4.5 passes; 4.49 does not. */
        private const val ROUNDING = 0.005f
        private const val TEXT_SHOWN = 40

        /** Half a pixel either way still covers. */
        private const val EDGE = 0.5f

        /** Canvas calls that paint a rectangle, rounded or not. */
        private val FILLS = setOf("drawRect", "drawRoundRect")

        /** A modifier that paints nothing under the text. */
        private val SKIP = listOf<Color>()

        private val hasTextLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases(): List<Case> = AndroidComposablePreviewScanner()
            .scanPackageTrees("com.tinhcd.myesalessfa")
            .includePrivatePreviews()
            .getPreviews()
            .flatMap { listOf(Case(it, dark = false), Case(it, dark = true)) }
    }
}

/** WCAG 2's contrast ratio of two opaque colours, 1 to 21. */
private fun contrast(a: Color, b: Color): Float {
    val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (light + 0.05f) / (dark + 0.05f)
}

/** WCAG's large text: 18 pt (24 sp), or 14 pt (18.7 sp) when bold. */
private fun TextStyle.isLarge(): Boolean {
    val size = fontSize.takeIf(TextUnit::isSp)?.value ?: DEFAULT_TEXT_SP
    val bold = (fontWeight ?: FontWeight.Normal) >= FontWeight.Bold
    return size >= LARGE_SP || (bold && size >= LARGE_BOLD_SP)
}

private fun Color.hex() = "#%06X".format(Locale.ROOT, toArgb() and 0xFFFFFF) +
    if (alpha < 1f) " at ${(alpha * 100).toInt()}%" else ""

private const val DEFAULT_TEXT_SP = 14f
private const val LARGE_SP = 24f
private const val LARGE_BOLD_SP = 18.66f

/** A Pixel 5-sized screen, as the screenshot tests draw on. */
private const val PHONE = "w393dp-h851dp-normal-long-notround-any-440dpi-keyshidden-nonav"
