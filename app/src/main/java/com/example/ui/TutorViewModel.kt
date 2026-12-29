package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ai.AiSpeechService
import com.example.ai.GeminiTutorService
import com.example.ai.MasteryStage
import com.example.ai.SynthesizedAudio
import com.example.data.ChatMessage
import com.example.data.ChatTurnDoc
import com.example.data.FirestoreTutorRepository
import com.example.data.PracticeScenario
import com.example.data.PracticeScenarios
import com.example.data.RobotState
import com.example.data.SavedPhraseDoc
import com.example.data.SpeechSpeed
import com.example.data.TutorExpression
import com.example.data.TutorGender
import com.example.data.TutorLevel
import com.example.data.TutorPreferences
import com.example.data.VoiceAccent
import com.example.data.VoicePersona
import com.example.voice.RobotVoiceEngine
import com.example.voice.VoiceCaptureResult
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "TutorViewModel"

sealed interface CloudUiState<out T> {
  data object Loading : CloudUiState<Nothing>

  data class Success<T>(val data: T) : CloudUiState<T>

  data class Error(val message: String) : CloudUiState<Nothing>
}

data class TutorUiState(
  val messages: List<ChatMessage> = emptyList(),
  val robotState: RobotState = RobotState.IDLE,
  val activeExpression: TutorExpression = TutorExpression.WARM_SMILE,
  val partialTranscript: String = "",
  val voiceAmplitude: Float = 0f,
  val preferences: TutorPreferences = TutorPreferences(),
  val activeScenario: PracticeScenario = PracticeScenarios.all.first(),
  val masteryStage: MasteryStage = MasteryStage.FOUNDATION,
  val liveCallSessionActive: Boolean = false,
  val errorMessage: String? = null,
  val infoBanner: String? = null,
  val speechRecognitionAvailable: Boolean = true,
)

