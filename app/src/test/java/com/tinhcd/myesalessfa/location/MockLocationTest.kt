package com.tinhcd.myesalessfa.location

import android.app.Application
import android.location.Location
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tinhcd.myesalessfa.core.location.isMocked
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The system's mark on a fix from a mock location app is read as such, and nothing else is. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class MockLocationTest {

    @Test
    fun `a fix the system marks as mocked is read as mocked`() {
        val fix = Location("gps").apply {
            latitude = 10.77
            longitude = 106.7
            isMock = true
        }

        assertTrue(fix.isMocked())
    }

    @Test
    fun `an ordinary fix is not`() {
        assertFalse(Location("gps").isMocked())
    }
}
