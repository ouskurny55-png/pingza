package com.example.data.media

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID

data class RecordedVoiceNote(
    val storageId: String,
    val file: File,
    val mimeType: String,
    val durationSec: Int
)

class VoiceRecorderHelper(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null
    private var currentStorageId: String? = null
    private var startMillis: Long = 0L

    fun startRecording(): Result<Unit> = runCatching {
        stopSilently()
        val dir = File(context.filesDir, "voice_notes").apply { if (!exists()) mkdirs() }
        val storageId = "voice_" + UUID.randomUUID().toString().replace("-", "").take(12)
        val outFile = File(dir, "$storageId.m4a")

        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        mr.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(32_000) // Low-bandwidth crisp voice note
            setAudioSamplingRate(22_050)
            setOutputFile(outFile.absolutePath)
            prepare()
            start()
        }
        recorder = mr
        currentFile = outFile
        currentStorageId = storageId
        startMillis = System.currentTimeMillis()
    }

    fun stopAndBuild(): Result<RecordedVoiceNote> = runCatching {
        val mr = recorder ?: error("Not recording")
        val file = currentFile ?: error("No recording file")
        val storageId = currentStorageId ?: error("Missing voice ID")
        val elapsedMs = System.currentTimeMillis() - startMillis
        val durationSec = (elapsedMs / 1000L)
            .toInt()
            .coerceIn(1, MAX_DURATION_SEC)

        val stopOk = runCatching { mr.stop() }.isSuccess
        runCatching { mr.release() }
        recorder = null
        currentFile = null
        currentStorageId = null

        if (!stopOk || !file.exists() || file.length() <= 0L) {
            file.delete()
            error("Recording too short")
        }

        RecordedVoiceNote(
            storageId = storageId,
            file = file,
            mimeType = "audio/mp4",
            durationSec = durationSec
        )
    }

    companion object {
        const val MAX_DURATION_SEC = 60
    }

    fun cancelRecording() {
        val file = currentFile
        stopSilently()
        file?.delete()
    }

    private fun stopSilently() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        currentFile = null
        currentStorageId = null
    }
}

class VoicePlayerManager {
    private var player: MediaPlayer? = null
    private val _playingMessageId = MutableStateFlow<String?>(null)
    val playingMessageId: StateFlow<String?> = _playingMessageId.asStateFlow()

    fun togglePlay(messageId: String, sourceUrl: String) {
        if (_playingMessageId.value == messageId) {
            stop()
            return
        }
        stop()
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(sourceUrl)
                setOnPreparedListener {
                    _playingMessageId.value = messageId
                    it.start()
                }
                setOnCompletionListener {
                    stop()
                }
                setOnErrorListener { _, _, _ ->
                    stop()
                    true
                }
                prepareAsync()
            }
            player = mp
        }.onFailure {
            stop()
        }
    }

    fun stop() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        _playingMessageId.value = null
    }
}
