package com.ecoalertum.android.learn

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ecoalertum.android.R
import com.ecoalertum.android.learn.progress.Badge
import com.ecoalertum.android.learn.progress.LearnProgress
import com.ecoalertum.android.learn.progress.ProgressViewModel
import com.ecoalertum.android.learn.progress.TopicProgress
import com.ecoalertum.android.ui.theme.EcoAlertUMTheme
import com.ecoalertum.android.ui.theme.LeafGreen
import com.ecoalertum.android.ui.theme.LeafTint

/**
 * My progress & badges (Module 5, FR5.3): lessons done, before-vs-after quiz scores per topic,
 * and the badge collection. Everything comes from data saved on the phone, so it works offline.
 */
@Composable
fun ProgressScreen(
    modifier: Modifier = Modifier,
    viewModel: ProgressViewModel = viewModel(factory = ProgressViewModel.Factory),
) {
    val progress by viewModel.uiState.collectAsStateWithLifecycle()
    ProgressContent(progress, modifier)
}

@Composable
internal fun ProgressContent(progress: LearnProgress, modifier: Modifier = Modifier) {
    val earned = progress.badges
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Summary
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
            StatTile("${progress.lessonsDone}/${progress.topics.size}", R.string.progress_lessons_done, Modifier.weight(1f))
            StatTile("${progress.quizzesTaken}", R.string.progress_quizzes_taken, Modifier.weight(1f))
            StatTile("${earned.size}/${Badge.entries.size}", R.string.progress_badges_earned, Modifier.weight(1f))
        }

        // Before vs after, per topic
        SectionHeader(R.string.progress_scores_title, R.string.progress_scores_body)
        progress.topics.forEach { TopicScoreCard(it) }

        // Badges
        SectionHeader(R.string.progress_badges_title, R.string.progress_badges_body)
        Badge.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                row.forEach { BadgeCard(it, it in earned, Modifier.weight(1f).fillMaxHeight()) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatTile(value: String, @StringRes label: Int, modifier: Modifier = Modifier) {
    val labelText = stringResource(label)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier
            .fillMaxHeight()
            .clearAndSetSemantics { contentDescription = "$labelText: $value" },
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            Text(labelText, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun SectionHeader(@StringRes title: Int, @StringRes body: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TopicScoreCard(progress: TopicProgress) {
    val topic = LearnTopic.from(progress.topic)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(36.dp).background(topic.container, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(topic.icon, contentDescription = null, tint = topic.onContainer, modifier = Modifier.size(20.dp))
                }
                Text(
                    stringResource(topicName(topic)),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                if (progress.lessonDone) {
                    Surface(shape = RoundedCornerShape(50), color = LeafTint, contentColor = LeafGreen) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                            Text(stringResource(R.string.progress_lesson_done), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            ScoreBar(stringResource(R.string.quiz_pre_label), progress.preScore, progress.maxScore, MaterialTheme.colorScheme.outline)
            ScoreBar(stringResource(R.string.quiz_post_label), progress.postScore, progress.maxScore, LeafGreen)
            val gain = progress.gain
            val improved = (gain ?: 0) > 0
            Text(
                text = when {
                    progress.preScore == null -> stringResource(R.string.quiz_need_pre)
                    gain == null -> stringResource(R.string.quiz_need_post)
                    gain > 0 -> stringResource(R.string.quiz_gain_up, gain)
                    gain == 0 -> stringResource(R.string.quiz_gain_same)
                    else -> stringResource(R.string.quiz_gain_down)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (improved) LeafGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (improved) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun ScoreBar(label: String, score: Int?, max: Int, color: Color) {
    val description = if (score == null) {
        stringResource(R.string.progress_score_none_cd, label)
    } else {
        stringResource(R.string.progress_score_cd, label, score, max)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(76.dp))
        Box(
            Modifier
                .weight(1f)
                .height(10.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (score != null && max > 0) {
                Box(
                    Modifier
                        .fillMaxWidth(score.coerceIn(0, max) / max.toFloat())
                        .fillMaxHeight()
                        .background(color, CircleShape),
                )
            }
        }
        Text(
            if (score == null) "\u2013" else "$score/$max",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            modifier = Modifier.width(36.dp),
        )
    }
}

@Composable
private fun BadgeCard(badge: Badge, earned: Boolean, modifier: Modifier = Modifier) {
    val title = stringResource(badge.title)
    val howTo = stringResource(badge.howTo)
    val description = stringResource(
        if (earned) R.string.progress_badge_cd_earned else R.string.progress_badge_cd_locked, title, howTo,
    )
    val fg = if (earned) badge.onContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (earned) badge.container else MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (earned) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier
                        .size(44.dp)
                        .background(if (earned) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (earned) badge.icon else Icons.Filled.Lock,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(if (earned) 24.dp else 20.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (earned) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            }
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = fg)
            Text(howTo, style = MaterialTheme.typography.bodySmall, color = fg)
        }
    }
}

@StringRes
private fun topicName(topic: LearnTopic): Int = when (topic) {
    LearnTopic.FLOODS -> R.string.progress_topic_floods
    LearnTopic.HAZE -> R.string.progress_topic_haze
    LearnTopic.STORMS -> R.string.progress_topic_storms
    LearnTopic.HEAT -> R.string.progress_topic_heat
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun ProgressPreview() {
    val progress = LearnProgress(
        topics = listOf(
            TopicProgress("floods", "flood_safety_01", lessonDone = true, preScore = 2, postScore = 5, maxScore = 5),
            TopicProgress("haze", "haze_safety_01", lessonDone = true, preScore = 3, postScore = null, maxScore = 5),
            TopicProgress("storms", "storm_safety_01", lessonDone = false, preScore = null, postScore = null, maxScore = 5),
            TopicProgress("heat", "heat_safety_01", lessonDone = false, preScore = 4, postScore = 4, maxScore = 5),
        ),
        quizzesTaken = 4,
    )
    EcoAlertUMTheme {
        Surface(color = MaterialTheme.colorScheme.background) { ProgressContent(progress) }
    }
}
