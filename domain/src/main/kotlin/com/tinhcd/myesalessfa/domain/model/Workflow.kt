package com.tinhcd.myesalessfa.domain.model

/**
 * One configured step of the in-call workflow, as head office defined it.
 *
 * The client does not know the list ahead of time — it renders whatever
 * `sales_step` returns. Adding a step to a market is a data change, not a
 * release, which is the single most valuable property of the legacy design and
 * the reason it is preserved here.
 */
data class SalesStep(
    val formId: String,
    val order: Int,
    val titleKey: String,
    val isRequired: Boolean,
    /** Flattened from the server's jsonb, e.g. {"photo_min": "1"}. */
    val config: Map<String, String> = emptyMap(),
) {
    /**
     * Config arrives as strings whatever the jsonb type was, and head office can
     * type anything into it. A missing or unparseable value falls back to
     * [default] rather than stranding a rep mid-visit over a typo in a setting.
     */
    fun configInt(key: String, default: Int = 0): Int =
        config[key]?.trim()?.toIntOrNull() ?: default

    fun configBoolean(key: String, default: Boolean = false): Boolean =
        when (config[key]?.trim()?.lowercase()) {
            "true", "1", "yes" -> true
            "false", "0", "no" -> false
            else -> default
        }
}

/** Config keys this build understands. Unknown keys are simply ignored. */
object StepConfig {
    /** Minimum characters a free-text step will accept. */
    const val NOTE_MIN_LENGTH = "note_min_length"

    /**
     * Minimum photos a step requires. `submit_display_audit` reads the same key, so
     * the client refuses exactly what the server would refuse.
     */
    const val PHOTO_MIN = "photo_min"

    /**
     * Most photos a step will take, the legacy's `DISPLAY_IMAGE`.
     *
     * A ceiling rather than a suggestion: these upload over a phone connection in
     * a shop doorway, and there is no reading of a display that forty photographs
     * of it improves.
     */
    const val PHOTO_MAX = "photo_max"

    /**
     * Whether a step offers voice recording. The seed has claimed this for `feedback`
     * since the workflow was first built and nothing read it — a config key no build
     * honours is a promise the data is making on the app's behalf.
     */
    const val ALLOW_AUDIO = "allow_audio"

    /**
     * How long one recording may run, and how long every recording on a step may run
     * together. The legacy's SALES_RECORD_TIME_FILE and SALES_RECORD_MAX_REALTIME,
     * which it holds in minutes; these are seconds, because a shop conversation is
     * measured in seconds and a minute is a clumsy unit to cap one at.
     */

    /**
     * How many characters a lot number has. The legacy hard-codes eight
     * (`input_lot_num_then_eght`); a market whose lots are ten is a settings
     * change rather than a build.
     */
    const val LOT_NO_LENGTH = "lot_no_length"

    const val AUDIO_MAX_SECONDS = "audio_max_seconds"
    const val AUDIO_TOTAL_SECONDS = "audio_total_seconds"
}

/**
 * Steps this build of the app can actually render.
 *
 * The server may enable steps a released app has never heard of — that is the
 * price of a data-driven workflow. Naming them here in one place keeps the
 * "can we show this?" question out of both the data layer and the UI, and lets
 * the check-out rule avoid blocking on a screen that does not exist.
 */
object SupportedSteps {
    const val OUTSIDE_CHECKING = "outside_checking"
    const val STOCK_OUTLET = "stock_outlet"
    const val STOCK_OUT_DATE = "stock_out_date"
    const val TAKE_ORDER = "take_order"
    const val DISPLAY_REMARK = "display_remark"
    const val POSM_STATUS = "posm_status"
    const val MARKET_INFO = "market_info"
    const val FEEDBACK = "feedback"

    /**
     * The questionnaire steps, which all share one screen. A step added here needs no
     * new screen — only a `survey_type` row naming its form id.
     *
     * POSM used to be one of them and is not: it turned out to be an asset check
     * rather than a questionnaire, and it now has a screen of its own.
     */
    val surveyFormIds: Set<String> = setOf(MARKET_INFO)

