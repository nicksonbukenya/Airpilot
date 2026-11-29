package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.engine.AirPilotBus
import java.util.ArrayDeque

class AirPilotAccessibilityService : AccessibilityService() {

  override fun onServiceConnected() {
    super.onServiceConnected()
    instance = this
    AirPilotBus.setAccessibilityConnected(true)
  }

  override fun onDestroy() {
    super.onDestroy()
    if (instance === this) {
      instance = null
    }
    AirPilotBus.setAccessibilityConnected(false)
    AirPilotBus.updateFocusedField(null, null, false)
  }

  override fun onUnbind(intent: android.content.Intent?): Boolean {
    if (instance === this) {
      instance = null
    }
    AirPilotBus.setAccessibilityConnected(false)
    return super.onUnbind(intent)
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event == null) return
    val pkg = event.packageName?.toString()
    val focusedInput = findFocusedInputNode()
    if (focusedInput != null) {
      val hint =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          focusedInput.hintText?.toString()
        } else {
          null
        }
      AirPilotBus.updateFocusedField(
        packageName = focusedInput.packageName?.toString() ?: pkg,
        hint = hint ?: focusedInput.contentDescription?.toString(),
        isEditable = true,
      )
      focusedInput.recycle()
    } else if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
      AirPilotBus.updateFocusedField(packageName = pkg, hint = null, isEditable = false)
    }
  }

  override fun onInterrupt() {
    // No-op
  }

  fun performGlobalNavigation(globalAction: Int): Boolean {
    return performGlobalAction(globalAction)
  }

  fun performDirectionalSwipe(direction: SwipeDirection): Boolean {
    val (width, height) = getScreenDimensions()
    val cx = width / 2f
    val cy = height / 2f
    val path = Path()

    when (direction) {
      SwipeDirection.SCROLL_DOWN -> {
        path.moveTo(cx, height * 0.72f)
        path.lineTo(cx, height * 0.25f)
      }
      SwipeDirection.SCROLL_UP -> {
        path.moveTo(cx, height * 0.28f)
        path.lineTo(cx, height * 0.75f)
      }
      SwipeDirection.SWIPE_LEFT -> {
        path.moveTo(width * 0.82f, cy)
        path.lineTo(width * 0.18f, cy)
      }
      SwipeDirection.SWIPE_RIGHT -> {
        path.moveTo(width * 0.18f, cy)
        path.lineTo(width * 0.82f, cy)
      }
    }

    val gesture =
      GestureDescription.Builder()
        .addStroke(GestureDescription.StrokeDescription(path, 0L, 280L))
        .build()
    return dispatchGesture(gesture, null, null)
  }

  fun performTapCenter(): Boolean {
    val (width, height) = getScreenDimensions()
    val path = Path().apply { moveTo(width / 2f, height / 2f) }
    val gesture =
      GestureDescription.Builder()
        .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
        .build()
    return dispatchGesture(gesture, null, null)
  }

  fun findAndClickByText(query: String): Boolean {
    val target = query.trim().lowercase()
    if (target.isEmpty()) return false
    val root = rootInActiveWindow ?: return false

    val queue = ArrayDeque<AccessibilityNodeInfo>()
    queue.add(root)

    while (queue.isNotEmpty()) {
      val node = queue.removeFirst()
      val nodeText = node.text?.toString()?.trim()?.lowercase().orEmpty()
      val nodeDesc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
      val matches =
        (nodeText.isNotEmpty() && (nodeText == target || nodeText.contains(target))) ||
          (nodeDesc.isNotEmpty() && (nodeDesc == target || nodeDesc.contains(target)))

      if (matches) {
        val clicked = clickNodeOrClickableParent(node)
        if (clicked) {
          recycleQueue(queue)
          return true
        }
        // Fallback: dispatch tap gesture on the node's screen bounds
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.isEmpty) {
          val path = Path().apply { moveTo(rect.exactCenterX(), rect.exactCenterY()) }
          val gesture =
            GestureDescription.Builder()
              .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
              .build()
          val dispatched = dispatchGesture(gesture, null, null)
          recycleQueue(queue)
          return dispatched
        }
      }

      for (i in 0 until node.childCount) {
        node.getChild(i)?.let { queue.add(it) }
      }
      if (node !== root) {
        node.recycle()
      }
    }
    root.recycle()
    return false
  }

  fun injectText(newText: String, append: Boolean = true): Boolean {
    val node = findFocusedInputNode() ?: return false
    return try {
      val existing =
        if (append && !isShowingHintOnly(node)) {
          node.text?.toString().orEmpty()
        } else {
          ""
        }
      val combined =
        when {
          existing.isEmpty() -> newText
          existing.endsWith(" ") || existing.endsWith("\n") || newText.startsWith("\n") ->
            existing + newText
          newText in listOf(",", ".", "!", "?") -> existing + newText
          else -> "$existing $newText"
        }
      val args = Bundle().apply {
        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, combined)
      }
      node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    } finally {
      node.recycle()
    }
  }

  fun deleteLastWord(): Boolean {
    val node = findFocusedInputNode() ?: return false
    return try {
      if (isShowingHintOnly(node)) return false
      val existing = node.text?.toString().orEmpty()
      if (existing.isEmpty()) return false
      val trimmedEnd = existing.trimEnd()
      val lastSpace = trimmedEnd.lastIndexOfAny(charArrayOf(' ', '\n'))
      val updated = if (lastSpace >= 0) trimmedEnd.substring(0, lastSpace + 1) else ""
      val args = Bundle().apply {
        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated)
      }
      node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    } finally {
      node.recycle()
    }
  }

  fun clearFocusedText(): Boolean {
    val node = findFocusedInputNode() ?: return false
    return try {
      val args = Bundle().apply {
        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
      }
      node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    } finally {
      node.recycle()
    }
  }

  fun submitFocusedInput(): Boolean {
    val node = findFocusedInputNode()
    if (node != null) {
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          if (node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
            return true
          }
        }
      } finally {
        node.recycle()
      }
    }
    return findAndClickByText("send") ||
      findAndClickByText("search") ||
      findAndClickByText("go") ||
      findAndClickByText("submit")
  }

  private fun isShowingHintOnly(node: AccessibilityNodeInfo): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      node.isShowingHintText
    } else {
      false
    }
  }

  private fun findFocusedInputNode(): AccessibilityNodeInfo? {
    val root = rootInActiveWindow ?: return null
    val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
    if (focused != null && focused.isEditable) {
      root.recycle()
      return focused
    }
    focused?.recycle()

    // Fallback: BFS for a focused or single visible editable node
    val queue = ArrayDeque<AccessibilityNodeInfo>()
    queue.add(root)
    var candidate: AccessibilityNodeInfo? = null
    while (queue.isNotEmpty()) {
      val node = queue.removeFirst()
      if (node.isEditable && node.isVisibleToUser) {
        if (node.isFocused) {
          recycleQueue(queue)
          if (node !== root) root.recycle()
          return node
        }
        if (candidate == null) {
          candidate = AccessibilityNodeInfo.obtain(node)
        }
      }
      for (i in 0 until node.childCount) {
        node.getChild(i)?.let { queue.add(it) }
      }
      if (node !== root) node.recycle()
    }
    root.recycle()
    return candidate
  }

  private fun clickNodeOrClickableParent(start: AccessibilityNodeInfo): Boolean {
    var current: AccessibilityNodeInfo? = AccessibilityNodeInfo.obtain(start)
    var depth = 0
    while (current != null && depth < 6) {
      if (current.isClickable && current.isEnabled) {
        val ok = current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        current.recycle()
        return ok
      }
      val parent = current.parent
      current.recycle()
      current = parent
      depth++
    }
    current?.recycle()
    return false
  }

  private fun recycleQueue(queue: ArrayDeque<AccessibilityNodeInfo>) {
    while (queue.isNotEmpty()) {
      queue.removeFirst().recycle()
    }
  }

  private fun getScreenDimensions(): Pair<Int, Int> {
    val wm = getSystemService(WINDOW_SERVICE) as WindowManager
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val bounds = wm.currentWindowMetrics.bounds
      bounds.width() to bounds.height()
    } else {
      val metrics = DisplayMetrics()
      @Suppress("DEPRECATION") wm.defaultDisplay.getMetrics(metrics)
      metrics.widthPixels to metrics.heightPixels
    }
  }

  enum class SwipeDirection {
    SCROLL_DOWN,
    SCROLL_UP,
    SWIPE_LEFT,
    SWIPE_RIGHT,
  }

  companion object {
    @Volatile
    var instance: AirPilotAccessibilityService? = null
      private set
  }
}
