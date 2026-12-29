package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import com.example.R
import com.example.auth.signOut
import com.example.data.PracticeScenarios
import com.example.data.RobotState
import com.example.data.SpeechSpeed
import com.example.data.TutorExpression
import com.example.data.TutorLevel
import com.example.data.VoiceAccent
import com.example.data.VoicePersona
import com.example.ui.TutorUiState
import com.example.ui.TutorViewModel
import com.example.ui.components.AvatarReaction
import com.example.ui.components.ChatMessageCard
import com.example.ui.components.RobotAvatarStage
import com.example.ui.components.ThinkingIndicatorBubble

private val QUICK_STARTER_PROMPTS =
  listOf(
    "Let's chat naturally!",
    "Correct my grammar",
    "Teach me a cool idiom",
    "Ask an interview question",
    "Translate in Hinglish",
  )

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TalkScreen(
  uiState: TutorUiState,
  viewModel: TutorViewModel,
  isImeVisible: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }

  var hasMicPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    )
  }
  var pendingLiveCallAfterPermission by remember { mutableStateOf(false) }
  var showQuickSettings by remember { mutableStateOf(false) }
  var draftText by rememberSaveable { mutableStateOf("") }

  LaunchedEffect(hasMicPermission) { viewModel.updateMicPermission(hasMicPermission) }

  val micPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      hasMicPermission = granted
      viewModel.updateMicPermission(granted)
      if (granted) {
        if (pendingLiveCallAfterPermission) {
          pendingLiveCallAfterPermission = false
          viewModel.toggleLiveCall()
        } else {
          viewModel.startListeningAfterPermissionGranted()
        }
      } else {
        pendingLiveCallAfterPermission = false
      }
    }

  val listState = rememberLazyListState()
  val isThinking = uiState.robotState == RobotState.THINKING
  var celebrationReaction by remember { mutableStateOf(AvatarReaction.NONE) }
  var celebrationNonce by remember { mutableIntStateOf(0) }
  var lastCelebratedMessageId by remember { mutableStateOf<Long?>(null) }

  LaunchedEffect(uiState.messages.size, isThinking, isImeVisible) {
    val targetIndex = uiState.messages.size + if (isThinking) 0 else -1
    if (targetIndex >= 0) {
      listState.animateScrollToItem(targetIndex)
    }
    val latest = uiState.messages.lastOrNull()
    if (latest != null && !latest.isFromUser && latest.id != lastCelebratedMessageId && uiState.messages.size > 1) {
      lastCelebratedMessageId = latest.id
      val lower = latest.spokenText.lowercase()
      val isBigPraise =
        latest.expression == TutorExpression.EXCITED &&
          (lower.contains("great") ||
            lower.contains("awesome") ||
            lower.contains("excellent") ||
            lower.contains("bravo") ||
            lower.contains("fantastic") ||
            lower.contains("amazing"))
      if (isBigPraise) {
        celebrationReaction = AvatarReaction.THUMBS_UP_CHEER
        celebrationNonce++
      }
    }
  }

  val micPulseTransition = rememberInfiniteTransition(label = "mic_pulse")
  val micHaloScale by
    micPulseTransition.animateFloat(
      initialValue = 1.0f,
      targetValue = 1.28f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(750, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "mic_halo_scale",
    )

  Column(
    modifier = modifier.fillMaxSize().padding(horizontal = 16.dp).widthIn(max = 680.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      val activePersona = uiState.preferences.voicePersona
      Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
        Text(
          text = activePersona.tutorName,
          style = MaterialTheme.typography.headlineMedium,
          color = MaterialTheme.colorScheme.onBackground,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${activePersona.gender.label} Tutor • ${uiState.preferences.level.label} • ${uiState.preferences.speechSpeed.label}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        FilterChip(
          selected = uiState.liveCallSessionActive,
          onClick = {
            if (!hasMicPermission) {
              pendingLiveCallAfterPermission = true
              micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            } else {
              viewModel.toggleLiveCall()
            }
          },
          label = {
            Text(
              text = if (uiState.liveCallSessionActive) "Live On" else "Live Call",
              style = MaterialTheme.typography.labelLarge,
            )
          },
          leadingIcon = {
            Icon(
              imageVector =
                if (uiState.liveCallSessionActive) Icons.Filled.CallEnd else Icons.Filled.Call,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
          },
          modifier = Modifier.testTag("live_call_toggle"),
        )

        IconButton(
          onClick = { viewModel.startNewSession() },
          modifier = Modifier.testTag("new_session_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Refresh,
            contentDescription = stringResource(R.string.new_chat_label),
            modifier = Modifier.size(22.dp),
          )
        }

        IconButton(
          onClick = { showQuickSettings = true },
          modifier = Modifier.testTag("voice_settings_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Tune,
            contentDescription = "Tutor voice settings",
            modifier = Modifier.size(22.dp),
          )
        }
      }
    }

    RobotAvatarStage(
      robotState = uiState.robotState,
      voiceAmplitude = uiState.voiceAmplitude,
      partialTranscript = uiState.partialTranscript,
      masteryLabel = uiState.masteryStage.label,
      voicePersona = uiState.preferences.voicePersona,
      tutorExpression = uiState.activeExpression,
      isUserTyping = draftText.isNotBlank(),
      compactMode = isImeVisible,
      celebrationReaction = celebrationReaction,
      celebrationNonce = celebrationNonce,
    )

    Spacer(modifier = Modifier.height(if (isImeVisible) 6.dp else 10.dp))

    AnimatedVisibility(visible = !hasMicPermission && !isImeVisible) {
      Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.mic_permission_title),
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
              text =
                stringResource(
                  R.string.mic_permission_body,
                  uiState.preferences.voicePersona.tutorName,
                ),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
            )
          }
          Button(
            onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            modifier = Modifier.testTag("allow_mic_button"),
          ) {
            Text(stringResource(R.string.mic_permission_allow))
          }
        }
      }
    }

    AnimatedVisibility(visible = uiState.errorMessage != null) {
      Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = uiState.errorMessage.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
          )
          IconButton(onClick = { viewModel.dismissError() }) {
            Icon(
              imageVector = Icons.Filled.Close,
              contentDescription = "Dismiss error",
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }

    AnimatedVisibility(visible = uiState.infoBanner != null) {
      Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = uiState.infoBanner.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.weight(1f),
          )
          TextButton(onClick = { viewModel.dismissInfo() }) { Text("OK") }
        }
      }
    }

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        items(uiState.messages, key = { it.id }) { msg ->
          ChatMessageCard(
            message = msg,
            tutorName = uiState.preferences.voicePersona.tutorName,
            onReplay = { slow -> viewModel.replayMessage(msg, slowMode = slow) },
            onToggleExplain = { viewModel.toggleMessageExplanation(msg.id) },
            onSaveWord = {
              celebrationReaction = AvatarReaction.HEART_EYES
              celebrationNonce++
              viewModel.saveMessageVocabulary(msg)
            },
          )
        }
        if (isThinking) {
          item(key = "thinking_indicator") {
            ThinkingIndicatorBubble(tutorName = uiState.preferences.voicePersona.tutorName)
          }
        }
      }
    }

    // One-tap conversation starter chips when idle and keyboard is closed
    AnimatedVisibility(
      visible = uiState.robotState == RobotState.IDLE && draftText.isBlank() && !isImeVisible,
    ) {
      LazyRow(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp),
      ) {
        items(QUICK_STARTER_PROMPTS) { prompt ->
          AssistChip(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              viewModel.sendTextMessage(prompt)
            },
            label = {
              Text(
                text = prompt,
                style = MaterialTheme.typography.labelMedium,
              )
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            },
            colors =
              AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                labelColor = MaterialTheme.colorScheme.onSurface,
                leadingIconContentColor = MaterialTheme.colorScheme.primary,
              ),
          )
        }
      }
    }

    Surface(
      modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surface,
      border =
        BorderStroke(
          1.dp,
          MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
        ),
      tonalElevation = 6.dp,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = draftText,
          onValueChange = { draftText = it },
          placeholder = {
            Text(
              text = stringResource(R.string.type_message_hint),
              style = MaterialTheme.typography.bodyMedium,
            )
          },
          singleLine = true,
          shape = RoundedCornerShape(24.dp),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = MaterialTheme.colorScheme.primary,
              unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
            ),
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
          keyboardActions =
            KeyboardActions(
              onSend = {
                if (draftText.isNotBlank()) {
                  viewModel.sendTextMessage(draftText)
                  draftText = ""
                  keyboardController?.hide()
                }
              }
            ),
          modifier = Modifier.weight(1f).testTag("chat_text_input"),
        )

        if (draftText.isNotBlank()) {
          FilledIconButton(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              viewModel.sendTextMessage(draftText)
              draftText = ""
              keyboardController?.hide()
            },
            enabled = uiState.robotState != RobotState.THINKING,
            modifier = Modifier.size(52.dp).testTag("send_message_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.Send,
              contentDescription = "Send message",
              modifier = Modifier.size(22.dp),
            )
          }
        }

        val activeTutorName = uiState.preferences.voicePersona.tutorName
        val isActiveVoice =
          uiState.robotState == RobotState.LISTENING || uiState.robotState == RobotState.SPEAKING
        val micContainerColor =
          when (uiState.robotState) {
            RobotState.LISTENING -> Color(0xFF10B981)
            RobotState.SPEAKING -> MaterialTheme.colorScheme.secondary
            RobotState.THINKING -> MaterialTheme.colorScheme.surfaceVariant
            RobotState.IDLE -> MaterialTheme.colorScheme.primary
          }
        val micContentColor =
          when (uiState.robotState) {
            RobotState.LISTENING -> Color(0xFF022C22)
            RobotState.SPEAKING -> MaterialTheme.colorScheme.onSecondary
            RobotState.THINKING -> MaterialTheme.colorScheme.onSurfaceVariant
            RobotState.IDLE -> MaterialTheme.colorScheme.onPrimary
          }

        Box(contentAlignment = Alignment.Center) {
          if (isActiveVoice) {
            Box(
              modifier =
                Modifier.size(56.dp)
                  .graphicsLayer {
                    scaleX = micHaloScale
                    scaleY = micHaloScale
                  }
                  .clip(CircleShape)
                  .background(micContainerColor.copy(alpha = 0.28f))
            )
          }
          FilledIconButton(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              if (!hasMicPermission) {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
              } else {
                viewModel.onMicButtonTapped()
              }
            },
            enabled = uiState.robotState != RobotState.THINKING,
            shape = CircleShape,
            colors =
              IconButtonDefaults.filledIconButtonColors(
                containerColor = micContainerColor,
                contentColor = micContentColor,
              ),
            modifier = Modifier.size(56.dp).testTag("mic_talk_button"),
          ) {
            Icon(
              imageVector = if (isActiveVoice) Icons.Filled.Stop else Icons.Filled.Mic,
              contentDescription =
                when (uiState.robotState) {
                  RobotState.LISTENING -> "Stop listening"
                  RobotState.SPEAKING -> "Interrupt $activeTutorName and speak"
                  else -> "Tap to speak with $activeTutorName"
                },
              modifier = Modifier.size(26.dp),
            )
          }
        }
      }
    }
  }

  if (showQuickSettings) {
    ModalBottomSheet(onDismissRequest = { showQuickSettings = false }) {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "${uiState.preferences.voicePersona.tutorName} Tutor Settings",
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.Bold,
            )
            if (uiState.preferences.displayName.isNotBlank()) {
              Text(
                text = "Signed in as ${uiState.preferences.displayName}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("Voice & Tutor Avatar (Female / Male)", style = MaterialTheme.typography.labelLarge)
            TextButton(
              onClick = { viewModel.previewVoicePersona(uiState.preferences.voicePersona) },
              modifier = Modifier.testTag("preview_voice_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.size(6.dp))
              Text("Test Voice")
            }
          }
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            VoicePersona.entries.forEach { persona ->
              FilterChip(
                selected = uiState.preferences.voicePersona == persona,
                onClick = {
                  viewModel.setVoicePersona(persona)
                  viewModel.previewVoicePersona(persona)
                },
                label = { Text(persona.label) },
              )
            }
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Conversation Focus", style = MaterialTheme.typography.labelLarge)
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            PracticeScenarios.all.forEach { scenario ->
              FilterChip(
                selected = uiState.activeScenario.id == scenario.id,
                onClick = {
                  viewModel.selectScenario(scenario, speakGreeting = true)
                  showQuickSettings = false
                },
                label = { Text(scenario.title) },
              )
            }
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("English Level", style = MaterialTheme.typography.labelLarge)
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            TutorLevel.entries.forEach { lvl ->
              FilterChip(
                selected = uiState.preferences.level == lvl,
                onClick = { viewModel.setTutorLevel(lvl) },
                label = { Text(lvl.label) },
              )
            }
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            "${uiState.preferences.voicePersona.tutorName} Speaking Speed",
            style = MaterialTheme.typography.labelLarge,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            SpeechSpeed.entries.forEach { speed ->
              FilterChip(
                selected = uiState.preferences.speechSpeed == speed,
                onClick = { viewModel.setSpeechSpeed(speed) },
                label = { Text(speed.label) },
              )
            }
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Voice Recognition Accent", style = MaterialTheme.typography.labelLarge)
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            VoiceAccent.entries.forEach { accent ->
              FilterChip(
                selected = uiState.preferences.voiceAccent == accent,
                onClick = { viewModel.setVoiceAccent(accent) },
                label = { Text(accent.label) },
              )
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.hinglish_helper_label),
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text =
                "Show friendly Hinglish explanations below ${uiState.preferences.voicePersona.tutorName}'s replies",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = uiState.preferences.explainInHinglish,
            onCheckedChange = { viewModel.setExplainInHinglish(it) },
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Auto-Listen in Live Call",
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text =
                "Automatically listen for your reply after ${uiState.preferences.voicePersona.tutorName} finishes speaking",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = uiState.preferences.liveCallAutoListen,
            onCheckedChange = { viewModel.setLiveAutoListen(it) },
          )
        }

        OutlinedButton(
          onClick = {
            showQuickSettings = false
            signOut(credentialManager = credentialManager, scope = scope)
          },
          modifier = Modifier.fillMaxWidth().testTag("sign_out_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.Logout,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.size(8.dp))
          Text("Sign Out")
        }

        Button(
          onClick = { showQuickSettings = false },
          colors = ButtonDefaults.buttonColors(),
          modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        ) {
          Text("Done")
        }
      }
    }
  }
}
