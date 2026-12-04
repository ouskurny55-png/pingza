package com.example.sync

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.example.PingzaApplication
import com.example.data.preferences.AppLanguage
import com.example.data.remote.NetworkQuality
import com.example.notifications.PingzaNotificationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class PingzaSyncService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = applicationContext as? PingzaApplication
        val settings = runCatching {
            kotlinx.coroutines.runBlocking { app?.preferencesRepository?.getCurrentSettings() }
        }.getOrNull()

        if (settings?.liveSyncEnabled == false) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = PingzaNotificationManager.buildSyncServiceNotification(
            context = this,
            brandTitle = settings?.brandDisplayName ?: "Messages",
            isBengali = settings?.language == AppLanguage.BN
        )

        val fgStarted = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    PingzaNotificationManager.NOTIFICATION_ID_SYNC,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(PingzaNotificationManager.NOTIFICATION_ID_SYNC, notification)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Cannot elevate sync service to foreground; scheduling WorkManager fallback: ${e.message}")
            app?.chatRepository?.enqueueImmediateSync(expedited = true)
            stopSelf()
            false
        }

        if (!fgStarted) {
            return START_NOT_STICKY
        }

        startPollingLoop()
        return START_STICKY
    }

    private fun startPollingLoop() {
        if (pollingJob?.isActive == true) return
        val app = applicationContext as? PingzaApplication ?: return

        pollingJob = serviceScope.launch {
            var tickCount = 0
            while (isActive) {
                val settings = app.preferencesRepository.getCurrentSettings()
                if (!settings.liveSyncEnabled) {
                    stopSelf()
                    break
                }

                val quality = app.networkMonitor.currentNetworkQuality()
                if (quality != NetworkQuality.OFFLINE) {
                    val outcome = app.chatRepository.syncNow(notifyOnNewRemoteMessage = true)
                    if (outcome.downloadedCount > 0 || tickCount % 5 == 0) {
                        app.chatRepository.refreshBrandingAndCallConfig(forceBranding = true)
                    }
                    tickCount++
                }

                val delayMs = when {
                    quality == NetworkQuality.OFFLINE -> 15_000L
                    settings.lowBandwidthMode && quality == NetworkQuality.METERED_LOW_BANDWIDTH -> 8_000L
                    else -> 3_000L
                }
                delay(delayMs)
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val app = applicationContext as? PingzaApplication
        app?.chatRepository?.ensurePeriodicSyncScheduled()
        app?.chatRepository?.scheduleNextBackgroundPoll(delaySeconds = 4)
        SyncWakeReceiver.schedule(this, 8_000L)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        pollingJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PingzaSyncService"

        fun startIfAllowed(context: Context) {
            try {
                val intent = Intent(context, PingzaSyncService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Foreground service start deferred to WorkManager: ${e.message}")
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, PingzaSyncService::class.java))
            }
        }
    }
}
