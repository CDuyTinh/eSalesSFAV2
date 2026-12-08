package com.tinhcd.myesalessfa.feature.incall.steps

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tinhcd.myesalessfa.R
import com.tinhcd.myesalessfa.core.permission.rememberPermissionRequest
import com.tinhcd.myesalessfa.core.ui.ButtonPair
import com.tinhcd.myesalessfa.core.ui.ErrorBox
import com.tinhcd.myesalessfa.core.ui.PrimaryButton
import com.tinhcd.myesalessfa.core.ui.SearchBox
import com.tinhcd.myesalessfa.core.ui.SkeletonList
import com.tinhcd.myesalessfa.core.ui.formatDong
import com.tinhcd.myesalessfa.core.ui.theme.brand
import com.tinhcd.myesalessfa.core.ui.theme.status
import com.tinhcd.myesalessfa.domain.model.AppliedManualPromotion
import com.tinhcd.myesalessfa.domain.model.DisplayRewardDue
import com.tinhcd.myesalessfa.domain.model.DisplayRewardType
import com.tinhcd.myesalessfa.domain.model.EarnedPromotion
import com.tinhcd.myesalessfa.domain.model.ManualPromotion
import com.tinhcd.myesalessfa.domain.model.ManualPromotionType
import com.tinhcd.myesalessfa.domain.model.OrderLine
import com.tinhcd.myesalessfa.domain.model.PricedProduct
import com.tinhcd.myesalessfa.domain.model.ProductSort
import com.tinhcd.myesalessfa.domain.model.PromotionChoice
import com.tinhcd.myesalessfa.domain.model.PromotionGift
import com.tinhcd.myesalessfa.domain.model.PromotionReward
import com.tinhcd.myesalessfa.domain.model.PromotionScope
import com.tinhcd.myesalessfa.domain.model.PromotionSuggestion
import com.tinhcd.myesalessfa.domain.model.PromotionSummary
import com.tinhcd.myesalessfa.domain.model.SuggestedPart
import com.tinhcd.myesalessfa.feature.common.label
import com.tinhcd.myesalessfa.feature.common.reasonsText
import com.tinhcd.myesalessfa.feature.scan.BarcodeScanner

/**
 * Đặt hàng, laid out the way the app it replaces lays it out.
 *
 * That app splits ordering across three screens and this follows it: the basket
 * is what the step opens on, a + button leads to the catalogue, and a
 * confirmation carries the totals and the note. The single scrolling list this
 * used to be put the catalogue first and the order last, which is backwards for
 * the question a rep is actually asked at the counter — "so what have I got?".
 *
 * Promotions are not calculated. The legacy confirmation carries automatic and
 * manual promotions, rewards and order-level discounts; the totals here are the
 * plain arithmetic of the lines, and nothing on screen claims otherwise.
 */
@Composable
fun TakeOrderScreen(
    onDone: () -> Unit,
    viewModel: TakeOrderViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.finished) {
        if (state.finished) onDone()
    }

    // Back inside the step walks back a page. Leaving from the basket is the only
    // way out, so a rep cannot drop out of ordering from the middle of it.
    BackHandler(enabled = state.page != TakeOrderPage.BASKET) {
        // The order has gone: back from Thông tin đơn hàng leaves the step.
        if (state.page == TakeOrderPage.DONE) viewModel.close() else viewModel.openBasket()
    }

    Scaffold(
        topBar = {
            when (state.page) {
                TakeOrderPage.BASKET -> StepHeader(
                    title = stringResource(R.string.order_basket),
                    subtitle = listOfNotNull(
                        state.customerName.ifBlank { null },
                        state.order.lines.size.takeIf { it > 0 }?.let { stringResource(R.string.order_item_count, it) },
                    ).joinToString(" - "),
                    onBack = onDone,
                    below = { OrderSteps(current = 0) },
                )

                TakeOrderPage.PRODUCTS -> ProductsHeader(state, viewModel)

                TakeOrderPage.CONFIRM -> StepHeader(
                    title = stringResource(R.string.order_confirm_title),
                    subtitle = state.customerName,
                    onBack = viewModel::openBasket,
                    below = { OrderSteps(current = 1) },
                )

                TakeOrderPage.DONE -> StepHeader(
                    title = stringResource(R.string.order_info_title),
                    subtitle = state.customerName,
                    onBack = viewModel::close,
                    below = { OrderSteps(current = 2) },
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when {
                state.loading -> SkeletonList(count = 7, lines = 1)

                state.catalogue.isEmpty() -> ErrorBox(
                    state.error?.asString() ?: stringResource(R.string.order_catalogue_empty),
                    onRetry = viewModel::load,
                )

                else -> when (state.page) {
                    TakeOrderPage.BASKET -> BasketPage(state, viewModel)
                    TakeOrderPage.PRODUCTS -> ProductsPage(state, viewModel)
                    TakeOrderPage.CONFIRM -> ConfirmPage(state, viewModel, onDone)
                    TakeOrderPage.DONE -> DonePage(state, viewModel::close)
                }
            }
        }
    }

    if (state.editing != null) {
        EditLineSheet(state, viewModel)
    }
}

// =============================================================================
// Giỏ hàng
// =============================================================================

/**
 * What has been ordered so far, and the only page that can leave the step.
 *
 * One card per line rather than per product, because a product legitimately holds
 * two — a case and a few loose pieces, which is what the stock-count suggestion
 * writes. A card that summed them would be a card the rep cannot edit back apart.
 */
@Composable
private fun BasketPage(state: TakeOrderUiState, viewModel: TakeOrderViewModel) {
    var pendingDelete by remember { mutableStateOf<OrderLine?>(null) }

    Column(Modifier.fillMaxSize()) {
        // The basket is stored on the server between edits, so the rep can leave
        // and come back to it. When that stops working they need to know, because
        // the whole reason the safety net is invisible is that it usually works.
        val cartWarning = when {
            state.cartUnavailable ->
                stringResource(R.string.order_cart_unreadable)

            state.cartSyncFailed ->
                stringResource(R.string.order_cart_unsynced)

            else -> null
        }
        if (cartWarning != null) {
            Text(
                cartWarning,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }

        // The button floats over the list, not over the screen: anchoring it to the
        // window put it across the total, and a total is the one thing on this page
        // a rep must be able to read.
        Box(Modifier.weight(1f)) {
            if (state.order.lines.isEmpty()) {
                EmptyBasket()
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.basketLines, key = { it.productId + it.uomCode }) { line ->
                        BasketCard(
                            line = line,
                            onEdit = { viewModel.startEdit(line) },
                            onDelete = { pendingDelete = line },
                        )
                    }

                    // Under the basket rather than over it: the rep reads what
                    // the customer has agreed to first, and the argument for one
                    // more case second. Two at most — a rep reads two of these,
                    // and the nearest are the ones a customer says yes to.
                    val suggestions = state.order.promotions.suggestions.take(2)
                    if (suggestions.isNotEmpty()) {
                        item(key = "sugg-head") {
                            Text(
                                stringResource(R.string.order_buy_more_heading),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        items(suggestions, key = { "sugg-" + it.sequenceId }) {
                            SuggestionCard(it)
                        }
                    }
                }
            }

            FloatingActionButton(
                onClick = viewModel::openProducts,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
            ) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.order_add_product)) }
        }

        BasketFooter(
            state = state,
            onConfirm = viewModel::openConfirm,
        )
    }

    pendingDelete?.let { line ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.order_remove_title)) },
            text = { Text(stringResource(R.string.order_remove_body, line.productName)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.removeLine(line)
                        pendingDelete = null
                    },
                ) { Text(stringResource(R.string.order_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.action_close)) }
            },
        )
    }
}

