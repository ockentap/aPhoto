package com.example.aphoto

/**
 * When the lock goes up. Deliberately free of Android types so it can be unit-tested on a box that
 * has no phone and no working emulator.
 */
object Gate {

    /** A photo is already stored => the app opens locked: this phone may not be in its owner's hand. */
    fun startLocked(hasPhoto: Boolean): Boolean = hasPhoto

    /**
     * Leaving the app re-locks it, so a phone handed to someone else never walks away with the photo
     * unlocked. Exception: our own flow (biometric prompt, photo picker) puts the app in the
     * background for a moment and must not trigger a re-lock while it is on screen.
     */
    fun lockOnStop(hasPhoto: Boolean, flowInFlight: Boolean): Boolean = hasPhoto && !flowInFlight

    /** The lock screen is shown whenever there is something to hide and we are not unlocked. */
    fun showLockScreen(hasPhoto: Boolean, unlocked: Boolean): Boolean = hasPhoto && !unlocked
}
