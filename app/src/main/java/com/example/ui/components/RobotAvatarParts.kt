package com.example.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.example.data.RobotState
import com.example.data.TutorExpression
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class IdleHumanMood {
  WARM_ATTENTIVE,
  CURIOUS_GLANCE,
  THOUGHTFUL_CHIN_REST,
  PLAYFUL_WINK_SMILE,
  RELAXED_STRETCH_SWAY,
  COACH_CLAP_ENCOURAGE,
  PATIENT_WATCHING,
}

enum class AvatarReaction {
  NONE,
  WAVE_WINK,
  DOUBLE_CHEER,
  HIGH_FIVE_LEFT,
  HIGH_FIVE_RIGHT,
  CRYING,
  CRYING_RECOVER,
  LAUGHING,
  SURPRISED,
  SHY_POUT,
  HEART_EYES,
  ROBOT_DANCE,
  HOLO_SCAN,
  SALUTE,
  PEACE_POSE,
  THUMBS_UP_CHEER,
}

internal enum class HandGesturePose {
  NATURAL_RELAXED,
  OPEN_WAVE,
  THINKING_CHIN,
  PEACE_SIGN,
  THUMBS_UP,
  SALUTE_FLAT,
  POINT_EXPLAIN,
}

internal fun solveTwoBoneArmIK(
  shoulder: Offset,
  targetWrist: Offset,
  upperLen: Float,
  foreLen: Float,
  isRightSide: Boolean,
): Pair<Offset, Offset> {
  val dx = targetWrist.x - shoulder.x
  val dy = targetWrist.y - shoulder.y
  val rawDist = hypot(dx, dy).coerceAtLeast(1f)
  val minDist = maxOf(abs(upperLen - foreLen) + 4f, (upperLen + foreLen) * 0.34f)
  val maxDist = (upperLen + foreLen) * 0.992f
  val clampedDist = rawDist.coerceIn(minDist, maxDist)

  val ux = dx / rawDist
  val uy = dy / rawDist
  val actualWrist = Offset(shoulder.x + ux * clampedDist, shoulder.y + uy * clampedDist)

  val cosAngle =
    ((upperLen * upperLen + clampedDist * clampedDist - foreLen * foreLen) /
        (2f * upperLen * clampedDist))
      .coerceIn(-1f, 1f)
  val proj = upperLen * cosAngle
  val height = sqrt((upperLen * upperLen - proj * proj).coerceAtLeast(0f))

  // Anatomical outward-downward elbow bend so arms extend smoothly and never fold awkwardly
  val hint = Offset(if (isRightSide) 1f else -1f, 0.28f)
  val n1 = Offset(-uy, ux)
  val n2 = Offset(uy, -ux)
  val bendNormal = if (n1.x * hint.x + n1.y * hint.y >= n2.x * hint.x + n2.y * hint.y) n1 else n2

  val elbow =
    Offset(
      shoulder.x + ux * proj + bendNormal.x * height,
      shoulder.y + uy * proj + bendNormal.y * height,
    )
  return elbow to actualWrist
}

internal fun DrawScope.drawHologramPedestalAndParticles(
  cx: Float,
  bottomY: Float,
  headR: Float,
  orbitPhase: Float,
  glowColor: Color,
  accentColor: Color,
  smoothAmp: Float,
  isDancing: Boolean,
) {
  // Subtle perspective holographic thruster pad below waist
  drawOval(
    brush =
      Brush.radialGradient(
        colors = listOf(glowColor.copy(alpha = 0.30f + smoothAmp * 0.18f), Color.Transparent),
        center = Offset(cx, bottomY - headR * 0.12f),
        radius = headR * 1.72f,
      ),
    topLeft = Offset(cx - headR * 1.55f, bottomY - headR * 0.38f),
    size = Size(headR * 3.10f, headR * 0.50f),
  )
  drawOval(
    color = glowColor.copy(alpha = 0.45f),
    topLeft = Offset(cx - headR * 1.24f, bottomY - headR * 0.30f),
    size = Size(headR * 2.48f, headR * 0.34f),
    style = Stroke(width = 1.4.dp.toPx()),
  )
  drawOval(
    color = accentColor.copy(alpha = 0.32f),
    topLeft = Offset(cx - headR * 0.85f, bottomY - headR * 0.22f),
    size = Size(headR * 1.70f, headR * 0.20f),
    style =
      Stroke(
        width = 1.0.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), orbitPhase * 0.5f),
      ),
  )

  // Floating subtle orbital light particles around companion
  val phaseRad = Math.toRadians(orbitPhase.toDouble()).toFloat()
  val particles =
    listOf(
      Triple(-1.55f, -0.58f, 0f),
      Triple(1.58f, -0.38f, 1.6f),
      Triple(-1.46f, 0.44f, 3.1f),
      Triple(1.50f, 0.62f, 4.7f),
      Triple(0f, -1.65f, 2.4f),
    )
  particles.forEachIndexed { idx, (ox, oy, offsetPhase) ->
    val ampBoost = if (isDancing) 0.16f else 0.08f
    val pCenter =
      Offset(
        cx + ox * headR + cos(phaseRad + offsetPhase) * headR * ampBoost,
        bottomY - headR * 1.70f + oy * headR + sin(phaseRad + offsetPhase) * headR * 0.12f,
      )
    val dotColor = if (idx % 2 == 0) glowColor else accentColor
    drawCircle(
      color = dotColor.copy(alpha = 0.70f),
      radius = (if (idx % 2 == 0) 2.2f else 1.7f).dp.toPx(),
      center = pCenter,
    )
  }
}

internal fun DrawScope.drawHolographicTelemetryHud(
  cx: Float,
  cy: Float,
  headR: Float,
  orbitPhase: Float,
  glowColor: Color,
  accentColor: Color,
  robotState: RobotState,
  reaction: AvatarReaction,
  smoothAmp: Float,
) {
  val isScanning = reaction == AvatarReaction.HOLO_SCAN
  val isThinking = robotState == RobotState.THINKING
  val isActiveVoice = robotState == RobotState.LISTENING || robotState == RobotState.SPEAKING

  // Outer rotating precision gyroscope ring behind head
  rotate(degrees = orbitPhase * 0.35f, pivot = Offset(cx, cy)) {
    drawArc(
      color = glowColor.copy(alpha = if (isScanning || isThinking) 0.50f else 0.16f),
      startAngle = 18f,
      sweepAngle = 56f,
      useCenter = false,
      topLeft = Offset(cx - headR * 1.48f, cy - headR * 1.48f),
      size = Size(headR * 2.96f, headR * 2.96f),
      style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
    )
    drawArc(
      color = accentColor.copy(alpha = if (isScanning || isThinking) 0.45f else 0.14f),
      startAngle = 198f,
      sweepAngle = 56f,
      useCenter = false,
      topLeft = Offset(cx - headR * 1.48f, cy - headR * 1.48f),
      size = Size(headR * 2.96f, headR * 2.96f),
      style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
    )
  }

  // Counter-rotating dashed telemetry ring when Thinking, Listening, Speaking, or Scanning
  if (isScanning || isThinking || isActiveVoice) {
    val dashAlpha =
      when {
        isScanning -> 0.72f
        isThinking -> 0.62f
        else -> 0.24f + smoothAmp * 0.38f
      }
    rotate(degrees = -orbitPhase * 0.6f, pivot = Offset(cx, cy)) {
      drawCircle(
        color = glowColor.copy(alpha = dashAlpha),
        radius = headR * (if (isScanning) 1.58f else 1.38f + smoothAmp * 0.08f),
        center = Offset(cx, cy),
        style =
          Stroke(
            width = if (isScanning) 2.2.dp.toPx() else 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f),
          ),
      )
    }
  }

  // Active holographic laser sweep plane during HOLO_SCAN
  if (isScanning) {
    val scanNorm = (sin(Math.toRadians(orbitPhase.toDouble() * 2.0)).toFloat() + 1f) / 2f
    val scanY = cy - headR * 1.15f + scanNorm * headR * 2.65f
    drawLine(
      brush =
        Brush.horizontalGradient(
          listOf(Color.Transparent, glowColor, Color.White, glowColor, Color.Transparent),
          startX = cx - headR * 1.45f,
          endX = cx + headR * 1.45f,
        ),
      start = Offset(cx - headR * 1.45f, scanY),
      end = Offset(cx + headR * 1.45f, scanY),
      strokeWidth = 2.4.dp.toPx(),
      cap = StrokeCap.Round,
    )
  }
}

