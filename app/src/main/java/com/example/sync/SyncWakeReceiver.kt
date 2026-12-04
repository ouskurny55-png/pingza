package com.example.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import com.example.PingzaApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SyncWakeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_WAKE_SYNC) return
        val app = context.applicationContext as? PingzaApplication ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.preferencesRepository.getCurrentSettings()
                if (!settings.liveSyncEnabled || app.isUiInForeground) {
                    return@launch
                }

                app.chatRepository.syncNow(notifyOnNewRemoteMessage = true)

                val idleMs = System.currentTimeMillis() - settings.lastActivityMillis
                val nextDelayMs = when {
                    settings.lastActivityMillis <= 0L -> 30_000L
                    idleMs < 15 * 60_000L -> 12_000L
                    idleMs < 2 * 60 * 60_000L -> 45_000L
                    else -> null
                }

                if (nextDelayMs != null) {
                    schedule(context, nextDelayMs)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_WAKE_SYNC = "com.example.pingza.ACTION_WAKE_SYNC"
        private const val REQUEST_CODE = 4401

        private fun buildPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, SyncWakeReceiver::class.java).apply {
                action = ACTION_WAKE_SYNC
                setPackage(context.packageName)
            }
            return PendingIntent.getBroadcast(
                context,
                REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun schedule(context: Context, delayMillis: Long) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val triggerAt = SystemClock.elapsedRealtime() + delayMillis.coerceAtLeast(5_000L)
            val pi = buildPendingIntent(context)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                } else {
                    am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                }
            }
        }

        fun cancel(context: Context) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            runCatching {
                am.cancel(buildPendingIntent(context))
            }
        }
    }
}
