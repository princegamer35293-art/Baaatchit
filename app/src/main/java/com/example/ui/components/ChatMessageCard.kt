package com.example.ui.components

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ChatMessage

@Composable
fun ChatMessageCard(
  message: ChatMessage,
  tutorName: String = "Nova",
  onReplay: (Boolean) -> Unit,
  onToggleExplain: () -> Unit,
  onSaveWord: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val haptic = LocalHapticFeedback.current

  if (message.isFromUser) {
    Row(
      modifier = modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.End,
    ) {
      Surface(
        modifier = Modifier.widthIn(max = 310.dp),
        shape =
          RoundedCornerShape(
            topStart = 20.dp,
            topEnd = 6.dp,
            bottomStart = 20.dp,
            bottomEnd = 20.dp,
          ),
        color = MaterialTheme.colorScheme.secondaryContainer,
        border =
          BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f),
          ),
        tonalElevation = 2.dp,
      ) {
        Box(
          modifier =
            Modifier.background(
              Brush.linearGradient(
                listOf(
                  MaterialTheme.colorScheme.secondaryContainer,
                  MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                )
              )
            )
              .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
          Column {
            Text(
              text = "YOU",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = message.spokenText,
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
          }
        }
      }
    }
  } else {
    Row(
      modifier = modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.Start,
    ) {
      Surface(
        modifier = Modifier.widthIn(max = 344.dp),
        shape =
          RoundedCornerShape(
            topStart = 6.dp,
            topEnd = 20.dp,
            bottomStart = 20.dp,
            bottomEnd = 20.dp,
          ),
        color = MaterialTheme.colorScheme.surface,
        border =
          BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
          ),
        tonalElevation = 4.dp,
      ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            ) {
              Text(
                text = tutorName.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              )
            }
          }

          Spacer(modifier = Modifier.height(6.dp))

          Text(
            text = message.spokenText,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )

          if (message.grammarTip.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.80f),
              border =
                BorderStroke(
                  0.8.dp,
                  MaterialTheme.colorScheme.tertiary.copy(alpha = 0.30f),
                ),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Top,
              ) {
                Icon(
                  imageVector = Icons.Filled.Lightbulb,
                  contentDescription = "Grammar tip",
                  tint = MaterialTheme.colorScheme.tertiary,
                  modifier = Modifier.size(18.dp).padding(top = 2.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = message.grammarTip,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
              }
            }
          }

          AnimatedVisibility(
            visible = message.showExplanation && message.hinglishExplanation.isNotBlank()
          ) {
            Column {
              Spacer(modifier = Modifier.height(8.dp))
              Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
              ) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                  Text(
                    text = "Samjhao (Hinglish Helper)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                  Spacer(modifier = Modifier.height(3.dp))
                  Text(
                    text = message.hinglishExplanation,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                }
              }
            }
          }

          if (message.vocabularyWord.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            ) {
              Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                Text(
                  text = "Word to Know: ${message.vocabularyWord}",
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.primary,
                )
                if (message.vocabularyMeaning.isNotBlank()) {
                  Spacer(modifier = Modifier.height(2.dp))
                  Text(
                    text = message.vocabularyMeaning,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }

          // Action Row (48.dp touch targets preserved by unsized IconButtons)
          Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onReplay(false)
              },
              modifier = Modifier.testTag("replay_button_${message.id}"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = "Replay voice",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
            }

            IconButton(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onReplay(true)
              },
              modifier = Modifier.testTag("slow_replay_button_${message.id}"),
            ) {
              Icon(
                imageVector = Icons.Filled.SlowMotionVideo,
                contentDescription = "Speak slowly",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
            }

            if (message.hinglishExplanation.isNotBlank()) {
              IconButton(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  onToggleExplain()
                },
                modifier = Modifier.testTag("explain_button_${message.id}"),
              ) {
                Icon(
                  imageVector = Icons.Filled.Translate,
                  contentDescription = "Toggle Hinglish explanation",
                  tint =
                    if (message.showExplanation) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(20.dp),
                )
              }
            }

            Spacer(modifier = Modifier.weight(1f))

            IconButton(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSaveWord()
              },
              modifier = Modifier.testTag("save_word_button_${message.id}"),
            ) {
              Icon(
                imageVector =
                  if (message.isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                contentDescription =
                  if (message.isSaved) "Saved to Phrasebook" else "Save word or tip",
                tint =
                  if (message.isSaved) MaterialTheme.colorScheme.tertiary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
fun ThinkingIndicatorBubble(
  tutorName: String,
  modifier: Modifier = Modifier,
) {
  val transition = rememberInfiniteTransition(label = "thinking_dots")
  val dot0 by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = -5f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(420, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "dot0",
    )
  val dot1 by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = -5f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(420, delayMillis = 140, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "dot1",
    )
  val dot2 by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = -5f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(420, delayMillis = 280, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "dot2",
    )

  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.Start,
  ) {
    Surface(
      shape =
        RoundedCornerShape(
          topStart = 6.dp,
          topEnd = 18.dp,
          bottomStart = 18.dp,
          bottomEnd = 18.dp,
        ),
      color = MaterialTheme.colorScheme.surface,
      border =
        BorderStroke(
          1.dp,
          MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f),
        ),
      tonalElevation = 4.dp,
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "$tutorName is thinking",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.tertiary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          listOf(dot0, dot1, dot2).forEach { dy ->
            Box(
              modifier =
                Modifier.size(7.dp)
                  .graphicsLayer { translationY = dy.dp.toPx() }
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.tertiary)
            )
          }
        }
      }
    }
  }
}
