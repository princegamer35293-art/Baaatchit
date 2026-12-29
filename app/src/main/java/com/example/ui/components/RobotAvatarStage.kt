package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.RobotState
import com.example.data.TutorExpression
import com.example.data.TutorGender
import com.example.data.VoicePersona
import kotlin.math.PI
import kotlin.math.sin

private data class RobotEmoteAction(
  val label: String,
  val reaction: AvatarReaction,
  val icon: ImageVector,
  val tag: String,
)

private val ROBOT_EMOTES =
  listOf(
    RobotEmoteAction("Wave", AvatarReaction.WAVE_WINK, Icons.Filled.WavingHand, "emote_wave"),
    RobotEmoteAction("Dance", AvatarReaction.ROBOT_DANCE, Icons.Filled.MusicNote, "emote_dance"),
    RobotEmoteAction("Scan", AvatarReaction.HOLO_SCAN, Icons.Filled.Radar, "emote_scan"),
    RobotEmoteAction("Cheer", AvatarReaction.DOUBLE_CHEER, Icons.Filled.Celebration, "emote_cheer"),
    RobotEmoteAction("Peace", AvatarReaction.PEACE_POSE, Icons.Filled.AutoAwesome, "emote_peace"),
    RobotEmoteAction("Great", AvatarReaction.THUMBS_UP_CHEER, Icons.Filled.ThumbUp, "emote_thumbs"),
  )

