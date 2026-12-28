package com.ecoalertum.android.core.ui

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ecoalertum.android.R
import com.ecoalertum.android.core.navigation.DrawerDestination

@Composable
private fun languageStyle(active: Boolean) = SpanStyle(
    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Normal,
    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Side menu content, laid out as in the wireframe. */
@Composable
fun EcoAlertDrawer(
    currentRoute: String?,
    isModerator: Boolean,
    displayName: String?,
    email: String?,
    onDestinationSelected: (DrawerDestination) -> Unit,
    onLogOut: () -> Unit,
    onClose: () -> Unit,
) {
    ModalDrawerSheet {
        DrawerHeader(displayName = displayName, email = email, onClose = onClose)
        HorizontalDivider()

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            SectionTitle(R.string.menu_section_my_stuff)
            DrawerItem(DrawerDestination.PROGRESS, currentRoute, onDestinationSelected)
            DrawerItem(DrawerDestination.MY_REPORTS, currentRoute, onDestinationSelected)
            DrawerItem(DrawerDestination.ALERT_HISTORY, currentRoute, onDestinationSelected)

            SectionTitle(R.string.menu_section_settings)
            DrawerItem(DrawerDestination.ALERT_PREFERENCES, currentRoute, onDestinationSelected)
            // Language switch (Week 11, no FR): tap to swap English / Bahasa Malaysia. The current one is bold.
            val context = LocalContext.current
            val language = remember { AppLanguage.current(context) }
            val other = if (language == AppLanguage.MALAY) AppLanguage.ENGLISH else AppLanguage.MALAY
            val switchDescription = stringResource(
                R.string.menu_language_switch,
                stringResource(if (other == AppLanguage.MALAY) R.string.language_malay else R.string.language_english),
            )
            NavigationDrawerItem(
                label = { Text(stringResource(R.string.menu_language)) },
                icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                badge = {
                    Text(
                        buildAnnotatedString {
                            withStyle(languageStyle(language == AppLanguage.ENGLISH)) { append("EN") }
                            append("  |  ")
                            withStyle(languageStyle(language == AppLanguage.MALAY)) { append("BM") }
                        }
                    )
                },
                selected = false,
                onClick = { context.findActivity()?.let { AppLanguage.set(it, other) } },
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .semantics { contentDescription = switchDescription },
            )

            SectionTitle(R.string.menu_section_help)
            DrawerItem(DrawerDestination.EMERGENCY_CONTACTS, currentRoute, onDestinationSelected)
            DrawerItem(DrawerDestination.ABOUT, currentRoute, onDestinationSelected)
            if (isModerator) {
                DrawerItem(
                    destination = DrawerDestination.MODERATOR_QUEUE,
                    currentRoute = currentRoute,
                    onDestinationSelected = onDestinationSelected,
                    dashedBorderColor = MaterialTheme.colorScheme.outline,
                    badgeText = stringResource(R.string.moderator_badge_only),
                )
            }
        }

        HorizontalDivider()
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.menu_log_out)) },
            icon = { Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null) },
            selected = false,
            onClick = onLogOut,
            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
        )
    }
}

private fun Modifier.dashedBorder(
    color: Color,
    strokeWidth: Dp = 1.dp,
    cornerRadius: Dp = 12.dp,
    dashLength: Dp = 6.dp,
    gapLength: Dp = 4.dp,
): Modifier = this.drawBehind {
    val strokePx = strokeWidth.toPx()
    val cornerPx = cornerRadius.toPx()
    val dashPx = dashLength.toPx()
    val gapPx = gapLength.toPx()
    val halfStroke = strokePx / 2f

    drawRoundRect(
        color = color,
        topLeft = Offset(halfStroke, halfStroke),
        size = Size(
            width = (size.width - strokePx).coerceAtLeast(0f),
            height = (size.height - strokePx).coerceAtLeast(0f),
        ),
        cornerRadius = CornerRadius(cornerPx, cornerPx),
        style = Stroke(
            width = strokePx,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashPx, gapPx), 0f),
        ),
    )
}

@Composable
private fun DrawerHeader(displayName: String?, email: String?, onClose: () -> Unit) {
    Row(
        modifier = Modifier.padding(start = 28.dp, end = 12.dp, top = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName ?: stringResource(R.string.menu_placeholder_name),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = email ?: stringResource(R.string.menu_placeholder_email),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.menu_close))
        }
    }
}

@Composable
private fun SectionTitle(@StringRes textRes: Int) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun DrawerItem(
    destination: DrawerDestination,
    currentRoute: String?,
    onDestinationSelected: (DrawerDestination) -> Unit,
    dashedBorderColor: Color? = null,
    badgeText: String? = null,
) {
    val itemModifier = Modifier
        .padding(NavigationDrawerItemDefaults.ItemPadding)
        .then(
            if (dashedBorderColor != null) {
                Modifier.dashedBorder(color = dashedBorderColor)
            } else {
                Modifier
            },
        )

    NavigationDrawerItem(
        label = { Text(stringResource(destination.labelRes)) },
        icon = { Icon(destination.icon, contentDescription = null) },
        badge = badgeText?.let { text ->
            {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        selected = currentRoute == destination.route,
        onClick = { onDestinationSelected(destination) },
        modifier = itemModifier,
    )
}
