package com.example.voice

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
import android.util.Log
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "RobotVoiceEngine"

class RobotVoiceEngine(private val context: Context) {
  private val mainHandler = Handler(Looper.getMainLooper())

  private var tts: TextToSpeech? = null
  private var ttsReady = false
  private var speechRecognizer: SpeechRecognizer? = null

  private var onFinalSpeechResult: ((String) -> Unit)? = null
  private var onSpeechFailure: ((Int, String) -> Unit)? = null
  private var onTtsCompleted: (() -> Unit)? = null

  private val _isListening = MutableStateFlow(false)
  val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

  private val _isSpeaking = MutableStateFlow(false)
  val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

  private val _partialTranscript = MutableStateFlow("")
  val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

  private val _voiceAmplitude = MutableStateFlow(0f)
  val voiceAmplitude: StateFlow<Float> = _voiceAmplitude.asStateFlow()

  private val _speechRecognitionAvailable =
    MutableStateFlow(SpeechRecognizer.isRecognitionAvailable(context))
  val speechRecognitionAvailable: StateFlow<Boolean> = _speechRecognitionAvailable.asStateFlow()

  private val _ttsAvailable = MutableStateFlow(false)
  val ttsAvailable: StateFlow<Boolean> = _ttsAvailable.asStateFlow()

  init {
    initTextToSpeech()
  }

