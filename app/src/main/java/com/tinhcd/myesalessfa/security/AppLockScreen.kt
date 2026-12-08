package com.tinhcd.myesalessfa.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tinhcd.myesalessfa.R
import com.tinhcd.myesalessfa.core.ui.theme.MyeSalesTheme
import com.tinhcd.myesalessfa.core.ui.theme.brand

/**
 * The app's screens, covered while [locked]. They stay composed underneath, so
 * a half-filled order survives the lock, but they take no touches and say
 * nothing to a screen reader until the phone confirms its owner.
 */
@Composable
fun AppLockGate(
    locked: Boolean,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        Box(if (locked) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) {
            content()
        }
        if (locked) LockedScreen(onUnlock)
    }
}

/** Asks for the unlock by itself; the button is for after the prompt was dismissed. */
@Composable
private fun LockedScreen(onUnlock: () -> Unit) {
    val inPreview = LocalInspectionMode.current
    val unlock by rememberUpdatedState(onUnlock)
    LaunchedEffect(Unit) { if (!inPreview) unlock() }
    // A Surface takes the touches the screens underneath would otherwise get.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.brand.header, modifier = Modifier.size(56.dp))
            Text(stringResource(R.string.app_lock_locked), style = MaterialTheme.typography.titleLarge)
            Button(onClick = onUnlock) { Text(stringResource(R.string.app_lock_unlock)) }
        }
    }
}

@Preview
@Composable
private fun LockedPreview() {
    MyeSalesTheme {
        AppLockGate(locked = true, onUnlock = {}) { Text("Tổng quan") }
    }
}
