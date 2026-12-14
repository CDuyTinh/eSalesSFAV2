package com.tinhcd.myesalessfa.feature.dashboard

import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tinhcd.myesalessfa.R
import com.tinhcd.myesalessfa.core.ui.Kpi
import com.tinhcd.myesalessfa.core.ui.KpiBar
import com.tinhcd.myesalessfa.core.ui.PercentPill
import com.tinhcd.myesalessfa.core.ui.SkeletonDashboard
import com.tinhcd.myesalessfa.core.ui.StatTile
import com.tinhcd.myesalessfa.core.ui.TrackScrollJank
import com.tinhcd.myesalessfa.core.ui.theme.MyeSalesTheme
import com.tinhcd.myesalessfa.core.ui.theme.brand
import com.tinhcd.myesalessfa.core.ui.theme.status
import com.tinhcd.myesalessfa.domain.model.ChartRange
import com.tinhcd.myesalessfa.domain.model.DashboardOverview
import com.tinhcd.myesalessfa.domain.model.MonthFigures
import com.tinhcd.myesalessfa.domain.model.SalesPoint
import com.tinhcd.myesalessfa.domain.model.TodayFigures
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.Locale

/**
 * The Overview tab.
 *
 * Three blocks, in the order the legacy screen had them and for the same reason:
 * today first, because that is what the rep can still change; the month next,
 * because that is what they are measured on; the trend last, because it is
 * context rather than a call to action.
 */
@Composable
fun DashboardScreen(
    onOpenDrawer: () -> Unit,
    onOpenNotifications: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Startup is over for the rep once today's figures, or the reason there are
    // none, are on screen. The startup benchmark reads this as time to full display.
    ReportDrawnWhen { !state.loading }

    // Coming back from the bell does not recompose this tab, so the badge would
    // sit on the number it had before the rep read anything. Re-counting on
    // resume is one cheap call; reloading the whole overview would flash the
    // figures for no reason.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshUnread()
        onPauseOrDispose { }
    }

    DashboardContent(
        state = state,
        onOpenDrawer = onOpenDrawer,
        onOpenNotifications = onOpenNotifications,
        onRefresh = viewModel::load,
        onRangeSelected = viewModel::onRangeSelected,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashboardContent(
    state: DashboardUiState,
    onOpenDrawer: () -> Unit,
    onOpenNotifications: () -> Unit,
    onRefresh: () -> Unit,
    onRangeSelected: (ChartRange) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.dashboard_title)) },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.action_open_menu))
                    }
                },
                actions = {
                    BadgedBox(
                        badge = {
                            if (state.unreadNotifications > 0) {
                                // Past ninety-nine the exact figure stops meaning
                                // anything, and a four-digit badge covers the bell.
                                Badge {
                                    Text(
                                        if (state.unreadNotifications > 99) {
                                            "99+"
                                        } else {
                                            state.unreadNotifications.toString()
                                        },
                                    )
                                }
                            }
                        },
                    ) {
                        IconButton(onClick = onOpenNotifications) {
                            Icon(
                                Icons.Default.NotificationsNone,
                                contentDescription = stringResource(R.string.action_notifications),
                            )
                        }
                    }

                    IconButton(onClick = onRefresh, enabled = !state.loading) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.action_reload))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.brand.header,
                    titleContentColor = MaterialTheme.brand.onHeader,
                    navigationIconContentColor = MaterialTheme.brand.onHeader,
                    actionIconContentColor = MaterialTheme.brand.onHeader,
                ),
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            // The header carried on below the top bar, its two lower corners
            // rounded, so the first card sits over its edge — as on the report
            // menu. Drawn here rather than by clipping the top bar, which would
            // round the bar itself and leave nothing for the card to overlap.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(HeaderOverlap)
                    .background(
                        MaterialTheme.brand.header,
                        RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
                    ),
            )
            val overview = state.overview
            when {
                // Only on the very first load. A refresh keeps the figures on
                // screen and replaces them when the new ones land.
                overview == null && state.loading ->
                    SkeletonDashboard()

                overview == null ->
                    EmptyState(
                        message = state.error ?: stringResource(R.string.dashboard_no_data),
                        modifier = Modifier.align(Alignment.Center),
                    )

                else -> Figures(
                    overview = overview,
                    range = state.range,
                    error = state.error,
                    onRangeSelected = onRangeSelected,
                )
            }

            if (state.loading && overview != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
    }
}

/** How far the header runs on below the top bar; the list starts 16dp down, inside it. */
private val HeaderOverlap = 44.dp

@Composable
private fun Figures(
    overview: DashboardOverview,
    range: ChartRange,
    error: String?,
    onRangeSelected: (ChartRange) -> Unit,
) {
    val listState = rememberLazyListState()
    TrackScrollJank(listState, "DashboardList")
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (error != null) {
            item { ErrorNotice(error) }
        }
        item { TodayCard(overview.today) }
        item { SectionTitle(stringResource(R.string.dashboard_month_kpi)) }
        item { MonthCard(overview.month) }
        item { SectionTitle(stringResource(R.string.dashboard_sales)) }
        item {
            TrendCard(
                overview = overview,
                range = range,
                onRangeSelected = onRangeSelected,
            )
        }
    }
}

