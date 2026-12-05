package com.tinhcd.myesalessfa.data.repository

import com.tinhcd.myesalessfa.data.remote.dto.CartItemDto
import com.tinhcd.myesalessfa.data.remote.dto.CartPayload
import com.tinhcd.myesalessfa.data.remote.dto.OrderDisplayRewardPayload
import com.tinhcd.myesalessfa.data.remote.dto.OrderLinePayload
import com.tinhcd.myesalessfa.data.remote.dto.OrderManualPromotionPayload
import com.tinhcd.myesalessfa.data.remote.dto.OrderPayload
import com.tinhcd.myesalessfa.data.remote.dto.OrderPromotionChoicePayload
import com.tinhcd.myesalessfa.data.remote.dto.PromotionsLineDto
import com.tinhcd.myesalessfa.data.remote.dto.PromotionsRequest
import com.tinhcd.myesalessfa.data.remote.http.orThrow
import com.tinhcd.myesalessfa.data.remote.service.OrderService
import com.tinhcd.myesalessfa.domain.DataResult
import com.tinhcd.myesalessfa.domain.model.CartLine
import com.tinhcd.myesalessfa.domain.model.DisplayRewardDue
import com.tinhcd.myesalessfa.domain.model.DisplayRewardType
import com.tinhcd.myesalessfa.domain.model.DraftOrder
import com.tinhcd.myesalessfa.domain.model.EarnedPromotion
import com.tinhcd.myesalessfa.domain.model.LevelCapCut
import com.tinhcd.myesalessfa.domain.model.ManualPromotion
import com.tinhcd.myesalessfa.domain.model.ManualPromotionItem
import com.tinhcd.myesalessfa.domain.model.ManualPromotionType
import com.tinhcd.myesalessfa.domain.model.OutOfBudgetPromotion
import com.tinhcd.myesalessfa.domain.model.PromotionGift
import com.tinhcd.myesalessfa.domain.model.PromotionReward
import com.tinhcd.myesalessfa.domain.model.PromotionScope
import com.tinhcd.myesalessfa.domain.model.PromotionSuggestion
import com.tinhcd.myesalessfa.domain.model.PromotionSummary
import com.tinhcd.myesalessfa.domain.model.ShipAddress
import com.tinhcd.myesalessfa.domain.model.SuggestionReward
import com.tinhcd.myesalessfa.domain.repository.OrderRepository
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * `/submit-order` forwards to the `submit_order` database function, which prices the
 * order, writes the header and lines, and records the `take_order` step in one
 * transaction. Doing that from the client would mean three round trips that can each
 * fail separately, leaving an order with no lines or a step marked done for an order
 * that never landed.
 */
