package com.tinhcd.myesalessfa.data.remote.dto

import kotlinx.serialization.Serializable

/** POST display-ai-score: the display to score, photos included. */
@Serializable
data class AiScoreRequestDto(
    val visitId: String,
    val programId: String,
    val levelId: String,
    /** "vi" or "en": the language the summary and the issues come back in. */
    val language: String,
    val photos: List<AiPhotoDto>,
)

/** One photo, as base64 of a JPEG small enough to send from a shop doorway. */
@Serializable
data class AiPhotoDto(
    val mimeType: String,
    val data: String,
)

/** The model's reading, recorded by the server under [id]. */
@Serializable
data class AiScoreDto(
    val id: String,
    val countedFaces: Int,
    val achieved: Boolean,
    val confidence: String,
    val summary: String = "",
    val issues: List<String> = emptyList(),
)
