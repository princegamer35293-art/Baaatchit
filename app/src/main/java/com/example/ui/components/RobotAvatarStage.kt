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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.RobotState
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun RobotAvatarStage(
  robotState: RobotState,
  voiceAmplitude: Float,
  partialTranscript: String,
  scenarioTitle: String,
  modifier: Modifier = Modifier,
) {
  val infiniteTransition = rememberInfiniteTransition(label = "robot_pulse")

  val orbitAngle by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 360f,
      animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
      label = "orbit_angle",
    )

  val wavePhase by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = (2f * PI).toFloat(),
      animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
      label = "wave_phase",
    )

  val idleBreath by
    infiniteTransition.animateFloat(
      initialValue = 0.98f,
      targetValue = 1.02f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(2200, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "idle_breath",
    )

  val animatedAmp by
    animateFloatAsState(
      targetValue =
        when (robotState) {
          RobotState.LISTENING -> voiceAmplitude.coerceIn(0.18f, 1f)
          RobotState.SPEAKING -> 0.65f
          RobotState.THINKING -> 0.35f
          RobotState.IDLE -> 0.1f
        },
      animationSpec = spring(stiffness = 380f),
      label = "animated_amp",
    )

  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  val tertiary = MaterialTheme.colorScheme.tertiary

  val accentColor =
    when (robotState) {
      RobotState.IDLE -> primary
      RobotState.LISTENING -> Color(0xFF34D399)
      RobotState.THINKING -> tertiary
      RobotState.SPEAKING -> secondary
    }

  val statusLabel =
    when (robotState) {
      RobotState.IDLE -> stringResource(R.string.status_idle)
      RobotState.LISTENING -> stringResource(R.string.status_listening)
      RobotState.THINKING -> stringResource(R.string.status_thinking)
      RobotState.SPEAKING -> stringResource(R.string.status_speaking)
    }

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 4.dp,
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .background(
            Brush.verticalGradient(
              listOf(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                MaterialTheme.colorScheme.surface,
              )
            )
          )
          .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // Animated Robot Portrait Core
        Box(
          modifier = Modifier.size(104.dp),
          contentAlignment = Alignment.Center,
        ) {
          Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            drawCircle(
              brush =
                Brush.radialGradient(
                  listOf(accentColor.copy(alpha = 0.32f * animatedAmp + 0.12f), Color.Transparent)
                ),
              radius = radius,
            )

            if (robotState == RobotState.THINKING) {
              drawArc(
                color = accentColor,
                startAngle = orbitAngle,
                sweepAngle = 95f,
                useCenter = false,
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
              )
              drawArc(
                color = primary.copy(alpha = 0.6f),
                startAngle = orbitAngle + 180f,
                sweepAngle = 70f,
                useCenter = false,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
              )
            } else {
              drawCircle(
                color = accentColor.copy(alpha = if (robotState == RobotState.IDLE) 0.35f else 0.85f),
                radius = radius - 3.dp.toPx() + (animatedAmp * 3.dp.toPx()),
                style = Stroke(width = 2.5.dp.toPx()),
              )
            }
          }

          val previewPainter =
            if (LocalInspectionMode.current) painterResource(R.drawable.img_robot_tutor) else null

          AsyncImage(
            model = R.drawable.img_robot_tutor,
            contentDescription = "Nova AI Robot Tutor Avatar",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier =
              Modifier.size(84.dp)
                .scale(if (robotState == RobotState.IDLE) idleBreath else 1f + animatedAmp * 0.04f)
                .clip(CircleShape)
                .border(2.dp, accentColor.copy(alpha = 0.75f), CircleShape),
          )
        }

        Spacer(modifier = Modifier.width(14.dp))

        // Live Robot Status + Equalizer + Partial Transcript
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Box(
              modifier =
                Modifier.size(9.dp).clip(CircleShape).background(accentColor)
            )
            Text(
              text = statusLabel,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
          ) {
            Text(
              text = scenarioTitle,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          // Live reactive soundwave bars
          Canvas(
            modifier = Modifier.fillMaxWidth().height(26.dp)
          ) {
            val barCount = 18
            val spacing = 4.dp.toPx()
            val barWidth = ((size.width - spacing * (barCount - 1)) / barCount).coerceAtLeast(2f)
            val maxBarHeight = size.height

            for (i in 0 until barCount) {
              val norm =
                when (robotState) {
                  RobotState.IDLE -> 0.14f
                  RobotState.THINKING ->
                    0.22f + 0.35f * ((sin(wavePhase + i * 0.55f) + 1f) / 2f)
                  RobotState.LISTENING,
                  RobotState.SPEAKING ->
                    (0.18f + animatedAmp * 0.82f * ((sin(wavePhase * 1.5f + i * 0.7f) + 1f) / 2f))
                      .coerceIn(0.14f, 1f)
                }
              val barHeight = maxBarHeight * norm
              val x = i * (barWidth + spacing)
              val y = (maxBarHeight - barHeight) / 2f
              drawRoundRect(
                color = accentColor.copy(alpha = 0.85f),
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
              )
            }
          }

          if (partialTranscript.isNotBlank()) {
            Text(
              text = "\"$partialTranscript\"",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.primary,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}
