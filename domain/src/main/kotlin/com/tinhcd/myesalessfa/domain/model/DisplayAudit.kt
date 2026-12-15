package com.tinhcd.myesalessfa.domain.model

/**
 * The display audit: photographic evidence of how the brand is displayed.
 *
 * The photo is the point. A note without a picture is an opinion; with a picture it
 * is something head office can act on. That is why the step's `photo_min` config is
 * enforced here as well as inside `submit_display_audit` — the client refuses to
 * submit what the server would reject, so the rep finds out while still standing in
 * front of the shelf rather than after the upload has failed somewhere else.
 */
data class AuditPhoto(
    /** Absolute path on the device. Uploaded, then replaced by a storage path. */
    val localPath: String,
    val takenAtEpochMs: Long,
    val lat: Double? = null,
    val lng: Double? = null,
    val sizeBytes: Long = 0,
)

data class DraftDisplayAudit(
    val visitId: String,
    val customerId: String,
    val photos: List<AuditPhoto> = emptyList(),
    val note: String = "",
    /**
     * From the step's own `photo_min`. One rather than zero when the server has not
     * configured it: this step exists to produce a picture.
     */
    val photoMin: Int = 1,
    /**
     * From the step's `photo_max`, the legacy's `DISPLAY_IMAGE`, whose default is
     * six. A ceiling matters more than it looks: every photo is uploaded from a
     * shop doorway, and nothing about a display is better understood from the
     * fortieth picture of it.
     */
    val photoMax: Int = 6,
    /**
     * The programme being scored, absent for the plain photo record a market with
     * no display programmes still gets.
     */
    val program: DisplayProgram? = null,
    /** FaceRemark: facings the rep counted on the shelf. */
    val countedFaces: Int? = null,
    /** Evaluate: the rep's own yes or no, deliberately not derived from the count. */
    val achieved: Boolean? = null,
    /**
     * What the model made of these photos, if the rep asked. A suggestion only:
     * [countedFaces] and [achieved] stay the rep's, and the audit carries the
     * scoring beside them. Cleared whenever the photos change, since it was an
     * answer about the old ones.
     */
    val aiScore: AiDisplayScore? = null,
) {
    val photoCount: Int get() = photos.size

    /** Photos still needed before this can be submitted. */
    val photosStillNeeded: Int get() = (photoMin - photoCount).coerceAtLeast(0)

    /** False once the ceiling is reached, which is when the camera stops offering. */
    val canAddPhoto: Boolean get() = photoCount < photoMax

    /**
     * A scored programme needs its answer as well as its pictures. Without the
     * verdict the row would say a display was inspected and nothing about whether
     * it passed, which is the one thing the programme exists to record.
     */
    val canSubmit: Boolean
        get() = photosStillNeeded == 0 &&
            (program == null || (countedFaces != null && achieved != null))

    /** Total bytes queued for upload, which is what the rep is waiting on. */
    val totalSizeBytes: Long get() = photos.sumOf { it.sizeBytes }

    /** Ignored once the ceiling is reached, so no path can slip past it. */
    fun withPhoto(photo: AuditPhoto): DraftDisplayAudit =
        if (canAddPhoto) copy(photos = photos + photo, aiScore = null) else this

    /**
     * Removes a photo the rep rejected. Matched on path because that is what
     * identifies a file on the device — two shots of the same shelf are different
     * photos and both may legitimately be kept.
     */
    fun withoutPhoto(localPath: String): DraftDisplayAudit {
        val kept = photos.filterNot { it.localPath == localPath }
        return if (kept.size == photos.size) this else copy(photos = kept, aiScore = null)
    }
}

/**
 * A model's reading of a display: the facings it counted, whether it thinks the
 * level is met, how sure it is, and why, in the rep's language. [id] is the
 * server's record of it, which the audit carries.
 */
data class AiDisplayScore(
    val id: String,
    val countedFaces: Int,
    val achieved: Boolean,
    val confidence: AiConfidence,
    val summary: String,
    val issues: List<String>,
)

enum class AiConfidence { LOW, MEDIUM, HIGH }

