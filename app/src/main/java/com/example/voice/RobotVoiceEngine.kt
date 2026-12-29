package com.example.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.ai.SynthesizedAudio
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.pow
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "RobotVoiceEngine"
private const val RECORD_SAMPLE_RATE = 16_000
private const val MAX_RECORD_MS = 14_000L
private const val INITIAL_SILENCE_TIMEOUT_MS = 7_500L
private const val END_OF_SPEECH_SILENCE_MS = 850L

sealed interface VoiceCaptureResult {
  data class AudioWav(val wavBytes: ByteArray) : VoiceCaptureResult

  data class RecognizedText(val text: String) : VoiceCaptureResult
}

class RobotVoiceEngine(private val context: Context) {
  private val mainHandler = Handler(Looper.getMainLooper())
  private val audioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private data class PendingTtsRequest(
    val text: String,
    val speechRate: Float,
    val preferFemaleVoice: Boolean,
    val onDone: (() -> Unit)?,
  )

  @Volatile private var tts: TextToSpeech? = null
  @Volatile private var ttsReady = false
  @Volatile private var ttsInitFailed = false
  @Volatile private var pendingTtsRequest: PendingTtsRequest? = null
  @Volatile private var speechRecognizer: SpeechRecognizer? = null
  @Volatile private var activePlaybackJob: Job? = null
  @Volatile private var activeRecordingJob: Job? = null
  @Volatile private var forceFinishRecording = false
  @Volatile private var cancelRecordingDiscard = false
  @Volatile private var activeAudioTrack: AudioTrack? = null
  @Volatile private var activeMediaPlayer: MediaPlayer? = null
  private var ttsPulseJob: Job? = null

  private var onFinalSpeechResult: ((String) -> Unit)? = null
  private var onSpeechFailure: ((Int, String) -> Unit)? = null
  private var onPlaybackCompleted: (() -> Unit)? = null

  private val _isListening = MutableStateFlow(false)
  val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

  private val _isSpeaking = MutableStateFlow(false)
  val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

  private val _partialTranscript = MutableStateFlow("")
  val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

  private val _voiceAmplitude = MutableStateFlow(0f)
  val voiceAmplitude: StateFlow<Float> = _voiceAmplitude.asStateFlow()

  private val _speechRecognitionAvailable = MutableStateFlow(true)
  val speechRecognitionAvailable: StateFlow<Boolean> = _speechRecognitionAvailable.asStateFlow()

  init {
    initFallbackTts()
  }