@Composable
fun RobotAvatarStage(
  robotState: RobotState,
  voiceAmplitude: Float,
  partialTranscript: String,
  masteryLabel: String,
  voicePersona: VoicePersona,
  tutorExpression: TutorExpression = TutorExpression.WARM_SMILE,
  isUserTyping: Boolean = false,
  compactMode: Boolean = false,
  celebrationReaction: AvatarReaction = AvatarReaction.NONE,
  celebrationNonce: Int = 0,
  modifier: Modifier = Modifier,
) {
  val haptic = LocalHapticFeedback.current
  var reactionLabel by remember { mutableStateOf<String?>(null) }
  var activeReaction by remember { mutableStateOf(AvatarReaction.NONE) }
  var activeReactionNonce by remember { mutableIntStateOf(0) }

  LaunchedEffect(celebrationNonce) {
    if (celebrationNonce > 0 && celebrationReaction != AvatarReaction.NONE) {
      activeReaction = celebrationReaction
      activeReactionNonce++
    }
  }

  val infiniteTransition = rememberInfiniteTransition(label = "stage_wave")
  val wavePhase by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = (2f * PI).toFloat(),
      animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing)),
      label = "wave_phase",
    )
  val dotPulse by
    infiniteTransition.animateFloat(
      initialValue = 0.85f,
      targetValue = 1.35f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(700, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "dot_pulse",
    )

  val animatedAmp by
    animateFloatAsState(
      targetValue =
        when (robotState) {
          RobotState.LISTENING -> voiceAmplitude.coerceIn(0.18f, 1f)
          RobotState.SPEAKING -> voiceAmplitude.coerceIn(0.10f, 1f)
          RobotState.THINKING -> 0.35f
          RobotState.IDLE -> 0.10f
        },
      animationSpec = spring(stiffness = 520f),
      label = "animated_amp",
    )

  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  val tertiary = MaterialTheme.colorScheme.tertiary
  val isFemale = voicePersona.gender == TutorGender.FEMALE
  val companionTrim = if (isFemale) Color(0xFFF472B6) else Color(0xFF818CF8)

  val accentColor =
    when (robotState) {
      RobotState.IDLE -> primary
      RobotState.LISTENING -> Color(0xFF34D399)
      RobotState.THINKING -> tertiary
      RobotState.SPEAKING -> secondary
    }

  val tutorName = voicePersona.tutorName
  val statusLabel =
    when {
      reactionLabel != null -> reactionLabel!!
      robotState == RobotState.IDLE && isUserTyping -> "$tutorName is watching…"
      robotState == RobotState.IDLE && tutorExpression != TutorExpression.WARM_SMILE ->
        "$tutorName • ${tutorExpression.label}"
      robotState == RobotState.IDLE -> stringResource(R.string.status_idle)
      robotState == RobotState.LISTENING -> stringResource(R.string.status_listening)
      robotState == RobotState.THINKING -> "$tutorName is thinking…"
      else -> "$tutorName • ${tutorExpression.label}"
    }

  val isActivelyPulsing =
    robotState == RobotState.LISTENING ||
      robotState == RobotState.SPEAKING ||
      robotState == RobotState.THINKING ||
      reactionLabel != null

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    color = Color(0xFF091224),
    border =
      BorderStroke(
        width = 1.2.dp,
        brush =
          Brush.linearGradient(
            listOf(
              accentColor.copy(alpha = 0.65f),
              companionTrim.copy(alpha = 0.35f),
              accentColor.copy(alpha = 0.25f),
            )
          ),
      ),
    tonalElevation = 8.dp,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .background(
            Brush.linearGradient(
              listOf(
                Color(0xFF060C1A),
                Color(0xFF0D1A33),
                Color(0xFF132547),
              )
            )
          )
          .drawBehind {
            drawCircle(
              brush =
                Brush.radialGradient(
                  colors =
                    listOf(
                      accentColor.copy(alpha = 0.20f + animatedAmp * 0.14f),
                      companionTrim.copy(alpha = 0.08f),
                      Color.Transparent,
                    ),
                  center = Offset(size.width * 0.26f, size.height * 0.42f),
                  radius = size.height * 0.85f,
                ),
              radius = size.height * 0.85f,
              center = Offset(size.width * 0.26f, size.height * 0.42f),
            )
          }
          .padding(top = 10.dp, bottom = 6.dp, start = 10.dp, end = 10.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Robot3DAvatar(
          robotState = robotState,
          voiceAmplitude = voiceAmplitude,
          gender = voicePersona.gender,
          tutorExpression = tutorExpression,
          isUserTyping = isUserTyping,
          externalReaction = activeReaction,
          externalReactionNonce = activeReactionNonce,
          onReactionLabel = { reactionLabel = it },
          modifier =
            if (compactMode) Modifier.size(width = 84.dp, height = 92.dp)
            else Modifier.size(width = 186.dp, height = 216.dp),
        )

        Spacer(modifier = Modifier.width(8.dp))

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(if (compactMode) 4.dp else 8.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Box(
              modifier =
                Modifier.size(9.dp)
                  .graphicsLayer {
                    val s = if (isActivelyPulsing) dotPulse else 1f
                    scaleX = s
                    scaleY = s
                  }
                  .clip(CircleShape)
                  .background(accentColor)
            )
            Text(
              text = statusLabel,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              color = Color(0xFFF8FAFC),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          if (!compactMode) {
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = Color(0xFF152D4B),
              border = BorderStroke(0.8.dp, Color(0xFF38BDF8).copy(alpha = 0.28f)),
            ) {
              Text(
                text = masteryLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF7DD3FC),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            Surface(
              shape = RoundedCornerShape(999.dp),
              color = Color(0xFF1E294D),
              border = BorderStroke(0.8.dp, companionTrim.copy(alpha = 0.30f)),
            ) {
              Text(
                text = voicePersona.label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFE0E7FF),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            Canvas(modifier = Modifier.fillMaxWidth().height(28.dp)) {
              val barCount = 18
              val spacing = 4.dp.toPx()
              val barWidth = ((size.width - spacing * (barCount - 1)) / barCount).coerceAtLeast(2f)
              val maxBarHeight = size.height
              val waveBrush =
                Brush.verticalGradient(
                  listOf(Color(0xFFF8FAFC), accentColor, companionTrim.copy(alpha = 0.85f))
                )

              for (i in 0 until barCount) {
                val norm =
                  when (robotState) {
                    RobotState.IDLE -> 0.14f + 0.05f * ((sin(wavePhase * 0.7f + i * 0.45f) + 1f) / 2f)
                    RobotState.THINKING ->
                      0.22f + 0.38f * ((sin(wavePhase + i * 0.55f) + 1f) / 2f)
                    RobotState.LISTENING,
                    RobotState.SPEAKING ->
                      (0.14f + animatedAmp * 0.86f * ((sin(wavePhase * 1.6f + i * 0.68f) + 1f) / 2f))
                        .coerceIn(0.14f, 1f)
                  }
                val barHeight = maxBarHeight * norm
                val x = i * (barWidth + spacing)
                val y = (maxBarHeight - barHeight) / 2f
                drawRoundRect(
                  brush = waveBrush,
                  topLeft = Offset(x, y),
                  size = Size(barWidth, barHeight),
                  cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                )
              }
            }

            Text(
              text =
                if (partialTranscript.isNotBlank()) partialTranscript
                else "Drag hands • Tap chest core • 2× tap face",
              style =
                if (partialTranscript.isNotBlank()) MaterialTheme.typography.bodyMedium
                else MaterialTheme.typography.labelSmall,
              color =
                if (partialTranscript.isNotBlank()) Color(0xFF38BDF8)
                else Color(0xFF94A3B8),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          } else {
            Text(
              text = "$masteryLabel • ${voicePersona.tutorName}",
              style = MaterialTheme.typography.labelSmall,
              color = Color(0xFF7DD3FC),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      if (!compactMode) {
        // Interactive Futuristic Robot Command Emote Bar
        LazyRow(
          modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
          items(ROBOT_EMOTES, key = { it.tag }) { emote ->
            AssistChip(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                activeReaction = emote.reaction
                activeReactionNonce++
              },
              label = {
                Text(
                  text = emote.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = Color(0xFFE2E8F0),
                )
              },
              leadingIcon = {
                Icon(
                  imageVector = emote.icon,
                  contentDescription = emote.label,
                  tint = accentColor,
                  modifier = Modifier.size(16.dp),
                )
              },
              colors =
                AssistChipDefaults.assistChipColors(
                  containerColor = Color(0xFF132442),
                  labelColor = Color(0xFFE2E8F0),
                ),
              border = BorderStroke(0.8.dp, accentColor.copy(alpha = 0.34f)),
              modifier = Modifier.testTag(emote.tag),
            )
          }
        }
      }
    }
  }
}
