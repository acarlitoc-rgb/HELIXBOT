package com.crls.helixbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class BotAccessibility : AccessibilityService() {
    companion object {
        var i: BotAccessibility? = null
        var busy = false
    }

    override fun onServiceConnected() { i = this }
    override fun onUnbind(intent: Intent?): Boolean { i = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun drag(x: Float, y: Float, dx: Float) {
        if (busy) return
        busy = true
        val p = Path().apply { moveTo(x, y); lineTo(x + dx, y) }
        val dur = (30 + kotlin.math.abs(dx) / 12f).toLong()
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, dur)).build()
        val ok = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { busy = false }
            override fun onCancelled(d: GestureDescription?) { busy = false }
        }, null)
        if (!ok) busy = false
    }
}
