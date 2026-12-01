package com.ecoalertum.android.alerts

import android.content.Context
import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.model.Level

/** FR2.2: saves the alert settings on the phone, so they work without login or signal. */
interface AlertPreferencesStore {
    fun load(): AlertPreferences
    fun save(preferences: AlertPreferences)
}

class SharedPrefsAlertPreferencesStore(context: Context) : AlertPreferencesStore {

    private val prefs = context.applicationContext.getSharedPreferences("alert_preferences", Context.MODE_PRIVATE)

    override fun load(): AlertPreferences {
        val hazards = prefs.getStringSet(KEY_HAZARDS, null)
            ?.mapNotNull { name -> HazardType.entries.firstOrNull { it.name == name } }
            ?.toSet()
            ?: HazardType.entries.toSet()
        val minLevel = Level.fromValue(prefs.getString(KEY_MIN_LEVEL, null))
            .takeIf { it in AlertTopics.PUSH_LEVELS }
            ?: Level.WARNING
        return AlertPreferences(hazards, minLevel)
    }

    override fun save(preferences: AlertPreferences) {
        prefs.edit()
            .putStringSet(KEY_HAZARDS, preferences.enabledHazards.map { it.name }.toSet())
            .putString(KEY_MIN_LEVEL, preferences.minLevel.value)
            .apply()
    }

    private companion object {
        const val KEY_HAZARDS = "enabled_hazards"
        const val KEY_MIN_LEVEL = "min_level"
    }
}