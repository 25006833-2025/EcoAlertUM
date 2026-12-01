package com.ecoalertum.android.alerts

import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging

/** FR2.2: makes the phone's FCM topic subscriptions match the alert settings. */
interface TopicSubscriber {
    /** Subscribes to [wanted] and unsubscribes from every other alert topic. */
    fun apply(wanted: Set<String>)
}

class FirebaseTopicSubscriber : TopicSubscriber {

    override fun apply(wanted: Set<String>) {
        val messaging = try {
            FirebaseMessaging.getInstance()
        } catch (e: Exception) {
            Log.w(TAG, "FCM not available on this device", e)
            return
        }
        // FCM queues these and retries by itself, so no need to wait for them.
        for (topic in AlertTopics.ALL) {
            val task = if (topic in wanted) messaging.subscribeToTopic(topic) else messaging.unsubscribeFromTopic(topic)
            task.addOnFailureListener { Log.w(TAG, "Could not update topic $topic", it) }
        }
    }

    private companion object {
        const val TAG = "TopicSubscriber"
    }
}