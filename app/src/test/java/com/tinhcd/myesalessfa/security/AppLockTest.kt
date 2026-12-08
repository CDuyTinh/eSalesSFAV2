package com.tinhcd.myesalessfa.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When the app locks: on a cold start and after two minutes or more away,
 * only while the user has it on; never for a turn of the phone or a glance
 * at another app.
 */
class AppLockTest {

    private var enabled = true
    private var clock = 0L
    private val grace = AppLock.GRACE_MILLIS

    private fun lock() = AppLock(isEnabled = { enabled }, now = { clock }, grace = grace)

    @Test
    fun `a cold start locks when the lock is on`() {
        val lock = lock()

        lock.cameForward()

        assertTrue(lock.locked.value)
    }

    @Test
    fun `nothing locks while the lock is off`() {
        enabled = false
        val lock = lock()

        lock.cameForward()
        lock.wentBack()
        clock += grace * 10
        lock.cameForward()

        assertFalse(lock.locked.value)
    }

    @Test
    fun `a short absence does not lock again`() {
        val lock = lock()
        lock.cameForward()
        lock.unlocked()

        lock.wentBack()
        clock += grace - 1
        lock.cameForward()

        assertFalse(lock.locked.value)
    }

    @Test
    fun `two minutes or more away locks again`() {
        val lock = lock()
        lock.cameForward()
        lock.unlocked()

        lock.wentBack()
        clock += grace
        lock.cameForward()

        assertTrue(lock.locked.value)
    }

    @Test
    fun `stepping out to the screen lock's own PIN screen does not lock twice`() {
        val lock = lock()
        lock.cameForward()

        // The system's PIN screen is another app: this one goes to the background.
        lock.wentBack()
        clock += 5_000
        lock.cameForward()
        lock.unlocked()

        assertFalse(lock.locked.value)
    }

    @Test
    fun `turning the lock on mid-session does not lock the app in hand`() {
        enabled = false
        val lock = lock()
        lock.cameForward()

        enabled = true

        assertFalse(lock.locked.value)
    }
}
