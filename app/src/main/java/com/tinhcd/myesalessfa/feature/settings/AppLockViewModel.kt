package com.tinhcd.myesalessfa.feature.settings

import androidx.lifecycle.ViewModel
import com.tinhcd.myesalessfa.security.AppLockSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** The app lock's switch in settings. */
@HiltViewModel
class AppLockViewModel @Inject constructor(
    private val settings: AppLockSettings,
) : ViewModel() {
    val enabled: StateFlow<Boolean> = settings.enabled

    fun set(enabled: Boolean) = settings.set(enabled)
}
