package com.tinhcd.myesalessfa.data.remote

import com.tinhcd.myesalessfa.data.di.NetworkModule
import com.tinhcd.myesalessfa.data.remote.dto.NewVisitDto
import com.tinhcd.myesalessfa.data.remote.dto.WorkDayPunchDto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The mock-location mark goes out under the names submit-visit and
 * submit-work-day read (check_in_mock, mock_location), with the JSON the app's
 * Retrofit uses; a renamed field on either side would drop it silently.
 */
class MockLocationFlagTest {

    private val json: Json = NetworkModule.provideJson()

    private inline fun <reified T> T.sent(): JsonObject = json.parseToJsonElement(json.encodeToString(this)).jsonObject

    private fun visit(mock: Boolean) = NewVisitDto(
        customerId = "c1", salespersonId = "s1", branchId = "b1", visitDate = "2026-12-08", status = "in_progress",
        checkInAt = "2026-12-08T02:00:00Z", checkInLat = 10.77, checkInLng = 106.7, checkInMock = mock,
    )

    private fun punch(mock: Boolean) = WorkDayPunchDto(
        type = "check_in", workDate = "2026-12-08", happenedAt = "2026-12-08T01:00:00Z", mockLocation = mock,
    )

    @Test
    fun `a check-in from a mocked fix says so`() {
        assertEquals(true, visit(mock = true).sent()["check_in_mock"]?.jsonPrimitive?.boolean)
        assertEquals(false, visit(mock = false).sent()["check_in_mock"]?.jsonPrimitive?.boolean)
    }

    @Test
    fun `a punch from a mocked fix says so`() {
        assertEquals(true, punch(mock = true).sent()["mock_location"]?.jsonPrimitive?.boolean)
        assertEquals(false, punch(mock = false).sent()["mock_location"]?.jsonPrimitive?.boolean)
    }
}
