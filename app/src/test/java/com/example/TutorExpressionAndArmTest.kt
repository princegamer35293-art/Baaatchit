package com.example

import androidx.compose.ui.geometry.Offset
import com.example.data.PracticeScenarios
import com.example.data.TutorExpression
import com.example.data.VoicePersona
import com.example.ui.components.solveTwoBoneArmIK
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorExpressionAndArmTest {

  @Test
  fun `tutor expression parses valid names case-insensitively and defaults safely`() {
    assertEquals(TutorExpression.CURIOUS, TutorExpression.fromApiValue("curious"))
    assertEquals(TutorExpression.EMPATHETIC, TutorExpression.fromApiValue("  EMPATHETIC "))
    assertEquals(TutorExpression.EXCITED, TutorExpression.fromApiValue("EXCITED"))
    assertEquals(TutorExpression.WARM_SMILE, TutorExpression.fromApiValue("unknown_mood"))
    assertEquals(TutorExpression.WARM_SMILE, TutorExpression.fromApiValue(null))
  }

  @Test
  fun `opening scenario lines adapt to selected tutor persona name`() {
    val scenario = PracticeScenarios.all.first()
    val maleLine = scenario.openingLineFor(VoicePersona.PUCK)
    val femaleLine = scenario.openingLineFor(VoicePersona.KORE)

    assertTrue(maleLine.contains("Aarav"))
    assertFalse(maleLine.contains("Nova"))
    assertTrue(femaleLine.contains("Tara"))
    assertFalse(femaleLine.contains("Nova"))
  }

  @Test
  fun `idle hanging arm IK extends straight downward without crooked hairpin fold`() {
    val headR = 100f
    val shoulderY = 200f
    val upperLen = headR * 0.64f
    val foreLen = headR * 0.62f

    val rightShoulder = Offset(headR * 1.00f, shoulderY + headR * 0.22f)
    val relaxedRightWrist = Offset(headR * 1.16f, shoulderY + headR * 1.38f)

    val (elbow, wrist) =
      solveTwoBoneArmIK(
        shoulder = rightShoulder,
        targetWrist = relaxedRightWrist,
        upperLen = upperLen,
        foreLen = foreLen,
        isRightSide = true,
      )

    assertTrue("Elbow should hang below shoulder", elbow.y > rightShoulder.y)
    assertTrue("Wrist should hang below elbow", wrist.y > elbow.y)
    assertTrue("Right elbow stays outward cleanly", elbow.x >= rightShoulder.x - 2f)

    val totalReach = hypot(wrist.x - rightShoulder.x, wrist.y - rightShoulder.y)
    assertTrue(
      "Idle arm should stay near natural straight extension (>= 85% reach), was $totalReach",
      totalReach >= (upperLen + foreLen) * 0.85f,
    )
  }
}
