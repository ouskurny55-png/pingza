package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.data.local.AttachmentType
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.SenderRole
import com.example.data.remote.NetworkQuality
import com.example.notifications.PingzaNotificationManager
import com.example.sync.PingzaSyncService
import com.example.ui.AppScreen
import com.example.ui.PingzaStrings
import com.example.ui.PingzaUiState
import com.example.ui.theme.LocalPingzaChatColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: PingzaUiState,
    strings: PingzaStrings,
    onComposerChange: (String) -> Unit,
    onSendClick: () -> Unit,
    onQuickReplyClick: (String) -> Unit,
    onAttachImage: (android.net.Uri) -> Unit,
    onAttachDocument: (android.net.Uri) -> Unit,
    onClearAttachment: () -> Unit,
    onStartVoiceRecord: (holdToRecord: Boolean) -> Unit,
    onCancelVoiceRecord: () -> Unit,
    onSendVoiceRecord: () -> Unit,
    onToggleAudioPlayback: (messageId: String, sourceUrl: String) -> Unit,
    onSubmitCode: (String) -> Unit,
    onStartCall: (String) -> Unit,
    onRetrySync: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onNavigate: (AppScreen) -> Unit
) {
    val context = LocalContext.current
    val chatColors = LocalPingzaChatColors.current
    val listState = rememberLazyListState()

    var showAttachmentSheet by remember { mutableStateOf(false) }
    var fullscreenImageUri by remember { mutableStateOf<String?>(null) }
    var showProfilePreview by remember { mutableStateOf(false) }

    var hasNotifPermission by remember {
        mutableStateOf(PingzaNotificationManager.isReplyChannelEnabled(context))
    }
    var autoPromptedNotif by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted && PingzaNotificationManager.isReplyChannelEnabled(context)
        if (granted && state.settings.liveSyncEnabled) {
            PingzaSyncService.startIfAllowed(context)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifPermission = PingzaNotificationManager.isReplyChannelEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        if (!autoPromptedNotif &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            autoPromptedNotif = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartVoiceRecord(false)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // Proceed whether granted or denied (CallOverlayScreen shows "You" fallback if denied)
        onStartCall("video")
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let(onAttachImage)
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(onAttachDocument)
    }

    LaunchedEffect(state.messages.size, state.isRemoteTyping) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    val conv = state.conversation
    val sequenceCallsDone = conv?.welcomeSent == true &&
        conv.secondReplySent &&
        conv.thirdReplySent &&
        conv.fourthReplySent
    val customCallReady = conv?.codeStatus == "approved" &&
        !conv.customCallVideoId.isNullOrBlank() &&
        !conv.customCallUsed &&
        conv.customCallDurationMin >= 1
    val welcomeCallReady = conv != null &&
        sequenceCallsDone &&
        !conv.welcomeCallUsed
    val hasActiveCallBadge = customCallReady || welcomeCallReady

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            PingzaHeaderBar(
                brandName = state.settings.brandDisplayName,
                brandLogoUrl = state.settings.brandLogoDataUrl,
                isTyping = state.isRemoteTyping,
                isOffline = state.networkQuality == NetworkQuality.OFFLINE,
                hasCallBadge = hasActiveCallBadge,
                isDark = chatColors.isDark,
                strings = strings,
                onAvatarClick = { showProfilePreview = true },
                onVideoCallClick = {
                    val needsCamera = customCallReady || welcomeCallReady
                    val camGranted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    if (needsCamera && !camGranted) {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    } else {
                        onStartCall("video")
                    }
                },
                onAudioCallClick = { onStartCall("audio") },
                onToggleDarkMode = onToggleDarkMode,
                onOpenSettings = { onNavigate(AppScreen.SETTINGS) }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
            ) {
                if (state.networkQuality == NetworkQuality.OFFLINE || state.queuedCount > 0) {
                    OfflineStatusStrip(
                        queuedCount = state.queuedCount,
                        isOffline = state.networkQuality == NetworkQuality.OFFLINE,
                        isSyncing = state.isSyncing,
                        strings = strings,
                        onRetrySync = onRetrySync
                    )
                }

                AnimatedVisibility(visible = !hasNotifPermission) {
                    NotificationPermissionCard(
                        strings = strings,
                        onAllow = {
                            val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) == PackageManager.PERMISSION_GRANTED
                            } else true

                            if (!runtimeGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                        }
                    )
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("chat_message_list"),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (state.messages.isEmpty() && !state.isRemoteTyping) {
                        item(key = "empty_state") {
                            EmptyConversationView(strings = strings)
                        }
                    }

                    items(state.messages, key = { it.id }) { msg ->
                        val isCustomer = msg.senderRole == SenderRole.CUSTOMER.name
                        PingzaMessageBubble(
                            message = msg,
                            isCustomer = isCustomer,
                            showReadReceipts = state.settings.readReceiptsEnabled,
                            isPlayingAudio = state.playingAudioMessageId == msg.id,
                            submittedCode = conv?.submittedCode ?: "",
                            codeStatus = conv?.codeStatus ?: "none",
                            strings = strings,
                            onImageClick = { fullscreenImageUri = it },
                            onToggleAudio = { url -> onToggleAudioPlayback(msg.id, url) },
                            onSubmitCode = onSubmitCode
                        )
                    }

                    if (state.isRemoteTyping) {
                        item(key = "typing_indicator") {
                            TypingIndicatorBubble(strings = strings)
                        }
                    }
                }

                if (state.messages.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        strings.quickReplies.forEachIndexed { idx, chip ->
                            AssistChip(
                                onClick = { onQuickReplyClick(chip) },
                                label = { Text(chip, style = MaterialTheme.typography.labelMedium) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = chatColors.receivedBubble,
                                    labelColor = MaterialTheme.colorScheme.onBackground
                                ),
                                modifier = Modifier.testTag("quick_reply_chip_$idx")
                            )
                        }
                    }
                }

                PingzaComposerBar(
                    text = state.composerText,
                    pendingAttachmentName = state.pendingAttachment?.fileName,
                    pendingAttachmentSize = state.pendingAttachment?.sizeBytes ?: 0L,
                    isRecordingVoice = state.isRecordingVoice,
                    isHoldRecording = state.isHoldRecording,
                    recordingSeconds = state.recordingSeconds,
                    strings = strings,
                    onTextChange = onComposerChange,
                    onAttachClick = { showAttachmentSheet = true },
                    onClearAttachment = onClearAttachment,
                    onSendClick = onSendClick,
                    onRequestMicPermission = {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onStartVoice = onStartVoiceRecord,
                    onCancelVoice = onCancelVoiceRecord,
                    onSendVoice = onSendVoiceRecord
                )
            }
        }
    }

    if (showAttachmentSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachmentSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(strings.chooseAttachment, style = MaterialTheme.typography.titleMedium)

                Surface(
                    onClick = {
                        showAttachmentSheet = false
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("attach_photo_option")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, tint = chatColors.actionBlue)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(strings.attachPhoto, style = MaterialTheme.typography.bodyLarge)
                    }
                }

                Surface(
                    onClick = {
                        showAttachmentSheet = false
                        filePickerLauncher.launch(arrayOf("*/*"))
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("attach_file_option")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null, tint = chatColors.actionBlue)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(strings.attachFile, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    if (showProfilePreview) {
        Dialog(onDismissRequest = { showProfilePreview = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = state.settings.brandDisplayName,
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    if (state.settings.brandLogoDataUrl.isNotBlank()) {
                        AsyncImage(
                            model = state.settings.brandLogoDataUrl,
                            contentDescription = state.settings.brandDisplayName,
                            modifier = Modifier
                                .size(180.dp)
                                .clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(120.dp)
                                .clip(CircleShape)
                                .background(chatColors.avatarBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(64.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    TextButton(onClick = { showProfilePreview = false }) {
                        Text("Close")
                    }
                }
            }
        }
    }

    fullscreenImageUri?.let { uri ->
        Dialog(onDismissRequest = { fullscreenImageUri = null }) {
            Surface(shape = RoundedCornerShape(16.dp), color = Color.Black) {
                Box(modifier = Modifier.padding(8.dp)) {
                    AsyncImage(
                        model = uri,
                        contentDescription = "Photo preview",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Fit
                    )
                    IconButton(
                        onClick = { fullscreenImageUri = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun PingzaHeaderBar(
    brandName: String,
    brandLogoUrl: String,
    isTyping: Boolean,
    isOffline: Boolean,
    hasCallBadge: Boolean,
    isDark: Boolean,
    strings: PingzaStrings,
    onAvatarClick: () -> Unit,
    onVideoCallClick: () -> Unit,
    onAudioCallClick: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val chatColors = LocalPingzaChatColors.current

    Surface(
        color = chatColors.headerBg,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(chatColors.avatarBg)
                    .clickable(onClick = onAvatarClick),
                contentAlignment = Alignment.Center
            ) {
                if (brandLogoUrl.isNotBlank()) {
                    AsyncImage(
                        model = brandLogoUrl,
                        contentDescription = brandName,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = brandName,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = brandName.ifBlank { "Messages" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                if (isOffline) chatColors.queuedTint else chatColors.activeGreen
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            isTyping -> strings.typingStatus
                            isOffline -> strings.offlineStatus
                            else -> strings.activeNow
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isTyping) chatColors.activeGreen else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box {
                IconButton(
                    onClick = onVideoCallClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("video_call_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = strings.videoCallLabel,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (hasCallBadge) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 9.dp, end = 9.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(chatColors.activeGreen)
                    )
                }
            }

            IconButton(
                onClick = onAudioCallClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("audio_call_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Call,
                    contentDescription = strings.audioCallLabel,
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            IconButton(
                onClick = onToggleDarkMode,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("toggle_dark_mode_button")
            ) {
                Icon(
                    imageVector = if (isDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                    contentDescription = "Theme",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("open_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = strings.settingsTitle,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun OfflineStatusStrip(
    queuedCount: Int,
    isOffline: Boolean,
    isSyncing: Boolean,
    strings: PingzaStrings,
    onRetrySync: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0x26F59E0B))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.WifiOff,
            contentDescription = null,
            tint = Color(0xFFFBBF24),
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (queuedCount > 0) "${strings.offlineBanner} ($queuedCount)" else strings.offlineBanner,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        if (!isOffline && queuedCount > 0) {
            TextButton(onClick = onRetrySync, enabled = !isSyncing) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(strings.syncNow)
            }
        }
    }
}

@Composable
private fun NotificationPermissionCard(
    strings: PingzaStrings,
    onAllow: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(strings.enablePushTitle, style = MaterialTheme.typography.titleMedium)
                Text(
                    strings.enablePushSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(onClick = onAllow) {
                Text(strings.enablePushButton)
            }
        }
    }
}

@Composable
private fun EmptyConversationView(strings: PingzaStrings) {
    val chatColors = LocalPingzaChatColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 72.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(chatColors.avatarBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.ChatBubbleOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = strings.startConversation,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = strings.startConversationSub,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PingzaMessageBubble(
    message: ChatMessageEntity,
    isCustomer: Boolean,
    showReadReceipts: Boolean,
    isPlayingAudio: Boolean,
    submittedCode: String,
    codeStatus: String,
    strings: PingzaStrings,
    onImageClick: (String) -> Unit,
    onToggleAudio: (String) -> Unit,
    onSubmitCode: (String) -> Unit
) {
    val chatColors = LocalPingzaChatColors.current
    val bubbleColor = if (isCustomer) chatColors.sentBubble else chatColors.receivedBubble
    val textColor = if (isCustomer) chatColors.onSentBubble else chatColors.onReceivedBubble

    val shape = if (isCustomer) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp)
    } else {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp)
    }

    val timeFormatter = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val formattedTime = remember(message.createdAtMillis) {
        timeFormatter.format(Date(message.createdAtMillis))
    }

    var codeInput by remember { mutableStateOf("") }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isCustomer) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = shape,
            color = bubbleColor,
            modifier = Modifier
                .widthIn(max = 310.dp)
                .border(0.75.dp, chatColors.bubbleBorder, shape)
        ) {
            Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)) {
                // Image or File Attachment
                if (!message.attachmentUri.isNullOrBlank()) {
                    if (message.attachmentType == AttachmentType.IMAGE.name) {
                        AsyncImage(
                            model = message.attachmentUri,
                            contentDescription = message.attachmentName ?: "Image",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onImageClick(message.attachmentUri) },
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    } else {
                        Surface(
                            color = Color.Black.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Description, contentDescription = null, tint = textColor)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = message.attachmentName ?: "Attachment",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = textColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }

                // Voice Note Player
                if (!message.audioUrl.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                    ) {
                        FilledIconButton(
                            onClick = { onToggleAudio(message.audioUrl) },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = chatColors.actionBlue,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlayingAudio) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play voice message"
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf(10, 18, 12, 22, 15, 20, 12, 17, 21, 14, 10, 16).forEach { h ->
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(h.dp)
                                            .clip(CircleShape)
                                            .background(textColor.copy(alpha = if (isPlayingAudio) 0.95f else 0.55f))
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = String.format(Locale.US, "0:%02d", message.audioDurationSec.coerceAtLeast(1)),
                                style = MaterialTheme.typography.labelSmall,
                                color = textColor.copy(alpha = 0.8f)
                            )
                        }
                    }
                }

                // Call Log Card
                if (message.messageKind == "callLog") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = if (message.callType == "audio") Icons.Default.Call else Icons.Default.Videocam,
                            contentDescription = null,
                            tint = chatColors.activeGreen
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = message.body.ifBlank { strings.videoCallLabel },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = textColor
                            )
                            val dur = (message.callDurationSec ?: 0).coerceAtLeast(0)
                            val durFormatted = String.format(Locale.US, "%d:%02d", dur / 60, dur % 60)
                            val outcomeText = when (message.callOutcome) {
                                "completed" -> "Completed • $durFormatted"
                                "missed" -> "Missed"
                                "cancelled" -> "Cancelled"
                                else -> "${message.callOutcome ?: "completed"} • $durFormatted"
                            }
                            Text(
                                text = outcomeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = textColor.copy(alpha = 0.75f)
                            )
                        }
                    }
                } else if (message.body.isNotBlank()) {
                    Text(
                        text = message.body,
                        style = MaterialTheme.typography.bodyLarge,
                        color = textColor
                    )
                }

                // Inline Code Verification Prompt (matches pingza.xyz messageKind == "codePrompt")
                if (message.messageKind == "codePrompt") {
                    Spacer(modifier = Modifier.height(10.dp))
                    if (codeStatus == "none" || codeStatus == "rejected") {
                        if (codeStatus == "rejected") {
                            Text(
                                text = strings.codeRejected,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFFCA5A5)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = codeInput,
                                onValueChange = { codeInput = it.filter(Char::isDigit) },
                                placeholder = { Text(strings.codePromptPlaceholder) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { onSubmitCode(codeInput) },
                                enabled = codeInput.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = chatColors.actionBlue)
                            ) {
                                Text(strings.applyCode)
                            }
                        }
                    } else {
                        val badgeText = when (codeStatus) {
                            "approved" -> strings.codeApproved
                            else -> "${strings.codePending} ($submittedCode)"
                        }
                        Surface(
                            color = chatColors.activeGreen.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelMedium,
                                color = chatColors.activeGreen,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.72f)
                    )

                    if (isCustomer && showReadReceipts) {
                        val st = MessageStatus.entries.firstOrNull { it.name == message.status }
                            ?: MessageStatus.QUEUED
                        when (st) {
                            MessageStatus.QUEUED -> Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = strings.statusQueued,
                                tint = chatColors.queuedTint,
                                modifier = Modifier.size(14.dp)
                            )
                            MessageStatus.SENT -> Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = strings.statusSent,
                                tint = chatColors.deliveredTickTint,
                                modifier = Modifier.size(14.dp)
                            )
                            MessageStatus.DELIVERED -> Icon(
                                imageVector = Icons.Default.DoneAll,
                                contentDescription = strings.statusDelivered,
                                tint = chatColors.deliveredTickTint,
                                modifier = Modifier.size(15.dp)
                            )
                            MessageStatus.SEEN -> {
                                Icon(
                                    imageVector = Icons.Default.DoneAll,
                                    contentDescription = strings.statusSeen,
                                    tint = chatColors.seenTickTint,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = strings.statusSeen,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = chatColors.seenTickTint
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TypingIndicatorBubble(strings: PingzaStrings) {
    val chatColors = LocalPingzaChatColors.current
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Surface(
            shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
            color = chatColors.receivedBubble,
            modifier = Modifier.border(0.75.dp, chatColors.bubbleBorder, RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp))
        ) {
            Text(
                text = strings.typingStatus,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun PingzaComposerBar(
    text: String,
    pendingAttachmentName: String?,
    pendingAttachmentSize: Long,
    isRecordingVoice: Boolean,
    isHoldRecording: Boolean,
    recordingSeconds: Int,
    strings: PingzaStrings,
    onTextChange: (String) -> Unit,
    onAttachClick: () -> Unit,
    onClearAttachment: () -> Unit,
    onSendClick: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onStartVoice: (holdToRecord: Boolean) -> Unit,
    onCancelVoice: () -> Unit,
    onSendVoice: () -> Unit
) {
    val chatColors = LocalPingzaChatColors.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    var isSwipeCancelActive by remember { mutableStateOf(false) }

    val latestStartVoice by rememberUpdatedState(onStartVoice)
    val latestSendVoice by rememberUpdatedState(onSendVoice)
    val latestCancelVoice by rememberUpdatedState(onCancelVoice)
    val latestRequestMic by rememberUpdatedState(onRequestMicPermission)
    val cancelSwipeThresholdPx = remember(density) { with(density) { -96.dp.toPx() } }

    val timerText = remember(recordingSeconds) {
        val clamped = recordingSeconds.coerceIn(0, 60)
        String.format(Locale.US, "%d:%02d / 1:00", clamped / 60, clamped % 60)
    }
    val nearLimit = recordingSeconds >= 50

    Surface(
        color = chatColors.headerBg,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            if (!pendingAttachmentName.isNullOrBlank()) {
                val kb = (pendingAttachmentSize / 1024L).coerceAtLeast(1L)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.AttachFile, contentDescription = null, tint = chatColors.actionBlue, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "$pendingAttachmentName ($kb KB)",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onClearAttachment, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (isRecordingVoice && !isHoldRecording) {
                // Tap-to-record (hands-free) bar: Cancel + timer (max 1:00) + explicit Send button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tap_recording_bar"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onCancelVoice,
                        modifier = Modifier.testTag("cancel_voice_button")
                    ) {
                        Text(strings.cancelRecording, color = Color(0xFFF87171))
                    }
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${strings.recordingVoiceLabel} $timerText",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = if (nearLimit) Color(0xFFFBBF24) else chatColors.activeGreen
                        )
                    }
                    FilledIconButton(
                        onClick = onSendVoice,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = chatColors.actionBlue,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("send_voice_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = strings.sendVoice)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom
                ) {
                    if (isHoldRecording) {
                        // Press-and-hold banner kept inline so right-side mic pointerInput stays mounted
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(22.dp))
                                .background(MaterialTheme.colorScheme.background)
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("hold_recording_banner"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEF4444))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = timerText,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (nearLimit) Color(0xFFFBBF24) else MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = if (isSwipeCancelActive) strings.releaseToCancelHint else strings.holdToSendHint,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSwipeCancelActive) Color(0xFFF87171) else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onAttachClick,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("attach_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AttachFile,
                                contentDescription = strings.chooseAttachment,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OutlinedTextField(
                            value = text,
                            onValueChange = onTextChange,
                            placeholder = {
                                Text(
                                    text = strings.typeMessageHint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = chatColors.actionBlue,
                                unfocusedBorderColor = chatColors.bubbleBorder,
                                focusedContainerColor = MaterialTheme.colorScheme.background,
                                unfocusedContainerColor = MaterialTheme.colorScheme.background
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { onSendClick() }),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("message_input")
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    val hasContent = !isHoldRecording &&
                        (text.isNotBlank() || !pendingAttachmentName.isNullOrBlank())

                    if (hasContent) {
                        FilledIconButton(
                            onClick = onSendClick,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = chatColors.actionBlue,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("send_message_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send"
                            )
                        }
                    } else {
                        val micSize by animateDpAsState(
                            targetValue = if (isHoldRecording) 54.dp else 48.dp,
                            label = "mic_button_size"
                        )
                        val micColor by animateColorAsState(
                            targetValue = when {
                                isHoldRecording && isSwipeCancelActive -> Color(0xFF991B1B)
                                isHoldRecording -> Color(0xFFEF4444)
                                else -> chatColors.actionBlue
                            },
                            label = "mic_button_color"
                        )

                        Box(
                            modifier = Modifier
                                .size(micSize)
                                .clip(CircleShape)
                                .background(micColor)
                                .semantics(mergeDescendants = true) {
                                    role = Role.Button
                                    contentDescription = "Record voice message"
                                    onClick {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (!granted) {
                                            latestRequestMic()
                                        } else {
                                            latestStartVoice(false)
                                        }
                                        true
                                    }
                                }
                                .pointerInput(context) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        down.consume()

                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (!granted) {
                                            val up = waitForUpOrCancellation()
                                            if (up != null) {
                                                latestRequestMic()
                                            }
                                            return@awaitEachGesture
                                        }

                                        var releasedBeforeHold = false
                                        val earlyUp = withTimeoutOrNull(220L) {
                                            val upOrCancel = waitForUpOrCancellation()
                                            releasedBeforeHold = true
                                            upOrCancel
                                        }

                                        if (releasedBeforeHold) {
                                            if (earlyUp != null) {
                                                // Single tap -> enter tap-to-record mode with Send button
                                                latestStartVoice(false)
                                            }
                                            return@awaitEachGesture
                                        }

                                        // Pressed & held >= 220ms -> record while held & auto-send on release
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        isSwipeCancelActive = false
                                        latestStartVoice(true)

                                        var cancelledBySwipe = false
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                                ?: event.changes.firstOrNull()
                                            if (change == null) {
                                                isSwipeCancelActive = false
                                                latestCancelVoice()
                                                break
                                            }

                                            val dx = change.position.x - down.position.x
                                            cancelledBySwipe = dx < cancelSwipeThresholdPx
                                            isSwipeCancelActive = cancelledBySwipe

                                            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                                isSwipeCancelActive = false
                                                if (cancelledBySwipe) {
                                                    latestCancelVoice()
                                                } else {
                                                    latestSendVoice()
                                                }
                                                break
                                            }
                                            change.consume()
                                        }
                                    }
                                }
                                .testTag("voice_record_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = null,
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}
