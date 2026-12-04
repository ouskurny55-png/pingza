package com.example.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.PingzaApplication

class MessageSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? PingzaApplication ?: return Result.failure()
        return try {
            val settings = app.preferencesRepository.getCurrentSettings()
            val outcome = app.chatRepository.syncNow(notifyOnNewRemoteMessage = true)

            if (settings.liveSyncEnabled && !app.isUiInForeground) {
                val idleMs = System.currentTimeMillis() - settings.lastActivityMillis
                when {
                    settings.lastActivityMillis <= 0L -> app.chatRepository.scheduleNextBackgroundPoll(25)
                    idleMs < 15 * 60_000L -> app.chatRepository.scheduleNextBackgroundPoll(10)
                    idleMs < 2 * 60 * 60_000L -> app.chatRepository.scheduleNextBackgroundPoll(30)
                }
            }

            if (outcome.serverReachable || app.database.chatMessageDao().getUnsyncedMessages().isEmpty()) {
                Result.success()
            } else {
                Result.retry()
            }
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
