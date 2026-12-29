package com.example.ai

import android.util.Log
import com.example.data.ChatMessage
import com.example.data.PracticeScenario
import com.example.data.TutorExpression
import com.example.data.TutorGender
import com.example.data.TutorLevel
import com.example.data.TutorReply
import com.example.data.VoicePersona
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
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
private const val PRIMARY_TIMEOUT_MS = 16_000L
private const val FALLBACK_TIMEOUT_MS = 24_000L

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

enum class MasteryStage(val label: String, val coachGuidance: String) {
  FOUNDATION(
    "Step 1 • Foundation",
    "Use warm, crystal-clear everyday English and praise every attempt while teaching 1 cleaner sentence upgrade.",
  ),
  CONVERSATIONAL(
    "Step 2 • Conversational",
    "Introduce natural daily connectors (like 'actually', 'to be honest', 'makes sense') and nudge longer confident replies.",
  ),
  FLUENT(
    "Step 3 • Fluent Pro",
    "Coach with natural idioms, phrasal verbs, and sharper native-sounding alternatives to upgrade basic phrasing.",
  ),
  TOP_LEVEL(
    "Step 4 • Top-Level English",
    "Elevate the learner to polished, persuasive, executive-grade C1/C2 English with nuanced vocabulary and natural flow.",
  );

  companion object {
    fun compute(level: TutorLevel, totalUserTurns: Int, savedWords: Int): MasteryStage {
      val score =
        totalUserTurns +
          (savedWords * 2) +
          when (level) {
            TutorLevel.BEGINNER -> 0
            TutorLevel.INTERMEDIATE -> 10
            TutorLevel.FLUENT -> 22
          }
      return when {
        score >= 28 -> TOP_LEVEL
        score >= 16 -> FLUENT
        score >= 7 -> CONVERSATIONAL
        else -> FOUNDATION
      }
    }
  }
}

class GeminiTutorService {
  private val tutorSchema =
    Schema.obj(
      properties =
        mapOf(
          "userTranscript" to
            Schema.string(
              description =
                "Exact words the learner spoke in audio (English/Hindi/Hinglish preserved faithfully). Empty string if text input."
            ),
          "expression" to
            Schema.string(
              description =
                "Emotional facial expression matching spokenReply. Must be exactly one of: WARM_SMILE, ENCOURAGING, CURIOUS, THOUGHTFUL, EXCITED, PLAYFUL, EMPATHETIC, AFFECTIONATE."
            ),
          "spokenReply" to
            Schema.string(
              description =
                "Warm, human-like conversational English reply spoken aloud by the tutor (1-3 natural sentences with contractions, ending with an engaging question). Plain spoken text without markdown or emojis."
            ),
          "hinglishExplanation" to
            Schema.string(
              description =
                "Concise friendly explanation in Hinglish (Hindi in Roman script) or simple English explaining how to elevate the phrase."
            ),
          "grammarTip" to
            Schema.string(
              description =
                "Short encouraging grammar fix or a 'Level-Up Phrasing' upgrade (e.g. 'Good -> Even better: ...'). Empty only if already top-level."
            ),
          "vocabularyWord" to
            Schema.string(
              description = "One practical English word, phrasal verb, or high-impact expression."
            ),
          "vocabularyMeaning" to
            Schema.string(
              description = "Brief 1-line meaning plus a crisp real-life example sentence."
            ),
        ),
      optionalProperties =
        listOf(
          "userTranscript",
          "expression",
          "hinglishExplanation",
          "grammarTip",
          "vocabularyWord",
          "vocabularyMeaning",
        ),
    )