internal fun DrawScope.drawCyberAntennae(
  headCx: Float,
  headCy: Float,
  headR: Float,
  tiltDeg: Float,
  glowColor: Color,
  accentColor: Color,
  smoothAmp: Float,
  isFemale: Boolean,
  isActivePulse: Boolean,
) {
  listOf(-1f, 1f).forEach { side ->
    val base = Offset(headCx + side * headR * 0.92f, headCy - headR * 0.16f)
    rotate(degrees = side * tiltDeg, pivot = base) {
      val tipX = base.x + side * headR * (if (isFemale) 0.14f else 0.10f)
      val tipY = base.y - headR * (if (isFemale) 0.62f else 0.56f)
      val finPath =
        Path().apply {
          moveTo(base.x - side * headR * 0.04f, base.y + headR * 0.06f)
          lineTo(base.x + side * headR * 0.08f, base.y - headR * 0.16f)
          lineTo(tipX, tipY)
          lineTo(base.x - side * headR * 0.05f, base.y - headR * 0.24f)
          close()
        }
      drawPath(
        path = finPath,
        brush = Brush.verticalGradient(listOf(Color(0xFF475569), Color(0xFF1E293B))),
      )
      drawLine(
        color = accentColor.copy(alpha = 0.85f),
        start = Offset(base.x + side * headR * 0.02f, base.y - headR * 0.10f),
        end = Offset(tipX, tipY),
        strokeWidth = 1.8.dp.toPx(),
        cap = StrokeCap.Round,
      )
      // Glowing sensor beacon tip
      val tipRadius = headR * (0.055f + if (isActivePulse) smoothAmp * 0.03f else 0.01f)
      drawCircle(
        brush = Brush.radialGradient(listOf(glowColor.copy(alpha = 0.85f), Color.Transparent)),
        radius = tipRadius * 2.1f,
        center = Offset(tipX, tipY),
      )
      drawCircle(
        color = Color.White.copy(alpha = 0.92f),
        radius = tipRadius * 0.72f,
        center = Offset(tipX, tipY),
      )
    }
  }
}

internal fun DrawScope.drawMechaHairBack(
  cx: Float,
  cy: Float,
  headR: Float,
  glowColor: Color,
  accentColor: Color,
) {
  val hairPath =
    Path().apply {
      moveTo(cx - headR * 0.94f, cy - headR * 0.32f)
      cubicTo(
        cx - headR * 1.24f,
        cy + headR * 0.25f,
        cx - headR * 1.20f,
        cy + headR * 1.05f,
        cx - headR * 0.80f,
        cy + headR * 1.38f,
      )
      lineTo(cx + headR * 0.80f, cy + headR * 1.38f)
      cubicTo(
        cx + headR * 1.20f,
        cy + headR * 1.05f,
        cx + headR * 1.24f,
        cy + headR * 0.25f,
        cx + headR * 0.94f,
        cy - headR * 0.32f,
      )
      cubicTo(
        cx + headR * 0.70f,
        cy - headR * 1.15f,
        cx - headR * 0.70f,
        cy - headR * 1.15f,
        cx - headR * 0.94f,
        cy - headR * 0.32f,
      )
      close()
    }
  drawPath(
    path = hairPath,
    brush =
      Brush.verticalGradient(
        listOf(Color(0xFF1E293B), Color(0xFF334155), accentColor.copy(alpha = 0.55f))
      ),
  )
  drawPath(
    path = hairPath,
    color = glowColor.copy(alpha = 0.45f),
    style = Stroke(width = 1.4.dp.toPx()),
  )
}

internal fun DrawScope.buildRobotShellPath(
  cx: Float,
  cy: Float,
  r: Float,
  isFemale: Boolean,
): Path {
  val topY = cy - r * 1.00f
  val templeX = if (isFemale) r * 0.92f else r * 0.96f
  val jawX = if (isFemale) r * 0.62f else r * 0.74f
  val chinY = cy + r * 0.94f
  return Path().apply {
    moveTo(cx, topY)
    cubicTo(
      cx + templeX * 0.85f,
      topY,
      cx + templeX * 1.04f,
      cy - r * 0.32f,
      cx + templeX * 0.96f,
      cy + r * 0.14f,
    )
    cubicTo(
      cx + templeX * 0.88f,
      cy + r * 0.58f,
      cx + jawX * 0.82f,
      chinY - r * 0.08f,
      cx,
      chinY,
    )
    cubicTo(
      cx - jawX * 0.82f,
      chinY - r * 0.08f,
      cx - templeX * 0.88f,
      cy + r * 0.58f,
      cx - templeX * 0.96f,
      cy + r * 0.14f,
    )
    cubicTo(
      cx - templeX * 1.04f,
      cy - r * 0.32f,
      cx - templeX * 0.85f,
      topY,
      cx,
      topY,
    )
    close()
  }
}

internal fun DrawScope.drawRobotCrownCrest(
  cx: Float,
  cy: Float,
  headR: Float,
  isFemale: Boolean,
  glowColor: Color,
  accentColor: Color,
) {
  val crestPath =
    Path().apply {
      moveTo(cx - headR * 1.05f, cy - headR * 1.08f)
      lineTo(cx + headR * 1.05f, cy - headR * 1.08f)
      lineTo(cx + headR * 1.05f, cy - headR * 0.42f)
      if (isFemale) {
        cubicTo(
          cx + headR * 0.45f,
          cy - headR * 0.55f,
          cx + headR * 0.05f,
          cy - headR * 0.68f,
          cx - headR * 0.25f,
          cy - headR * 0.50f,
        )
        cubicTo(
          cx - headR * 0.58f,
          cy - headR * 0.50f,
          cx - headR * 0.85f,
          cy - headR * 0.40f,
          cx - headR * 1.05f,
          cy - headR * 0.34f,
        )
      } else {
        cubicTo(
          cx + headR * 0.55f,
          cy - headR * 0.68f,
          cx + headR * 0.12f,
          cy - headR * 0.58f,
          cx - headR * 0.22f,
          cy - headR * 0.66f,
        )
        cubicTo(
          cx - headR * 0.60f,
          cy - headR * 0.64f,
          cx - headR * 0.88f,
          cy - headR * 0.52f,
          cx - headR * 1.05f,
          cy - headR * 0.44f,
        )
      }
      close()
    }
  drawPath(
    path = crestPath,
    brush =
      Brush.verticalGradient(
        listOf(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF334155))
      ),
  )

  // Glowing forehead crown seam line & central AI gem node
  drawArc(
    brush = Brush.horizontalGradient(listOf(accentColor, glowColor, accentColor)),
    startAngle = 202f,
    sweepAngle = 136f,
    useCenter = false,
    topLeft = Offset(cx - headR * 0.84f, cy - headR * 0.90f),
    size = Size(headR * 1.68f, headR * 0.46f),
    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
  )
  drawCircle(
    color = glowColor,
    radius = headR * 0.048f,
    center = Offset(cx, cy - headR * 0.81f),
  )
}

internal fun DrawScope.buildVisorPath(
  cx: Float,
  cy: Float,
  r: Float,
  isFemale: Boolean,
): Path {
  val vw = r * (if (isFemale) 0.78f else 0.81f)
  val topY = cy - r * 0.44f
  val botY = cy + r * (if (isFemale) 0.54f else 0.56f)
  return Path().apply {
    moveTo(cx, topY)
    cubicTo(cx + vw * 0.85f, topY, cx + vw, cy - r * 0.14f, cx + vw * 0.92f, cy + r * 0.16f)
    cubicTo(cx + vw * 0.82f, botY - r * 0.08f, cx + vw * 0.42f, botY, cx, botY)
    cubicTo(cx - vw * 0.42f, botY, cx - vw * 0.82f, botY - r * 0.08f, cx - vw * 0.92f, cy + r * 0.16f)
    cubicTo(cx - vw, cy - r * 0.14f, cx - vw * 0.85f, topY, cx, topY)
    close()
  }
}

