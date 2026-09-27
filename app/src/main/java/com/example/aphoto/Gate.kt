package com.example.aphoto

/** What the app shows. It never opens locked: whatever is stored is meant to be looked at. */
enum class Screen { EMPTY, PHOTOS }

/** How a "choose photos" attempt has to proceed. */
enum class PickRoute { AUTHENTICATE, SETTINGS }

/**
 * The app's two rules, kept free of Android types so they can be unit-tested on a box that has no
 * phone and no working emulator.
 *
 * The owner's call: a photo that is inside aPhoto is there to be shown, including to whoever the
 * phone is handed to, so the fingerprint guards exactly one thing - reaching the gallery to pick.
 */
object Gate {

    fun screen(hasPhotos: Boolean): Screen = if (hasPhotos) Screen.PHOTOS else Screen.EMPTY

    /** No prompt to show (no fingerprint, no screen lock) => the way forward is the settings app. */
    fun pickRoute(authAvailable: Boolean): PickRoute =
        if (authAvailable) PickRoute.AUTHENTICATE else PickRoute.SETTINGS
}
