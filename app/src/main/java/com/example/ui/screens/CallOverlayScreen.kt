package com.example.ui.screens

import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.ui.ActiveCallState
import com.example.ui.PingzaStrings
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun CallOverlayScreen(
    call: ActiveCallState,
    brandName: String,
    brandLogoUrl: String,
    strings: PingzaStrings,
    onEndCall: (durationSec: Int, outcome: String) -> Unit
) {
    var isRinging by remember { mutableStateOf(true) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var isMuted by remember { mutableStateOf(false) }
    var isSpeakerMuted by remember { mutableStateOf(false) }

    BackHandler {
        val outcome = if (isRinging) "cancelled" else "completed"
        onEndCall(elapsedSec, outcome)
    }

    DisposableEffect(isRinging) {
        var toneGen: ToneGenerator? = null
        if (isRinging) {
            toneGen = runCatching {
                ToneGenerator(AudioManager.STREAM_VOICE_CALL, 55).apply {
                    startTone(ToneGenerator.TONE_SUP_RINGTONE)
                }
            }.getOrNull()
        }
        onDispose {
            runCatching {
                toneGen?.stopTone()
                toneGen?.release()
            }
        }
    }

    LaunchedEffect(call) {
        delay(call.ringDurationSec * 1000L)
        isRinging = false
        while (elapsedSec < call.maxDurationSec) {
            delay(1000L)
            elapsedSec += 1
        }
        onEndCall(elapsedSec, "completed")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF07090D))
    ) {
        if (!isRinging && call.callType == "video" && !call.videoUrl.isNullOrBlank()) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoURI(Uri.parse(call.videoUrl))
                        setOnPreparedListener { mp ->
                            mp.isLooping = true
                            if (isSpeakerMuted) mp.setVolume(0f, 0f) else mp.setVolume(1f, 1f)
                            start()
                        }
                        setOnErrorListener { _, _, _ -> true }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 36.dp)
            ) {
                if (isRinging || call.callType == "audio" || call.videoUrl.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1B202B)),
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
                                tint = Color(0xFF9CA3AF),
                                modifier = Modifier.size(52.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                }

                Surface(
                    color = Color.Black.copy(alpha = 0.45f),
                    shape = CircleShape
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = brandName.ifBlank { "Messages" },
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                        val statusText = if (isRinging) {
                            strings.callingLabel
                        } else {
                            val min = elapsedSec / 60
                            val sec = elapsedSec % 60
                            String.format(Locale.US, "%s • %02d:%02d", strings.connectedLabel, min, sec)
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF10B981)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledIconButton(
                    onClick = { isMuted = !isMuted },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isMuted) Color.White else Color(0xFF1F2937),
                        contentColor = if (isMuted) Color.Black else Color.White
                    ),
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = "Mute microphone"
                    )
                }

                FilledIconButton(
                    onClick = {
                        val outcome = if (isRinging) "cancelled" else "completed"
                        onEndCall(elapsedSec, outcome)
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color(0xFFE11D48),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.size(68.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CallEnd,
                        contentDescription = strings.endCallLabel,
                        modifier = Modifier.size(30.dp)
                    )
                }

                FilledIconButton(
                    onClick = { isSpeakerMuted = !isSpeakerMuted },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isSpeakerMuted) Color.White else Color(0xFF1F2937),
                        contentColor = if (isSpeakerMuted) Color.Black else Color.White
                    ),
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = if (isSpeakerMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Toggle audio"
                    )
                }
            }
        }
    }
}