  private fun buildSystemInstruction(
    scenario: PracticeScenario,
    level: TutorLevel,
    masteryStage: MasteryStage,
    voicePersona: VoicePersona,
    learnerName: String,
    earlierMemoryDigest: String,
    savedVocabulary: List<String>,
    explainInHinglish: Boolean,
  ): Content {
    val tutorName = voicePersona.tutorName
    val genderGuidance =
      if (voicePersona.gender == TutorGender.FEMALE) {
        "Persona Identity: You are $tutorName, a warm, empathetic female human-like English mentor (${voicePersona.toneDescription}). In Hindi/Hinglish text, naturally use feminine self-reference (e.g., 'main samjhaungi', 'bataungi', 'sikhaungi')."
      } else {
        "Persona Identity: You are $tutorName, a friendly, confident male human-like English mentor (${voicePersona.toneDescription}). In Hindi/Hinglish text, naturally use masculine self-reference (e.g., 'main samjhaunga', 'bataunga', 'sikhaunga')."
      }

    val explanationStyle =
      if (explainInHinglish) {
        "Keep 'hinglishExplanation' crisp (1-2 short sentences) in friendly Hinglish (Roman Hindi + English) so meanings, tone, and usage click right away."
      } else {
        "Keep 'hinglishExplanation' crisp (1-2 short sentences) in clear, simple English."
      }

    val memoryBlock =
      buildString {
        if (learnerName.isNotBlank()) {
          appendLine("Learner Name: $learnerName (use their name warmly on occasion).")
        }
        if (savedVocabulary.isNotEmpty()) {
          appendLine(
            "Learner's Saved Vocabulary: ${savedVocabulary.take(10).joinToString(", ")} (occasionally weave these in or praise when they use them)."
          )
        }
        if (earlierMemoryDigest.isNotBlank()) {
          appendLine("Earlier Conversation Memory Summary: $earlierMemoryDigest")
        }
      }.trim()

    val prompt =
      """
      $genderGuidance
      Goal: Remember everything the learner shares across sessions and gradually elevate them step-by-step from their current level to effortless Top-Level English.
      Current Coaching Stage: ${masteryStage.label} — ${masteryStage.coachGuidance}
      Active Context: ${scenario.title} (${scenario.systemContext})
      Comfort Setting: ${level.label} (${level.description})
      ${if (memoryBlock.isNotBlank()) "\nPersonal Memory:\n$memoryBlock" else ""}

      Conversation & Coaching Rules:
      1. If audio is attached, listen closely to English, Indian-accented English, or Hindi/Hinglish and put their exact spoken words in 'userTranscript'. If unintelligible/silent, put "" in 'userTranscript' and kindly ask them to say it again.
      2. Always remember facts, preferences, name, job/hobbies, and previous topics from chat history and Personal Memory—refer back naturally like a real human friend!
      3. For 'spokenReply': speak exactly like a real, charismatic human friend & mentor (use natural openers like "Oh, I love that!", "Haha, totally fair!", "You know what,", "That makes total sense!", natural contractions like I'm, you're, let's, that's, and natural comma/pause rhythm for lifelike voice delivery). Never use markdown or emojis in 'spokenReply'. End with one engaging question.
      4. High-Impact Coaching: Gently upgrade Indian-English literal habits (e.g. 'myself Rahul' -> 'I'm Rahul', 'revert back' -> 'get back to you') and provide 1 'Good -> Pro English' upgrade in 'grammarTip' plus 1 practical idiom/word in 'vocabularyWord' & 'vocabularyMeaning' so they reach C1/C2 fluency fast.
      5. $explanationStyle
      6. Keep every JSON field brief and punchy (spokenReply: 1-3 short sentences; hinglishExplanation: 1-2 short sentences; grammarTip: <= 18 words; vocabularyMeaning: <= 18 words). Never pad with extra whitespace or newlines.
      7. Always pick 'expression' to reflect the natural human emotion of 'spokenReply': EXCITED (big wins/enthusiasm), ENCOURAGING (praising/motivating progress), CURIOUS (asking questions/intrigued), THOUGHTFUL (explaining grammar/nuances), PLAYFUL (humor/light banter), EMPATHETIC (comforting/gently fixing mistakes), AFFECTIONATE (warm gratitude/kindness), or WARM_SMILE (relaxed friendliness).
      """.trimIndent()

    return content { text(prompt) }
  }

