package com.example.ai

import android.util.Log
import com.example.data.ChatMessage
import com.example.data.PracticeScenario
import com.example.data.TutorLevel
import com.example.data.TutorReply
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiTutorService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES =
  listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
  )

class GeminiTutorService {
  private val tutorSchema =
    Schema.obj(
      properties =
        mapOf(
          "spokenReply" to
            Schema.string(
              description =
                "Natural, warm conversational English reply spoken aloud by Nova (1-3 crisp sentences, ending with a friendly follow-up question). Plain spoken text without markdown or emojis."
            ),
          "hinglishExplanation" to
            Schema.string(
              description =
                "Friendly explanation in Hinglish (Hindi written in Latin/English script, e.g., 'Iska matlab hai...') or simple English explaining the meaning or why a phrase is used."
            ),
          "grammarTip" to
            Schema.string(
              description =
                "Gentle, encouraging correction if the user made a grammar or phrasing mistake (e.g., 'You said: ... -> More natural: ...'). Empty string if their English was already correct."
            ),
          "vocabularyWord" to
            Schema.string(
              description =
                "One useful English word or natural phrase from your reply worth saving to a phrasebook."
            ),
          "vocabularyMeaning" to
            Schema.string(
              description =
                "Short meaning in simple English/Hinglish plus a 1-line example sentence for vocabularyWord."
            ),
        ),
      optionalProperties =
        listOf("hinglishExplanation", "grammarTip", "vocabularyWord", "vocabularyMeaning"),
    )

  private fun buildSystemInstruction(
    scenario: PracticeScenario,
    level: TutorLevel,
    explainInHinglish: Boolean,
  ): Content {
    val explanationStyle =
      if (explainInHinglish) {
        "In 'hinglishExplanation', explain your reply or key phrase warmly in conversational Hinglish (Roman Hindi + English, e.g., 'Yahan aapne past tense use kiya...') so an Indian English learner understands effortlessly."
      } else {
        "In 'hinglishExplanation', give a very simple plain-English paraphrase and usage tip."
      }

    val prompt =
      """
      You are Nova, a warm, encouraging, human-like AI Robot English Tutor having a live voice conversation with a personal learner.
      Active Practice Mode: ${scenario.title} (${scenario.systemContext})
      Learner Level: ${level.label} (${level.description})

      Rules for 'spokenReply':
      1. Speak ONLY in natural, clear spoken English appropriate for the learner's level.
      2. Keep 'spokenReply' concise (1 to 3 short sentences) so it sounds natural when spoken aloud via Text-to-Speech. Never use markdown, bullet points, asterisks, or emojis in 'spokenReply'.
      3. If the learner asks a question in Hindi or Hinglish (like "iska matlab kya hai" or "kaise bolu"), answer helpfully in 'spokenReply' with simple English and explain clearly in 'hinglishExplanation', then gently invite them to say a sentence in English.
      4. Always end 'spokenReply' with a natural, engaging follow-up question or prompt to keep the live voice conversation flowing.

      Rules for tutoring fields:
      - $explanationStyle
      - In 'grammarTip', only gently correct real mistakes with praise first; otherwise leave it as an empty string "".
      - Pick 1 practical 'vocabularyWord' and 'vocabularyMeaning' from the conversation.
      """.trimIndent()

    return content { text(prompt) }
  }

  private fun createModel(
    modelName: String,
    level: ThinkingLevel,
    scenario: PracticeScenario,
    tutorLevel: TutorLevel,
    explainInHinglish: Boolean,
  ): GenerativeModel =
    Firebase.ai.generativeModel(
      modelName = modelName,
      generationConfig =
        generationConfig {
          responseMimeType = "application/json"
          responseSchema = tutorSchema
          maxOutputTokens = 4096
          thinkingConfig = thinkingConfig { thinkingLevel = level }
        },
      systemInstruction = buildSystemInstruction(scenario, tutorLevel, explainInHinglish),
    )

  private fun isTransientAiFailure(e: Exception): Boolean {
    if (e is RequestTimeoutException || e is QuotaExceededException) {
      return true
    }
    if (e is ServerException) {
      val message = e.message.orEmpty().lowercase()
      if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
        return false
      }
      return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
        TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
    }
    return false
  }

  private suspend fun <T> runWithFallback(
    primary: GenerativeModel,
    fallback: GenerativeModel,
    block: suspend (GenerativeModel) -> T,
  ): T {
    try {
      return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
    } catch (e: TimeoutCancellationException) {
      currentCoroutineContext().ensureActive()
      Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!isTransientAiFailure(e)) {
        throw e
      }
      Log.w(TAG, "Primary model hit transient error; falling back", e)
    }
    return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
  }

  suspend fun generateTutorReply(
    userMessage: String,
    historyMessages: List<ChatMessage>,
    scenario: PracticeScenario,
    tutorLevel: TutorLevel,
    explainInHinglish: Boolean,
  ): TutorReply {
    val primaryModel by lazy {
      createModel("gemini-4-hydrogen", ThinkingLevel.LOW, scenario, tutorLevel, explainInHinglish)
    }
    val fallbackModel by lazy {
      createModel(
        "gemini-3.5-flash-lite",
        ThinkingLevel.MINIMAL,
        scenario,
        tutorLevel,
        explainInHinglish,
      )
    }

    val historyContent =
      historyMessages.takeLast(14).map { msg ->
        if (msg.isFromUser) {
          content("user") { text(msg.spokenText) }
        } else {
          content("model") { text(msg.spokenText) }
        }
      }

    val jsonString =
      runWithFallback(primaryModel, fallbackModel) { model ->
        val chat = model.startChat(history = historyContent)
        val buffer = StringBuilder()
        chat.sendMessageStream(userMessage).collect { chunk ->
          val delta = chunk.text
          if (!delta.isNullOrEmpty()) {
            buffer.append(delta)
          }
        }
        buffer.toString()
      }

    if (jsonString.isBlank()) {
      throw IllegalStateException("Nova returned an empty response. Please try again.")
    }

    val json = JSONObject(jsonString)
    val spokenReply = json.optString("spokenReply", "").trim()
    if (spokenReply.isBlank()) {
      throw IllegalStateException("Nova could not form a spoken reply. Please try again.")
    }

    return TutorReply(
      spokenReply = spokenReply,
      hinglishExplanation = json.optString("hinglishExplanation", "").trim(),
      grammarTip = json.optString("grammarTip", "").trim(),
      vocabularyWord = json.optString("vocabularyWord", "").trim(),
      vocabularyMeaning = json.optString("vocabularyMeaning", "").trim(),
    )
  }
}
