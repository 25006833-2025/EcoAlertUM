package com.ecoalertum.android.map

import com.ecoalertum.android.ui.theme.AlertAmber
import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import androidx.annotation.StringRes
import com.ecoalertum.android.R

// Design System Tokens
private val PrimaryTeal @Composable get() = MaterialTheme.colorScheme.primary
private val TealTint @Composable get() = MaterialTheme.colorScheme.primaryContainer
private val LeafGreen @Composable get() = MaterialTheme.colorScheme.secondary
private val DangerRed @Composable get() = MaterialTheme.colorScheme.error
private val InkDark @Composable get() = MaterialTheme.colorScheme.onSurface
private val MutedText @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val BorderLine @Composable get() = MaterialTheme.colorScheme.outlineVariant
private val ScreenBg @Composable get() = MaterialTheme.colorScheme.background

private enum class QueueFilter(@param:StringRes val label: Int) {
    PENDING(R.string.moderator_queue_pending),
    VERIFIED(R.string.moderator_queue_verified),
    ALL(R.string.moderator_queue_all),
}

private enum class HazardCategoryFilter(
    @param:StringRes val labelRes: Int,
    val categoryKey: String?
) {
    ALL(R.string.moderator_filter_all, null),
    FLOOD(R.string.moderator_filter_flood, "flooded_walkway"),
    TREE(R.string.moderator_filter_tree, "fallen_tree"),
    DRAIN(R.string.moderator_filter_drain, "blocked_drain"),
    OTHER(R.string.moderator_filter_other, "custom")
}

/** A Resolve or Reject action waiting for the moderator to confirm. */
private data class PendingAction(
    val report: HazardReport,
    val newStatus: String,
    val title: String,
    val message: String,
    val successToast: String,
)

