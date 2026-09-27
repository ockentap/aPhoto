package com.example.aphoto

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule that decides whether the photo or the pager gets a drag. The shipped bug: the photo always
 * took it, so a set of photos could not be swiped through at all.
 */
class GesturesTest {

    @Test
    fun `a fitted photo leaves a one-finger drag to the pager`() {
        assertFalse(Gesture.ownsDrag(scale = 1f, pointersDown = 1, alreadyOwned = false))
    }

    @Test
    fun `an enlarged photo pans instead of paging`() {
        assertTrue(Gesture.ownsDrag(scale = 2f, pointersDown = 1, alreadyOwned = false))
    }

    @Test
    fun `a pinch is ours however it starts`() {
        assertTrue(Gesture.ownsDrag(scale = 1f, pointersDown = 2, alreadyOwned = false))
    }

    @Test
    fun `ownership sticks, so a pinch cannot hand the drag back mid-gesture`() {
        assertTrue(Gesture.ownsDrag(scale = 1f, pointersDown = 1, alreadyOwned = true))
    }

    /**
     * The loop from ZoomablePhoto, replayed frame by frame: `frames` is the number of fingers still
     * down on each event of one gesture. Reports whether the photo consumed the drag — i.e. whether
     * the pager was starved of it, which is exactly what he hit on the phone.
     */
    private fun photoConsumedTheDrag(scale: Float, frames: List<Int>): Boolean {
        var owned = false
        var consumed = false
        for (pointers in frames) {
            if (pointers == 0) break
            if (!owned) owned = Gesture.ownsDrag(scale, pointers, alreadyOwned = false)
            if (!owned) continue
            consumed = true
        }
        return consumed
    }

    @Test
    fun `one finger on a fitted photo never consumes the swipe`() {
        assertFalse(photoConsumedTheDrag(scale = 1f, frames = listOf(1, 1, 1, 1, 0)))
    }

    @Test
    fun `a pinch on a fitted photo is consumed`() {
        assertTrue(photoConsumedTheDrag(scale = 1f, frames = listOf(2, 2, 2, 0)))
    }

    @Test
    fun `a drag on an enlarged photo is consumed`() {
        assertTrue(photoConsumedTheDrag(scale = 2f, frames = listOf(1, 1, 1, 0)))
    }

    @Test
    fun `a pinch that ends with one finger keeps the drag until the finger lifts`() {
        assertTrue(photoConsumedTheDrag(scale = 1f, frames = listOf(2, 1, 1, 0)))
    }

    @Test
    fun `the drag threshold agrees with the zoom state reported to the pager`() {
        assertFalse(Gesture.ownsDrag(scale = 1.01f, pointersDown = 1, alreadyOwned = false))
        assertTrue(Gesture.ownsDrag(scale = 1.02f, pointersDown = 1, alreadyOwned = false))
    }
}
