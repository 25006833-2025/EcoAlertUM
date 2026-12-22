package com.ecoalertum.android.core.ui

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.Composable
import android.content.Intent
import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList

/**
 * The EN | BM switch in the side menu (Week 11 accessibility; Bahasa Malaysia was listed as future
 * work in the proposal, so it has no FR). Changes only this app's language, not the phone's.
 *
 * - Android 13 and newer: uses the system's per-app language, so the choice also shows in
 *   Settings > System > Languages > App languages, and Android restarts the screen by itself.
 * - Android 12 and older: saves the choice on the phone and applies it in MainActivity.
 */
object AppLanguage {
    const val ENGLISH = "en"
    const val MALAY = "ms"

    private const val PREFS = "app_language"
    private const val KEY = "tag"

    /** The language the app is showing now: [ENGLISH] or [MALAY]. */
    fun current(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val chosen = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            if (chosen != null && !chosen.isEmpty) return normalise(chosen[0].language)
        } else {
            saved(context)?.let { return it }
        }
        return normalise(context.resources.configuration.locales[0].language)
    }

    /**
     * Switches the app to [tag] and starts the main screen again. A full restart (not recreate())
     * so every ViewModel is made again and picks up the new language; the login is kept.
     */
    fun set(activity: Activity, tag: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.getSystemService(LocaleManager::class.java)?.applicationLocales = LocaleList.forLanguageTags(tag)
        } else {
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).apply()
        }
        val restart = Intent(activity, activity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity.startActivity(restart)
        activity.finish()
    }

    /** Android 12 and older: gives the activity a context in the saved language. Call from attachBaseContext. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = saved(base) ?: return base
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList.forLanguageTags(tag))
        return base.createConfigurationContext(config)
    }

    private fun saved(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)

    private fun normalise(language: String): String = if (language == MALAY) MALAY else ENGLISH
}

/** "en" or "ms": the language the screen is showing right now. Use for bundled text (LocalizedText). */
@Composable
fun appLanguage(): String =
    if (LocalConfiguration.current.locales[0].language == AppLanguage.MALAY) AppLanguage.MALAY else AppLanguage.ENGLISH

/** The Activity behind a Compose context (LocalContext can be a wrapper around it). */
fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
