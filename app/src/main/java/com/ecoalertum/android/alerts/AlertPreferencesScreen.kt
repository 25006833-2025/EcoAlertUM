package com.ecoalertum.android.alerts

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ecoalertum.android.R
import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.model.Level

/** FR2.2: choose which hazards and the lowest level that send a push. Danger is always on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertPreferencesScreen(
    modifier: Modifier = Modifier,
    viewModel: AlertPreferencesViewModel = viewModel(factory = AlertPreferencesViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val preferences = state.preferences

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.alert_prefs_send_for), style = MaterialTheme.typography.titleMedium)
        Card(Modifier.fillMaxWidth()) {
            HazardType.entries.forEachIndexed { index, type ->
                HazardSwitchRow(
                    type = type,
                    checked = type in preferences.enabledHazards,
                    onChange = { viewModel.toggleHazard(type, it) },
                )
                if (index < HazardType.entries.lastIndex) HorizontalDivider()
            }
        }

        Text(stringResource(R.string.alert_prefs_min_level), style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            AlertTopics.PUSH_LEVELS.forEachIndexed { index, level ->
                SegmentedButton(
                    selected = preferences.minLevel == level,
                    onClick = { viewModel.setMinLevel(level) },
                    shape = SegmentedButtonDefaults.itemShape(index, AlertTopics.PUSH_LEVELS.size),
                ) { Text(stringResource(level.label())) }
            }
        }

        // Dhanya's point 3: Danger is shown as locked on.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                stringResource(R.string.alert_prefs_danger_locked),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // After Save, the button itself says "Settings saved" until something changes,
        // so the confirmation is always visible, even on small phones.
        Button(
            onClick = viewModel::save,
            enabled = !state.saved,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(if (state.saved) R.string.alert_prefs_saved else R.string.alert_prefs_save))
        }
    }
}

@Composable
private fun HazardSwitchRow(type: HazardType, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, onValueChange = onChange, role = Role.Switch)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(type.title()), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(type.source()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = null) // the whole row is the switch
    }
}

@StringRes
private fun HazardType.title(): Int = when (this) {
    HazardType.RAIN -> R.string.alert_prefs_rain
    HazardType.FLOOD -> R.string.alert_prefs_flood
    HazardType.HAZE -> R.string.alert_prefs_haze
}

@StringRes
private fun HazardType.source(): Int = when (this) {
    HazardType.RAIN -> R.string.alert_prefs_rain_source
    HazardType.FLOOD -> R.string.alert_prefs_flood_source
    HazardType.HAZE -> R.string.alert_prefs_haze_source
}

/** Uses the same level words as the Home badges. */
@StringRes
private fun Level.label(): Int = when (this) {
    Level.ADVISORY -> R.string.home_level_advisory
    Level.WARNING -> R.string.home_level_warning
    else -> R.string.home_level_danger
}