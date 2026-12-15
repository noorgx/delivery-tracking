package com.example.delivery.push

import com.example.delivery.sync.SyncWorker
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** A "new job" push only wakes the app: the job itself arrives through the normal sync, so a lost push loses nothing. */
class PushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) = SyncWorker.now(applicationContext).let { }
    override fun onNewToken(token: String) {
        getSharedPreferences("push", MODE_PRIVATE).edit().putString("fcm_token", token).putBoolean("sent", false).apply()
        SyncWorker.now(applicationContext)
    }
}
