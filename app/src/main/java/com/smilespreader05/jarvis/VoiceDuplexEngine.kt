package com.smilespreader05.jarvis

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.*

class VoiceDuplexEngine(
    private val ctx: Context,
    private val vault: VaultManager,
    private val onCommandReady: (String) -> Unit
) {
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    var isMuted = false
    var isListening = false
        private set

    init {
        tts = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("en", "IN")
                tts?.setSpeechRate(1.08f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onError(id: String?) { resumeLoopIfNeeded() }
                    override fun onDone(id: String?) { resumeLoopIfNeeded() }
                })
            }
        }
    }

    private fun resumeLoopIfNeeded() {
        if (vault.liveDuplexEnabled || vault.wakeWordEnabled) {
            mainHandler.postDelayed({ startListening(wakeOnly = !vault.liveDuplexEnabled && vault.wakeWordEnabled) }, 350)
        }
    }

    fun speak(text: String) {
        if (isMuted) { resumeLoopIfNeeded(); return }
        val clean = text.replace("*", "").replace("#", "").replace("`", "").take(450)
        val hasHindi = clean.any { it in 'ऀ'..'ॿ' }
        tts?.language = if (hasHindi) Locale("hi", "IN") else Locale("en", "IN")
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "JARVIS_UTT")
    }

    fun startListening(wakeOnly: Boolean = false) {
        mainHandler.post {
            try {
                if (recognizer == null && SpeechRecognizer.isRecognitionAvailable(ctx)) {
                    recognizer = SpeechRecognizer.createSpeechRecognizer(ctx)
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                }
                recognizer?.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(p: Bundle?) { isListening = true }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(v: Float) {}
                    override fun onBufferReceived(b: ByteArray?) {}
                    override fun onEndOfSpeech() { isListening = false }
                    override fun onError(err: Int) {
                        isListening = false
                        if (vault.liveDuplexEnabled || vault.wakeWordEnabled) {
                            mainHandler.postDelayed({ startListening(wakeOnly) }, 700)
                        }
                    }
                    override fun onResults(res: Bundle?) {
                        isListening = false
                        val said = res?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
                        if (wakeOnly) {
                            if (said.lowercase().contains("jarvis")) {
                                val cmd = said.lowercase().substringAfter("jarvis").trim()
                                if (cmd.isNotEmpty()) onCommandReady(cmd)
                                else { speak("Yes Boss?"); startListening(wakeOnly = false) }
                            } else if (vault.wakeWordEnabled) startListening(wakeOnly = true)
                        } else {
                            onCommandReady(said)
                        }
                    }
                    override fun onPartialResults(p: Bundle?) {}
                    override fun onEvent(t: Int, b: Bundle?) {}
                })
                recognizer?.startListening(intent)
            } catch (_: Exception) {}
        }
    }

    fun shutdown() {
        mainHandler.removeCallbacksAndMessages(null)
        try { recognizer?.stopListening(); recognizer?.destroy() } catch (_: Exception) {}
        try { JarvisNeuralVoice.stop(); tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
    }
}
