package com.ecoalertum.android.core.data

import android.content.Context
import com.ecoalertum.android.BuildConfig
import com.ecoalertum.android.auth.AuthRepository
import com.ecoalertum.android.auth.FirebaseAuthRepository
import com.ecoalertum.android.core.data.fake.FakeAlertRepository
import com.ecoalertum.android.core.data.fake.FakeHazardRepository
import com.ecoalertum.android.core.data.fake.MockJsonParser
import com.ecoalertum.android.core.data.firestore.FirestoreAlertRepository
import com.ecoalertum.android.core.data.firestore.FirestoreHazardRepository
import com.ecoalertum.android.core.data.freshness.SharedPrefsSyncTimeStore
import com.ecoalertum.android.core.data.repository.AlertRepository
import com.ecoalertum.android.core.data.repository.BundledEmergencyContactRepository
import com.ecoalertum.android.core.data.repository.EmergencyContactRepository
import com.ecoalertum.android.core.data.repository.HazardRepository
import com.ecoalertum.android.learn.lesson.BundledLessonRepository
import com.ecoalertum.android.learn.lesson.LessonProgressStore
import com.ecoalertum.android.learn.lesson.LessonRepository
import com.ecoalertum.android.learn.lesson.SharedPrefsLessonProgressStore
import com.ecoalertum.android.learn.progress.FirestoreBadgeSync
import com.ecoalertum.android.learn.progress.FirestoreLearnProgressRemote
import com.ecoalertum.android.learn.progress.LearnAccountSync
import com.ecoalertum.android.learn.progress.ProgressRepository
import com.ecoalertum.android.learn.quiz.BundledQuizRepository
import com.ecoalertum.android.learn.quiz.FirestoreQuizAttemptRepository
import com.ecoalertum.android.learn.quiz.QuizAttemptRepository
import com.ecoalertum.android.learn.quiz.QuizRepository
import com.ecoalertum.android.learn.quiz.QuizScoreStore
import com.ecoalertum.android.learn.quiz.SharedPrefsQuizScoreStore
import com.ecoalertum.android.alerts.AlertPreferencesStore
import com.ecoalertum.android.alerts.AlertTopics
import com.ecoalertum.android.alerts.FirebaseTopicSubscriber
import com.ecoalertum.android.alerts.SharedPrefsAlertPreferencesStore
import com.ecoalertum.android.alerts.TopicSubscriber
import kotlinx.coroutines.flow.map

/**
 * Creates the app's repositories once. Screens get them from here instead of constructing them,
 * so moving from fake to Firestore data changes one line per repository.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext
    private val assets = appContext.assets

    // Live Firestore data needs a signed-in UM user (firestore.rules). On by default; set
    // USE_LIVE_DATA=false in local.properties to use the bundled mock scenario for UI work.
    private val useLiveData = BuildConfig.USE_LIVE_DATA

    val hazardRepository: HazardRepository by lazy {
        if (useLiveData) {
            FirestoreHazardRepository()
        } else {
            FakeHazardRepository(MockJsonParser.parseReadings(readAsset("mock/hazardReadings.json")))
        }
    }

    val alertRepository: AlertRepository by lazy {
        if (useLiveData) {
            FirestoreAlertRepository(syncTimes = SharedPrefsSyncTimeStore(appContext))
        } else {
            FakeAlertRepository(MockJsonParser.parseAlerts(readAsset("mock/alerts.json")))
        }
    }

    // Module 6: login. Created on first use, after MainActivity has pointed Firebase at the emulator (debug builds).
    val authRepository: AuthRepository by lazy { FirebaseAuthRepository() }

    // Module 6 (FR6.2): emergency contacts are bundled in the app so they open with no signal.
    val emergencyContactRepository: EmergencyContactRepository by lazy {
        BundledEmergencyContactRepository { readAsset("mock/emergencyContacts.json") }
    }

    // Module 5: quiz content is bundled in the app for v1 (docs/data-models.md).
    val quizRepository: QuizRepository by lazy { BundledQuizRepository { readAsset("quizzes/quizzes.json") } }

    // Module 5: saves finished quiz attempts to Firestore.
    val quizAttemptRepository: QuizAttemptRepository by lazy { FirestoreQuizAttemptRepository() }

    // Module 5: latest pre/post scores on the phone, for the "before vs after" card. One file per account.
    val quizScoreStore: QuizScoreStore by lazy { SharedPrefsQuizScoreStore(appContext, authRepository.currentUser?.uid) }

    // Module 5 (FR5.2): short lessons, bundled like the quizzes, and which ones are finished.
    val lessonRepository: LessonRepository by lazy { BundledLessonRepository { readAsset("lessons/lessons.json") } }
    val lessonProgressStore: LessonProgressStore by lazy {
        SharedPrefsLessonProgressStore(appContext, authRepository.currentUser?.uid)
    }

    // Module 5 (FR5.3): progress page and badges, built from the two stores above.
    // Earned badges are also copied to users/{uid}.badges when signed in.
    val progressRepository: ProgressRepository by lazy {
        ProgressRepository(quizRepository, lessonRepository, lessonProgressStore, quizScoreStore, FirestoreBadgeSync())
    }

    // Module 5 (Week 9): quiz scores and lessons follow the account. Switches the two stores on
    // sign-in/out and keeps a copy in users/{uid}.learnProgress.
    private val learnAccountSync: LearnAccountSync by lazy {
        LearnAccountSync(
            accountIds = authRepository.observeUser().map { it?.uid },
            quizScores = quizScoreStore,
            lessons = lessonProgressStore,
            remote = FirestoreLearnProgressRemote(),
        )
    }

    /** Starts following sign-in/out for Module 5 progress (on app start). */
    fun startLearnSync() {
        learnAccountSync.start()
    }

    // Module 2 (FR2.2): alert settings saved on the phone, and the FCM topics they map to.
    val alertPreferencesStore: AlertPreferencesStore by lazy { SharedPrefsAlertPreferencesStore(appContext) }
    val topicSubscriber: TopicSubscriber by lazy { FirebaseTopicSubscriber() }

    /** Makes the phone's topic subscriptions match the saved alert settings (on app start). */
    fun syncAlertTopics() {
        topicSubscriber.apply(AlertTopics.topicsFor(alertPreferencesStore.load()))
    }

    private fun readAsset(path: String): String = assets.open(path).bufferedReader().use { it.readText() }
}