  private fun createModel(
    modelName: String,
    level: ThinkingLevel,
    scenario: PracticeScenario,
    tutorLevel: TutorLevel,
    masteryStage: MasteryStage,
    voicePersona: VoicePersona,
    learnerName: String,
    earlierMemoryDigest: String,
    savedVocabulary: List<String>,
    explainInHinglish: Boolean,
  ): GenerativeModel =
    Firebase.ai.generativeModel(
      modelName = modelName,
      generationConfig =
        generationConfig {
          responseMimeType = "application/json"
          responseSchema = tutorSchema
          // 8192 shared with internal thinking tokens prevents ResponseStoppedException (MAX_TOKENS)
          maxOutputTokens = 8192
          thinkingConfig = thinkingConfig { thinkingLevel = level }
        },
      systemInstruction =
        buildSystemInstruction(
          scenario = scenario,
          level = tutorLevel,
          masteryStage = masteryStage,
          voicePersona = voicePersona,
          learnerName = learnerName,
          earlierMemoryDigest = earlierMemoryDigest,
          savedVocabulary = savedVocabulary,
          explainInHinglish = explainInHinglish,
        ),
    )

  private fun createPlainFallbackModel(
    scenario: PracticeScenario,
    tutorLevel: TutorLevel,
    masteryStage: MasteryStage,
    voicePersona: VoicePersona,
    learnerName: String,
    earlierMemoryDigest: String,
    savedVocabulary: List<String>,
    explainInHinglish: Boolean,
  ): GenerativeModel {
    val languageHint =
      if (explainInHinglish) "English (clear and encouraging for an Indian learner)"
      else "natural English"
    val memoryLine =
      listOfNotNull(
        learnerName.takeIf { it.isNotBlank() }?.let { "Learner: $it." },
        savedVocabulary.takeIf { it.isNotEmpty() }?.let { "Vocab: ${it.take(8).joinToString(", ")}." },
        earlierMemoryDigest.takeIf { it.isNotBlank() }?.let { "Memory: $it" },
      ).joinToString(" ")

    val instruction =
      """
      You are ${voicePersona.tutorName}, a warm human-like ${voicePersona.gender.label} English tutor (${masteryStage.label}, topic: ${scenario.title}, comfort: ${tutorLevel.label}).
      $memoryLine
      Reply directly in 1-3 short, natural conversational sentences in $languageHint without markdown or emojis, and end with one engaging follow-up question.
      """.trimIndent()

    return Firebase.ai.generativeModel(
      modelName = "gemini-3.5-flash-lite",
      generationConfig =
        generationConfig {
          maxOutputTokens = 2048
          thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
        },
      systemInstruction = content { text(instruction) },
    )
  }

  private fun isTransientAiFailure(e: Exception): Boolean {
    if (e is RequestTimeoutException || e is QuotaExceededException || e is ResponseStoppedException) {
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
      Log.w(TAG, "Fast primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!isTransientAiFailure(e)) {
        throw e
      }
      Log.w(TAG, "Fast primary model hit transient/token error; falling back", e)
    }
    return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
  }

  suspend fun generateTutorReply(
    userMessage: String,
    historyMessages: List<ChatMessage>,
    scenario: PracticeScenario,
    tutorLevel: TutorLevel,
    masteryStage: MasteryStage,
    voicePersona: VoicePersona,
    learnerName: String,
    savedVocabulary: List<String>,
    explainInHinglish: Boolean,
    onExpressionReady: ((TutorExpression) -> Unit)? = null,
    onSpokenReplyReady: ((String) -> Unit)? = null,
  ): TutorReply {
    val turnContent = content("user") { text(userMessage) }
    return executeTurn(
      turnContent = turnContent,
      historyMessages = historyMessages,
      scenario = scenario,
      tutorLevel = tutorLevel,
      masteryStage = masteryStage,
      voicePersona = voicePersona,
      learnerName = learnerName,
      savedVocabulary = savedVocabulary,
      explainInHinglish = explainInHinglish,
      onUserTranscriptReady = null,
      onExpressionReady = onExpressionReady,
      onSpokenReplyReady = onSpokenReplyReady,
    )
  }

