package com.kidstv.core.data.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kidstv.core.data.repository.ParentalRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ParentSessionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val parental = mockk<ParentalRepository> { coEvery { verifyPin(any()) } answers { firstArg<String>() == "2468" } }

    @Test
    fun fiveWrongPinsLockAttemptsForThirtySeconds() = runTest {
        val session = ParentSession(context, parental, backgroundScope)
        var now = 0L
        repeat(4) { assertEquals(PinCheck.Wrong, session.checkPin("0000") { now }) }
        assertTrue(session.checkPin("0000") { now } is PinCheck.LockedOut)
        // even the right PIN is refused during the lockout
        assertTrue(session.checkPin("2468") { now } is PinCheck.LockedOut)
        now += ParentSession.LOCKOUT_MS
        assertEquals(PinCheck.Ok, session.checkPin("2468") { now })
    }

    @Test
    fun sessionExpiresAfterTenMinutesWithoutActivity() = runTest {
        val session = ParentSession(context, parental, this)
        assertEquals(PinCheck.Ok, session.unlock("2468"))
        assertTrue(session.unlocked.value)
        advanceTimeBy(ParentSession.TIMEOUT_MS - 1_000)
        session.touch() // a parent action renews the window
        advanceTimeBy(ParentSession.TIMEOUT_MS - 1_000)
        runCurrent()
        assertTrue(session.unlocked.value)
        advanceTimeBy(2_000)
        runCurrent()
        assertFalse(session.unlocked.value)
    }
}