internal fun DrawScope.drawVisorMatrixOverlay(
  visorCx: Float,
  visorCy: Float,
  headR: Float,
  glowColor: Color,
  robotState: RobotState,
  isScanning: Boolean,
) {
  // Subtle micro-HUD lines inside obsidian glass visor
  val lineAlpha = if (isScanning) 0.24f else 0.07f
  for (row in -2..2) {
    val y = visorCy + row * headR * 0.16f
    drawLine(
      color = glowColor.copy(alpha = lineAlpha),
      start = Offset(visorCx - headR * 0.72f, y),
      end = Offset(visorCx + headR * 0.72f, y),
      strokeWidth = 0.7.dp.toPx(),
    )
  }

  // Corner holographic bracket ticks during Listening / Thinking / Scan
  if (robotState == RobotState.LISTENING || robotState == RobotState.THINKING || isScanning) {
    val bAlpha = if (isScanning) 0.78f else 0.42f
    val rx = headR * 0.62f
    val ry = headR * 0.30f
    val tick = headR * 0.09f
    listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f).forEach { (sx, sy) ->
      val corner = Offset(visorCx + sx * rx, visorCy + sy * ry)
      drawLine(
        color = glowColor.copy(alpha = bAlpha),
        start = corner,
        end = Offset(corner.x - sx * tick, corner.y),
        strokeWidth = 1.4.dp.toPx(),
        cap = StrokeCap.Round,
      )
      drawLine(
        color = glowColor.copy(alpha = bAlpha),
        start = corner,
        end = Offset(corner.x, corner.y - sy * tick),
        strokeWidth = 1.4.dp.toPx(),
        cap = StrokeCap.Round,
      )
    }
  }
}

internal fun DrawScope.drawMechaTorsoAndNeck(
  cx: Float,
  neckTop: Float,
  neckH: Float,
  shoulderY: Float,
  headR: Float,
  yaw: Float,
  pitch: Float,
  orbitPhase: Float,
  isFemale: Boolean,
  glowColor: Color,
  accentColor: Color,
  smoothAmp: Float,
  isScanning: Boolean,
): Offset {
  val neckW = headR * (if (isFemale) 0.36f else 0.44f)
  drawRoundRect(
    brush =
      Brush.horizontalGradient(
        listOf(Color(0xFF334155), Color(0xFF94A3B8), Color(0xFF1E293B)),
        startX = cx - neckW / 2f,
        endX = cx + neckW / 2f,
      ),
    topLeft = Offset(cx - neckW / 2f + yaw * headR * 0.08f, neckTop),
    size = Size(neckW, neckH),
    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
  )
  drawRoundRect(
    color = glowColor.copy(alpha = 0.78f),
    topLeft = Offset(cx - neckW * 0.46f + yaw * headR * 0.06f, neckTop + neckH * 0.42f),
    size = Size(neckW * 0.92f, 2.2.dp.toPx()),
    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
  )

  val shoulderW = headR * (if (isFemale) 2.26f else 2.52f)
  val shoulderH = headR * 1.12f

  // Articulated Cyber-Piston Waist & Magnetic Belt below ribcage
  val waistTop = shoulderY + shoulderH * 0.88f
  val waistW = headR * (if (isFemale) 0.86f else 1.02f)
  val waistH = headR * 0.44f
  drawRoundRect(
    brush = Brush.horizontalGradient(listOf(Color(0xFF1E293B), Color(0xFF475569), Color(0xFF0F172A))),
    topLeft = Offset(cx - waistW / 2f, waistTop),
    size = Size(waistW, waistH),
    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
  )
  // Glowing dual hydraulic spine stabilizer ribs
  listOf(-0.24f, 0.24f).forEach { rx ->
    drawLine(
      color = Color(0xFF94A3B8),
      start = Offset(cx + waistW * rx, waistTop + 2.dp.toPx()),
      end = Offset(cx + waistW * rx * 0.85f, waistTop + waistH - 2.dp.toPx()),
      strokeWidth = 3.2.dp.toPx(),
      cap = StrokeCap.Round,
    )
  }
  // Belt core thruster buckle
  drawRoundRect(
    brush = Brush.horizontalGradient(listOf(Color(0xFFE2E8F0), Color(0xFF64748B))),
    topLeft = Offset(cx - waistW * 0.56f, waistTop + waistH * 0.64f),
    size = Size(waistW * 1.12f, waistH * 0.42f),
    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
  )
  drawCircle(
    color = glowColor.copy(alpha = 0.85f),
    radius = headR * 0.06f,
    center = Offset(cx, waistTop + waistH * 0.85f),
  )

  val torsoPath =
    Path().apply {
      moveTo(cx - shoulderW * 0.35f, shoulderY + shoulderH)
      lineTo(cx - shoulderW * 0.49f, shoulderY + shoulderH * 0.30f)
      cubicTo(
        cx - shoulderW * 0.48f,
        shoulderY + shoulderH * 0.06f,
        cx - headR * 0.56f,
        shoulderY,
        cx,
        shoulderY,
      )
      cubicTo(
        cx + headR * 0.56f,
        shoulderY,
        cx + shoulderW * 0.48f,
        shoulderY + shoulderH * 0.06f,
        cx + shoulderW * 0.49f,
        shoulderY + shoulderH * 0.30f,
      )
      lineTo(cx + shoulderW * 0.35f, shoulderY + shoulderH)
      close()
    }

  // Glossy pearl-titanium chestplate
  drawPath(
    path = torsoPath,
    brush =
      Brush.verticalGradient(
        colors = listOf(Color(0xFFF8FAFC), Color(0xFFCBD5E1), Color(0xFF475569)),
        startY = shoulderY,
        endY = shoulderY + shoulderH,
      ),
  )

  // Inner dark metallic chest armor V-insert
  val chestInsert =
    Path().apply {
      moveTo(cx - headR * 0.56f, shoulderY + shoulderH * 0.08f)
      lineTo(cx + headR * 0.56f, shoulderY + shoulderH * 0.08f)
      lineTo(cx + headR * 0.28f, shoulderY + shoulderH * 0.90f)
      lineTo(cx - headR * 0.28f, shoulderY + shoulderH * 0.90f)
      close()
    }
  drawPath(
    path = chestInsert,
    brush = Brush.verticalGradient(listOf(Color(0xFF1E293B), Color(0xFF090F1E))),
  )
  drawPath(
    path = chestInsert,
    color = glowColor.copy(alpha = 0.62f),
    style = Stroke(width = 1.3.dp.toPx()),
  )
  drawPath(
    path = torsoPath,
    brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.72f), glowColor.copy(alpha = 0.42f))),
    style = Stroke(width = 1.4.dp.toPx()),
  )

  // Luminous Rotating Arc-Reactor Turbine Core on Chest
  val coreCenter = Offset(cx, shoulderY + shoulderH * 0.42f + pitch * headR * 0.05f)
  val surgeBoost = if (isScanning) 0.10f else 0f
  drawCircle(
    brush =
      Brush.radialGradient(
        listOf(
          glowColor.copy(alpha = (0.85f + smoothAmp * 0.15f).coerceAtMost(1f)),
          accentColor.copy(alpha = 0.34f),
          Color.Transparent,
        )
      ),
    radius = headR * (0.26f + smoothAmp * 0.07f + surgeBoost),
    center = coreCenter,
  )
  drawCircle(
    color = Color(0xFF091124),
    radius = headR * 0.145f,
    center = coreCenter,
  )

  // 6 spinning reactor turbine blades synced to voice & orbit phase
  val turbineSpin = orbitPhase * (1f + smoothAmp * 2.5f + if (isScanning) 2f else 0f)
  rotate(degrees = turbineSpin, pivot = coreCenter) {
    val bladeR = headR * 0.132f
    for (b in 0 until 6) {
      val rad = Math.toRadians((b * 60).toDouble()).toFloat()
      drawLine(
        color = glowColor.copy(alpha = 0.85f),
        start = coreCenter,
        end = Offset(coreCenter.x + cos(rad) * bladeR, coreCenter.y + sin(rad) * bladeR),
        strokeWidth = 1.5.dp.toPx(),
        cap = StrokeCap.Round,
      )
    }
  }

  drawCircle(
    color = glowColor,
    radius = headR * (0.088f + smoothAmp * 0.025f + surgeBoost * 0.3f),
    center = coreCenter,
  )
  drawCircle(
    color = Color.White.copy(alpha = 0.94f),
    radius = headR * 0.036f,
    center = coreCenter,
  )

  return coreCenter
}

