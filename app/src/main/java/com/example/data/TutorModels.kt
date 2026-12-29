package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class TutorLevel(val label: String, val description: String) {
  BEGINNER("Beginner", "Simple words, short sentences, extra Hinglish support"),
  INTERMEDIATE("Intermediate", "Everyday fluency, natural idioms, gentle grammar tips"),
  FLUENT("Fluent", "Rich vocabulary, confident speaking, nuanced feedback"),
}

enum class SpeechSpeed(val label: String, val rate: Float) {
  SLOW("0.8x Slow", 0.85f),
  NATURAL("1.0x Normal", 1.0f),
  FAST("1.15x Fast", 1.12f),
}

enum class VoiceAccent(val label: String, val recognitionTag: String) {
  INDIA("Indian English", "en-IN"),
  US("US English", "en-US"),
}

enum class TutorGender(val label: String) {
  FEMALE("Female"),
  MALE("Male"),
}

enum class VoicePersona(
  val apiName: String,
  val label: String,
  val tutorName: String,
  val gender: TutorGender,
  val toneDescription: String,
) {
  ZEPHYR(
    apiName = "Zephyr",
    label = "Nova • Bright (Female)",
    tutorName = "Nova",
    gender = TutorGender.FEMALE,
    toneDescription = "Warm, natural, encouraging female voice",
  ),
  KORE(
    apiName = "Kore",
    label = "Tara • Calm (Female)",
    tutorName = "Tara",
    gender = TutorGender.FEMALE,
    toneDescription = "Clear, gentle, steady female voice",
  ),
  PUCK(
    apiName = "Puck",
    label = "Aarav • Lively (Male)",
    tutorName = "Aarav",
    gender = TutorGender.MALE,
    toneDescription = "Energetic, friendly, conversational male voice",
  ),
  CHARON(
    apiName = "Charon",
    label = "Kabir • Deep (Male)",
    tutorName = "Kabir",
    gender = TutorGender.MALE,
    toneDescription = "Rich, composed mentor male voice",
  ),
}

enum class RobotState {
  IDLE,
  LISTENING,
  THINKING,
  SPEAKING,
}

enum class TutorExpression(val label: String) {
  WARM_SMILE("Warm & Friendly"),
  ENCOURAGING("Proud & Encouraging"),
  CURIOUS("Curious & Attentive"),
  THOUGHTFUL("Focused Coaching"),
  EXCITED("Excited & Upbeat"),
  PLAYFUL("Playful & Fun"),
  EMPATHETIC("Gentle & Supportive"),
  AFFECTIONATE("Warm & Appreciative");

  companion object {
    fun fromApiValue(raw: String?): TutorExpression {
      val clean = raw.orEmpty().trim().uppercase()
      return entries.firstOrNull { it.name == clean } ?: WARM_SMILE
    }
  }
}

data class PracticeScenario(
  val id: String,
  val title: String,
  val subtitle: String,
  val hinglishTag: String,
  val openingLine: String,
  val openingHinglish: String,
  val systemContext: String,
) {
  fun openingLineFor(persona: VoicePersona): String =
    openingLine.replace("Nova", persona.tutorName)

  fun openingHinglishFor(persona: VoicePersona): String =
    openingHinglish.replace("Nova", persona.tutorName)
}

