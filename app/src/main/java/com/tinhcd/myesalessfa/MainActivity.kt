package com.tinhcd.myesalessfa

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.metrics.performance.FrameData
import androidx.metrics.performance.JankStats
import com.tinhcd.myesalessfa.core.ui.theme.LanguageSettings
import com.tinhcd.myesalessfa.core.ui.theme.MyeSalesTheme
import com.tinhcd.myesalessfa.core.ui.theme.ThemeSettings
import com.tinhcd.myesalessfa.core.ui.theme.isDark
import com.tinhcd.myesalessfa.domain.model.SessionState
import com.tinhcd.myesalessfa.domain.repository.AuthRepository
import com.tinhcd.myesalessfa.navigation.AppNavHost
import com.tinhcd.myesalessfa.navigation.Destination
import com.tinhcd.myesalessfa.push.PushRoute
import com.tinhcd.myesalessfa.security.AppLock
import com.tinhcd.myesalessfa.security.AppLockGate
import com.tinhcd.myesalessfa.security.AppLockSettings
import com.tinhcd.myesalessfa.security.canUnlockWithDevice
import com.tinhcd.myesalessfa.security.confirmOwner
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The least time the splash stays up. A session restored from disk resolves at once,
 * and the splash then flashed past too fast to read as anything but a flicker.
 */
private const val SPLASH_MIN_MS = 1_200L

/**
 * The most it waits for the session to be restored, which can involve a network call
 * (the HTTP client allows twenty seconds to connect). Past this the app shows a copy
 * of the splash it draws itself, rather than holding the system's for so long it
 * looks frozen.
 */
private const val SPLASH_MAX_MS = 8_000L

// A FragmentActivity: the system's unlock prompt (BiometricPrompt) attaches to one.
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    // singleTop: a notification tapped while the app is open arrives here
    // instead of starting a second copy of the activity.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        PushRoute.from(intent)
    }

    /**
     * Owned by the activity rather than created inside setContent, because the splash
     * has to read its state from outside the composition — the keep-on-screen condition
     * is evaluated before there is any composition to read from.
     */
    private val rootViewModel: RootViewModel by viewModels()

    @Inject lateinit var themeSettings: ThemeSettings

    @Inject lateinit var appLock: AppLock

    @Inject lateinit var appLockSettings: AppLockSettings

    // Debug builds only: every janky frame goes to logcat with the screen, tab and
    // list it happened in (adb logcat -s JankStats). Release builds are measured
    // by the macrobenchmark in :baselineprofile instead.
    private var jankStats: JankStats? = null

    // Ngôn ngữ: every resource this activity reads comes from a context set to
    // the app's language, not the phone's.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageSettings.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        PushRoute.from(intent)

        val launchedAt = SystemClock.elapsedRealtime()
        splash.setKeepOnScreenCondition {
            val elapsed = SystemClock.elapsedRealtime() - launchedAt
            elapsed < SPLASH_MIN_MS || (rootViewModel.startDestination.value == null && elapsed < SPLASH_MAX_MS)
        }

        // Every screen opens on the brand-blue header, in light theme too, so the
        // status bar icons are always the light ones; the default picks dark
        // icons for a light theme and they vanish into the blue.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            val mode by themeSettings.mode.collectAsStateWithLifecycle()
            val dark = mode.isDark()
            // The navigation bar follows the app's choice, not the phone's: a rep
            // who picked Tối on a light phone would otherwise get dark buttons on
            // a dark bar.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                )
                onDispose {}
            }
            MyeSalesTheme(darkTheme = dark) {
                val start by rootViewModel.startDestination.collectAsStateWithLifecycle()
                val locked by appLock.locked.collectAsStateWithLifecycle()

                // Null while the stored session is being restored. Showing the
                // login form first and yanking it away a moment later would be
                // worse; so is a spinner after the splash. The splash continues.
                AppLockGate(locked = locked, onUnlock = ::unlock) {
                    when (val destination = start) {
                        null -> SplashHold()
                        // The background only: every screen draws its own bars and insets,
                        // so a Scaffold here had no padding to give. Test tags are shown to
                        // UI tests run from outside the app (Maestro, UI Automator) as ids.
                        else -> Box(
                            Modifier
                                .fillMaxSize()
                                .semantics { testTagsAsResourceId = true }
                                .background(MaterialTheme.colorScheme.background),
                        ) {
                            AppNavHost(startDestination = destination)
                        }
                    }
                }
            }
        }
        if (BuildConfig.DEBUG) jankStats = JankStats.createAndTrack(window, JankLog)

        // With the lock on, the recent-apps view shows no picture of the screen
        // either (Android 13 on), or it would show what the lock hides.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            lifecycleScope.launch {
                appLockSettings.enabled.collect { on -> setRecentsScreenshotEnabled(!on) }
            }
        }
    }

    /**
     * Asks the phone to confirm its owner. With no screen lock left on the
     * phone (removed since the lock was turned on) there is nothing to unlock
     * with, so the lock turns itself off rather than keeping its owner out:
     * removing a screen lock already needed it.
     */
    private fun unlock() {
        if (!canUnlockWithDevice(this)) {
            appLockSettings.set(false)
            appLock.unlocked()
            return
        }
        confirmOwner(
            title = getString(R.string.app_lock_prompt_title),
            subtitle = getString(R.string.app_lock_prompt_subtitle),
        ) { ok -> if (ok) appLock.unlocked() }
    }

    override fun onResume() {
        super.onResume()
        jankStats?.isTrackingEnabled = true
    }

    override fun onPause() {
        super.onPause()
        jankStats?.isTrackingEnabled = false
    }
}

/** One line per janky frame: how long it took, and what the screens tagged it with. */
private object JankLog : JankStats.OnFrameListener {
    override fun onFrame(volatileFrameData: FrameData) {
        if (!volatileFrameData.isJank) return
        // The same object is reused for the next frame: read it now, keep nothing.
        val ms = volatileFrameData.frameDurationUiNanos / 1_000_000
        val where = volatileFrameData.states.joinToString { "${it.key}=${it.value}" }
        Log.d("JankStats", "$ms ms [$where]")
    }
}

@HiltViewModel
class RootViewModel @Inject constructor(
    authRepository: AuthRepository,
) : ViewModel() {

    private val _startDestination = MutableStateFlow<Destination?>(null)
    val startDestination: StateFlow<Destination?> = _startDestination.asStateFlow()

    init {
        viewModelScope.launch {
            // Keyed on whether a session exists, not on whether the rep's profile
            // arrived. Those were the same question when this read a nullable rep,
            // and a single failed /bootstrap at launch therefore looked identical to
            // being signed out — a rep with a good session got the login screen and
            // a wrong explanation. A session with no profile still belongs on the
            // route screen, which says so and offers to retry.
            _startDestination.value = when (authRepository.sessionState.first()) {
                is SessionState.SignedOut -> Destination.Login
                is SessionState.SignedIn -> Destination.Shell
            }
        }
    }
}

/**
 * The splash, drawn by the app: the same background and mark, at the size the
 * system shows it, so passing from one to the other cannot be seen. Only
 * reached when restoring the session outlasts SPLASH_MAX_MS.
 */
@Composable
private fun SplashHold() {
    Box(
        Modifier.fillMaxSize().background(colorResource(R.color.splash_background)),
        contentAlignment = Alignment.Center,
    ) {
        // The system shows ic_launcher_foreground (this mark at 70%) in a 288dp
        // icon box; the mark's own canvas puts the shelf in 60 of 108 units.
        Image(painterResource(R.drawable.ic_splash_logo), contentDescription = null, modifier = Modifier.size(202.dp))
    }
}
