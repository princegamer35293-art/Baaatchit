package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "saved_phrases")
data class SavedPhraseEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val wordOrPhrase: String,
  val meaningAndExample: String,
  val grammarTip: String,
  val scenarioTitle: String,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "chat_history")
data class ChatHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val sessionId: String,
  val scenarioId: String,
  val isFromUser: Boolean,
  val spokenText: String,
  val hinglishExplanation: String,
  val grammarTip: String,
  val vocabWord: String,
  val vocabMeaning: String,
  val timestamp: Long = System.currentTimeMillis(),
)

@Dao
interface PhrasebookDao {
  @Query("SELECT * FROM saved_phrases ORDER BY createdAt DESC")
  fun getAllSavedPhrases(): Flow<List<SavedPhraseEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSavedPhrase(phrase: SavedPhraseEntity): Long

  @Query("DELETE FROM saved_phrases WHERE id = :id")
  suspend fun deleteSavedPhrase(id: Long)

  @Query("SELECT * FROM chat_history ORDER BY timestamp DESC LIMIT 100")
  fun getRecentHistory(): Flow<List<ChatHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertHistoryItem(item: ChatHistoryEntity)

  @Query("DELETE FROM chat_history")
  suspend fun clearHistory()
}

@Database(
  entities = [SavedPhraseEntity::class, ChatHistoryEntity::class],
  version = 1,
  exportSchema = false,
)
abstract class PhrasebookDatabase : RoomDatabase() {
  abstract fun phrasebookDao(): PhrasebookDao

  companion object {
    @Volatile private var INSTANCE: PhrasebookDatabase? = null

    fun getInstance(context: Context): PhrasebookDatabase {
      return INSTANCE
        ?: synchronized(this) {
          val instance =
            Room.databaseBuilder(
                context.applicationContext,
                PhrasebookDatabase::class.java,
                "robotutor_local.db",
              )
              .build()
          INSTANCE = instance
          instance
        }
    }
  }
}
