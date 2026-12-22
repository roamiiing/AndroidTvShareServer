package ru.roamiiing.atsserver

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData

class RemoteService : AccessibilityService() {
    companion object {
        private val connection = MutableLiveData<RemoteService?>(null)
        internal val state: LiveData<RemoteService?> get() = connection
        internal val connected get() = connection.value
    }

    override fun onServiceConnected() {
        connection.value = this
    }

    override fun onDestroy() {
        if (connected === this) connection.value = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    private fun focused() = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        ?: findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
        ?: unavailable("no_focused_element")

    internal fun text(value: String) {
        val node = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: unavailable("no_text_field")
        if (node.isPassword) denied("password_field")
        if (!node.isEditable || !node.isEnabled) unavailable("no_text_field")
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) unavailable("text_unsupported")
    }

    internal fun key(name: String) {
        val accepted = when (name) {
            "HOME" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "BACK" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "MENU" -> {
                if (Build.VERSION.SDK_INT >= 36) performGlobalAction(GLOBAL_ACTION_MENU)
                else focused().performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
            }
            "DPAD_UP", "DPAD_DOWN", "DPAD_LEFT", "DPAD_RIGHT", "DPAD_CENTER" -> {
                if (Build.VERSION.SDK_INT >= 33 && globalDpad(name)) true else moveFocus(name)
            }
            else -> invalid("invalid_key")
        }
        if (!accepted) unavailable("key_unsupported")
    }

    @androidx.annotation.RequiresApi(33)
    private fun globalDpad(name: String) = performGlobalAction(when (name) {
        "DPAD_UP" -> GLOBAL_ACTION_DPAD_UP
        "DPAD_DOWN" -> GLOBAL_ACTION_DPAD_DOWN
        "DPAD_LEFT" -> GLOBAL_ACTION_DPAD_LEFT
        "DPAD_RIGHT" -> GLOBAL_ACTION_DPAD_RIGHT
        else -> GLOBAL_ACTION_DPAD_CENTER
    })

    private fun moveFocus(name: String): Boolean {
        val node = focused()
        if (name == "DPAD_CENTER") return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val direction = when (name) {
            "DPAD_UP" -> View.FOCUS_UP
            "DPAD_DOWN" -> View.FOCUS_DOWN
            "DPAD_LEFT" -> View.FOCUS_LEFT
            else -> View.FOCUS_RIGHT
        }
        return node.focusSearch(direction)?.performAction(AccessibilityNodeInfo.ACTION_FOCUS) == true
    }
}