@Composable
private fun TodayCard(today: TodayFigures) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        // White, as the stop cards on the visit tab are; the default tint read heavy.
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(R.string.dashboard_today), style = MaterialTheme.typography.titleLarge)
            Text(
                text = stringResource(R.string.dashboard_revenue_vnd),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatMoney(today.revenue),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatTile(
                    label = stringResource(R.string.dashboard_visits),
                    value = "${today.visitDone}/${today.visitPlanned}",
                    colors = VisitTile,
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = stringResource(R.string.dashboard_orders),
                    value = today.orderCount.toString(),
                    colors = OrderTile,
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = stringResource(R.string.dashboard_sku_per_order),
                    value = formatDecimal(today.skuPerOrder),
                    colors = SkuTile,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

// The tiles, the bar and the pills now live in core.ui so the report tabs wear
// the same clothes. Only the naming stays local: which metric takes which ramp
// is this tab's decision, not a shared one.
private val VisitTile = Kpi.Blue
private val OrderTile = Kpi.Green
private val SkuTile = Kpi.Orange

/**
 * The month bars, on the same footing as the tiles above them.
 *
 * Orders keep the green they already have in the today row, so one metric is one
 * colour down the whole tab. Revenue takes a violet of its own rather than the
 * tiles' blue or orange: it is not the visit count and it is not SKUs per order,
 * and a rep scanning the tab should not have to check the label to know which.
 *
 * They lead with the status tone rather than the tile's: the same hue on white
 * paper, lifted on the dark surface, where the pill's text is drawn in it.
 */
private val RevenueRamp: List<Color>
    @Composable get() = listOf(MaterialTheme.status.accent, Kpi.Violet.last())
private val OrderRamp: List<Color>
    @Composable get() = listOf(MaterialTheme.status.success, Kpi.Green.last())

@Composable
private fun MonthCard(month: MonthFigures) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        // White, as the stop cards on the visit tab are; the default tint read heavy.
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            KpiBlock(
                label = stringResource(R.string.dashboard_revenue_vnd),
                value = formatMoney(month.revenue),
                percent = month.revenuePercent,
                progress = month.revenueProgress,
                footer = month.revenueTarget?.let {
                    targetLine(month.revenue, it) { v -> formatMoney(v) }
                },
                ramp = RevenueRamp,
            )
            KpiBlock(
                label = stringResource(R.string.dashboard_orders),
                value = month.orderCount.toString(),
                percent = month.orderPercent,
                progress = month.orderProgress,
                footer = month.orderTarget?.let {
                    targetLine(month.orderCount.toLong(), it.toLong()) { n -> orderCount(n) }
                },
                ramp = OrderRamp,
            )
        }
    }
}

/**
 * One metric: what it is, where it stands, and how far that is through the month.
 *
 * The figure is the largest thing in the block and the target sits under the bar
 * in small type, which is the way round a rep reads it — they know what they were
 * asked for, what they want off the screen is where they have got to. The
 * percentage is a pill rather than another line of prose because it is the one
 * value that gets compared between the two metrics.
 */
@Composable
private fun KpiBlock(
    label: String,
    value: String,
    percent: Int?,
    progress: Float?,
    footer: String?,
    ramp: List<Color>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(Brush.verticalGradient(ramp), CircleShape),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (percent != null) PercentPill(percent = percent, color = Kpi.ink(ramp))
        }

        // A step below today's revenue on purpose: that figure is the one thing the
        // rep can still change before the day ends, and it stays the biggest number
        // on the tab.
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )

        // Says "no target set" in words rather than drawing an empty bar. An empty
        // bar is a claim — that the rep has achieved none of what was asked — and it
        // is not one this screen is in a position to make when head office has asked
        // for nothing.
        if (progress != null) {
            KpiBar(progress = progress, ramp = ramp)
        }
        Text(
            text = footer ?: stringResource(R.string.dashboard_no_target),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The bar. Rounded at both ends and on the fill, so a month barely started reads
 * as a bead on the track rather than as a rendering fault.
 */

/**
 * The gap to the target, in the direction it actually runs.
 *
 * Only ever a subtraction of the two figures on screen. Nothing here divides the
 * month by its days: a daily share of a monthly target is a number nobody agreed
 * to, and drawing a rep as behind against it would be worse than saying nothing.
 */
@Composable
private fun targetLine(actual: Long, target: Long, format: @Composable (Long) -> String): String {
    val gap = target - actual
    return if (gap > 0) {
        stringResource(R.string.dashboard_target_left, format(target), format(gap))
    } else {
        stringResource(R.string.dashboard_target_over, format(target), format(-gap))
    }
}

@Composable
private fun orderCount(n: Long): String = stringResource(R.string.dashboard_order_count, n.toInt())

@Composable
private fun TrendCard(
    overview: DashboardOverview,
    range: ChartRange,
    onRangeSelected: (ChartRange) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        // White, as the stop cards on the visit tab are; the default tint read heavy.
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RangeTabs(selected = range, onSelected = onRangeSelected)

            Text(
                text = formatMoney(overview.total(range)),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )

            SalesTrendChart(
                points = overview.series(range),
                modifier = Modifier.fillMaxWidth().height(200.dp),
            )
        }
    }
}

