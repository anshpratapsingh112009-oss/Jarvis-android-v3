package com.smilespreader05.jarvis

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.net.Uri
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.*

class JarvisAccessibilityService : AccessibilityService() {
    companion object { var instance: JarvisAccessibilityService? = null }
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { instance = null; scope.cancel(); super.onDestroy() }

    fun globalNav(code: Int) {
        when (code) {
            1 -> performGlobalAction(GLOBAL_ACTION_HOME)
            2 -> performGlobalAction(GLOBAL_ACTION_BACK)
            3 -> performGlobalAction(GLOBAL_ACTION_RECENTS)
        }
    }

    fun scroll(down: Boolean) {
        val dm = resources.displayMetrics
        val x = dm.widthPixels / 2f
        val y1 = if (down) dm.heightPixels * 0.75f else dm.heightPixels * 0.25f
        val y2 = if (down) dm.heightPixels * 0.25f else dm.heightPixels * 0.75f
        val path = Path().apply { moveTo(x, y1); lineTo(x, y2) }
        dispatchGesture(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 320)).build(), null, null)
    }

    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findEditableNode(root) ?: return false
        val args = android.os.Bundle().apply {
            putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return focused.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findEditableNode(node: android.view.accessibility.AccessibilityNodeInfo?): android.view.accessibility.AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            findEditableNode(node.getChild(i))?.let { return it }
        }
        return null
    }

    fun clickByText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val nodes = root.findAccessibilityNodeInfosByText(query)
        for (n in nodes) {
            var cur: AccessibilityNodeInfo? = n
            while (cur != null) {
                if (cur.isClickable) return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                cur = cur.parent
            }
        }
        return false
    }

    fun sendWhatsApp(phoneOrName: String, message: String): String {
        val digits = phoneOrName.filter { it.isDigit() }
        if (digits.length >= 10) {
            val uri = Uri.parse("https://api.whatsapp.com/send?phone=$digits&text=${Uri.encode(message)}")
            startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            scope.launch {
                delay(2400)
                clickByText("Send") || clickNodeByDesc("Send")
            }
            return "Sending WhatsApp message to $digits..."
        }
        val launch = packageManager.getLaunchIntentForPackage("com.whatsapp")
            ?: return "WhatsApp not installed."
        startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        scope.launch {
            delay(1800)
            clickNodeByDesc("Search")
            delay(600)
            setFocusedText(phoneOrName)
            delay(1200)
            clickByText(phoneOrName)
            delay(1000)
            setFocusedText(message)
            delay(700)
            clickNodeByDesc("Send") || clickByText("Send")
        }
        return "Automating WhatsApp message to $phoneOrName..."
    }

    private fun clickNodeByDesc(desc: String): Boolean {
        val root = rootInActiveWindow ?: return false
        fun walk(n: AccessibilityNodeInfo?): Boolean {
            if (n == null) return false
            if (n.contentDescription?.toString()?.contains(desc, true) == true && n.isClickable)
                return n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            for (i in 0 until n.childCount) if (walk(n.getChild(i))) return true
            return false
        }
        return walk(root)
    }

    private fun setFocusedText(txt: String) {
        val root = rootInActiveWindow ?: return
        fun walk(n: AccessibilityNodeInfo?): Boolean {
            if (n == null) return false
            if (n.isEditable) {
                val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, txt) }
                return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }
            for (i in 0 until n.childCount) if (walk(n.getChild(i))) return true
            return false
        }
        walk(root)
    }
}