  private fun buildSpeechAudioAttributes(): AudioAttributes {
    val usage =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        AudioAttributes.USAGE_ASSISTANT
      } else {
        AudioAttributes.USAGE_MEDIA
      }
    return AudioAttributes.Builder()
      .setUsage(usage)
      .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
      .build()
  }

  private var currentFallbackUtteranceText: String = ""
  @Volatile private var activeTtsWordOpenness: Float = 0f

  private fun initFallbackTts() {
    ttsInitFailed = false
    try {
      tts =
        TextToSpeech(context.applicationContext) { status ->
          mainHandler.post {
            if (status == TextToSpeech.SUCCESS) {
              val engine = tts ?: return@post
              val usResult = engine.setLanguage(Locale.US)
              if (
                usResult == TextToSpeech.LANG_MISSING_DATA ||
                  usResult == TextToSpeech.LANG_NOT_SUPPORTED
              ) {
                engine.setLanguage(Locale.ENGLISH)
              }
              selectBestEnglishVoice(engine)
              engine.setPitch(1.0f)
              engine.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                  override fun onStart(utteranceId: String?) {
                    _isSpeaking.value = true
                    startTtsLipSyncPulse(currentFallbackUtteranceText)
                  }

                  override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                    val text = currentFallbackUtteranceText
                    if (start in 0 until text.length && end > start) {
                      val word =
                        text.substring(start, end.coerceAtMost(text.length)).lowercase(Locale.US)
                      val vowels = word.count { it in "aeiouy" }
                      val openness =
                        if (word.all { !it.isLetterOrDigit() }) 0.08f
                        else (0.38f + (vowels.toFloat() / word.length.coerceAtLeast(1)) * 0.62f)
                          .coerceIn(0.32f, 0.96f)
                      activeTtsWordOpenness = openness
                    }
                  }

                  override fun onDone(utteranceId: String?) {
                    stopTtsLipSyncPulse()
                    activeTtsWordOpenness = 0f
                    _isSpeaking.value = false
                    _voiceAmplitude.value = 0f
                    mainHandler.post {
                      val cb = onPlaybackCompleted
                      onPlaybackCompleted = null
                      cb?.invoke()
                    }
                  }

                  @Deprecated("Deprecated in Java")
                  override fun onError(utteranceId: String?) {
                    stopTtsLipSyncPulse()
                    activeTtsWordOpenness = 0f
                    _isSpeaking.value = false
                    _voiceAmplitude.value = 0f
                    mainHandler.post {
                      val cb = onPlaybackCompleted
                      onPlaybackCompleted = null
                      cb?.invoke()
                    }
                  }

                  override fun onError(utteranceId: String?, errorCode: Int) {
                    stopTtsLipSyncPulse()
                    activeTtsWordOpenness = 0f
                    _isSpeaking.value = false
                    _voiceAmplitude.value = 0f
                    mainHandler.post {
                      val cb = onPlaybackCompleted
                      onPlaybackCompleted = null
                      cb?.invoke()
                    }
                  }
                }
              )
              ttsReady = true
              ttsInitFailed = false
              val pending = pendingTtsRequest
              pendingTtsRequest = null
              if (pending != null) {
                speakFallbackTts(
                  text = pending.text,
                  speechRate = pending.speechRate,
                  preferFemaleVoice = pending.preferFemaleVoice,
                  onDone = pending.onDone,
                )
              }
            } else {
              Log.w(TAG, "Device TTS init status=$status")
              ttsReady = false
              ttsInitFailed = true
              val pending = pendingTtsRequest
              pendingTtsRequest = null
              if (pending != null) {
                _isSpeaking.value = false
                pending.onDone?.invoke()
              }
            }
          }
        }
    } catch (e: Exception) {
      Log.w(TAG, "Failed creating TextToSpeech instance", e)
      ttsReady = false
      ttsInitFailed = true
    }
  }

  private fun selectBestEnglishVoice(engine: TextToSpeech, preferFemale: Boolean = true) {
    try {
      val voices = engine.voices ?: return
      val preferred =
        voices
          .filter { v ->
            v.locale?.language == Locale.ENGLISH.language &&
              v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
          }
          .maxByOrNull { v ->
            var score = 0
            if (v.quality >= Voice.QUALITY_VERY_HIGH) score += 40
            else if (v.quality >= Voice.QUALITY_HIGH) score += 25
            if (!v.isNetworkConnectionRequired) score += 15
            if (v.locale == Locale.US || v.locale.country == "IN") score += 10
            val nameLower = v.name.lowercase(Locale.ROOT)
            if ("neural" in nameLower || "natural" in nameLower) {
              score += 20
            }
            val looksFemale =
              "female" in nameLower ||
                "-sfg" in nameLower ||
                "-tpf" in nameLower ||
                "-x-iob" in nameLower ||
                "-x-sfc" in nameLower
            val looksMale =
              ("male" in nameLower && "female" !in nameLower) ||
                "-smg" in nameLower ||
                "-tpm" in nameLower ||
                "-x-iom" in nameLower ||
                "-x-iol" in nameLower
            if (preferFemale && looksFemale) score += 35
            if (!preferFemale && looksMale) score += 35
            score
          }
      if (preferred != null) {
        engine.voice = preferred
      }
    } catch (e: Exception) {
      Log.w(TAG, "Could not select preferred fallback TTS voice", e)
    }
  }

  fun playAiAudio(
    audio: SynthesizedAudio,
    speechRate: Float = 1.0f,
    onDone: (() -> Unit)? = null,
    onAudioPlaybackFailed: (() -> Unit)? = null,
  ) {
    mainHandler.post {
      stopListeningInternal(discard = true)
      stopSpeakingInternal()
      onPlaybackCompleted = onDone
      _isSpeaking.value = true

      activePlaybackJob =
        audioScope.launch {
          try {
            val mime = audio.mimeType.lowercase(Locale.US)
            if (mime.contains("pcm") || mime.contains("l16") || mime.contains("wav")) {
              playPcmOrWav(audio.bytes, mime, speechRate)
            } else {
              playCompressedAudio(audio.bytes, mime, speechRate)
            }
            if (isActive) {
              _isSpeaking.value = false
              _voiceAmplitude.value = 0f
              withContext(Dispatchers.Main) {
                val cb = onPlaybackCompleted
                onPlaybackCompleted = null
                cb?.invoke()
              }
            }
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            Log.e(TAG, "Failed playing AI audio", e)
            _isSpeaking.value = false
            _voiceAmplitude.value = 0f
            withContext(Dispatchers.Main) {
              val cb = onPlaybackCompleted
              onPlaybackCompleted = null
              if (onAudioPlaybackFailed != null) {
                onAudioPlaybackFailed()
              } else {
                cb?.invoke()
              }
            }
          }
        }
    }
  }

  private data class WavInfo(val sampleRate: Int, val dataOffset: Int, val dataLength: Int)

  private fun parseWavHeader(bytes: ByteArray, defaultSampleRate: Int): WavInfo {
    if (
      bytes.size < 44 ||
        bytes[0] != 'R'.code.toByte() ||
        bytes[1] != 'I'.code.toByte() ||
        bytes[2] != 'F'.code.toByte() ||
        bytes[3] != 'F'.code.toByte()
    ) {
      return WavInfo(defaultSampleRate, 0, bytes.size)
    }

    var sampleRate =
      ((bytes[24].toInt() and 0xFF)) or
        ((bytes[25].toInt() and 0xFF) shl 8) or
        ((bytes[26].toInt() and 0xFF) shl 16) or
        ((bytes[27].toInt() and 0xFF) shl 24)
    if (sampleRate !in 8000..48000) sampleRate = defaultSampleRate

    var offset = 12
    while (offset + 8 <= bytes.size) {
      val chunkId = String(bytes, offset, 4, Charsets.US_ASCII)
      val chunkSize =
        ((bytes[offset + 4].toInt() and 0xFF)) or
          ((bytes[offset + 5].toInt() and 0xFF) shl 8) or
          ((bytes[offset + 6].toInt() and 0xFF) shl 16) or
          ((bytes[offset + 7].toInt() and 0xFF) shl 24)
      if (chunkId == "data") {
        val dataStart = offset + 8
        val available = (bytes.size - dataStart).coerceAtLeast(0)
        val len = if (chunkSize > 0) minOf(chunkSize, available) else available
        return WavInfo(sampleRate, dataStart, len)
      }
      if (chunkSize < 0) break
      offset += 8 + chunkSize + (chunkSize and 1)
    }
    return WavInfo(sampleRate, 44, (bytes.size - 44).coerceAtLeast(0))
  }

  private suspend fun playPcmOrWav(
    rawBytes: ByteArray,
    mimeType: String,
    speechRate: Float,
  ) {
    val parsedRate = parseSampleRate(mimeType) ?: 24_000
    val wav = parseWavHeader(rawBytes, parsedRate)
    val sampleRate = wav.sampleRate
    val endOffset = (wav.dataOffset + wav.dataLength).coerceAtMost(rawBytes.size)
    if (endOffset - wav.dataOffset <= 1) return

    val minBuffer =
      AudioTrack.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      )
    if (minBuffer <= 0) {
      throw IllegalStateException("AudioTrack invalid minBuffer=$minBuffer for rate=$sampleRate")
    }
    val bufferSize = maxOf(minBuffer, 4096)

    val track =
      AudioTrack.Builder()
        .setAudioAttributes(buildSpeechAudioAttributes())
        .setAudioFormat(
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        )
        .setBufferSizeInBytes(bufferSize)
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()

    if (track.state != AudioTrack.STATE_INITIALIZED) {
      try {
        track.release()
      } catch (_: Exception) {}
      throw IllegalStateException("AudioTrack failed to initialize for sampleRate=$sampleRate")
    }

    val clampedSpeed = speechRate.coerceIn(0.78f, 1.25f)
    if (kotlin.math.abs(clampedSpeed - 1.0f) > 0.02f) {
      try {
        track.playbackParams = PlaybackParams().setSpeed(clampedSpeed).setPitch(1.0f)
      } catch (e: Exception) {
        Log.w(TAG, "PlaybackParams speed unsupported, using 1.0x", e)
      }
    }

    val framesPerWindow = (sampleRate / 50).coerceAtLeast(160) // 20ms lip-sync resolution
    val envelope = buildSpeechEnvelope(rawBytes, wav.dataOffset, endOffset, framesPerWindow)

    activeAudioTrack = track
    var lipSyncJob: Job? = null
    try {
      track.play()
      lipSyncJob =
        audioScope.launch {
          var smoothed = 0f
          while (isActive && activePlaybackJob?.isCancelled != true) {
            val playedFrames =
              try {
                track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
              } catch (_: Exception) {
                break
              }
            val windowIdx = (playedFrames / framesPerWindow).toInt()
            val target =
              if (envelope.isNotEmpty() && windowIdx in envelope.indices) {
                envelope[windowIdx]
              } else {
                0f
              }
            smoothed = smoothed * 0.34f + target * 0.66f
            _voiceAmplitude.value = if (smoothed < 0.03f) 0f else smoothed
            delay(18)
          }
        }

      val chunkSize = 2048
      var index = wav.dataOffset
      var totalFramesWritten = 0L
      while (index < endOffset && currentCoroutineContext().isActive) {
        if (activePlaybackJob?.isCancelled == true) break
        val end = minOf(index + chunkSize, endOffset)
        val len = end - index
        if (len <= 1) break
        val alignedLen = len and 1.inv()
        if (alignedLen > 0) {
          val written = track.write(rawBytes, index, alignedLen)
          if (written > 0) {
            totalFramesWritten += written / 2L
            index += written
          } else {
            break
          }
        } else {
          break
        }
      }

      var drainWaitMs = 0L
      while (
        currentCoroutineContext().isActive &&
          activePlaybackJob?.isCancelled != true &&
          (track.playbackHeadPosition.toLong() and 0xFFFFFFFFL) < totalFramesWritten &&
          drainWaitMs < 2400L
      ) {
        delay(24)
        drainWaitMs += 24
      }
    } finally {
      try {
        lipSyncJob?.cancelAndJoin()
      } catch (_: Exception) {
        lipSyncJob?.cancel()
      }
      try {
        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
          track.stop()
        }
      } catch (_: Exception) {}
      try {
        track.release()
      } catch (_: Exception) {}
      if (activeAudioTrack === track) activeAudioTrack = null
      _voiceAmplitude.value = 0f
    }
  }

  private fun buildSpeechEnvelope(
    rawBytes: ByteArray,
    startOffset: Int,
    endOffset: Int,
    framesPerWindow: Int,
  ): FloatArray {
    val bytesPerWindow = (framesPerWindow * 2).coerceAtLeast(2)
    val totalBytes = (endOffset - startOffset).coerceAtLeast(0)
    val windowCount = (totalBytes + bytesPerWindow - 1) / bytesPerWindow
    if (windowCount <= 0) return FloatArray(0)

    val rawRms = FloatArray(windowCount)
    var maxRms = 0.02f
    for (w in 0 until windowCount) {
      val off = startOffset + w * bytesPerWindow
      val len = minOf(bytesPerWindow, endOffset - off) and 1.inv()
      val rms = if (len > 0) computeNormalizedRms(rawBytes, off, len) else 0f
      rawRms[w] = rms
      if (rms > maxRms) maxRms = rms
    }

    // Use 92% of peak so loud spikes don't crush everyday conversational syllables
    val normDivisor = (maxRms * 0.88f).coerceAtLeast(0.03f)
    return FloatArray(windowCount) { idx ->
      val n = (rawRms[idx] / normDivisor).coerceIn(0f, 1f)
      if (n < 0.08f) 0f else n.pow(0.72f).coerceIn(0.12f, 1f)
    }
  }

  private suspend fun playCompressedAudio(
    bytes: ByteArray,
    mimeType: String,
    speechRate: Float,
  ) {
    val ext =
      when {
        mimeType.contains("mp3") || mimeType.contains("mpeg") -> "mp3"
        mimeType.contains("ogg") -> "ogg"
        else -> "m4a"
      }
    val tempFile = File.createTempFile("nova_speech_", ".$ext", context.cacheDir)
    tempFile.writeBytes(bytes)
    startTtsLipSyncPulse()
    val player = MediaPlayer()
    activeMediaPlayer = player
    try {
      player.setAudioAttributes(buildSpeechAudioAttributes())
      player.setDataSource(tempFile.absolutePath)
      player.prepare()
      val clampedSpeed = speechRate.coerceIn(0.78f, 1.25f)
      if (kotlin.math.abs(clampedSpeed - 1.0f) > 0.02f) {
        try {
          player.playbackParams = PlaybackParams().setSpeed(clampedSpeed).setPitch(1.0f)
        } catch (e: Exception) {
          Log.w(TAG, "MediaPlayer playbackParams unsupported", e)
        }
      }
      player.start()
      while (currentCoroutineContext().isActive && activePlaybackJob?.isCancelled != true) {
        val stillPlaying =
          try {
            player.isPlaying
          } catch (_: Exception) {
            false
          }
        if (!stillPlaying) break
        delay(50)
      }
    } finally {
      stopTtsLipSyncPulse()
      try {
        if (player.isPlaying) player.stop()
      } catch (_: Exception) {}
      try {
        player.release()
      } catch (_: Exception) {}
      if (activeMediaPlayer === player) activeMediaPlayer = null
      tempFile.delete()
      _voiceAmplitude.value = 0f
    }
  }

  private fun parseSampleRate(mimeType: String): Int? {
    val match = Regex("rate=(\\d+)").find(mimeType) ?: return null
    return match.groupValues.getOrNull(1)?.toIntOrNull()
  }

  private fun computeNormalizedRms(data: ByteArray, offset: Int, length: Int): Float {
    var sumSquares = 0.0
    var samples = 0
    var i = offset
    while (i + 1 < offset + length) {
      val low = data[i].toInt() and 0xFF
      val high = data[i + 1].toInt()
      val sample = ((high shl 8) or low).toShort().toDouble() / 32768.0
      sumSquares += sample * sample
      samples++
      i += 2
    }
    if (samples == 0) return 0f
    return sqrt(sumSquares / samples).toFloat()
  }

  private fun computePcm16Rms(data: ByteArray, offset: Int, length: Int): Float {
    val norm = computeNormalizedRms(data, offset, length)
    return (norm * 4.4f).coerceIn(0.08f, 1f)
  }

  fun speakFallbackTts(
    text: String,
    speechRate: Float = 0.98f,
    preferFemaleVoice: Boolean = true,
    onDone: (() -> Unit)? = null,
  ) {
    mainHandler.post {
      stopListeningInternal(discard = true)
      stopSpeakingInternal()
      val cleanText = text.trim()
      if (cleanText.isEmpty()) {
        onDone?.invoke()
        return@post
      }
      if (tts == null && !ttsInitFailed) {
        initFallbackTts()
      }
      val engine = tts
      if (!ttsReady || engine == null) {
        if (!ttsInitFailed) {
          pendingTtsRequest = PendingTtsRequest(cleanText, speechRate, preferFemaleVoice, onDone)
          _isSpeaking.value = true
        } else {
          _isSpeaking.value = false
          onDone?.invoke()
        }
        return@post
      }
      pendingTtsRequest = null
      selectBestEnglishVoice(engine, preferFemale = preferFemaleVoice)
      engine.setPitch(if (preferFemaleVoice) 1.04f else 0.92f)
      currentFallbackUtteranceText = cleanText
      activeTtsWordOpenness = 0.45f
      onPlaybackCompleted = onDone
      _isSpeaking.value = true
      engine.setSpeechRate(speechRate)
      val utteranceId = UUID.randomUUID().toString()
      val result = engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
      if (result == TextToSpeech.ERROR) {
        _isSpeaking.value = false
        onPlaybackCompleted = null
        onDone?.invoke()
      }
    }
  }

  private fun startTtsLipSyncPulse(text: String = "") {
    ttsPulseJob?.cancel()
    ttsPulseJob =
      audioScope.launch {
        val syllableBeats = floatArrayOf(0.82f, 0.36f, 0.92f, 0.24f, 0.74f, 0.48f, 0.88f, 0.14f)
        var idx = 0
        var smoothed = 0.35f
        while (isActive) {
          val wordSignal = activeTtsWordOpenness
          val beat = syllableBeats[idx % syllableBeats.size]
          val target =
            if (wordSignal > 0.05f) {
              (wordSignal * (0.65f + 0.35f * beat)).coerceIn(0.12f, 1f)
            } else if (text.isNotBlank()) {
              beat
            } else {
              0.45f
            }
          smoothed = smoothed * 0.35f + target * 0.65f
          _voiceAmplitude.value = smoothed
          idx++
          delay(55)
        }
      }
  }

  private fun stopTtsLipSyncPulse() {
    ttsPulseJob?.cancel()
    ttsPulseJob = null
  }

  fun stopSpeaking() {
    mainHandler.post { stopSpeakingInternal() }
  }

  /**
   * Captures real microphone audio using AudioRecord with smart silence detection,
   * automatically falling back to Android SpeechRecognizer if hardware capture is unavailable.
   */
  fun startVoiceCapture(
    languageTag: String = "en-IN",
    onResult: (VoiceCaptureResult) -> Unit,
    onError: (String) -> Unit,
  ) {
    mainHandler.post {
      stopSpeakingInternal()
      stopListeningInternal(discard = true)

      val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
          PackageManager.PERMISSION_GRANTED
      if (!granted) {
        onError("Microphone permission is required for voice chat.")
        return@post
      }

      forceFinishRecording = false
      cancelRecordingDiscard = false
      _isListening.value = true
      _partialTranscript.value = "Listening… speak in English or Hinglish"
      _voiceAmplitude.value = 0.12f

      activeRecordingJob =
        audioScope.launch {
          val recordStarted =
            captureMicWithVad(
              onCapturedWav = { wavBytes ->
                withContext(Dispatchers.Main) {
                  _isListening.value = false
                  _partialTranscript.value = ""
                  _voiceAmplitude.value = 0f
                  onResult(VoiceCaptureResult.AudioWav(wavBytes))
                }
              },
              onNoSpeechDetected = {
                withContext(Dispatchers.Main) {
                  _isListening.value = false
                  _partialTranscript.value = ""
                  _voiceAmplitude.value = 0f
                  onError("I didn't hear any voice. Speak closer to the mic or type below!")
                }
              },
            )

          if (!recordStarted && !cancelRecordingDiscard) {
            withContext(Dispatchers.Main) {
              startFallbackSpeechRecognizer(
                languageTag = languageTag,
                onResult = { spoken -> onResult(VoiceCaptureResult.RecognizedText(spoken)) },
                onError = { _, msg -> onError(msg) },
              )
            }
          }
        }
    }
  }

  /** Immediately finishes an active recording and sends captured audio if speech was captured. */
  fun finishListeningAndSend() {
    forceFinishRecording = true
  }

  fun stopListening() {
    mainHandler.post { stopListeningInternal(discard = true) }
  }

  private suspend fun captureMicWithVad(
    onCapturedWav: suspend (ByteArray) -> Unit,
    onNoSpeechDetected: suspend () -> Unit,
  ): Boolean {
    if (
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
        PackageManager.PERMISSION_GRANTED
    ) {
      return false
    }

    // Small pause lets speaker hardware settle so Nova never hears her own tail echo
    delay(110)
    if (cancelRecordingDiscard || !currentCoroutineContext().isActive) return true

    val minBuf =
      AudioRecord.getMinBufferSize(
        RECORD_SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      )
    if (minBuf <= 0) return false
    val bufferSize = maxOf(minBuf * 2, 4096)

    val sources =
      listOf(
        MediaRecorder.AudioSource.VOICE_RECOGNITION,
        MediaRecorder.AudioSource.MIC,
      )
    var recorder: AudioRecord? = null
    for (src in sources) {
      try {
        val candidate =
          AudioRecord(
            src,
            RECORD_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize,
          )
        if (candidate.state == AudioRecord.STATE_INITIALIZED) {
          recorder = candidate
          break
        } else {
          candidate.release()
        }
      } catch (e: Exception) {
        Log.w(TAG, "AudioRecord init failed for source=$src", e)
      }
    }
    if (recorder == null) return false

    val pcmBuffer = ByteArray(1024) // ~32ms frames at 16kHz 16-bit mono
    val output = ByteArrayOutputStream(RECORD_SAMPLE_RATE * 2 * 6)
    var ambientNoise = 0.008f
    var warmupFrames = 0
    var speechFrames = 0
    var peakRms = 0f
    var hasDetectedSpeech = false
    var silenceAfterSpeechMs = 0L
    var readErrorCount = 0
    val startMs = System.currentTimeMillis()
    var lastFrameMs = startMs

    try {
      recorder.startRecording()
      if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
        return false
      }
      while (currentCoroutineContext().isActive && !cancelRecordingDiscard) {
        val read = recorder.read(pcmBuffer, 0, pcmBuffer.size)
        val now = System.currentTimeMillis()
        val elapsed = now - startMs
        val delta = (now - lastFrameMs).coerceIn(1L, 120L)
        lastFrameMs = now

        if (read < 0) {
          readErrorCount++
          if (readErrorCount >= 3) {
            if (output.size() == 0) return false
            break
          }
          continue
        }
        readErrorCount = 0

        if (read > 1) {
          output.write(pcmBuffer, 0, read)
          val rms = computeNormalizedRms(pcmBuffer, 0, read)
          if (rms > peakRms) peakRms = rms

          // Smooth meter amplitude for expressive UI feedback
          _voiceAmplitude.value = (rms * 7.5f).coerceIn(0.10f, 1f)

          if (warmupFrames < 6) {
            ambientNoise = ((ambientNoise * warmupFrames) + rms) / (warmupFrames + 1)
            warmupFrames++
          } else {
            val speechThreshold = maxOf(ambientNoise.coerceIn(0.004f, 0.035f) * 2.15f, 0.018f)
            if (rms >= speechThreshold) {
              speechFrames++
              silenceAfterSpeechMs = 0L
              if (!hasDetectedSpeech && speechFrames >= 3) {
                hasDetectedSpeech = true
                _partialTranscript.value = "Hearing your voice… (tap Stop to send)"
              }
            } else if (hasDetectedSpeech) {
              silenceAfterSpeechMs += delta
            }
          }
        }

        if (forceFinishRecording) break
        if (elapsed >= MAX_RECORD_MS) break
        if (hasDetectedSpeech && silenceAfterSpeechMs >= END_OF_SPEECH_SILENCE_MS) break
        if (!hasDetectedSpeech && elapsed >= INITIAL_SILENCE_TIMEOUT_MS) break
      }
    } catch (e: Exception) {
      Log.e(TAG, "AudioRecord capture error", e)
      return false
    } finally {
      try {
        if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
          recorder.stop()
        }
      } catch (_: Exception) {}
      try {
        recorder.release()
      } catch (_: Exception) {}
    }

    if (cancelRecordingDiscard) return true

    val pcmBytes = output.toByteArray()
    val hasValidAudio =
      pcmBytes.size >= (RECORD_SAMPLE_RATE * 2 * 0.35).toInt() &&
        (hasDetectedSpeech || (forceFinishRecording && peakRms >= 0.012f))

    if (hasValidAudio) {
      onCapturedWav(wrapPcmAsWav(pcmBytes, RECORD_SAMPLE_RATE))
    } else {
      onNoSpeechDetected()
    }
    return true
  }

  private fun wrapPcmAsWav(pcmData: ByteArray, sampleRate: Int): ByteArray {
    val totalDataLen = pcmData.size + 36
    val byteRate = sampleRate * 2 // 16-bit mono
    val wav = ByteArray(44 + pcmData.size)

    wav[0] = 'R'.code.toByte()
    wav[1] = 'I'.code.toByte()
    wav[2] = 'F'.code.toByte()
    wav[3] = 'F'.code.toByte()
    wav[4] = (totalDataLen and 0xff).toByte()
    wav[5] = ((totalDataLen shr 8) and 0xff).toByte()
    wav[6] = ((totalDataLen shr 16) and 0xff).toByte()
    wav[7] = ((totalDataLen shr 24) and 0xff).toByte()
    wav[8] = 'W'.code.toByte()
    wav[9] = 'A'.code.toByte()
    wav[10] = 'V'.code.toByte()
    wav[11] = 'E'.code.toByte()
    wav[12] = 'f'.code.toByte()
    wav[13] = 'm'.code.toByte()
    wav[14] = 't'.code.toByte()
    wav[15] = ' '.code.toByte()
    wav[16] = 16
    wav[17] = 0
    wav[18] = 0
    wav[19] = 0
    wav[20] = 1 // PCM
    wav[21] = 0
    wav[22] = 1 // Mono
    wav[23] = 0
    wav[24] = (sampleRate and 0xff).toByte()
    wav[25] = ((sampleRate shr 8) and 0xff).toByte()
    wav[26] = ((sampleRate shr 16) and 0xff).toByte()
    wav[27] = ((sampleRate shr 24) and 0xff).toByte()
    wav[28] = (byteRate and 0xff).toByte()
    wav[29] = ((byteRate shr 8) and 0xff).toByte()
    wav[30] = ((byteRate shr 16) and 0xff).toByte()
    wav[31] = ((byteRate shr 24) and 0xff).toByte()
    wav[32] = 2 // block align
    wav[33] = 0
    wav[34] = 16 // bits per sample
    wav[35] = 0
    wav[36] = 'd'.code.toByte()
    wav[37] = 'a'.code.toByte()
    wav[38] = 't'.code.toByte()
    wav[39] = 'a'.code.toByte()
    wav[40] = (pcmData.size and 0xff).toByte()
    wav[41] = ((pcmData.size shr 8) and 0xff).toByte()
    wav[42] = ((pcmData.size shr 16) and 0xff).toByte()
    wav[43] = ((pcmData.size shr 24) and 0xff).toByte()
    System.arraycopy(pcmData, 0, wav, 44, pcmData.size)
    return wav
  }

  private fun startFallbackSpeechRecognizer(
    languageTag: String,
    onResult: (String) -> Unit,
    onError: (Int, String) -> Unit,
  ) {
    if (!SpeechRecognizer.isRecognitionAvailable(context)) {
      _isListening.value = false
      _speechRecognitionAvailable.value = false
      onError(-1, "Voice recognition is not available on this device. You can type below!")
      return
    }
    _speechRecognitionAvailable.value = true
    try {
      speechRecognizer?.cancel()
    } catch (_: Exception) {}

    onFinalSpeechResult = onResult
    onSpeechFailure = onError
    _partialTranscript.value = ""
    _voiceAmplitude.value = 0.14f

    if (!ensureRecognizerCreated()) {
      _isListening.value = false
      _speechRecognitionAvailable.value = false
      _voiceAmplitude.value = 0f
      onError(-1, "Voice recognition is not available on this device. You can type below!")
      return
    }

    val intent =
      Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
      }

    try {
      _isListening.value = true
      speechRecognizer?.startListening(intent)
    } catch (e: Exception) {
      Log.e(TAG, "Failed to start SpeechRecognizer fallback", e)
      _isListening.value = false
      _voiceAmplitude.value = 0f
      onError(-2, "Could not start microphone. Please try again.")
    }
  }

  private fun stopSpeakingInternal() {
    pendingTtsRequest = null
    onPlaybackCompleted = null
    activePlaybackJob?.cancel()
    activePlaybackJob = null
    stopTtsLipSyncPulse()
    try {
      activeAudioTrack?.pause()
      activeAudioTrack?.flush()
    } catch (_: Exception) {}
    try {
      if (activeMediaPlayer?.isPlaying == true) {
        activeMediaPlayer?.stop()
      }
    } catch (_: Exception) {}
    try {
      tts?.stop()
    } catch (_: Exception) {}
    _isSpeaking.value = false
    _voiceAmplitude.value = 0f
  }

  private fun stopListeningInternal(discard: Boolean) {
    cancelRecordingDiscard = discard
    forceFinishRecording = !discard
    if (discard) {
      activeRecordingJob?.cancel()
      activeRecordingJob = null
    }
    if (_isListening.value) {
      try {
        speechRecognizer?.cancel()
      } catch (e: Exception) {
        Log.w(TAG, "stopListening ignored", e)
      }
    }
    _isListening.value = false
    _partialTranscript.value = ""
    _voiceAmplitude.value = 0f
  }

  private fun ensureRecognizerCreated(): Boolean {
    if (speechRecognizer != null) return true
    val recognizer =
      try {
        SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
      } catch (e: Exception) {
        Log.w(TAG, "SpeechRecognizer creation failed", e)
        return false
      }
    recognizer.setRecognitionListener(
      object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
          _isListening.value = true
        }

        override fun onBeginningOfSpeech() {
          _voiceAmplitude.value = 0.35f
        }

        override fun onRmsChanged(rmsdB: Float) {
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
    return true
  }

  /** Stops active speech/recording cleanly on account sign-out without shutting down TTS engine. */
  fun resetSession() {
    mainHandler.post {
      stopSpeakingInternal()
      stopListeningInternal(discard = true)
      onFinalSpeechResult = null
      onSpeechFailure = null
    }
  }

  fun release() {
    mainHandler.post {
      stopSpeakingInternal()
      stopListeningInternal(discard = true)
      onFinalSpeechResult = null
      onSpeechFailure = null
      try {
        tts?.shutdown()
      } catch (_: Exception) {}
      tts = null
      ttsReady = false
      try {
        speechRecognizer?.destroy()
      } catch (_: Exception) {}
      speechRecognizer = null
    }
  }
}