internal fun DrawScope.drawFuturisticEarPod(
  cx: Float,
  cy: Float,
  r: Float,
  depthScale: Float,
  glowColor: Color,
  accentColor: Color,
  smoothAmp: Float,
) {
  val w = r * 0.78f * depthScale
  val h = r * 1.60f
  drawRoundRect(
    brush = Brush.verticalGradient(listOf(Color(0xFFE2E8F0), Color(0xFF475569), Color(0xFF1E293B))),
    topLeft = Offset(cx - w / 2f, cy - h / 2f),
    size = Size(w, h),
    cornerRadius = CornerRadius(w / 2f, w / 2f),
  )
  drawRoundRect(
    color = glowColor.copy(alpha = 0.5f),
    topLeft = Offset(cx - w / 2f, cy - h / 2f),
    size = Size(w, h),
    cornerRadius = CornerRadius(w / 2f, w / 2f),
    style = Stroke(width = 1.2.dp.toPx()),
  )
  drawCircle(
    brush = Brush.radialGradient(listOf(glowColor, accentColor)),
    radius = r * (0.20f + smoothAmp * 0.04f) * depthScale,
    center = Offset(cx, cy),
  )
}

internal fun DrawScope.drawLuminousBrows(
  faceCx: Float,
  eyeY: Float,
  eyeSpacing: Float,
  headR: Float,
  robotState: RobotState,
  idleMood: IdleHumanMood,
  tutorExpression: TutorExpression,
  reaction: AvatarReaction,
  smoothAmp: Float,
  isFemale: Boolean,
  glowColor: Color,
) {
  val browW = headR * 0.25f
  val lift =
    when {
      reaction == AvatarReaction.SURPRISED -> -headR * 0.085f
      reaction == AvatarReaction.CRYING -> headR * 0.025f
      reaction == AvatarReaction.SHY_POUT -> headR * 0.032f
      reaction == AvatarReaction.WAVE_WINK ||
        reaction == AvatarReaction.DOUBLE_CHEER ||
        reaction == AvatarReaction.LAUGHING ||
        reaction == AvatarReaction.ROBOT_DANCE ||
        reaction == AvatarReaction.PEACE_POSE ||
        reaction == AvatarReaction.THUMBS_UP_CHEER ||
        reaction == AvatarReaction.SALUTE ||
        reaction == AvatarReaction.HIGH_FIVE_LEFT ||
        reaction == AvatarReaction.HIGH_FIVE_RIGHT -> -headR * 0.055f
      robotState == RobotState.LISTENING -> -headR * (0.036f + smoothAmp * 0.025f)
      robotState == RobotState.THINKING -> -headR * 0.02f
      robotState == RobotState.SPEAKING || tutorExpression != TutorExpression.WARM_SMILE ->
        when (tutorExpression) {
          TutorExpression.EXCITED -> -headR * (0.048f + 0.040f * smoothAmp)
          TutorExpression.ENCOURAGING -> -headR * (0.038f + 0.032f * smoothAmp)
          TutorExpression.CURIOUS -> -headR * (0.034f + 0.028f * smoothAmp)
          TutorExpression.PLAYFUL -> -headR * (0.030f + 0.028f * smoothAmp)
          TutorExpression.AFFECTIONATE -> -headR * (0.032f + 0.022f * smoothAmp)
          TutorExpression.EMPATHETIC -> -headR * 0.012f
          TutorExpression.THOUGHTFUL -> -headR * 0.010f
          TutorExpression.WARM_SMILE -> -headR * (0.016f + 0.038f * smoothAmp)
        }
      robotState == RobotState.IDLE && idleMood == IdleHumanMood.CURIOUS_GLANCE -> -headR * 0.042f
      robotState == RobotState.IDLE && idleMood == IdleHumanMood.PATIENT_WATCHING -> -headR * 0.028f
      else -> 0f
    }
  val leftInner =
    when {
      reaction == AvatarReaction.CRYING -> -headR * 0.068f
      reaction == AvatarReaction.SHY_POUT -> headR * 0.065f
      reaction == AvatarReaction.SALUTE -> headR * 0.030f
      robotState == RobotState.THINKING ||
        (robotState == RobotState.IDLE && idleMood == IdleHumanMood.THOUGHTFUL_CHIN_REST) ->
        headR * 0.038f
      robotState == RobotState.LISTENING -> -headR * 0.022f
      robotState == RobotState.SPEAKING || tutorExpression != TutorExpression.WARM_SMILE ->
        when (tutorExpression) {
          TutorExpression.CURIOUS -> -headR * 0.048f
          TutorExpression.PLAYFUL -> -headR * 0.042f
          TutorExpression.THOUGHTFUL -> headR * 0.034f
          TutorExpression.EMPATHETIC -> -headR * 0.050f
          TutorExpression.AFFECTIONATE -> -headR * 0.032f
          TutorExpression.EXCITED -> -headR * 0.028f
          else -> -headR * 0.016f
        }
      robotState == RobotState.IDLE && idleMood == IdleHumanMood.CURIOUS_GLANCE -> -headR * 0.038f
      else -> -headR * 0.015f
    }
  val rightInner =
    when {
      reaction == AvatarReaction.CRYING -> -headR * 0.068f
      reaction == AvatarReaction.SHY_POUT -> headR * 0.065f
      reaction == AvatarReaction.SALUTE -> -headR * 0.032f
      robotState == RobotState.THINKING ||
        (robotState == RobotState.IDLE && idleMood == IdleHumanMood.THOUGHTFUL_CHIN_REST) ->
        -headR * 0.05f
      robotState == RobotState.LISTENING -> -headR * 0.022f
      robotState == RobotState.SPEAKING || tutorExpression != TutorExpression.WARM_SMILE ->
        when (tutorExpression) {
          TutorExpression.CURIOUS -> headR * 0.026f
          TutorExpression.PLAYFUL -> headR * 0.028f
          TutorExpression.THOUGHTFUL -> headR * 0.034f
          TutorExpression.EMPATHETIC -> -headR * 0.050f
          TutorExpression.AFFECTIONATE -> -headR * 0.032f
          TutorExpression.EXCITED -> -headR * 0.028f
          else -> -headR * 0.016f
        }
      robotState == RobotState.IDLE && idleMood == IdleHumanMood.CURIOUS_GLANCE -> headR * 0.022f
      else -> -headR * 0.015f
    }

  val browY = eyeY - headR * (if (isFemale) 0.21f else 0.19f) + lift
  val browStroke = (if (isFemale) 2.2 else 2.9).dp.toPx()
  val browArch = if (isFemale) headR * 0.055f else headR * 0.025f
  val browColor = glowColor.copy(alpha = 0.88f)

  drawPath(
    path =
      Path().apply {
        moveTo(faceCx - eyeSpacing - browW * 0.55f, browY + headR * 0.02f)
        quadraticTo(
          faceCx - eyeSpacing,
          browY - browArch + leftInner * 0.45f,
          faceCx - eyeSpacing + browW * 0.48f,
          browY + leftInner,
        )
      },
    color = browColor,
    style = Stroke(width = browStroke, cap = StrokeCap.Round),
  )

  drawPath(
    path =
      Path().apply {
        moveTo(faceCx + eyeSpacing - browW * 0.48f, browY + rightInner)
        quadraticTo(
          faceCx + eyeSpacing,
          browY - browArch + rightInner * 0.45f,
          faceCx + eyeSpacing + browW * 0.55f,
          browY + headR * 0.02f,
        )
      },
    color = browColor,
    style = Stroke(width = browStroke, cap = StrokeCap.Round),
  )
}