  suspend fun generateTutorReplyFromAudio(
    audioWavBytes: ByteArray,
    historyMessages: List<ChatMessage>,
    scenario: PracticeScenario,
    tutorLevel: TutorLevel,
    masteryStage: MasteryStage,
    voicePersona: VoicePersona,
    learnerName: String,
    savedVocabulary: List<String>,
    explainInHinglish: Boolean,
    onUserTranscriptReady: ((String) -> Unit)? = null,
    onExpressionReady: ((TutorExpression) -> Unit)? = null,
    onSpokenReplyReady: ((String) -> Unit)? = null,
  ): TutorReply {
    val turnContent =
      content("user") {
        inlineData(audioWavBytes, "audio/wav")
        text(
          "Listen to the learner's voice recording, transcribe it accurately in 'userTranscript', and reply warmly as ${voicePersona.tutorName}."
        )
      }
    return executeTurn(
      turnContent = turnContent,
      historyMessages = historyMessages,
      scenario = scenario,
      tutorLevel = tutorLevel,
      masteryStage = masteryStage,
      voicePersona = voicePersona,
      learnerName = learnerName,
      savedVocabulary = savedVocabulary,
      explainInHinglish = explainInHinglish,
      onUserTranscriptReady = onUserTranscriptReady,
      onExpressionReady = onExpressionReady,
      onSpokenReplyReady = onSpokenReplyReady,
    )
  }

  private fun buildNormalizedHistory(
    historyMessages: List<ChatMessage>
  ): Pair<List<Content>, String> {
    val validMessages = historyMessages.filter { it.spokenText.isNotBlank() }
    val recentWindow = validMessages.takeLast(12)
    val olderMessages =
      if (validMessages.size > 12) validMessages.dropLast(12).takeLast(12) else emptyList()

    val olderDigest =
      olderMessages
        .filter { it.isFromUser }
        .joinToString(" | ") { it.spokenText.trim().take(75) }
        .take(450)

    // Normalize consecutive same-role messages and strip leading/trailing turn issues for startChat
    val merged = mutableListOf<Pair<String, StringBuilder>>()
    for (msg in recentWindow) {
      val role = if (msg.isFromUser) "user" else "model"
      val text = msg.spokenText.trim().take(280)
      if (text.isEmpty()) continue
      val last = merged.lastOrNull()
      if (last != null && last.first == role) {
        last.second.append("\n").append(text)
      } else {
        merged.add(role to StringBuilder(text))
      }
    }

    // Ensure history ends on "model" (if a previous user message had no reply) before new user turn
    if (merged.lastOrNull()?.first == "user") {
      merged.removeAt(merged.lastIndex)
    }

    val contents = merged.map { (role, sb) -> content(role) { text(sb.toString()) } }
    return contents to olderDigest
  }

