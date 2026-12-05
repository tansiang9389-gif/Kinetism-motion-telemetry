package com.kinetism.app.push

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.kinetism.app.BuildConfig
import com.kinetism.app.KinetismApplication
import com.kinetism.app.reminders.Notifications
import com.kinetism.data.backend.AuthState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Firebase Cloud Messaging, initialised manually from build config (no
 * google-services.json in the repo). Without that config push is simply off: local
 * reminders and the in-app inbox still work.
 */
object Push {
    val configured: Boolean
        get() =
            BuildConfig.FIREBASE_PROJECT_ID.isNotBlank() &&
                BuildConfig.FIREBASE_APP_ID.isNotBlank() &&
                BuildConfig.FIREBASE_API_KEY.isNotBlank() &&
                BuildConfig.FIREBASE_SENDER_ID.isNotBlank()

    @Volatile private var ready = false

    fun init(context: Context): Boolean {
        if (!configured) return false
        if (ready) return true
        ready =
            runCatching {
                if (FirebaseApp.getApps(context).isEmpty()) {
                    val options =
                        FirebaseOptions
                            .Builder()
                            .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                            .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                            .setApiKey(BuildConfig.FIREBASE_API_KEY)
                            .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                            .build()
                    FirebaseApp.initializeApp(context, options)
                }
                FirebaseMessaging.getInstance().isAutoInitEnabled = true
                true
            }.getOrDefault(false)
        return ready
    }

    /** Registers this phone's token for whoever is signed in to the real server (never the demo). */
    fun registerWhenSignedIn(
        app: KinetismApplication,
        scope: CoroutineScope,
    ) {
        if (!init(app)) return
        scope.launch {
            app.container.authState.collectLatest { state ->
                val backend = app.container.realBackend() ?: return@collectLatest
                if (state is AuthState.SignedIn && !state.demo) {
                    FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                        scope.launch { runCatching { backend.registerPushToken(token) }.getOrNull() }
                    }
                }
            }
        }
    }
}

class KinetismMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        val app = application as? KinetismApplication ?: return
        val backend = app.container.realBackend() ?: return
        if (app.container.authState.value is AuthState.SignedIn) {
            app.container.scope.launch { runCatching { backend.registerPushToken(token) }.getOrNull() }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val app = application as? KinetismApplication
        // New notifications show up in the inbox at the next refresh.
        app?.container?.repository?.value?.let { repo -> app.container.scope.launch { repo.refresh() } }
        val title = message.notification?.title ?: "Kinetism update"
        val body = message.notification?.body ?: "Open Kinetism to see what changed."
        val link = if (message.data["type"] == "approval_decision" || message.data["type"] == "plan_pending") "plans" else "notifications"
        Notifications.show(this, (message.messageId ?: title).hashCode(), Notifications.CHANNEL_UPDATES, title, body, link)
    }
}
