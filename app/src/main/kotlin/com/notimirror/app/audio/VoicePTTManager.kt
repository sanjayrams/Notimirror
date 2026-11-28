package com.notimirror.app.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Base64
import android.util.Log
import com.notimirror.app.model.AudioRouteMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

class VoicePTTManager(
    private val intercomAudioManager: IntercomAudioManager
) {
    companion object {
        private const val TAG = "VoicePTTManager"
        const val SAMPLE_RATE = 16000
        private const val MAX_DURATION_BYTES = SAMPLE_RATE * 2 * 10 // 10 seconds max
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recordingJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var outputBuffer: ByteArrayOutputStream? = null

    @Volatile
    var isRecording: Boolean = false
        private set

    @SuppressLint("MissingPermission")
    fun startRecording(onAutoStop: ((String) -> Unit)? = null) {
        if (isRecording) return
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        try {
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord failed to initialize")
                recorder.release()
                return
            }

            audioRecord = recorder
            outputBuffer = ByteArrayOutputStream()
            isRecording = true
            recorder.startRecording()

            recordingJob = scope.launch {
                val temp = ByteArray(minBuf)
                while (isActive && isRecording) {
                    val read = recorder.read(temp, 0, temp.size)
                    if (read > 0) {
                        val buf = outputBuffer ?: break
                        buf.write(temp, 0, read)
                        if (buf.size() >= MAX_DURATION_BYTES) {
                            val encoded = stopRecordingInternal()
                            if (encoded != null && onAutoStop != null) {
                                withContext(Dispatchers.Main) {
                                    onAutoStop(encoded)
                                }
                            }
                            break
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error starting PTT recording", e)
            isRecording = false
        }
    }

    fun stopRecording(): String? {
        return stopRecordingInternal()
    }

    private fun stopRecordingInternal(): String? {
        if (!isRecording) return null
        isRecording = false
        recordingJob?.cancel()
        recordingJob = null

        return try {
            audioRecord?.stop()
            audioRecord?.release()
            audioRecord = null
            val bytes = outputBuffer?.toByteArray()
            outputBuffer = null
            if (bytes != null && bytes.size > 1600) { // > 50ms
                Base64.encodeToString(bytes, Base64.NO_WRAP)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping PTT recording", e)
            null
        }
    }

    fun playVoiceBurst(
        audioBase64: String,
        sampleRate: Int,
        routeMode: AudioRouteMode,
        onDuckChanged: ((Boolean) -> Unit)? = null
    ) {
        scope.launch {
            try {
                val pcmBytes = Base64.decode(audioBase64, Base64.NO_WRAP)
                if (pcmBytes.isEmpty()) return@launch

                onDuckChanged?.invoke(true)
                intercomAudioManager.acquireRoute(routeMode)

                val attrs = AudioAttributes.Builder()
                    .setUsage(
                        if (routeMode == AudioRouteMode.FORCE_HFP_SCO) {
                            AudioAttributes.USAGE_VOICE_COMMUNICATION
                        } else {
                            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE
                        }
                    )
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()

                val format = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()

                val track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(pcmBytes.size)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(pcmBytes, 0, pcmBytes.size)
                track.play()

                val durationMs = (pcmBytes.size.toLong() * 1000L) / (sampleRate * 2L)
                kotlinx.coroutines.delay(durationMs + 250L)

                track.stop()
                track.release()
            } catch (e: Exception) {
                Log.e(TAG, "Error playing voice burst", e)
            } finally {
                intercomAudioManager.releaseRoute()
                onDuckChanged?.invoke(false)
            }
        }
    }
}
