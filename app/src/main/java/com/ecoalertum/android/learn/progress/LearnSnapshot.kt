package com.ecoalertum.android.learn.progress

/**
 * Everything Module 5 saves for one account: the latest score for each quiz and phase, and the
 * finished lessons. Score keys are "quizId.phase", e.g. "flood_safety_01.pre".
 */
data class LearnSnapshot(
    val scores: Map<String, Int> = emptyMap(),
    val completedLessons: Set<String> = emptySet(),
) {
    val isEmpty: Boolean get() = scores.isEmpty() && completedLessons.isEmpty()

    /**
     * Combines this phone's progress with the copy saved online.
     * Lessons: finished on either side counts as finished.
     * Scores: the phone's value wins (it is the newest on this device); the online copy fills in
     * quizzes this phone has never seen, e.g. after a reinstall or on a new phone.
     */
    fun mergedWith(online: LearnSnapshot): LearnSnapshot = LearnSnapshot(
        scores = online.scores + scores,
        completedLessons = completedLessons + online.completedLessons,
    )

    /** Shape stored in `users/{uid}.learnProgress.quizScores`: quizId -> phase -> score. */
    fun scoresForFirestore(): Map<String, Map<String, Int>> {
        val byQuiz = mutableMapOf<String, MutableMap<String, Int>>()
        for ((key, score) in scores) {
            val (quizId, phase) = splitKey(key) ?: continue
            byQuiz.getOrPut(quizId) { mutableMapOf() }[phase] = score
        }
        return byQuiz
    }

    companion object {
        fun scoreKey(quizId: String, phase: String): String = "$quizId.$phase"

        /** Reads `quizScores` back. Skips anything that is not a number, so a bad document can't crash the app. */
        fun scoresFromFirestore(raw: Any?): Map<String, Int> {
            val quizzes = raw as? Map<*, *> ?: return emptyMap()
            val result = mutableMapOf<String, Int>()
            for ((quizId, phases) in quizzes) {
                if (quizId !is String || phases !is Map<*, *>) continue
                for ((phase, score) in phases) {
                    if (phase is String && score is Number) result[scoreKey(quizId, phase)] = score.toInt()
                }
            }
            return result
        }

        private fun splitKey(key: String): Pair<String, String>? {
            val dot = key.lastIndexOf('.')
            if (dot <= 0 || dot == key.length - 1) return null
            return key.substring(0, dot) to key.substring(dot + 1)
        }
    }
}

/** Each account gets its own SharedPreferences file. Signed out keeps the original file name. */
object LearnAccounts {
    fun prefsName(base: String, uid: String?): String = if (uid.isNullOrBlank()) base else "${base}_$uid"
}
