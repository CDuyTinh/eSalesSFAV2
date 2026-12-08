package com.tinhcd.myesalessfa.security

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * The phone's own ways to prove its owner is holding it: a fingerprint or face
 * the system rates strong, or the screen lock's PIN, pattern or password. Before
 * Android 11 the system cannot pair a strong biometric with the screen lock in
 * one prompt, so any enrolled biometric is offered there.
 */
private val authenticators: Int
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        BIOMETRIC_STRONG or DEVICE_CREDENTIAL
    } else {
        BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    }

/** Whether this phone has something to unlock with: a screen lock at the least. */
fun canUnlockWithDevice(context: Context): Boolean =
    BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

/**
 * Asks the phone to confirm its owner, then reports true, or false when the
 * prompt was dismissed or locked out. A single unrecognised finger is not an
 * answer: the prompt stays up for another try.
 */
fun FragmentActivity.confirmOwner(title: String, subtitle: String, onResult: (Boolean) -> Unit) {
    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onResult(true)

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onResult(false)
    }
    // The screen lock is allowed, so the system draws its own way out: no
    // negative button may be set.
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setAllowedAuthenticators(authenticators)
        .build()
    BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback).authenticate(info)
}

/** The activity a composable is drawn in, through any wrapping contexts. */
tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
