package com.tinhcd.myesalessfa.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tinhcd.myesalessfa.core.R
import com.tinhcd.myesalessfa.core.ui.theme.status
import java.util.Locale

/**
 * The figures language, shared by the Overview tab and the reports.
 *
 * These began as private helpers on the dashboard. The report tabs were drawn
 * with plain grey text instead, and the difference showed: two screens answering
 * the same kind of question — how am I doing — that looked like two apps. They
 * live here now so there is one answer to what a headline number looks like.
 */
object Kpi {
    /**
     * Fixed rather than theme-derived, and light text on all of them.
     *
     * Each colour of each ramp carries white text at 4.5:1 or better; the first
     * set, bright enough to wash white out, managed 2.3:1 on the green and
     * orange tiles.
     *
     * A row of tiles reads as one row, so they have to stay distinguishable from
     * each other rather than from the background — which is what would happen if
     * they tracked the colour scheme and dark mode pulled them together.
     */
    val Blue = listOf(Color(0xFF2D2DFE), Color(0xFF4646F0))
    val Green = listOf(Color(0xFF0F6E56), Color(0xFF107A62))
    val Orange = listOf(Color(0xFFC2410C), Color(0xFFCC4A12))
    val Violet = listOf(Color(0xFF5C00D4), Color(0xFF8B3FE8))
    val Slate = listOf(Color(0xFF4A5568), Color(0xFF5F6B80))

    /**
     * The theme's status colour that goes with [ramp], for its figure written
     * as words on the page, as a percentage pill does. The ramps themselves
     * stay the same in both themes, which on the dark surface leaves them
     * unreadable as text: the blue was 2.2:1 there.
     */
    @Composable
    @ReadOnlyComposable
    fun ink(ramp: List<Color>): Color = with(MaterialTheme.status) {
        when (ramp) {
            Green -> success
            Blue -> info
            Orange -> warning
            Violet -> accent
            else -> neutral
        }
    }
}

/** One headline figure on a coloured ground. */
@Composable
fun StatTile(
    label: String,
    value: String,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    footer: String? = null,
) {
    Column(
        modifier = modifier
            .background(Brush.verticalGradient(colors), RoundedCornerShape(12.dp))
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        // Centred, so a tile stretched to its neighbours' height keeps its figure in the middle.
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White,
            // Two lines: one held a word and a half at 200% font ("Viếng…").
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (footer != null) {
            Text(
                text = footer,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A share of something, drawn on the same ramp as the figure it belongs to. */
@Composable
fun KpiBar(progress: Float, ramp: List<Color>, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(CircleShape)
            .background(ramp.first().copy(alpha = 0.15f)),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .clip(CircleShape)
                .background(Brush.horizontalGradient(ramp)),
        )
    }
}

@Composable
fun PercentPill(percent: Int, color: Color, modifier: Modifier = Modifier) {
    Surface(
        color = color.copy(alpha = PILL_WASH),
        contentColor = color,
        shape = CircleShape,
        modifier = modifier,
    ) {
        Text(
            text = "$percent%",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/**
 * A short status word on its own colour.
 *
 * Same shape wherever a row carries a state — an order, a plan, a registration —
 * so a rep learns to read the corner of a card once.
 */
@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = PILL_WASH),
        contentColor = color,
        modifier = modifier,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * A big number in as few characters as a tile can hold.
 *
 * 3.578.520 does not fit a third of a phone's width, and truncating it would
 * leave "3.578…" — which reads as a different figure rather than a shortened
 * one. Rounded to two significant places instead, with the unit said out loud.
 */
fun compactMoney(
    value: Long,
    // The units are words, so they follow the app's language, which
    // LanguageSettings makes the default locale: "3,8 tr" or "3.8M".
    english: Boolean = Locale.getDefault().language == "en",
): String = when {
    value >= 1_000_000_000 -> trimZero(value / 1_000_000_000.0, english) + if (english) "B" else " tỷ"
    value >= 1_000_000 -> trimZero(value / 1_000_000.0, english) + if (english) "M" else " tr"
    value >= 1_000 -> trimZero(value / 1_000.0, english) + if (english) "K" else " ng"
    else -> value.toString()
}

private fun trimZero(value: Double, english: Boolean = false): String {
    val rounded = Math.round(value * 10) / 10.0
    return if (rounded == Math.floor(rounded)) {
        rounded.toLong().toString()
    } else if (english) {
        rounded.toString()
    } else {
        rounded.toString().replace('.', ',')
    }
}

/**
 * How strongly a pill is washed with its own colour. The words on it are that
 * colour at full strength, and a stronger wash would leave them under 4.5:1.
 */
private const val PILL_WASH = 0.12f