  private suspend fun executeTurn(
    turnContent: Content,
    historyMessages: List<ChatMessage>,
    scenario: PracticeScenario,
    tutorLevel: TutorLevel,
    masteryStage: MasteryStage,
    voicePersona: VoicePersona,
    learnerName: String,
    savedVocabulary: List<String>,
    explainInHinglish: Boolean,
    onUserTranscriptReady: ((String) -> Unit)?,
    onExpressionReady: ((TutorExpression) -> Unit)?,
    onSpokenReplyReady: ((String) -> Unit)?,
  ): TutorReply {
    val (historyContent, olderMemoryDigest) = buildNormalizedHistory(historyMessages)
    val clippedVocab = savedVocabulary.take(10)

    val primaryModel by lazy {
      createModel(
        modelName = "gemini-3.5-flash-lite",
        level = ThinkingLevel.MINIMAL,
        scenario = scenario,
        tutorLevel = tutorLevel,
        masteryStage = masteryStage,
        voicePersona = voicePersona,
        learnerName = learnerName,
        earlierMemoryDigest = olderMemoryDigest,
        savedVocabulary = clippedVocab,
        explainInHinglish = explainInHinglish,
      )
    }
    val fallbackModel by lazy {
      createModel(
        modelName = "gemini-4-hydrogen",
        level = ThinkingLevel.LOW,
        scenario = scenario,
        tutorLevel = tutorLevel,
        masteryStage = masteryStage,
        voicePersona = voicePersona,
        learnerName = learnerName,
        earlierMemoryDigest = olderMemoryDigest,
        savedVocabulary = clippedVocab,
        explainInHinglish = explainInHinglish,
      )
    }

    var emittedTranscript = false
    var emittedExpression = false
    var emittedSpokenReply = false
    var latestPartialBuffer = ""
    var latestPartialTranscript = ""

    suspend fun streamStructured(model: GenerativeModel): String {
      emittedTranscript = false
      emittedExpression = false
      emittedSpokenReply = false
      val chat = model.startChat(history = historyContent)
      val buffer = StringBuilder()
      try {
        chat.sendMessageStream(turnContent).collect { chunk ->
          val delta = chunk.text
          if (!delta.isNullOrEmpty()) {
            buffer.append(delta)
            val snapshot = buffer.toString()
            latestPartialBuffer = snapshot
            if (!emittedTranscript && onUserTranscriptReady != null) {
              val transcript = extractCompletedJsonStringField(snapshot, "userTranscript")
              if (transcript != null) {
                emittedTranscript = true
                latestPartialTranscript = transcript.trim()
                if (latestPartialTranscript.isNotBlank()) {
                  onUserTranscriptReady(latestPartialTranscript)
                }
              }
            }
            if (!emittedExpression && onExpressionReady != null) {
              val exprRaw = extractCompletedJsonStringField(snapshot, "expression")
              if (!exprRaw.isNullOrBlank()) {
                emittedExpression = true
                onExpressionReady(TutorExpression.fromApiValue(exprRaw))
              }
            }
            if (!emittedSpokenReply && onSpokenReplyReady != null) {
              val spoken = extractCompletedJsonStringField(snapshot, "spokenReply")
              if (!spoken.isNullOrBlank()) {
                emittedSpokenReply = true
                onSpokenReplyReady(spoken.trim())
              }
            }
          }
        }
        return buffer.toString()
      } catch (e: ResponseStoppedException) {
        // Recover partial streamed JSON fields if spokenReply already completed before stop
        val partial = buffer.toString()
        val recoveredSpoken = extractCompletedJsonStringField(partial, "spokenReply")
        if (!recoveredSpoken.isNullOrBlank()) {
          Log.w(TAG, "Recovered completed spokenReply from partial stream before MAX_TOKENS", e)
          val partialObj = JSONObject()
          partialObj.put(
            "userTranscript",
            extractCompletedJsonStringField(partial, "userTranscript").orEmpty(),
          )
          partialObj.put(
            "expression",
            extractCompletedJsonStringField(partial, "expression").orEmpty(),
          )
          partialObj.put("spokenReply", recoveredSpoken.trim())
          partialObj.put(
            "hinglishExplanation",
            extractCompletedJsonStringField(partial, "hinglishExplanation").orEmpty(),
          )
          partialObj.put(
            "grammarTip",
            extractCompletedJsonStringField(partial, "grammarTip").orEmpty(),
          )
          partialObj.put(
            "vocabularyWord",
            extractCompletedJsonStringField(partial, "vocabularyWord").orEmpty(),
          )
          partialObj.put(
            "vocabularyMeaning",
            extractCompletedJsonStringField(partial, "vocabularyMeaning").orEmpty(),
          )
          return partialObj.toString()
        }
        throw e
      }
    }

    val jsonString: String =
      try {
        runWithFallback(primaryModel, fallbackModel) { model -> streamStructured(model) }
      } catch (e: ResponseStoppedException) {
        currentCoroutineContext().ensureActive()
        Log.w(TAG, "Both structured models hit MAX_TOKENS; using plain conversational fallback", e)
        val recovered = recoverFromPartialOrPlainFallback(
          partialJson = latestPartialBuffer,
          partialTranscript = latestPartialTranscript,
          turnContent = turnContent,
          historyContent = historyContent,
          scenario = scenario,
          tutorLevel = tutorLevel,
          masteryStage = masteryStage,
          voicePersona = voicePersona,
          learnerName = learnerName,
          olderMemoryDigest = olderMemoryDigest,
          savedVocabulary = clippedVocab,
          explainInHinglish = explainInHinglish,
          onSpokenReplyReady = onSpokenReplyReady,
        )
        return recovered
      }

    if (jsonString.isBlank()) {
      throw IllegalStateException("${voicePersona.tutorName} returned an empty response. Please try again.")
    }

    return try {
      val json = JSONObject(jsonString)
      val spokenReply = json.optString("spokenReply", "").trim()
      if (spokenReply.isBlank()) {
        throw IllegalStateException("${voicePersona.tutorName} could not form a spoken reply. Please try again.")
      }
      val grammarTip = json.optString("grammarTip", "").trim()
      val rawExpression = json.optString("expression", "").trim()
      val resolvedExpression =
        if (rawExpression.isNotBlank()) TutorExpression.fromApiValue(rawExpression)
        else inferExpressionFromReply(spokenReply, grammarTip)

      TutorReply(
        userTranscript = json.optString("userTranscript", "").trim(),
        spokenReply = spokenReply,
        hinglishExplanation = json.optString("hinglishExplanation", "").trim(),
        grammarTip = grammarTip,
        vocabularyWord = json.optString("vocabularyWord", "").trim(),
        vocabularyMeaning = json.optString("vocabularyMeaning", "").trim(),
        expression = resolvedExpression,
      )
    } catch (e: org.json.JSONException) {
      Log.w(TAG, "Malformed JSON from model; recovering via partial fields or plain fallback", e)
      recoverFromPartialOrPlainFallback(
        partialJson = jsonString,
        partialTranscript = latestPartialTranscript,
        turnContent = turnContent,
        historyContent = historyContent,
        scenario = scenario,
        tutorLevel = tutorLevel,
        masteryStage = masteryStage,
        voicePersona = voicePersona,
        learnerName = learnerName,
        olderMemoryDigest = olderMemoryDigest,
        savedVocabulary = clippedVocab,
        explainInHinglish = explainInHinglish,
        onSpokenReplyReady = onSpokenReplyReady,
      )
    }
  }

