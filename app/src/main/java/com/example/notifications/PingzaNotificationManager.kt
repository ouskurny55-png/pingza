package com.example.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.ChatMessageEntity
import com.example.data.local.SenderRole

object PingzaNotificationManager {

    private const val TAG = "PingzaNotifications"

    const val CHANNEL_ADMIN_REPLIES = "pingza_admin_messages"
    const val CHANNEL_LIVE_SYNC = "pingza_sync_status"

    const val NOTIFICATION_ID_CHAT = 1001
    const val NOTIFICATION_ID_SYNC = 1002
    const val NOTIFICATION_ID_TEST = 1003

    const val ACTION_DIRECT_REPLY = "com.example.pingza.ACTION_DIRECT_REPLY"
    const val ACTION_MARK_READ = "com.example.pingza.ACTION_MARK_READ"
    const val KEY_TEXT_REPLY = "key_pingza_reply_text"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val replyChannel = NotificationChannel(
                CHANNEL_ADMIN_REPLIES,
                "Messages & Admin Replies",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Instant push notifications when a new reply arrives from pingza.xyz."
                enableVibration(true)
                enableLights(true)
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val syncChannel = NotificationChannel(
                CHANNEL_LIVE_SYNC,
                "Background Message Sync",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps live push notifications active even when the app is closed."
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }

            nm.createNotificationChannel(replyChannel)
            nm.createNotificationChannel(syncChannel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return runtimeGranted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun isReplyChannelEnabled(context: Context): Boolean {
        if (!hasNotificationPermission(context)) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ensureChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = nm.getNotificationChannel(CHANNEL_ADMIN_REPLIES)
            if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
                return false
            }
        }
        return true
    }

    fun showAdminReplyNotification(
        context: Context,
        messages: List<ChatMessageEntity>,
        brandTitle: String,
        isBengali: Boolean,
        notificationId: Int = NOTIFICATION_ID_CHAT
    ): Boolean {
        if (messages.isEmpty()) return false
        if (!hasNotificationPermission(context)) {
            Log.w(TAG, "Notification skipped: permission or system notifications disabled.")
            return false
        }
        ensureChannels(context)

        val title = brandTitle.ifBlank { "Messages" }
        val userPerson = Person.Builder()
            .setName(if (isBengali) "আপনি" else "You")
            .build()

        val adminPerson = Person.Builder()
            .setName(title)
            .build()

        val style = NotificationCompat.MessagingStyle(userPerson)
            .setConversationTitle(title)

        messages.takeLast(6).forEach { msg ->
            val sender = if (msg.senderRole != SenderRole.CUSTOMER.name) adminPerson else null
            val displayBody = when {
                msg.body.isNotBlank() -> msg.body
                !msg.audioStorageId.isNullOrBlank() -> if (isBengali) "ভয়েস মেসেজ (${msg.audioDurationSec}s)" else "Voice message (${msg.audioDurationSec}s)"
                !msg.attachmentName.isNullOrBlank() -> msg.attachmentName
                else -> if (isBengali) "নতুন মেসেজ এসেছে" else "New message"
            }
            style.addMessage(displayBody, msg.createdAtMillis, sender)
        }

        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            100,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val replyLabel = if (isBengali) "উত্তর লিখুন..." else "Reply..."
        val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
            .setLabel(replyLabel)
            .build()

        val replyIntent = Intent(context, NotificationReplyReceiver::class.java).apply {
            action = ACTION_DIRECT_REPLY
            setPackage(context.packageName)
        }
        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            101,
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            if (isBengali) "রিপ্লাই" else "Reply",
            replyPendingIntent
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(true)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .build()

        val markReadIntent = Intent(context, NotificationReplyReceiver::class.java).apply {
            action = ACTION_MARK_READ
            setPackage(context.packageName)
        }
        val markReadPendingIntent = PendingIntent.getBroadcast(
            context,
            102,
            markReadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val markReadAction = NotificationCompat.Action.Builder(
            android.R.drawable.checkbox_on_background,
            if (isBengali) "পড়া হয়েছে" else "Mark Read",
            markReadPendingIntent
        )
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .build()

        val latestMsg = messages.last()
        val fallbackPreview = latestMsg.body.ifBlank {
            if (isBengali) "নতুন রিপ্লাই এসেছে" else "New admin reply"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ADMIN_REPLIES)
            .setSmallIcon(R.drawable.ic_stat_pingza)
            .setContentTitle(title)
            .setContentText(fallbackPreview)
            .setStyle(style)
            .setWhen(latestMsg.createdAtMillis)
            .setShowWhen(true)
            .setContentIntent(contentPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(false)
            .setAutoCancel(true)
            .addAction(replyAction)
            .addAction(markReadAction)
            .setColor(0xFF047857.toInt())
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        NotificationManagerCompat.from(context).notify(notificationId, notification)
        return true
    }

    fun showTestPushNotification(
        context: Context,
        brandTitle: String,
        isBengali: Boolean
    ): Boolean {
        val sample = ChatMessageEntity(
            id = "test_push_preview",
            senderRole = SenderRole.REMOTE.name,
            body = if (isBengali) {
                "টেস্ট পুশ নোটিফিকেশন কাজ করছে! এখান থেকেই সরাসরি রিপ্লাই দিন।"
            } else {
                "Push notifications are active! You can reply directly from here."
            },
            status = "DELIVERED",
            createdAtMillis = System.currentTimeMillis(),
            syncedToServer = true
        )
        return showAdminReplyNotification(
            context = context,
            messages = listOf(sample),
            brandTitle = brandTitle,
            isBengali = isBengali,
            notificationId = NOTIFICATION_ID_TEST
        )
    }

    fun showDirectReplySentConfirmation(
        context: Context,
        sentText: String,
        brandTitle: String,
        isBengali: Boolean
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val userPerson = Person.Builder()
            .setName(if (isBengali) "আপনি" else "You")
            .build()

        val style = NotificationCompat.MessagingStyle(userPerson)
            .setConversationTitle(brandTitle.ifBlank { "Messages" })
            .addMessage(sentText, System.currentTimeMillis(), null as Person?)

        val notification = NotificationCompat.Builder(context, CHANNEL_ADMIN_REPLIES)
            .setSmallIcon(R.drawable.ic_stat_pingza)
            .setContentTitle(brandTitle.ifBlank { "Messages" })
            .setContentText(sentText)
            .setStyle(style)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setTimeoutAfter(2500L)
            .setColor(0xFF047857.toInt())
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_CHAT, notification)
    }

    fun cancelChatNotification(context: Context) {
        val nm = NotificationManagerCompat.from(context)
        nm.cancel(NOTIFICATION_ID_CHAT)
        nm.cancel(NOTIFICATION_ID_TEST)
    }

    fun buildSyncServiceNotification(context: Context, brandTitle: String, isBengali: Boolean): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            200,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_LIVE_SYNC)
            .setSmallIcon(R.drawable.ic_stat_pingza)
            .setContentTitle(brandTitle.ifBlank { "Messages" })
            .setContentText(
                if (isBengali) "লাইভ পুশ নোটিফিকেশন চালু আছে"
                else "Listening for live admin replies"
            )
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }
}
