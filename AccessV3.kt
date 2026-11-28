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

    private var cur: GestureDescription.StrokeDescription? = null
    private var fx = 0f
    private var fy = 0f

    override fun onServiceConnected() { i = this }
    override fun onUnbind(intent: Intent?): Boolean { i = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private val cb = object : GestureResultCallback() {
        override fun onCompleted(d: GestureDescription?) { busy = false }
        override fun onCancelled(d: GestureDescription?) { busy = false; cur = null }
    }

    private fun send(st: GestureDescription.StrokeDescription) {
        busy = true
        if (!dispatchGesture(GestureDescription.Builder().addStroke(st).build(), cb, null)) { busy = false; cur = null }
    }

    // Mantém o dedo apertado na tela e vai empurrando em pedaços curtos (sem levantar entre eles)
    fun hold(x: Float, y: Float, dx: Float, ms: Long) {
        if (busy) return
        val w = resources.displayMetrics.widthPixels
        val sx = if (cur == null) x else fx
        val nx = sx + dx
        val last = nx < w * 0.1f || nx > w * 0.9f
        val p = Path().apply { moveTo(sx, y); lineTo(nx, y) }
        val c = cur
        val st = if (c == null) GestureDescription.StrokeDescription(p, 0, ms, !last)
        else c.continueStroke(p, 0, ms, !last)
        cur = if (last) null else st
        fx = nx; fy = y
        send(st)
    }

    fun release() {
        val c = cur ?: return
        if (busy) return
        val p = Path().apply { moveTo(fx, fy) }
        cur = null
        send(c.continueStroke(p, 0, 10, false))
    }
}
