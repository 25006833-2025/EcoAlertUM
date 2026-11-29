package com.ecoalertum.android.learn.progress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FR5.3: which badges a student earns from their lessons and quiz scores. */
class BadgeRulesTest {

    private fun topic(
        id: String,
        lessonDone: Boolean = false,
        pre: Int? = null,
        post: Int? = null,
    ) = TopicProgress(id, "${id}_quiz", lessonDone, pre, post, maxScore = 5)

    private fun allTopics(vararg changed: TopicProgress): List<TopicProgress> {
        val byId = changed.associateBy { it.topic }
        return listOf("floods", "haze", "storms", "heat").map { byId[it] ?: topic(it) }
    }

    @Test
    fun newStudentHasNoBadges() {
        assertTrue(BadgeRules.earned(LearnProgress(allTopics(), quizzesTaken = 0)).isEmpty())
    }

    @Test
    fun firstQuizAndFirstLessonEarnStarterBadges() {
        val progress = LearnProgress(allTopics(topic("haze", lessonDone = true)), quizzesTaken = 1)
        assertEquals(setOf(Badge.FIRST_STEP, Badge.LESSON_LEARNER), BadgeRules.earned(progress))
    }

    @Test
    fun readyNeedsLessonAndFourOutOfFive() {
        val ready = topic("floods", lessonDone = true, post = 4)
        val lowScore = topic("floods", lessonDone = true, post = 3)
        val noLesson = topic("floods", lessonDone = false, post = 5)
        assertTrue(ready.isReady)
        assertFalse(lowScore.isReady)
        assertFalse(noLesson.isReady)
        assertTrue(Badge.FLOOD_READY in BadgeRules.earned(LearnProgress(allTopics(ready), 1)))
        assertFalse(Badge.FLOOD_READY in BadgeRules.earned(LearnProgress(allTopics(lowScore), 1)))
    }

    @Test
    fun improverNeedsHigherPostThanPre() {
        val better = LearnProgress(allTopics(topic("storms", pre = 2, post = 4)), 2)
        val same = LearnProgress(allTopics(topic("storms", pre = 3, post = 3)), 2)
        val onlyPre = LearnProgress(allTopics(topic("storms", pre = 1)), 1)
        assertTrue(Badge.IMPROVER in BadgeRules.earned(better))
        assertFalse(Badge.IMPROVER in BadgeRules.earned(same))
        assertFalse(Badge.IMPROVER in BadgeRules.earned(onlyPre))
    }

    @Test
    fun championNeedsAllFourReadyBadges() {
        val three = allTopics(
            topic("floods", true, 1, 5), topic("haze", true, 1, 5), topic("storms", true, 1, 4),
        )
        val four = three.map { if (it.topic == "heat") topic("heat", true, 1, 4) else it }
        assertFalse(Badge.CLIMATE_CHAMPION in BadgeRules.earned(LearnProgress(three, 6)))
        val all = BadgeRules.earned(LearnProgress(four, 8))
        assertTrue(Badge.CLIMATE_CHAMPION in all)
        assertEquals(Badge.entries.toSet(), all)
    }

    @Test
    fun badgeIdsAreUniqueAndEveryTopicHasAReadyBadge() {
        assertEquals(Badge.entries.size, Badge.entries.map { it.id }.toSet().size)
        listOf("floods", "haze", "storms", "heat").forEach { assertTrue(it, Badge.readyBadgeFor(it) != null) }
    }
}