object PracticeScenarios {
  val all: List<PracticeScenario> =
    listOf(
      PracticeScenario(
        id = "free_talk",
        title = "Daily Free Talk",
        subtitle = "Chat naturally about your day, hobbies, or goals",
        hinglishTag = "Rozana English Baat-cheet",
        openingLine =
          "Hey there! I am Nova, your English buddy. How is your day going so far?",
        openingHinglish =
          "Namaste! Main Nova hoon, aapka English buddy. Aapka din abhi tak kaisa chal raha hai? English mein try karein!",
        systemContext =
          "Casual friendly conversation about everyday life, routines, hobbies, food, movies, or goals.",
      ),
      PracticeScenario(
        id = "job_interview",
        title = "Job Interview Prep",
        subtitle = "Practice confident answers to common HR & tech questions",
        hinglishTag = "Interview ki Taiyari",
        openingLine =
          "Welcome to the interview! Let us start simple: could you tell me a little about yourself and your strengths?",
        openingHinglish =
          "Interview practice mein swagat hai! Sabse pehle apne baare mein aur apni strengths ke baare mein 2-3 lines English mein bataiye.",
        systemContext =
          "Mock job interview where Nova acts as a supportive interviewer asking one clear question at a time and polishing professional phrasing.",
      ),
      PracticeScenario(
        id = "office_meetings",
        title = "Office & Meetings",
        subtitle = "Sound clear and polite in standups, calls, and teamwork",
        hinglishTag = "Office aur Meetings",
        openingLine =
          "Good morning! Imagine we are starting our morning team sync. What are you working on today?",
        openingHinglish =
          "Sochiye hamari morning office meeting chal rahi hai. Aaj aap kis kaam par focus kar rahe hain, English mein share karein.",
        systemContext =
          "Workplace communication practice: giving status updates, asking for help politely, disagreeing respectfully, and explaining blockers.",
      ),
      PracticeScenario(
        id = "travel_cafe",
        title = "Travel & Cafe Talk",
        subtitle = "Order food, ask directions, and handle airport conversations",
        hinglishTag = "Safar aur Cafe",
        openingLine =
          "Welcome to Starlight Cafe! What can I get started for you today—coffee, tea, or a snack?",
        openingHinglish =
          "Aap ek cafe mein hain aur main barista hoon! English mein apna favourite drink ya snack order karke dekhein.",
        systemContext =
          "Roleplay at cafes, restaurants, hotels, and airports so the learner practices polite requests and real-world travel English.",
      ),
      PracticeScenario(
        id = "storytelling",
        title = "Past Tense Stories",
        subtitle = "Talk about yesterday, trips, and memories accurately",
        hinglishTag = "Kahani aur Past Tense",
        openingLine =
          "Tell me about something interesting you did last weekend or a trip you really enjoyed!",
        openingHinglish =
          "Pichle weekend aapne kya kiya ya kisi trip ki yaadgar baat past tense (went, saw, enjoyed) use karke bataiye.",
        systemContext =
          "Focus on helping the learner use past tense verbs naturally without hesitation while telling short personal stories.",
      ),
      PracticeScenario(
        id = "pronunciation_drill",
        title = "Fluency & Confidence",
        subtitle = "Short guided sentences to speak smoothly without pausing",
        hinglishTag = "Bolne ki Fluency",
        openingLine =
          "Let us build smooth confidence! Repeat after me or reply naturally: I am getting better at speaking English every single day.",
        openingHinglish =
          "Is sentence ko zor se bolkar practice karein ya apna ek confidence sentence banayein!",
        systemContext =
          "Encouraging speaking coach focusing on sentence flow, natural connectors like 'actually' and 'by the way', and boosting confidence.",
      ),
    )

  fun findById(id: String): PracticeScenario = all.firstOrNull { it.id == id } ?: all.first()
}

data class TutorReply(
  val userTranscript: String = "",
  val spokenReply: String,
  val hinglishExplanation: String = "",
  val grammarTip: String = "",
  val vocabularyWord: String = "",
  val vocabularyMeaning: String = "",
  val expression: TutorExpression = TutorExpression.WARM_SMILE,
)

data class ChatMessage(
  val id: Long = System.nanoTime(),
  val isFromUser: Boolean,
  val spokenText: String,
  val hinglishExplanation: String = "",
  val grammarTip: String = "",
  val vocabularyWord: String = "",
  val vocabularyMeaning: String = "",
  val expression: TutorExpression = TutorExpression.WARM_SMILE,
  val isSaved: Boolean = false,
  val showExplanation: Boolean = false,
)

data class TutorPreferences(
  val displayName: String = "",
  val level: TutorLevel = TutorLevel.BEGINNER,
  val explainInHinglish: Boolean = true,
  val liveCallAutoListen: Boolean = true,
  val speechSpeed: SpeechSpeed = SpeechSpeed.NATURAL,
  val voiceAccent: VoiceAccent = VoiceAccent.INDIA,
  val voicePersona: VoicePersona = VoicePersona.ZEPHYR,
  val selectedScenarioId: String = PracticeScenarios.all.first().id,
)

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
  @DocumentId val id: String = "",
  val userId: String = "",
  val displayName: String = "",
  val tutorLevel: String = TutorLevel.BEGINNER.name,
  val explainInHinglish: Boolean = true,
  val liveCallAutoListen: Boolean = true,
  val speechSpeed: String = SpeechSpeed.NATURAL.name,
  val voiceAccent: String = VoiceAccent.INDIA.name,
  val voicePersona: String = VoicePersona.ZEPHYR.apiName,
  val selectedScenarioId: String = PracticeScenarios.all.first().id,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SavedPhraseDoc(
  @DocumentId val id: String = "",
  val userId: String = "",
  val wordOrPhrase: String = "",
  val meaningAndExample: String = "",
  val grammarTip: String = "",
  val scenarioTitle: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatTurnDoc(
  @DocumentId val id: String = "",
  val userId: String = "",
  val sessionId: String = "",
  val scenarioId: String = "",
  val senderRole: String = "tutor",
  val spokenText: String = "",
  val hinglishExplanation: String = "",
  val grammarTip: String = "",
  val vocabWord: String = "",
  val vocabMeaning: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
)
