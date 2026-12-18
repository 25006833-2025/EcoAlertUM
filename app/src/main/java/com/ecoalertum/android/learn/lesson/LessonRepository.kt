package com.ecoalertum.android.learn.lesson

import android.content.Context
import android.content.SharedPreferences
import com.ecoalertum.android.learn.progress.LearnAccounts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lesson content. Bundled in the app for v1; can move to Firestore later without changing screens. */
interface LessonRepository {
    fun getLessons(): List<Lesson>
    fun forTopic(topic: String): Lesson? = getLessons().firstOrNull { it.topic == topic }
}

/** Reads the lessons once from the bundled JSON. */
class BundledLessonRepository(private val readJson: () -> String) : LessonRepository {
    private val loaded: List<Lesson> by lazy { LessonContentParser.parse(readJson()) }
    override fun getLessons(): List<Lesson> = loaded
}

/** Which lessons this student has finished, kept on the phone. Each account has its own list (Week 9). */
interface LessonProgressStore {
    /** IDs of finished lessons. Updates as soon as a lesson is marked done or the account changes. */
    val completed: StateFlow<Set<String>>
    fun markCompleted(lessonId: String)

    /** Adds these lessons for the current account (used when merging the online copy). */
    fun restore(lessonIds: Set<String>)

    /** Uses this account's list from now on. null = signed out. */
    fun switchAccount(uid: String?)
}

class SharedPrefsLessonProgressStore(context: Context, uid: String? = null) : LessonProgressStore {
    private val appContext = context.applicationContext
    @Volatile private var prefs: SharedPreferences = open(null)
    private val _completed = MutableStateFlow(read(prefs))
    override val completed: StateFlow<Set<String>> = _completed.asStateFlow()

    init {
        switchAccount(uid)
    }

    override fun markCompleted(lessonId: String) {
        if (lessonId in _completed.value) return
        save(_completed.value + lessonId)
    }

    override fun restore(lessonIds: Set<String>) {
        val updated = _completed.value + lessonIds
        if (updated != _completed.value) save(updated)
    }

    override fun switchAccount(uid: String?) {
        prefs = open(uid)
        if (uid != null) claimSignedOutLessonsOnce()
        _completed.value = read(prefs)
    }

    /** Same as the quiz scores: the first account to sign in takes over lessons saved before Week 9. */
    private fun claimSignedOutLessonsOnce() {
        val signedOut = open(null)
        if (signedOut.getBoolean(CLAIMED, false)) return
        val merged = read(prefs) + read(signedOut)
        prefs.edit().putStringSet(KEY, merged).apply()
        signedOut.edit().putBoolean(CLAIMED, true).apply()
    }

    private fun save(updated: Set<String>) {
        prefs.edit().putStringSet(KEY, updated).apply()
        _completed.value = updated
    }

    private fun read(p: SharedPreferences): Set<String> = p.getStringSet(KEY, emptySet()).orEmpty().toSet()

    private fun open(uid: String?): SharedPreferences =
        appContext.getSharedPreferences(LearnAccounts.prefsName(FILE, uid), Context.MODE_PRIVATE)

    private companion object {
        const val FILE = "lesson_progress"
        const val KEY = "completed"
        const val CLAIMED = "_claimed_by_account"
    }
}
