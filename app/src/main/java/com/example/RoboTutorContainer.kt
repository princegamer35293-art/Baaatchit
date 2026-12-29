package com.example

import android.content.Context
import com.example.ai.GeminiTutorService
import com.example.data.TutorRepository
import com.example.data.local.PhrasebookDatabase
import com.example.voice.RobotVoiceEngine

class RoboTutorContainer(context: Context) {
  private val appContext = context.applicationContext
  private val database: PhrasebookDatabase by lazy { PhrasebookDatabase.getInstance(appContext) }
  val repository: TutorRepository by lazy {
    TutorRepository(appContext, database.phrasebookDao())
  }
  val geminiTutorService: GeminiTutorService by lazy { GeminiTutorService() }
  val voiceEngine: RobotVoiceEngine by lazy { RobotVoiceEngine(appContext) }
}
