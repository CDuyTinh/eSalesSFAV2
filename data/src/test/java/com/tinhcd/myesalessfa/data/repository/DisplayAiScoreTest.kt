package com.tinhcd.myesalessfa.data.repository

import com.tinhcd.myesalessfa.data.remote.ai.AiPhotoEncoder
import com.tinhcd.myesalessfa.data.remote.service.DisplayAuditService
import com.tinhcd.myesalessfa.data.remote.storage.PhotoUploader
import com.tinhcd.myesalessfa.data.session.SessionStore
import com.tinhcd.myesalessfa.domain.AppError
import com.tinhcd.myesalessfa.domain.DataResult
import com.tinhcd.myesalessfa.domain.model.AiConfidence
import com.tinhcd.myesalessfa.domain.model.AiDisplayScore
import com.tinhcd.myesalessfa.domain.model.AuditPhoto
import com.tinhcd.myesalessfa.domain.model.DisplayProgram
import com.tinhcd.myesalessfa.domain.model.DraftDisplayAudit
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType.Companion.toMediaType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * display-ai-score through the repository: what the request carries, how the
 * answer becomes an [AiDisplayScore], and how the function's refusals reach the
 * screen as statuses it can word.
 */
class DisplayAiScoreTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: DisplayAuditRepositoryImpl

    private val program = DisplayProgram(
        programId = "p1",
        programCode = "TB2609",
        programName = "Trưng bày nước ngọt",
        specification = null,
        levelId = "l1",
        levelName = "Mức B",
        requiredFaces = 12,
        bonusAmount = 0,
        registered = true,
        registrationStatus = "approved",
    )

    private val audit = DraftDisplayAudit(
        visitId = "v1",
        customerId = "c1",
        program = program,
        photos = listOf(
            AuditPhoto(localPath = "/shelf-1.jpg", takenAtEpochMs = 0),
            AuditPhoto(localPath = "/shelf-2.jpg", takenAtEpochMs = 0),
        ),
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }
        val service = Retrofit.Builder()
            .baseUrl(server.url("/functions/v1/"))
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(DisplayAuditService::class.java)
        // The real encoder needs Android's bitmap decoder; what it does is tested by
        // looking at the request, not by decoding a JPEG here.
        val encoder = mockk<AiPhotoEncoder> { every { encode(any()) } answers { "base64:${firstArg<String>()}" } }
        repository = DisplayAuditRepositoryImpl(service, mockk<PhotoUploader>(), SessionStore(), encoder)
    }

    @After
    fun tearDown() = server.close()

    private fun enqueue(code: Int, body: String) = server.enqueue(
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build(),
    )

    @Test
    fun `the photos go with the visit, the programme, the level and the rep's language`() = runTest {
        enqueue(
            200,
            """{"id":"s1","countedFaces":11,"achieved":false,"confidence":"medium",
                "summary":"Thiếu một mặt","issues":["Thiếu 1 mặt Cola"]}""",
        )

        val result = repository.scoreWithAi(audit, "vi")

        assertEquals(
            DataResult.Success(
                AiDisplayScore(
                    id = "s1",
                    countedFaces = 11,
                    achieved = false,
                    confidence = AiConfidence.MEDIUM,
                    summary = "Thiếu một mặt",
                    issues = listOf("Thiếu 1 mặt Cola"),
                ),
            ),
            result,
        )
        val request = server.takeRequest()
        assertEquals("/functions/v1/display-ai-score", request.url.encodedPath)
        val sent = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
        assertEquals("v1", sent["visitId"]!!.jsonPrimitive.content)
        assertEquals("p1", sent["programId"]!!.jsonPrimitive.content)
        assertEquals("l1", sent["levelId"]!!.jsonPrimitive.content)
        assertEquals("vi", sent["language"]!!.jsonPrimitive.content)
        val photos = sent["photos"]!!.jsonArray.map { it.jsonObject }
        assertEquals(2, photos.size)
        assertEquals("image/jpeg", photos[0]["mimeType"]!!.jsonPrimitive.content)
        assertEquals("base64:/shelf-2.jpg", photos[1]["data"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a refusal keeps its status, so the screen can say which it was`() = runTest {
        for (status in listOf(429, 503, 504)) {
            enqueue(status, """{"error":"no"}""")
            val result = repository.scoreWithAi(audit, "en")
            val error = (result as DataResult.Failure).error
            assertEquals(status, (error as AppError.Server).code)
        }
    }

    @Test
    fun `an unknown confidence reads as low rather than failing the answer`() = runTest {
        enqueue(200, """{"id":"s2","countedFaces":12,"achieved":true,"confidence":"certain"}""")
        val score = (repository.scoreWithAi(audit, "vi") as DataResult.Success).data
        assertEquals(AiConfidence.LOW, score.confidence)
        assertEquals(12, score.countedFaces)
        assertEquals(emptyList<String>(), score.issues)
    }
}
