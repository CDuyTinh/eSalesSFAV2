package com.tinhcd.myesalessfa.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tinhcd.myesalessfa.R
import com.tinhcd.myesalessfa.security.canUnlockWithDevice
import com.tinhcd.myesalessfa.security.confirmOwner
import com.tinhcd.myesalessfa.security.findFragmentActivity

/**
 * Khoá ứng dụng. Turning it on asks for the unlock first, so it cannot be
 * turned on on a phone that could not then open it; turning it off needs
 * nothing more, as whoever does it is already inside.
 */
@Composable
fun AppLockCard(modifier: Modifier = Modifier, viewModel: AppLockViewModel = hiltViewModel()) {
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Checked again on coming back: the user may have just set a screen lock.
    var available by remember { mutableStateOf(canUnlockWithDevice(context)) }
    LifecycleResumeEffect(Unit) {
        available = canUnlockWithDevice(context)
        onPauseOrDispose { }
    }
    val title = stringResource(R.string.app_lock_confirm_on)
    val subtitle = stringResource(R.string.app_lock_prompt_subtitle)
    AppLockCard(
        enabled = enabled,
        available = available,
        modifier = modifier,
        onToggle = { on ->
            if (!on) {
                viewModel.set(false)
            } else {
                context.findFragmentActivity()?.confirmOwner(title, subtitle) { ok -> if (ok) viewModel.set(true) }
            }
        },
    )
}

@Composable
fun AppLockCard(enabled: Boolean, available: Boolean, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        // One switch, with its words: the whole row toggles, and TalkBack reads
        // the title with the switch's state rather than an unnamed switch.
        Row(
            modifier = Modifier
                .toggleable(value = enabled, enabled = available || enabled, role = Role.Switch, onValueChange = onToggle)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.app_lock_title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(if (available || enabled) R.string.app_lock_desc else R.string.app_lock_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = enabled, onCheckedChange = null, enabled = available || enabled)
        }
    }
}
