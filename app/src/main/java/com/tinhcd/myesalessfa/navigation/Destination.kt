package com.tinhcd.myesalessfa.navigation

import com.tinhcd.myesalessfa.feature.reports.ReportKind
import com.tinhcd.myesalessfa.feature.workplan.WorkPlanScope
import kotlinx.serialization.Serializable

/**
 * Every destination in the app, as a type.
 *
 * A destination's arguments are its properties, so a screen cannot be opened
 * without the ones it needs or with one of the wrong type, and its ViewModel
 * reads them back with `toRoute()` rather than by a name typed twice. The
 * graph used to be strings ("step/{visitId}/{customerId}/{formId}?…") built in
 * one place and taken apart by name in another.
 *
 * Kinds and scopes travel as their wire codes, not as enums: Navigation finds an
 * enum argument's class by its name, which R8 renames in a release build. The
 * typed constructors below keep callers from writing a code by hand.
 */
sealed interface Destination {

    @Serializable
    data object Login : Destination

    /**
     * Everything after sign-in lives inside the shell. Its tabs are not routes:
     * they are configuration, and the bar is built from whatever the server sent.
     */
    @Serializable
    data object Shell : Destination

    /** Opening and closing the selling day. No argument: it is always today's. */
    @Serializable
    data object WorkDay : Destination

    @Serializable
    data object NewCustomer : Destination

    /** What the rep already filed, and what became of it. */
    @Serializable
    data object CustomerDossier : Destination

    /** Đăng ký chương trình: signing outlets up outside a visit. */
    @Serializable
    data object TradeRegis : Destination

    /** The menu of report types. */
    @Serializable
    data object Reports : Destination

    /** One report, named by its kind's wire code. */
    @Serializable
    data class Report(val kind: String) : Destination {
        constructor(kind: ReportKind) : this(kind.wire)
    }

    @Serializable
    data object Receivables : Destination

    @Serializable
    data object RouteMap : Destination

    @Serializable
    data object Account : Destination

    @Serializable
    data object DailyTarget : Destination

    @Serializable
    data object FocusProducts : Destination

    @Serializable
    data object Promotions : Destination

    @Serializable
    data object SiteStock : Destination

    @Serializable
    data object WorkNotes : Destination

    @Serializable
    data object Notifications : Destination

    /**
     * The plan board. [scope] is which half of the legacy's two menu entries the
     * rep came in through: it picks the opening filter, nothing more.
     */
    @Serializable
    data class WorkPlans(val scope: String = WorkPlanScope.ALL.name) : Destination {
        constructor(scope: WorkPlanScope) : this(scope.name)
    }

    @Serializable
    data object Leave : Destination

    @Serializable
    data class CheckIn(val customerId: String) : Destination

    /**
     * Everything about one outlet: work, details, order history, programmes.
     *
     * The visit is optional because the screen is reachable before check-in.
     * That is most of its value: the credit limit and what the shop took last
     * time are things a rep wants before committing to a visit. Absent, it
     * also hides the work tab.
     */
    @Serializable
    data class Customer(val customerId: String, val visitId: String? = null) : Destination

    /**
     * One step of a visit.
     *
     * The customer travels with the step, not just the visit: take_order prices
     * against the outlet's customer class, and re-deriving it from the visit
     * would be a second round trip inside a screen that already has one.
     * [surveyTypeId] names one questionnaire out of several, which only
     * market_info has: its step opens a list, and the questionnaires on that
     * list come back through this same route with the chosen one named.
     */
    @Serializable
    data class Step(
        val visitId: String,
        val customerId: String,
        val formId: String,
        val surveyTypeId: String? = null,
    ) : Destination
}