@Composable
fun ModeratorQueueScreen(
    modifier: Modifier = Modifier,
    repository: HazardReportRepository = remember { HazardReportRepository() }
) {
    var reports by remember { mutableStateOf<List<HazardReport>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var selectedFilter by remember { mutableStateOf(QueueFilter.PENDING) }
    var selectedCategory by remember {
        mutableStateOf(HazardCategoryFilter.ALL)
    }
    var updatingReportId by remember { mutableStateOf<String?>(null) }
    var pendingAction by remember { mutableStateOf<PendingAction?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    DisposableEffect(repository) {
        val registration = repository.getReportsStream(
            onSuccess = { fetched ->
                reports = fetched
                isLoading = false
                errorMessage = null
            },
            onError = { e ->
                errorMessage = e.localizedMessage ?: context.getString(R.string.moderator_error_loading)
                isLoading = false
            }
        )
        onDispose { registration.remove() }
    }

    val filteredReports = remember(
        reports,
        selectedFilter,
        selectedCategory
    ) {
        val statusFiltered = when (selectedFilter) {
            QueueFilter.PENDING -> reports.filter {
                it.status.equals("unverified", ignoreCase = true) ||
                        it.status.equals("pending", ignoreCase = true)
            }

            QueueFilter.VERIFIED -> reports.filter {
                it.status.equals("verified", ignoreCase = true)
            }

            QueueFilter.ALL -> reports
        }

        if (selectedCategory == HazardCategoryFilter.ALL) {
            statusFiltered
        } else {
            statusFiltered.filter { report ->

                val effectiveCategory =
                    if (
                        report.aiProcessingStatus == "completed" &&
                        report.aiGeneratedBy == "ai"
                    ) {
                        report.aiCategory ?: report.category
                    } else {
                        report.category
                    }

                when (selectedCategory) {
                    HazardCategoryFilter.OTHER ->
                        effectiveCategory !in listOf(
                            "flooded_walkway",
                            "fallen_tree",
                            "blocked_drain"
                        )

                    else ->
                        effectiveCategory ==
                                selectedCategory.categoryKey
                }
            }
        }
    }

    fun handleStatusChange(report: HazardReport, newStatus: String, successToast: String) {
        coroutineScope.launch {
            updatingReportId = report.id
            val result = repository.updateReportStatus(report.id, newStatus)
            updatingReportId = null
            result.fold(
                onSuccess = { snackbarHostState.showSnackbar(successToast) },
                onFailure = { err ->
                    snackbarHostState.showSnackbar(
                        context.getString(
                            R.string.moderator_action_failed,
                            err.localizedMessage ?: context.getString(R.string.moderator_check_permissions),
                        )
                    )
                }
            )
        }
    }

    // Confirmation box for Resolve and Reject
    pendingAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(action.title) },
            text = { Text(action.message) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingAction = null
                        handleStatusChange(action.report, action.newStatus, action.successToast)
                    }
                ) { Text(stringResource(R.string.moderator_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) { Text(stringResource(R.string.reports_cancel)) }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ScreenBg,
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Filter Chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(QueueFilter.entries) { filter ->
                    val count = when (filter) {
                        QueueFilter.PENDING -> reports.count {
                            it.status.equals("unverified", true) || it.status.equals("pending", true)
                        }
                        QueueFilter.VERIFIED -> reports.count { it.status.equals("verified", true) }
                        QueueFilter.ALL -> reports.size
                    }
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = {
                            Text(
                                text = "${stringResource(filter.label)} ($count)",
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PrimaryTeal,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            containerColor = TealTint,
                            labelColor = PrimaryTeal
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(HazardCategoryFilter.entries) { filter ->

                    FilterChip(
                        selected = selectedCategory == filter,

                        onClick = {
                            selectedCategory = filter
                        },

                        label = {
                            Text(stringResource(filter.labelRes))
                        },

                        shape = RoundedCornerShape(14.dp),

                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PrimaryTeal,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            containerColor = TealTint,
                            labelColor = PrimaryTeal
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when {
                isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = PrimaryTeal)
                    }
                }
                errorMessage != null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = errorMessage ?: stringResource(R.string.moderator_error_loading),
                            color = DangerRed,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                filteredReports.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.moderator_empty),
                            color = MutedText,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filteredReports, key = { it.id }) { report ->
                            ModeratorReportCard(
                                report = report,
                                isBusy = updatingReportId == report.id,
                                onVerify = {
                                    handleStatusChange(report, "verified", context.getString(R.string.moderator_verified_toast))
                                },
                                onResolve = {
                                    pendingAction = PendingAction(
                                        report = report,
                                        newStatus = "resolved",
                                        title = context.getString(R.string.moderator_resolve_title),
                                        message = context.getString(R.string.moderator_resolve_body),
                                        successToast = context.getString(R.string.moderator_resolved_toast),
                                    )
                                },
                                onReject = {
                                    pendingAction = PendingAction(
                                        report = report,
                                        newStatus = "rejected",
                                        title = context.getString(R.string.moderator_reject_title),
                                        message = context.getString(R.string.moderator_reject_body),
                                        successToast = context.getString(R.string.moderator_rejected_toast),
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeratorReportCard(
    report: HazardReport,
    isBusy: Boolean,
    onVerify: () -> Unit,
    onResolve: () -> Unit,
    onReject: () -> Unit
) {
    val categoryLabel = ReportCategory.entries
        .firstOrNull { !it.isCustom && it.key == report.category }
        ?.labelRes
        ?.let { stringResource(it) }
        ?: report.category.ifBlank { "General Hazard" }

    val statusLower = report.status.lowercase()
    val (badgeBg, badgeText, statusLabel) = when (statusLower) {
        "verified" -> Triple(LeafGreen.copy(alpha = 0.14f), LeafGreen, stringResource(R.string.reports_status_verified))
        "resolved" -> Triple(PrimaryTeal.copy(alpha = 0.14f), PrimaryTeal, stringResource(R.string.reports_status_resolved))
        "rejected" -> Triple(DangerRed.copy(alpha = 0.14f), DangerRed, stringResource(R.string.reports_status_rejected))
        else -> Triple(AlertAmber.copy(alpha = 0.22f), InkDark, stringResource(R.string.reports_status_unverified))
    }

    val justNow = stringResource(R.string.reports_time_now)
    val timeAgo = remember(report.createdAt) {
        val millis = when (val timestamp = report.createdAt) {
            is com.google.firebase.Timestamp -> timestamp.toDate().time
            is Number -> timestamp.toLong()
            else -> null
        }

        millis?.let {
            DateUtils.getRelativeTimeSpanString(
                it,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS
            ).toString()
        } ?: justNow
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, BorderLine),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Top Row: Category + Status Pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = categoryLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = InkDark,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = statusLabel,
                        color = badgeText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Location & Timestamp
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.LocationOn,
                    contentDescription = null,
                    tint = MutedText,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "${report.locationLabel.ifBlank { stringResource(R.string.reports_um_campus) }} • $timeAgo",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText
                )
            }

            // Original student description
            if (report.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = stringResource(R.string.moderator_original_report),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MutedText
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = report.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkDark
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            ReportAiSummary(report = report)

            // Evidence photo (loaded from Firebase Storage)
            report.photoPath?.takeIf { it.isNotBlank() }?.let { path ->
                Spacer(modifier = Modifier.height(10.dp))
                ReportEvidencePhoto(path = path)
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Moderator Action Buttons (48dp touch targets)
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (statusLower != "verified" && statusLower != "resolved") {
                    Button(
                        onClick = onVerify,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryTeal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.moderator_verify), fontWeight = FontWeight.SemiBold)
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (statusLower != "resolved") {
                        OutlinedButton(
                            onClick = onResolve,
                            enabled = !isBusy,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, LeafGreen),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LeafGreen),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.moderator_resolve), fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (statusLower != "rejected") {
                        OutlinedButton(
                            onClick = onReject,
                            enabled = !isBusy,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, DangerRed),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRed),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.moderator_reject), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

/** Loads the photo for a report: turns the Storage path into a download link, then shows it. */
@Composable
private fun ReportEvidencePhoto(path: String) {
    var url by remember(path) { mutableStateOf<String?>(null) }
    var failed by remember(path) { mutableStateOf(false) }

    LaunchedEffect(path) {
        try {
            url = FirebaseStorage.getInstance().reference.child(path).downloadUrl.await().toString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(160.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ScreenBg),
        contentAlignment = Alignment.Center
    ) {
        when {
            failed -> Text(
                text = stringResource(R.string.moderator_photo_unavailable),
                color = MutedText,
                style = MaterialTheme.typography.bodySmall
            )
            url == null -> CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.dp,
                color = PrimaryTeal
            )
            else -> AsyncImage(
                model = url,
                contentDescription = stringResource(R.string.reports_photo_preview),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun ReportAiSummary(
    report: HazardReport,
    modifier: Modifier = Modifier
) {
    val processingStatus = report.aiProcessingStatus

    val isCompleted =
        processingStatus == "completed" &&
                report.aiGeneratedBy == "ai" &&
                !report.aiSummary.isNullOrBlank()

    val isFallback =
        processingStatus == "fallback" ||
                report.aiGeneratedBy == "rules"

    val aiCategoryLabel = ReportCategory.entries
        .firstOrNull {
            it.key == report.aiCategory && !it.isCustom
        }
        ?.labelRes
        ?.let { stringResource(it) }
        ?: when (report.aiCategory) {
            "custom" -> stringResource(R.string.moderator_other_hazard)
            null -> stringResource(R.string.moderator_unknown)
            else -> report.aiCategory
        }

    Surface(
        modifier = modifier.fillMaxWidth(),

        shape = RoundedCornerShape(12.dp),

        color = if (isCompleted) {
            TealTint
        } else {
            ScreenBg
        },

        border = BorderStroke(
            1.dp,
            if (isCompleted) {
                PrimaryTeal.copy(alpha = 0.25f)
            } else {
                BorderLine
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when {
                isCompleted -> {
                    Text(
                        text = stringResource(R.string.moderator_ai_summary),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryTeal
                    )

                    Text(
                        text = report.aiSummary.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkDark
                    )

                    Text(
                        text = stringResource(R.string.moderator_ai_category, aiCategoryLabel),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryTeal
                    )

                    report.aiConfidence
                        ?.takeIf {
                            it.isFinite() && it in 0.0..1.0
                        }
                        ?.let { confidence ->
                            Text(
                                text = stringResource(R.string.moderator_ai_confidence, (confidence * 100).toInt()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedText
                            )
                        }

                    Text(
                        text = stringResource(R.string.moderator_ai_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedText
                    )
                }

                isFallback -> {
                    Text(
                        text = stringResource(R.string.moderator_manual_review),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = InkDark
                    )

                    Text(
                        text = report.aiSummary
                            ?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.moderator_ai_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText
                    )
                }

                processingStatus == "processing" -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = PrimaryTeal
                        )

                        Text(
                            text = stringResource(R.string.moderator_ai_processing),
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedText
                        )
                    }
                }

                else -> {
                    Text(
                        text = stringResource(R.string.moderator_ai_none),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MutedText
                    )

                    Text(
                        text = stringResource(R.string.moderator_ai_none_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText
                    )
                }
            }
        }
    }
}