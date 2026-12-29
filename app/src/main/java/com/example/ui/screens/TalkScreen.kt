package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.RobotState
import com.example.data.SpeechSpeed
import com.example.data.TutorLevel
import com.example.data.VoiceAccent
import com.example.ui.TutorUiState
import com.example.ui.TutorViewModel
import com.example.ui.components.ChatMessageCard
import com.example.ui.components.RobotAvatarStage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TalkScreen(
  uiState: TutorUiState,
  viewModel: TutorViewModel,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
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
  LaunchedEffect(uiState.messages.size) {
    if (uiState.messages.isNotEmpty()) {
      listState.animateScrollToItem(uiState.messages.lastIndex)
    }
  }

  Column(
    modifier =
      modifier.fillMaxSize().padding(horizontal = 16.dp).widthIn(max = 680.dp),
  ) {
    // Top Header Row
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column {
        Text(
          text = stringResource(R.string.tutor_name),
          style = MaterialTheme.typography.headlineMedium,
          color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
          text = "${uiState.preferences.level.label} • ${uiState.preferences.speechSpeed.label}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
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

    // Animated Robot Stage
    RobotAvatarStage(
      robotState = uiState.robotState,
      voiceAmplitude = uiState.voiceAmplitude,
      partialTranscript = uiState.partialTranscript,
      scenarioTitle = uiState.activeScenario.title,
    )

    Spacer(modifier = Modifier.height(10.dp))

    // Mic Permission Prompt Card (only if not yet granted)
    AnimatedVisibility(visible = !hasMicPermission) {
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
              text = stringResource(R.string.mic_permission_body),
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

    // Error Banner (transparent error surfacing)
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

    // Info / Speech Hint Banner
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

    // Conversation Transcript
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
            onReplay = { slow -> viewModel.replayMessage(msg, slowMode = slow) },
            onToggleExplain = { viewModel.toggleMessageExplanation(msg.id) },
            onSaveWord = { viewModel.saveMessageVocabulary(msg) },
          )
        }
      }
    }

    // Voice & Text Input Dock
    Surface(
      modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surface,
      tonalElevation = 4.dp,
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
                }
              }
            ),
          modifier = Modifier.weight(1f).testTag("chat_text_input"),
        )

        if (draftText.isNotBlank()) {
          FilledIconButton(
            onClick = {
              viewModel.sendTextMessage(draftText)
              draftText = ""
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

        // Primary Voice Orb Button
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

        FilledIconButton(
          onClick = {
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
                RobotState.SPEAKING -> "Interrupt Nova and speak"
                else -> "Tap to speak with Nova"
              },
            modifier = Modifier.size(26.dp),
          )
        }
      }
    }
  }

  if (showQuickSettings) {
    ModalBottomSheet(onDismissRequest = { showQuickSettings = false }) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Text(
          text = "Nova Tutor Settings",
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
        )

        // Level chips
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("English Level", style = MaterialTheme.typography.labelLarge)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TutorLevel.entries.forEach { lvl ->
              FilterChip(
                selected = uiState.preferences.level == lvl,
                onClick = { viewModel.setTutorLevel(lvl) },
                label = { Text(lvl.label) },
              )
            }
          }
        }

        // Speech speed chips
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Nova Speaking Speed", style = MaterialTheme.typography.labelLarge)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SpeechSpeed.entries.forEach { speed ->
              FilterChip(
                selected = uiState.preferences.speechSpeed == speed,
                onClick = { viewModel.setSpeechSpeed(speed) },
                label = { Text(speed.label) },
              )
            }
          }
        }

        // Accent recognition chips
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Voice Recognition Accent", style = MaterialTheme.typography.labelLarge)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
              text = "Show friendly Hinglish explanations below Nova's replies",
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
              text = "Automatically listen for your reply after Nova finishes speaking",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = uiState.preferences.liveCallAutoListen,
            onCheckedChange = { viewModel.setLiveAutoListen(it) },
          )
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