@Composable
private fun EmptyBasket() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Icon(
            Icons.Default.ShoppingCart,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.order_basket_empty), style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(R.string.order_basket_empty_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BasketCard(line: OrderLine, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        // Same shape as the legacy basket card: the picture down the left, and
        // everything else in a column beside it — name with the remove control on
        // its line, code and unit, unit price, then quantity and line total.
        Row(Modifier.padding(12.dp)) {
            ProductTile()

            Spacer(Modifier.width(12.dp))

            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = line.productName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    // A circled cross, as the legacy card has it, not a bin. This
                    // takes the line off the order; nothing is destroyed, and a
                    // bin over a basket reads like it is.
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Default.Cancel,
                            contentDescription = stringResource(R.string.order_remove_item, line.productName),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${line.productCode} | ${line.uomName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = formatDong(line.unitPrice),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = line.qty.toString(),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = stringResource(R.string.order_edit_item, line.productName),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = formatDong(line.grossAmount),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/**
 * The basket's total is before VAT, as the legacy basket's is.
 *
 * Tax belongs on the confirmation, where it is broken out beside the figure it
 * applies to. Showing a VAT-inclusive number here and a different "tạm tính" one
 * page later would read as the price having changed.
 */
@Composable
private fun BasketFooter(state: TakeOrderUiState, onConfirm: () -> Unit) {
    Surface(shadowElevation = 8.dp) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.order_total),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    formatDong(state.order.subTotal),
                    style = MaterialTheme.typography.titleLarge,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MoneyGreen,
                )
            }

            if (state.error != null) {
                Text(
                    state.error.asString(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            PrimaryButton(
                text = stringResource(R.string.order_confirm),
                onClick = onConfirm,
                enabled = state.order.canSubmit,
                height = 44.dp,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

// =============================================================================
// Danh sách sản phẩm
// =============================================================================

@Composable
private fun ProductsHeader(state: TakeOrderUiState, viewModel: TakeOrderViewModel) {
    var sortOpen by remember { mutableStateOf(false) }
    var filterOpen by remember { mutableStateOf(false) }
    var scanOpen by remember { mutableStateOf(false) }
    val cameraPermission = rememberPermissionRequest(
        listOf(Manifest.permission.CAMERA),
        stringResource(R.string.scan_permission_rationale),
    )

    StepHeader(
        title = stringResource(R.string.order_products),
        subtitle = state.customerName,
        onBack = viewModel::openBasket,
        actions = {
            // Badged the way the legacy bar badges them, so a rep can see from the
            // list that it is narrowed without opening either sheet to check.
            HeaderAction(
                icon = Icons.Default.QrCodeScanner,
                description = stringResource(R.string.order_scan),
                badge = null,
                tint = MaterialTheme.brand.onHeader,
                onClick = { cameraPermission.launch { scanOpen = true } },
            )
            HeaderAction(
                icon = Icons.Default.SwapVert,
                description = stringResource(R.string.order_sort),
                badge = if (state.sort == ProductSort.DEFAULT) null else "1",
                tint = MaterialTheme.brand.onHeader,
                onClick = { sortOpen = true },
            )
            HeaderAction(
                icon = Icons.Default.FilterList,
                description = stringResource(R.string.order_filter_group),
                badge = state.categories.size.takeIf { it > 0 }?.toString(),
                tint = MaterialTheme.brand.onHeader,
                onClick = { filterOpen = true },
            )
        },
        below = {
            SearchBox(
                query = state.query,
                onQueryChanged = viewModel::onQueryChange,
                placeholder = stringResource(R.string.order_search_hint),
            )
        },
    )

    if (scanOpen) {
        BarcodeScanner(onCode = viewModel::onBarcode, onClose = { scanOpen = false })
    }

    if (sortOpen) {
        SortSheet(
            selected = state.sort,
            onSelect = {
                viewModel.onSortChange(it)
                sortOpen = false
            },
            onDismiss = { sortOpen = false },
        )
    }

    if (filterOpen) {
        CategorySheet(
            all = state.allCategories,
            selected = state.categories,
            onToggle = viewModel::onCategoryToggle,
            onClear = viewModel::clearCategories,
            onDismiss = { filterOpen = false },
        )
    }
}

/**
 * The catalogue, with a quantity field on every row.
 *
 * Nothing here touches the basket as it is typed. The rep walks the shelf filling
 * rows in and commits them together, which is how the legacy list works and why
 * its button says "cập nhật giỏ hàng" rather than "thêm".
 */
@Composable
private fun ProductsPage(state: TakeOrderUiState, viewModel: TakeOrderViewModel) {
    Column(
        Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        SuggestionBanner(state = state, onApply = viewModel::applySuggestions)

        val visible = state.visible
        if (visible.isEmpty()) {
            Box(Modifier.weight(1f)) { ErrorBox(stringResource(R.string.order_no_products)) }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(visible, key = { it.product.id }) { product ->
                    ProductRow(
                        product = product,
                        state = state,
                        onQtyChange = { viewModel.onDraftQtyChange(product, it) },
                    )
                }
            }
        }

        ProductsFooter(state = state, onCommit = viewModel::commitDraft)
    }
}

@Composable
private fun ProductRow(
    product: PricedProduct,
    state: TakeOrderUiState,
    onQtyChange: (Int) -> Unit,
) {
    val unit = state.unitFor(product)
    val qty = state.listQtyOf(product)
    val available = state.availableIn(product)

    val suggestion = state.suggestionFor(product.product.id)

    Card(
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp)) {
            ProductTile(inStock = available == null || available > 0)

            Spacer(Modifier.width(12.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    text = product.product.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(Modifier.height(2.dp))
                Text(
                    // `MÃ | ĐVT (Tồn kho: N)`, the legacy row's own wording and
                    // punctuation. The figure is the warehouse's, in the unit the
                    // row is priced in; absent rather than zero when the
                    // warehouse could not be read, since "0" would read as sold
                    // out.
                    text = buildString {
                        append(product.product.code)
                        append(" | ")
                        append(unit.unit.uomName)
                        if (available != null) append(stringResource(R.string.order_in_stock, available))
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (suggestion != null) {
                    Text(
                        text = stringResource(R.string.order_shortfall, suggestion.shortfallBaseQty, product.product.baseUomCode.lowercase(), suggestion.parts.describe()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                Spacer(Modifier.height(8.dp))

                // Price on the left, quantity on the right, on one line. The two
                // used to be a screen apart on the card with the line total
                // sitting under the unit price in the same words — a rep reading
                // "300.000 đ" twice cannot tell which is which.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = formatDong(unit.price),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        // Only once there is one, and labelled, so it cannot be
                        // mistaken for the unit price above it.
                        if (qty > 0) {
                            Text(
                                text = stringResource(R.string.order_line_amount, formatDong(qty * unit.price)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    QtyStepper(
                        // Null rather than 0 for "nothing ordered", so the box
                        // shows its placeholder instead of a 0 the rep has to
                        // clear before typing.
                        qty = qty.takeIf { it > 0 },
                        onQtyChange = onQtyChange,
                        placeholder = "0",
                    )
                }
            }
        }
    }
}

/**
 * The square both cards hang off, standing in for the product photo the legacy
 * rows carry down their left edge and this build has no source for.
 *
 * 56dp against the legacy's 70-72dp: the same anchor, without a placeholder that
 * big sitting where a picture is not. It also earns the space by carrying a fact
 * the photo does not — greyed when the warehouse has none, which is the row a
 * rep should not be writing an order against.
 */
@Composable
private fun ProductTile(inStock: Boolean = true) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (inStock) scheme.secondaryContainer else scheme.surfaceVariant,
        modifier = Modifier.size(56.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                Icons.Default.Inventory2,
                contentDescription = null,
                tint = if (inStock) scheme.onSecondaryContainer else scheme.outline,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun ProductsFooter(state: TakeOrderUiState, onCommit: () -> Unit) {
    Surface(shadowElevation = 8.dp) {
        Column(Modifier.padding(16.dp)) {
            if (state.error != null) {
                Text(
                    state.error.asString(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            PrimaryButton(
                text = stringResource(R.string.order_update_basket),
                onClick = onCommit,
                enabled = state.hasDraft,
                height = 44.dp,
            )
        }
    }
}

/**
 * Offers the replenishment the stock count implies, rather than applying it.
 *
 * An order is a commitment to the customer. A screen that opens already filled in
 * invites submitting quantities nobody agreed to, so the rep presses this.
 */
@Composable
private fun SuggestionBanner(state: TakeOrderUiState, onApply: () -> Unit) {
    if (state.suggestions.isEmpty()) return

    // Counted in lines, not in "units". Adding a case to three loose pieces and
    // calling the answer four of anything was meaningless even before a suggestion
    // could span two units; now it would be actively wrong.
    val totalLines = state.suggestions.sumOf { it.parts.size }

    // Inset and rounded like the cards below it rather than a full-bleed band.
    // Edge to edge it read as part of the header, which is the one thing on the
    // page that is not about a product.
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        ) {
            // Two short lines rather than one long one wrapping into three. The
            // banner sits above the list it is about, and every line it takes is
            // a product the rep cannot see.
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.order_below_par, state.suggestions.size),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    if (state.suggestionsApplied) {
                        stringResource(R.string.order_suggestions_added, totalLines)
                    } else {
                        stringResource(R.string.order_suggestions_pending, totalLines)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }

            if (!state.suggestionsApplied) {
                OutlinedButton(
                    onClick = onApply,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.height(36.dp),
                ) { Text(stringResource(R.string.order_apply)) }
            }
        }
    }
}

// =============================================================================
// Xác nhận đơn hàng
// =============================================================================

@Composable
private fun ConfirmPage(
    state: TakeOrderUiState,
    viewModel: TakeOrderViewModel,
    onDone: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The legacy's order: where it goes and who to call, what is being
            // sold, what it earns, and the totals last — the figure the rep
            // reads back to the customer is the one the page ends on.
            item { SectionHeader(stringResource(R.string.order_ship_to), Icons.Default.LocalShipping) }
            item { ShipAddressCard(state, viewModel::onShipAddress) }

            item { SectionHeader(stringResource(R.string.order_contact), Icons.Default.Person) }
            item { ContactCard(state) }

            item { SectionHeader(stringResource(R.string.order_lines), Icons.Default.ShoppingCart) }
            item { LinesCard(state.basketLines) }

            if (!state.order.promotions.isEmpty) {
                item { SectionHeader(stringResource(R.string.order_promotions), Icons.Default.LocalOffer) }

                val promos = state.order.promotions

                // Rules that stand alone first, then each "CTKM lựa chọn" group as
                // one question: a radio per rule, the ones not taken dimmed but
                // still readable, because comparing them is the point.
                items(
                    promos.earned.filter { it.proposalId == null },
                    key = { it.sequenceId + it.breakId },
                ) { promo ->
                    PromotionCard(
                        promo = promo,
                        summary = promos,
                        onChoice = viewModel::onPromotionChoice,
                    )
                }

                promos.earned.filter { it.proposalId != null }
                    .groupBy { it.proposalId!! }
                    .forEach { (group, members) ->
                        item(key = "proposal-$group") { ProposalHeader(members.first()) }
                        items(
                            members.groupBy { it.sequenceId }.values.toList(),
                            key = { "proposal-$group-" + it.first().sequenceId },
                        ) { levels ->
                            val rule = levels.first()
                            val taken = promos.isTaken(rule)
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.clickable {
                                    viewModel.onProposalPick(group, rule.sequenceId)
                                },
                            ) {
                                RadioButton(
                                    selected = taken,
                                    onClick = { viewModel.onProposalPick(group, rule.sequenceId) },
                                )
                                Column(
                                    Modifier.weight(1f).alpha(if (taken) 1f else 0.55f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    levels.forEach { promo ->
                                        PromotionCard(
                                            promo = promo,
                                            summary = promos,
                                            onChoice = viewModel::onPromotionChoice,
                                        )
                                    }
                                }
                            }
                        }
                    }
            }

            // Levels the cap cut. A level cut to nothing by its budget is also an
            // out-of-budget entry; it is said once, here, with the reason.
            val caps = state.order.promotions.levelCaps
            items(caps, key = { "cap-" + it.sequenceId + it.breakId }) { cap ->
                PromotionNote(
                    if (cap.requestedAmount != null) {
                        stringResource(R.string.order_cap_amount, cap.programName, cap.breakName, formatDong(cap.grantedAmount ?: 0), formatDong(cap.requestedAmount ?: 0), cap.reasonsText())
                    } else {
                        stringResource(R.string.order_cap_lots, cap.programName, cap.breakName, cap.grantedLots ?: 0, cap.requestedLots ?: 0, cap.reasonsText())
                    },
                )
            }

            val overs = state.order.promotions.outOfBudget.filter { over ->
                caps.none { it.sequenceId == over.sequenceId && it.breakName == over.breakName && it.outOfBudget }
            }
            if (overs.isNotEmpty()) {
                items(
                    overs,
                    key = { "budget-" + it.sequenceId + it.breakName },
                ) { over ->
                    PromotionNote(stringResource(R.string.order_out_of_budget, over.programName))
                }
            }

            // Trả thưởng trưng bày: what a display programme still owes this
            // outlet, paid on this order if the rep switches it on.
            if (state.order.promotions.displayRewards.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.order_display_rewards), Icons.Default.EmojiEvents) }

                items(
                    state.order.promotions.displayRewards,
                    key = { "reward-" + it.rewardId },
                ) { reward ->
                    DisplayRewardCard(
                        reward = reward,
                        paid = reward.rewardId in state.order.promotions.paidDisplayRewards,
                        gross = state.order.subTotal,
                        onToggle = { paid -> viewModel.onDisplayReward(reward.rewardId, paid) },
                    )
                }
            }

            if (state.order.promotions.manualCatalogue.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.order_manual_promotions), Icons.Default.Sell) }

                items(
                    state.order.promotions.manualCatalogue,
                    key = { "manual-" + it.id },
                ) { promo ->
                    ManualPromotionCard(
                        promo = promo,
                        applied = state.order.promotions.appliedManual[promo.id],
                        gross = state.order.subTotal,
                        onApply = { viewModel.onManualPromotion(promo.id, it) },
                        onRemove = { viewModel.onRemoveManualPromotion(promo.id) },
                    )
                }
            }

            val gifts = giftLines(state)
            if (gifts.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.order_gift_lines), Icons.Default.CardGiftcard) }
                item { GiftLinesCard(gifts) }
            }

            item { SectionHeader(stringResource(R.string.order_summary), Icons.Default.Receipt) }
            item { OrderSummaryCard(state, viewModel::onNoteChange) }
        }

        Surface(shadowElevation = 8.dp) {
            Column(Modifier.padding(16.dp)) {
                if (state.error != null) {
                    Text(
                        state.error.asString(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                ButtonPair(
                    text = stringResource(R.string.order_send),
                    onClick = viewModel::submit,
                    onBack = onDone,
                    backText = stringResource(R.string.order_later),
                    enabled = state.order.canSubmit,
                    loading = state.submitting,
                    height = 44.dp,
                )
            }
        }
    }
}

@Composable
private fun OrderSummaryCard(state: TakeOrderUiState, onNoteChange: ((String) -> Unit)?) {
    Card(
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            AmountRow(stringResource(R.string.order_line_count), state.order.lines.size.toString())
            AmountRow(stringResource(R.string.order_total_qty), state.order.totalQty.toString())
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            AmountRow(stringResource(R.string.order_subtotal), formatDong(state.order.subTotal))
            AmountRow(stringResource(R.string.order_vat), formatDong(state.order.vatAmount))
            if (state.order.discountAmount > 0) {
                AmountRow(
                    label = stringResource(R.string.order_promotions),
                    value = "-" + formatDong(state.order.discountAmount),
                    valueColor = MoneyGreen,
                )
            }
            Spacer(Modifier.height(8.dp))
            AmountRow(
                label = stringResource(R.string.order_grand_total),
                value = formatDong(state.order.totalAmount),
                emphasise = true,
            )

            if (onNoteChange == null) {
                if (state.order.note.isNotBlank()) {
                    Text(
                        stringResource(R.string.order_note_line, state.order.note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                return@Column
            }
            OutlinedTextField(
                value = state.order.note,
                onValueChange = onNoteChange,
                placeholder = { Text(stringResource(R.string.order_note_hint)) },
                shape = RoundedCornerShape(12.dp),
                minLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            )
        }
    }
}

@Composable
private fun ConfirmLineRow(line: OrderLine) {
    Column {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    line.productName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    stringResource(R.string.order_line_detail, line.productCode, line.qty, line.uomName, formatDong(line.unitPrice)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                formatDong(line.grossAmount),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
        }
        HorizontalDivider(Modifier.padding(top = 8.dp))
    }
}

// =============================================================================
// The edit sheet — the legacy "thêm vào giỏ" dialog, opened from a basket card
// =============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditLineSheet(state: TakeOrderUiState, viewModel: TakeOrderViewModel) {
    val editing = state.editing ?: return
    val product = state.product(editing.productId) ?: return
    val unit = product.units.firstOrNull { it.unit.uomCode == editing.uomCode }
        ?: product.defaultUnit

    ModalBottomSheet(
        onDismissRequest = viewModel::cancelEdit,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
        ) {
            Text(
                product.product.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                product.product.code,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            Text(stringResource(R.string.order_uom), style = MaterialTheme.typography.bodyLarge)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                product.units.forEach { option ->
                    FilterChip(
                        selected = option.unit.uomCode == editing.uomCode,
                        onClick = { viewModel.onEditUnitChange(option.unit.uomCode) },
                        label = { Text(option.unit.uomName) },
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            // Read-only. The legacy sheet lets a rep retype the price when head
            // office turns on `isEnableEditPrice`; no such switch exists here, and
            // an editable field the server would overwrite is worse than none.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.order_unit_price), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(formatDong(unit.price), style = MaterialTheme.typography.bodyLarge)
            }
            if (unit.unit.conversionRate > 1) {
                Text(
                    stringResource(R.string.order_conversion, unit.unit.uomName, unit.unit.conversionRate, product.product.baseUomCode.lowercase()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.order_qty), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                // The same control as the catalogue row and the count sheet. A
                // rep who has just typed quantities down a list should not meet
                // a different-shaped box for the same number one tap later.
                QtyStepper(
                    qty = editing.qty.takeIf { it > 0 },
                    onQtyChange = viewModel::onEditQtyChange,
                    placeholder = "0",
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                Text(
                    stringResource(R.string.order_amount),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    formatDong(editing.qty * unit.price),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MoneyGreen,
                )
            }

            PrimaryButton(
                text = stringResource(R.string.order_update),
                onClick = viewModel::applyEdit,
                enabled = editing.qty > 0,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

// =============================================================================
// Sort and filter sheets
// =============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortSheet(
    selected: ProductSort,
    onSelect: (ProductSort) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Text(
                stringResource(R.string.order_sort_by),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            )
            HorizontalDivider()
            ProductSort.entries.forEach { option ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        // The whole row, not just the button. A 20dp target in a
                        // sheet meant to be used one-handed is a row that looks
                        // broken when the label is tapped and nothing happens.
                        .clickable { onSelect(option) }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    RadioButton(
                        selected = option == selected,
                        onClick = { onSelect(option) },
                    )
                    Text(option.label(), style = MaterialTheme.typography.bodyLarge)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

// =============================================================================
// Small shared pieces
// =============================================================================

@Composable
private fun AmountRow(
    label: String,
    value: String,
    emphasise: Boolean = false,
    valueColor: Color? = null,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = if (emphasise) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge,
            fontSize = if (emphasise) 18.sp else MaterialTheme.typography.bodyLarge.fontSize,
            fontWeight = if (emphasise) FontWeight.Bold else FontWeight.Normal,
            color = valueColor
                ?: if (emphasise) MoneyGreen else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * "1 thung + 2 chai" — a suggestion spanning several sale units, read in the order
 * the rep would pick it: biggest first.
 */
private fun List<SuggestedPart>.describe(): String =
    joinToString(" + ") { "${it.qty} ${it.uomName}" }

/** The green the legacy screens print money in. */
private val MoneyGreen: Color
    @Composable get() = MaterialTheme.status.success

/**
 * One rule the basket has earned.
 *
 * A rule that gives something outright is a statement — it says what was won and
 * why. A rule that offers a choice is a question, and the choice belongs on the
 * card rather than behind a dialog: the rep is reading the order back to the
 * customer, and the answer belongs where the customer can see it.
 */
@Composable
private fun PromotionCard(
    promo: EarnedPromotion,
    summary: PromotionSummary,
    onChoice: (PromotionChoice) -> Unit,
) {
    val choice = summary.choices[promo.sequenceId]
    val takingAmount = !promo.offersEither || choice?.takeAmount != false
    val gifts = summary.giftsOf(promo)

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        promo.programName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        buildString {
                            append(promo.sequenceName)
                            // How many times the level was earned. "x3" is the
                            // difference between a discount the rep can read back
                            // and a number they have to take on trust.
                            if (promo.portion > 1) append(" (x${promo.portion})")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (takingAmount && promo.discountAmount > 0) {
                    Text(
                        "-" + formatDong(promo.discountAmount),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MoneyGreen,
                    )
                }
            }

            val percent = promo.percent
            if (percent != null) {
                Text(
                    stringResource(R.string.order_percent_off, percent.toInt()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MoneyGreen,
                )
            }

            // Money or goods. Two buttons rather than a switch: neither is the
            // obvious answer, and a switch would make one of them look like it.
            if (promo.offersEither) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PromotionOption(
                        text = stringResource(R.string.order_take_money),
                        selected = takingAmount,
                        onClick = {
                            onChoice(PromotionChoice(promo.sequenceId, takeAmount = true))
                        },
                        modifier = Modifier.weight(1f),
                    )
                    PromotionOption(
                        text = stringResource(R.string.order_take_gift),
                        selected = !takingAmount,
                        onClick = {
                            val first = promo.gifts.firstOrNull { it.chosen }
                                ?: promo.gifts.firstOrNull()
                            onChoice(
                                PromotionChoice(
                                    sequenceId = promo.sequenceId,
                                    takeAmount = false,
                                    freeProductId = first?.productId,
                                    freeUomCode = first?.uomCode,
                                ),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // The goods themselves: a bundle to read, or alternatives to pick from.
            val showingGifts = promo.gifts.isNotEmpty() &&
                (!promo.offersEither || !takingAmount)

            if (showingGifts) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))

                if (promo.needsChoice) {
                    Text(
                        stringResource(R.string.order_pick_gift),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                }

                promo.gifts.forEach { gift ->
                    GiftRow(
                        gift = gift,
                        selected = gifts.any { it.productId == gift.productId },
                        selectable = promo.needsChoice,
                        onClick = {
                            onChoice(
                                PromotionChoice(
                                    sequenceId = promo.sequenceId,
                                    takeAmount = false,
                                    freeProductId = gift.productId,
                                    freeUomCode = gift.uomCode,
                                ),
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PromotionOption(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MoneyGreen else MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
            .height(38.dp)
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (selected) {
                    MaterialTheme.status.onStatus
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun GiftRow(
    gift: PromotionGift,
    selected: Boolean,
    selectable: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (selectable) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp),
    ) {
        Icon(
            // A bundle is a list of what is coming; alternatives are a list of
            // what could. The tick only means "chosen" where there is a choice.
            if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected) MoneyGreen else MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                gift.productName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            // What the depot can cover, said only when it cannot cover it all.
            // Silence is the ordinary case and deserves no line of its own.
            if (selected && gift.isShort) {
                Text(
                    stringResource(R.string.order_gift_short, gift.availableQty, gift.uomName),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                Text(
                    gift.productCode,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Text(
            "x${gift.qty} ${gift.uomName}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MoneyGreen,
        )
    }
}

/**
 * "Mua thêm 2 thùng nữa được tặng 1 thùng Pepsi."
 *
 * Deliberately quieter than an earned promotion: this one has not happened. A
 * card that looks like money already won would have the rep reading out a
 * discount the customer has not qualified for.
 */
@Composable
private fun SuggestionCard(suggestion: PromotionSuggestion) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MoneyGreen.copy(alpha = 0.08f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            Icon(
                Icons.Default.Add,
                contentDescription = null,
                tint = MoneyGreen,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    buildString {
                        append(stringResource(R.string.order_buy_more))
                        if (suggestion.isByQty) {
                            append(suggestion.neededQty)
                            suggestion.uomCode?.let { append(" ").append(it) }
                            // Naming the product is what turns a number into an
                            // instruction. Group and order rules have no single
                            // product, and say "spend more" instead.
                            suggestion.productName?.let { append(" ").append(it) }
                        } else {
                            append(formatDong(suggestion.neededAmount))
                            if (suggestion.scope == PromotionScope.ORDER) {
                                append(stringResource(R.string.order_for_order))
                            }
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )

                Text(
                    buildString {
                        append(stringResource(R.string.order_to))
                        val gifts = suggestion.rewardItems
                        when {
                            gifts.isNotEmpty() -> {
                                append(stringResource(R.string.order_get_gift))
                                append(
                                    gifts.joinToString(", ") { g ->
                                        "${g.qty} ${g.uomCode} ${g.productName}"
                                    },
                                )
                            }

                            suggestion.reward == PromotionReward.PERCENT ->
                                append(stringResource(R.string.order_get_percent, suggestion.rewardAmount))

                            suggestion.rewardAmount > 0 ->
                                append(stringResource(R.string.order_get_amount, formatDong(suggestion.rewardAmount)))

                            else -> append(stringResource(R.string.order_reach, suggestion.breakName))
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Text(
                    suggestion.programName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

/**
 * Discounts the rep gives by judgement rather than by rule.
 *
 * Below the earned promotions, and visually separate from them, because the two
 * answer different questions: one is what the basket qualified for, the other is
 * what this rep decided to give. An invoice has to be able to tell them apart and
 * so does the person reading the screen.
 */
@Composable
private fun ManualPromotionCard(
    promo: ManualPromotion,
    applied: AppliedManualPromotion?,
    gross: Long,
    onApply: (Long?) -> Unit,
    onRemove: () -> Unit,
) {
    val isOn = applied != null

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        promo.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        buildString {
                            append(promo.code)
                            when (promo.type) {
                                ManualPromotionType.PERCENT ->
                                    append(stringResource(R.string.order_manual_percent, promo.value))

                                ManualPromotionType.AMOUNT -> {
                                    append(" | ")
                                    // "Up to" is the whole meaning of an editable
                                    // entry, and hiding it would make a ceiling
                                    // look like a fixed amount.
                                    if (promo.allowEdit) append(stringResource(R.string.order_manual_up_to))
                                    append(formatDong(promo.value))
                                }

                                ManualPromotionType.FREE_ITEM ->
                                    append(
                                        " | " + promo.items.joinToString(", ") { i ->
                                            "${i.qty} ${i.uomName} ${i.productName}"
                                        },
                                    )
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Switch(
                    checked = isOn,
                    onCheckedChange = { on ->
                        if (on) {
                            // An editable entry starts at its ceiling: the rep
                            // reduces it if this shop has earned less, which is
                            // the way round that needs the fewest taps.
                            onApply(if (promo.allowEdit) promo.value else null)
                        } else {
                            onRemove()
                        }
                    },
                )
            }

            // The amount, when the entry lets the rep set one.
            if (isOn && promo.allowEdit && promo.type == ManualPromotionType.AMOUNT) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.order_money),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    QtyStepper(
                        qty = ((applied?.amount ?: promo.value) / 1000).toInt(),
                        // Stepped in thousands. A rep giving support money moves
                        // in notes, not in dong, and a stepper that took ten taps
                        // to reach 10.000 would be used once.
                        onQtyChange = { thousands ->
                            onApply(
                                (thousands.toLong() * 1000)
                                    .coerceIn(0L, promo.value),
                            )
                        },
                        placeholder = "0",
                    )
                }
                Text(
                    formatDong(applied?.amount ?: promo.value) +
                        stringResource(R.string.order_up_to, formatDong(promo.value)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (isOn && promo.type == ManualPromotionType.PERCENT) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "-" + formatDong(gross * promo.value / 100),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MoneyGreen,
                )
            }
        }
    }
}

/**
 * Where the goods go.
 *
 * The outlet itself is an option in the list rather than an absence, because
 * that is how the rep thinks about it — "gửi tới cửa hàng" is a choice they make,
 * not a box they leave blank. It carries null to the server all the same.
 */
@Composable
private fun ShipAddressCard(
    state: TakeOrderUiState,
    onShipAddress: (String?) -> Unit,
) {
    val chosen = state.order.shipAddressId

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ShipAddressRow(
                selected = chosen == null,
                title = state.customerName.ifBlank { stringResource(R.string.order_outlet) },
                subtitle = listOfNotNull(stringResource(R.string.order_deliver_at_outlet), state.contact?.address ?: state.customerAddress).joinToString(" · "),
                onClick = { onShipAddress(null) },
            )

            state.shipAddresses.forEach { address ->
                ShipAddressRow(
                    selected = chosen == address.id,
                    title = address.recipient,
                    subtitle = listOfNotNull(
                        address.address,
                        address.phone,
                        address.taxCode?.let { stringResource(R.string.order_tax_code, it) },
                    ).joinToString(" · "),
                    onClick = { onShipAddress(address.id) },
                )
            }
        }
    }
}

@Composable
private fun ShipAddressRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * A line under the promotions about one that is not paid in full. Not a card:
 * this is the absence of a promotion, and giving it the same weight as one the
 * customer has actually won would read as though they had won it.
 */
@Composable
private fun PromotionNote(text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.padding(horizontal = 2.dp),
    ) {
        Icon(
            Icons.Default.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The title of a "CTKM lựa chọn" group: what it is, and that only one is taken. */
@Composable
private fun ProposalHeader(first: EarnedPromotion) {
    Column(Modifier.padding(top = 4.dp)) {
        Text(
            first.proposalName ?: stringResource(R.string.order_pick_one_program),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
        )
        Text(
            first.proposalDescr?.takeIf { it.isNotBlank() } ?: stringResource(R.string.order_one_program_only),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One display reward still due: what it pays, and a switch to pay it on this order. */
@Composable
private fun DisplayRewardCard(
    reward: DisplayRewardDue,
    paid: Boolean,
    gross: Long,
    onToggle: (Boolean) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(reward.programName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(
                    reward.levelName + " | " + when (reward.type) {
                        DisplayRewardType.AMOUNT -> stringResource(R.string.order_reward_left, formatDong(reward.amountLeft))
                        DisplayRewardType.PERCENT ->
                            stringResource(R.string.order_reward_percent, reward.percent.toBigDecimal().stripTrailingZeros().toPlainString(), formatDong(Math.round(gross * reward.percent / 100)))
                        DisplayRewardType.GOODS -> stringResource(R.string.order_reward_goods, reward.qtyLeft, reward.uomName.orEmpty(), reward.productName.orEmpty())
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = paid, onCheckedChange = onToggle)
        }
    }
}

// =============================================================================
// Xác nhận / Thông tin đơn hàng — the sections, as the legacy's headerGroup
// =============================================================================

/** A section's title with a rule under it, so one block of the order ends where the next begins. */
@Composable
private fun SectionHeader(title: String, icon: ImageVector) {
    Column(Modifier.padding(top = 8.dp)) {
        Row(
            modifier = Modifier.semantics(mergeDescendants = true) { heading() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        HorizontalDivider(
            Modifier.padding(top = 6.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
        )
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun InfoLine(label: String, value: String?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(110.dp),
        )
        Text(
            value?.takeIf { it.isNotBlank() } ?: "—",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Thông tin liên hệ: who the delivery is for, and how to reach them. */
@Composable
private fun ContactCard(state: TakeOrderUiState) {
    val contact = state.contact
    val shipTo = state.shipAddresses.firstOrNull { it.id == state.order.shipAddressId }
    SectionCard {
        InfoLine(stringResource(R.string.order_customer), contact?.let { "${it.name} (${it.code})" } ?: state.customerName)
        InfoLine(stringResource(R.string.order_contact_person), shipTo?.recipient ?: contact?.contactName)
        InfoLine(stringResource(R.string.order_phone), shipTo?.phone ?: contact?.phone ?: state.customerPhone)
        InfoLine(stringResource(R.string.order_address), shipTo?.address ?: contact?.address ?: state.customerAddress)
    }
}

@Composable
private fun LinesCard(lines: List<OrderLine>) {
    SectionCard {
        lines.forEach { ConfirmLineRow(it) }
    }
}

/** One thing given away: from an automatic rule, a manual entry or a display reward. */
private data class GiftLine(val name: String, val qty: Int, val uom: String, val source: String)

/** Every gift the order carries, as the choices stand: what "Sản phẩm khuyến mãi" lists. */
private fun giftLines(state: TakeOrderUiState): List<GiftLine> {
    val p = state.order.promotions
    val auto = p.taken.flatMap { promo ->
        p.giftsOf(promo).map { GiftLine(it.productName, it.qty, it.uomName, promo.programName) }
    }
    val manual = p.appliedManual.keys
        .mapNotNull { id -> p.manualCatalogue.firstOrNull { it.id == id } }
        .filter { it.isGoods }
        .flatMap { m -> m.items.map { GiftLine(it.productName, it.qty, it.uomName, m.name) } }
    val display = p.displayRewards
        .filter { it.rewardId in p.paidDisplayRewards && it.type == DisplayRewardType.GOODS }
        .map { GiftLine(it.productName.orEmpty(), it.qtyLeft, it.uomName.orEmpty(), it.programName) }
    return auto + manual + display
}

@Composable
private fun GiftLinesCard(gifts: List<GiftLine>) {
    SectionCard {
        gifts.forEach { g ->
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(g.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(g.source, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("${g.qty} ${g.uom}", style = MaterialTheme.typography.bodyMedium, color = MoneyGreen, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/**
 * Thông tin đơn hàng: the order as it was sent — where it goes, what is in it,
 * what it earned, what the customer pays. Read-only; closing leaves the step.
 */
@Composable
private fun DonePage(state: TakeOrderUiState, onClose: () -> Unit) {
    val shipTo = state.shipAddresses.firstOrNull { it.id == state.order.shipAddressId }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionCard {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MoneyGreen,
                            modifier = Modifier.size(56.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.order_success),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MoneyGreen,
                        )
                        Text(
                            stringResource(R.string.order_done_summary, state.order.lines.size, formatDong(state.order.totalAmount)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.order_ship_to), Icons.Default.LocalShipping) }
            item {
                SectionCard {
                    InfoLine(stringResource(R.string.order_deliver_to), shipTo?.recipient ?: state.customerName)
                    InfoLine(stringResource(R.string.order_address), shipTo?.address ?: state.contact?.address ?: state.customerAddress)
                    InfoLine(stringResource(R.string.order_phone), shipTo?.phone ?: state.contact?.phone ?: state.customerPhone)
                    if (shipTo == null) InfoLine(stringResource(R.string.order_delivery_mode), stringResource(R.string.order_deliver_at_outlet))
                }
            }

            item { SectionHeader(stringResource(R.string.order_lines), Icons.Default.ShoppingCart) }
            item { LinesCard(state.order.lines) }

            val gifts = giftLines(state)
            if (gifts.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.order_gift_lines), Icons.Default.CardGiftcard) }
                item { GiftLinesCard(gifts) }
            }

            item { SectionHeader(stringResource(R.string.order_summary), Icons.Default.Receipt) }
            item { OrderSummaryCard(state, onNoteChange = null) }
        }

        Surface(shadowElevation = 8.dp) {
            Box(Modifier.padding(16.dp)) {
                PrimaryButton(text = stringResource(R.string.action_close), onClick = onClose, height = 44.dp)
            }
        }
    }
}