  private fun initTextToSpeech() {
    tts =
      TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
          val engine = tts ?: return@TextToSpeech
          val usResult = engine.setLanguage(Locale.US)
          if (
            usResult == TextToSpeech.LANG_MISSING_DATA ||
              usResult == TextToSpeech.LANG_NOT_SUPPORTED
          ) {
            engine.setLanguage(Locale.ENGLISH)
          }
          engine.setPitch(1.03f)
          engine.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
              override fun onStart(utteranceId: String?) {
                _isSpeaking.value = true
              }

              override fun onDone(utteranceId: String?) {
                _isSpeaking.value = false
                mainHandler.post {
                  val callback = onTtsCompleted
                  onTtsCompleted = null
                  callback?.invoke()
                }
              }

              @Deprecated("Deprecated in Java")
              override fun onError(utteranceId: String?) {
                _isSpeaking.value = false
                mainHandler.post { onTtsCompleted = null }
              }

              override fun onError(utteranceId: String?, errorCode: Int) {
                _isSpeaking.value = false
                mainHandler.post { onTtsCompleted = null }
              }
            }
          )
          ttsReady = true
          _ttsAvailable.value = true
        } else {
          Log.w(TAG, "TextToSpeech initialization failed with status=$status")
          ttsReady = false
          _ttsAvailable.value = false
        }
      }
  }

  fun speak(text: String, speechRate: Float = 0.96f, onDone: (() -> Unit)? = null) {
    mainHandler.post {
      stopListeningInternal()
      val cleanText = text.trim()
      if (cleanText.isEmpty()) {
        onDone?.invoke()
        return@post
      }
      val engine = tts
      if (!ttsReady || engine == null) {
        _isSpeaking.value = false
        onDone?.invoke()
        return@post
      }
      onTtsCompleted = onDone
      engine.setSpeechRate(speechRate)
      val utteranceId = UUID.randomUUID().toString()
      val result = engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
      if (result == TextToSpeech.ERROR) {
        _isSpeaking.value = false
        onTtsCompleted = null
        onDone?.invoke()
      }
    }
  }

  fun stopSpeaking() {
    mainHandler.post {
      onTtsCompleted = null
      tts?.stop()
      _isSpeaking.value = false
    }
  }

  fun startListening(
    languageTag: String = "en-IN",
    onResult: (String) -> Unit,
    onError: (Int, String) -> Unit,
  ) {
    mainHandler.post {
      stopSpeakingInternal()
      if (!SpeechRecognizer.isRecognitionAvailable(context)) {
        _speechRecognitionAvailable.value = false
        onError(-1, "Voice recognition is not available on this device. You can type below!")
        return@post
      }
      _speechRecognitionAvailable.value = true

      onFinalSpeechResult = onResult
      onSpeechFailure = onError
      _partialTranscript.value = ""
      _voiceAmplitude.value = 0.1f

      ensureRecognizerCreated()

      val intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
          putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
          )
          putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
          putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
          putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
          putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
          putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
        }

      try {
        _isListening.value = true
        speechRecognizer?.startListening(intent)
      } catch (e: Exception) {
        Log.e(TAG, "Failed to start listening", e)
        _isListening.value = false
        _voiceAmplitude.value = 0f
        onError(-2, "Could not start microphone. Please try again.")
      }
    }
  }

  fun stopListening() {
    mainHandler.post { stopListeningInternal() }
  }

  private fun stopSpeakingInternal() {
    onTtsCompleted = null
    tts?.stop()
    _isSpeaking.value = false
  }

  private fun stopListeningInternal() {
    if (_isListening.value) {
      try {
        speechRecognizer?.stopListening()
      } catch (e: Exception) {
        Log.w(TAG, "stopListening ignored", e)
      }
    }
    _isListening.value = false
    _voiceAmplitude.value = 0f
  }

  private fun ensureRecognizerCreated() {
    if (speechRecognizer != null) return
    val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
    recognizer.setRecognitionListener(
      object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
          _isListening.value = true
        }

        override fun onBeginningOfSpeech() {
          _voiceAmplitude.value = 0.35f
        }

        override fun onRmsChanged(rmsdB: Float) {
          // Typical SpeechRecognizer RMS range is roughly -2 dB to 10 dB.
          val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f)
          _voiceAmplitude.value = normalized
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
          _voiceAmplitude.value = 0f
        }

        override fun onError(error: Int) {
          _isListening.value = false
          _voiceAmplitude.value = 0f
          val message =
            when (error) {
              SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error. Please check your mic."
              SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                "Microphone permission is required for voice chat."
              SpeechRecognizer.ERROR_NETWORK,
              SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                "Voice recognition network issue. Please try again or type."
              SpeechRecognizer.ERROR_NO_MATCH -> "I didn't catch that. Tap the mic and speak clearly!"
              SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard. Tap the mic when ready."
              SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                "Voice recognizer is busy. Wait a moment and tap again."
              else -> "Could not recognize speech (code $error). Try again."
            }
          val cb = onSpeechFailure
          onSpeechFailure = null
          onFinalSpeechResult = null
          cb?.invoke(error, message)
        }

        override fun onResults(results: Bundle?) {
          _isListening.value = false
          _voiceAmplitude.value = 0f
          val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
          val spoken = matches?.firstOrNull()?.trim().orEmpty()
          _partialTranscript.value = ""
          if (spoken.isNotEmpty()) {
            val cb = onFinalSpeechResult
            onFinalSpeechResult = null
            onSpeechFailure = null
            cb?.invoke(spoken)
          } else {
            val cb = onSpeechFailure
            onFinalSpeechResult = null
            onSpeechFailure = null
            cb?.invoke(SpeechRecognizer.ERROR_NO_MATCH, "I didn't catch that. Please try again.")
          }
        }

        override fun onPartialResults(partialResults: Bundle?) {
          val partial =
            partialResults
              ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
              ?.firstOrNull()
              ?.trim()
              .orEmpty()
          if (partial.isNotEmpty()) {
            _partialTranscript.value = partial
          }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
      }
    )
    speechRecognizer = recognizer
  }

  fun release() {
    mainHandler.post {
      onTtsCompleted = null
      onFinalSpeechResult = null
      onSpeechFailure = null
      tts?.stop()
      tts?.shutdown()
      tts = null
      speechRecognizer?.destroy()
      speechRecognizer = null
    }
  }
}