@Singleton
class OrderRepositoryImpl @Inject constructor(
    private val service: OrderService,
) : OrderRepository {

    override suspend fun shipAddresses(customerId: String): DataResult<List<ShipAddress>> = try {
        DataResult.Success(
            service.shipAddresses(customerId).orThrow().addresses.map {
                ShipAddress(
                    id = it.id,
                    code = it.code,
                    recipient = it.recipient,
                    phone = it.phone,
                    address = it.address,
                    taxCode = it.taxCode,
                    isDefault = it.isDefault,
                )
            },
        )
    } catch (e: Exception) {
        DataResult.Failure(e.toAppError())
    }

    override suspend fun submit(order: DraftOrder): DataResult<Unit> = try {
        service.submitOrder(
            OrderPayload(
                // The draft's own id, minted once when the basket was opened. It
                // is the key `submit_order` conflicts on, so a retry after a
                // timeout that in fact succeeded books nothing twice — which a
                // fresh UUID per call, as this used to do, could not deliver.
                id = order.id,
                visitId = order.visitId,
                // The day the rep agreed it, which is what the server prices against.
                orderDate = LocalDate.now().toString(),
                note = order.note.trim().ifBlank { null },
                clientTotalAmount = order.totalAmount,
                clientCreatedAt = OffsetDateTime.now(ZoneOffset.UTC).toString(),
                shipAddressId = order.shipAddressId,
                lines = order.lines.mapIndexed { index, line ->
                    OrderLinePayload(
                        lineNo = index + 1,
                        productId = line.productId,
                        uomCode = line.uomCode,
                        qty = line.qty,
                    )
                },
                // Only the rules the rep actually answered. The server recomputes
                // every rule and every amount around these.
                promotions = order.promotions.choices.values.map { choice ->
                    OrderPromotionChoicePayload(
                        sequenceId = choice.sequenceId,
                        takeAmount = choice.takeAmount,
                        freeProductId = choice.freeProductId,
                        freeUomCode = choice.freeUomCode,
                    )
                },
                // CTKM lựa chọn: the rule taken in each group, so the server runs
                // that one alone and books it.
                proposalPicks = order.promotions.takenInGroups,
                displayRewards = order.promotions.paidDisplayRewards.map { OrderDisplayRewardPayload(it) },
                // What the rep gave by hand. The server reads each entry's own
                // value from the catalogue; only an editable one honours a number.
                manualPromotions = order.promotions.appliedManual.values.map { applied ->
                    OrderManualPromotionPayload(
                        promotionId = applied.promotionId,
                        amount = applied.amount,
                    )
                },
            ),
        ).orThrow()
        DataResult.Success(Unit)
    } catch (e: Exception) {
        DataResult.Failure(e.toAppError())
    }

    override suspend fun cart(customerId: String): DataResult<List<CartLine>> = try {
        DataResult.Success(
            service.cart(customerId).items.map { CartLine(it.productId, it.uomCode, it.qty) },
        )
    } catch (e: Exception) {
        DataResult.Failure(e.toAppError())
    }

    override suspend fun saveCart(
        customerId: String,
        lines: List<CartLine>,
    ): DataResult<Unit> = try {
        service.saveCart(
            CartPayload(
                customerId = customerId,
                items = lines.map { CartItemDto(it.productId, it.uomCode, it.qty) },
            ),
        ).orThrow()
        DataResult.Success(Unit)
    } catch (e: Exception) {
        DataResult.Failure(e.toAppError())
    }

    override suspend fun promotions(
        customerId: String,
        lines: List<CartLine>,
    ): DataResult<PromotionSummary> = try {
        val body = service.promotions(
            PromotionsRequest(
                customerId = customerId,
                lines = lines.map { PromotionsLineDto(it.productId, it.uomCode, it.qty) },
            ),
        ).orThrow()

        DataResult.Success(
            PromotionSummary(
                orderAmount = body.orderAmount,
                earned = body.earned.map { e ->
                    EarnedPromotion(
                        sequenceId = e.sequenceId,
                        programCode = e.programCode,
                        programName = e.programName,
                        sequenceName = e.sequenceName,
                        scope = PromotionScope.fromWire(e.scope),
                        reward = PromotionReward.fromWire(e.reward),
                        breakId = e.breakId,
                        breakName = e.breakName,
                        portion = e.portion,
                        discountAmount = e.discountAmount,
                        percent = e.percent,
                        needsChoice = e.needsChoice,
                        proposalId = e.proposalId,
                        proposalName = e.proposalName,
                        proposalDescr = e.proposalDescr,
                        isDefault = e.isDefault,
                        gifts = e.freeItems.map { g ->
                            PromotionGift(
                                productId = g.productId,
                                productCode = g.productCode,
                                productName = g.productName,
                                uomCode = g.uomCode,
                                uomName = g.uomName.ifBlank { g.uomCode },
                                qty = g.qty,
                                availableQty = g.availableQty,
                                chosen = g.chosen,
                            )
                        },
                    )
                },
                outOfBudget = body.outOfBudget.map { o ->
                    OutOfBudgetPromotion(
                        sequenceId = o.sequenceId,
                        programName = o.programName,
                        sequenceName = o.sequenceName,
                        budgetName = o.budgetName,
                        breakName = o.breakName,
                    )
                },
                displayRewards = body.displayRewards.map { d ->
                    DisplayRewardDue(
                        rewardId = d.rewardId,
                        programName = d.programName,
                        levelName = d.levelName,
                        type = DisplayRewardType.fromWire(d.rewardType),
                        amountLeft = d.amountLeft,
                        percent = d.percent,
                        productName = d.productName,
                        uomName = d.uomName,
                        qtyLeft = d.qtyLeft,
                    )
                },
                levelCaps = body.levelCaps.map { c ->
                    LevelCapCut(
                        sequenceId = c.sequenceId,
                        breakId = c.breakId,
                        programName = c.programName,
                        breakName = c.breakName,
                        requestedLots = c.requestedLots,
                        grantedLots = c.grantedLots,
                        requestedAmount = c.requestedAmount?.toLong(),
                        grantedAmount = c.grantedAmount?.toLong(),
                        outOfQuota = c.outOfQuota,
                        outOfBudget = c.outOfBudget,
                        outOfStock = c.outOfStock,
                    )
                },
                suggestions = body.suggestions.map { s ->
                    PromotionSuggestion(
                        sequenceId = s.sequenceId,
                        programName = s.programName,
                        sequenceName = s.sequenceName,
                        breakName = s.breakName,
                        scope = PromotionScope.fromWire(s.scope),
                        reward = PromotionReward.fromWire(s.reward),
                        neededQty = s.neededQty,
                        neededAmount = s.neededAmount,
                        productName = s.productName,
                        uomCode = s.uomCode,
                        rewardAmount = s.rewardAmount.toLong(),
                        rewardItems = s.rewardItems.map { r ->
                            SuggestionReward(r.productName, r.uomCode, r.qty)
                        },
                    )
                },
            ),
        )
    } catch (e: Exception) {
        DataResult.Failure(e.toAppError())
    }

    override suspend fun manualPromotions(
        customerId: String,
    ): DataResult<List<ManualPromotion>> = try {
        DataResult.Success(
            service.manualPromotions(customerId).orThrow().promotions.map { m ->
                ManualPromotion(
                    id = m.promotionId,
                    code = m.code,
                    name = m.name,
                    type = ManualPromotionType.fromWire(m.promoType),
                    value = m.value.toLong(),
                    allowEdit = m.allowEdit,
                    items = m.items.map { i ->
                        ManualPromotionItem(i.productName, i.uomName, i.qty)
                    },
                )
            },
        )
    } catch (e: Exception) {
        DataResult.Failure(e.toAppError())
    }
}
