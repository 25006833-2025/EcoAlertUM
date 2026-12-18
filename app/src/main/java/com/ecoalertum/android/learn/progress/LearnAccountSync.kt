package com.ecoalertum.android.learn.progress

import com.ecoalertum.android.learn.lesson.LessonProgressStore
import com.ecoalertum.android.learn.quiz.QuizScoreStore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * Week 9: quiz scores and finished lessons belong to the account, not the phone.
 *
 * - On every sign-in and sign-out, both stores switch to that account's own file, so a friend
 *   who logs in on the same phone starts from their own progress.
 * - After sign-in, the online copy in `users/{uid}.learnProgress` is merged in (new phone or
 *   reinstall), and every later change is copied back up.
 *
 * @param accountIds the signed-in UID, or null when signed out (from AuthRepository.observeUser()).
 */
class LearnAccountSync(
    private val accountIds: Flow<String?>,
    private val quizScores: QuizScoreStore,
    private val lessons: LessonProgressStore,
    private val remote: LearnProgressRemote,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            accountIds.distinctUntilChanged().collectLatest { uid ->
                quizScores.switchAccount(uid)
                lessons.switchAccount(uid)
                if (uid == null) return@collectLatest

                remote.load(uid)?.let { online ->
                    val merged = localSnapshot().mergedWith(online)
                    quizScores.restore(merged.scores)
                    lessons.restore(merged.completedLessons)
                }

                // Copy changes up. collectLatest stops this as soon as the account changes.
                combine(lessons.completed, quizScores.changes) { _, _ -> localSnapshot() }
                    .debounce(SAVE_DELAY_MS)
                    .distinctUntilChanged()
                    .collect { remote.save(uid, it) }
            }
        }
    }

    private fun localSnapshot() = LearnSnapshot(quizScores.allScores(), lessons.completed.value)

    private companion object {
        const val SAVE_DELAY_MS = 1_500L
    }
}

/** The online copy of one account's [LearnSnapshot]. */
interface LearnProgressRemote {
    /** Returns null when it can't be read right now (offline, timeout). */
    suspend fun load(uid: String): LearnSnapshot?
    suspend fun save(uid: String, snapshot: LearnSnapshot)
}

/**
 * Keeps the copy in `users/{uid}.learnProgress`. Saves merge into the document, and lessons use
 * arrayUnion, so a save from one phone never wipes progress made on another.
 * The `users` rule already allows this: own document, role unchanged.
 */
class FirestoreLearnProgressRemote(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
) : LearnProgressRemote {

    override suspend fun load(uid: String): LearnSnapshot? = try {
        val doc = withTimeout(TIMEOUT_MS) { db.collection(USERS).document(uid).get().await() }
        val data = doc.get(FIELD) as? Map<*, *>
        LearnSnapshot(
            scores = LearnSnapshot.scoresFromFirestore(data?.get(SCORES)),
            completedLessons = (data?.get(LESSONS) as? List<*>).orEmpty().filterIsInstance<String>().toSet(),
        )
    } catch (e: TimeoutCancellationException) {
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    override suspend fun save(uid: String, snapshot: LearnSnapshot) {
        if (snapshot.isEmpty) return
        val progress = mutableMapOf<String, Any>(
            SCORES to snapshot.scoresForFirestore(),
            UPDATED_AT to FieldValue.serverTimestamp(),
        )
        if (snapshot.completedLessons.isNotEmpty()) {
            progress[LESSONS] = FieldValue.arrayUnion(*snapshot.completedLessons.toTypedArray())
        }
        try {
            withTimeout(TIMEOUT_MS) {
                db.collection(USERS).document(uid).set(mapOf(FIELD to progress), SetOptions.merge()).await()
            }
        } catch (e: TimeoutCancellationException) {
            // Offline: Firestore keeps the write and sends it later.
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // e.g. profile document not created yet. The next change tries again.
        }
    }

    private companion object {
        const val USERS = "users"
        const val FIELD = "learnProgress"
        const val SCORES = "quizScores"
        const val LESSONS = "completedLessons"
        const val UPDATED_AT = "updatedAt"
        const val TIMEOUT_MS = 10_000L
    }
}