/**
 * One display programme this outlet is audited on today.
 *
 * The level's [requiredFaces] is the whole point of the step. Without it the rep
 * is photographing a shelf; with it they are checking a commitment — the outlet
 * signed up for so many facings, and either they are there or they are not.
 */
data class DisplayProgram(
    val programId: String,
    val programCode: String,
    val programName: String,
    val specification: String?,
    val levelId: String,
    val levelName: String,
    /** NumSurface: facings the registered level is worth. */
    val requiredFaces: Int,
    /** Bonus in dong, zero for a programme that pays in something else. */
    val bonusAmount: Long,
    /**
     * False for a programme open to every outlet on the route. The rep still
     * audits it; there is simply no signup behind it.
     */
    val registered: Boolean,
    /** 'pending' while head office has not ruled on the signup. Null when open. */
    val registrationStatus: String?,
    /** What this visit already recorded, absent until the rep scores it. */
    val countedFaces: Int? = null,
    val achieved: Boolean? = null,
    val photoCount: Int = 0,
    /**
     * What the shelf is supposed to look like — the six DisplayImage columns
     * OM_TDisplayLevel carries, without the six.
     *
     * The rep is being asked to judge a display against a standard; showing them
     * the standard is the difference between a judgement and a guess.
     */
    val sampleImages: List<DisplaySampleImage> = emptyList(),
    /**
     * OM_TDisplayLevelInvt: which products the level wants on that shelf and how
     * many of each. "Twelve facings" says nothing about twelve facings of what.
     */
    val requiredItems: List<DisplayLevelItem> = emptyList(),
) {
    /** Scored on this visit. The legacy's IsDone, per programme. */
    val isScored: Boolean get() = achieved != null

    val isPending: Boolean get() = registrationStatus == "pending"

    /**
     * Facings short of the level's target, or zero once it is met.
     *
     * Advisory only: [achieved] is the rep's own answer and is not derived from
     * it. A display can miss the count and still be built to specification, or
     * hit it with the wrong products — which is why the legacy dialog asks for
     * both and its authors left the derivation commented out.
     */
    fun shortfall(counted: Int): Int = (requiredFaces - counted).coerceAtLeast(0)
}

/** One of head office's reference photographs for a level. */
data class DisplaySampleImage(
    val imageUrl: String,
    val caption: String?,
)

/**
 * One line of what a level wants on the shelf.
 *
 * Optional lines exist because a level often names more products than it needs
 * facings for: any of them may make the count up, and a required line has to be
 * there whatever else is.
 */
data class DisplayLevelItem(
    val productId: String,
    val productCode: String,
    val productName: String,
    val qty: Int,
    val unitName: String,
    val isRequired: Boolean,
)

// -----------------------------------------------------------------------------
// Đăng ký chương trình
// -----------------------------------------------------------------------------

/**
 * One level an outlet may be signed up at, with what the rep has left to give.
 *
 * [slotsLeft] is null when head office allocated this rep no ceiling for the
 * level, which the legacy reads as unlimited rather than as none — a programme
 * with no budget row is one nobody is rationing.
 */
data class DisplayLevelOffer(
    val levelId: String,
    val levelCode: String,
    val levelName: String,
    val requiredFaces: Int,
    val bonusAmount: Long,
    val slotsLeft: Int?,
) {
    /** False only where a ceiling exists and is spent. */
    val available: Boolean get() = slotsLeft == null || slotsLeft > 0
}

/**
 * A programme this outlet is not in yet and could join today.
 *
 * The registration window is the programme's own, which is not the window the
 * display is audited in: head office closes signups weeks before a programme
 * ends, so an outlet can be inside a running programme's dates and still be too
 * late to join it.
 */
data class DisplayProgramOffer(
    val programId: String,
    val programCode: String,
    val programName: String,
    val specification: String?,
    val regisFromDate: String?,
    val regisToDate: String?,
    val levels: List<DisplayLevelOffer>,
) {
    /** Nothing left to give at any level: the programme is shown, not offered. */
    val anyAvailable: Boolean get() = levels.any { it.available }
}
