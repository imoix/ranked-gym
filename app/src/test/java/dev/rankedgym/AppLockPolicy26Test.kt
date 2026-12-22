package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class AppLockPolicy26Test {
    @Test fun defaultOffOptInLocksAfterLeavingAndAtNewStartup() {
        val gate=AppLockSession26(false)
        gate.start(false)
        assertFalse(gate.locked)
        gate.setOptIn(true)
        assertFalse(gate.locked)
        gate.stop()
        assertTrue(gate.locked)
        gate.start(true)
        assertTrue(gate.locked)
        assertTrue(AppLockSession26(true).locked)
    }

    @Test fun lateOrDuplicateAuthenticationCannotUnlockAfterBackground() {
        val gate=AppLockSession26(true)
        gate.start(true)
        val old=gate.ticket()!!
        gate.stop()
        assertFalse(gate.accept(old))
        gate.start(true)
        assertFalse(gate.accept(old))
        val current=gate.ticket()!!
        assertTrue(gate.accept(current))
        assertFalse(gate.accept(current))
        assertFalse(gate.locked)
        gate.stop()
        assertTrue(gate.locked)
    }

    @Test fun disablingProtectionIsExplicitAndRemainsOffAfterStop() {
        val gate=AppLockSession26(true)
        gate.start(true)
        val ticket=gate.ticket()!!
        gate.accept(ticket)
        gate.setOptIn(false)
        gate.stop();gate.start(false)
        assertFalse(gate.locked)
    }

    @Test fun lateFirstOptInFailsClosedAfterStop() {
        val gate=AppLockSession26(false)
        gate.start(false);gate.stop();gate.setOptIn(true)
        assertTrue(gate.locked)
        gate.start(true)
        assertTrue(gate.locked)
    }

    @Test fun asciiPinOnlyAndNeverSilentlyTruncated() {
        assertTrue(validAppPin26("030004"))
        assertTrue(validAppPin26("000000000001"))
        listOf("", "12345", "1234567890123", " 123456", "١٢٣٤٥٦", "12345\n", "0000x1").forEach {
            assertFalse(validAppPin26(it))
        }
    }

    @Test fun persistentRetryUsesMonotonicSameBootAndBoundedWallAcrossBoot() {
        val retry=PinRetry26.after(4,3,100_000L,20_000L)
        assertEquals(30_000L,retry.remaining(3,9_900_000L,20_000L))
        assertEquals(10_000L,retry.remaining(3,-1L,40_000L))
        assertEquals(0L,retry.remaining(3,1L,50_000L))
        assertEquals(29_000L,retry.remaining(4,101_000L,0L))
        assertEquals(30_000L,retry.remaining(4,1L,0L))
        assertEquals(0L,retry.remaining(4,130_000L,0L))
        assertEquals(0L,pinFailureDelay26(4))
        assertEquals(60_000L,pinFailureDelay26(6))
        assertEquals(PIN_MAX_DELAY_MS26,pinFailureDelay26(Int.MAX_VALUE))
        assertEquals(0L,PinRetry26.empty.remaining(4,0,0))
    }
}
