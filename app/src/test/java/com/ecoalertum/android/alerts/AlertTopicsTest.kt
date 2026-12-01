package com.ecoalertum.android.alerts

import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.model.Level
import com.ecoalertum.android.core.data.model.ReadingType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertTopicsTest {

    @Test
    fun advisoryTopicUsesTheWordAdvisoryNotTheStoredAlert() {
        assertEquals("alerts_flood_level_advisory", AlertTopics.topic(ReadingType.FLOOD_LEVEL, Level.ADVISORY))
    }

    @Test
    fun thereAreTwelveTopics() {
        assertEquals(12, AlertTopics.ALL.size)
    }

    @Test
    fun defaultSettingsSubscribeFromWarningUpForEveryHazard() {
        val topics = AlertTopics.topicsFor(AlertPreferences())
        assertEquals(8, topics.size) // 4 alert types × (warning, danger)
        assertFalse("alerts_rainfall_advisory" in topics)
        assertTrue("alerts_air_quality_warning" in topics)
    }

    @Test
    fun advisoryMinimumGetsEveryTopic() {
        assertEquals(AlertTopics.ALL, AlertTopics.topicsFor(AlertPreferences(minLevel = Level.ADVISORY)))
    }

    @Test
    fun turningOffAHazardStillKeepsItsDangerTopic() {
        val topics = AlertTopics.topicsFor(
            AlertPreferences(enabledHazards = setOf(HazardType.RAIN, HazardType.HAZE), minLevel = Level.ADVISORY),
        )
        assertTrue("alerts_flood_level_danger" in topics)
        assertFalse("alerts_flood_level_warning" in topics)
        assertFalse("alerts_flood_level_advisory" in topics)
    }

    @Test
    fun rainCoversBothWeatherWarningsAndRainfall() {
        val topics = AlertTopics.topicsFor(AlertPreferences(enabledHazards = setOf(HazardType.RAIN)))
        assertTrue("alerts_weather_warning_warning" in topics)
        assertTrue("alerts_rainfall_warning" in topics)
    }

    @Test
    fun everythingTurnedOffStillGetsAllDangerTopics() {
        val topics = AlertTopics.topicsFor(AlertPreferences(enabledHazards = emptySet()))
        assertEquals(ReadingType.entries.map { AlertTopics.topic(it, Level.DANGER) }.toSet(), topics)
    }

    @Test
    fun wantsFollowsTheSameRuleAsTheTopics() {
        val prefs = AlertPreferences(enabledHazards = setOf(HazardType.RAIN), minLevel = Level.WARNING)
        assertTrue(prefs.wants(HazardType.RAIN, Level.WARNING))
        assertFalse(prefs.wants(HazardType.RAIN, Level.ADVISORY))
        assertFalse(prefs.wants(HazardType.FLOOD, Level.WARNING))
        assertTrue(prefs.wants(HazardType.FLOOD, Level.DANGER)) // Danger is always wanted
        assertFalse(prefs.wants(HazardType.RAIN, Level.NORMAL))
    }
}