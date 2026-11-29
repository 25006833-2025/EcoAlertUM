package com.ecoalertum.android.learn.progress

/** One topic's progress: whether its lesson is done and the latest pre and post quiz scores. */
data class TopicProgress(
    val topic: String,
    val quizId: String?,
    val lessonDone: Boolean,
    val preScore: Int?,
    val postScore: Int?,
    val maxScore: Int,
) {
    /** Lesson done and a post-quiz score of at least 80% (4 out of 5). */
    val isReady: Boolean
        get() = lessonDone && postScore != null && maxScore > 0 &&
            postScore * 100 >= maxScore * BadgeRules.READY_PERCENT

    /** Post minus pre, or null until both quizzes are taken. */
    val gain: Int? get() = if (preScore != null && postScore != null) postScore - preScore else null
}

/** Everything the Progress page shows (FR5.3). Built by [ProgressRepository]. */
data class LearnProgress(
    val topics: List<TopicProgress>,
    /** Quiz attempts that have a saved score (pre, post and practice, latest per quiz and phase). */
    val quizzesTaken: Int,
) {
    val lessonsDone: Int get() = topics.count { it.lessonDone }
    val badges: Set<Badge> get() = BadgeRules.earned(this)

    companion object {
        val EMPTY = LearnProgress(emptyList(), 0)
    }
}

/** Which badges a student has earned. Kept apart from the UI so it can be unit-tested. */
object BadgeRules {
    const val READY_PERCENT = 80

    fun earned(progress: LearnProgress): Set<Badge> = buildSet {
        if (progress.quizzesTaken > 0) add(Badge.FIRST_STEP)
        if (progress.lessonsDone > 0) add(Badge.LESSON_LEARNER)
        progress.topics.filter { it.isReady }.forEach { topic -> Badge.readyBadgeFor(topic.topic)?.let { add(it) } }
        if (progress.topics.any { (it.gain ?: 0) > 0 }) add(Badge.IMPROVER)
        if (containsAll(Badge.TOPIC_BADGES)) add(Badge.CLIMATE_CHAMPION)
    }
}
