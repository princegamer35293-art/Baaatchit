package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ChatMessage

@Composable
fun ChatMessageCard(
  message: ChatMessage,
  onReplay: (Boolean) -> Unit,
  onToggleExplain: () -> Unit,
  onSaveWord: () -> Unit,
  modifier: Modifier = Modifier,
) {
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
      ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
          Text(
            text = "You",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.72f),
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
  } else {
    Row(
      modifier = modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.Start,
    ) {
      Surface(
        modifier = Modifier.widthIn(max = 340.dp),
        shape =
          RoundedCornerShape(
            topStart = 6.dp,
            topEnd = 20.dp,
            bottomStart = 20.dp,
            bottomEnd = 20.dp,
          ),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
      ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = "NOVA",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
            )
          }

          Spacer(modifier = Modifier.height(4.dp))

          Text(
            text = message.spokenText,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )

          if (message.grammarTip.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.78f),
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
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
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
              onClick = { onReplay(false) },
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
              onClick = { onReplay(true) },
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
                onClick = onToggleExplain,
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
              onClick = onSaveWord,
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
