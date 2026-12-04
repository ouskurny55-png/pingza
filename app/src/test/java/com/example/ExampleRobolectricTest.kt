package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ChatRepository
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.PingzaDatabase
import com.example.data.local.SenderRole
import com.example.data.media.LowBandwidthMediaHelper
import com.example.data.media.VoiceRecorderHelper
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.remote.BrandingDto
import com.example.data.remote.CodeSubmitRequest
import com.example.data.remote.ConversationGetResponse
import com.example.data.remote.GenericOkResponse
import com.example.data.remote.LogCallRequest
import com.example.data.remote.NetworkMonitor
import com.example.data.remote.PingzaApiService
import com.example.data.remote.PingzaConversationSummaryDto
import com.example.data.remote.PingzaMessageDto
import com.example.data.remote.PostMessageRequest
import com.example.data.remote.PostMessageResponse
import com.example.data.remote.SequenceConfigDto
import com.example.data.remote.StatusPatchRequest
import com.example.data.remote.WelcomeCallConfigDto
import com.example.notifications.PingzaNotificationManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.RequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

    @Test
    fun `app name matches Pingza`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Pingza", appName)
    }

    @Test
    fun `application starts with foreground flag false so background notifications are not suppressed`() {
        val app = ApplicationProvider.getApplicationContext<PingzaApplication>()
        assertFalse(app.isUiInForeground)
        assertFalse(app.isChatScreenVisible)
    }

    @Test
    fun `room stores offline messages and marks remote messages seen`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, PingzaDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val dao = db.chatMessageDao()
        val customerMsg = ChatMessageEntity(
            id = "msg_1",
            senderRole = SenderRole.CUSTOMER.name,
            body = "Hello pingza",
            status = MessageStatus.QUEUED.name,
            createdAtMillis = 1000L,
            syncedToServer = false
        )
        val remoteMsg = ChatMessageEntity(
            id = "msg_2",
            senderRole = SenderRole.REMOTE.name,
            body = "Welcome to pingza.xyz",
            status = MessageStatus.DELIVERED.name,
            createdAtMillis = 2000L,
            syncedToServer = true
        )
        dao.upsertMessages(listOf(customerMsg, remoteMsg))

        assertEquals(1, dao.getUnsyncedMessages().size)
        assertEquals(1, dao.getUnreadRemoteMessages().size)

        dao.markAllRemoteMessagesSeen()
        assertEquals(0, dao.getUnreadRemoteMessages().size)
        val all = dao.observeMessages().first()
        assertEquals(MessageStatus.SEEN.name, all.last().status)

        db.close()
    }

    @Test
    fun `notification channels are registered for live push replies`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PingzaNotificationManager.ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val replyChannel = nm.getNotificationChannel(PingzaNotificationManager.CHANNEL_ADMIN_REPLIES)
            val syncChannel = nm.getNotificationChannel(PingzaNotificationManager.CHANNEL_LIVE_SYNC)
            assertNotNull(replyChannel)
            assertNotNull(syncChannel)
            assertTrue(replyChannel.importance >= NotificationManager.IMPORTANCE_HIGH)
        }
    }

    @Test
    fun `admin reply notification posts with monochrome icon and direct reply remote input`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        val remoteMsg = ChatMessageEntity(
            id = "msg_admin_1",
            senderRole = SenderRole.REMOTE.name,
            body = "Admin reply from pingza.xyz",
            status = MessageStatus.SENT.name,
            createdAtMillis = System.currentTimeMillis(),
            syncedToServer = true
        )

        val posted = PingzaNotificationManager.showAdminReplyNotification(
            context = app,
            messages = listOf(remoteMsg),
            brandTitle = "Pingza Support",
            isBengali = false
        )
        assertTrue(posted)

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val active = Shadows.shadowOf(nm).allNotifications
        val chatNotif = active.firstOrNull()
        assertNotNull(chatNotif)
        assertEquals(R.drawable.ic_stat_pingza, chatNotif!!.smallIcon.resId)

        val replyAction = NotificationCompat.getAction(chatNotif, 0)
        assertNotNull(replyAction)
        assertTrue(replyAction!!.remoteInputs?.any { it.resultKey == PingzaNotificationManager.KEY_TEXT_REPLY } == true)
    }

    @Test
    fun `syncNow triggers push notification and delivered receipt when admin replies in background`() = runTest {
        val app = ApplicationProvider.getApplicationContext<PingzaApplication>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val netCaps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(netCaps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        Shadows.shadowOf(netCaps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        Shadows.shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, netCaps)

        val db = Room.inMemoryDatabaseBuilder(app, PingzaDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        var patchedStatus: String? = null
        val fakeApi = object : PingzaApiService {
            override suspend fun getBranding() = BrandingDto(displayName = "Pingza")
            override suspend fun getWelcomeCallConfig() = WelcomeCallConfigDto()
            override suspend fun getSequenceConfig(stage: String) = SequenceConfigDto()
            override suspend fun getConversation(sessionId: String) = ConversationGetResponse(
                conversation = PingzaConversationSummaryDto(sessionId = sessionId),
                messages = listOf(
                    PingzaMessageDto(
                        id = "admin_msg_42",
                        sender = "remote",
                        text = null,
                        timestamp = System.currentTimeMillis(),
                        status = "sent",
                        messageKind = null
                    )
                )
            )

            override suspend fun postMessage(sessionId: String, payload: PostMessageRequest) = PostMessageResponse()
            override suspend fun patchMessageStatus(sessionId: String, messageId: String, payload: StatusPatchRequest): GenericOkResponse {
                patchedStatus = payload.status
                return GenericOkResponse(true)
            }

            override suspend fun postStage(sessionId: String, payload: Map<String, Boolean>) = PostMessageResponse()
            override suspend fun submitCode(sessionId: String, payload: CodeSubmitRequest) = PostMessageResponse()
            override suspend fun logCall(sessionId: String, payload: LogCallRequest) = PostMessageResponse()
            override suspend fun uploadMediaChunk(
                id: String,
                index: Int,
                totalChunks: Int,
                mimeType: String,
                fileName: String,
                body: RequestBody
            ) = GenericOkResponse(true)
        }

        val prefs = UserPreferencesRepository(app)
        val repo = ChatRepository(
            context = app,
            dao = db.chatMessageDao(),
            preferences = prefs,
            api = fakeApi,
            mediaHelper = LowBandwidthMediaHelper(app),
            networkMonitor = NetworkMonitor(app)
        )

        val outcome = repo.syncNow(notifyOnNewRemoteMessage = true)
        assertTrue(outcome.serverReachable)
        assertEquals(1, outcome.downloadedCount)
        assertEquals("delivered", patchedStatus)

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val posted = Shadows.shadowOf(nm).allNotifications
        assertTrue(posted.any { it.smallIcon.resId == R.drawable.ic_stat_pingza })
        assertTrue(prefs.getCurrentSettings().notifiedMessageIds.contains("admin_msg_42"))

        db.close()
    }

    @Test
    fun `logCallOutcome posts to calls endpoint and triggers repeatCall or afterCall matching pingza site`() = runTest {
        val app = ApplicationProvider.getApplicationContext<PingzaApplication>()
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val netCaps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(netCaps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        Shadows.shadowOf(netCaps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        Shadows.shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, netCaps)

        val db = Room.inMemoryDatabaseBuilder(app, PingzaDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val callRequests = mutableListOf<LogCallRequest>()
        val stageUpdates = mutableListOf<Map<String, Boolean>>()
        val requestedSequences = mutableListOf<String>()

        val fakeApi = object : PingzaApiService {
            override suspend fun getBranding() = BrandingDto(displayName = "Pingza")
            override suspend fun getWelcomeCallConfig() = WelcomeCallConfigDto(enabled = true, videoId = "vid_welcome")
            override suspend fun getSequenceConfig(stage: String): SequenceConfigDto {
                requestedSequences.add(stage)
                return SequenceConfigDto(enabled = false, messages = emptyList())
            }

            override suspend fun getConversation(sessionId: String) = ConversationGetResponse()
            override suspend fun postMessage(sessionId: String, payload: PostMessageRequest) = PostMessageResponse()
            override suspend fun patchMessageStatus(sessionId: String, messageId: String, payload: StatusPatchRequest) = GenericOkResponse(true)
            override suspend fun postStage(sessionId: String, payload: Map<String, Boolean>): PostMessageResponse {
                stageUpdates.add(payload)
                return PostMessageResponse()
            }

            override suspend fun submitCode(sessionId: String, payload: CodeSubmitRequest) = PostMessageResponse()
            override suspend fun logCall(sessionId: String, payload: LogCallRequest): PostMessageResponse {
                callRequests.add(payload)
                return PostMessageResponse(
                    message = PingzaMessageDto(
                        id = "srv_call_${callRequests.size}",
                        sender = "customer",
                        text = if (payload.outcome == "missed") "Missed video call" else "Video call",
                        timestamp = System.currentTimeMillis(),
                        status = "seen",
                        messageKind = "callLog",
                        callType = payload.callType,
                        callDurationSec = payload.durationSec,
                        callOutcome = payload.outcome
                    )
                )
            }

            override suspend fun uploadMediaChunk(
                id: String,
                index: Int,
                totalChunks: Int,
                mimeType: String,
                fileName: String,
                body: RequestBody
            ) = GenericOkResponse(true)
        }

        val prefs = UserPreferencesRepository(app)
        val repo = ChatRepository(
            context = app,
            dao = db.chatMessageDao(),
            preferences = prefs,
            api = fakeApi,
            mediaHelper = LowBandwidthMediaHelper(app),
            networkMonitor = NetworkMonitor(app)
        )

        repo.markCallStageConnected(isCustomCall = false, markWelcomeCallUsed = true)
        assertEquals(mapOf("welcomeCallUsed" to true), stageUpdates.last())

        repo.logCallOutcome(
            callType = "video",
            durationSec = 30,
            outcome = "completed",
            followUpStage = "afterCall"
        )
        assertEquals(1, callRequests.size)
        assertEquals("completed", callRequests[0].outcome)
        assertEquals(30, callRequests[0].durationSec)

        repo.markCallStageConnected(isCustomCall = true, markWelcomeCallUsed = true)
        assertEquals(mapOf("customCallUsed" to true, "welcomeCallUsed" to true), stageUpdates.last())

        repo.logCallOutcome(
            callType = "video",
            durationSec = 0,
            outcome = "missed",
            followUpStage = "repeatCall"
        )
        assertEquals("missed", callRequests[1].outcome)

        val savedMessages = db.chatMessageDao().observeMessages().first()
        assertTrue(savedMessages.any { it.id == "srv_call_1" && it.callOutcome == "completed" })
        assertTrue(savedMessages.any { it.id == "srv_call_2" && it.callOutcome == "missed" })

        db.close()
    }

    @Test
    fun `voice recorder enforces 60 second limit and rejects empty stop calls`() {
        val app = ApplicationProvider.getApplicationContext<PingzaApplication>()
        assertEquals(60, VoiceRecorderHelper.MAX_DURATION_SEC)
        val helper = VoiceRecorderHelper(app)
        assertTrue(helper.stopAndBuild().isFailure)
        helper.cancelRecording()
    }

    @Test
    fun `sync service notification shows Pingza reply instead of listening text`() {
        val app = ApplicationProvider.getApplicationContext<PingzaApplication>()
        val notif = PingzaNotificationManager.buildSyncServiceNotification(
            context = app,
            brandTitle = "Messages",
            isBengali = false
        )
        val text = notif.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString()
        assertEquals("Pingza reply", text)
    }

    @Test
    fun `refreshBrandingAndCallConfig prefers displayName and updates logo and video in real time`() = runTest {
        val app = ApplicationProvider.getApplicationContext<PingzaApplication>()
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val netCaps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(netCaps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        Shadows.shadowOf(netCaps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        Shadows.shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, netCaps)

        val db = Room.inMemoryDatabaseBuilder(app, PingzaDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        var currentVideoId = "vid_initial"
        var currentLogo = "data:image/webp;base64,AAA="
        val fakeApi = object : PingzaApiService {
            override suspend fun getBranding() = BrandingDto(
                displayName = "সুলতানা",
                appName = "Pingza",
                logoDataUrl = currentLogo
            )

            override suspend fun getWelcomeCallConfig() = WelcomeCallConfigDto(
                enabled = true,
                videoId = currentVideoId
            )

            override suspend fun getSequenceConfig(stage: String) = SequenceConfigDto()
            override suspend fun getConversation(sessionId: String) = ConversationGetResponse()
            override suspend fun postMessage(sessionId: String, payload: PostMessageRequest) = PostMessageResponse()
            override suspend fun patchMessageStatus(sessionId: String, messageId: String, payload: StatusPatchRequest) = GenericOkResponse(true)
            override suspend fun postStage(sessionId: String, payload: Map<String, Boolean>) = PostMessageResponse()
            override suspend fun submitCode(sessionId: String, payload: CodeSubmitRequest) = PostMessageResponse()
            override suspend fun logCall(sessionId: String, payload: LogCallRequest) = PostMessageResponse()
            override suspend fun uploadMediaChunk(
                id: String,
                index: Int,
                totalChunks: Int,
                mimeType: String,
                fileName: String,
                body: RequestBody
            ) = GenericOkResponse(true)
        }

        val prefs = UserPreferencesRepository(app)
        val repo = ChatRepository(
            context = app,
            dao = db.chatMessageDao(),
            preferences = prefs,
            api = fakeApi,
            mediaHelper = LowBandwidthMediaHelper(app),
            networkMonitor = NetworkMonitor(app)
        )

        repo.refreshBrandingAndCallConfig(forceBranding = true)
        assertEquals("সুলতানা", prefs.getCurrentSettings().brandDisplayName)
        assertEquals("data:image/webp;base64,AAA=", prefs.getCurrentSettings().brandLogoDataUrl)
        assertEquals("vid_initial", repo.welcomeCallConfig.value?.videoId)

        currentVideoId = "vid_updated"
        currentLogo = "data:image/webp;base64,BBB="
        repo.refreshBrandingAndCallConfig(forceBranding = true)
        assertEquals("data:image/webp;base64,BBB=", prefs.getCurrentSettings().brandLogoDataUrl)
        assertEquals("vid_updated", repo.welcomeCallConfig.value?.videoId)

        db.close()
    }
}
