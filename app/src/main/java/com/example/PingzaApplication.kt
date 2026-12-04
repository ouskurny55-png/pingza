package com.example

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import androidx.work.Configuration
import com.example.data.ChatRepository
import com.example.data.local.PingzaDatabase
import com.example.data.media.LowBandwidthMediaHelper
import com.example.data.media.VoicePlayerManager
import com.example.data.media.VoiceRecorderHelper
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.remote.NetworkMonitor
import com.example.data.remote.PingzaApiService
import com.example.data.remote.PingzaNetworkClient
import com.example.notifications.PingzaNotificationManager
import java.util.concurrent.atomic.AtomicInteger

class PingzaApplication : Application(), Configuration.Provider {

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(Log.INFO)
            .build()

    private val resumedActivityCount = AtomicInteger(0)

    @Volatile
    var currentScreenName: String = "CHAT"

    val isUiInForeground: Boolean
        get() = resumedActivityCount.get() > 0

    val isChatScreenVisible: Boolean
        get() = isUiInForeground && currentScreenName == "CHAT"

    lateinit var database: PingzaDatabase
        private set

    lateinit var preferencesRepository: UserPreferencesRepository
        private set

    lateinit var networkMonitor: NetworkMonitor
        private set

    lateinit var mediaHelper: LowBandwidthMediaHelper
        private set

    lateinit var voiceRecorder: VoiceRecorderHelper
        private set

    lateinit var voicePlayer: VoicePlayerManager
        private set

    lateinit var apiService: PingzaApiService
        private set

    lateinit var chatRepository: ChatRepository
        private set

    override fun onCreate() {
        super.onCreate()
        PingzaNotificationManager.ensureChannels(this)

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                resumedActivityCount.incrementAndGet()
            }

            override fun onActivityPaused(activity: Activity) {
                resumedActivityCount.updateAndGet { count -> (count - 1).coerceAtLeast(0) }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        database = PingzaDatabase.getInstance(this)
        preferencesRepository = UserPreferencesRepository(this)
        networkMonitor = NetworkMonitor(this)
        mediaHelper = LowBandwidthMediaHelper(this)
        voiceRecorder = VoiceRecorderHelper(this)
        voicePlayer = VoicePlayerManager()
        apiService = PingzaNetworkClient.create()
        chatRepository = ChatRepository(
            context = this,
            dao = database.chatMessageDao(),
            preferences = preferencesRepository,
            api = apiService,
            mediaHelper = mediaHelper,
            networkMonitor = networkMonitor
        )
        chatRepository.ensurePeriodicSyncScheduled()
    }
}
