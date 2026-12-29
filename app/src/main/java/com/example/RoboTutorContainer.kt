package com.example

import android.content.Context
import com.example.ai.AiSpeechService
import com.example.ai.GeminiTutorService
import com.example.data.FirestoreTutorRepository
import com.example.voice.RobotVoiceEngine
import com.google.firebase.firestore.FirebaseFirestore

class RoboTutorContainer(context: Context) {
  private val appContext = context.applicationContext

  val firestoreDb: FirebaseFirestore by lazy {
    FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
  }

  val repository: FirestoreTutorRepository by lazy { FirestoreTutorRepository(firestoreDb) }
  val geminiTutorService: GeminiTutorService by lazy { GeminiTutorService() }
  val aiSpeechService: AiSpeechService by lazy { AiSpeechService() }
  val voiceEngine: RobotVoiceEngine by lazy { RobotVoiceEngine(appContext) }
}