private val RangeLabels = listOf(
    ChartRange.THIS_WEEK to R.string.range_this_week,
    ChartRange.LAST_WEEK to R.string.range_last_week,
    ChartRange.THIS_MONTH to R.string.range_this_month,
)

@Composable
private fun RangeTabs(
    selected: ChartRange,
    onSelected: (ChartRange) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RangeLabels.forEach { (range, label) ->
            val active = range == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .border(
                        width = 1.dp,
                        color = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = RoundedCornerShape(12.dp),
                    )
                    .background(
                        color = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Transparent
                        },
                        shape = RoundedCornerShape(12.dp),
                    )
                    .clickable { onSelected(range) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (active) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun ErrorNotice(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Composable
private fun EmptyState(message: String, modifier: Modifier = Modifier) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(32.dp),
    )
}

/**
 * Grouped with dots, the Vietnamese convention, and no currency symbol — the
 * unit is on the label above so it is not repeated on every figure.
 */
private val MoneyFormat = DecimalFormat(
    "#,##0",
    DecimalFormatSymbols(Locale.US).apply { groupingSeparator = '.' },
)

private val DecimalFormat1 = DecimalFormat(
    "#,##0.#",
    DecimalFormatSymbols(Locale.US).apply {
        groupingSeparator = '.'
        decimalSeparator = ','
    },
)

private fun formatMoney(value: Long): String = MoneyFormat.format(value)

private fun formatDecimal(value: Double): String = DecimalFormat1.format(value)

// -----------------------------------------------------------------------------
// Previews
// -----------------------------------------------------------------------------

private val SampleOverview = DashboardOverview(
    date = LocalDate.of(2026, 8, 16),
    today = TodayFigures(
        revenue = 4_250_000,
        orderCount = 6,
        visitDone = 8,
        visitPlanned = 12,
        skuPerOrder = 4.5,
    ),
    month = MonthFigures(
        revenue = 68_400_000,
        revenueTarget = 120_000_000,
        orderCount = 42,
        orderTarget = null,
    ),
    charts = mapOf(
        ChartRange.THIS_WEEK to listOf(
            SalesPoint("T2", 3_200_000),
            SalesPoint("T3", 5_100_000),
            SalesPoint("T4", 2_400_000),
            SalesPoint("T5", 6_800_000),
            SalesPoint("T6", 4_100_000),
            SalesPoint("T7", 4_250_000),
            SalesPoint("CN", 0),
        ),
    ),
)

@Preview(name = "Overview", showBackground = true, heightDp = 900)
@Composable
private fun DashboardPreview() {
    MyeSalesTheme {
        DashboardContent(
            state = DashboardUiState(loading = false, overview = SampleOverview),
            onOpenDrawer = {},
            onOpenNotifications = {},
            onRefresh = {},
            onRangeSelected = {},
        )
    }
}

/** The month beaten, which is the state the percentage exists to show. */
@Preview(name = "Overview - target beaten", showBackground = true, heightDp = 900)
@Composable
private fun DashboardBeatenPreview() {
    MyeSalesTheme {
        DashboardContent(
            state = DashboardUiState(
                loading = false,
                overview = SampleOverview.copy(
                    month = MonthFigures(
                        revenue = 134_500_000,
                        revenueTarget = 120_000_000,
                        orderCount = 58,
                        orderTarget = 50,
                    ),
                ),
            ),
            onOpenDrawer = {},
            onOpenNotifications = {},
            onRefresh = {},
            onRangeSelected = {},
        )
    }
}

/** A brand-new rep, and the case where every figure is legitimately zero. */
@Preview(name = "Overview - empty month", showBackground = true, heightDp = 900)
@Composable
private fun DashboardEmptyPreview() {
    MyeSalesTheme {
        DashboardContent(
            state = DashboardUiState(
                loading = false,
                overview = DashboardOverview(
                    date = LocalDate.of(2026, 8, 16),
                    today = TodayFigures(0, 0, 0, 0, 0.0),
                    month = MonthFigures(0, null, 0, null),
                    charts = mapOf(
                        ChartRange.THIS_WEEK to listOf(
                            SalesPoint("T2", 0),
                            SalesPoint("T3", 0),
                            SalesPoint("T4", 0),
                            SalesPoint("T5", 0),
                            SalesPoint("T6", 0),
                            SalesPoint("T7", 0),
                            SalesPoint("CN", 0),
                        ),
                    ),
                ),
            ),
            onOpenDrawer = {},
            onOpenNotifications = {},
            onRefresh = {},
            onRangeSelected = {},
        )
    }
}
