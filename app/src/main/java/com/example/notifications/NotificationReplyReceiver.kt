package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.example.PingzaApplication
import com.example.data.preferences.AppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationReplyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val app = context.applicationContext as? PingzaApplication ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.preferencesRepository.getCurrentSettings()
                val isBengali = settings.language == AppLanguage.BN

                when (action) {
                    PingzaNotificationManager.ACTION_DIRECT_REPLY -> {
                        val replyText = RemoteInput.getResultsFromIntent(intent)
                            ?.getCharSequence(PingzaNotificationManager.KEY_TEXT_REPLY)
                            ?.toString()
                            ?.trim()

                        if (!replyText.isNullOrBlank()) {
                            app.chatRepository.markRemoteMessagesSeen()
                            app.chatRepository.sendCustomerMessage(
                                body = replyText,
                                attachment = null,
                                voiceNote = null
                            )
                            PingzaNotificationManager.showDirectReplySentConfirmation(
                                context = context,
                                sentText = replyText,
                                brandTitle = settings.brandDisplayName,
                                isBengali = isBengali
                            )
                        }
                    }

                    PingzaNotificationManager.ACTION_MARK_READ -> {
                        app.chatRepository.markRemoteMessagesSeen()
                        PingzaNotificationManager.cancelChatNotification(context)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
