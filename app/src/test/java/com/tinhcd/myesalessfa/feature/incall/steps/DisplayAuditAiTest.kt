package com.tinhcd.myesalessfa.feature.incall.steps

import android.app.Application
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.tinhcd.myesalessfa.R
import com.tinhcd.myesalessfa.core.location.LocationProvider
import com.tinhcd.myesalessfa.core.photo.PhotoStore
import com.tinhcd.myesalessfa.core.photo.PhotoTarget
import com.tinhcd.myesalessfa.core.ui.AppStrings
import com.tinhcd.myesalessfa.domain.AppError
import com.tinhcd.myesalessfa.domain.DataResult
import com.tinhcd.myesalessfa.domain.model.AiConfidence
import com.tinhcd.myesalessfa.domain.model.AiDisplayScore
import com.tinhcd.myesalessfa.domain.model.DisplayProgram
import com.tinhcd.myesalessfa.domain.model.SupportedSteps
import com.tinhcd.myesalessfa.domain.repository.ConfigRepository
import com.tinhcd.myesalessfa.domain.repository.DisplayAuditRepository
import com.tinhcd.myesalessfa.domain.repository.WorkflowRepository
import com.tinhcd.myesalessfa.navigation.Destination
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The second opinion on a display: asked for once there is a photo, shown as a
 * suggestion, taken only when the rep says so, dropped when the photos change
 * under it, and refused in words the rep can act on.
 */
// Robolectric for the Bundle that toRoute() reads the destination's arguments through.
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DisplayAuditAiTest {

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

    private val score = AiDisplayScore(
        id = "s1",
        countedFaces = 11,
        achieved = false,
        confidence = AiConfidence.HIGH,
        summary = "Thiếu một mặt",
        issues = listOf("Thiếu 1 mặt Cola"),
    )

    private val strings = mockk<AppStrings> {
        every { this@mockk.invoke(any<Int>(), *anyVararg()) } answers { "s${firstArg<Int>()}" }
    }
    private val workflow = mockk<WorkflowRepository> { coEvery { step(any()) } returns DataResult.Success(null) }
    private val config = mockk<ConfigRepository>(relaxed = true)
    private val repository = mockk<DisplayAuditRepository> {
        coEvery { programs("c1", "v1") } returns DataResult.Success(listOf(program))
    }
    private var shots = 0
    private val photos = mockk<PhotoStore>(relaxed = true) {
        every { newTarget() } answers { PhotoTarget("/shot-${++shots}.jpg", Uri.EMPTY) }
        coEvery { compress(any()) } returns 300_000L
    }
    private val location = mockk<LocationProvider> { coEvery { currentLocation() } returns null }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun open(): DisplayAuditViewModel = DisplayAuditViewModel(
        strings = strings,
        savedStateHandle = SavedStateHandle(
            route = Destination.Step(visitId = "v1", customerId = "c1", formId = SupportedSteps.DISPLAY_REMARK),
        ),
        workflowRepository = workflow,
        configRepository = config,
        displayAuditRepository = repository,
        photoStore = photos,
        locationProvider = location,
    ).also { it.onOpenProgram(program) }

    private fun DisplayAuditViewModel.shoot() {
        newPhotoTarget()
        onPhotoTaken(saved = true)
    }

    @Test
    fun `nothing to ask about until there is a photo`() = runTest {
        val vm = open()
        assertFalse(vm.state.value.canAskAi)
        vm.onAskAi()
        coVerify(exactly = 0) { repository.scoreWithAi(any(), any()) }

        vm.shoot()
        assertTrue(vm.state.value.canAskAi)
    }

    @Test
    fun `the answer is a suggestion until the rep takes it`() = runTest {
        coEvery { repository.scoreWithAi(any(), any()) } returns DataResult.Success(score)
        val vm = open().apply { shoot() }

        vm.onAskAi()
        val asked = vm.state.value
        assertEquals(score, asked.audit.aiScore)
        assertNull(asked.audit.countedFaces)
        assertNull(asked.audit.achieved)
        assertFalse(asked.aiBusy)

        vm.onUseAi()
        assertEquals(11, vm.state.value.audit.countedFaces)
        assertEquals(false, vm.state.value.audit.achieved)

        // Still theirs to change after taking it.
        vm.onAchievedChange(true)
        assertEquals(true, vm.state.value.audit.achieved)
    }

    @Test
    fun `an answer about photos that changed meanwhile is dropped`() = runTest {
        val answer = CompletableDeferred<DataResult<AiDisplayScore>>()
        coEvery { repository.scoreWithAi(any(), any()) } coAnswers { answer.await() }
        val vm = open().apply { shoot() }

        vm.onAskAi()
        assertTrue(vm.state.value.aiBusy)
        vm.shoot()
        answer.complete(DataResult.Success(score))

        assertNull(vm.state.value.audit.aiScore)
        assertFalse(vm.state.value.aiBusy)
        assertEquals(2, vm.state.value.audit.photoCount)
    }

    @Test
    fun `a refusal is said in words the rep can act on`() = runTest {
        val cases = mapOf(
            AppError.Server(429, "used up") to R.string.display_ai_err_limit,
            AppError.Server(503, "off") to R.string.display_ai_err_off,
            AppError.Server(504, "slow") to R.string.display_ai_err_busy,
            AppError.Server(403, "not yours") to R.string.display_ai_err_forbidden,
            AppError.Network() to R.string.lg_6,
            AppError.Unknown("?") to R.string.display_ai_err_other,
        )
        for ((error, message) in cases) {
            coEvery { repository.scoreWithAi(any(), any()) } returns DataResult.Failure(error)
            val vm = open().apply { shoot() }
            vm.onAskAi()
            assertEquals("s$message", vm.state.value.aiError)
            assertNull(vm.state.value.audit.aiScore)
        }
    }
}