    val formIds: Set<String> = setOf(
        OUTSIDE_CHECKING,
        STOCK_OUTLET,
        STOCK_OUT_DATE,
        TAKE_ORDER,
        DISPLAY_REMARK,
        POSM_STATUS,
        FEEDBACK,
    ) + surveyFormIds
}

data class WorkflowStep(
    val step: SalesStep,
    /** Resolved through the translation table; falls back to the raw key. */
    val title: String,
    val completedAtEpochMs: Long?,
    /** False for steps that exist in config but have no screen yet. */
    val implemented: Boolean,
    /**
     * The step that has to happen first, when it has not happened yet. Null once
     * the prerequisite is done, or when there never was one.
     */
    val waitingOn: WaitingOn? = null,
) {
    val isDone: Boolean get() = completedAtEpochMs != null

    /** Whether the rep can open this step right now. */
    val canOpen: Boolean get() = implemented && waitingOn == null
}

/** The unmet prerequisite of a step, named so the UI can say which one. */
data class WaitingOn(
    val formId: String,
    val title: String,
)

data class VisitWorkflow(
    val visitId: String,
    val steps: List<WorkflowStep>,
) {
    /**
     * Required steps still outstanding. Steps with no screen yet are excluded:
     * blocking a rep on something the app cannot even show them would strand
     * them mid-visit with no way out.
     */
    val blockingSteps: List<WorkflowStep>
        get() = steps.filter { it.step.isRequired && it.implemented && !it.isDone }

    val canCheckOut: Boolean get() = blockingSteps.isEmpty()

    val doneCount: Int get() = steps.count { it.isDone }
}

/** A step the server has recorded as done. */
data class StepCompletion(
    val visitId: String,
    val formId: String,
    val atEpochMs: Long,
)

/**
 * Builds the model the in-call screen renders from the configured step list and
 * everything known about what the rep has finished.
 *
 * This lives in the domain rather than the data layer because the interesting
 * parts are rules, not plumbing: completions for other visits must not leak in,
 * a step redone counts at its latest time rather than its first, and the
 * server's order field decides the sequence — not whatever order rows arrived
 * in.
 */
fun assembleWorkflow(
    visitId: String,
    definition: List<SalesStep>,
    completions: List<StepCompletion>,
    titleOf: (SalesStep) -> String,
    /**
     * Step form id -> the form id that must be completed before it opens. Used
     * for rules like "count the shelves before you write the order".
     */
    prerequisites: Map<String, String> = emptyMap(),
): VisitWorkflow {
    // Latest wins, so a step redone during the visit counts at the time of the
    // redo rather than the first attempt.
    val completedAt: Map<String, Long> = completions
        .filter { it.visitId == visitId }
        .groupBy { it.formId }
        .mapValues { (_, records) -> records.maxOf { it.atEpochMs } }

    val byFormId = definition.associateBy { it.formId }

    fun waitingOn(step: SalesStep): WaitingOn? {
        val requiredId = prerequisites[step.formId] ?: return null
        if (completedAt.containsKey(requiredId)) return null
        // A prerequisite the server never configured, or that this build cannot
        // render, must not close the step behind it. Holding an order back for a
        // count the app cannot even take would leave the rep unable to sell.
        val required = byFormId[requiredId] ?: return null
        if (requiredId !in SupportedSteps.formIds) return null
        return WaitingOn(formId = requiredId, title = titleOf(required))
    }

    return VisitWorkflow(
        visitId = visitId,
        steps = definition
            .sortedBy { it.order }
            .map { step ->
                WorkflowStep(
                    step = step,
                    title = titleOf(step),
                    completedAtEpochMs = completedAt[step.formId],
                    implemented = step.formId in SupportedSteps.formIds,
                    waitingOn = waitingOn(step),
                )
            },
    )
}
