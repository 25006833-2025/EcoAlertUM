package com.ecoalertum.android.learn.progress

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.ecoalertum.android.R
import com.ecoalertum.android.learn.LearnTopic
import com.ecoalertum.android.learn.lineIcon
import com.ecoalertum.android.ui.theme.AlertAmber
import com.ecoalertum.android.ui.theme.AmberInk
import com.ecoalertum.android.ui.theme.AmberTint
import com.ecoalertum.android.ui.theme.Ink
import com.ecoalertum.android.ui.theme.LeafGreen
import com.ecoalertum.android.ui.theme.LeafTint
import com.ecoalertum.android.ui.theme.PrimaryTeal
import com.ecoalertum.android.ui.theme.TealTint

/**
 * The badges a student can earn (FR5.3). Definitions are bundled in the app; only the earned
 * [id]s are saved to the user's Firestore profile (`users/{uid}.badges`, docs/data-models.md).
 * [BadgeRules] decides which ones are earned.
 */
enum class Badge(
    val id: String,
    val container: Color,
    val onContainer: Color,
    val icon: ImageVector,
    @param:StringRes val title: Int,
    @param:StringRes val howTo: Int,
) {
    FIRST_STEP(
        "first_step", LeafTint, LeafGreen,
        lineIcon("sprout", "M12 21v-8M12 13c0-4 3-6 7-6 0 4-3 6-7 6zM12 15c0-3-2-5-6-5 0 3 2 5 6 5"),
        R.string.badge_first_step, R.string.badge_first_step_how,
    ),
    LESSON_LEARNER(
        "lesson_learner", TealTint, PrimaryTeal,
        lineIcon("book", "M4 19V5a2 2 0 0 1 2-2h14v14H6a2 2 0 0 0-2 2a2 2 0 0 0 2 2h14"),
        R.string.badge_lesson_learner, R.string.badge_lesson_learner_how,
    ),
    FLOOD_READY(
        "flood_ready", LearnTopic.FLOODS.container, LearnTopic.FLOODS.onContainer, LearnTopic.FLOODS.icon,
        R.string.badge_flood_ready, R.string.badge_flood_ready_how,
    ),
    HAZE_READY(
        "haze_ready", LearnTopic.HAZE.container, LearnTopic.HAZE.onContainer, LearnTopic.HAZE.icon,
        R.string.badge_haze_ready, R.string.badge_haze_ready_how,
    ),
    STORM_READY(
        "storm_ready", LearnTopic.STORMS.container, LearnTopic.STORMS.onContainer, LearnTopic.STORMS.icon,
        R.string.badge_storm_ready, R.string.badge_storm_ready_how,
    ),
    HEAT_READY(
        "heat_ready", LearnTopic.HEAT.container, LearnTopic.HEAT.onContainer, LearnTopic.HEAT.icon,
        R.string.badge_heat_ready, R.string.badge_heat_ready_how,
    ),
    IMPROVER(
        "improver", AmberTint, AmberInk,
        lineIcon("trend", "M3 17l6-6 4 4 8-8M15 7h6v6"),
        R.string.badge_improver, R.string.badge_improver_how,
    ),
    CLIMATE_CHAMPION(
        "climate_champion", AlertAmber, Ink,
        lineIcon("trophy", "M8 21h8M12 17v4M7 4h10v5a5 5 0 0 1-10 0zM7 6H4a3 3 0 0 0 3 4M17 6h3a3 3 0 0 1-3 4"),
        R.string.badge_climate_champion, R.string.badge_climate_champion_how,
    );

    companion object {
        /** The four "ready" badges, one per hazard topic. Earning all of them gives [CLIMATE_CHAMPION]. */
        val TOPIC_BADGES = listOf(FLOOD_READY, HAZE_READY, STORM_READY, HEAT_READY)

        fun readyBadgeFor(topic: String): Badge? = when (topic) {
            LearnTopic.FLOODS.id -> FLOOD_READY
            LearnTopic.HAZE.id -> HAZE_READY
            LearnTopic.STORMS.id -> STORM_READY
            LearnTopic.HEAT.id -> HEAT_READY
            else -> null
        }
    }
}
