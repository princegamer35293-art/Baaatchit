package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiTutorService
import com.example.data.ChatMessage
import com.example.data.PracticeScenario
import com.example.data.PracticeScenarios
import com.example.data.RobotState
import com.example.data.SpeechSpeed
import com.example.data.TutorLevel
import com.example.data.TutorPreferences
import com.example.data.TutorRepository
import com.example.data.VoiceAccent
import com.example.data.local.ChatHistoryEntity
import com.example.data.local.SavedPhraseEntity
import com.example.voice.RobotVoiceEngine
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "TutorViewModel"

data class TutorUiState(
  val messages: List<ChatMessage> = emptyList(),
  val robotState: RobotState = RobotState.IDLE,
  val partialTranscript: String = "",
  val voiceAmplitude: Float = 0f,
  val preferences: TutorPreferences = TutorPreferences(),
  val activeScenario: PracticeScenario = PracticeScenarios.all.first(),
  val liveCallSessionActive: Boolean = false,
  val errorMessage: String? = null,
  val infoBanner: String? = null,
  val speechRecognitionAvailable: Boolean = true,
)

class TutorViewModel(
  private val repository: TutorRepository,
  private val geminiService: GeminiTutorService,
  private val voiceEngine: RobotVoiceEngine,
) : ViewModel() {

  private var sessionId: String = UUID.randomUUID().toString()
  private var hasMicPermission: Boolean = false

  private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
  private val _isThinking = MutableStateFlow(false)
  private val _liveCallSessionActive = MutableStateFlow(false)
  private val _errorMessage = MutableStateFlow<String?>(null)
  private val _infoBanner = MutableStateFlow<String?>(null)
  private val _preferences = MutableStateFlow(TutorPreferences())

  val savedPhrases: StateFlow<List<SavedPhraseEntity>> =
    repository.savedPhrases.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyList(),
    )

  val recentHistory: StateFlow<List<ChatHistoryEntity>> =
    repository.recentHistory.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyList(),
    )

  private val voiceFlow =
    combine(
      voiceEngine.isListening,
      voiceEngine.isSpeaking,
      voiceEngine.partialTranscript,
      voiceEngine.voiceAmplitude,
      voiceEngine.speechRecognitionAvailable,
    ) { listening, speaking, partial, amp, srAvail ->
      VoiceSnapshot(listening, speaking, partial, amp, srAvail)
    }

  val uiState: StateFlow<TutorUiState> =
    combine(
        _messages,
        _isThinking,
        _liveCallSessionActive,
        _errorMessage,
        _infoBanner,
        _preferences,
        voiceFlow,
      ) { values ->
        @Suppress("UNCHECKED_CAST")
        val msgs = values[0] as List<ChatMessage>
        val thinking = values[1] as Boolean
        val liveCall = values[2] as Boolean
        val err = values[3] as String?
        val info = values[4] as String?
        val prefs = values[5] as TutorPreferences
        val voice = values[6] as VoiceSnapshot

        val robotState =
          when {
            thinking -> RobotState.THINKING
            voice.isListening -> RobotState.LISTENING
            voice.isSpeaking -> RobotState.SPEAKING
            else -> RobotState.IDLE
          }

        TutorUiState(
          messages = msgs,
          robotState = robotState,
          partialTranscript = voice.partialTranscript,
          voiceAmplitude = voice.voiceAmplitude,
          preferences = prefs,
          activeScenario = PracticeScenarios.findById(prefs.selectedScenarioId),
          liveCallSessionActive = liveCall,
          errorMessage = err,
          infoBanner = info,
          speechRecognitionAvailable = voice.speechRecognitionAvailable,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TutorUiState(),
      )

  init {
    viewModelScope.launch {
      repository.preferences.collect { prefs ->
        val firstInit = _messages.value.isEmpty()
        _preferences.value = prefs
        if (firstInit) {
          seedOpeningMessage(PracticeScenarios.findById(prefs.selectedScenarioId))
        }
      }
    }
  }

  private fun seedOpeningMessage(scenario: PracticeScenario) {
    _messages.value =
      listOf(
        ChatMessage(
          isFromUser = false,
          spokenText = scenario.openingLine,
          hinglishExplanation = scenario.openingHinglish,
          showExplanation = _preferences.value.explainInHinglish,
        )
      )
  }

  fun updateMicPermission(granted: Boolean) {
    hasMicPermission = granted
  }

  fun dismissError() {
    _errorMessage.value = null
  }

  fun dismissInfo() {
    _infoBanner.value = null
  }

  fun toggleLiveCall() {
    val next = !_liveCallSessionActive.value
    _liveCallSessionActive.value = next
    _errorMessage.value = null
    if (next) {
      if (hasMicPermission) {
        val greeting = _messages.value.lastOrNull()?.takeIf { !it.isFromUser }?.spokenText
        if (_messages.value.size == 1 && greeting != null) {
          speakAndMaybeListen(greeting)
        } else {
          startListeningInternal()
        }
      } else {
        _liveCallSessionActive.value = false
      }
    } else {
      voiceEngine.stopListening()
      voiceEngine.stopSpeaking()
    }
  }

  fun onMicButtonTapped() {
    _errorMessage.value = null
    _infoBanner.value = null
    when (uiState.value.robotState) {
      RobotState.LISTENING -> {
        _liveCallSessionActive.value = false
        voiceEngine.stopListening()
      }
      RobotState.SPEAKING -> {
        voiceEngine.stopSpeaking()
        if (hasMicPermission) {
          startListeningInternal()
        }
      }
      RobotState.THINKING -> Unit
      RobotState.IDLE -> {
        if (hasMicPermission) {
          startListeningInternal()
        }
      }
    }
  }

  fun startListeningAfterPermissionGranted() {
    hasMicPermission = true
    _infoBanner.value = null
    startListeningInternal()
  }

  private fun startListeningInternal() {
    if (!hasMicPermission) return
    val accentTag = _preferences.value.voiceAccent.recognitionTag
    voiceEngine.startListening(
      languageTag = accentTag,
      onResult = { spokenText ->
        sendUserMessage(spokenText, triggeredByVoice = true)
      },
      onError = { _, friendlyMessage ->
        _liveCallSessionActive.value = false
        _infoBanner.value = friendlyMessage
      },
    )
  }

  fun sendTextMessage(text: String) {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || _isThinking.value) return
    _errorMessage.value = null
    _infoBanner.value = null
    voiceEngine.stopListening()
    voiceEngine.stopSpeaking()
    sendUserMessage(trimmed, triggeredByVoice = false)
  }

  private fun sendUserMessage(text: String, triggeredByVoice: Boolean) {
    val currentScenario = PracticeScenarios.findById(_preferences.value.selectedScenarioId)
    val prefs = _preferences.value
    val userMessage = ChatMessage(isFromUser = true, spokenText = text)
    val historyBeforeUser = _messages.value
    _messages.value = historyBeforeUser + userMessage
    _isThinking.value = true

    viewModelScope.launch {
      repository.logChatTurn(
        sessionId = sessionId,
        scenarioId = currentScenario.id,
        isFromUser = true,
        spokenText = text,
      )

      try {
        val reply =
          geminiService.generateTutorReply(
            userMessage = text,
            historyMessages = historyBeforeUser,
            scenario = currentScenario,
            tutorLevel = prefs.level,
            explainInHinglish = prefs.explainInHinglish,
          )

        val robotMsg =
          ChatMessage(
            isFromUser = false,
            spokenText = reply.spokenReply,
            hinglishExplanation = reply.hinglishExplanation,
            grammarTip = reply.grammarTip,
            vocabularyWord = reply.vocabularyWord,
            vocabularyMeaning = reply.vocabularyMeaning,
            showExplanation = prefs.explainInHinglish,
          )

        _messages.value = _messages.value + robotMsg
        _isThinking.value = false

        repository.logChatTurn(
          sessionId = sessionId,
          scenarioId = currentScenario.id,
          isFromUser = false,
          spokenText = reply.spokenReply,
          hinglishExplanation = reply.hinglishExplanation,
          grammarTip = reply.grammarTip,
          vocabWord = reply.vocabularyWord,
          vocabMeaning = reply.vocabularyMeaning,
        )

        val shouldAutoListen =
          hasMicPermission &&
            (_liveCallSessionActive.value || (triggeredByVoice && prefs.liveCallAutoListen))

        voiceEngine.speak(text = reply.spokenReply, speechRate = prefs.speechSpeed.rate) {
          if (shouldAutoListen && _liveCallSessionActive.value) {
            startListeningInternal()
          }
        }
      } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Gemini request timed out", e)
        _isThinking.value = false
        _liveCallSessionActive.value = false
        _errorMessage.value =
          "Nova took too long to respond. Check your internet connection and tap to retry."
      } catch (e: CancellationException) {
        _isThinking.value = false
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Gemini tutor error", e)
        _isThinking.value = false
        _liveCallSessionActive.value = false
        _errorMessage.value = e.localizedMessage ?: "Failed to connect to Nova AI tutor."
      }
    }
  }

  private fun speakAndMaybeListen(text: String) {
    val speed = _preferences.value.speechSpeed.rate
    voiceEngine.speak(text = text, speechRate = speed) {
      if (_liveCallSessionActive.value && hasMicPermission) {
        startListeningInternal()
      }
    }
  }

  fun replayMessage(message: ChatMessage, slowMode: Boolean = false) {
    _liveCallSessionActive.value = false
    val rate = if (slowMode) 0.72f else _preferences.value.speechSpeed.rate
    voiceEngine.speak(text = message.spokenText, speechRate = rate)
  }

  fun speakWord(word: String) {
    _liveCallSessionActive.value = false
    voiceEngine.speak(text = word, speechRate = 0.85f)
  }

  fun toggleMessageExplanation(messageId: Long) {
    _messages.value =
      _messages.value.map { msg ->
        if (msg.id == messageId) msg.copy(showExplanation = !msg.showExplanation) else msg
      }
  }

  fun saveMessageVocabulary(message: ChatMessage) {
    if (message.isSaved) return
    val word =
      message.vocabularyWord.ifBlank {
        message.spokenText.split(" ").take(5).joinToString(" ")
      }
    val meaning =
      message.vocabularyMeaning.ifBlank { message.hinglishExplanation.ifBlank { message.spokenText } }
    val scenarioTitle = PracticeScenarios.findById(_preferences.value.selectedScenarioId).title

    viewModelScope.launch {
      repository.savePhrase(
        wordOrPhrase = word,
        meaningAndExample = meaning,
        grammarTip = message.grammarTip,
        scenarioTitle = scenarioTitle,
      )
      _messages.value =
        _messages.value.map { msg -> if (msg.id == message.id) msg.copy(isSaved = true) else msg }
      _infoBanner.value = "Saved \"$word\" to your Phrasebook!"
    }
  }

  fun deleteSavedPhrase(id: Long) {
    viewModelScope.launch { repository.deletePhrase(id) }
  }

  fun clearHistory() {
    viewModelScope.launch { repository.clearHistory() }
  }

  fun selectScenario(scenario: PracticeScenario, speakGreeting: Boolean = true) {
    voiceEngine.stopListening()
    voiceEngine.stopSpeaking()
    _liveCallSessionActive.value = false
    _errorMessage.value = null
    _infoBanner.value = null
    sessionId = UUID.randomUUID().toString()
    viewModelScope.launch { repository.updateScenarioId(scenario.id) }
    seedOpeningMessage(scenario)
    if (speakGreeting) {
      voiceEngine.speak(scenario.openingLine, speechRate = _preferences.value.speechSpeed.rate)
    }
  }

  fun startNewSession() {
    val current = PracticeScenarios.findById(_preferences.value.selectedScenarioId)
    selectScenario(current, speakGreeting = true)
  }

  fun setTutorLevel(level: TutorLevel) {
    viewModelScope.launch { repository.updateLevel(level) }
  }

  fun setExplainInHinglish(enabled: Boolean) {
    viewModelScope.launch { repository.updateExplainInHinglish(enabled) }
  }

  fun setLiveAutoListen(enabled: Boolean) {
    viewModelScope.launch { repository.updateLiveAutoListen(enabled) }
  }

  fun setSpeechSpeed(speed: SpeechSpeed) {
    viewModelScope.launch { repository.updateSpeechSpeed(speed) }
  }

  fun setVoiceAccent(accent: VoiceAccent) {
    viewModelScope.launch { repository.updateVoiceAccent(accent) }
  }

  override fun onCleared() {
    super.onCleared()
    voiceEngine.release()
  }

  private data class VoiceSnapshot(
    val isListening: Boolean,
    val isSpeaking: Boolean,
    val partialTranscript: String,
    val voiceAmplitude: Float,
    val speechRecognitionAvailable: Boolean,
  )

  companion object {
    fun factory(
      repository: TutorRepository,
      geminiService: GeminiTutorService,
      voiceEngine: RobotVoiceEngine,
    ): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
          return TutorViewModel(repository, geminiService, voiceEngine) as T
        }
      }
  }
}
