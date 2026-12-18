package com.ecoalertum.android.learn.quiz

import android.content.Context
import android.content.SharedPreferences
import com.ecoalertum.android.learn.progress.LearnAccounts
import com.ecoalertum.android.learn.progress.LearnSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The student's latest score for each quiz and phase, kept on the phone so the result screen can
 * always show "before vs after", even offline. Firestore (`quizAttempts`) stays the record used
 * for the SDG 13.3 evaluation. Each account has its own scores (Week 9).
 */
interface QuizScoreStore {
    fun lastScore(quizId: String, phase: QuizPhase): Int?
    fun record(attempt: QuizAttempt)

    /** Goes up by one each time a score is saved or the account changes, so the Progress page and badges refresh (FR5.3). */
    val changes: StateFlow<Int>

    /** Every saved score, keyed "quizId.phase". */
    fun allScores(): Map<String, Int>

    /** Saves these scores for the current account (used when merging the online copy). */
    fun restore(scores: Map<String, Int>)

    /** Uses this account's scores from now on. null = signed out. */
    fun switchAccount(uid: String?)
}

class SharedPrefsQuizScoreStore(context: Context, uid: String? = null) : QuizScoreStore {
    private val appContext = context.applicationContext
    private val _changes = MutableStateFlow(0)
    override val changes: StateFlow<Int> = _changes.asStateFlow()

    @Volatile private var prefs: SharedPreferences = open(null)

    init {
        switchAccount(uid)
    }

    override fun lastScore(quizId: String, phase: QuizPhase): Int? =
        prefs.getInt(key(quizId, phase), -1).takeIf { it >= 0 }

    override fun record(attempt: QuizAttempt) {
        prefs.edit().putInt(key(attempt.quizId, attempt.phase), attempt.score).apply()
        _changes.value += 1
    }

    override fun allScores(): Map<String, Int> =
        prefs.all.mapNotNull { (k, v) -> (v as? Int)?.let { k to it } }.toMap()

    override fun restore(scores: Map<String, Int>) {
        if (scores.isEmpty() || scores == allScores()) return
        val editor = prefs.edit()
        scores.forEach { (k, v) -> editor.putInt(k, v) }
        editor.apply()
        _changes.value += 1
    }

    override fun switchAccount(uid: String?) {
        prefs = open(uid)
        if (uid != null) claimSignedOutScoresOnce()
        _changes.value += 1
    }

    /**
     * Scores saved before Week 9 sit in the signed-out file. The first account to sign in on this
     * phone takes them over, so nobody loses progress when they update the app.
     */
    private fun claimSignedOutScoresOnce() {
        val signedOut = open(null)
        if (signedOut.getBoolean(CLAIMED, false)) return
        val editor = prefs.edit()
        signedOut.all.forEach { (k, v) -> if (v is Int && !prefs.contains(k)) editor.putInt(k, v) }
        editor.apply()
        signedOut.edit().putBoolean(CLAIMED, true).apply()
    }

    private fun open(uid: String?): SharedPreferences =
        appContext.getSharedPreferences(LearnAccounts.prefsName(FILE, uid), Context.MODE_PRIVATE)

    private fun key(quizId: String, phase: QuizPhase) = LearnSnapshot.scoreKey(quizId, phase.value)

    private companion object {
        const val FILE = "quiz_scores"
        const val CLAIMED = "_claimed_by_account"
    }
}
