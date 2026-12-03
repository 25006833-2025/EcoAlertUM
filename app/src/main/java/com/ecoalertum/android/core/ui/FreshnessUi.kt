package com.ecoalertum.android.core.ui

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ecoalertum.android.R

/*
 * NFR1 freshness UI shared by every screen that shows hazard data (Home, Alerts, alert detail,
 * and Alert history once it is built), so the wording and style are the same everywhere.
 * The outdated label is neutral (outline, no colour) on purpose: colour is reserved for the
 * level word (LevelBadge), so "Outdated" is never mistaken for a severity.
 */

/** "10:42" today, otherwise "23 Oct, 10:42". Follows the phone's 12/24-hour setting. */
@Composable
fun rememberLastUpdatedFormatter(): (Long) -> String {
    val context = LocalContext.current
    return remember(context) {
        val formatter: (Long) -> String = { millis ->
            val flags = DateUtils.FORMAT_SHOW_TIME or
                if (DateUtils.isToday(millis)) 0 else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
            DateUtils.formatDateTime(context, millis, flags)
        }
        formatter
    }
}

/** "Outdated · last updated 10:42" (or just "Outdated" when the time is unknown). */
@Composable
fun outdatedText(lastUpdated: Long?): String {
    val format = rememberLastUpdatedFormatter()
    return lastUpdated?.let { stringResource(R.string.freshness_outdated_at, format(it)) }
        ?: stringResource(R.string.freshness_outdated)
}

/** The full label for a list or detail screen showing saved data. */
@Composable
fun OutdatedLabel(lastUpdated: Long?, modifier: Modifier = Modifier) {
    NeutralChip(outdatedText(lastUpdated), modifier)
}

/** Compact "OUTDATED" badge for a card header, next to the card's level badge. */
@Composable
fun OutdatedBadge(modifier: Modifier = Modifier) {
    NeutralChip(stringResource(R.string.freshness_outdated_badge), modifier)
}

@Composable
private fun NeutralChip(text: String, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** Shown instead of hazard data when nobody is signed in (Firestore only serves signed-in UM users). */
@Composable
fun SignInPrompt(onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.freshness_sign_in_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.freshness_sign_in_body),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onSignIn) { Text(stringResource(R.string.freshness_sign_in_button)) }
    }
}
