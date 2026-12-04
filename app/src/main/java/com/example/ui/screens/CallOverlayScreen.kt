package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VideocamOff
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.ui.ActiveCallState
import com.example.ui.CallPhase
import com.example.ui.PingzaStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.sin

private val CallBgColor = Color(0xFF0A0F14)
private val CallSurfaceColor = Color(0xFF151922)
private val CallPillBgColor = Color(0xE6161B24)
private val CallEmerald = Color(0xFF34D399)
private val CallEmeraldPulse = Color(0xFF10B981)
private val CallDeclinedText = Color(0xFFFDA4AF)
private val CallUnavailableText = Color(0xFFD1D5DB)
private val CallEndRose = Color(0xFFE11D48)

@Composable
fun CallOverlayScreen(
    call: ActiveCallState,
    brandName: String,
    brandLogoUrl: String,
    strings: PingzaStrings,
    onCallConnected: () -> Unit,
    onEndCall: (durationSec: Int, currentPhase: CallPhase) -> Unit
) {
    val context = LocalContext.current

    var phase by remember(call) { mutableStateOf(call.initialPhase) }
    var elapsedSec by remember(call) { mutableIntStateOf(0) }
    var isMuted by remember(call) { mutableStateOf(false) }
    var isSpeakerOn by remember(call) { mutableStateOf(true) }
    var isSwapped by remember(call) { mutableStateOf(false) }

    val hasCameraPermission = remember(call) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    val currentPhase by rememberUpdatedState(phase)
    val currentElapsed by rememberUpdatedState(elapsedSec)
    val speakerOnUpdated by rememberUpdatedState(isSpeakerOn)

    BackHandler {
        onEndCall(currentElapsed, currentPhase)
    }

    // Call lifecycle timer matching https://pingza.xyz/
    LaunchedEffect(call) {
        when (call.initialPhase) {
            CallPhase.DENIED_DISCONNECTING -> {
                delay(1700L)
                onEndCall(0, CallPhase.DENIED_DISCONNECTING)
            }
            CallPhase.REPEAT_DISCONNECTING -> {
                delay(1700L)
                onEndCall(0, CallPhase.REPEAT_DISCONNECTING)
            }
            CallPhase.RINGING -> {
                if (call.callType == "audio") {
                    // Audio call rings indefinitely until the user hangs up
                    return@LaunchedEffect
                }
                delay(call.ringDurationSec.coerceAtLeast(1) * 1000L)
                phase = CallPhase.CONNECTED
                onCallConnected()
                while (elapsedSec < call.maxDurationSec) {
                    delay(1000L)
                    elapsedSec += 1
                }
                onEndCall(elapsedSec, CallPhase.CONNECTED)
            }
            CallPhase.CONNECTED -> {
                onCallConnected()
                while (elapsedSec < call.maxDurationSec) {
                    delay(1000L)
                    elapsedSec += 1
                }
                onEndCall(elapsedSec, CallPhase.CONNECTED)
            }
        }
    }

    // 440Hz + 480Hz dual-sine ringback burst every 2 seconds while ringing or disconnecting
    val isToneActive = phase == CallPhase.RINGING ||
        phase == CallPhase.DENIED_DISCONNECTING ||
        phase == CallPhase.REPEAT_DISCONNECTING

    LaunchedEffect(isToneActive) {
        if (!isToneActive) return@LaunchedEffect
        while (isActive) {
            playDualToneRingBurst(speakerOn = speakerOnUpdated)
            delay(1100L)
        }
    }

    val showLocalCameraPip = call.callType == "video" &&
        (phase == CallPhase.RINGING || phase == CallPhase.CONNECTED)
    val showRemoteVideo = call.callType == "video" &&
        phase == CallPhase.CONNECTED &&
        !call.videoUrl.isNullOrBlank()

    val pipShape = RoundedCornerShape(16.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CallBgColor)
    ) {
        val remoteContainerModifier = if (showLocalCameraPip && isSwapped) {
            Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 16.dp, end = 16.dp)
                .size(width = 112.dp, height = 160.dp)
                .zIndex(2f)
                .shadow(10.dp, pipShape)
                .clip(pipShape)
                .background(CallSurfaceColor)
                .border(1.dp, Color.White.copy(alpha = 0.25f), pipShape)
                .clickable { isSwapped = false }
                .semantics {
                    contentDescription = strings.swapCameraViewsDesc
                    role = Role.Button
                }
                .testTag("call_pip_swap_container")
        } else {
            Modifier
                .fillMaxSize()
                .zIndex(0f)
        }

        val localContainerModifier = if (showLocalCameraPip && !isSwapped) {
            Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 16.dp, end = 16.dp)
                .size(width = 112.dp, height = 160.dp)
                .zIndex(2f)
                .shadow(10.dp, pipShape)
                .clip(pipShape)
                .background(CallSurfaceColor)
                .border(1.dp, Color.White.copy(alpha = 0.25f), pipShape)
                .clickable { isSwapped = true }
                .semantics {
                    contentDescription = strings.swapCameraViewsDesc
                    role = Role.Button
                }
                .testTag("call_pip_swap_container")
        } else {
            Modifier
                .fillMaxSize()
                .zIndex(0f)
        }
        // Remote stage (full-screen by default, moves into top-right PiP when swapped)
        Box(
            modifier = remoteContainerModifier,
            contentAlignment = Alignment.Center
        ) {
            val remoteVideoUrl = call.videoUrl
            if (showRemoteVideo && !remoteVideoUrl.isNullOrBlank()) {
                RemoteVideoTextureSurface(
                    videoUrl = remoteVideoUrl,
                    isSpeakerOn = isSpeakerOn,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                RemoteAvatarStage(
                    brandName = brandName,
                    brandLogoUrl = brandLogoUrl,
                    compact = showLocalCameraPip && isSwapped
                )
            }
        }

        // Subtle dark gradient scrim at top & bottom over full-screen video for crisp legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(1f)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.52f),
                        0.28f to Color.Transparent,
                        0.72f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.58f)
                    )
                )
        )

        // Local front camera PiP (shown during video call ringing & connected)
        if (showLocalCameraPip) {
            Box(
                modifier = localContainerModifier,
                contentAlignment = Alignment.Center
            ) {
                if (hasCameraPermission) {
                    FrontCameraPreviewSurface(modifier = Modifier.fillMaxSize())
                } else {
                    LocalCameraFallback(
                        youLabel = strings.youLabel,
                        compact = !isSwapped
                    )
                }
            }
        }

        // Top Call Info Header (aligned start to clear top-right PiP when camera PiP is visible)
        Column(
            modifier = Modifier
                .align(if (showLocalCameraPip) Alignment.TopStart else Alignment.TopCenter)
                .zIndex(3f)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(
                    top = 20.dp,
                    start = 20.dp,
                    end = if (showLocalCameraPip) 144.dp else 20.dp
                ),
            horizontalAlignment = if (showLocalCameraPip) Alignment.Start else Alignment.CenterHorizontally
        ) {
            Text(
                text = if (call.callType == "video") strings.videoCallHeaderLabel else strings.voiceCallHeaderLabel,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = CallEmerald
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = brandName.ifBlank { "Messages" },
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF3F5F8),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))

            val (statusText, statusColor) = when (phase) {
                CallPhase.DENIED_DISCONNECTING -> strings.callDeclinedDisconnecting to CallDeclinedText
                CallPhase.REPEAT_DISCONNECTING -> strings.callUnavailableDisconnecting to CallUnavailableText
                CallPhase.RINGING -> {
                    val label = if (call.isOffline) strings.offlineStatus else strings.ringingLabel
                    label to CallEmerald
                }
                CallPhase.CONNECTED -> {
                    val min = elapsedSec / 60
                    val sec = elapsedSec % 60
                    String.format(Locale.US, "%02d:%02d", min, sec) to CallEmerald
                }
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = statusColor
            )
        }

        // Bottom Floating Glass Control Pill: Speaker, Mute Mic, End Call
        Surface(
            color = CallPillBgColor,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(3f)
                .navigationBarsPadding()
                .padding(bottom = 28.dp, start = 20.dp, end = 20.dp)
                .widthIn(max = 320.dp)
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(24.dp))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1. Speaker Toggle (starts ON by default matching site)
                FilledIconButton(
                    onClick = { isSpeakerOn = !isSpeakerOn },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isSpeakerOn) Color.White else Color.White.copy(alpha = 0.12f),
                        contentColor = if (isSpeakerOn) CallBgColor else Color.White
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("call_speaker_button")
                ) {
                    Icon(
                        imageVector = if (isSpeakerOn) {
                            Icons.AutoMirrored.Filled.VolumeUp
                        } else {
                            Icons.AutoMirrored.Filled.VolumeOff
                        },
                        contentDescription = strings.toggleSpeakerDesc
                    )
                }

                // 2. Mute Mic Toggle
                FilledIconButton(
                    onClick = { isMuted = !isMuted },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isMuted) Color.White else Color.White.copy(alpha = 0.12f),
                        contentColor = if (isMuted) CallBgColor else Color.White
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("call_mute_button")
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = strings.toggleMicDesc
                    )
                }

                // 3. End Call Button
                FilledIconButton(
                    onClick = { onEndCall(currentElapsed, currentPhase) },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = CallEndRose,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("end_call_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.CallEnd,
                        contentDescription = strings.endCallLabel
                    )
                }
            }
        }
    }
}

