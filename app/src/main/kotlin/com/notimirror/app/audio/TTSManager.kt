package com.notimirror.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.notimirror.app.model.AudioRouteMode
import java.util.Locale

class TTSManager(
    context: Context,
    private val intercomAudioManager: IntercomAudioManager? = null
) : TextToSpeech.OnInitListener {

    companion object {
        private const val TAG = "TTSManager"
    }

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var isInitialized = false
    var routeMode: AudioRouteMode = AudioRouteMode.AUTO_A2DP

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale.getDefault())
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale.US)
            }
            tts?.setSpeechRate(1.05f)
            tts?.setPitch(1.0f)

            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    intercomAudioManager?.releaseRoute()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    intercomAudioManager?.releaseRoute()
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    intercomAudioManager?.releaseRoute()
                }
            })

            isInitialized = true
            Log.d(TAG, "TTS initialized successfully")
        } else {
            Log.e(TAG, "TTS initialization failed with code: $status")
        }
    }

    fun speak(text: String, isUrgent: Boolean = false) {
        if (!isInitialized || tts == null) return

        intercomAudioManager?.acquireRoute(routeMode)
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
        tts?.setAudioAttributes(attrs)

        val queueMode = if (isUrgent) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val params = Bundle()
        tts?.speak(text, queueMode, params, "notimirror_utterance_${System.currentTimeMillis()}")
    }

    fun speakAlert(appName: String, title: String, text: String, isCall: Boolean) {
        if (isCall) {
            speak("Incoming call from $title", isUrgent = true)
        } else {
            val preview = if (text.length > 80) text.take(80) + "..." else text
            speak("$appName from $title. $preview", isUrgent = false)
        }
    }

    fun speakGroupBeacon(senderName: String, spokenText: String) {
        val phrase = if (spokenText.startsWith("dropped ") || spokenText.startsWith("rejoined ") || spokenText.startsWith("Lost ")) {
            "$senderName $spokenText"
        } else {
            "$senderName says: $spokenText"
        }
        speak(phrase, isUrgent = true)
    }

    fun stop() {
        tts?.stop()
        intercomAudioManager?.releaseRoute()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
        intercomAudioManager?.releaseRoute()
    }
}
