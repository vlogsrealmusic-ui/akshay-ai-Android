package com.akshayai.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

enum class VoiceGender(val apiValue: String) {
    FEMALE("female"),
    MALE("male")
}

/**
 * Push-to-Talk Hindi speech recognizer & Hindi Text-to-Speech controller
 * with Female and Male Hindi voice selection.
 * Security guarantee: Microphone is ONLY activated when the user taps Start Listening,
 * and stops immediately upon end-of-speech or Cancel. Never runs in background.
 */
class HindiSpeechController(
    private val context: Context,
    private val onTranscript: (String) -> Unit,
    private val onRmsChanged: (Float) -> Unit,
    private val onListeningStateChanged: (Boolean) -> Unit,
    private val onError: (String) -> Unit
) : TextToSpeech.OnInitListener {

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var activeGender: VoiceGender = VoiceGender.FEMALE

    init {
        tts = TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val hindiLocale = Locale.forLanguageTag("hi-IN")
            val result = tts?.setLanguage(hindiLocale)
            ttsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                result != TextToSpeech.LANG_NOT_SUPPORTED
            tts?.setSpeechRate(1.0f)
            applyGenderVoice(activeGender)
        }
    }

    fun setVoiceGender(gender: VoiceGender) {
        activeGender = gender
        if (ttsReady) {
            applyGenderVoice(gender)
        }
    }

    private fun applyGenderVoice(gender: VoiceGender) {
        val engine = tts ?: return
        val hindiVoices = engine.voices
            ?.filter { it.locale.language.equals("hi", ignoreCase = true) }
            .orEmpty()

        val femaleHints = listOf("female", "hin-x-hie", "hin-x-hia", "lekha", "swara", "kalpana", "heera")
        val maleHints = listOf("male", "hin-x-hid", "hin-x-hic", "hemant", "madhur", "prabhat")

        val preferred = if (gender == VoiceGender.FEMALE) {
            hindiVoices.firstOrNull { v -> femaleHints.any { h -> v.name.lowercase().contains(h) } }
        } else {
            hindiVoices.firstOrNull { v -> maleHints.any { h -> v.name.lowercase().contains(h) } }
        }

        if (preferred != null) {
            engine.voice = preferred
            engine.setPitch(1.0f)
        } else {
            // Pitch calibration when device TTS engine has a single default hi-IN voice
            engine.setPitch(if (gender == VoiceGender.FEMALE) 1.14f else 0.90f)
        }
    }

    fun speakHindi(text: String) {
        if (ttsReady && text.isNotBlank()) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "akshay_reply_${System.currentTimeMillis()}")
        }
    }

    fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("इस डिवाइस पर हिंदी स्पीच रिकग्निशन उपलब्ध नहीं है। कृपया टेक्स्ट मोड का उपयोग करें।")
            return
        }

        stopListening()

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    onListeningStateChanged(true)
                }

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    onRmsChanged(normalized)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    onListeningStateChanged(false)
                }

                override fun onError(error: Int) {
                    onListeningStateChanged(false)
                    onRmsChanged(0f)
                    if (error != SpeechRecognizer.ERROR_CLIENT) {
                        onError("आवाज़ स्पष्ट नहीं मिली, कृपया दोबारा बोलें या टेक्स्ट मोड में लिखें।")
                    }
                }

                override fun onResults(results: Bundle?) {
                    onListeningStateChanged(false)
                    onRmsChanged(0f)
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    if (best.isNotEmpty()) {
                        onTranscript(best)
                    } else {
                        onError("कोई हिंदी शब्द पहचाना नहीं जा सका।")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        speechRecognizer?.startListening(intent)
    }

    fun stopListening() {
        speechRecognizer?.stopListening()
        speechRecognizer?.destroy()
        speechRecognizer = null
        onListeningStateChanged(false)
        onRmsChanged(0f)
    }

    fun release() {
        stopListening()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
