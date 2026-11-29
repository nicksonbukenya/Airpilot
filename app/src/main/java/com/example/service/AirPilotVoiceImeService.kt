package com.example.service

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.example.engine.AirPilotBus
import com.example.engine.ServiceControlCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class AirPilotVoiceImeService : InputMethodService() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var statusJob: Job? = null
  private var statusLabel: TextView? = null
  private var micButton: Button? = null

  override fun onCreate() {
    super.onCreate()
    instance = this
    AirPilotBus.setImeActive(true)
  }

  override fun onDestroy() {
    super.onDestroy()
    if (instance === this) {
      instance = null
    }
    AirPilotBus.setImeActive(false)
    serviceScope.cancel()
  }

  override fun onCreateInputView(): View {
    val dp = resources.displayMetrics.density
    val root =
      LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Color.parseColor("#090D16"))
        setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt())
      }

    val statusTv =
      TextView(this).apply {
        text = "AirPilot Voice Keyboard • Ready"
        setTextColor(Color.parseColor("#00E5FF"))
        textSize = 13f
        setPadding(0, 0, 0, (10 * dp).toInt())
      }
    statusLabel = statusTv
    root.addView(statusTv)

    val row =
      LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
      }

    val speakBtn =
      createActionButton(
        label = "Dictate",
        bgColor = Color.parseColor("#003845"),
        textColor = Color.parseColor("#99F3FF"),
        dp = dp,
      ) {
        AirPilotBus.setDictationMode(true)
        AirPilotBus.emitControlCommand(ServiceControlCommand.StartPilot)
      }
    micButton = speakBtn

    val backspaceBtn =
      createActionButton(
        label = "Del Word",
        bgColor = Color.parseColor("#182235"),
        textColor = Color.parseColor("#F1F5FB"),
        dp = dp,
      ) {
        deleteLastWord()
      }

    val sendBtn =
      createActionButton(
        label = "Send / Go",
        bgColor = Color.parseColor("#003E1F"),
        textColor = Color.parseColor("#9EFFC3"),
        dp = dp,
      ) {
        performEnterOrSend()
      }

    val switchBtn =
      createActionButton(
        label = "Keyboard",
        bgColor = Color.parseColor("#182235"),
        textColor = Color.parseColor("#9FB0CA"),
        dp = dp,
      ) {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          switchToNextInputMethod(false)
        } else {
          imm.showInputMethodPicker()
        }
      }

    row.addView(speakBtn, weightedParams(1.3f, dp))
    row.addView(backspaceBtn, weightedParams(1f, dp))
    row.addView(sendBtn, weightedParams(1.1f, dp))
    row.addView(switchBtn, weightedParams(1f, dp))
    root.addView(row)

    statusJob?.cancel()
    statusJob =
      serviceScope.launch {
        combine(
          AirPilotBus.isVoiceListening,
          AirPilotBus.isDictationMode,
          AirPilotBus.partialTranscript,
        ) { listening, dictating, partial ->
          Triple(listening, dictating, partial)
        }.collect { (listening, dictating, partial) ->
          statusLabel?.text =
            when {
              partial.isNotBlank() -> "Hearing: \"$partial\""
              listening && dictating -> "Voice Dictation Active — Speak to type"
              listening -> "Voice Commands Active — Say \"Type ...\""
              else -> "AirPilot Voice Keyboard • Tap Dictate"
            }
          micButton?.text = if (listening) "Listening" else "Dictate"
        }
      }

    return root
  }

  private fun createActionButton(
    label: String,
    bgColor: Int,
    textColor: Int,
    dp: Float,
    onClick: () -> Unit,
  ): Button {
    return Button(this).apply {
      text = label
      isAllCaps = false
      textSize = 13f
      setTextColor(textColor)
      minHeight = (48 * dp).toInt()
      background =
        GradientDrawable().apply {
          setColor(bgColor)
          cornerRadius = 14 * dp
        }
      setOnClickListener { onClick() }
    }
  }

  private fun weightedParams(weight: Float, dp: Float): LinearLayout.LayoutParams {
    return LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight).apply {
      marginEnd = (6 * dp).toInt()
    }
  }

  fun commitVoiceText(text: String): Boolean {
    val ic = currentInputConnection ?: return false
    val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
    val toCommit =
      if (
        before.isNotEmpty() &&
          !before.endsWith(" ") &&
          !before.endsWith("\n") &&
          !text.startsWith("\n") &&
          text !in listOf(",", ".", "!", "?")
      ) {
        " $text"
      } else {
        text
      }
    return ic.commitText(toCommit, 1)
  }

  fun deleteLastWord(): Boolean {
    val ic = currentInputConnection ?: return false
    val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return false
    if (before.isEmpty()) return false
    val trimmed = before.trimEnd()
    val trailingSpaces = before.length - trimmed.length
    val lastBoundary = trimmed.lastIndexOfAny(charArrayOf(' ', '\n'))
    val charsToDelete =
      if (lastBoundary >= 0) {
        (trimmed.length - lastBoundary - 1) + trailingSpaces
      } else {
        before.length
      }
    return ic.deleteSurroundingText(charsToDelete.coerceAtLeast(1), 0)
  }

  fun clearAll(): Boolean {
    val ic = currentInputConnection ?: return false
    val before = ic.getTextBeforeCursor(1000, 0)?.length ?: 0
    val after = ic.getTextAfterCursor(1000, 0)?.length ?: 0
    return ic.deleteSurroundingText(before, after)
  }

  fun performEnterOrSend(): Boolean {
    val ic = currentInputConnection ?: return false
    val info = currentInputEditorInfo
    val actionId =
      if (info != null) {
        info.imeOptions and EditorInfo.IME_MASK_ACTION
      } else {
        EditorInfo.IME_ACTION_NONE
      }
    return if (
      actionId != EditorInfo.IME_ACTION_NONE && actionId != EditorInfo.IME_ACTION_UNSPECIFIED
    ) {
      ic.performEditorAction(actionId)
    } else {
      ic.commitText("\n", 1)
    }
  }

  companion object {
    @Volatile
    var instance: AirPilotVoiceImeService? = null
      private set
  }
}
