package com.example.engine

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import com.example.data.VoiceShortcut
import java.util.Locale

class VoiceRecognitionManager(
  private val context: Context,
  private val onTranscriptReady: (String) -> Unit,
) {
  private val mainHandler = Handler(Looper.getMainLooper())
  private var speechRecognizer: SpeechRecognizer? = null
  private var textToSpeech: TextToSpeech? = null
  private var ttsReady = false

  private var shouldKeepListening = false
  private var isPausedForTts = false
  private var isRecognizing = false

  var autoPunctuation: Boolean = true
  var customShortcuts: List<VoiceShortcut> = emptyList()

  init {
    initTts()
  }

  private fun initTts() {
    textToSpeech =
      TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
          textToSpeech?.language = Locale.getDefault()
          textToSpeech?.setSpeechRate(1.08f)
          ttsReady = true
          textToSpeech?.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
              override fun onStart(utteranceId: String?) {
                isPausedForTts = true
              }

              override fun onDone(utteranceId: String?) {
                isPausedForTts = false
                if (shouldKeepListening) {
                  mainHandler.postDelayed({ startRecognitionInternal() }, 180L)
                }
              }

              @Deprecated("Deprecated in Java")
              override fun onError(utteranceId: String?) {
                isPausedForTts = false
                if (shouldKeepListening) {
                  mainHandler.postDelayed({ startRecognitionInternal() }, 250L)
                }
              }
            }
          )
        }
      }
  }

  fun hasMicPermission(): Boolean {
    return ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED
  }

  fun startListening() {
    mainHandler.post {
      if (!hasMicPermission()) {
        AirPilotBus.setVoiceListening(false)
        AirPilotBus.setActionFeedback("Microphone permission required for voice control")
        return@post
      }
      if (!SpeechRecognizer.isRecognitionAvailable(context)) {
        AirPilotBus.setVoiceListening(false)
        AirPilotBus.setActionFeedback("Speech recognition service unavailable on device")
        return@post
      }
      shouldKeepListening = true
      AirPilotBus.setVoiceListening(true)
      if (!isRecognizing && !isPausedForTts) {
        startRecognitionInternal()
      }
    }
  }

  fun stopListening() {
    mainHandler.post {
      shouldKeepListening = false
      isRecognizing = false
      mainHandler.removeCallbacksAndMessages(null)
      runCatching { speechRecognizer?.stopListening() }
      runCatching { speechRecognizer?.cancel() }
      AirPilotBus.setVoiceListening(false)
      AirPilotBus.updatePartialTranscript("")
    }
  }

  fun speak(text: String) {
    if (!ttsReady || text.isBlank()) return
    mainHandler.post {
      if (isRecognizing) {
        isPausedForTts = true
        isRecognizing = false
        runCatching { speechRecognizer?.cancel() }
      }
      val params = Bundle().apply { putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "ap_tts") }
      textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "ap_tts")
    }
  }

  fun release() {
    stopListening()
    mainHandler.post {
      runCatching { speechRecognizer?.destroy() }
      speechRecognizer = null
      runCatching { textToSpeech?.stop() }
      runCatching { textToSpeech?.shutdown() }
      textToSpeech = null
    }
  }

  private fun ensureRecognizer(): SpeechRecognizer {
    val current = speechRecognizer
    if (current != null) return current
    val sr =
      if (
        !AirPilotBus.isNetworkOnline.value &&
          Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
          SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
      ) {
        SpeechRecognizer.createOnDeviceSpeechRecognizer(context.applicationContext)
      } else {
        SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
      }
    return sr.also {
      it.setRecognitionListener(listener)
      speechRecognizer = it
    }
  }

  private fun startRecognitionInternal() {
    if (!shouldKeepListening || isPausedForTts || isRecognizing) return
    if (!hasMicPermission()) return

    val sr = ensureRecognizer()
    val intent =
      Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        if (!AirPilotBus.isNetworkOnline.value) {
          putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
      }

    runCatching {
        isRecognizing = true
        sr.startListening(intent)
      }
      .onFailure {
        isRecognizing = false
        scheduleRestart(600L)
      }
  }

  private fun scheduleRestart(delayMs: Long) {
    if (!shouldKeepListening || isPausedForTts) return
    mainHandler.removeCallbacks(restartRunnable)
    mainHandler.postDelayed(restartRunnable, delayMs)
  }

  private val restartRunnable = Runnable { startRecognitionInternal() }

  private val listener =
    object : RecognitionListener {
      override fun onReadyForSpeech(params: Bundle?) {
        AirPilotBus.setVoiceListening(true)
      }

      override fun onBeginningOfSpeech() {}

      override fun onRmsChanged(rmsdB: Float) {
        AirPilotBus.updateMicRmsDb(rmsdB.coerceAtLeast(0f))
      }

      override fun onBufferReceived(buffer: ByteArray?) {}

      override fun onEndOfSpeech() {
        isRecognizing = false
      }

      override fun onError(error: Int) {
        isRecognizing = false
        AirPilotBus.updateMicRmsDb(0f)
        when (error) {
          SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
            shouldKeepListening = false
            AirPilotBus.setVoiceListening(false)
            AirPilotBus.setActionFeedback("Microphone permission denied")
          }
          SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
            runCatching { speechRecognizer?.cancel() }
            scheduleRestart(750L)
          }
          SpeechRecognizer.ERROR_NO_MATCH,
          SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
            scheduleRestart(220L)
          }
          else -> {
            runCatching {
              speechRecognizer?.destroy()
              speechRecognizer = null
            }
            scheduleRestart(600L)
          }
        }
      }

      override fun onResults(results: Bundle?) {
        isRecognizing = false
        AirPilotBus.updateMicRmsDb(0f)
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val best = matches?.firstOrNull()?.trim().orEmpty()
        if (best.isNotEmpty()) {
          AirPilotBus.updateFinalTranscript(best)
          onTranscriptReady(best)
        }
        scheduleRestart(180L)
      }

      override fun onPartialResults(partialResults: Bundle?) {
        val partial =
          partialResults
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (partial.isNotEmpty()) {
          AirPilotBus.updatePartialTranscript(partial)
        }
      }

      override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
