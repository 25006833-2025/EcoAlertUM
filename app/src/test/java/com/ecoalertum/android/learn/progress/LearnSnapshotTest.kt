package com.ecoalertum.android.learn.progress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnSnapshotTest {

    @Test
    fun mergeKeepsLessonsFinishedOnEitherSide() {
        val phone = LearnSnapshot(completedLessons = setOf("flood_lesson_01"))
        val online = LearnSnapshot(completedLessons = setOf("haze_lesson_01"))

        assertEquals(setOf("flood_lesson_01", "haze_lesson_01"), phone.mergedWith(online).completedLessons)
    }

    @Test
    fun mergePrefersPhoneScoreAndFillsGapsFromOnline() {
        val phone = LearnSnapshot(scores = mapOf("flood_safety_01.post" to 5))
        val online = LearnSnapshot(scores = mapOf("flood_safety_01.post" to 2, "flood_safety_01.pre" to 1))

        val merged = phone.mergedWith(online).scores

        assertEquals(5, merged["flood_safety_01.post"])
        assertEquals(1, merged["flood_safety_01.pre"])
    }

    @Test
    fun mergeWithEmptyOnlineCopyChangesNothing() {
        val phone = LearnSnapshot(mapOf("haze_safety_01.pre" to 3), setOf("haze_lesson_01"))

        assertEquals(phone, phone.mergedWith(LearnSnapshot()))
    }

    @Test
    fun scoresSurviveTheTripToFirestoreAndBack() {
        val scores = mapOf("flood_safety_01.pre" to 2, "flood_safety_01.post" to 5, "haze_safety_01.pre" to 1)
        val stored = LearnSnapshot(scores = scores).scoresForFirestore()

        assertEquals(mapOf("pre" to 2, "post" to 5), stored["flood_safety_01"])
        assertEquals(scores, LearnSnapshot.scoresFromFirestore(stored))
    }

    @Test
    fun readsFirestoreLongsAndSkipsBadValues() {
        // Firestore gives whole numbers back as Long.
        val raw = mapOf("flood_safety_01" to mapOf("pre" to 3L, "post" to "oops"), "junk" to 7)

        assertEquals(mapOf("flood_safety_01.pre" to 3), LearnSnapshot.scoresFromFirestore(raw))
        assertTrue(LearnSnapshot.scoresFromFirestore(null).isEmpty())
    }

    @Test
    fun eachAccountGetsItsOwnFile() {
        assertEquals("quiz_scores", LearnAccounts.prefsName("quiz_scores", null))
        assertEquals("quiz_scores_abc123", LearnAccounts.prefsName("quiz_scores", "abc123"))
    }
}
