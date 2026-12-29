package com.example.ai

import android.util.Log
import com.example.data.VoicePersona
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import java.util.Collections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout

private const val TAG = "AiSpeechService"
private const val TTS_TIMEOUT_MS = 9_500L
private const val MAX_CACHE_ENTRIES = 36

data class SynthesizedAudio(
  val bytes: ByteArray,
  val mimeType: String,
)

class AiSpeechService {
  private val audioCache: MutableMap<String, SynthesizedAudio> =
    Collections.synchronizedMap(
      object : LinkedHashMap<String, SynthesizedAudio>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SynthesizedAudio>?): Boolean {
          return size > MAX_CACHE_ENTRIES
        }
      }
    )

  @OptIn(PublicPreviewAPI::class)
  private fun createSpeechModel(persona: VoicePersona): GenerativeModel =
    Firebase.ai.generativeModel(
      modelName = "gemini-3.1-flash-tts-preview",
      generationConfig =
        generationConfig {
          responseModalities = listOf(ResponseModality.AUDIO)
          speechConfig = SpeechConfig(voice = Voice(persona.apiName))
        },
    )

  suspend fun prewarmSpeech(text: String, persona: VoicePersona) {
    synthesizeHumanSpeech(text, persona, slowMode = false)
  }

  suspend fun synthesizeHumanSpeech(
    text: String,
    persona: VoicePersona,
    slowMode: Boolean = false,
  ): SynthesizedAudio? {
    val cleanText = text.trim()
    if (cleanText.isEmpty()) return null

    val cacheKey = "${persona.apiName}|$slowMode|$cleanText"
    audioCache[cacheKey]?.let { return it }

    val pacingHint =
      if (slowMode) {
        "Speak slowly, clearly, and warmly:"
      } else {
        "Warm, natural human conversational voice:"
      }

    return try {
      val model = createSpeechModel(persona)
      val response =
        withTimeout(TTS_TIMEOUT_MS) {
          model.generateContent("$pacingHint $cleanText")
        }
      val audioPart =
        response.candidates
          .firstOrNull()
          ?.content
          ?.parts
          ?.filterIsInstance<InlineDataPart>()
          ?.firstOrNull { it.mimeType.startsWith("audio/") }

      if (audioPart != null && audioPart.inlineData.isNotEmpty()) {
        val result =
          SynthesizedAudio(
            bytes = audioPart.inlineData,
            mimeType = audioPart.mimeType,
          )
        audioCache[cacheKey] = result
        result
      } else {
        Log.w(TAG, "AI speech model returned no audio inlineData")
        null
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "AI human speech synthesis unavailable; falling back to device TTS", e)
      null
    }
  }
}
