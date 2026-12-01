package com.ecoalertum.android.alerts

import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.model.Level
import com.ecoalertum.android.core.data.model.ReadingType

/**
 * FR2.2: which alerts this student wants as push notifications. Saved on the phone.
 * Danger alerts are always sent, whatever is chosen here.
 */
data class AlertPreferences(
    val enabledHazards: Set<HazardType> = HazardType.entries.toSet(),
    val minLevel: Level = Level.WARNING,
)

/**
 * Turns preferences into FCM topic names (architecture.md decision 6).
 * One topic per alert type and level, e.g. `alerts_flood_level_warning`. The server sends each
 * alert to the topic for its type and current level, so the phone only has to subscribe.
 */
object AlertTopics {

    /** Levels that can be pushed, lowest first. Normal never raises an alert. */
    val PUSH_LEVELS = listOf(Level.ADVISORY, Level.WARNING, Level.DANGER)

    /** The word used in topic names. Firestore stores Advisory as "alert", so it is mapped here, in one place. */
    fun levelWord(level: Level): String = when (level) {
        Level.ADVISORY -> "advisory"
        Level.WARNING -> "warning"
        Level.DANGER -> "danger"
        Level.NORMAL -> error("Normal readings never raise an alert")
    }

    fun topic(type: ReadingType, level: Level): String = "alerts_${type.value}_${levelWord(level)}"

    /** All 12 topics: 4 alert types × 3 levels. */
    val ALL: Set<String> =
        ReadingType.entries.flatMap { type -> PUSH_LEVELS.map { topic(type, it) } }.toSet()

    /** Topics to subscribe to: chosen hazards from the minimum level up, plus every Danger topic. */
    fun topicsFor(prefs: AlertPreferences): Set<String> =
        ReadingType.entries.flatMap { type ->
            PUSH_LEVELS
                .filter { level ->
                    level == Level.DANGER ||
                            (type.hazardType in prefs.enabledHazards && level >= prefs.minLevel)
                }
                .map { topic(type, it) }
        }.toSet()
}


/** Whether these settings want a notification for [level] alerts about [hazard]. Same rule as [AlertTopics.topicsFor]. */
fun AlertPreferences.wants(hazard: HazardType, level: Level): Boolean =
    level == Level.DANGER || (level != Level.NORMAL && hazard in enabledHazards && level >= minLevel)