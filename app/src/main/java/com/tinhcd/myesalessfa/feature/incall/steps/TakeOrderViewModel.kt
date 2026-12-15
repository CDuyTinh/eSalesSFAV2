package com.tinhcd.myesalessfa.feature.incall.steps

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.tinhcd.myesalessfa.R
import com.tinhcd.myesalessfa.core.ui.UiText
import com.tinhcd.myesalessfa.core.ui.uiText
import com.tinhcd.myesalessfa.domain.DataResult
import com.tinhcd.myesalessfa.domain.getOrNull
import com.tinhcd.myesalessfa.domain.model.AppliedManualPromotion
import com.tinhcd.myesalessfa.domain.model.CustomerInfo
import com.tinhcd.myesalessfa.domain.model.DraftOrder
import com.tinhcd.myesalessfa.domain.model.OrderLine
import com.tinhcd.myesalessfa.domain.model.OrderSuggestion
import com.tinhcd.myesalessfa.domain.model.PricedProduct
import com.tinhcd.myesalessfa.domain.model.PricedUnit
import com.tinhcd.myesalessfa.domain.model.ProductSort
import com.tinhcd.myesalessfa.domain.model.PromotionChoice
import com.tinhcd.myesalessfa.domain.model.PromotionSummary
import com.tinhcd.myesalessfa.domain.model.ShipAddress
import com.tinhcd.myesalessfa.domain.model.browse
import com.tinhcd.myesalessfa.domain.model.categoryNames
import com.tinhcd.myesalessfa.domain.model.toCartLines
import com.tinhcd.myesalessfa.domain.repository.ConfigRepository
import com.tinhcd.myesalessfa.domain.repository.CustomerRepository
import com.tinhcd.myesalessfa.domain.repository.OrderRepository
import com.tinhcd.myesalessfa.domain.repository.SiteStockRepository
import com.tinhcd.myesalessfa.domain.usecase.GetOrderSuggestionsUseCase
import com.tinhcd.myesalessfa.domain.usecase.GetVisitCatalogueUseCase
import com.tinhcd.myesalessfa.navigation.Destination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * The three screens the legacy app splits ordering across, as pages of one step.
 *
 * They are pages rather than nav destinations because all three edit one draft
 * order and all three need the same visit. Three routes would mean three copies
 * of the arguments and a draft that has to live somewhere outside them.
 */
enum class TakeOrderPage {
    /** Giỏ hàng — what has been ordered so far. Where the step opens. */
    BASKET,

    /** Danh sách sản phẩm — the catalogue, reached by the basket's + button. */
    PRODUCTS,

    /** Xác nhận đơn hàng — the totals and the note, before anything is sent. */
    CONFIRM,

    /** Thông tin đơn hàng — the order as it was sent. Only closing leaves it. */
    DONE,
}

/** The line the edit sheet is open on. Null when the sheet is closed. */
data class EditingLine(
    val productId: String,
    /** The unit the line is currently recorded in — what an edit replaces. */
    val fromUomCode: String,
    val uomCode: String,
    val qty: Int,
)

