package com.example.aphoto

import org.junit.Assert.assertEquals
import org.junit.Test

/** The rules the app hangs off, checked without a phone. */
class GateTest {

    @Test
    fun `a stored photo is shown straight away, never behind a lock`() {
        assertEquals(Screen.PHOTO, Gate.screen(hasPhoto = true))
    }

    @Test
    fun `nothing stored means the pick screen`() {
        assertEquals(Screen.EMPTY, Gate.screen(hasPhoto = false))
    }

    @Test
    fun `picking goes through the finger when the phone can authenticate`() {
        assertEquals(PickRoute.AUTHENTICATE, Gate.pickRoute(authAvailable = true))
    }

    @Test
    fun `picking must not fall back to an open gallery when there is nothing to authenticate with`() {
        assertEquals(PickRoute.SETTINGS, Gate.pickRoute(authAvailable = false))
    }
}
