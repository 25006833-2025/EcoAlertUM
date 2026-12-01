package com.ecoalertum.android.alerts

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** FR2.3: the side menu's Alert history shows the same list as the Alerts tab (active + past, filterable). */
@Composable
fun AlertHistoryScreen(
    modifier: Modifier = Modifier,
    onAlertClick: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onSignIn: () -> Unit = {},
) {
    AlertsScreen(
        modifier = modifier,
        onAlertClick = onAlertClick,
        onOpenSettings = onOpenSettings,
        onSignIn = onSignIn,
    )
}