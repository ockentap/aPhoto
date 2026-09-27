package com.example.aphoto

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lock rules the app hangs off, checked without a phone. */
class GateTest {

    @Test
    fun `opens locked when a photo is already stored`() {
        assertTrue(Gate.startLocked(hasPhoto = true))
    }

    @Test
    fun `opens unlocked when there is nothing to hide`() {
        assertFalse(Gate.startLocked(hasPhoto = false))
    }

    @Test
    fun `stays unlocked while our own prompt or picker is on screen`() {
        assertFalse(Gate.lockOnStop(hasPhoto = true, flowInFlight = true))
    }

    @Test
    fun `re-locks when the app is left with no flow in flight`() {
        assertTrue(Gate.lockOnStop(hasPhoto = true, flowInFlight = false))
    }

    @Test
    fun `nothing to lock without a photo`() {
        assertFalse(Gate.lockOnStop(hasPhoto = false, flowInFlight = false))
        assertFalse(Gate.showLockScreen(hasPhoto = false, unlocked = false))
    }

    @Test
    fun `lock screen hides the photo until the finger is given`() {
        assertTrue(Gate.showLockScreen(hasPhoto = true, unlocked = false))
        assertFalse(Gate.showLockScreen(hasPhoto = true, unlocked = true))
    }
}
