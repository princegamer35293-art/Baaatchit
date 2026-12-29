package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ChatTurnDoc
import com.example.data.SavedPhraseDoc
import com.example.ui.CloudUiState

@Composable
fun PhrasebookScreen(
  savedPhrasesState: CloudUiState<List<SavedPhraseDoc>>,
  chatHistoryState: CloudUiState<List<ChatTurnDoc>>,
  onSpeakWord: (String) -> Unit,
  onDeletePhrase: (String) -> Unit,
  onClearHistory: () -> Unit,
  modifier: Modifier = Modifier,
  tutorName: String = "Nova",
) {
  var showHistoryTab by rememberSaveable { mutableStateOf(false) }
  var searchQuery by rememberSaveable { mutableStateOf("") }
  val haptics = LocalHapticFeedback.current

  val savedCount = (savedPhrasesState as? CloudUiState.Success)?.data?.size ?: 0
  val historyCount = (chatHistoryState as? CloudUiState.Success)?.data?.size ?: 0

  Column(
    modifier = modifier.fillMaxSize().padding(horizontal = 16.dp).widthIn(max = 680.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column {
        Text(
          text = "My Phrasebook",
          style = MaterialTheme.typography.headlineMedium,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "Vocabulary & spoken turns with $tutorName",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (showHistoryTab && historyCount > 0) {
        TextButton(onClick = onClearHistory) { Text("Clear Log") }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      PhrasebookStatTile(
        title = "Saved Words",
        value = savedCount.toString(),
        icon = Icons.Filled.Bookmark,
        accentColor = MaterialTheme.colorScheme.primary,
        selected = !showHistoryTab,
        onClick = { showHistoryTab = false },
        modifier = Modifier.weight(1f),
      )
      PhrasebookStatTile(
        title = "Talk Turns",
        value = historyCount.toString(),
        icon = Icons.Filled.History,
        accentColor = MaterialTheme.colorScheme.secondary,
        selected = showHistoryTab,
        onClick = { showHistoryTab = true },
        modifier = Modifier.weight(1f),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = !showHistoryTab,
        onClick = { showHistoryTab = false },
        label = { Text("Saved Words ($savedCount)") },
        leadingIcon = {
          Icon(
            imageVector = Icons.Filled.Bookmark,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
        },
        colors =
          FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
          ),
        modifier = Modifier.testTag("tab_saved_words"),
      )
      FilterChip(
        selected = showHistoryTab,
        onClick = { showHistoryTab = true },
        label = { Text("Talk Log ($historyCount)") },
        leadingIcon = {
          Icon(
            imageVector = Icons.Filled.History,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
        },
        colors =
          FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
          ),
        modifier = Modifier.testTag("tab_talk_log"),
      )
    }

    OutlinedTextField(
      value = searchQuery,
      onValueChange = { searchQuery = it },
      singleLine = true,
      placeholder = {
        Text(
          text =
            if (!showHistoryTab) "Search saved words, tips, or scenarios..."
            else "Search conversation history...",
          style = MaterialTheme.typography.bodyMedium,
        )
      },
      leadingIcon = {
        Icon(
          imageVector = Icons.Filled.Search,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
        )
      },
      trailingIcon = {
        AnimatedVisibility(visible = searchQuery.isNotEmpty()) {
          IconButton(onClick = { searchQuery = "" }) {
            Icon(
              imageVector = Icons.Filled.Close,
              contentDescription = "Clear search",
              modifier = Modifier.size(18.dp),
            )
          }
        }
      },
      shape = RoundedCornerShape(24.dp),
      colors =
        OutlinedTextFieldDefaults.colors(
          focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
          unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
          focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
          unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
      modifier =
        Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("phrasebook_search_input"),
    )

    val trimmedQuery = searchQuery.trim()

    if (!showHistoryTab) {
      when (savedPhrasesState) {
        CloudUiState.Loading -> LoadingBox()
        is CloudUiState.Error -> ErrorBox(savedPhrasesState.message)
        is CloudUiState.Success -> {
          val allPhrases = savedPhrasesState.data
          val filteredPhrases =
            remember(allPhrases, trimmedQuery) {
              if (trimmedQuery.isEmpty()) allPhrases
              else {
                allPhrases.filter {
                  it.wordOrPhrase.contains(trimmedQuery, ignoreCase = true) ||
                    it.meaningAndExample.contains(trimmedQuery, ignoreCase = true) ||
                    it.scenarioTitle.contains(trimmedQuery, ignoreCase = true) ||
                    it.grammarTip.contains(trimmedQuery, ignoreCase = true)
                }
              }
            }
          if (allPhrases.isEmpty()) {
            EmptyStateBox(
              icon = Icons.Filled.Bookmark,
              title = stringResource(R.string.empty_saved_title),
              body = stringResource(R.string.empty_saved_body, tutorName),
            )
          } else if (filteredPhrases.isEmpty()) {
            EmptyStateBox(
              icon = Icons.Filled.Search,
              title = "No matching words",
              body = "No saved phrase matched \"$trimmedQuery\". Try another keyword.",
            )
          } else {
            LazyColumn(
              modifier = Modifier.fillMaxSize(),
              contentPadding = PaddingValues(bottom = 24.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              items(filteredPhrases, key = { it.id }) { phrase ->
                Surface(
                  shape = MaterialTheme.shapes.large,
                  color = MaterialTheme.colorScheme.surfaceContainerLow,
                  tonalElevation = 1.dp,
                  border =
                    BorderStroke(
                      width = 1.dp,
                      color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    ),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = phrase.wordOrPhrase,
                          style = MaterialTheme.typography.titleLarge,
                          fontWeight = FontWeight.SemiBold,
                          color = MaterialTheme.colorScheme.primary,
                        )
                        Surface(
                          shape = RoundedCornerShape(8.dp),
                          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                          modifier = Modifier.padding(top = 4.dp),
                        ) {
                          Text(
                            text = phrase.scenarioTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                          )
                        }
                      }
                      IconButton(
                        onClick = {
                          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                          onSpeakWord(phrase.wordOrPhrase)
                        },
                      ) {
                        Icon(
                          imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                          contentDescription = "Pronounce word",
                          tint = MaterialTheme.colorScheme.primary,
                          modifier = Modifier.size(22.dp),
                        )
                      }
                      IconButton(
                        onClick = {
                          haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                          onDeletePhrase(phrase.id)
                        },
                      ) {
                        Icon(
                          imageVector = Icons.Filled.DeleteOutline,
                          contentDescription = "Delete saved word",
                          tint = MaterialTheme.colorScheme.onSurfaceVariant,
                          modifier = Modifier.size(22.dp),
                        )
                      }
                    }
                    if (phrase.meaningAndExample.isNotBlank()) {
                      Spacer(modifier = Modifier.height(8.dp))
                      Text(
                        text = phrase.meaningAndExample,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                      )
                    }
                    if (phrase.grammarTip.isNotBlank()) {
                      Spacer(modifier = Modifier.height(8.dp))
                      Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.38f),
                      ) {
                        Text(
                          text = "Tip: ${phrase.grammarTip}",
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.tertiary,
                          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    } else {
      when (chatHistoryState) {
        CloudUiState.Loading -> LoadingBox()
        is CloudUiState.Error -> ErrorBox(chatHistoryState.message)
        is CloudUiState.Success -> {
          val allTurns = chatHistoryState.data
          val filteredTurns =
            remember(allTurns, trimmedQuery) {
              if (trimmedQuery.isEmpty()) allTurns
              else {
                allTurns.filter {
                  it.spokenText.contains(trimmedQuery, ignoreCase = true) ||
                    it.grammarTip.contains(trimmedQuery, ignoreCase = true)
                }
              }
            }
          if (allTurns.isEmpty()) {
            EmptyStateBox(
              icon = Icons.Filled.History,
              title = "No conversation logs yet",
              body = "Your spoken and typed English practice turns with $tutorName will appear here.",
            )
          } else if (filteredTurns.isEmpty()) {
            EmptyStateBox(
              icon = Icons.Filled.Search,
              title = "No matching logs",
              body = "No conversation turn matched \"$trimmedQuery\". Try another keyword.",
            )
          } else {
            LazyColumn(
              modifier = Modifier.fillMaxSize(),
              contentPadding = PaddingValues(bottom = 24.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              items(filteredTurns, key = { it.id }) { item ->
                val isUser = item.senderRole == "user"
                val accentColor =
                  if (isUser) MaterialTheme.colorScheme.secondary
                  else MaterialTheme.colorScheme.primary
                Surface(
                  shape = MaterialTheme.shapes.large,
                  color = MaterialTheme.colorScheme.surfaceContainerLow,
                  tonalElevation = 1.dp,
                  border =
                    BorderStroke(
                      width = 1.dp,
                      color = accentColor.copy(alpha = 0.25f),
                    ),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accentColor.copy(alpha = 0.14f),
                      ) {
                        Text(
                          text = if (isUser) "YOU" else tutorName.uppercase(),
                          style = MaterialTheme.typography.labelSmall,
                          fontWeight = FontWeight.Bold,
                          color = accentColor,
                          modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                      }
                      Spacer(modifier = Modifier.height(6.dp))
                      Text(
                        text = item.spokenText,
                        style = MaterialTheme.typography.bodyLarge,
                      )
                      if (item.grammarTip.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                          text = item.grammarTip,
                          style = MaterialTheme.typography.bodyMedium,
                          color = MaterialTheme.colorScheme.tertiary,
                        )
                      }
                    }
                    IconButton(
                      onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSpeakWord(item.spokenText)
                      },
                    ) {
                      Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Listen",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PhrasebookStatTile(
  title: String,
  value: String,
  icon: ImageVector,
  accentColor: Color,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(18.dp),
    color =
      if (selected) accentColor.copy(alpha = 0.12f)
      else MaterialTheme.colorScheme.surfaceContainerLow,
    border =
      BorderStroke(
        width = if (selected) 1.5.dp else 1.dp,
        color =
          if (selected) accentColor.copy(alpha = 0.55f)
          else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
      ),
    modifier = modifier,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = accentColor.copy(alpha = 0.16f),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = accentColor,
          modifier = Modifier.padding(8.dp).size(20.dp),
        )
      }
      Column {
        Text(
          text = value,
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = title,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun LoadingBox() {
  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    CircularProgressIndicator()
  }
}

@Composable
private fun ErrorBox(message: String) {
  Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
    Text(
      text = message,
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.error,
      textAlign = TextAlign.Center,
    )
  }
}

@Composable
private fun EmptyStateBox(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  body: String,
) {
  Column(
    modifier = Modifier.fillMaxSize().padding(32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
      modifier = Modifier.size(56.dp),
    )
    Spacer(modifier = Modifier.height(14.dp))
    Text(
      text = title,
      style = MaterialTheme.typography.titleLarge,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = body,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
  }
}