data class TakeOrderUiState(
    val loading: Boolean = true,
    val page: TakeOrderPage = TakeOrderPage.BASKET,
    val customerName: String = "",
    /** From the visit, so the contact block has something before customer-info answers. */
    val customerPhone: String? = null,
    val customerAddress: String? = null,
    val query: String = "",
    val sort: ProductSort = ProductSort.DEFAULT,
    /** Empty means every category, which is how the legacy filter starts. */
    val categories: Set<String> = emptySet(),
    val catalogue: List<PricedProduct> = emptyList(),
    /**
     * Warehouse stock in base units, product id -> quantity.
     *
     * Empty when the warehouse could not be read, and that is not an error: the
     * legacy row prints the figure beside the unit as information, and an order
     * is still writable without it.
     */
    val available: Map<String, Int> = emptyMap(),
    /** Which unit the rep has picked per product; absent means the default. */
    val chosenUnit: Map<String, String> = emptyMap(),
    /**
     * Quantities typed on the product list and not yet in the basket.
     *
     * The legacy list does not add on each keystroke: the rep walks the shelf,
     * types across many rows, and commits them with one "Cập nhật giỏ hàng".
     * Keyed by product, because the row edits whichever unit the product is
     * currently showing.
     */
    val draftQty: Map<String, Int> = emptyMap(),
    val order: DraftOrder = DraftOrder(visitId = "", customerId = "", id = ""),
    /**
     * Where this outlet may be delivered to. Empty is ordinary -- most receive
     * their own goods -- and the confirm page offers the outlet itself.
     */
    val shipAddresses: List<ShipAddress> = emptyList(),
    /**
     * Replenishment for must-stock SKUs the count found below par. Offered, never
     * applied on arrival — see [TakeOrderViewModel.applySuggestions].
     */
    val suggestions: List<OrderSuggestion> = emptyList(),
    val suggestionsApplied: Boolean = false,
    val editing: EditingLine? = null,
    /** The stored basket could not be read, so the screen started from nothing. */
    val cartUnavailable: Boolean = false,
    /**
     * The basket on screen is ahead of the stored one — the last push failed.
     *
     * Worth saying, quietly: the rep can keep working and send the order, which
     * goes through its own call. What they lose is the safety net, and finding
     * that out by coming back to an empty basket is the thing this whole table
     * exists to prevent.
     */
    val cartSyncFailed: Boolean = false,
    val submitting: Boolean = false,
    val error: UiText? = null,
    val finished: Boolean = false,
    /** Thông tin liên hệ on the confirmation page; null until loaded or if unreadable. */
    val contact: CustomerInfo? = null,
) {
    fun suggestionFor(productId: String): OrderSuggestion? =
        suggestions.firstOrNull { it.productId == productId }

    fun product(productId: String): PricedProduct? =
        catalogue.firstOrNull { it.product.id == productId }

    /**
     * The basket in a stable reading order: by product, then biggest unit first.
     *
     * Not the order the lines were added in. Editing a line rewrites it, which
     * would otherwise send that card to the bottom of the basket the moment the
     * rep corrected a quantity — the one card they were looking at.
     */
    val basketLines: List<OrderLine>
        get() = order.lines.sortedWith(
            compareBy<OrderLine> { it.productName }.thenByDescending { it.conversionRate },
        )

    /** The product list as the rep has narrowed it. */
    val visible: List<PricedProduct>
        get() = catalogue.browse(
            query = query,
            categories = categories,
            sort = sort,
            qtyOf = { order.baseQtyOf(it) },
        )

    val allCategories: List<String> get() = catalogue.categoryNames()

    fun unitFor(product: PricedProduct): PricedUnit {
        val code = chosenUnit[product.product.id] ?: return product.defaultUnit
        return product.units.firstOrNull { it.unit.uomCode == code } ?: product.defaultUnit
    }

    /**
     * What the product list's field shows: the pending edit if the rep has typed
     * one, otherwise what is already in the basket for that product's unit.
     */
    fun listQtyOf(product: PricedProduct): Int {
        draftQty[product.product.id]?.let { return it }
        return order.quantityOf(product.product.id, unitFor(product).unit.uomCode)
    }

    /** Warehouse stock for [product] expressed in the unit the row is showing. */
    fun availableIn(product: PricedProduct): Int? {
        val base = available[product.product.id] ?: return null
        val rate = unitFor(product).unit.conversionRate.coerceAtLeast(1)
        return base / rate
    }

    val hasDraft: Boolean get() = draftQty.isNotEmpty()

    /** Lines whose unit price is zero, which the ERP will not book. */
    val unpricedLines: List<OrderLine> get() = order.lines.filter { it.unitPrice <= 0 }
}