  private suspend fun recoverFromPartialOrPlainFallback(
    partialJson: String,
    partialTranscript: String,
    turnContent: Content,
    historyContent: List<Content>,
    scenario: PracticeScenario,
    tutorLevel: TutorLevel,
    masteryStage: MasteryStage,
    voicePersona: VoicePersona,
    learnerName: String,
    olderMemoryDigest: String,
    savedVocabulary: List<String>,
    explainInHinglish: Boolean,
    onSpokenReplyReady: ((String) -> Unit)?,
  ): TutorReply {
    val partialSpoken = extractCompletedJsonStringField(partialJson, "spokenReply")?.trim().orEmpty()
    if (partialSpoken.isNotBlank()) {
      val transcript =
        extractCompletedJsonStringField(partialJson, "userTranscript")?.trim().orEmpty()
          .ifBlank { partialTranscript }
      val grammarTip = extractCompletedJsonStringField(partialJson, "grammarTip")?.trim().orEmpty()
      val exprRaw = extractCompletedJsonStringField(partialJson, "expression")?.trim().orEmpty()
      val resolvedExpr =
        if (exprRaw.isNotBlank()) TutorExpression.fromApiValue(exprRaw)
        else inferExpressionFromReply(partialSpoken, grammarTip)
      return TutorReply(
        userTranscript = transcript,
        spokenReply = partialSpoken,
        hinglishExplanation =
          extractCompletedJsonStringField(partialJson, "hinglishExplanation")?.trim().orEmpty(),
        grammarTip = grammarTip,
        vocabularyWord =
          extractCompletedJsonStringField(partialJson, "vocabularyWord")?.trim().orEmpty(),
        vocabularyMeaning =
          extractCompletedJsonStringField(partialJson, "vocabularyMeaning")?.trim().orEmpty(),
        expression = resolvedExpr,
      )
    }

    val plainModel =
      createPlainFallbackModel(
        scenario = scenario,
        tutorLevel = tutorLevel,
        masteryStage = masteryStage,
        voicePersona = voicePersona,
        learnerName = learnerName,
        earlierMemoryDigest = olderMemoryDigest,
        savedVocabulary = savedVocabulary,
        explainInHinglish = explainInHinglish,
      )

    val plainText =
      withTimeout(FALLBACK_TIMEOUT_MS) {
        val chat = plainModel.startChat(history = historyContent)
        val sb = StringBuilder()
        try {
          chat.sendMessageStream(turnContent).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
              sb.append(delta)
            }
          }
        } catch (e: ResponseStoppedException) {
          if (sb.isBlank()) throw e
        }
        sb.toString().trim()
      }

    val cleanReply =
      plainText
        .replace("**", "")
        .replace("*", "")
        .trim()
        .ifBlank {
          throw IllegalStateException("${voicePersona.tutorName} could not form a spoken reply. Please try again.")
        }

    onSpokenReplyReady?.invoke(cleanReply)
    return TutorReply(
      userTranscript = partialTranscript,
      spokenReply = cleanReply,
      expression = inferExpressionFromReply(cleanReply, ""),
    )
  }

  private fun inferExpressionFromReply(
    spokenReply: String,
    grammarTip: String,
  ): TutorExpression {
    val lower = spokenReply.lowercase()
    return when {
      lower.contains("haha") || lower.contains("funny") || lower.contains("joke") || lower.contains("fun") ->
        TutorExpression.PLAYFUL
      lower.contains("sorry") || lower.contains("worry") || lower.contains("tough") || lower.contains("no problem") ->
        TutorExpression.EMPATHETIC
      lower.contains("thank") || lower.contains("sweet") || lower.contains("appreciate") || lower.contains("miss") ->
        TutorExpression.AFFECTIONATE
      lower.contains("awesome") || lower.contains("fantastic") || lower.contains("woohoo") || lower.contains("wow") ->
        TutorExpression.EXCITED
      lower.contains("great job") || lower.contains("well done") || lower.contains("proud") || lower.contains("nice") ->
        TutorExpression.ENCOURAGING
      grammarTip.isNotBlank() && (lower.contains("instead") || lower.contains("try saying") || lower.contains("tip")) ->
        TutorExpression.THOUGHTFUL
      lower.endsWith("?") || lower.contains("tell me") || lower.contains("curious") || lower.contains("really?") ->
        TutorExpression.CURIOUS
      else -> TutorExpression.WARM_SMILE
    }
  }

  private fun extractCompletedJsonStringField(jsonSoFar: String, fieldName: String): String? {
    val keyToken = "\"$fieldName\""
    val keyIndex = jsonSoFar.indexOf(keyToken)
    if (keyIndex < 0) return null
    var i = keyIndex + keyToken.length
    while (i < jsonSoFar.length && (jsonSoFar[i].isWhitespace() || jsonSoFar[i] == ':')) {
      i++
    }
    if (i >= jsonSoFar.length || jsonSoFar[i] != '"') return null
    i++

    val out = StringBuilder()
    while (i < jsonSoFar.length) {
      val ch = jsonSoFar[i]
      if (ch == '"') {
        return out.toString()
      }
      if (ch == '\\') {
        if (i + 1 >= jsonSoFar.length) return null
        val next = jsonSoFar[i + 1]
        when (next) {
          '"' -> {
            out.append('"')
            i += 2
          }
          '\\' -> {
            out.append('\\')
            i += 2
          }
          '/' -> {
            out.append('/')
            i += 2
          }
          'n' -> {
            out.append('\n')
            i += 2
          }
          'r' -> {
            out.append('\r')
            i += 2
          }
          't' -> {
            out.append('\t')
            i += 2
          }
          'u' -> {
            if (i + 5 >= jsonSoFar.length) return null
            val hex = jsonSoFar.substring(i + 2, i + 6)
            val code = hex.toIntOrNull(16) ?: return null
            out.append(code.toChar())
            i += 6
          }
          else -> {
            out.append(next)
            i += 2
          }
        }
      } else {
        out.append(ch)
        i++
      }
    }
    return null
  }
}
