package com.chadavs.chat

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import java.io.File

class VoiceRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var player: MediaPlayer? = null
    var isRecording: Boolean = false
        private set

    fun startRecording(): Boolean {
        return try {
            val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            outputFile = file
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
                setAudioEncodingBitRate(32000)
                setAudioSamplingRate(16000)
                setMaxDuration(45000) // حتى 45 ثانية لحجم خفيف وسريع
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mr
            isRecording = true
            true
        } catch (e: Exception) {
            ErrorLogger.logError("VoiceStart", e)
            isRecording = false
            false
        }
    }

    fun stopAndEncodeBase64(): String? {
        if (!isRecording) return null
        return try {
            recorder?.apply {
                stop()
                release()
            }
            recorder = null
            isRecording = false
            val file = outputFile ?: return null
            if (!file.exists() || file.length() == 0L) return null
            val bytes = file.readBytes()
            file.delete()
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (e: Exception) {
            ErrorLogger.logError("VoiceStop", e)
            try { recorder?.release() } catch (_: Exception) {}
            recorder = null
            isRecording = false
            null
        }
    }

    fun cancelRecording() {
        try {
            recorder?.stop()
        } catch (_: Exception) {}
        try {
            recorder?.release()
        } catch (_: Exception) {}
        recorder = null
        isRecording = false
        outputFile?.delete()
    }

    fun playBase64(base64Audio: String, onComplete: () -> Unit = {}) {
        stopPlayback()
        try {
            val bytes = Base64.decode(base64Audio, Base64.NO_WRAP)
            val tempFile = File(context.cacheDir, "play_${System.currentTimeMillis()}.m4a")
            tempFile.writeBytes(bytes)
            player = MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                setOnCompletionListener {
                    tempFile.delete()
                    onComplete()
                }
                setOnErrorListener { _, _, _ ->
                    tempFile.delete()
                    onComplete()
                    true
                }
                prepare()
                start()
            }
        } catch (e: Exception) {
            ErrorLogger.logError("VoicePlay", e)
            onComplete()
        }
    }

    fun stopPlayback() {
        try {
            player?.stop()
            player?.release()
        } catch (_: Exception) {}
        player = null
    }
}