internal fun DrawScope.drawSoulfulRobotEye(
  center: Offset,
  eyeR: Float,
  blinkScale: Float,
  gazeOffset: Offset,
  glowColor: Color,
  accentColor: Color,
  isSmiling: Boolean,
  tutorExpression: TutorExpression,
  reaction: AvatarReaction,
  isFemale: Boolean,
  isLeftEye: Boolean,
) {
  val sizeScale =
    when {
      reaction == AvatarReaction.SURPRISED -> 1.24f
      reaction == AvatarReaction.HOLO_SCAN -> 1.12f
      reaction == AvatarReaction.NONE && tutorExpression == TutorExpression.EXCITED -> 1.12f
      reaction == AvatarReaction.NONE && tutorExpression == TutorExpression.CURIOUS ->
        if (isLeftEye) 1.10f else 1.01f
      reaction == AvatarReaction.NONE && tutorExpression == TutorExpression.THOUGHTFUL -> 0.94f
      else -> 1f
    }
  val verticalFocusScale =
    if (reaction == AvatarReaction.NONE && tutorExpression == TutorExpression.THOUGHTFUL) 0.86f
    else 1f
  val w = eyeR * 1.95f * sizeScale
  val h = eyeR * 1.60f * blinkScale * sizeScale * verticalFocusScale

  if (reaction == AvatarReaction.CRYING) {
    val tipX = if (isLeftEye) center.x + w * 0.30f else center.x - w * 0.30f
    val outerX = if (isLeftEye) center.x - w * 0.36f else center.x + w * 0.36f
    drawPath(
      path =
        Path().apply {
          moveTo(outerX, center.y - eyeR * 0.28f)
          lineTo(tipX, center.y)
          lineTo(outerX, center.y + eyeR * 0.28f)
        },
      color = Color(0xFF93C5FD),
      style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    return
  }

  if (reaction == AvatarReaction.LAUGHING || reaction == AvatarReaction.ROBOT_DANCE) {
    drawPath(
      path =
        Path().apply {
          moveTo(center.x - w * 0.44f, center.y + eyeR * 0.14f)
          quadraticTo(center.x, center.y - eyeR * 0.48f, center.x + w * 0.44f, center.y + eyeR * 0.14f)
        },
      color = glowColor,
      style = Stroke(width = 3.4.dp.toPx(), cap = StrokeCap.Round),
    )
    return
  }

  if (reaction == AvatarReaction.HEART_EYES) {
    val hr = eyeR * 0.95f
    val heartPath =
      Path().apply {
        moveTo(center.x, center.y + hr * 0.80f)
        cubicTo(
          center.x - hr * 1.15f,
          center.y + hr * 0.10f,
          center.x - hr * 0.95f,
          center.y - hr * 0.88f,
          center.x,
          center.y - hr * 0.28f,
        )
        cubicTo(
          center.x + hr * 0.95f,
          center.y - hr * 0.88f,
          center.x + hr * 1.15f,
          center.y + hr * 0.10f,
          center.x,
          center.y + hr * 0.80f,
        )
        close()
      }
    drawPath(
      path = heartPath,
      brush = Brush.radialGradient(listOf(Color(0xFFFBCFE8), Color(0xFFF472B6), Color(0xFFDB2777))),
    )
    return
  }

  if (blinkScale <= 0.24f) {
    drawPath(
      path =
        Path().apply {
          moveTo(center.x - w * 0.48f, center.y + eyeR * 0.08f)
          quadraticTo(center.x, center.y - eyeR * 0.34f, center.x + w * 0.48f, center.y + eyeR * 0.08f)
        },
      color = glowColor,
      style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
    )
    return
  }

  drawCircle(
    brush = Brush.radialGradient(listOf(glowColor.copy(alpha = 0.38f), Color.Transparent)),
    radius = eyeR * 1.48f,
    center = center,
  )

  val eyePath =
    Path().apply {
      moveTo(center.x - w / 2f, center.y)
      cubicTo(
        center.x - w * 0.46f,
        center.y - h * 0.96f,
        center.x + w * 0.46f,
        center.y - h * 0.96f,
        center.x + w / 2f,
        center.y,
      )
      cubicTo(
        center.x + w * 0.44f,
        center.y + h * (if (isSmiling) 0.72f else 0.92f),
        center.x - w * 0.44f,
        center.y + h * (if (isSmiling) 0.72f else 0.92f),
        center.x - w / 2f,
        center.y,
      )
      close()
    }

  val irisCenter = center + gazeOffset
  clipPath(eyePath) {
    drawRect(
      brush =
        Brush.radialGradient(
          colors =
            listOf(
              Color.White.copy(alpha = 0.96f),
              glowColor,
              accentColor.copy(alpha = 0.90f),
              Color(0xFF0A1E3E),
            ),
          center = irisCenter,
          radius = eyeR * 1.15f,
        ),
      topLeft = Offset(center.x - w, center.y - h),
      size = Size(w * 2f, h * 2f),
    )

    // Precision aperture ring & crosshair tick inside iris during HOLO_SCAN
    drawCircle(
      color = Color.White.copy(alpha = if (reaction == AvatarReaction.HOLO_SCAN) 0.70f else 0.35f),
      radius = eyeR * 0.56f,
      center = irisCenter,
      style =
        Stroke(
          width = 1.2.dp.toPx(),
          pathEffect =
            if (reaction == AvatarReaction.HOLO_SCAN) PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f)
            else null,
        ),
    )

    drawCircle(
      color = Color(0xFF030B1A),
      radius = eyeR * (if (reaction == AvatarReaction.HOLO_SCAN) 0.24f else 0.34f),
      center = irisCenter,
    )

    drawCircle(
      color = Color.White,
      radius = eyeR * 0.23f,
      center = irisCenter + Offset(-eyeR * 0.28f, -eyeR * 0.28f),
    )
    drawCircle(
      color = Color.White.copy(alpha = 0.78f),
      radius = eyeR * 0.11f,
      center = irisCenter + Offset(eyeR * 0.25f, eyeR * 0.22f),
    )
    if (reaction == AvatarReaction.NONE &&
      (tutorExpression == TutorExpression.EXCITED || tutorExpression == TutorExpression.AFFECTIONATE)
    ) {
      drawCircle(
        color =
          if (tutorExpression == TutorExpression.AFFECTIONATE) Color(0xFFFBCFE8)
          else Color(0xFFFEF08A),
        radius = eyeR * 0.12f,
        center = irisCenter + Offset(eyeR * 0.30f, -eyeR * 0.26f),
      )
    }
  }

  if (isFemale) {
    val wingStart =
      if (isLeftEye) Offset(center.x - w * 0.45f, center.y - eyeR * 0.12f)
      else Offset(center.x + w * 0.45f, center.y - eyeR * 0.12f)
    val wingEnd =
      if (isLeftEye) Offset(center.x - w * 0.62f, center.y - eyeR * 0.36f)
      else Offset(center.x + w * 0.62f, center.y - eyeR * 0.36f)
    drawLine(
      color = accentColor.copy(alpha = 0.92f),
      start = wingStart,
      end = wingEnd,
      strokeWidth = 2.1.dp.toPx(),
      cap = StrokeCap.Round,
    )
  }
}

internal fun DrawScope.drawCryingTears(
  faceCx: Float,
  eyeY: Float,
  eyeSpacing: Float,
  headR: Float,
  dropProgress: Float,
  isRecovering: Boolean,
) {
  val tearAlpha = if (isRecovering) 0.45f else 0.92f
  val tearColor = Color(0xFF7DD3FC).copy(alpha = tearAlpha)
  val dropY = eyeY + headR * (0.14f + dropProgress * 0.42f)

  listOf(-1f, 1f).forEach { side ->
    val ex = faceCx + side * eyeSpacing
    if (!isRecovering) {
      drawLine(
        brush = Brush.verticalGradient(listOf(tearColor, Color(0xFF38BDF8).copy(alpha = 0.25f))),
        start = Offset(ex + side * headR * 0.06f, eyeY + headR * 0.05f),
        end = Offset(ex + side * headR * 0.08f, eyeY + headR * 0.42f),
        strokeWidth = 3.2.dp.toPx(),
        cap = StrokeCap.Round,
      )
    }
    drawCircle(
      color = Color.White.copy(alpha = tearAlpha),
      radius = headR * 0.036f,
      center = Offset(ex + side * headR * 0.07f, dropY),
    )
    drawCircle(
      color = tearColor,
      radius = headR * 0.055f,
      center = Offset(ex + side * headR * 0.07f, dropY),
    )
  }
}

internal fun DrawScope.drawFloatingReactionHearts(
  cx: Float,
  topY: Float,
  headR: Float,
  phase: Float,
) {
  val offsets = listOf(Offset(-0.48f, -phase * 0.28f), Offset(0.50f, -((phase + 0.5f) % 1f) * 0.30f))
  offsets.forEach { rel ->
    val center = Offset(cx + rel.x * headR, topY + rel.y * headR)
    val r = headR * 0.11f
    val path =
      Path().apply {
        moveTo(center.x, center.y + r * 0.7f)
        cubicTo(center.x - r, center.y + r * 0.1f, center.x - r * 0.8f, center.y - r * 0.7f, center.x, center.y - r * 0.2f)
        cubicTo(center.x + r * 0.8f, center.y - r * 0.7f, center.x + r, center.y + r * 0.1f, center.x, center.y + r * 0.7f)
        close()
      }
    drawPath(path = path, color = Color(0xFFF472B6).copy(alpha = 0.88f))
  }
}

