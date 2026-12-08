package com.tinhcd.myesalessfa.security

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether the user has asked for the app to be locked behind the phone's own
 * unlock. Kept in its own preferences file, which backups leave out (only
 * appearance.xml is backed up), so it is a choice made on this phone.
 */
@Singleton
class AppLockSettings @Inject constructor(
    @param:ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("security", Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY, false))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun set(enabled: Boolean) {
        prefs.edit { putBoolean(KEY, enabled) }
        _enabled.value = enabled
    }

    private companion object {
        const val KEY = "app_lock"
    }
}

/**
 * When the app is locked behind the phone's unlock (fingerprint, face, or the
 * screen lock's PIN): on a cold start, and on coming back after [grace] or
 * longer in the background, while the user has it turned on. A shorter absence
 * (a glance at a message, the camera app taking a photo) does not lock again.
 *
 * Fed by the process's lifecycle, not an activity's, so turning the phone
 * sideways is not leaving. What runs without the screen (GPS tracking, the
 * widget) is never locked: the lock is about who is holding the phone.
 */
@Singleton
class AppLock internal constructor(
    private val isEnabled: () -> Boolean,
    private val now: () -> Long,
    private val grace: Long,
) : DefaultLifecycleObserver {

    @Inject
    constructor(
        settings: AppLockSettings,
    ) : this({ settings.enabled.value }, SystemClock::elapsedRealtime, GRACE_MILLIS)

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    /** When the app last went to the background; null until it has, which is a cold start. */
    private var leftAt: Long? = null

    override fun onStart(owner: LifecycleOwner) = cameForward()

    override fun onStop(owner: LifecycleOwner) = wentBack()

    fun cameForward() {
        val left = leftAt
        if (isEnabled() && (left == null || now() - left >= grace)) _locked.value = true
    }

    fun wentBack() {
        leftAt = now()
    }

    /** The phone confirmed its owner. */
    fun unlocked() {
        _locked.value = false
    }

    companion object {
        /** Long enough for a photo or a call, short enough that a phone left on a counter locks. */
        const val GRACE_MILLIS = 2 * 60 * 1000L
    }
}
