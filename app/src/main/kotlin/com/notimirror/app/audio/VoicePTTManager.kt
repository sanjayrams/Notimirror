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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

class VoicePTTManager(
    private val intercomAudioManager: IntercomAudioManager
) {
    companion object {
        private const val TAG = "VoicePTTManager"
        const val SAMPLE_RATE = 16000
        private const val MAX_DURATION_BYTES = SAMPLE_RATE * 2 * 10 // 10 seconds max
        private const val VOX_MAX_BYTES = SAMPLE_RATE * 2 * 8 // 8 seconds max per VOX burst
        private const val VOX_SILENCE_HANGOVER_MS = 1200L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recordingJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var outputBuffer: ByteArrayOutputStream? = null

    private var voxJob: Job? = null
    private var voxRecord: AudioRecord? = null

    private val _isVoxListening = MutableStateFlow(false)
    val isVoxListening: StateFlow<Boolean> = _isVoxListening.asStateFlow()

    private val _isVoxSpeaking = MutableStateFlow(false)
    val isVoxSpeaking: StateFlow<Boolean> = _isVoxSpeaking.asStateFlow()

    @Volatile
    var isRecording: Boolean = false
        private set

    @Volatile
    private var isPlayingIncoming: Boolean = false

    @SuppressLint("MissingPermission")
    fun startRecording(
        useBluetoothMic: Boolean = true,
        onAutoStop: ((String) -> Unit)? = null
    ) {
        if (isRecording) return
        stopVoxListening()

        if (useBluetoothMic) {
            intercomAudioManager.startScoMic()
        }

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val source = if (useBluetoothMic && intercomAudioManager.headsetStatus.value.supportsSco) {
            MediaRecorder.AudioSource.VOICE_COMMUNICATION
        } else {
            MediaRecorder.AudioSource.MIC
        }

        try {
            val recorder = AudioRecord(
                source,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord failed to initialize")
                recorder.release()
                intercomAudioManager.stopScoMic()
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
            intercomAudioManager.stopScoMic()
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
            intercomAudioManager.stopScoMic()
            val bytes = outputBuffer?.toByteArray()
            outputBuffer = null
            if (bytes != null && bytes.size > 1600) { // > 50ms
                Base64.encodeToString(bytes, Base64.NO_WRAP)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping PTT recording", e)
            intercomAudioManager.stopScoMic()
            null
        }
    }

    @SuppressLint("MissingPermission")
    fun startVoxListening(
        useBluetoothMic: Boolean = true,
        thresholdRms: Int = 1800,
        onSpeechCaptured: (String) -> Unit
    ) {
        stopVoxListening()
        if (isRecording) return

        if (useBluetoothMic) {
            intercomAudioManager.startScoMic()
        }

        val frameBytes = 640 // 20ms at 16kHz 16-bit mono
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(frameBytes * 4)

        val source = if (useBluetoothMic && intercomAudioManager.headsetStatus.value.supportsSco) {
            MediaRecorder.AudioSource.VOICE_COMMUNICATION
        } else {
            MediaRecorder.AudioSource.MIC
        }

        voxJob = scope.launch {
            var recorder: AudioRecord? = null
            try {
                recorder = AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recorder.release()
                    intercomAudioManager.stopScoMic()
                    return@launch
                }

                voxRecord = recorder
                _isVoxListening.value = true
                recorder.startRecording()

                val buf = ByteArray(frameBytes)
                var speechBuf: ByteArrayOutputStream? = null
                var lastLoudTime = 0L

                while (isActive && _isVoxListening.value) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (read <= 0) continue

                    // Pause VOX capture while incoming voice is playing to prevent feedback echo
                    if (isPlayingIncoming) {
                        speechBuf = null
                        _isVoxSpeaking.value = false
                        continue
                    }

                    val rms = computeRms(buf, read)
                    val now = System.currentTimeMillis()

                    if (rms >= thresholdRms) {
                        lastLoudTime = now
                        if (speechBuf == null) {
                            speechBuf = ByteArrayOutputStream()
                            _isVoxSpeaking.value = true
                        }
                        speechBuf.write(buf, 0, read)
                    } else if (speechBuf != null) {
                        speechBuf.write(buf, 0, read)
                        val silenceElapsed = now - lastLoudTime
                        if (silenceElapsed >= VOX_SILENCE_HANGOVER_MS || speechBuf.size() >= VOX_MAX_BYTES) {
                            val bytes = speechBuf.toByteArray()
                            speechBuf = null
                            _isVoxSpeaking.value = false
                            if (bytes.size > 6400) { // > 200ms
                                val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                                withContext(Dispatchers.Main) {
                                    onSpeechCaptured(encoded)
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "VOX listener stopped: ${e.message}")
            } finally {
                _isVoxListening.value = false
                _isVoxSpeaking.value = false
                try {
                    recorder?.stop()
                    recorder?.release()
                } catch (_: Exception) {
                }
                voxRecord = null
                intercomAudioManager.stopScoMic()
            }
        }
    }

    fun stopVoxListening() {
        _isVoxListening.value = false
        _isVoxSpeaking.value = false
        voxJob?.cancel()
        voxJob = null
        try {
            voxRecord?.stop()
            voxRecord?.release()
        } catch (_: Exception) {
        }
        voxRecord = null
        intercomAudioManager.stopScoMic()
    }

    private fun computeRms(bytes: ByteArray, length: Int): Double {
        var sum = 0.0
        val sampleCount = length / 2
        if (sampleCount == 0) return 0.0
        var i = 0
        while (i + 1 < length) {
            val sample = (bytes[i].toInt() and 0xFF) or (bytes[i + 1].toInt() shl 8)
            sum += sample * sample
            i += 2
        }
        return sqrt(sum / sampleCount)
    }

    fun playVoiceBurst(
        audioBase64: String,
        sampleRate: Int,
        routeMode: AudioRouteMode,
        onDuckChanged: ((Boolean) -> Unit)? = null
    ) {
        scope.launch {
            isPlayingIncoming = true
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
                isPlayingIncoming = false
                intercomAudioManager.releaseRoute()
                onDuckChanged?.invoke(false)
            }
        }
    }
}