/**
 * Backs the `take_order` step.
 *
 * The order is totalled here so the rep can read a figure to the customer before
 * anything has been sent, but the figures are advisory: `submit_order` re-prices
 * the order from the same effective-dated catalogue and its answer is the one
 * that is booked. The device's total travels with the order so the two can be
 * compared after the fact.
 *
 * Promotions are not calculated. The legacy checkout carries automatic and manual
 * promotions, rewards and order-level discounts; none of that is here yet, and
 * the totals below are the plain arithmetic of the lines.
 */
@HiltViewModel
class TakeOrderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getVisitCatalogue: GetVisitCatalogueUseCase,
    private val getOrderSuggestions: GetOrderSuggestionsUseCase,
    private val siteStockRepository: SiteStockRepository,
    private val orderRepository: OrderRepository,
    private val configRepository: ConfigRepository,
    private val customerRepository: CustomerRepository,
) : ViewModel() {

    /** min_order_carton_qty; the server holds the same line in submit_order. */
    private var minCartons = 0.5

    init {
        viewModelScope.launch { minCartons = configRepository.minOrderCartons() }
    }

    private val visitId: String = savedStateHandle.toRoute<Destination.Step>().visitId
    private val customerId: String = savedStateHandle.toRoute<Destination.Step>().customerId

    private val _state = MutableStateFlow(TakeOrderUiState())
    val state: StateFlow<TakeOrderUiState> = _state.asStateFlow()

    /** The in-flight basket push, cancelled by the next one. */
    private var cartPush: Job? = null

    /** The in-flight promotion preview, cancelled whenever the basket moves on. */
    private var promoRefresh: Job? = null

    init {
        load()
    }

    fun load() {
        // Who to call about the delivery, for the confirmation page. Here rather
        // than in init: customerId is declared after that block, and read there
        // it is still null.
        viewModelScope.launch {
            (customerRepository.info(customerId) as? DataResult.Success)?.let { r ->
                _state.update { it.copy(contact = r.data) }
            }
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            // The customer's class decides the price list that applies, so it is
            // needed before anything can be shown with a figure next to it.
            when (val visit = getVisitCatalogue(customerId)) {
                is DataResult.Success -> {
                    // What the stock count found short of par, converted into whole
                    // sale units. Failure here costs the suggestions and nothing
                    // else — the rep can still write the order by hand.
                    val suggestions = getOrderSuggestions(visitId, visit.data)

                    // Decorative, as it is in the legacy row. Asked for after the
                    // catalogue rather than beside it so a warehouse that is slow
                    // or down cannot hold up the screen the rep came here for.
                    val available = siteStockRepository.load(null)
                        .getOrNull()
                        ?.items
                        ?.associate { it.productId to it.qtyBase }
                        .orEmpty()

                    // The basket the rep left here, priced against today's
                    // catalogue. A line whose product or unit has since gone from
                    // the catalogue is dropped rather than carried at a stale
                    // price — the server would refuse to book it anyway.
                    val stored = orderRepository.cart(customerId)
                    val restored = stored.getOrNull()
                        .orEmpty()
                        .mapNotNull { cartLine ->
                            val product = visit.data.catalogue
                                .firstOrNull { it.product.id == cartLine.productId }
                                ?: return@mapNotNull null
                            val unit = product.units
                                .firstOrNull { it.unit.uomCode == cartLine.uomCode }
                                ?: return@mapNotNull null
                            lineFor(product, unit, cartLine.qty)
                        }

                    _state.update {
                        it.copy(
                            loading = false,
                            customerName = visit.data.customer?.name.orEmpty(),
                            customerPhone = visit.data.customer?.phone,
                            customerAddress = visit.data.customer?.address,
                            catalogue = visit.data.catalogue,
                            available = available,
                            suggestions = suggestions,
                            suggestionsApplied = false,
                            order = DraftOrder(
                                visitId = visitId,
                                customerId = customerId,
                                id = UUID.randomUUID().toString(),
                                lines = restored,
                            ),
                            // Not an error to act on: the rep can build the
                            // basket again. Said out loud because a basket that
                            // came back empty when they left one is otherwise
                            // indistinguishable from having sold nothing here.
                            cartUnavailable = stored is DataResult.Failure,
                        )
                    }

                    // A basket restored from the server has earned whatever it
                    // earns; the rep should see that before touching anything.
                    refreshPromotions()

                    // The manual catalogue does not depend on the basket, so it
                    // is fetched once here rather than on every edit. A failure
                    // is silent: the rep loses the ability to give a discount by
                    // hand, not the ability to take the order.
                    when (val m = orderRepository.manualPromotions(customerId)) {
                        is DataResult.Success -> _state.update {
                            it.copy(
                                order = it.order.copy(
                                    promotions = it.order.promotions
                                        .copy(manualCatalogue = m.data),
                                ),
                            )
                        }

                        is DataResult.Failure -> Unit
                    }

                    // Likewise fetched once: head office edits a delivery
                    // address perhaps twice a year. A failure is silent and the
                    // order goes to the outlet, which is where it would have
                    // gone anyway for all but a handful of customers.
                    when (val a = orderRepository.shipAddresses(customerId)) {
                        is DataResult.Success -> _state.update {
                            it.copy(
                                shipAddresses = a.data,
                                // Preselect the flagged default so the common
                                // case needs no tap. Null stays null when there
                                // is none: that means the outlet itself.
                                order = it.order.copy(
                                    shipAddressId = a.data.firstOrNull { x -> x.isDefault }?.id,
                                ),
                            )
                        }

                        is DataResult.Failure -> Unit
                    }
                }

                is DataResult.Failure -> _state.update {
                    it.copy(loading = false, error = uiText(R.string.order_catalogue_failed))
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Moving between the three pages
    // -------------------------------------------------------------------------

    /**
     * Opens the catalogue. Anything typed on a previous visit to it is dropped:
     * the basket is the record of what was agreed, and a stale pending quantity
     * reappearing under a rep's finger is worse than making them type it again.
     */
    fun openProducts() = _state.update {
        it.copy(page = TakeOrderPage.PRODUCTS, draftQty = emptyMap(), error = null)
    }

    fun openBasket() = _state.update {
        it.copy(page = TakeOrderPage.BASKET, draftQty = emptyMap(), error = null)
    }

    /**
     * Moves to the confirmation, refusing an order carrying a line the ERP cannot
     * book. The legacy basket runs the same check on its confirm button, and it
     * belongs there rather than on submit: a rep told at the last step which
     * product is unpriced can still remove it and keep the rest of the order.
     */
    fun openConfirm() {
        val current = _state.value
        if (!current.order.canSubmit) return

        val unpriced = current.unpricedLines
        if (unpriced.isNotEmpty()) {
            _state.update {
                it.copy(
                    error = uiText(R.string.order_unpriced, unpriced.joinToString { line -> line.productName }),
                )
            }
            return
        }

        // Đơn tối thiểu theo thùng (OM10100 BUG-2026-74458): said before the
        // confirmation page, while the rep can still add to the basket.
        val cartons = current.order.cartons { id ->
            current.product(id)?.units?.firstOrNull { it.unit.uomCode == "CASE" }?.unit?.conversionRate
        }
        if (cartons < minCartons - 1e-9) {
            _state.update {
                it.copy(
                    error = uiText(R.string.order_min_cartons, cases(minCartons), cases(cartons)),
                )
            }
            return
        }

        _state.update { it.copy(page = TakeOrderPage.CONFIRM, error = null) }
    }

    // -------------------------------------------------------------------------
    // The product list
    // -------------------------------------------------------------------------

    fun onQueryChange(value: String) = _state.update { it.copy(query = value) }

    fun onSortChange(sort: ProductSort) = _state.update { it.copy(sort = sort) }

    fun onCategoryToggle(name: String) = _state.update {
        val next = if (name in it.categories) it.categories - name else it.categories + name
        it.copy(categories = next)
    }

    fun clearCategories() = _state.update { it.copy(categories = emptySet()) }

    fun onDraftQtyChange(product: PricedProduct, qty: Int) = _state.update {
        it.copy(
            draftQty = it.draftQty + (product.product.id to qty.coerceAtLeast(0)),
            error = null,
        )
    }

    /**
     * A barcode read by the scanner: one more of that product on the list.
     *
     * The code is printed on the base unit, so the scan counts pieces. A row
     * showing cases is moved onto pieces first, carrying anything already typed
     * across at the case's rate, or the next scan would add a whole case. Like
     * typing, it goes into the pending quantities, not the basket: the rep scans
     * along the shelf and commits once.
     *
     * Returns what the scanner says back, so a rep scanning a box they cannot
     * see the screen behind knows whether it counted.
     */
    fun onBarcode(code: String): UiText {
        val current = _state.value
        val product = current.catalogue.firstOrNull { it.product.barcode == code.trim() }
            ?: return uiText(R.string.scan_not_found, code)
        val base = product.units.firstOrNull { it.unit.conversionRate == 1 } ?: current.unitFor(product)
        val shown = current.unitFor(product)

        val already = if (shown.unit.uomCode == base.unit.uomCode) {
            current.listQtyOf(product)
        } else {
            current.draftQty[product.product.id]?.let { it * shown.unit.conversionRate }
                ?: current.order.quantityOf(product.product.id, base.unit.uomCode)
        }
        val qty = already + 1

        _state.update {
            it.copy(
                chosenUnit = it.chosenUnit + (product.product.id to base.unit.uomCode),
                draftQty = it.draftQty + (product.product.id to qty),
                error = null,
            )
        }
        return uiText(R.string.scan_added, product.product.name, qty, base.unit.uomName)
    }

    /**
     * Writes everything typed on the list into the basket at once.
     *
     * A zero commits as a removal rather than being skipped. The legacy list
     * filters zeroes out and leaves removal to the basket's delete button, which
     * means typing 0 there looks like it worked and does nothing — the one
     * behaviour here that deliberately departs from it.
     */
    fun commitDraft() {
        val current = _state.value
        if (current.draftQty.isEmpty()) {
            _state.update { it.copy(error = uiText(R.string.order_need_qty)) }
            return
        }

        var order = current.order
        for ((productId, qty) in current.draftQty) {
            val product = current.product(productId) ?: continue
            val unit = current.unitFor(product)
            order = if (qty == 0) {
                order.withoutLine(productId, unit.unit.uomCode)
            } else {
                order.withLine(lineFor(product, unit, qty))
            }
        }

        _state.update {
            it.copy(
                order = order,
                draftQty = emptyMap(),
                page = TakeOrderPage.BASKET,
                error = null,
            )
        }

        pushCart()
    }

    /**
     * Puts the suggested quantities into the order.
     *
     * Deliberately an action the rep takes rather than something that has already
     * happened when the screen opens. An order is a commitment to the customer, and
     * a screen that arrives pre-filled invites submitting quantities nobody agreed
     * to. Each line stays editable afterwards, and applying twice is harmless
     * because withLine replaces rather than accumulates.
     */
    fun applySuggestions() {
        val current = _state.value
        if (current.suggestions.isEmpty()) return

        var order = current.order
        var chosen = current.chosenUnit

        for (suggestion in current.suggestions) {
            val product = current.product(suggestion.productId) ?: continue

            // A suggestion can span units — one case plus two loose pieces — and each
            // part is its own line, which the order keys by product *and* unit.
            for (part in suggestion.parts) {
                val unit = product.units
                    .firstOrNull { it.unit.uomCode == part.uomCode } ?: continue
                order = order.withLine(lineFor(product, unit, part.qty))
            }

            // Move the row onto the biggest part's unit, or the rep would see a case
            // quantity sitting under a "piece" label. The smaller parts are their own
            // basket cards, so nothing applied here is hidden.
            suggestion.primaryPart?.let { chosen = chosen + (suggestion.productId to it.uomCode) }
        }

        _state.update {
            it.copy(
                order = order,
                chosenUnit = chosen,
                // Applying replaces whatever was typed for those products; leaving
                // both would let one silently overwrite the other on commit.
                draftQty = it.draftQty - current.suggestions.map { s -> s.productId }.toSet(),
                suggestionsApplied = true,
                error = null,
            )
        }

        pushCart()
    }

    // -------------------------------------------------------------------------
    // The basket
    // -------------------------------------------------------------------------

    fun startEdit(line: OrderLine) = _state.update {
        it.copy(
            editing = EditingLine(
                productId = line.productId,
                fromUomCode = line.uomCode,
                uomCode = line.uomCode,
                qty = line.qty,
            ),
        )
    }

    fun onEditUnitChange(uomCode: String) = _state.update { state ->
        val editing = state.editing ?: return@update state
        val product = state.product(editing.productId) ?: return@update state
        if (product.units.none { it.unit.uomCode == uomCode }) return@update state
        state.copy(editing = editing.copy(uomCode = uomCode))
    }

    fun onEditQtyChange(qty: Int) = _state.update { state ->
        val editing = state.editing ?: return@update state
        state.copy(editing = editing.copy(qty = qty.coerceAtLeast(0)))
    }

    fun cancelEdit() = _state.update { it.copy(editing = null) }

    /**
     * Commits the sheet. A changed unit moves the quantity rather than adding a
     * second line: the rep opened one line and is editing that line, and leaving
     * the old unit behind would double the order without a second thought.
     */
    fun applyEdit() {
        val current = _state.value
        val editing = current.editing ?: return
        val product = current.product(editing.productId) ?: return
        val unit = product.units.firstOrNull { it.unit.uomCode == editing.uomCode } ?: return

        if (editing.qty <= 0) {
            _state.update { it.copy(error = uiText(R.string.order_qty_positive)) }
            return
        }

        val order = current.order
            .withoutLine(editing.productId, editing.fromUomCode)
            .withLine(lineFor(product, unit, editing.qty))

        _state.update {
            it.copy(
                order = order,
                chosenUnit = it.chosenUnit + (editing.productId to editing.uomCode),
                editing = null,
                error = null,
            )
        }

        pushCart()
    }

    fun removeLine(line: OrderLine) {
        _state.update {
            it.copy(
                order = it.order.withoutLine(line.productId, line.uomCode),
                editing = null,
                error = null,
            )
        }

        pushCart()
    }

    // -------------------------------------------------------------------------
    // Confirmation
    // -------------------------------------------------------------------------

    fun onNoteChange(value: String) = _state.update {
        it.copy(order = it.order.copy(note = value))
    }

    /** Leaves the step from Thông tin đơn hàng. */
    fun close() = _state.update { it.copy(finished = true) }

    fun submit() {
        val current = _state.value
        if (current.submitting || !current.order.canSubmit) return

        _state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            // QUEUED is not surfaced here. The order is recorded either way, and
            // the in-call and route screens both show how much is still waiting.
            when (orderRepository.submit(current.order)) {
                // On to Thông tin đơn hàng: the rep reads back what was sent before leaving.
                is DataResult.Success -> _state.update {
                    it.copy(submitting = false, page = TakeOrderPage.DONE, error = null)
                }

                is DataResult.Failure -> _state.update {
                    it.copy(submitting = false, error = uiText(R.string.order_save_failed))
                }
            }
        }
    }

    /**
     * Stores the basket as it now stands.
     *
     * Fire and forget, and the screen never waits on it: the rep is typing
     * quantities at a counter, and a spinner between keystrokes would make the
     * step unusable to protect against a failure they can see reported instead.
     *
     * The previous push is cancelled rather than queued. Every push carries the
     * whole basket, so an older one landing after a newer one would put the
     * stored basket a step behind the screen — last write must be the last edit.
     */
    private fun pushCart() {
        val order = _state.value.order
        cartPush?.cancel()
        cartPush = viewModelScope.launch {
            val saved = orderRepository.saveCart(customerId, order.toCartLines())
            _state.update { it.copy(cartSyncFailed = saved is DataResult.Failure) }
        }
        refreshPromotions()
    }

    /**
     * What the basket has earned, asked again because the basket changed.
     *
     * Cancelled and reissued like the cart push, and for the same reason: an
     * older answer landing after a newer one would show the rep a discount for a
     * basket they have already edited. A failure is silent — the order can still
     * be sent, the server works the promotions out again when it books it, and a
     * red banner over a discount nobody has been promised yet helps no one.
     */
    private fun refreshPromotions() {
        val lines = _state.value.order.toCartLines()

        promoRefresh?.cancel()

        if (lines.isEmpty()) {
            _state.update {
                it.copy(order = it.order.copy(promotions = PromotionSummary()))
            }
            return
        }

        promoRefresh = viewModelScope.launch {
            when (val r = orderRepository.promotions(customerId, lines)) {
                is DataResult.Success -> _state.update {
                    it.copy(
                        order = it.order.copy(
                            // Answers to rules that no longer apply go with them.
                            promotions = it.order.promotions.prunedTo(
                                r.data.earned,
                                r.data.suggestions,
                                r.data.outOfBudget,
                                r.data.levelCaps,
                                r.data.displayRewards,
                            ),
                        ),
                    )
                }

                is DataResult.Failure -> Unit
            }
        }
    }

    /**
     * The rep's answer to a rule that offered one — money or goods, or which
     * goods. Nothing is recalculated here: the amounts already came from the
     * server, and `submit_order` applies the choice against its own recount.
     */

    /**
     * Applies a discount by hand, or takes it back off.
     *
     * Nothing is recalculated here beyond the total the rep is reading: the
     * server values the entry from its own catalogue when the order is booked,
     * and refuses an amount above the entry's ceiling rather than clamping it.
     */
    fun onManualPromotion(promotionId: String, amount: Long?) = _state.update {
        it.copy(
            order = it.order.copy(
                promotions = it.order.promotions.withManual(
                    AppliedManualPromotion(promotionId, amount),
                ),
            ),
        )
    }

    /** Pays a display reward on this order, or takes it back off. */
    fun onDisplayReward(rewardId: String, paid: Boolean) = _state.update {
        it.copy(order = it.order.copy(promotions = it.order.promotions.withDisplayReward(rewardId, paid)))
    }

    fun onRemoveManualPromotion(promotionId: String) = _state.update {
        it.copy(
            order = it.order.copy(
                promotions = it.order.promotions.withoutManual(promotionId),
            ),
        )
    }

    /** Null is the outlet itself. */
    fun onShipAddress(addressId: String?) = _state.update {
        it.copy(order = it.order.copy(shipAddressId = addressId))
    }

    /** CTKM lựa chọn: the rep takes [sequenceId] for this group instead of the default. */
    fun onProposalPick(proposalId: String, sequenceId: String) = _state.update {
        it.copy(order = it.order.copy(promotions = it.order.promotions.withProposalPick(proposalId, sequenceId)))
    }

    fun onPromotionChoice(choice: PromotionChoice) = _state.update {
        it.copy(order = it.order.copy(promotions = it.order.promotions.withChoice(choice)))
    }

    private fun lineFor(product: PricedProduct, unit: PricedUnit, qty: Int) = OrderLine(
        productId = product.product.id,
        productCode = product.product.code,
        productName = product.product.name,
        uomCode = unit.unit.uomCode,
        uomName = unit.unit.uomName,
        conversionRate = unit.unit.conversionRate,
        qty = qty,
        unitPrice = unit.price,
        vatBasisPoints = product.product.vatBasisPoints,
    )
}

/** 0.5 -> "0,5", 2.0 -> "2": a case count as the rep reads it. */
private fun cases(value: Double): String =
    java.text.DecimalFormat("#,##0.##", java.text.DecimalFormatSymbols(java.util.Locale("vi", "VN"))).format(value)