internal fun DrawScope.drawSurpriseSparks(
  cx: Float,
  topY: Float,
  headR: Float,
) {
  val color = Color(0xFFFBBF24)
  listOf(-0.62f, 0.62f).forEach { side ->
    val start = Offset(cx + side * headR * 0.72f, topY + headR * 0.15f)
    val end = Offset(cx + side * headR * 0.92f, topY - headR * 0.05f)
    drawLine(color = color, start = start, end = end, strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round)
  }
}

internal fun DrawScope.drawDanceNotes(
  cx: Float,
  topY: Float,
  headR: Float,
  phase: Float,
  color: Color,
) {
  listOf(-0.82f to 0f, 0.84f to 0.45f).forEach { (relX, offset) ->
    val lift = ((phase + offset) % 1f) * headR * 0.34f
    val noteCenter = Offset(cx + relX * headR, topY - lift)
    drawCircle(color = color.copy(alpha = 0.9f), radius = headR * 0.055f, center = noteCenter)
    drawLine(
      color = color.copy(alpha = 0.9f),
      start = Offset(noteCenter.x + headR * 0.045f, noteCenter.y),
      end = Offset(noteCenter.x + headR * 0.045f, noteCenter.y - headR * 0.18f),
      strokeWidth = 2.dp.toPx(),
      cap = StrokeCap.Round,
    )
    drawLine(
      color = color.copy(alpha = 0.9f),
      start = Offset(noteCenter.x + headR * 0.045f, noteCenter.y - headR * 0.18f),
      end = Offset(noteCenter.x + headR * 0.14f, noteCenter.y - headR * 0.12f),
      strokeWidth = 2.dp.toPx(),
      cap = StrokeCap.Round,
    )
  }
}

internal fun DrawScope.drawLuminousMouth(
  center: Offset,
  headR: Float,
  robotState: RobotState,
  idleMood: IdleHumanMood,
  tutorExpression: TutorExpression,
  reaction: AvatarReaction,
  smoothAmp: Float,
  visemePhase: Float,
  shiverPhase: Float,
  glowColor: Color,
  accentColor: Color,
) {
  val mouthW = headR * 0.44f

  when (reaction) {
    AvatarReaction.CRYING -> {
      val wobble = sin(shiverPhase * 1.5f) * headR * 0.018f
      val curveH = headR * 0.115f
      drawPath(
        path =
          Path().apply {
            moveTo(center.x - mouthW * 0.40f, center.y + curveH * 0.55f + wobble)
            quadraticTo(
              center.x,
              center.y - curveH * 0.95f - wobble,
              center.x + mouthW * 0.40f,
              center.y + curveH * 0.55f + wobble,
            )
          },
        color = Color(0xFF93C5FD),
        style = Stroke(width = 3.0.dp.toPx(), cap = StrokeCap.Round),
      )
      return
    }
    AvatarReaction.CRYING_RECOVER -> {
      val curve = headR * 0.08f
      drawPath(
        path =
          Path().apply {
            moveTo(center.x - mouthW * 0.36f, center.y)
            quadraticTo(center.x, center.y + curve, center.x + mouthW * 0.36f, center.y)
          },
        color = glowColor,
        style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round),
      )
      return
    }
    AvatarReaction.SURPRISED -> {
      drawOval(
        brush = Brush.verticalGradient(listOf(Color.White, glowColor)),
        topLeft = Offset(center.x - headR * 0.09f, center.y - headR * 0.08f),
        size = Size(headR * 0.18f, headR * 0.22f),
      )
      return
    }
    AvatarReaction.SHY_POUT -> {
      drawPath(
        path =
          Path().apply {
            moveTo(center.x - mouthW * 0.32f, center.y + headR * 0.03f)
            cubicTo(
              center.x - mouthW * 0.12f,
              center.y - headR * 0.05f,
              center.x + mouthW * 0.12f,
              center.y + headR * 0.07f,
              center.x + mouthW * 0.32f,
              center.y,
            )
          },
        color = Color(0xFFFB7185),
        style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round),
      )
      return
    }
    AvatarReaction.HOLO_SCAN -> {
      // Focused digital equalizer mouth bar during hologram scan
      drawRoundRect(
        brush = Brush.horizontalGradient(listOf(accentColor, Color.White, glowColor)),
        topLeft = Offset(center.x - mouthW * 0.36f, center.y - headR * 0.025f),
        size = Size(mouthW * 0.72f, headR * 0.05f),
        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
      )
      return
    }
    AvatarReaction.LAUGHING,
    AvatarReaction.HEART_EYES,
    AvatarReaction.WAVE_WINK,
    AvatarReaction.DOUBLE_CHEER,
    AvatarReaction.HIGH_FIVE_LEFT,
    AvatarReaction.HIGH_FIVE_RIGHT,
    AvatarReaction.ROBOT_DANCE,
    AvatarReaction.SALUTE,
    AvatarReaction.PEACE_POSE,
    AvatarReaction.THUMBS_UP_CHEER -> {
      val curve = headR * 0.155f
      val smilePath =
        Path().apply {
          moveTo(center.x - mouthW * 0.48f, center.y - curve * 0.15f)
          quadraticTo(center.x, center.y + curve * 0.12f, center.x + mouthW * 0.48f, center.y - curve * 0.15f)
          quadraticTo(center.x, center.y + curve * 1.25f, center.x - mouthW * 0.48f, center.y - curve * 0.15f)
          close()
        }
      drawPath(
        path = smilePath,
        brush = Brush.verticalGradient(listOf(Color.White, glowColor)),
      )
      return
    }
    AvatarReaction.NONE -> Unit
  }

  when (robotState) {
    RobotState.SPEAKING -> {
      if (smoothAmp < 0.06f) {
        when (tutorExpression) {
          TutorExpression.PLAYFUL -> {
            drawPath(
              path =
                Path().apply {
                  moveTo(center.x - mouthW * 0.38f, center.y + headR * 0.01f)
                  quadraticTo(center.x, center.y + headR * 0.085f, center.x + mouthW * 0.44f, center.y - headR * 0.05f)
                },
              color = glowColor,
              style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round),
            )
          }
          TutorExpression.CURIOUS -> {
            drawCircle(
              color = glowColor,
              radius = headR * 0.050f,
              center = center + Offset(headR * 0.01f, headR * 0.015f),
              style = Stroke(width = 2.4.dp.toPx()),
            )
          }
          TutorExpression.THOUGHTFUL -> {
            drawPath(
              path =
                Path().apply {
                  moveTo(center.x - mouthW * 0.30f, center.y + headR * 0.01f)
                  quadraticTo(center.x + mouthW * 0.05f, center.y - headR * 0.02f, center.x + mouthW * 0.32f, center.y + headR * 0.01f)
                },
              color = glowColor,
              style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
            )
          }
          TutorExpression.EXCITED -> {
            val curve = headR * 0.135f
            val smilePath =
              Path().apply {
                moveTo(center.x - mouthW * 0.46f, center.y - curve * 0.16f)
                quadraticTo(center.x, center.y + curve * 0.10f, center.x + mouthW * 0.46f, center.y - curve * 0.16f)
                quadraticTo(center.x, center.y + curve * 1.10f, center.x - mouthW * 0.46f, center.y - curve * 0.16f)
                close()
              }
            drawPath(path = smilePath, brush = Brush.verticalGradient(listOf(Color.White, glowColor)))
          }
          else -> {
            val curve =
              when (tutorExpression) {
                TutorExpression.ENCOURAGING, TutorExpression.AFFECTIONATE -> headR * 0.105f
                TutorExpression.EMPATHETIC -> headR * 0.048f
                else -> headR * 0.078f
              }
            drawPath(
              path =
                Path().apply {
                  moveTo(center.x - mouthW * 0.44f, center.y - curve * 0.16f)
                  quadraticTo(
                    center.x,
                    center.y + curve,
                    center.x + mouthW * 0.44f,
                    center.y - curve * 0.16f,
                  )
                },
              color = glowColor,
              style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round),
            )
          }
        }
      } else {
        val roundness = (sin(visemePhase * 2.8f + smoothAmp * 3.1f) + 1f) / 2f
        val exprScaleH =
          when (tutorExpression) {
            TutorExpression.EXCITED -> 1.14f
            TutorExpression.CURIOUS -> 1.05f
            TutorExpression.EMPATHETIC, TutorExpression.THOUGHTFUL -> 0.86f
            else -> 1f
          }
        val exprScaleW =
          when (tutorExpression) {
            TutorExpression.CURIOUS -> 0.82f
            TutorExpression.EXCITED, TutorExpression.ENCOURAGING -> 1.08f
            else -> 1f
          }
        val openH = headR * (0.045f + smoothAmp * (0.145f + roundness * 0.045f)) * exprScaleH
        val activeW = mouthW * (0.68f + (1f - roundness) * 0.34f) * exprScaleW
        val cornerLift =
          when (tutorExpression) {
            TutorExpression.EXCITED,
            TutorExpression.ENCOURAGING,
            TutorExpression.PLAYFUL,
            TutorExpression.AFFECTIONATE -> -openH * 0.32f
            TutorExpression.EMPATHETIC -> openH * 0.10f
            else -> -openH * 0.10f
          }
        val rightCornerBias = if (tutorExpression == TutorExpression.PLAYFUL) -openH * 0.22f else 0f
        val mouthPath =
          Path().apply {
            moveTo(center.x - activeW / 2f, center.y + cornerLift)
            quadraticTo(
              center.x,
              center.y - openH * 0.35f,
              center.x + activeW / 2f,
              center.y + cornerLift + rightCornerBias,
            )
            quadraticTo(
              center.x,
              center.y + openH * 1.48f,
              center.x - activeW / 2f,
              center.y + cornerLift,
            )
            close()
          }
        drawPath(
          path = mouthPath,
          brush = Brush.verticalGradient(listOf(Color.White, glowColor, accentColor)),
        )
        drawPath(
          path = mouthPath,
          color = Color.White.copy(alpha = 0.9f),
          style = Stroke(width = 1.6.dp.toPx()),
        )
      }
    }
    RobotState.THINKING -> {
      drawPath(
        path =
          Path().apply {
            moveTo(center.x - mouthW * 0.30f, center.y + headR * 0.01f)
            quadraticTo(
              center.x + mouthW * 0.06f,
              center.y - headR * 0.03f,
              center.x + mouthW * 0.32f,
              center.y + headR * 0.02f,
            )
          },
        color = glowColor,
        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
      )
    }
    RobotState.IDLE,
    RobotState.LISTENING -> {
      if (robotState == RobotState.IDLE) {
        when {
          tutorExpression == TutorExpression.CURIOUS || idleMood == IdleHumanMood.CURIOUS_GLANCE -> {
            drawCircle(
              color = glowColor,
              radius = headR * 0.052f,
              center = center + Offset(headR * 0.02f, headR * 0.02f),
              style = Stroke(width = 2.4.dp.toPx()),
            )
            return
          }
          tutorExpression == TutorExpression.THOUGHTFUL || idleMood == IdleHumanMood.THOUGHTFUL_CHIN_REST -> {
            drawPath(
              path =
                Path().apply {
                  moveTo(center.x - mouthW * 0.28f, center.y + headR * 0.01f)
                  quadraticTo(
                    center.x + mouthW * 0.08f,
                    center.y - headR * 0.025f,
                    center.x + mouthW * 0.30f,
                    center.y + headR * 0.015f,
                  )
                },
              color = glowColor,
              style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
            )
            return
          }
          tutorExpression == TutorExpression.PLAYFUL -> {
            drawPath(
              path =
                Path().apply {
                  moveTo(center.x - mouthW * 0.38f, center.y + headR * 0.01f)
                  quadraticTo(
                    center.x,
                    center.y + headR * 0.095f,
                    center.x + mouthW * 0.45f,
                    center.y - headR * 0.055f,
                  )
                },
              color = glowColor,
              style = Stroke(width = 2.9.dp.toPx(), cap = StrokeCap.Round),
            )
            return
          }
          tutorExpression == TutorExpression.EXCITED -> {
            val curve = headR * 0.135f
            val smilePath =
              Path().apply {
                moveTo(center.x - mouthW * 0.46f, center.y - curve * 0.14f)
                quadraticTo(center.x, center.y + curve * 0.12f, center.x + mouthW * 0.46f, center.y - curve * 0.14f)
                quadraticTo(center.x, center.y + curve * 1.12f, center.x - mouthW * 0.46f, center.y - curve * 0.14f)
                close()
              }
            drawPath(path = smilePath, brush = Brush.verticalGradient(listOf(Color.White, glowColor)))
            return
          }
        }
      }

      val curve =
        when {
          robotState == RobotState.LISTENING -> headR * 0.115f
          tutorExpression == TutorExpression.ENCOURAGING || tutorExpression == TutorExpression.AFFECTIONATE ->
            headR * 0.120f
          tutorExpression == TutorExpression.EMPATHETIC -> headR * 0.055f
          idleMood == IdleHumanMood.PLAYFUL_WINK_SMILE -> headR * 0.125f
          idleMood == IdleHumanMood.PATIENT_WATCHING -> headR * 0.10f
          else -> headR * 0.085f
        }
      drawPath(
        path =
          Path().apply {
            moveTo(center.x - mouthW * 0.46f, center.y - curve * 0.18f)
            quadraticTo(center.x, center.y + curve, center.x + mouthW * 0.46f, center.y - curve * 0.18f)
          },
        color = glowColor,
        style = Stroke(width = 3.0.dp.toPx(), cap = StrokeCap.Round),
      )
    }
  }
}

