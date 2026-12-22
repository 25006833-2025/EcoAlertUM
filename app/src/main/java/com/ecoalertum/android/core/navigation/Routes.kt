package com.ecoalertum.android.core.navigation

/**
 * Every route name in the app, in one place.
 * Screens never hard-code route strings; they use these constants.
 */
object Routes {
    /** Nested graph that holds the bottom-bar tabs and the side-menu screens. */
    const val MAIN_GRAPH = "main"

    // Bottom-bar tabs
    const val HOME = "home"
    const val ALERTS = "alerts"
    const val MAP = "map"
    const val ASSISTANT = "assistant"
    const val LEARN = "learn"

    // Side-menu screens
    const val PROGRESS = "progress"
    const val MY_REPORTS = "my_reports"
    const val ALERT_HISTORY = "alert_history"
    const val ALERT_PREFERENCES = "alert_preferences"
    const val EMERGENCY_CONTACTS = "emergency_contacts"
    const val ABOUT = "about"
    const val MODERATOR_QUEUE = "moderator_queue"

    const val SUBMIT_REPORT = "submit_report"

    // Reached from the Learn tab. Arguments: quiz ID and phase (pre / post / practice).
    const val QUIZ = "quiz/{quizId}/{phase}"
    fun quiz(quizId: String, phase: String) = "quiz/$quizId/$phase"

    // Module 5, FR5.2: short lesson for a hazard topic (floods / haze / storms / heat).
    const val LESSON = "lesson/{topic}"
    fun lesson(topic: String) = "lesson/$topic"

    // Module 2: one alert. Opened from the Alerts list and from notifications.
    const val ALERT_DETAIL = "alert/{alertId}"
    fun alertDetail(alertId: String) = "alert/$alertId"

    // Module 4, FR4.1: AI explanation for a selected alert.
    const val HAZARD_EXPLAINED = "assistant/explain/{alertId}"
    fun hazardExplained(alertId: String) = "assistant/explain/$alertId"

    // Module 6 (FR6.1, FR6.3): these sit outside MAIN_GRAPH, so they get the full screen.
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val VERIFY_EMAIL = "verify_email"
    const val FORGOT_PASSWORD = "forgot_password"

    // NFR1: emergency contacts must open without login, so the login screen links here.
    // Same screen as EMERGENCY_CONTACTS, outside MAIN_GRAPH.
    const val EMERGENCY_CONTACTS_SIGNED_OUT = "emergency_contacts_signed_out"
}
