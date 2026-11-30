package com.ecoalertum.android.learn.quiz

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The student's latest score for each quiz and phase, kept on the phone so the result screen can
 * always show "before vs after", even offline or before login. Firestore (`quizAttempts`) stays the
 * record used for the SDG 13.3 evaluation.
 */
interface QuizScoreStore {
    fun lastScore(quizId: String, phase: QuizPhase): Int?
    fun record(attempt: QuizAttempt)

    /** Goes up by one each time a score is saved, so the Progress page and badges refresh (FR5.3). */
    val changes: StateFlow<Int>
}

class SharedPrefsQuizScoreStore(context: Context) : QuizScoreStore {
    private val prefs = context.applicationContext.getSharedPreferences("quiz_scores", Context.MODE_PRIVATE)
    private val _changes = MutableStateFlow(0)
    override val changes: StateFlow<Int> = _changes.asStateFlow()

    override fun lastScore(quizId: String, phase: QuizPhase): Int? =
        prefs.getInt(key(quizId, phase), -1).takeIf { it >= 0 }

    override fun record(attempt: QuizAttempt) {
        prefs.edit().putInt(key(attempt.quizId, attempt.phase), attempt.score).apply()
        _changes.value += 1
    }

    private fun key(quizId: String, phase: QuizPhase) = "$quizId.${phase.value}"
}