@Composable
private fun RemoteAvatarStage(
    brandName: String,
    brandLogoUrl: String,
    compact: Boolean
) {
    val avatarSize = if (compact) 52.dp else 104.dp
    val pulseScale = if (!compact) {
        val transition = rememberInfiniteTransition(label = "call_avatar_pulse")
        transition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.24f,
            animationSpec = infiniteRepeatable(
                animation = tween(1350, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "pulse_scale"
        ).value
    } else 1f

    val pulseAlpha = if (!compact) {
        val transition = rememberInfiniteTransition(label = "call_avatar_pulse_alpha")
        transition.animateFloat(
            initialValue = 0.55f,
            targetValue = 0.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(1350, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "pulse_alpha"
        ).value
    } else 0f

    Box(contentAlignment = Alignment.Center) {
        if (!compact) {
            Box(
                modifier = Modifier
                    .size(avatarSize)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .border(2.dp, CallEmeraldPulse.copy(alpha = pulseAlpha), CircleShape)
            )
        }
        Box(
            modifier = Modifier
                .size(avatarSize)
                .clip(CircleShape)
                .background(Color(0xFF1B202B))
                .border(1.5.dp, CallEmerald.copy(alpha = 0.45f), CircleShape),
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
                    modifier = Modifier.size(if (compact) 26.dp else 48.dp)
                )
            }
        }
    }
}