internal fun DrawScope.drawSculptedBionicArmAndHand(
  shoulder: Offset,
  elbow: Offset,
  wrist: Offset,
  armWidth: Float,
  headR: Float,
  isRightSide: Boolean,
  glowColor: Color,
  accentColor: Color,
  fingerSpread: Float,
  gesturePose: HandGesturePose,
  waveTiltDeg: Float,
) {
  // 1. Tapered 3D Sculpted Upper Arm Shell
  drawTaperedLimbCapsule(
    start = shoulder,
    end = elbow,
    startRadius = armWidth * 0.56f,
    endRadius = armWidth * 0.44f,
    highlightColor = Color(0xFFF1F5F9),
    shadowColor = Color(0xFF64748B),
    rimColor = glowColor.copy(alpha = 0.42f),
  )

  // Armored Shoulder Pauldron Cap
  drawCircle(
    brush = Brush.radialGradient(listOf(Color.White, Color(0xFFCBD5E1), Color(0xFF475569))),
    radius = armWidth * 0.66f,
    center = shoulder,
  )
  drawCircle(
    color = glowColor.copy(alpha = 0.85f),
    radius = armWidth * 0.24f,
    center = shoulder,
  )

  // 2. Sculpted Tapered Forearm Armor
  drawTaperedLimbCapsule(
    start = elbow,
    end = wrist,
    startRadius = armWidth * 0.46f,
    endRadius = armWidth * 0.34f,
    highlightColor = Color(0xFFF8FAFC),
    shadowColor = Color(0xFF475569),
    rimColor = glowColor.copy(alpha = 0.52f),
  )

  // Dark Servo Elbow Ball Joint + Glowing Ring
  drawCircle(
    brush = Brush.radialGradient(listOf(Color(0xFF475569), Color(0xFF0F172A))),
    radius = armWidth * 0.44f,
    center = elbow,
  )
  drawCircle(
    color = glowColor.copy(alpha = 0.72f),
    radius = armWidth * 0.44f,
    center = elbow,
    style = Stroke(width = 1.2.dp.toPx()),
  )

  // Glowing Holographic Wrist Cuff
  val foreAngleRad = atan2(wrist.y - elbow.y, wrist.x - elbow.x)
  val foreAngleDeg = Math.toDegrees(foreAngleRad.toDouble()).toFloat()
  val cuffCenter =
    Offset(
      wrist.x - cos(foreAngleRad) * headR * 0.08f,
      wrist.y - sin(foreAngleRad) * headR * 0.08f,
    )
  rotate(degrees = foreAngleDeg + 90f, pivot = cuffCenter) {
    drawRoundRect(
      brush = Brush.horizontalGradient(listOf(accentColor, glowColor, accentColor)),
      topLeft = Offset(cuffCenter.x - armWidth * 0.38f, cuffCenter.y - 2.dp.toPx()),
      size = Size(armWidth * 0.76f, 4.dp.toPx()),
      cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
    )
  }

  // 3. Articulated Dual-Phalanx Bionic Hand
  val handRotation = foreAngleDeg + 90f + waveTiltDeg
  drawSculptedMechaHand(
    wrist = wrist,
    handScale = headR * 0.255f,
    rotationDeg = handRotation,
    isRightSide = isRightSide,
    fingerSpread = fingerSpread,
    gesturePose = gesturePose,
    glowColor = glowColor,
  )
}

