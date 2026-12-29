package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val TAG = "FirestoreTutorRepo"

class FirestoreTutorRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private fun requireUserId(): String {
    return auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google before accessing cloud data.")
  }

  fun observePreferences(userId: String): Flow<TutorPreferences> = flow {
    val path = "users/$userId"
    emit(TutorPreferences())
    db.collection("users")
      .document(userId)
      .snapshots()
      .map { snapshot ->
        if (!snapshot.exists()) {
          TutorPreferences()
        } else {
          val doc =
            snapshot.toObject(
              UserProfileDoc::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            ) ?: UserProfileDoc()
          TutorPreferences(
            displayName = doc.displayName,
            level = TutorLevel.entries.firstOrNull { it.name == doc.tutorLevel } ?: TutorLevel.BEGINNER,
            explainInHinglish = doc.explainInHinglish,
            liveCallAutoListen = doc.liveCallAutoListen,
            speechSpeed =
              SpeechSpeed.entries.firstOrNull { it.name == doc.speechSpeed } ?: SpeechSpeed.NATURAL,
            voiceAccent =
              VoiceAccent.entries.firstOrNull { it.name == doc.voiceAccent } ?: VoiceAccent.INDIA,
            voicePersona =
              VoicePersona.entries.firstOrNull { it.apiName == doc.voicePersona }
                ?: VoicePersona.ZEPHYR,
            selectedScenarioId = doc.selectedScenarioId.ifBlank { PracticeScenarios.all.first().id },
          )
        }
      }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == userId) {
          handleFirestoreError(exceptionToLog, OperationType.GET, path)
        }
        throw error
      }
      .collect { emit(it) }
  }

  fun observeSavedPhrases(userId: String): Flow<List<SavedPhraseDoc>> =
    db.collection("users")
      .document(userId)
      .collection("saved_phrases")
      .orderBy("createdAt", Query.Direction.DESCENDING)
      .snapshots()
      .map { snapshot ->
        snapshot.toObjects(
          SavedPhraseDoc::class.java,
          DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
        )
      }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == userId) {
          handleFirestoreError(
            exceptionToLog,
            OperationType.LIST,
            "users/$userId/saved_phrases",
          )
        }
        throw error
      }

  fun observeChatTurns(userId: String): Flow<List<ChatTurnDoc>> =
    db.collection("users")
      .document(userId)
      .collection("chat_turns")
      .orderBy("createdAt", Query.Direction.DESCENDING)
      .limit(100)
      .snapshots()
      .map { snapshot ->
        snapshot.toObjects(
          ChatTurnDoc::class.java,
          DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
        )
      }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == userId) {
          handleFirestoreError(
            exceptionToLog,
            OperationType.LIST,
            "users/$userId/chat_turns",
          )
        }
        throw error
      }

  suspend fun ensureUserProfile(userId: String, displayName: String): Result<Unit> {
    val docPath = "users/$userId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user mismatch." }
      val docRef = db.collection("users").document(uid)
      val existing = docRef.get().await()
      if (!existing.exists()) {
        val safeName = displayName.trim().take(80)
        val payload =
          mapOf(
            "userId" to uid,
            "displayName" to safeName,
            "tutorLevel" to TutorLevel.BEGINNER.name,
            "explainInHinglish" to true,
            "liveCallAutoListen" to true,
            "speechSpeed" to SpeechSpeed.NATURAL.name,
            "voiceAccent" to VoiceAccent.INDIA.name,
            "voicePersona" to VoicePersona.ZEPHYR.apiName,
            "selectedScenarioId" to PracticeScenarios.all.first().id,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        docRef.set(payload).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updatePreferenceFields(
    userId: String,
    updates: Map<String, Any>,
  ): Result<Unit> {
    val docPath = "users/$userId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user mismatch." }
      val docRef = db.collection("users").document(uid)
      val snapshot = docRef.get().await()
      if (!snapshot.exists()) {
        ensureUserProfile(uid, auth.currentUser?.displayName.orEmpty()).getOrThrow()
      }
      val payload = updates.toMutableMap().apply { put("updatedAt", FieldValue.serverTimestamp()) }
      docRef.update(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun savePhrase(
    userId: String,
    wordOrPhrase: String,
    meaningAndExample: String,
    grammarTip: String,
    scenarioTitle: String,
  ): Result<Unit> {
    var docPath = "users/$userId/saved_phrases"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user mismatch." }
      val safeWord = wordOrPhrase.trim().take(160)
      require(safeWord.isNotEmpty()) { "Word or phrase must not be blank." }
      val docRef = db.collection("users").document(uid).collection("saved_phrases").document()
      docPath = docRef.path
      val payload =
        mapOf(
          "userId" to uid,
          "wordOrPhrase" to safeWord,
          "meaningAndExample" to meaningAndExample.trim().take(600),
          "grammarTip" to grammarTip.trim().take(500),
          "scenarioTitle" to scenarioTitle.trim().ifBlank { "Daily Free Talk" }.take(100),
          "createdAt" to FieldValue.serverTimestamp(),
        )
      docRef.set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun deletePhrase(userId: String, phraseId: String): Result<Unit> {
    val docPath = "users/$userId/saved_phrases/$phraseId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user mismatch." }
      require(phraseId.isNotBlank()) { "Phrase ID must not be blank." }
      db.collection("users").document(uid).collection("saved_phrases").document(phraseId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }

  suspend fun logChatTurn(
    userId: String,
    sessionId: String,
    scenarioId: String,
    isFromUser: Boolean,
    spokenText: String,
    hinglishExplanation: String = "",
    grammarTip: String = "",
    vocabWord: String = "",
    vocabMeaning: String = "",
  ): Result<Unit> {
    var docPath = "users/$userId/chat_turns"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user mismatch." }
      val safeText = spokenText.trim().take(2000)
      require(safeText.isNotEmpty()) { "Spoken text must not be blank." }
      val docRef = db.collection("users").document(uid).collection("chat_turns").document()
      docPath = docRef.path
      val payload =
        mapOf(
          "userId" to uid,
          "sessionId" to sessionId.take(80).ifBlank { "default" },
          "scenarioId" to scenarioId.take(64).ifBlank { "free_talk" },
          "senderRole" to if (isFromUser) "user" else "tutor",
          "spokenText" to safeText,
          "hinglishExplanation" to hinglishExplanation.trim().take(2000),
          "grammarTip" to grammarTip.trim().take(1000),
          "vocabWord" to vocabWord.trim().take(160),
          "vocabMeaning" to vocabMeaning.trim().take(600),
          "createdAt" to FieldValue.serverTimestamp(),
        )
      docRef.set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Failed to log chat turn", e)
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun clearHistory(userId: String): Result<Unit> {
    val path = "users/$userId/chat_turns"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user mismatch." }
      val snapshot = db.collection("users").document(uid).collection("chat_turns").get().await()
      if (!snapshot.isEmpty) {
        snapshot.documents.chunked(400).forEach { chunk ->
          val batch = db.batch()
          chunk.forEach { batch.delete(it.reference) }
          batch.commit().await()
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }
}
