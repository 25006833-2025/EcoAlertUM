package com.ecoalertum.android.learn.progress

import com.ecoalertum.android.learn.lesson.LessonProgressStore
import com.ecoalertum.android.learn.quiz.QuizAttempt
import com.ecoalertum.android.learn.quiz.QuizPhase
import com.ecoalertum.android.learn.quiz.QuizScoreStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LearnAccountSyncTest {

    @Test
    fun eachAccountSeesOnlyItsOwnProgress() = runTest {
        val sync = syncScope()
        val account = MutableStateFlow<String?>("aisyah")
        val quiz = FakeQuizScoreStore()
        val lessons = FakeLessonProgressStore()
        LearnAccountSync(account, quiz, lessons, FakeRemote(), sync).start()
        advanceUntilIdle()

        lessons.markCompleted("flood_lesson_01")
        quiz.restore(mapOf("flood_safety_01.pre" to 4))

        account.value = "faiz"
        advanceUntilIdle()
        assertTrue(lessons.completed.value.isEmpty())
        assertTrue(quiz.allScores().isEmpty())

        account.value = "aisyah"
        advanceUntilIdle()
        assertEquals(setOf("flood_lesson_01"), lessons.completed.value)
        assertEquals(4, quiz.allScores()["flood_safety_01.pre"])
        sync.cancel()
    }

    @Test
    fun signInOnNewPhoneRestoresOnlineCopyAndSavesChanges() = runTest {
        val sync = syncScope()
        val remote = FakeRemote()
        remote.saved["aisyah"] = LearnSnapshot(mapOf("haze_safety_01.post" to 3), setOf("haze_lesson_01"))
        val quiz = FakeQuizScoreStore()
        val lessons = FakeLessonProgressStore()
        LearnAccountSync(MutableStateFlow("aisyah"), quiz, lessons, remote, sync).start()
        advanceUntilIdle()

        assertEquals(setOf("haze_lesson_01"), lessons.completed.value)
        assertEquals(3, quiz.allScores()["haze_safety_01.post"])

        lessons.markCompleted("heat_lesson_01")
        advanceUntilIdle()
        assertEquals(setOf("haze_lesson_01", "heat_lesson_01"), remote.saved["aisyah"]?.completedLessons)
        sync.cancel()
    }

    @Test
    fun signedOutNeverTouchesTheOnlineCopy() = runTest {
        val sync = syncScope()
        val remote = FakeRemote()
        LearnAccountSync(MutableStateFlow(null), FakeQuizScoreStore(), FakeLessonProgressStore(), remote, sync).start()
        advanceUntilIdle()

        assertEquals(0, remote.loads)
        assertTrue(remote.saved.isEmpty())
        sync.cancel()
    }

    // The sync runs forever, so it gets its own scope on the test clock (backgroundScope is not
    // run by advanceUntilIdle). Each test cancels it at the end.
    private fun TestScope.syncScope() = CoroutineScope(StandardTestDispatcher(testScheduler))

    private class FakeRemote : LearnProgressRemote {
        val saved = mutableMapOf<String, LearnSnapshot>()
        var loads = 0
        override suspend fun load(uid: String): LearnSnapshot? {
            loads++
            return saved[uid] ?: LearnSnapshot()
        }
        override suspend fun save(uid: String, snapshot: LearnSnapshot) {
            saved[uid] = snapshot
        }
    }

    private class FakeQuizScoreStore : QuizScoreStore {
        private val byAccount = mutableMapOf<String?, MutableMap<String, Int>>()
        private var current: String? = null
        private val scores get() = byAccount.getOrPut(current) { mutableMapOf() }
        override val changes = MutableStateFlow(0)
        override fun lastScore(quizId: String, phase: QuizPhase) = scores["$quizId.${phase.value}"]
        override fun record(attempt: QuizAttempt) {
            scores["${attempt.quizId}.${attempt.phase.value}"] = attempt.score
            changes.value += 1
        }
        override fun allScores(): Map<String, Int> = scores.toMap()
        override fun restore(scores: Map<String, Int>) {
            this.scores.putAll(scores)
            changes.value += 1
        }
        override fun switchAccount(uid: String?) {
            current = uid
            changes.value += 1
        }
    }

    private class FakeLessonProgressStore : LessonProgressStore {
        private val byAccount = mutableMapOf<String?, Set<String>>()
        private var current: String? = null
        private val _completed = MutableStateFlow<Set<String>>(emptySet())
        override val completed: StateFlow<Set<String>> = _completed
        override fun markCompleted(lessonId: String) = save(_completed.value + lessonId)
        override fun restore(lessonIds: Set<String>) = save(_completed.value + lessonIds)
        override fun switchAccount(uid: String?) {
            current = uid
            _completed.value = byAccount[uid].orEmpty()
        }
        private fun save(updated: Set<String>) {
            byAccount[current] = updated
            _completed.value = updated
        }
    }
}
