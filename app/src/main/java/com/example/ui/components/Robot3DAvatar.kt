package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.example.data.RobotState
import com.example.data.TutorExpression
import com.example.data.TutorGender
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.delay

private enum class GrabbedPart {
  NONE,
  LEFT_HAND,
  RIGHT_HAND,
  BODY_OR_HEAD,
}

private class AvatarTouchGeometry {
  var cx: Float = 0f
  var cy: Float = 0f
  var headR: Float = 45f
  var shoulderY: Float = 100f
  var chestCorePx: Offset = Offset.Zero
  var leftWristPx: Offset = Offset.Zero
  var rightWristPx: Offset = Offset.Zero
}

@Composable
fun Robot3DAvatar(
  robotState: RobotState,
  voiceAmplitude: Float,
  gender: TutorGender = TutorGender.FEMALE,
  tutorExpression: TutorExpression = TutorExpression.WARM_SMILE,
  isUserTyping: Boolean = false,
  externalReaction: AvatarReaction = AvatarReaction.NONE,
  externalReactionNonce: Int = 0,
  onReactionLabel: (String?) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val haptic = LocalHapticFeedback.current
  val touchGeom = remember { AvatarTouchGeometry() }

  var dragYaw by remember { mutableFloatStateOf(0f) }
  var dragPitch by remember { mutableFloatStateOf(0f) }
  var grabbedPart by remember { mutableStateOf(GrabbedPart.NONE) }
  var draggedWristRel by remember { mutableStateOf(Offset.Zero) }
  var slapTriggeredInDrag by remember { mutableStateOf(false) }
  var swipeAccumPx by remember { mutableFloatStateOf(0f) }
  var dragStartedNearFace by remember { mutableStateOf(false) }

  var isBlinking by remember { mutableStateOf(false) }
  var isWinking by remember { mutableStateOf(false) }
  var reaction by remember { mutableStateOf(AvatarReaction.NONE) }
  var reactionNonce by remember { mutableIntStateOf(0) }
  var bodyTapIndex by remember { mutableIntStateOf(0) }
  var openTapIndex by remember { mutableIntStateOf(0) }
  var saccadeX by remember { mutableFloatStateOf(0f) }
  var saccadeY by remember { mutableFloatStateOf(0f) }
  var idleMood by remember { mutableStateOf(IdleHumanMood.WARM_ATTENTIVE) }

  LaunchedEffect(externalReactionNonce) {
    if (externalReactionNonce > 0 && externalReaction != AvatarReaction.NONE) {
      reaction = externalReaction
      isWinking = externalReaction == AvatarReaction.WAVE_WINK || externalReaction == AvatarReaction.SALUTE
      reactionNonce++
    }
  }

  // Report live telemetry / reaction hint cleanly to parent stage
  LaunchedEffect(reaction, grabbedPart) {
    val label =
      when {
        grabbedPart == GrabbedPart.LEFT_HAND || grabbedPart == GrabbedPart.RIGHT_HAND ->
          "Moving hand!"
        reaction == AvatarReaction.CRYING -> "Ouch! Crying… will calm down soon"
        reaction == AvatarReaction.CRYING_RECOVER -> "Calmed down softly"
        reaction == AvatarReaction.LAUGHING -> "Haha, that tickles!"
        reaction == AvatarReaction.SURPRISED -> "Whoa! Surprised!"
        reaction == AvatarReaction.SHY_POUT -> "Hmph! Cute pout"
        reaction == AvatarReaction.HEART_EYES -> "Feeling happy & loved!"
        reaction == AvatarReaction.HIGH_FIVE_LEFT || reaction == AvatarReaction.HIGH_FIVE_RIGHT ->
          "High five!"
        reaction == AvatarReaction.DOUBLE_CHEER -> "Cheering you on!"
        reaction == AvatarReaction.WAVE_WINK -> "Hey there!"
        reaction == AvatarReaction.ROBOT_DANCE -> "Grooving & dancing!"
        reaction == AvatarReaction.HOLO_SCAN -> "Hologram scan active!"
        reaction == AvatarReaction.SALUTE -> "Ready at your service!"
        reaction == AvatarReaction.PEACE_POSE -> "Peace & good vibes!"
        reaction == AvatarReaction.THUMBS_UP_CHEER -> "Awesome job!"
        else -> null
      }
    onReactionLabel(label)
  }

  // Lifecycle for interactive emotional & advanced sequences
  LaunchedEffect(reaction, reactionNonce) {
    when (reaction) {
      AvatarReaction.NONE -> Unit
      AvatarReaction.CRYING -> {
        delay(2400)
        reaction = AvatarReaction.CRYING_RECOVER
      }
      AvatarReaction.CRYING_RECOVER -> {
        delay(1050)
        reaction = AvatarReaction.NONE
        isWinking = false
      }
      AvatarReaction.WAVE_WINK,
      AvatarReaction.DOUBLE_CHEER,
      AvatarReaction.HIGH_FIVE_LEFT,
      AvatarReaction.HIGH_FIVE_RIGHT,
      AvatarReaction.SALUTE,
      AvatarReaction.PEACE_POSE,
      AvatarReaction.THUMBS_UP_CHEER -> {
        delay(1650)
        reaction = AvatarReaction.NONE
        isWinking = false
      }
      AvatarReaction.ROBOT_DANCE,
      AvatarReaction.HOLO_SCAN -> {
        delay(2800)
        reaction = AvatarReaction.NONE
        isWinking = false
      }
      AvatarReaction.LAUGHING,
      AvatarReaction.SURPRISED,
      AvatarReaction.SHY_POUT,
      AvatarReaction.HEART_EYES -> {
        delay(2100)
        reaction = AvatarReaction.NONE
        isWinking = false
      }
    }
  }

  // Autonomous varied human idle reactions when nobody is talking
  LaunchedEffect(robotState, isUserTyping, reaction) {
    if (reaction != AvatarReaction.NONE) return@LaunchedEffect
    if (robotState != RobotState.IDLE) {
      idleMood = IdleHumanMood.WARM_ATTENTIVE
      return@LaunchedEffect
    }
    if (isUserTyping) {
      idleMood = IdleHumanMood.PATIENT_WATCHING
      return@LaunchedEffect
    }

    val moods =
      listOf(
        IdleHumanMood.WARM_ATTENTIVE,
        IdleHumanMood.CURIOUS_GLANCE,
        IdleHumanMood.PLAYFUL_WINK_SMILE,
        IdleHumanMood.THOUGHTFUL_CHIN_REST,
        IdleHumanMood.COACH_CLAP_ENCOURAGE,
        IdleHumanMood.RELAXED_STRETCH_SWAY,
      )
    var index = 0
    while (true) {
      val currentMood = moods[index % moods.size]
      idleMood = currentMood
      if (currentMood == IdleHumanMood.PLAYFUL_WINK_SMILE) {
        delay(550)
        isWinking = true
        delay(360)
        isWinking = false
      }
      delay(4200)
      index++
    }
  }

  // Organic blinking rhythm with occasional quick double-blink
  LaunchedEffect(Unit) {
    while (true) {
      delay(2500)
      isBlinking = true
      delay(105)
      isBlinking = false
      delay(175)
      if (System.currentTimeMillis() % 4L == 0L) {
        isBlinking = true
        delay(85)
        isBlinking = false
      }
    }
  }

  // Lifelike eye gaze & micro-saccades
  LaunchedEffect(robotState, idleMood, tutorExpression, isUserTyping, reaction) {
    var step = 0
    while (true) {
      when {
        reaction == AvatarReaction.CRYING -> {
          saccadeX = sin(step.toFloat()) * 0.04f
          saccadeY = 0.08f
          delay(220)
        }
        reaction == AvatarReaction.HOLO_SCAN -> {
          val targets = listOf(Offset(-0.15f, -0.02f), Offset(0.15f, -0.02f), Offset(0f, 0.06f))
          val next = targets[step % targets.size]
          saccadeX = next.x
          saccadeY = next.y
          delay(420)
        }
        robotState == RobotState.THINKING -> {
          val targets =
            listOf(Offset(0.12f, -0.11f), Offset(-0.08f, -0.12f), Offset(0.06f, -0.06f))
          val next = targets[step % targets.size]
          saccadeX = next.x
          saccadeY = next.y
          delay(850)
        }
        robotState == RobotState.SPEAKING -> {
          val targets =
            when (tutorExpression) {
              TutorExpression.CURIOUS ->
                listOf(Offset(0.06f, -0.03f), Offset(0.02f, -0.01f), Offset(-0.02f, 0f))
              TutorExpression.THOUGHTFUL ->
                listOf(Offset(0.09f, -0.06f), Offset(0.01f, -0.02f), Offset(-0.05f, -0.04f))
              TutorExpression.PLAYFUL ->
                listOf(Offset(-0.05f, -0.01f), Offset(0.06f, 0.01f), Offset(0f, 0f))
              else ->
                listOf(Offset(0f, 0f), Offset(0.024f, -0.012f), Offset(-0.020f, 0f))
            }
          val next = targets[step % targets.size]
          saccadeX = next.x
          saccadeY = next.y
          delay(1050)
        }
        robotState == RobotState.IDLE && isUserTyping -> {
          val targets = listOf(Offset(-0.03f, 0.11f), Offset(0.04f, 0.12f), Offset(0f, 0.10f))
          val next = targets[step % targets.size]
          saccadeX = next.x
          saccadeY = next.y
          delay(950)
        }
        robotState == RobotState.IDLE -> {
          val targets =
            when {
              tutorExpression == TutorExpression.CURIOUS || idleMood == IdleHumanMood.CURIOUS_GLANCE ->
                listOf(Offset(0.11f, -0.03f), Offset(0.06f, 0f), Offset(0f, 0f))
              tutorExpression == TutorExpression.THOUGHTFUL || idleMood == IdleHumanMood.THOUGHTFUL_CHIN_REST ->
                listOf(Offset(-0.08f, -0.09f), Offset(0.06f, -0.08f), Offset(-0.03f, -0.04f))
              idleMood == IdleHumanMood.PLAYFUL_WINK_SMILE ->
                listOf(Offset(0.03f, -0.01f), Offset(-0.03f, 0.01f))
              idleMood == IdleHumanMood.RELAXED_STRETCH_SWAY ->
                listOf(Offset(-0.06f, 0.03f), Offset(0.06f, -0.02f), Offset(0f, 0f))
              else ->
                listOf(Offset(0f, 0f), Offset(0.05f, -0.02f), Offset(-0.045f, 0.01f), Offset(0f, 0f))
            }
          val next = targets[step % targets.size]
          saccadeX = next.x
          saccadeY = next.y
          delay(1450)
        }
        else -> {
          val targets = listOf(Offset(0f, 0f), Offset(0.022f, -0.012f), Offset(-0.02f, 0f))
          val next = targets[step % targets.size]
          saccadeX = next.x
          saccadeY = next.y
          delay(1200)
        }
      }
      step++
    }
  }

  val infiniteTransition = rememberInfiniteTransition(label = "sleek_robot_3d")

  val floatCycle by
    infiniteTransition.animateFloat(
      initialValue = -1f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(2400, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "float_cycle",
    )

  val headMicroSway by
    infiniteTransition.animateFloat(
      initialValue = -1f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(3300, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "micro_sway",
    )

  val orbitPhase by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 360f,
      animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
      label = "orbit_phase",
    )

  val speakingGesturePhase by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = (2f * PI).toFloat(),
      animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
      label = "speaking_gesture",
    )

  val waveCyclePhase by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = (2f * PI).toFloat(),
      animationSpec = infiniteRepeatable(tween(400, easing = LinearEasing)),
      label = "wave_cycle",
    )

  val listenNodPhase by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = (2f * PI).toFloat(),
      animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing)),
      label = "listen_nod",
    )

  val shiversPhase by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = (2f * PI).toFloat(),
      animationSpec = infiniteRepeatable(tween(260, easing = LinearEasing)),
      label = "cry_shiver",
    )

  val tearDropFall by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(tween(780, easing = LinearEasing)),
      label = "tear_fall",
    )

  val isHappyWave =
    reaction == AvatarReaction.WAVE_WINK ||
      reaction == AvatarReaction.DOUBLE_CHEER ||
      reaction == AvatarReaction.HIGH_FIVE_LEFT ||
      reaction == AvatarReaction.HIGH_FIVE_RIGHT
  val isDoubleCheerTap = reaction == AvatarReaction.DOUBLE_CHEER
  val isCrying = reaction == AvatarReaction.CRYING
  val isRecoveringCry = reaction == AvatarReaction.CRYING_RECOVER
  val isDancing = reaction == AvatarReaction.ROBOT_DANCE
  val isScanning = reaction == AvatarReaction.HOLO_SCAN

  val smoothAmp by
    animateFloatAsState(
      targetValue =
        when (robotState) {
          RobotState.SPEAKING -> voiceAmplitude.coerceIn(0f, 1f)
          RobotState.LISTENING -> voiceAmplitude.coerceIn(0f, 1f)
          RobotState.THINKING -> 0.24f
          RobotState.IDLE ->
            if (isHappyWave || isDancing || isScanning || reaction == AvatarReaction.LAUGHING) 0.56f
            else 0.04f
        },
      animationSpec =
        if (robotState == RobotState.SPEAKING) spring(stiffness = 820f, dampingRatio = 0.78f)
        else spring(stiffness = 460f, dampingRatio = 0.76f),
      label = "smooth_amp",
    )

  val activeListeningNod = robotState == RobotState.LISTENING && voiceAmplitude > 0.28f

  val leftBlinkScale by
    animateFloatAsState(
      targetValue =
        when {
          isCrying -> 0.10f
          isBlinking -> 0.06f
          else -> 1f
        },
      animationSpec = tween(65),
      label = "left_blink",
    )

  val rightBlinkScale by
    animateFloatAsState(
      targetValue =
        when {
          isCrying -> 0.10f
          isBlinking || isWinking -> 0.06f
          else -> 1f
        },
      animationSpec = tween(65),
      label = "right_blink",
    )

  val grabLookX =
    when (grabbedPart) {
      GrabbedPart.LEFT_HAND,
      GrabbedPart.RIGHT_HAND -> (draggedWristRel.x * 0.16f).coerceIn(-0.18f, 0.18f)
      else -> 0f
    }
  val grabLookY =
    when (grabbedPart) {
      GrabbedPart.LEFT_HAND,
      GrabbedPart.RIGHT_HAND -> (draggedWristRel.y * 0.08f).coerceIn(-0.10f, 0.14f)
      else -> 0f
    }

  val animSaccadeX by
    animateFloatAsState(
      targetValue = if (grabbedPart == GrabbedPart.LEFT_HAND || grabbedPart == GrabbedPart.RIGHT_HAND) grabLookX else saccadeX,
      animationSpec = spring(stiffness = 260f, dampingRatio = 0.8f),
      label = "saccade_x",
    )
  val animSaccadeY by
    animateFloatAsState(
      targetValue = if (grabbedPart == GrabbedPart.LEFT_HAND || grabbedPart == GrabbedPart.RIGHT_HAND) grabLookY else saccadeY,
      animationSpec = spring(stiffness = 260f, dampingRatio = 0.8f),
      label = "saccade_y",
    )

  val targetAutoYaw =
    when {
      grabbedPart == GrabbedPart.LEFT_HAND -> -0.24f
      grabbedPart == GrabbedPart.RIGHT_HAND -> 0.24f
      isCrying -> sin(shiversPhase) * 0.08f
      isDancing -> sin(waveCyclePhase * 0.65f) * 0.24f
      isScanning -> sin(speakingGesturePhase * 1.1f) * 0.28f
      reaction == AvatarReaction.SALUTE -> -0.10f
      reaction == AvatarReaction.SHY_POUT -> -0.20f
      reaction == AvatarReaction.LAUGHING -> sin(waveCyclePhase) * 0.14f
      robotState == RobotState.LISTENING -> -0.10f + cos(listenNodPhase) * 0.04f
      robotState == RobotState.THINKING -> 0.20f + headMicroSway * 0.07f
      robotState == RobotState.SPEAKING ->
        when (tutorExpression) {
          TutorExpression.CURIOUS -> 0.14f + headMicroSway * 0.06f
          TutorExpression.THOUGHTFUL -> -0.12f + headMicroSway * 0.05f
          TutorExpression.PLAYFUL -> sin(speakingGesturePhase * 0.6f) * 0.14f
          TutorExpression.EXCITED -> headMicroSway * 0.12f + sin(speakingGesturePhase * 0.8f) * 0.08f
          else -> headMicroSway * 0.11f + sin(speakingGesturePhase * 0.5f) * (0.04f + smoothAmp * 0.05f)
        }
      robotState == RobotState.IDLE ->
        when {
          tutorExpression == TutorExpression.CURIOUS -> 0.18f + headMicroSway * 0.05f
          tutorExpression == TutorExpression.THOUGHTFUL -> -0.14f + headMicroSway * 0.04f
          idleMood == IdleHumanMood.CURIOUS_GLANCE -> 0.24f + headMicroSway * 0.06f
          idleMood == IdleHumanMood.THOUGHTFUL_CHIN_REST -> -0.18f + headMicroSway * 0.05f
          idleMood == IdleHumanMood.PLAYFUL_WINK_SMILE -> -0.09f
          idleMood == IdleHumanMood.PATIENT_WATCHING -> 0.06f + headMicroSway * 0.05f
          idleMood == IdleHumanMood.RELAXED_STRETCH_SWAY -> headMicroSway * 0.22f
          idleMood == IdleHumanMood.COACH_CLAP_ENCOURAGE -> headMicroSway * 0.12f
          else -> headMicroSway * 0.14f
        }
      else -> headMicroSway * 0.12f
    }

  val targetAutoPitch =
    when {
      isCrying -> 0.18f + sin(shiversPhase * 1.4f) * 0.05f
      isRecoveringCry -> 0.06f
      isDancing -> sin(waveCyclePhase * 1.3f) * 0.11f
      isScanning -> -0.08f
      reaction == AvatarReaction.SURPRISED -> -0.14f
      reaction == AvatarReaction.LAUGHING -> -0.08f + abs(sin(waveCyclePhase)) * 0.10f
      isHappyWave || reaction == AvatarReaction.PEACE_POSE || reaction == AvatarReaction.THUMBS_UP_CHEER -> 0.11f
      robotState == RobotState.LISTENING ->
        0.07f +
          sin(listenNodPhase) * 0.04f +
          if (activeListeningNod) sin(listenNodPhase * 3f) * 0.09f else 0f
      robotState == RobotState.THINKING -> -0.12f
      robotState == RobotState.SPEAKING ->
        when (tutorExpression) {
          TutorExpression.EXCITED -> -0.05f + sin(speakingGesturePhase * 1.6f) * (0.04f + 0.08f * smoothAmp)
          TutorExpression.EMPATHETIC, TutorExpression.AFFECTIONATE -> 0.06f + sin(speakingGesturePhase) * 0.04f
          TutorExpression.THOUGHTFUL -> -0.07f + sin(speakingGesturePhase) * 0.03f
          else -> sin(speakingGesturePhase * 1.4f) * (0.03f + 0.06f * smoothAmp)
        }
      robotState == RobotState.IDLE ->
        when {
          tutorExpression == TutorExpression.CURIOUS -> -0.04f + floatCycle * 0.04f
          tutorExpression == TutorExpression.EMPATHETIC -> 0.06f + floatCycle * 0.03f
          idleMood == IdleHumanMood.PATIENT_WATCHING -> 0.16f + floatCycle * 0.02f
          idleMood == IdleHumanMood.THOUGHTFUL_CHIN_REST -> -0.11f + floatCycle * 0.03f
          idleMood == IdleHumanMood.CURIOUS_GLANCE -> -0.04f + floatCycle * 0.04f
          else -> floatCycle * 0.05f
        }
      else -> floatCycle * 0.04f
    }

  val targetRollDeg =
    when {
      isCrying -> -7.0f + sin(shiversPhase) * 4.5f
      isRecoveringCry -> 3.5f
      isDancing -> sin(waveCyclePhase * 0.65f) * 11f
      reaction == AvatarReaction.SALUTE -> -4.5f
      reaction == AvatarReaction.LAUGHING -> sin(waveCyclePhase) * 6.5f
      reaction == AvatarReaction.SURPRISED -> -4.0f
      reaction == AvatarReaction.SHY_POUT -> 8.0f
      isHappyWave || reaction == AvatarReaction.PEACE_POSE -> -5.5f
      robotState == RobotState.LISTENING -> -4.2f + sin(listenNodPhase) * 1.4f
      robotState == RobotState.THINKING -> 5.5f
      robotState == RobotState.SPEAKING ->
        when (tutorExpression) {
          TutorExpression.CURIOUS -> 7.5f + headMicroSway * 1.5f
          TutorExpression.PLAYFUL -> -6.5f + sin(speakingGesturePhase) * 2.5f
          TutorExpression.EMPATHETIC, TutorExpression.AFFECTIONATE -> -5.0f + headMicroSway * 1.5f
          TutorExpression.EXCITED -> sin(speakingGesturePhase) * 4.5f
          TutorExpression.THOUGHTFUL -> 4.0f
          else -> headMicroSway * 3.0f
        }
      robotState == RobotState.IDLE ->
        when {
          tutorExpression == TutorExpression.CURIOUS -> 7.0f + headMicroSway * 1.5f
          tutorExpression == TutorExpression.PLAYFUL -> -5.5f
          tutorExpression == TutorExpression.EMPATHETIC || tutorExpression == TutorExpression.AFFECTIONATE -> -4.5f
          idleMood == IdleHumanMood.CURIOUS_GLANCE -> 8.0f + headMicroSway * 1.5f
          idleMood == IdleHumanMood.THOUGHTFUL_CHIN_REST -> -4.5f
          idleMood == IdleHumanMood.PLAYFUL_WINK_SMILE -> -6.5f
          idleMood == IdleHumanMood.PATIENT_WATCHING -> 4.0f
          idleMood == IdleHumanMood.COACH_CLAP_ENCOURAGE -> sin(speakingGesturePhase) * 3.0f
          else -> headMicroSway * 2.5f
        }
      else -> headMicroSway * 2.5f
    }

  val yaw by
    animateFloatAsState(
      targetValue = (dragYaw + targetAutoYaw).coerceIn(-0.60f, 0.60f),
      animationSpec = spring(stiffness = 155f, dampingRatio = 0.75f),
      label = "yaw",
    )
  val pitch by
    animateFloatAsState(
      targetValue = (dragPitch + targetAutoPitch).coerceIn(-0.40f, 0.40f),
      animationSpec = spring(stiffness = 155f, dampingRatio = 0.75f),
      label = "pitch",
    )
  val rollDeg by
    animateFloatAsState(
      targetValue = targetRollDeg,
      animationSpec = spring(stiffness = 130f, dampingRatio = 0.75f),
      label = "roll",
    )

  val targetAntennaTilt =
    when {
      isCrying || reaction == AvatarReaction.SHY_POUT -> -22f
      reaction == AvatarReaction.SURPRISED || isScanning -> 16f
      isDancing -> sin(waveCyclePhase * 1.3f) * 16f
      robotState == RobotState.LISTENING || isUserTyping -> 10f
      robotState == RobotState.THINKING -> 6f + headMicroSway * 5f
      tutorExpression == TutorExpression.EXCITED -> 12f + headMicroSway * 4f
      tutorExpression == TutorExpression.CURIOUS -> 9f
      tutorExpression == TutorExpression.EMPATHETIC -> -6f
      else -> headMicroSway * 4f
    }
  val antennaTiltDeg by
    animateFloatAsState(
      targetValue = targetAntennaTilt,
      animationSpec = spring(stiffness = 200f, dampingRatio = 0.68f),
      label = "antenna_tilt",
    )

  // Clean, straight humanoid arm targets solved with 2-bone IK (arms hang naturally by sides ~1.36f below shoulderY)
  val baseLeftWristTarget =
    when {
      grabbedPart == GrabbedPart.LEFT_HAND -> draggedWristRel
      isCrying ->
        Offset(-0.48f + sin(shiversPhase) * 0.04f, -0.22f + cos(shiversPhase) * 0.03f)
      isRecoveringCry -> Offset(-1.14f, 1.34f)
      isDancing ->
        Offset(
          -1.46f + sin(waveCyclePhase * 0.8f) * 0.18f,
          0.52f - cos(waveCyclePhase * 1.6f) * 0.30f,
        )
      isScanning ->
        Offset(-1.46f, 0.82f + sin(speakingGesturePhase) * 0.12f)
      reaction == AvatarReaction.SALUTE ||
        reaction == AvatarReaction.PEACE_POSE ||
        reaction == AvatarReaction.THUMBS_UP_CHEER ||
        reaction == AvatarReaction.WAVE_WINK ||
        reaction == AvatarReaction.HIGH_FIVE_RIGHT -> Offset(-1.16f, 1.38f)
      reaction == AvatarReaction.SURPRISED -> Offset(-1.56f, -0.24f)
      reaction == AvatarReaction.LAUGHING ->
        Offset(-0.68f + sin(waveCyclePhase) * 0.08f, 1.04f - abs(cos(waveCyclePhase)) * 0.08f)
      reaction == AvatarReaction.SHY_POUT -> Offset(-0.34f, 1.08f)
      reaction == AvatarReaction.HEART_EYES -> Offset(-0.48f, 0.88f + floatCycle * 0.04f)
      reaction == AvatarReaction.DOUBLE_CHEER ->
        Offset(-1.54f - sin(waveCyclePhase) * 0.16f, -0.30f + cos(waveCyclePhase) * 0.08f)
      reaction == AvatarReaction.HIGH_FIVE_LEFT ->
        Offset(-1.56f - sin(waveCyclePhase) * 0.16f, -0.30f + cos(waveCyclePhase) * 0.08f)
      robotState == RobotState.SPEAKING ->
        when (tutorExpression) {
          TutorExpression.EXCITED ->
            Offset(
              -1.44f - cos(speakingGesturePhase) * (0.08f + smoothAmp * 0.12f),
              0.78f - sin(speakingGesturePhase * 1.2f) * (0.14f + smoothAmp * 0.16f),
            )
          else ->
            Offset(
              -1.20f - cos(speakingGesturePhase) * (0.06f + smoothAmp * 0.08f),
              1.26f - sin(speakingGesturePhase * 1.1f) * (0.08f + smoothAmp * 0.10f),
            )
        }
      robotState == RobotState.LISTENING ->
        Offset(-1.16f, 1.36f + sin(listenNodPhase) * 0.03f)
      robotState == RobotState.THINKING -> Offset(-1.16f, 1.38f)
      idleMood == IdleHumanMood.THOUGHTFUL_CHIN_REST -> Offset(-1.16f, 1.38f)
      idleMood == IdleHumanMood.RELAXED_STRETCH_SWAY ->
        Offset(-1.62f, 0.84f + floatCycle * 0.12f)
      idleMood == IdleHumanMood.COACH_CLAP_ENCOURAGE ->
        Offset(-0.42f - abs(sin(speakingGesturePhase * 1.4f)) * 0.16f, 0.90f)
      idleMood == IdleHumanMood.PATIENT_WATCHING -> Offset(-1.08f, 1.32f)
      else ->
        Offset(
          -1.16f + cos(headMicroSway * 1.4f) * 0.04f,
          1.38f + floatCycle * 0.04f,
        )
    }

  val baseRightWristTarget =
    when {
      grabbedPart == GrabbedPart.RIGHT_HAND -> draggedWristRel
      isCrying ->
        Offset(0.48f - sin(shiversPhase) * 0.04f, -0.22f + cos(shiversPhase) * 0.03f)
      isRecoveringCry -> Offset(1.16f, 1.14f + floatCycle * 0.04f)
      isDancing ->
        Offset(
          1.46f + sin(waveCyclePhase * 0.8f) * 0.18f,
          0.52f + cos(waveCyclePhase * 1.6f) * 0.30f,
        )
      isScanning ->
        Offset(1.46f, 0.82f - sin(speakingGesturePhase) * 0.12f)
      reaction == AvatarReaction.SALUTE -> Offset(0.84f, -0.64f)
      reaction == AvatarReaction.PEACE_POSE -> Offset(1.54f, -0.18f + floatCycle * 0.05f)
      reaction == AvatarReaction.THUMBS_UP_CHEER -> Offset(1.56f, -0.06f + floatCycle * 0.05f)
      reaction == AvatarReaction.SURPRISED -> Offset(1.56f, -0.24f)
      reaction == AvatarReaction.LAUGHING ->
        Offset(0.68f - sin(waveCyclePhase) * 0.08f, 1.04f - abs(cos(waveCyclePhase)) * 0.08f)
      reaction == AvatarReaction.SHY_POUT -> Offset(0.34f, 1.08f)
      reaction == AvatarReaction.HEART_EYES -> Offset(0.48f, 0.88f + floatCycle * 0.04f)
      reaction == AvatarReaction.HIGH_FIVE_LEFT -> Offset(1.16f, 1.38f)
      isHappyWave ->
        Offset(1.56f + sin(waveCyclePhase) * 0.18f, -0.32f + cos(waveCyclePhase) * 0.08f)
      robotState == RobotState.SPEAKING ->
        when (tutorExpression) {
          TutorExpression.EXCITED, TutorExpression.PLAYFUL ->
            Offset(
              1.46f + sin(speakingGesturePhase) * (0.10f + smoothAmp * 0.12f),
              0.72f - cos(speakingGesturePhase * 1.2f) * (0.18f + smoothAmp * 0.18f),
            )
          TutorExpression.ENCOURAGING ->
            Offset(
              1.50f + sin(speakingGesturePhase * 0.8f) * 0.06f,
              0.56f - smoothAmp * 0.24f,
            )
          TutorExpression.THOUGHTFUL ->
            Offset(
              1.38f + sin(speakingGesturePhase) * 0.08f,
              0.80f - cos(speakingGesturePhase) * 0.12f,
            )
          TutorExpression.EMPATHETIC, TutorExpression.AFFECTIONATE ->
            Offset(0.76f, 0.90f + floatCycle * 0.04f)
          TutorExpression.CURIOUS ->
            Offset(
              1.44f + sin(speakingGesturePhase * 0.9f) * 0.08f,
              0.92f - smoothAmp * 0.14f,
            )
          TutorExpression.WARM_SMILE ->
            Offset(
              1.34f + sin(speakingGesturePhase) * (0.08f + smoothAmp * 0.10f),
              1.04f - cos(speakingGesturePhase * 1.1f) * (0.14f + smoothAmp * 0.14f),
            )
        }
      robotState == RobotState.LISTENING ->
        Offset(1.18f, 1.32f - sin(listenNodPhase) * 0.04f)
      robotState == RobotState.THINKING || idleMood == IdleHumanMood.THOUGHTFUL_CHIN_REST ->
        Offset(0.46f, -0.18f + floatCycle * 0.03f)
      idleMood == IdleHumanMood.PLAYFUL_WINK_SMILE ->
        Offset(1.54f + sin(waveCyclePhase * 0.7f) * 0.10f, -0.20f)
      idleMood == IdleHumanMood.CURIOUS_GLANCE ->
        Offset(1.38f, 1.04f + floatCycle * 0.05f)
      idleMood == IdleHumanMood.RELAXED_STRETCH_SWAY ->
        Offset(1.62f, 0.84f - floatCycle * 0.12f)
      idleMood == IdleHumanMood.COACH_CLAP_ENCOURAGE ->
        Offset(0.42f + abs(sin(speakingGesturePhase * 1.4f)) * 0.16f, 0.90f)
      idleMood == IdleHumanMood.PATIENT_WATCHING -> Offset(1.08f, 1.32f)
      else ->
        Offset(
          1.16f - cos(headMicroSway * 1.4f) * 0.04f,
          1.38f - floatCycle * 0.04f,
        )
    }

  val leftWristRel by
    animateOffsetAsState(
      targetValue = baseLeftWristTarget,
      animationSpec =
        if (grabbedPart == GrabbedPart.LEFT_HAND) spring(stiffness = 1200f, dampingRatio = 0.85f)
        else spring(stiffness = 210f, dampingRatio = 0.72f),
      label = "left_wrist",
    )
  val rightWristRel by
    animateOffsetAsState(
      targetValue = baseRightWristTarget,
      animationSpec =
        if (grabbedPart == GrabbedPart.RIGHT_HAND) spring(stiffness = 1200f, dampingRatio = 0.85f)
        else spring(stiffness = 230f, dampingRatio = 0.70f),
      label = "right_wrist",
    )

  val tertiary = MaterialTheme.colorScheme.tertiary
  val isFemale = gender == TutorGender.FEMALE

  val signatureGlow =
    when {
      isCrying -> Color(0xFF60A5FA)
      isScanning -> Color(0xFF2DD4BF)
      isDancing -> Color(0xFFC084FC)
      reaction == AvatarReaction.HEART_EYES || tutorExpression == TutorExpression.AFFECTIONATE ->
        Color(0xFFF472B6)
      reaction == AvatarReaction.SHY_POUT -> Color(0xFFFB7185)
      reaction == AvatarReaction.SURPRISED || tutorExpression == TutorExpression.EXCITED ->
        Color(0xFF38BDF8)
      robotState == RobotState.IDLE -> if (isFemale) Color(0xFF38BDF8) else Color(0xFF22D3EE)
      robotState == RobotState.LISTENING -> Color(0xFF34D399)
      robotState == RobotState.THINKING -> tertiary
      else -> if (isFemale) Color(0xFF60A5FA) else Color(0xFF22D3EE)
    }
  val trimAccent =
    when {
      isCrying -> Color(0xFF38BDF8)
      isScanning -> Color(0xFF38BDF8)
      isDancing -> Color(0xFFF472B6)
      reaction == AvatarReaction.HEART_EYES || tutorExpression == TutorExpression.AFFECTIONATE ->
        Color(0xFFEC4899)
      tutorExpression == TutorExpression.EXCITED -> Color(0xFFFBBF24)
      isFemale -> Color(0xFFF472B6)
      else -> Color(0xFF818CF8)
    }

  Box(
    modifier =
      modifier
        .graphicsLayer {
          rotationY = dragYaw * 24f + targetAutoYaw * 12f
          rotationX = -dragPitch * 18f
          cameraDistance = 14f * density
        }
        .pointerInput(Unit) {
          detectTapGestures(
            onTap = { pos ->
              val r = touchGeom.headR.coerceAtLeast(30f)
              val distLeftHand = hypot(pos.x - touchGeom.leftWristPx.x, pos.y - touchGeom.leftWristPx.y)
              val distRightHand = hypot(pos.x - touchGeom.rightWristPx.x, pos.y - touchGeom.rightWristPx.y)
              val distHead = hypot(pos.x - touchGeom.cx, pos.y - touchGeom.cy)
              val distChestCore = hypot(pos.x - touchGeom.chestCorePx.x, pos.y - touchGeom.chestCorePx.y)

              when {
                distLeftHand <= r * 0.65f -> {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  reaction = AvatarReaction.HIGH_FIVE_LEFT
                  isWinking = true
                }
                distRightHand <= r * 0.65f -> {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  reaction = AvatarReaction.HIGH_FIVE_RIGHT
                  isWinking = true
                }
                distChestCore <= r * 0.45f -> {
                  // Tapping chest reactor launches holographic neural scan!
                  haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                  reaction = AvatarReaction.HOLO_SCAN
                  isWinking = false
                }
                distHead <= r * 1.05f -> {
                  // Gentle tap on head/face shows joyful / cool poses
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  val faceTapReactions =
                    listOf(
                      AvatarReaction.WAVE_WINK,
                      AvatarReaction.PEACE_POSE,
                      AvatarReaction.HEART_EYES,
                      AvatarReaction.THUMBS_UP_CHEER,
                      AvatarReaction.LAUGHING,
                    )
                  val picked = faceTapReactions[openTapIndex % faceTapReactions.size]
                  reaction = picked
                  isWinking = picked == AvatarReaction.WAVE_WINK
                  openTapIndex++
                }
                pos.y > touchGeom.cy + r * 0.80f && abs(pos.x - touchGeom.cx) <= r * 1.55f -> {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  val bodyReactions =
                    listOf(
                      AvatarReaction.ROBOT_DANCE,
                      AvatarReaction.SALUTE,
                      AvatarReaction.LAUGHING,
                      AvatarReaction.SURPRISED,
                      AvatarReaction.SHY_POUT,
                    )
                  val picked = bodyReactions[bodyTapIndex % bodyReactions.size]
                  reaction = picked
                  bodyTapIndex++
                  isWinking = picked == AvatarReaction.SALUTE
                }
                else -> {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  reaction =
                    if (openTapIndex % 2 == 0) AvatarReaction.WAVE_WINK
                    else AvatarReaction.DOUBLE_CHEER
                  isWinking = openTapIndex % 2 == 0
                  openTapIndex++
                }
              }
              reactionNonce++
            },
            onDoubleTap = { pos ->
              val r = touchGeom.headR.coerceAtLeast(30f)
              val distHead = hypot(pos.x - touchGeom.cx, pos.y - touchGeom.cy)
              if (distHead <= r * 1.10f) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                reaction = AvatarReaction.CRYING
                isWinking = false
              } else {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                reaction = AvatarReaction.ROBOT_DANCE
                isWinking = false
              }
              reactionNonce++
            },
          )
        }
        .pointerInput(Unit) {
          val fastSlapThresholdPx = 42.dp.toPx()
          detectDragGestures(
            onDragStart = { startOffset ->
              val r = touchGeom.headR.coerceAtLeast(30f)
              val distLeftHand =
                hypot(startOffset.x - touchGeom.leftWristPx.x, startOffset.y - touchGeom.leftWristPx.y)
              val distRightHand =
                hypot(startOffset.x - touchGeom.rightWristPx.x, startOffset.y - touchGeom.rightWristPx.y)
              slapTriggeredInDrag = false
              swipeAccumPx = 0f

              grabbedPart =
                when {
                  distLeftHand <= r * 0.78f -> {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    draggedWristRel =
                      Offset(
                        ((startOffset.x - touchGeom.cx) / r).coerceIn(-2.2f, 2.2f),
                        ((startOffset.y - touchGeom.shoulderY) / r).coerceIn(-1.6f, 2.0f),
                      )
                    GrabbedPart.LEFT_HAND
                  }
                  distRightHand <= r * 0.78f -> {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    draggedWristRel =
                      Offset(
                        ((startOffset.x - touchGeom.cx) / r).coerceIn(-2.2f, 2.2f),
                        ((startOffset.y - touchGeom.shoulderY) / r).coerceIn(-1.6f, 2.0f),
                      )
                    GrabbedPart.RIGHT_HAND
                  }
                  else -> {
                    dragStartedNearFace =
                      hypot(startOffset.x - touchGeom.cx, startOffset.y - touchGeom.cy) <= r * 0.98f
                    GrabbedPart.BODY_OR_HEAD
                  }
                }
            },
            onDragEnd = {
              grabbedPart = GrabbedPart.NONE
              dragYaw = 0f
              dragPitch = 0f
            },
            onDragCancel = {
              grabbedPart = GrabbedPart.NONE
              dragYaw = 0f
              dragPitch = 0f
            },
          ) { change, dragAmount ->
            change.consume()
            val r = touchGeom.headR.coerceAtLeast(30f)
            when (grabbedPart) {
              GrabbedPart.LEFT_HAND,
              GrabbedPart.RIGHT_HAND -> {
                draggedWristRel =
                  Offset(
                    ((change.position.x - touchGeom.cx) / r).coerceIn(-2.2f, 2.2f),
                    ((change.position.y - touchGeom.shoulderY) / r).coerceIn(-1.6f, 2.0f),
                  )
              }
              GrabbedPart.BODY_OR_HEAD,
              GrabbedPart.NONE -> {
                dragYaw = (dragYaw + dragAmount.x / 160f).coerceIn(-0.55f, 0.55f)
                dragPitch = (dragPitch + dragAmount.y / 160f).coerceIn(-0.36f, 0.36f)
                swipeAccumPx += hypot(dragAmount.x, dragAmount.y)
                val stepSpeed = hypot(dragAmount.x, dragAmount.y)
                if (
                  !slapTriggeredInDrag &&
                    dragStartedNearFace &&
                    stepSpeed > fastSlapThresholdPx &&
                    abs(dragAmount.x) > abs(dragAmount.y) * 1.15f &&
                    swipeAccumPx > r * 1.25f
                ) {
                  slapTriggeredInDrag = true
                  haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                  reaction = AvatarReaction.CRYING
                  reactionNonce++
                }
              }
            }
          }
        }
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width
      val h = size.height
      val cryShiverX = if (isCrying) sin(shiversPhase * 1.8f) * 2.5.dp.toPx() else 0f
      val danceBounceY = if (isDancing) -abs(sin(waveCyclePhase * 0.9f)) * 4.dp.toPx() else 0f
      val cx = w / 2f + cryShiverX
      val cy = h * 0.295f + floatCycle * (h * 0.011f) + danceBounceY
      val headR = minOf(w, h) * 0.198f
      touchGeom.cx = cx
      touchGeom.cy = cy
      touchGeom.headR = headR

      // 1. Deep Futuristic Studio Aura & Hologram Pedestal + Gyro HUD Rings
      drawCircle(
        brush =
          Brush.radialGradient(
            colors =
              listOf(
                signatureGlow.copy(alpha = 0.34f + smoothAmp * 0.22f),
                trimAccent.copy(alpha = 0.16f),
                Color.Transparent,
              ),
            center = Offset(cx, cy + headR * 0.35f),
            radius = headR * 2.45f,
          ),
        radius = headR * 2.45f,
        center = Offset(cx, cy + headR * 0.35f),
      )

      drawHologramPedestalAndParticles(
        cx = cx,
        bottomY = h * 0.95f,
        headR = headR,
        orbitPhase = orbitPhase,
        glowColor = signatureGlow,
        accentColor = trimAccent,
        smoothAmp = smoothAmp,
        isDancing = isDancing,
      )

      drawHolographicTelemetryHud(
        cx = cx,
        cy = cy,
        headR = headR,
        orbitPhase = orbitPhase,
        glowColor = signatureGlow,
        accentColor = trimAccent,
        robotState = robotState,
        reaction = reaction,
        smoothAmp = smoothAmp,
      )

      val px = yaw * headR * 0.40f
      val py = pitch * headR * 0.28f
      val headCenterX = cx + px * 0.22f
      val headCenterY = cy + py * 0.22f

      // 2. Female holographic hair wings behind head
      if (isFemale) {
        drawMechaHairBack(
          cx = headCenterX,
          cy = headCenterY,
          headR = headR,
          glowColor = signatureGlow,
          accentColor = trimAccent,
        )
      }

      val breathOffset = floatCycle * headR * 0.018f
      val neckTop = cy + headR * 0.78f
      val neckH = headR * 0.28f
      val shoulderY = neckTop + neckH * 0.72f + breathOffset
      touchGeom.shoulderY = shoulderY

      // 3. Glossy Pearl-Titanium Torso, Waist Pistons, & Rotating Arc-Reactor Core
      touchGeom.chestCorePx =
        drawMechaTorsoAndNeck(
          cx = cx,
          neckTop = neckTop,
          neckH = neckH,
          shoulderY = shoulderY,
          headR = headR,
          yaw = yaw,
          pitch = pitch,
          orbitPhase = orbitPhase,
          isFemale = isFemale,
          glowColor = signatureGlow,
          accentColor = trimAccent,
          smoothAmp = smoothAmp,
          isScanning = isScanning,
        )

      // 4. Sculpted 3D Helmet Head, Cyber-Antennae, HUD Visor & Expressive Face
      rotate(degrees = rollDeg, pivot = Offset(cx, cy)) {
        drawCyberAntennae(
          headCx = headCenterX,
          headCy = headCenterY,
          headR = headR,
          tiltDeg = antennaTiltDeg,
          glowColor = signatureGlow,
          accentColor = trimAccent,
          smoothAmp = smoothAmp,
          isFemale = isFemale,
          isActivePulse =
            robotState != RobotState.IDLE || isScanning || isDancing || isUserTyping,
        )

        if (yaw > 0.04f) {
          drawFuturisticEarPod(
            cx = cx - headR * 0.94f + px * 0.20f,
            cy = cy + headR * 0.04f + py * 0.32f,
            r = headR * 0.27f,
            depthScale = (1f - yaw * 0.42f).coerceIn(0.52f, 1f),
            glowColor = signatureGlow,
            accentColor = trimAccent,
            smoothAmp = smoothAmp,
          )
        } else if (yaw < -0.04f) {
          drawFuturisticEarPod(
            cx = cx + headR * 0.94f + px * 0.20f,
            cy = cy + headR * 0.04f + py * 0.32f,
            r = headR * 0.27f,
            depthScale = (1f + yaw * 0.42f).coerceIn(0.52f, 1f),
            glowColor = signatureGlow,
            accentColor = trimAccent,
            smoothAmp = smoothAmp,
          )
        }

        val shellPath = buildRobotShellPath(headCenterX, headCenterY, headR, isFemale)

        drawOval(
          brush = Brush.radialGradient(listOf(Color(0x99020617), Color.Transparent)),
          topLeft = Offset(headCenterX - headR * 0.52f, headCenterY + headR * 0.80f),
          size = Size(headR * 1.04f, headR * 0.28f),
        )

        drawPath(
          path = shellPath,
          brush =
            Brush.radialGradient(
              colors =
                if (isFemale) {
                  listOf(
                    Color(0xFFFFFFFF),
                    Color(0xFFF1F5F9),
                    Color(0xFFCBD5E1),
                    Color(0xFF64748B),
                  )
                } else {
                  listOf(
                    Color(0xFFF8FAFC),
                    Color(0xFFE2E8F0),
                    Color(0xFF94A3B8),
                    Color(0xFF475569),
                  )
                },
              center =
                Offset(
                  headCenterX - headR * 0.28f + px * 0.45f,
                  headCenterY - headR * 0.42f + py * 0.45f,
                ),
              radius = headR * 1.65f,
            ),
        )

        clipPath(shellPath) {
          drawRobotCrownCrest(
            cx = headCenterX,
            cy = headCenterY,
            headR = headR,
            isFemale = isFemale,
            glowColor = signatureGlow,
            accentColor = trimAccent,
          )
        }

        drawPath(
          path = shellPath,
          brush =
            Brush.linearGradient(
              listOf(
                Color.White.copy(alpha = 0.78f),
                signatureGlow.copy(alpha = 0.55f),
                trimAccent.copy(alpha = 0.42f),
              )
            ),
          style = Stroke(width = 1.6.dp.toPx()),
        )

        val visorCx = headCenterX + px * 0.52f
        val visorCy = headCenterY + py * 0.46f + headR * 0.08f
        val visorPath = buildVisorPath(visorCx, visorCy, headR, isFemale)

        drawPath(
          path = visorPath,
          brush =
            Brush.radialGradient(
              colors = listOf(Color(0xFF132240), Color(0xFF091124), Color(0xFF030712)),
              center = Offset(visorCx - headR * 0.15f, visorCy - headR * 0.22f),
              radius = headR * 1.05f,
            ),
        )

        drawPath(
          path = visorPath,
          brush =
            Brush.linearGradient(
              listOf(
                signatureGlow.copy(alpha = 0.78f),
                trimAccent.copy(alpha = 0.50f),
                signatureGlow.copy(alpha = 0.78f),
              )
            ),
          style = Stroke(width = 2.0.dp.toPx()),
        )

        clipPath(visorPath) {
          drawVisorMatrixOverlay(
            visorCx = visorCx,
            visorCy = visorCy,
            headR = headR,
            glowColor = signatureGlow,
            robotState = robotState,
            isScanning = isScanning,
          )
          drawArc(
            brush =
              Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.30f), Color.Transparent)
              ),
            startAngle = 195f,
            sweepAngle = 135f,
            useCenter = false,
            topLeft = Offset(visorCx - headR * 0.70f, visorCy - headR * 0.56f),
            size = Size(headR * 1.40f, headR * 0.65f),
            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
          )
        }

        if (yaw <= 0.04f) {
          drawFuturisticEarPod(
            cx = headCenterX - headR * 0.94f,
            cy = cy + headR * 0.04f + py * 0.32f,
            r = headR * 0.27f,
            depthScale = (1f + (-yaw) * 0.12f).coerceIn(0.86f, 1.12f),
            glowColor = signatureGlow,
            accentColor = trimAccent,
            smoothAmp = smoothAmp,
          )
        }
        if (yaw >= -0.04f) {
          drawFuturisticEarPod(
            cx = headCenterX + headR * 0.94f,
            cy = cy + headR * 0.04f + py * 0.32f,
            r = headR * 0.27f,
            depthScale = (1f + yaw * 0.12f).coerceIn(0.86f, 1.12f),
            glowColor = signatureGlow,
            accentColor = trimAccent,
            smoothAmp = smoothAmp,
          )
        }

        val faceCx = visorCx + px * 0.18f
        val faceCy = visorCy
        val gazeX = (px * 0.10f) + animSaccadeX * headR
        val gazeY = (py * 0.08f) + animSaccadeY * headR
        val eyeSpacing = headR * 0.31f
        val eyeY = faceCy - headR * 0.08f

        val blushAlpha =
          when {
            reaction == AvatarReaction.SHY_POUT || reaction == AvatarReaction.HEART_EYES -> 0.56f
            tutorExpression == TutorExpression.AFFECTIONATE -> 0.44f
            tutorExpression == TutorExpression.EXCITED -> 0.38f + smoothAmp * 0.12f
            isCrying -> 0.38f
            isHappyWave || isDancing || reaction == AvatarReaction.LAUGHING -> 0.46f
            robotState == RobotState.SPEAKING -> 0.28f + smoothAmp * 0.14f
            robotState == RobotState.LISTENING -> 0.24f
            else -> if (isFemale) 0.20f else 0.12f
          }
        val blushColor =
          when {
            reaction == AvatarReaction.SHY_POUT ||
              reaction == AvatarReaction.HEART_EYES ||
              tutorExpression == TutorExpression.AFFECTIONATE -> Color(0xFFFB7185)
            isFemale -> Color(0xFFF472B6)
            else -> signatureGlow
          }
        drawCircle(
          brush = Brush.radialGradient(listOf(blushColor.copy(alpha = blushAlpha), Color.Transparent)),
          radius = headR * 0.20f,
          center = Offset(faceCx - headR * 0.44f, faceCy + headR * 0.14f),
        )
        drawCircle(
          brush = Brush.radialGradient(listOf(blushColor.copy(alpha = blushAlpha), Color.Transparent)),
          radius = headR * 0.20f,
          center = Offset(faceCx + headR * 0.44f, faceCy + headR * 0.14f),
        )

        drawLuminousBrows(
          faceCx = faceCx,
          eyeY = eyeY,
          eyeSpacing = eyeSpacing,
          headR = headR,
          robotState = robotState,
          idleMood = idleMood,
          tutorExpression = tutorExpression,
          reaction = reaction,
          smoothAmp = smoothAmp,
          isFemale = isFemale,
          glowColor = signatureGlow,
        )

        val isSmilingEyes =
          isHappyWave ||
            reaction == AvatarReaction.LAUGHING ||
            reaction == AvatarReaction.CRYING_RECOVER ||
            reaction == AvatarReaction.PEACE_POSE ||
            reaction == AvatarReaction.THUMBS_UP_CHEER ||
            robotState == RobotState.LISTENING ||
            (robotState == RobotState.SPEAKING &&
              (tutorExpression == TutorExpression.WARM_SMILE ||
                tutorExpression == TutorExpression.ENCOURAGING ||
                tutorExpression == TutorExpression.EXCITED ||
                tutorExpression == TutorExpression.PLAYFUL ||
                tutorExpression == TutorExpression.AFFECTIONATE)) ||
            (robotState == RobotState.IDLE &&
              (tutorExpression == TutorExpression.EXCITED ||
                tutorExpression == TutorExpression.ENCOURAGING ||
                tutorExpression == TutorExpression.PLAYFUL ||
                tutorExpression == TutorExpression.AFFECTIONATE ||
                idleMood == IdleHumanMood.PLAYFUL_WINK_SMILE ||
                idleMood == IdleHumanMood.PATIENT_WATCHING))

        drawSoulfulRobotEye(
          center = Offset(faceCx - eyeSpacing, eyeY),
          eyeR = headR * 0.175f,
          blinkScale = leftBlinkScale,
          gazeOffset = Offset(gazeX, gazeY),
          glowColor = signatureGlow,
          accentColor = trimAccent,
          isSmiling = isSmilingEyes,
          tutorExpression = tutorExpression,
          reaction = reaction,
          isFemale = isFemale,
          isLeftEye = true,
        )
        drawSoulfulRobotEye(
          center = Offset(faceCx + eyeSpacing, eyeY),
          eyeR = headR * 0.175f,
          blinkScale = rightBlinkScale,
          gazeOffset = Offset(gazeX, gazeY),
          glowColor = signatureGlow,
          accentColor = trimAccent,
          isSmiling = isSmilingEyes,
          tutorExpression = tutorExpression,
          reaction = reaction,
          isFemale = isFemale,
          isLeftEye = false,
        )

        if (isCrying || isRecoveringCry) {
          drawCryingTears(
            faceCx = faceCx,
            eyeY = eyeY,
            eyeSpacing = eyeSpacing,
            headR = headR,
            dropProgress = tearDropFall,
            isRecovering = isRecoveringCry,
          )
        }

        if (reaction == AvatarReaction.HEART_EYES) {
          drawFloatingReactionHearts(
            cx = faceCx,
            topY = faceCy - headR * 0.65f,
            headR = headR,
            phase = tearDropFall,
          )
        } else if (reaction == AvatarReaction.SURPRISED) {
          drawSurpriseSparks(cx = faceCx, topY = faceCy - headR * 0.72f, headR = headR)
        } else if (isDancing) {
          drawDanceNotes(
            cx = faceCx,
            topY = faceCy - headR * 0.76f,
            headR = headR,
            phase = tearDropFall,
            color = signatureGlow,
          )
        }

        drawLuminousMouth(
          center = Offset(faceCx, faceCy + headR * 0.27f),
          headR = headR,
          robotState = robotState,
          idleMood = idleMood,
          tutorExpression = tutorExpression,
          reaction = reaction,
          smoothAmp = smoothAmp,
          visemePhase = speakingGesturePhase,
          shiverPhase = shiversPhase,
          glowColor = signatureGlow,
          accentColor = trimAccent,
        )
      }

      // 5. Sculpted 3D Bionic Arms & Articulated Hands solved with Two-Bone Inverse Kinematics
      val shoulderAnchorOffset = yaw * headR * 0.12f
      val leftShoulder =
        Offset(
          cx - headR * (if (isFemale) 1.00f else 1.10f) + shoulderAnchorOffset,
          shoulderY + headR * 0.22f,
        )
      val rightShoulder =
        Offset(
          cx + headR * (if (isFemale) 1.00f else 1.10f) + shoulderAnchorOffset,
          shoulderY + headR * 0.22f,
        )

      val desiredLeftWrist =
        Offset(cx + leftWristRel.x * headR + px * 0.14f, shoulderY + leftWristRel.y * headR)
      val desiredRightWrist =
        Offset(cx + rightWristRel.x * headR + px * 0.14f, shoulderY + rightWristRel.y * headR)

      val upperArmLen = headR * 0.64f
      val forearmLen = headR * 0.62f
      val (leftElbow, leftWrist) =
        solveTwoBoneArmIK(
          shoulder = leftShoulder,
          targetWrist = desiredLeftWrist,
          upperLen = upperArmLen,
          foreLen = forearmLen,
          isRightSide = false,
        )
      val (rightElbow, rightWrist) =
        solveTwoBoneArmIK(
          shoulder = rightShoulder,
          targetWrist = desiredRightWrist,
          upperLen = upperArmLen,
          foreLen = forearmLen,
          isRightSide = true,
        )

      touchGeom.leftWristPx = leftWrist
      touchGeom.rightWristPx = rightWrist

      val armWidth = headR * (if (isFemale) 0.21f else 0.24f)

      val leftSpeakingFingerPulse =
        if (robotState == RobotState.SPEAKING)
          (0.42f + smoothAmp * 0.44f + sin(speakingGesturePhase) * 0.10f).coerceIn(0.25f, 1f)
        else 0.30f
      val rightSpeakingFingerPulse =
        if (robotState == RobotState.SPEAKING)
          (0.50f + smoothAmp * 0.46f + cos(speakingGesturePhase) * 0.12f).coerceIn(0.25f, 1f)
        else 0.32f

      val rightGesturePose =
        when {
          isHappyWave || isDancing -> HandGesturePose.OPEN_WAVE
          reaction == AvatarReaction.SALUTE -> HandGesturePose.SALUTE_FLAT
          reaction == AvatarReaction.PEACE_POSE -> HandGesturePose.PEACE_SIGN
          reaction == AvatarReaction.THUMBS_UP_CHEER -> HandGesturePose.THUMBS_UP
          robotState == RobotState.THINKING ||
            (robotState == RobotState.IDLE && idleMood == IdleHumanMood.THOUGHTFUL_CHIN_REST) ->
            HandGesturePose.THINKING_CHIN
          robotState == RobotState.SPEAKING && tutorExpression == TutorExpression.ENCOURAGING ->
            HandGesturePose.THUMBS_UP
          robotState == RobotState.SPEAKING &&
            (tutorExpression == TutorExpression.THOUGHTFUL || smoothAmp > 0.48f) ->
            HandGesturePose.POINT_EXPLAIN
          robotState == RobotState.SPEAKING && tutorExpression == TutorExpression.EXCITED ->
            HandGesturePose.OPEN_WAVE
          else -> HandGesturePose.NATURAL_RELAXED
        }

      val leftGesturePose =
        when {
          isDoubleCheerTap || reaction == AvatarReaction.HIGH_FIVE_LEFT || isDancing ->
            HandGesturePose.OPEN_WAVE
          robotState == RobotState.SPEAKING && tutorExpression == TutorExpression.EXCITED ->
            HandGesturePose.OPEN_WAVE
          else -> HandGesturePose.NATURAL_RELAXED
        }

      drawSculptedBionicArmAndHand(
        shoulder = leftShoulder,
        elbow = leftElbow,
        wrist = leftWrist,
        armWidth = armWidth,
        headR = headR,
        isRightSide = false,
        glowColor = signatureGlow,
        accentColor = trimAccent,
        fingerSpread =
          when {
            grabbedPart == GrabbedPart.LEFT_HAND -> 0.75f
            isCrying -> 0.22f
            isDoubleCheerTap ||
              reaction == AvatarReaction.HIGH_FIVE_LEFT ||
              reaction == AvatarReaction.SURPRISED -> 0.96f
            reaction == AvatarReaction.LAUGHING || isDancing -> 0.85f
            robotState == RobotState.SPEAKING -> leftSpeakingFingerPulse
            robotState == RobotState.LISTENING -> 0.42f
            idleMood == IdleHumanMood.RELAXED_STRETCH_SWAY -> 0.72f
            else -> 0.34f + floatCycle * 0.06f
          },
        gesturePose = leftGesturePose,
        waveTiltDeg =
          when {
            isDoubleCheerTap || reaction == AvatarReaction.HIGH_FIVE_LEFT -> -sin(waveCyclePhase) * 20f
            isDancing -> -sin(waveCyclePhase * 1.1f) * 22f
            isCrying -> sin(shiversPhase) * 9f
            robotState == RobotState.SPEAKING -> cos(speakingGesturePhase * 1.3f) * (6f + smoothAmp * 12f)
            idleMood == IdleHumanMood.COACH_CLAP_ENCOURAGE -> sin(speakingGesturePhase * 1.4f) * 12f
            else -> floatCycle * 4f
          },
      )

      drawSculptedBionicArmAndHand(
        shoulder = rightShoulder,
        elbow = rightElbow,
        wrist = rightWrist,
        armWidth = armWidth,
        headR = headR,
        isRightSide = true,
        glowColor = signatureGlow,
        accentColor = trimAccent,
        fingerSpread =
          when {
            grabbedPart == GrabbedPart.RIGHT_HAND -> 0.75f
            isCrying -> 0.22f
            isHappyWave || reaction == AvatarReaction.SURPRISED -> 0.96f
            reaction == AvatarReaction.LAUGHING || isDancing -> 0.85f
            robotState == RobotState.SPEAKING -> rightSpeakingFingerPulse
            robotState == RobotState.LISTENING -> 0.48f
            robotState == RobotState.THINKING ||
              (robotState == RobotState.IDLE && idleMood == IdleHumanMood.THOUGHTFUL_CHIN_REST) ->
              0.14f
            idleMood == IdleHumanMood.CURIOUS_GLANCE -> 0.78f
            idleMood == IdleHumanMood.RELAXED_STRETCH_SWAY -> 0.72f
            else -> 0.34f - floatCycle * 0.06f
          },
        gesturePose = rightGesturePose,
        waveTiltDeg =
          when {
            isHappyWave -> sin(waveCyclePhase) * 22f
            isDancing -> sin(waveCyclePhase * 1.1f) * 22f
            reaction == AvatarReaction.SALUTE -> -18f
            isCrying -> -sin(shiversPhase) * 9f
            robotState == RobotState.SPEAKING -> -sin(speakingGesturePhase * 1.3f) * (8f + smoothAmp * 15f)
            idleMood == IdleHumanMood.PLAYFUL_WINK_SMILE -> sin(waveCyclePhase * 0.8f) * 14f
            idleMood == IdleHumanMood.CURIOUS_GLANCE -> 14f
            idleMood == IdleHumanMood.COACH_CLAP_ENCOURAGE -> -sin(speakingGesturePhase * 1.4f) * 12f
            else -> -floatCycle * 4f
          },
      )
    }
  }
}