@Composable
private fun LocalCameraFallback(youLabel: String, compact: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF1A202C))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.VideocamOff,
            contentDescription = youLabel,
            tint = Color(0xFF9CA3AF),
            modifier = Modifier.size(if (compact) 22.dp else 40.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = youLabel,
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleMedium,
            color = Color(0xFFE5E7EB)
        )
    }
}

@Composable
private fun FrontCameraPreviewSurface(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner, previewView) {
        val disposed = AtomicBoolean(false)
        var boundProvider: ProcessCameraProvider? = null
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)

        providerFuture.addListener({
            if (disposed.get()) return@addListener
            runCatching {
                val cameraProvider = providerFuture.get()
                boundProvider = cameraProvider
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val selector = if (cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview)
            }
        }, mainExecutor)

        onDispose {
            disposed.set(true)
            runCatching { boundProvider?.unbindAll() }
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}

@Composable
private fun RemoteVideoTextureSurface(
    videoUrl: String,
    isSpeakerOn: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val speakerOnLatest by rememberUpdatedState(isSpeakerOn)
    val playerHolder = remember(videoUrl) {
        object {
            var mediaPlayer: MediaPlayer? = null
            var surface: Surface? = null
            var videoWidth: Int = 0
            var videoHeight: Int = 0
            var viewWidth: Int = 0
            var viewHeight: Int = 0
        }
    }

    fun applyCenterCropTransform(textureView: TextureView) {
        val vw = playerHolder.viewWidth
        val vh = playerHolder.viewHeight
        val videoW = playerHolder.videoWidth
        val videoH = playerHolder.videoHeight
        if (vw <= 0 || vh <= 0 || videoW <= 0 || videoH <= 0) return

        val scaleX = vw.toFloat() / videoW.toFloat()
        val scaleY = vh.toFloat() / videoH.toFloat()
        val maxScale = maxOf(scaleX, scaleY)

        val sx = (videoW * maxScale) / vw.toFloat()
        val sy = (videoH * maxScale) / vh.toFloat()

        val matrix = Matrix().apply {
            setScale(sx, sy, vw / 2f, vh / 2f)
        }
        textureView.setTransform(matrix)
    }

    LaunchedEffect(isSpeakerOn) {
        val vol = if (isSpeakerOn) 1f else 0f
        runCatching { playerHolder.mediaPlayer?.setVolume(vol, vol) }
    }

    DisposableEffect(videoUrl) {
        onDispose {
            runCatching {
                playerHolder.mediaPlayer?.stop()
                playerHolder.mediaPlayer?.release()
            }
            playerHolder.mediaPlayer = null
            runCatching { playerHolder.surface?.release() }
            playerHolder.surface = null
        }
    }

    AndroidView(
        factory = { ctx ->
            val textureView = TextureView(ctx)
            textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                    playerHolder.viewWidth = width
                    playerHolder.viewHeight = height
                    val surf = Surface(st)
                    playerHolder.surface = surf

                    runCatching {
                        val mp = MediaPlayer().apply {
                            setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .build()
                            )
                            setDataSource(context, Uri.parse(videoUrl))
                            setSurface(surf)
                            isLooping = true
                            setOnVideoSizeChangedListener { _, w, h ->
                                playerHolder.videoWidth = w
                                playerHolder.videoHeight = h
                                textureView.post { applyCenterCropTransform(textureView) }
                            }
                            setOnPreparedListener { readyPlayer ->
                                val vol = if (speakerOnLatest) 1f else 0f
                                readyPlayer.setVolume(vol, vol)
                                readyPlayer.start()
                            }
                            setOnErrorListener { _, _, _ -> true }
                            prepareAsync()
                        }
                        playerHolder.mediaPlayer = mp
                    }
                }

                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                    playerHolder.viewWidth = width
                    playerHolder.viewHeight = height
                    applyCenterCropTransform(textureView)
                }

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        runCatching {
                            playerHolder.mediaPlayer?.stop()
                            playerHolder.mediaPlayer?.release()
                        }
                        playerHolder.mediaPlayer = null
                        runCatching { playerHolder.surface?.release() }
                        playerHolder.surface = null
                        return true
                    }

                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
            }
            textureView
        },
        modifier = modifier
    )
}

private suspend fun playDualToneRingBurst(speakerOn: Boolean) = withContext(Dispatchers.Default) {
    val sampleRate = 16000
    val durationMs = 900
    val sampleCount = (sampleRate * durationMs) / 1000
    val pcm = ShortArray(sampleCount)
    val fadeSamples = (sampleRate * 30) / 1000
    val gain = if (speakerOn) 0.20 else 0.07

    for (i in 0 until sampleCount) {
        val t = i.toDouble() / sampleRate.toDouble()
        val env = when {
            i < fadeSamples -> i.toDouble() / fadeSamples
            i > sampleCount - fadeSamples -> (sampleCount - i).toDouble() / fadeSamples
            else -> 1.0
        }.coerceIn(0.0, 1.0)
        val wave = (sin(2.0 * PI * 440.0 * t) + sin(2.0 * PI * 480.0 * t)) * 0.5
        pcm[i] = (wave * env * gain * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    var track: AudioTrack? = null
    try {
        track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(pcm.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(pcm, 0, pcm.size)
        track.play()
        delay(durationMs.toLong())
    } catch (_: Throwable) {
        delay(durationMs.toLong())
    } finally {
        runCatching { track?.stop() }
        runCatching { track?.release() }
    }
}
