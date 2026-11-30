package com.ecoalertum.android.core.data.freshness

import android.content.Context

/**
 * When the server last confirmed a list (epoch millis), kept across app restarts. Alerts have no
 * `fetchedAt`, so this is the "last updated" time shown when they come from the offline cache.
 */
interface SyncTimeStore {
    fun lastSyncedAt(key: String): Long?
    fun markSynced(key: String, millis: Long)
}

class InMemorySyncTimeStore : SyncTimeStore {
    private val times = mutableMapOf<String, Long>()
    override fun lastSyncedAt(key: String): Long? = times[key]
    override fun markSynced(key: String, millis: Long) {
        times[key] = millis
    }
}

class SharedPrefsSyncTimeStore(context: Context) : SyncTimeStore {
    private val prefs = context.applicationContext.getSharedPreferences("sync_times", Context.MODE_PRIVATE)

    override fun lastSyncedAt(key: String): Long? = prefs.getLong(key, 0L).takeIf { it > 0 }

    override fun markSynced(key: String, millis: Long) {
        prefs.edit().putLong(key, millis).apply()
    }
}