internal fun DrawScope.drawTaperedLimbCapsule(
  start: Offset,
  end: Offset,
  startRadius: Float,
  endRadius: Float,
  highlightColor: Color,
  shadowColor: Color,
  rimColor: Color,
) {
  val dx = end.x - start.x
  val dy = end.y - start.y
  val len = hypot(dx, dy).coerceAtLeast(1f)
  val nx = -dy / len
  val ny = dx / len

  val path =
    Path().apply {
      moveTo(start.x + nx * startRadius, start.y + ny * startRadius)
      lineTo(end.x + nx * endRadius, end.y + ny * endRadius)
      cubicTo(
        end.x + (dx / len) * endRadius * 0.9f + nx * endRadius * 0.5f,
        end.y + (dy / len) * endRadius * 0.9f + ny * endRadius * 0.5f,
        end.x + (dx / len) * endRadius * 0.9f - nx * endRadius * 0.5f,
        end.y + (dy / len) * endRadius * 0.9f - ny * endRadius * 0.5f,
        end.x - nx * endRadius,
        end.y - ny * endRadius,
      )
      lineTo(start.x - nx * startRadius, start.y - ny * startRadius)
      cubicTo(
        start.x - (dx / len) * startRadius * 0.8f - nx * startRadius * 0.5f,
        start.y - (dy / len) * startRadius * 0.8f - ny * startRadius * 0.5f,
        start.x - (dx / len) * startRadius * 0.8f + nx * startRadius * 0.5f,
        start.y - (dy / len) * startRadius * 0.8f + ny * startRadius * 0.5f,
        start.x + nx * startRadius,
        start.y + ny * startRadius,
      )
      close()
    }

  drawPath(
    path = path,
    brush =
      Brush.linearGradient(
        colors = listOf(highlightColor, Color(0xFFCBD5E1), shadowColor),
        start = start + Offset(nx * startRadius, ny * startRadius),
        end = start - Offset(nx * startRadius, ny * startRadius),
      ),
  )
  drawPath(
    path = path,
    color = rimColor,
    style = Stroke(width = 1.0.dp.toPx(), join = StrokeJoin.Round),
  )
}

internal fun DrawScope.drawSculptedMechaHand(
  wrist: Offset,
  handScale: Float,
  rotationDeg: Float,
  isRightSide: Boolean,
  fingerSpread: Float,
  gesturePose: HandGesturePose,
  glowColor: Color,
) {
  val palmW = handScale * 1.18f
  val palmH = handScale * 1.24f
  val palmCenter = Offset(wrist.x, wrist.y - palmH * 0.45f)
  val thumbSide = if (isRightSide) -1f else 1f

  rotate(degrees = rotationDeg, pivot = wrist) {
    val palmPath =
      Path().apply {
        moveTo(palmCenter.x - palmW * 0.40f, wrist.y)
        cubicTo(
          palmCenter.x - palmW * 0.58f,
          palmCenter.y + palmH * 0.12f,
          palmCenter.x - palmW * 0.54f,
          palmCenter.y - palmH * 0.46f,
          palmCenter.x - palmW * 0.44f,
          palmCenter.y - palmH * 0.52f,
        )
        lineTo(palmCenter.x + palmW * 0.44f, palmCenter.y - palmH * 0.52f)
        cubicTo(
          palmCenter.x + palmW * 0.54f,
          palmCenter.y - palmH * 0.46f,
          palmCenter.x + palmW * 0.58f,
          palmCenter.y + palmH * 0.12f,
          palmCenter.x + palmW * 0.40f,
          wrist.y,
        )
        close()
      }

    drawPath(
      path = palmPath,
      brush =
        Brush.radialGradient(
          colors = listOf(Color(0xFFFFFFFF), Color(0xFFE2E8F0), Color(0xFF64748B)),
          center = palmCenter + Offset(0f, -palmH * 0.10f),
          radius = palmH * 1.15f,
        ),
    )

    drawCircle(
      brush = Brush.radialGradient(listOf(glowColor.copy(alpha = 0.85f), Color.Transparent)),
      radius = handScale * 0.30f,
      center = palmCenter,
    )
    drawCircle(
      color = glowColor,
      radius = handScale * 0.13f,
      center = palmCenter,
    )

    // 4 Articulated Dual-Phalanx Bionic Fingers (Index -> Pinky)
    val fingerTopY = palmCenter.y - palmH * 0.46f
    val fingerSpecs =
      listOf(
        Triple(-0.33f * thumbSide, 1.04f, -0.34f * thumbSide),
        Triple(-0.11f * thumbSide, 1.18f, -0.08f * thumbSide),
        Triple(0.11f * thumbSide, 1.08f, 0.14f * thumbSide),
        Triple(0.32f * thumbSide, 0.86f, 0.36f * thumbSide),
      )

    fingerSpecs.forEachIndexed { idx, (relX, lenMul, spreadDir) ->
      val base = Offset(palmCenter.x + palmW * relX, fingerTopY)
      val curlScale =
        when (gesturePose) {
          HandGesturePose.THINKING_CHIN -> if (idx == 0) 1.05f else 0.36f
          HandGesturePose.POINT_EXPLAIN -> if (idx == 0) 1.08f else 0.40f
          HandGesturePose.PEACE_SIGN -> if (idx <= 1) 1.10f else 0.35f
          HandGesturePose.THUMBS_UP -> 0.34f
          HandGesturePose.SALUTE_FLAT -> 1.05f
          HandGesturePose.OPEN_WAVE -> 1.06f
          HandGesturePose.NATURAL_RELAXED -> 0.96f
        }
      val effectiveSpread =
        when (gesturePose) {
          HandGesturePose.SALUTE_FLAT -> 0.12f
          HandGesturePose.PEACE_SIGN -> if (idx <= 1) 0.92f else 0.25f
          else -> fingerSpread
        }

      val totalLen = handScale * 1.04f * lenMul * curlScale
      val angle = spreadDir * (0.20f + effectiveSpread * 0.52f)
      val proximalLen = totalLen * 0.56f
      val distalLen = totalLen * 0.46f
      val midJoint =
        Offset(base.x + sin(angle) * proximalLen, base.y - cos(angle) * proximalLen)
      val tipBend = if (curlScale < 0.6f) angle + thumbSide * 0.25f else angle * 0.85f
      val tip =
        Offset(midJoint.x + sin(tipBend) * distalLen, midJoint.y - cos(tipBend) * distalLen)

      drawTaperedLimbCapsule(
        start = base,
        end = midJoint,
        startRadius = handScale * 0.125f,
        endRadius = handScale * 0.105f,
        highlightColor = Color.White,
        shadowColor = Color(0xFF94A3B8),
        rimColor = glowColor.copy(alpha = 0.38f),
      )
      drawTaperedLimbCapsule(
        start = midJoint,
        end = tip,
        startRadius = handScale * 0.102f,
        endRadius = handScale * 0.080f,
        highlightColor = Color.White,
        shadowColor = Color(0xFF94A3B8),
        rimColor = glowColor.copy(alpha = 0.42f),
      )
      drawCircle(
        color = glowColor.copy(alpha = 0.55f),
        radius = handScale * 0.042f,
        center = midJoint,
      )
    }

    // Tapered Opposable Thumb (raised high for THUMBS_UP!)
    val thumbBase = Offset(palmCenter.x + thumbSide * palmW * 0.45f, wrist.y - palmH * 0.24f)
    val thumbAngle =
      if (gesturePose == HandGesturePose.THUMBS_UP) thumbSide * 0.18f
      else thumbSide * (0.64f + fingerSpread * 0.34f)
    val thumbLen =
      if (gesturePose == HandGesturePose.THUMBS_UP) handScale * 1.06f
      else handScale * 0.84f
    val thumbTip =
      Offset(thumbBase.x + sin(thumbAngle) * thumbLen, thumbBase.y - cos(thumbAngle) * thumbLen)
    drawTaperedLimbCapsule(
      start = thumbBase,
      end = thumbTip,
      startRadius = handScale * 0.145f,
      endRadius = handScale * 0.095f,
      highlightColor = Color.White,
      shadowColor = Color(0xFF94A3B8),
      rimColor = glowColor.copy(alpha = 0.38f),
    )

    drawPath(
      path = palmPath,
      color = glowColor.copy(alpha = 0.45f),
      style = Stroke(width = 1.0.dp.toPx(), join = StrokeJoin.Round),
    )
  }
}
