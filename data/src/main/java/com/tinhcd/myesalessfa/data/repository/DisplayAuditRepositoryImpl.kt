package com.tinhcd.myesalessfa.data.repository

import com.tinhcd.myesalessfa.data.remote.ai.AiPhotoEncoder
import com.tinhcd.myesalessfa.data.remote.dto.AiPhotoDto
import com.tinhcd.myesalessfa.data.remote.dto.AiScoreRequestDto
import com.tinhcd.myesalessfa.data.remote.dto.AuditPhotoPayload
import com.tinhcd.myesalessfa.data.remote.dto.DisplayAuditPayload
import com.tinhcd.myesalessfa.data.remote.dto.DisplayRegistrationPayload
import com.tinhcd.myesalessfa.data.remote.http.PostgrestException
import com.tinhcd.myesalessfa.data.remote.http.orThrow
import com.tinhcd.myesalessfa.data.remote.service.DisplayAuditService
import com.tinhcd.myesalessfa.data.remote.storage.PhotoUploader
import com.tinhcd.myesalessfa.data.session.SessionStore
import com.tinhcd.myesalessfa.domain.AppError
import com.tinhcd.myesalessfa.domain.DataResult
import com.tinhcd.myesalessfa.domain.model.AiConfidence
import com.tinhcd.myesalessfa.domain.model.AiDisplayScore
import com.tinhcd.myesalessfa.domain.model.DisplayLevelItem
import com.tinhcd.myesalessfa.domain.model.DisplayLevelOffer
import com.tinhcd.myesalessfa.domain.model.DisplayProgram
import com.tinhcd.myesalessfa.domain.model.DisplayProgramOffer
import com.tinhcd.myesalessfa.domain.model.DisplaySampleImage
import com.tinhcd.myesalessfa.domain.model.DraftDisplayAudit
import com.tinhcd.myesalessfa.domain.repository.DisplayAuditRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bytes first, then the row.
 *
 * The order matters and is not interchangeable. `submit_display_audit` verifies that
 * every storage path it is given actually exists, so writing the row first would
 * simply be refused — which is the point. Storage and the database are separate
 * systems, and this sequence is what makes "the row exists" mean "the photo exists".
 */
