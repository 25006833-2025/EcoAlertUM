package com.ecoalertum.android.learn.progress

import com.ecoalertum.android.learn.LearnTopic
import com.ecoalertum.android.learn.lesson.LessonProgressStore
import com.ecoalertum.android.learn.lesson.LessonRepository
import com.ecoalertum.android.learn.quiz.QuizPhase
import com.ecoalertum.android.learn.quiz.QuizRepository
import com.ecoalertum.android.learn.quiz.QuizScoreStore
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * Builds the student's [LearnProgress] from what is already saved on the phone: finished lessons
 * (FR5.2) and the latest pre/post quiz scores (FR5.1). Works offline and before login.
 * Earned badges are also copied to the Firestore profile when the student is signed in.
 */
class ProgressRepository(
    private val quizRepository: QuizRepository,
    private val lessonRepository: LessonRepository,
    private val lessonProgressStore: LessonProgressStore,
    private val quizScoreStore: QuizScoreStore,
    private val badgeSync: BadgeSync,
    private val syncScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    /** Updates whenever a lesson is finished or a quiz score is saved. */
    val progress: Flow<LearnProgress> =
        combine(lessonProgressStore.completed, quizScoreStore.changes) { done, _ -> build(done) }
            .onEach { progress ->
                val ids = progress.badges.map { it.id }.toSet()
                // Never blocks the screen: the upload runs on its own.
                syncScope.launch { badgeSync.sync(ids) }
            }

    fun current(): LearnProgress = build(lessonProgressStore.completed.value)

    private fun build(completedLessonIds: Set<String>): LearnProgress {
        val quizzes = quizRepository.getQuizzes()
        val lessons = lessonRepository.getLessons().associateBy { it.topic }
        val topics = LearnTopic.entries.map { topic ->
            val quiz = quizzes.firstOrNull { it.topic == topic.id }
            TopicProgress(
                topic = topic.id,
                quizId = quiz?.id,
                lessonDone = lessons[topic.id]?.id?.let { it in completedLessonIds } == true,
                preScore = quiz?.let { quizScoreStore.lastScore(it.id, QuizPhase.PRE) },
                postScore = quiz?.let { quizScoreStore.lastScore(it.id, QuizPhase.POST) },
                maxScore = quiz?.questions?.size ?: 0,
            )
        }
        val taken = quizzes.sumOf { quiz -> QuizPhase.entries.count { quizScoreStore.lastScore(quiz.id, it) != null } }
        return LearnProgress(topics, taken)
    }
}

/** Saves earned badge IDs to the student's profile. */
interface BadgeSync {
    suspend fun sync(badgeIds: Set<String>)
}

/**
 * Adds the IDs to `users/{uid}.badges` with arrayUnion, so badges are never removed and repeats
 * are harmless. Does nothing when signed out; a failed upload is simply tried again next time.
 */
class FirestoreBadgeSync(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
) : BadgeSync {

    @Volatile private var lastSent: Pair<String, Set<String>>? = null

    override suspend fun sync(badgeIds: Set<String>) {
        if (badgeIds.isEmpty()) return
        val uid = auth.currentUser?.uid ?: return
        if (lastSent == uid to badgeIds) return
        try {
            withTimeout(SYNC_TIMEOUT_MS) {
                db.collection(USERS).document(uid)
                    .update(BADGES, FieldValue.arrayUnion(*badgeIds.toTypedArray()))
                    .await()
            }
            lastSent = uid to badgeIds
        } catch (e: TimeoutCancellationException) {
            // Offline: Firestore keeps the write and sends it later.
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // e.g. no profile document yet. Not worth bothering the student about.
        }
    }

    private companion object {
        const val USERS = "users"
        const val BADGES = "badges"
        const val SYNC_TIMEOUT_MS = 10_000L
    }
}