class TutorViewModel(
  private val repository: FirestoreTutorRepository,
  private val geminiService: GeminiTutorService,
  private val aiSpeechService: AiSpeechService,
  private val voiceEngine: RobotVoiceEngine,
  private val currentUserId: String,
  private val currentDisplayName: String,
) : ViewModel() {

  private var sessionId: String = UUID.randomUUID().toString()
  private var hasMicPermission: Boolean = false
  private var activeSpeakJob: Job? = null
  private var expressionResetJob: Job? = null
  private var historyHydrated: Boolean = false
  private var userInteractedInSession: Boolean = false
  private var lastPrewarmedGreetingKey: String? = null

  private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
  private val _isThinking = MutableStateFlow(false)
  private val _isSynthesizingVoice = MutableStateFlow(false)
  private val _activeExpression = MutableStateFlow(TutorExpression.WARM_SMILE)
  private val _liveCallSessionActive = MutableStateFlow(false)
  private val _errorMessage = MutableStateFlow<String?>(null)
  private val _infoBanner = MutableStateFlow<String?>(null)
  private val _preferences = MutableStateFlow(TutorPreferences(displayName = currentDisplayName))

  val savedPhrasesState: StateFlow<CloudUiState<List<SavedPhraseDoc>>> =
    repository
      .observeSavedPhrases(currentUserId)
      .map<List<SavedPhraseDoc>, CloudUiState<List<SavedPhraseDoc>>> { CloudUiState.Success(it) }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing saved phrases", rootError)
        emit(CloudUiState.Error(rootError.message ?: "Failed to load saved phrasebook"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = CloudUiState.Loading,
      )

  val chatHistoryState: StateFlow<CloudUiState<List<ChatTurnDoc>>> =
    repository
      .observeChatTurns(currentUserId)
      .map<List<ChatTurnDoc>, CloudUiState<List<ChatTurnDoc>>> { CloudUiState.Success(it) }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing chat history", rootError)
        emit(CloudUiState.Error(rootError.message ?: "Failed to load conversation history"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = CloudUiState.Loading,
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
        _isSynthesizingVoice,
        _liveCallSessionActive,
        _errorMessage,
        _infoBanner,
        _preferences,
        voiceFlow,
        savedPhrasesState,
        chatHistoryState,
        _activeExpression,
      ) { values ->
        @Suppress("UNCHECKED_CAST")
        val msgs = values[0] as List<ChatMessage>
        val thinking = values[1] as Boolean
        val synthesizing = values[2] as Boolean
        val liveCall = values[3] as Boolean
        val err = values[4] as String?
        val info = values[5] as String?
        val prefs = values[6] as TutorPreferences
        val voice = values[7] as VoiceSnapshot
        @Suppress("UNCHECKED_CAST")
        val phrasesState = values[8] as CloudUiState<List<SavedPhraseDoc>>
        @Suppress("UNCHECKED_CAST")
        val historyState = values[9] as CloudUiState<List<ChatTurnDoc>>
        val expr = values[10] as TutorExpression

        val savedWordsCount = (phrasesState as? CloudUiState.Success)?.data?.size ?: 0
        val cloudUserTurns =
          (historyState as? CloudUiState.Success)?.data?.count { it.senderRole == "user" }
            ?: msgs.count { it.isFromUser }
        val totalUserTurns = maxOf(cloudUserTurns, msgs.count { it.isFromUser })
        val mastery = MasteryStage.compute(prefs.level, totalUserTurns, savedWordsCount)

        val robotState =
          when {
            thinking || synthesizing -> RobotState.THINKING
            voice.isListening -> RobotState.LISTENING
            voice.isSpeaking -> RobotState.SPEAKING
            else -> RobotState.IDLE
          }

        val resolvedExpression =
          when (robotState) {
            RobotState.LISTENING -> TutorExpression.CURIOUS
            RobotState.THINKING -> TutorExpression.THOUGHTFUL
            else -> expr
          }

        TutorUiState(
          messages = msgs,
          robotState = robotState,
          activeExpression = resolvedExpression,
          partialTranscript = voice.partialTranscript,
          voiceAmplitude = voice.voiceAmplitude,
          preferences = prefs,
          activeScenario = PracticeScenarios.findById(prefs.selectedScenarioId),
          masteryStage = mastery,
          liveCallSessionActive = liveCall,
          errorMessage = err,
          infoBanner = info,
          speechRecognitionAvailable = voice.speechRecognitionAvailable,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = TutorUiState(),
      )

  init {
    viewModelScope.launch {
      launch {
        repository.ensureUserProfile(currentUserId, currentDisplayName).onFailure { err ->
          Log.w(TAG, "Profile sync warning (retrying automatically on next update)", err)
        }
      }

      // Hydrate long-term conversation memory from Firestore even if first snapshot comes from empty local cache
      val historyJob =
        launch {
          repository
            .observeChatTurns(currentUserId)
            .catch { error ->
              val firestoreError =
                generateSequence(error) { it.cause }
                  .filterIsInstance<FirebaseFirestoreException>()
                  .firstOrNull()
              if (firestoreError == null && error is CancellationException) throw error
              Log.w(TAG, "Could not restore previous conversation turns", firestoreError ?: error)
            }
            .collect { persistedTurns ->
              if (historyHydrated || userInteractedInSession) return@collect
              if (persistedTurns.isNotEmpty() && _messages.value.none { it.isFromUser }) {
                val restored =
                  persistedTurns
                    .take(40)
                    .reversed()
                    .mapIndexed { idx, turn ->
                      ChatMessage(
                        id = System.nanoTime() + idx,
                        isFromUser = turn.senderRole == "user",
                        spokenText = turn.spokenText,
                        hinglishExplanation = turn.hinglishExplanation,
                        grammarTip = turn.grammarTip,
                        vocabularyWord = turn.vocabWord,
                        vocabularyMeaning = turn.vocabMeaning,
                        showExplanation = _preferences.value.explainInHinglish,
                      )
                    }
                if (restored.isNotEmpty()) {
                  _messages.value = restored
                  historyHydrated = true
                }
              }
            }
        }

      var hasSeededFromPreferences = false
      repository
        .observePreferences(currentUserId)
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val rootError = firestoreError ?: error
          Log.w(TAG, "Failed observing preferences", rootError)
          _errorMessage.value = formatFriendlyError(rootError, _preferences.value.voicePersona.tutorName)
        }
        .collect { prefs ->
          _preferences.value =
            if (prefs.displayName.isBlank() && currentDisplayName.isNotBlank()) {
              prefs.copy(displayName = currentDisplayName)
            } else {
              prefs
            }
          val resolvedPrefs = _preferences.value
          val canRefreshOpeningGreeting =
            !historyHydrated &&
              !userInteractedInSession &&
              (_messages.value.isEmpty() ||
                (_messages.value.size == 1 && _messages.value.first().let { !it.isFromUser }))
          if (canRefreshOpeningGreeting) {
            val scenario = PracticeScenarios.findById(resolvedPrefs.selectedScenarioId)
            val greetingText = scenario.openingLineFor(resolvedPrefs.voicePersona)
            seedOpeningMessage(scenario, resolvedPrefs)
            val prewarmKey = "${resolvedPrefs.voicePersona.apiName}|$greetingText"
            if (!hasSeededFromPreferences || lastPrewarmedGreetingKey != prewarmKey) {
              hasSeededFromPreferences = true
              lastPrewarmedGreetingKey = prewarmKey
              launch { aiSpeechService.prewarmSpeech(greetingText, resolvedPrefs.voicePersona) }
            }
          }
          if (userInteractedInSession && historyJob.isActive) {
            historyJob.cancel()
          }
        }
    }
  }

  private fun seedOpeningMessage(
    scenario: PracticeScenario,
    prefs: TutorPreferences = _preferences.value,
  ) {
    _activeExpression.value = TutorExpression.WARM_SMILE
    _messages.value =
      listOf(
        ChatMessage(
          isFromUser = false,
          spokenText = scenario.openingLineFor(prefs.voicePersona),
          hinglishExplanation = scenario.openingHinglishFor(prefs.voicePersona),
          expression = TutorExpression.WARM_SMILE,
          showExplanation = prefs.explainInHinglish,
        )
      )
  }

  private fun setConversationExpression(expression: TutorExpression) {
    expressionResetJob?.cancel()
    _activeExpression.value = expression
  }

  private fun scheduleExpressionSoftReset() {
    expressionResetJob?.cancel()
    expressionResetJob =
      viewModelScope.launch {
        delay(3600L)
        if (!_isThinking.value && !voiceEngine.isSpeaking.value) {
          _activeExpression.value = TutorExpression.WARM_SMILE
        }
      }
  }

  private fun currentSavedWords(): List<String> =
    (savedPhrasesState.value as? CloudUiState.Success)
      ?.data
      ?.map { it.wordOrPhrase }
      ?.filter { it.isNotBlank() }
      .orEmpty()

  private fun currentMasteryStage(prefs: TutorPreferences, msgs: List<ChatMessage>): MasteryStage {
    val saved = currentSavedWords()
    val cloudUserTurns =
      (chatHistoryState.value as? CloudUiState.Success)?.data?.count { it.senderRole == "user" }
        ?: msgs.count { it.isFromUser }
    val totalUserTurns = maxOf(cloudUserTurns, msgs.count { it.isFromUser })
    return MasteryStage.compute(prefs.level, totalUserTurns, saved.size)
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
    _infoBanner.value = null
    if (next) {
      if (hasMicPermission) {
        val greeting = _messages.value.lastOrNull()?.takeIf { !it.isFromUser }?.spokenText
        if (_messages.value.size == 1 && greeting != null) {
          speakWithHumanAiVoiceAsync(greeting, autoListenAfter = true)
        } else {
          startListeningInternal()
        }
      } else {
        _liveCallSessionActive.value = false
      }
    } else {
      activeSpeakJob?.cancel()
      _isSynthesizingVoice.value = false
      voiceEngine.stopListening()
      voiceEngine.stopSpeaking()
    }
  }

  fun onMicButtonTapped() {
    _errorMessage.value = null
    _infoBanner.value = null
    when (uiState.value.robotState) {
      RobotState.LISTENING -> {
        voiceEngine.finishListeningAndSend()
      }
      RobotState.SPEAKING -> {
        activeSpeakJob?.cancel()
        _isSynthesizingVoice.value = false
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
    voiceEngine.startVoiceCapture(
      languageTag = accentTag,
      onResult = { capture ->
        when (capture) {
          is VoiceCaptureResult.AudioWav -> sendUserAudio(capture.wavBytes)
          is VoiceCaptureResult.RecognizedText ->
            sendUserTextTurn(capture.text, triggeredByVoice = true)
        }
      },
      onError = { friendlyMessage ->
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
    activeSpeakJob?.cancel()
    _isSynthesizingVoice.value = false
    voiceEngine.stopListening()
    voiceEngine.stopSpeaking()
    sendUserTextTurn(trimmed, triggeredByVoice = false)
  }

  private fun sendUserAudio(wavBytes: ByteArray) {
    userInteractedInSession = true
    val currentScenario = PracticeScenarios.findById(_preferences.value.selectedScenarioId)
    val prefs = _preferences.value
    val placeholderMsg = ChatMessage(isFromUser = true, spokenText = "Listening to your voice…")
    val historyBeforeUser = _messages.value
    _messages.value = historyBeforeUser + placeholderMsg
    _isThinking.value = true

    val mastery = currentMasteryStage(prefs, historyBeforeUser)
    val savedVocab = currentSavedWords()
    val learnerName = prefs.displayName.ifBlank { currentDisplayName }

    viewModelScope.launch {
      var resolvedTranscript = ""
      var earlySpeechDeferred: Deferred<SynthesizedAudio?>? = null
      var earlySpokenText: String? = null

      try {
        val reply =
          geminiService.generateTutorReplyFromAudio(
            audioWavBytes = wavBytes,
            historyMessages = historyBeforeUser,
            scenario = currentScenario,
            tutorLevel = prefs.level,
            masteryStage = mastery,
            voicePersona = prefs.voicePersona,
            learnerName = learnerName,
            savedVocabulary = savedVocab,
            explainInHinglish = prefs.explainInHinglish,
            onUserTranscriptReady = { transcript ->
              resolvedTranscript = transcript
              _messages.value =
                _messages.value.map { msg ->
                  if (msg.id == placeholderMsg.id) msg.copy(spokenText = transcript) else msg
                }
            },
            onExpressionReady = { expr -> setConversationExpression(expr) },
            onSpokenReplyReady = { spoken ->
              earlySpokenText = spoken
              earlySpeechDeferred = async {
                aiSpeechService.synthesizeHumanSpeech(spoken, prefs.voicePersona, slowMode = false)
              }
            },
          )

        setConversationExpression(reply.expression)
        val finalTranscript =
          reply.userTranscript.ifBlank { resolvedTranscript }.ifBlank { "Voice message" }

        _messages.value =
          _messages.value.map { msg ->
            if (msg.id == placeholderMsg.id) msg.copy(spokenText = finalTranscript) else msg
          }

        val robotMsg =
          ChatMessage(
            isFromUser = false,
            spokenText = reply.spokenReply,
            hinglishExplanation = reply.hinglishExplanation,
            grammarTip = reply.grammarTip,
            vocabularyWord = reply.vocabularyWord,
            vocabularyMeaning = reply.vocabularyMeaning,
            expression = reply.expression,
            showExplanation = prefs.explainInHinglish,
          )

        _messages.value = _messages.value + robotMsg
        _isThinking.value = false

        launch {
          repository.logChatTurn(
            userId = currentUserId,
            sessionId = sessionId,
            scenarioId = currentScenario.id,
            isFromUser = true,
            spokenText = finalTranscript,
          )
          repository.logChatTurn(
            userId = currentUserId,
            sessionId = sessionId,
            scenarioId = currentScenario.id,
            isFromUser = false,
            spokenText = reply.spokenReply,
            hinglishExplanation = reply.hinglishExplanation,
            grammarTip = reply.grammarTip,
            vocabWord = reply.vocabularyWord,
            vocabMeaning = reply.vocabularyMeaning,
          )
        }

        val shouldAutoListen =
          hasMicPermission && (_liveCallSessionActive.value || prefs.liveCallAutoListen)

        speakWithHumanAiVoiceAsync(
          text = reply.spokenReply,
          autoListenAfter = shouldAutoListen,
          prestartedAudio = if (earlySpokenText == reply.spokenReply) earlySpeechDeferred else null,
        )
      } catch (e: TimeoutCancellationException) {
        earlySpeechDeferred?.cancel()
        if (resolvedTranscript.isBlank()) {
          _messages.value = _messages.value.filterNot { it.id == placeholderMsg.id }
        }
        Log.e(TAG, "Audio tutor response timed out", e)
        _isThinking.value = false
        _liveCallSessionActive.value = false
        _errorMessage.value =
          "${prefs.voicePersona.tutorName} took too long to respond. Check your internet connection and tap to retry."
      } catch (e: CancellationException) {
        earlySpeechDeferred?.cancel()
        if (resolvedTranscript.isBlank()) {
          _messages.value = _messages.value.filterNot { it.id == placeholderMsg.id }
        }
        _isThinking.value = false
        throw e
      } catch (e: Exception) {
        earlySpeechDeferred?.cancel()
        if (resolvedTranscript.isBlank()) {
          _messages.value = _messages.value.filterNot { it.id == placeholderMsg.id }
        }
        Log.e(TAG, "Audio tutor response error", e)
        _isThinking.value = false
        _liveCallSessionActive.value = false
        _errorMessage.value = formatFriendlyError(e, prefs.voicePersona.tutorName)
      }
    }
  }

  private fun sendUserTextTurn(text: String, triggeredByVoice: Boolean) {
    userInteractedInSession = true
    val currentScenario = PracticeScenarios.findById(_preferences.value.selectedScenarioId)
    val prefs = _preferences.value
    val userMessage = ChatMessage(isFromUser = true, spokenText = text)
    val historyBeforeUser = _messages.value
    _messages.value = historyBeforeUser + userMessage
    _isThinking.value = true

    val mastery = currentMasteryStage(prefs, historyBeforeUser)
    val savedVocab = currentSavedWords()
    val learnerName = prefs.displayName.ifBlank { currentDisplayName }

    viewModelScope.launch {
      launch {
        repository.logChatTurn(
          userId = currentUserId,
          sessionId = sessionId,
          scenarioId = currentScenario.id,
          isFromUser = true,
          spokenText = text,
        )
      }

      var earlySpeechDeferred: Deferred<SynthesizedAudio?>? = null
      var earlySpokenText: String? = null

      try {
        val reply =
          geminiService.generateTutorReply(
            userMessage = text,
            historyMessages = historyBeforeUser,
            scenario = currentScenario,
            tutorLevel = prefs.level,
            masteryStage = mastery,
            voicePersona = prefs.voicePersona,
            learnerName = learnerName,
            savedVocabulary = savedVocab,
            explainInHinglish = prefs.explainInHinglish,
            onExpressionReady = { expr -> setConversationExpression(expr) },
            onSpokenReplyReady = { spoken ->
              earlySpokenText = spoken
              earlySpeechDeferred = async {
                aiSpeechService.synthesizeHumanSpeech(spoken, prefs.voicePersona, slowMode = false)
              }
            },
          )

        setConversationExpression(reply.expression)
        val robotMsg =
          ChatMessage(
            isFromUser = false,
            spokenText = reply.spokenReply,
            hinglishExplanation = reply.hinglishExplanation,
            grammarTip = reply.grammarTip,
            vocabularyWord = reply.vocabularyWord,
            vocabularyMeaning = reply.vocabularyMeaning,
            expression = reply.expression,
            showExplanation = prefs.explainInHinglish,
          )

        _messages.value = _messages.value + robotMsg
        _isThinking.value = false

        launch {
          repository.logChatTurn(
            userId = currentUserId,
            sessionId = sessionId,
            scenarioId = currentScenario.id,
            isFromUser = false,
            spokenText = reply.spokenReply,
            hinglishExplanation = reply.hinglishExplanation,
            grammarTip = reply.grammarTip,
            vocabWord = reply.vocabularyWord,
            vocabMeaning = reply.vocabularyMeaning,
          )
        }

        val shouldAutoListen =
          hasMicPermission &&
            (_liveCallSessionActive.value || (triggeredByVoice && prefs.liveCallAutoListen))

        speakWithHumanAiVoiceAsync(
          text = reply.spokenReply,
          autoListenAfter = shouldAutoListen,
          prestartedAudio = if (earlySpokenText == reply.spokenReply) earlySpeechDeferred else null,
        )
      } catch (e: TimeoutCancellationException) {
        earlySpeechDeferred?.cancel()
        Log.e(TAG, "Tutor response timed out", e)
        _isThinking.value = false
        _liveCallSessionActive.value = false
        _errorMessage.value =
          "${prefs.voicePersona.tutorName} took too long to respond. Check your internet connection and tap to retry."
      } catch (e: CancellationException) {
        earlySpeechDeferred?.cancel()
        _isThinking.value = false
        throw e
      } catch (e: Exception) {
        earlySpeechDeferred?.cancel()
        Log.e(TAG, "Tutor response error", e)
        _isThinking.value = false
        _liveCallSessionActive.value = false
        _errorMessage.value = formatFriendlyError(e, prefs.voicePersona.tutorName)
      }
    }
  }

  private fun formatFriendlyError(error: Throwable, tutorName: String): String {
    val raw = error.localizedMessage.orEmpty()
    val lower = raw.lowercase()
    return when {
      "network" in lower || "unable to resolve host" in lower || "timeout" in lower ->
        "No internet connection. Check your Wi-Fi or mobile data and try again."
      "quota" in lower || "429" in lower || "resource_exhausted" in lower ->
        "$tutorName is receiving lots of requests right now. Please wait a few seconds and retry."
      "app check" in lower || "403" in lower ->
        "App verification failed. Please update or reinstall the official build."
      raw.isNotBlank() -> raw
      else -> "Could not connect to $tutorName right now. Please try again."
    }
  }

  private fun speakWithHumanAiVoiceAsync(
    text: String,
    slowMode: Boolean = false,
    autoListenAfter: Boolean = false,
    personaOverride: VoicePersona? = null,
    prestartedAudio: Deferred<SynthesizedAudio?>? = null,
  ) {
    activeSpeakJob?.cancel()
    activeSpeakJob =
      viewModelScope.launch {
        speakWithHumanAiVoice(
          text = text,
          slowMode = slowMode,
          autoListenAfter = autoListenAfter,
          personaOverride = personaOverride,
          prestartedAudio = prestartedAudio,
        )
      }
  }

  private suspend fun speakWithHumanAiVoice(
    text: String,
    slowMode: Boolean = false,
    autoListenAfter: Boolean = false,
    personaOverride: VoicePersona? = null,
    prestartedAudio: Deferred<SynthesizedAudio?>? = null,
  ) {
    val prefs = _preferences.value
    val speedRate = if (slowMode) 0.88f else prefs.speechSpeed.rate
    val persona = personaOverride ?: prefs.voicePersona
    _isSynthesizingVoice.value = true
    val synthesized =
      try {
        prestartedAudio?.await()
          ?: aiSpeechService.synthesizeHumanSpeech(text, persona, slowMode = slowMode)
      } finally {
        _isSynthesizingVoice.value = false
      }

    val onDone: () -> Unit = {
      scheduleExpressionSoftReset()
      if (autoListenAfter && _liveCallSessionActive.value && hasMicPermission) {
        startListeningInternal()
      }
    }

    if (synthesized != null) {
      voiceEngine.playAiAudio(
        audio = synthesized,
        speechRate = speedRate,
        onDone = onDone,
        onAudioPlaybackFailed = {
          voiceEngine.speakFallbackTts(
            text = text,
            speechRate = speedRate,
            preferFemaleVoice = persona.gender == TutorGender.FEMALE,
            onDone = onDone,
          )
        },
      )
    } else {
      voiceEngine.speakFallbackTts(
        text = text,
        speechRate = speedRate,
        preferFemaleVoice = persona.gender == TutorGender.FEMALE,
        onDone = onDone,
      )
    }
  }

  fun replayMessage(message: ChatMessage, slowMode: Boolean = false) {
    _liveCallSessionActive.value = false
    setConversationExpression(message.expression)
    speakWithHumanAiVoiceAsync(message.spokenText, slowMode = slowMode, autoListenAfter = false)
  }

  fun speakWord(word: String) {
    _liveCallSessionActive.value = false
    speakWithHumanAiVoiceAsync(word, slowMode = true, autoListenAfter = false)
  }

  fun previewVoicePersona(persona: VoicePersona) {
    _liveCallSessionActive.value = false
    speakWithHumanAiVoiceAsync(
      text = "Hi there! I am ${persona.tutorName}. Let us practice natural English together today!",
      slowMode = false,
      autoListenAfter = false,
      personaOverride = persona,
    )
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
      repository
        .savePhrase(
          userId = currentUserId,
          wordOrPhrase = word,
          meaningAndExample = meaning,
          grammarTip = message.grammarTip,
          scenarioTitle = scenarioTitle,
        )
        .onSuccess {
          _messages.value =
            _messages.value.map { msg -> if (msg.id == message.id) msg.copy(isSaved = true) else msg }
          _infoBanner.value = "Saved \"$word\" to your cloud Phrasebook!"
        }
        .onFailure { err ->
          _errorMessage.value = err.localizedMessage ?: "Failed to save phrase."
        }
    }
  }

  fun deleteSavedPhrase(phraseId: String) {
    viewModelScope.launch {
      repository.deletePhrase(currentUserId, phraseId).onFailure { err ->
        _errorMessage.value = err.localizedMessage ?: "Failed to delete saved phrase."
      }
    }
  }

  fun clearHistory() {
    userInteractedInSession = true
    viewModelScope.launch {
      repository
        .clearHistory(currentUserId)
        .onSuccess {
          seedOpeningMessage(PracticeScenarios.findById(_preferences.value.selectedScenarioId))
        }
        .onFailure { err ->
          _errorMessage.value = err.localizedMessage ?: "Failed to clear conversation history."
        }
    }
  }

  fun selectScenario(scenario: PracticeScenario, speakGreeting: Boolean = true) {
    userInteractedInSession = true
    activeSpeakJob?.cancel()
    _isSynthesizingVoice.value = false
    voiceEngine.stopListening()
    voiceEngine.stopSpeaking()
    _liveCallSessionActive.value = false
    _errorMessage.value = null
    _infoBanner.value = null
    sessionId = UUID.randomUUID().toString()
    seedOpeningMessage(scenario)
    viewModelScope.launch {
      launch {
        repository.updatePreferenceFields(currentUserId, mapOf("selectedScenarioId" to scenario.id))
      }
      if (speakGreeting) {
        speakWithHumanAiVoiceAsync(
          scenario.openingLineFor(_preferences.value.voicePersona),
          autoListenAfter = false,
        )
      }
    }
  }

  fun startNewSession() {
    val current = PracticeScenarios.findById(_preferences.value.selectedScenarioId)
    selectScenario(current, speakGreeting = true)
  }

  fun setTutorLevel(level: TutorLevel) {
    viewModelScope.launch {
      repository.updatePreferenceFields(currentUserId, mapOf("tutorLevel" to level.name))
    }
  }

  fun setExplainInHinglish(enabled: Boolean) {
    viewModelScope.launch {
      repository.updatePreferenceFields(currentUserId, mapOf("explainInHinglish" to enabled))
    }
  }

  fun setLiveAutoListen(enabled: Boolean) {
    viewModelScope.launch {
      repository.updatePreferenceFields(currentUserId, mapOf("liveCallAutoListen" to enabled))
    }
  }

  fun setSpeechSpeed(speed: SpeechSpeed) {
    viewModelScope.launch {
      repository.updatePreferenceFields(currentUserId, mapOf("speechSpeed" to speed.name))
    }
  }

  fun setVoiceAccent(accent: VoiceAccent) {
    viewModelScope.launch {
      repository.updatePreferenceFields(currentUserId, mapOf("voiceAccent" to accent.name))
    }
  }

  fun setVoicePersona(persona: VoicePersona) {
    viewModelScope.launch {
      repository.updatePreferenceFields(currentUserId, mapOf("voicePersona" to persona.apiName))
    }
  }

  override fun onCleared() {
    super.onCleared()
    activeSpeakJob?.cancel()
    expressionResetJob?.cancel()
    voiceEngine.resetSession()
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
      repository: FirestoreTutorRepository,
      geminiService: GeminiTutorService,
      aiSpeechService: AiSpeechService,
      voiceEngine: RobotVoiceEngine,
      currentUserId: String,
      currentDisplayName: String,
    ): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
          return TutorViewModel(
            repository = repository,
            geminiService = geminiService,
            aiSpeechService = aiSpeechService,
            voiceEngine = voiceEngine,
            currentUserId = currentUserId,
            currentDisplayName = currentDisplayName,
          ) as T
        }
      }
  }
}
