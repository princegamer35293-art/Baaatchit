package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.local.ChatHistoryEntity
import com.example.data.local.PhrasebookDao
import com.example.data.local.SavedPhraseEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.tutorDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "robotutor_prefs")

class TutorRepository(
  private val context: Context,
  private val dao: PhrasebookDao,
) {
  private object Keys {
    val LEVEL = stringPreferencesKey("tutor_level")
    val EXPLAIN_HINGLISH = booleanPreferencesKey("explain_hinglish")
    val LIVE_AUTO_LISTEN = booleanPreferencesKey("live_auto_listen")
    val SPEECH_SPEED = stringPreferencesKey("speech_speed")
    val VOICE_ACCENT = stringPreferencesKey("voice_accent")
    val SCENARIO_ID = stringPreferencesKey("scenario_id")
  }

  val preferences: Flow<TutorPreferences> =
    context.tutorDataStore.data.map { prefs ->
      TutorPreferences(
        level =
          prefs[Keys.LEVEL]?.let { name -> TutorLevel.entries.firstOrNull { it.name == name } }
            ?: TutorLevel.BEGINNER,
        explainInHinglish = prefs[Keys.EXPLAIN_HINGLISH] ?: true,
        liveCallAutoListen = prefs[Keys.LIVE_AUTO_LISTEN] ?: true,
        speechSpeed =
          prefs[Keys.SPEECH_SPEED]?.let { name ->
            SpeechSpeed.entries.firstOrNull { it.name == name }
          } ?: SpeechSpeed.NATURAL,
        voiceAccent =
          prefs[Keys.VOICE_ACCENT]?.let { name ->
            VoiceAccent.entries.firstOrNull { it.name == name }
          } ?: VoiceAccent.INDIA,
        selectedScenarioId = prefs[Keys.SCENARIO_ID] ?: PracticeScenarios.all.first().id,
      )
    }

  val savedPhrases: Flow<List<SavedPhraseEntity>> = dao.getAllSavedPhrases()
  val recentHistory: Flow<List<ChatHistoryEntity>> = dao.getRecentHistory()

  suspend fun updateLevel(level: TutorLevel) {
    context.tutorDataStore.edit { it[Keys.LEVEL] = level.name }
  }

  suspend fun updateExplainInHinglish(enabled: Boolean) {
    context.tutorDataStore.edit { it[Keys.EXPLAIN_HINGLISH] = enabled }
  }

  suspend fun updateLiveAutoListen(enabled: Boolean) {
    context.tutorDataStore.edit { it[Keys.LIVE_AUTO_LISTEN] = enabled }
  }

  suspend fun updateSpeechSpeed(speed: SpeechSpeed) {
    context.tutorDataStore.edit { it[Keys.SPEECH_SPEED] = speed.name }
  }

  suspend fun updateVoiceAccent(accent: VoiceAccent) {
    context.tutorDataStore.edit { it[Keys.VOICE_ACCENT] = accent.name }
  }

  suspend fun updateScenarioId(scenarioId: String) {
    context.tutorDataStore.edit { it[Keys.SCENARIO_ID] = scenarioId }
  }

  suspend fun savePhrase(
    wordOrPhrase: String,
    meaningAndExample: String,
    grammarTip: String,
    scenarioTitle: String,
  ): Long {
    return dao.insertSavedPhrase(
      SavedPhraseEntity(
        wordOrPhrase = wordOrPhrase,
        meaningAndExample = meaningAndExample,
        grammarTip = grammarTip,
        scenarioTitle = scenarioTitle,
      )
    )
  }

  suspend fun deletePhrase(id: Long) {
    dao.deleteSavedPhrase(id)
  }

  suspend fun logChatTurn(
    sessionId: String,
    scenarioId: String,
    isFromUser: Boolean,
    spokenText: String,
    hinglishExplanation: String = "",
    grammarTip: String = "",
    vocabWord: String = "",
    vocabMeaning: String = "",
  ) {
    dao.insertHistoryItem(
      ChatHistoryEntity(
        sessionId = sessionId,
        scenarioId = scenarioId,
        isFromUser = isFromUser,
        spokenText = spokenText,
        hinglishExplanation = hinglishExplanation,
        grammarTip = grammarTip,
        vocabWord = vocabWord,
        vocabMeaning = vocabMeaning,
      )
    )
  }

  suspend fun clearHistory() {
    dao.clearHistory()
  }
}