@Singleton
class DisplayAuditRepositoryImpl @Inject constructor(
    private val service: DisplayAuditService,
    private val uploader: PhotoUploader,
    private val session: SessionStore,
    private val aiPhotos: AiPhotoEncoder,
) : DisplayAuditRepository {

    override suspend fun programs(
        customerId: String,
        visitId: String,
    ): DataResult<List<DisplayProgram>> = try {
        val body = service.programs(customerId, visitId).orThrow()
        DataResult.Success(
            body.programs.map {
                DisplayProgram(
                    programId = it.programId,
                    programCode = it.programCode,
                    programName = it.programName,
                    specification = it.specification,
                    levelId = it.levelId,
                    levelName = it.levelName,
                    requiredFaces = it.requiredFaces,
                    bonusAmount = it.bonusAmount,
                    registered = it.registered,
                    registrationStatus = it.registrationStatus,
                    countedFaces = it.countedFaces,
                    achieved = it.achieved,
                    photoCount = it.photoCount,
                    sampleImages = it.sampleImages.map { image ->
                        DisplaySampleImage(
                            imageUrl = image.imageUrl,
                            caption = image.caption,
                        )
                    },
                    requiredItems = it.requiredItems.map { item ->
                        DisplayLevelItem(
                            productId = item.productId,
                            productCode = item.productCode,
                            productName = item.productName,
                            qty = item.qty,
                            unitName = item.unitName,
                            isRequired = item.isRequired,
                        )
                    },
                )
            },
        )
    } catch (e: Exception) {
        DataResult.Failure(e.toAppError())
    }

    override suspend fun submit(audit: DraftDisplayAudit): DataResult<Unit> = try {
        // The rep owns the storage folder the policies authorise on, so without a
        // session there is no path to upload to. Failing here beats uploading
        // somewhere unowned.
        val salespersonId = session.current.value?.id
            ?: error("no signed-in salesperson to attribute the photos to")

        val uploaded = audit.photos.map { photo ->
            AuditPhotoPayload(
                storagePath = uploader.upload(
                    salespersonId = salespersonId,
                    visitId = audit.visitId,
                    localPath = photo.localPath,
                ),
                takenAt = Instant.ofEpochMilli(photo.takenAtEpochMs)
                    .atOffset(ZoneOffset.UTC).toString(),
                lat = photo.lat,
                lng = photo.lng,
                fileSize = photo.sizeBytes,
            )
        }

        service.submitDisplayAudit(
            DisplayAuditPayload(
                // The idempotency key `submit_display_audit` conflicts on, so a
                // retry after a timeout that in fact succeeded does not delete and
                // rewrite the audit.
                id = UUID.randomUUID().toString(),
                visitId = audit.visitId,
                auditDate = LocalDate.now().toString(),
                note = audit.note.trim().ifBlank { null },
                clientCreatedAt = OffsetDateTime.now(ZoneOffset.UTC).toString(),
                photos = uploaded,
                // Null together when there is no programme, which is exactly what
                // `submit_display_audit` requires of the pair.
                programId = audit.program?.programId,
                levelId = audit.program?.levelId,
                countedFaces = audit.countedFaces,
                achieved = audit.achieved,
                aiScoreId = audit.aiScore?.id,
            ),
        ).orThrow()

        // Only now, and from the draft rather than the payload: the payload carries
        // storage object names, not paths on this device. Deleting earlier would
        // leave a failed submit with nothing to re-upload.
        audit.photos.forEach { uploader.deleteLocal(it.localPath) }

        DataResult.Success(Unit)
    } catch (e: Exception) {
        DataResult.Failure(e.toAppError())
    }

    override suspend fun scoreWithAi(
        audit: DraftDisplayAudit,
        language: String,
    ): DataResult<AiDisplayScore> = try {
        val program = checkNotNull(audit.program) { "only a programme's display is scored" }
        // Decoded and re-encoded off the main thread: six photos are a noticeable
        // fraction of a second on a budget phone.
        val photos = withContext(Dispatchers.Default) {
            audit.photos.map { AiPhotoDto(mimeType = "image/jpeg", data = aiPhotos.encode(it.localPath)) }
        }
        val dto = service.scoreWithAi(
            AiScoreRequestDto(
                visitId = audit.visitId,
                programId = program.programId,
                levelId = program.levelId,
                language = language,
                photos = photos,
            ),
        ).orThrow()
        DataResult.Success(
            AiDisplayScore(
                id = dto.id,
                countedFaces = dto.countedFaces,
                achieved = dto.achieved,
                confidence = when (dto.confidence) {
                    "high" -> AiConfidence.HIGH
                    "medium" -> AiConfidence.MEDIUM
                    else -> AiConfidence.LOW
                },
                summary = dto.summary,
                issues = dto.issues,
            ),
        )
    } catch (e: PostgrestException) {
        // The status says what kind of trouble it is (off, used up, busy), which
        // the screen words differently.
        DataResult.Failure(AppError.Server(e.status, e.message))
    } catch (e: Exception) {
        DataResult.Failure(e.toAppError())
    }

    override suspend fun openPrograms(
        customerId: String,
    ): DataResult<List<DisplayProgramOffer>> = try {
        val body = service.openPrograms(customerId).orThrow()
        DataResult.Success(
            body.programs.map { p ->
                DisplayProgramOffer(
                    programId = p.programId,
                    programCode = p.programCode,
                    programName = p.programName,
                    specification = p.specification,
                    regisFromDate = p.regisFromDate,
                    regisToDate = p.regisToDate,
                    levels = p.levels.map { lv ->
                        DisplayLevelOffer(
                            levelId = lv.levelId,
                            levelCode = lv.levelCode,
                            levelName = lv.levelName,
                            requiredFaces = lv.requiredFaces,
                            bonusAmount = lv.bonusAmount,
                            slotsLeft = lv.slotsLeft,
                        )
                    },
                )
            },
        )
    } catch (e: Exception) {
        DataResult.Failure(e.toAppError())
    }

    override suspend fun register(
        visitId: String,
        programId: String,
        levelId: String,
    ): DataResult<Unit> = try {
        service.register(
            DisplayRegistrationPayload(
                visitId = visitId,
                programId = programId,
                levelId = levelId,
            ),
        ).orThrow()
        DataResult.Success(Unit)
    } catch (e: Exception) {
        DataResult.Failure(e.toAppError())
    }
}
