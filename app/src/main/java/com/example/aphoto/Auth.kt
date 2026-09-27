package com.example.aphoto

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * The gate itself: one fingerprint prompt, reused for "show me my photo" and for "let me pick a new
 * one". Nothing in the UI can reach the gallery or the stored photo without passing through here.
 */
object Auth {

    const val SUBTITLE_OPEN = "Your photo is behind this"
    const val SUBTITLE_PICK = "Then the gallery opens"

    /**
     * The authenticator set for this phone, or 0 when there is nothing to authenticate with.
     *
     * Android 11+ can combine a strong biometric with the device credential; Android 10 and below
     * cannot, and there BIOMETRIC_WEAK (Class 2 or better, which includes strong sensors) is the
     * documented path — the fingerprint/face dialog is what shows up.
     */
    fun allowed(ctx: Context): Int {
        val bm = BiometricManager.from(ctx)
        val strong = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
        val any = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        val secure = (ctx.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager)?.isDeviceSecure == true

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return if (any) BiometricManager.Authenticators.BIOMETRIC_WEAK else 0
        }
        return when {
            strong -> BiometricManager.Authenticators.BIOMETRIC_STRONG
            any && secure -> BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            secure -> BiometricManager.Authenticators.DEVICE_CREDENTIAL
            else -> 0
        }
    }

    fun available(ctx: Context): Boolean = allowed(ctx) != 0

    fun prompt(
        activity: FragmentActivity,
        subtitle: String,
        onOk: () -> Unit,
        onFail: () -> Unit,
    ) {
        val authenticators = allowed(activity)
        if (authenticators == 0) {
            onFail()
            return
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("aPhoto")
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(authenticators)
            .setConfirmationRequired(false)
            .apply {
                if (authenticators and BiometricManager.Authenticators.DEVICE_CREDENTIAL == 0) {
                    // Required whenever the prompt cannot fall back to PIN/pattern.
                    setNegativeButtonText("Cancel")
                }
            }
            .build()

        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onFail()
                // onAuthenticationFailed (a finger that did not match) leaves the prompt up: ignored.
            }
        )
        try {
            prompt.authenticate(info)
        } catch (t: Throwable) {
            onFail()
        }
    }

    /** Where to send someone whose phone has nothing to authenticate with. */
    fun setupIntent(ctx: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && available(ctx)) {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).putExtra(
                Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                BiometricManager.Authenticators.BIOMETRIC_STRONG
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
}
