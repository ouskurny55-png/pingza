package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AppScreen
import com.example.ui.ChatViewModel
import com.example.ui.screens.CallOverlayScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.stringsFor
import com.example.ui.theme.PingzaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as PingzaApplication

        setContent {
            val viewModel: ChatViewModel = viewModel(factory = ChatViewModel.factory(app))
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val strings = stringsFor(state.settings.language)

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> viewModel.onForegroundChanged(true)
                        Lifecycle.Event.ON_PAUSE -> viewModel.onForegroundChanged(false)
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            PingzaTheme(themeMode = state.settings.themeMode) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Crossfade(targetState = state.currentScreen, label = "pingza_screen") { screen ->
                        when (screen) {
                            AppScreen.CHAT -> ChatScreen(
                                state = state,
                                strings = strings,
                                onComposerChange = viewModel::updateComposerText,
                                onSendClick = viewModel::sendCustomerMessage,
                                onQuickReplyClick = viewModel::sendQuickMessage,
                                onAttachImage = viewModel::attachImage,
                                onAttachDocument = viewModel::attachDocument,
                                onClearAttachment = viewModel::clearAttachment,
                                onStartVoiceRecord = { holdToRecord -> viewModel.startVoiceRecording(holdToRecord) },
                                onCancelVoiceRecord = viewModel::cancelVoiceRecording,
                                onSendVoiceRecord = viewModel::stopAndSendVoiceRecording,
                                onToggleAudioPlayback = viewModel::toggleAudioPlayback,
                                onSubmitCode = viewModel::submitCode,
                                onStartCall = viewModel::startCall,
                                onRetrySync = viewModel::retrySyncNow,
                                onToggleDarkMode = viewModel::toggleDarkModeQuick,
                                onNavigate = viewModel::navigateTo
                            )

                            AppScreen.SETTINGS -> SettingsScreen(
                                state = state,
                                strings = strings,
                                onBack = { viewModel.navigateTo(AppScreen.CHAT) },
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetLanguage = viewModel::setLanguage,
                                onSetLowBandwidth = viewModel::setLowBandwidthMode,
                                onSetLiveSync = viewModel::setLiveSyncEnabled,
                                onSetReadReceipts = viewModel::setReadReceiptsEnabled,
                                onSendTestNotification = { viewModel.sendTestPushNotification() }
                            )
                        }
                    }

                    state.activeCall?.let { activeCall ->
                        CallOverlayScreen(
                            call = activeCall,
                            brandName = state.settings.brandDisplayName,
                            brandLogoUrl = state.settings.brandLogoDataUrl,
                            strings = strings,
                            onCallConnected = viewModel::onCallConnected,
                            onEndCall = viewModel::endCall
                        )
                    }
                }
            }
        }
    }
}
