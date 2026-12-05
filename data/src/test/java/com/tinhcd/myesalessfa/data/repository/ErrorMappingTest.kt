package com.tinhcd.myesalessfa.data.repository

import com.tinhcd.myesalessfa.domain.AppError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

class ErrorMappingTest {

    @Test
    fun `cancellation is thrown on, not turned into an error`() {
        val cancelled = CancellationException("screen closed")

        val thrown = assertThrows(CancellationException::class.java) { cancelled.toAppError() }

        assertSame(cancelled, thrown)
    }

    @Test
    fun `a request cancelled mid-flight cancels its caller instead of failing`() = runTest {
        val started = CompletableDeferred<Unit>()
        var mapped: AppError? = null

        // The shape of every repository call: the request, and a catch that maps.
        val call = async {
            try {
                started.complete(Unit)
                awaitCancellation()
            } catch (e: Exception) {
                mapped = e.toAppError()
            }
        }
        started.await()
        call.cancel()
        yield()

        assertTrue(call.isCancelled)
        assertNull("a cancelled call must not produce an error to show", mapped)
    }

    @Test
    fun `a dropped connection is a network error`() {
        assertTrue(IOException("timeout").toAppError() is AppError.Network)
    }

    @Test
    fun `wrong credentials are named as such`() {
        assertEquals(AppError.Auth("invalid_credentials"), Exception("Invalid login credentials").toAppError())
    }
}
