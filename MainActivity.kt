package com.crls.helixbot

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var s1: TextView
    private lateinit var s2: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun btn(t: String, c: Int, f: () -> Unit) = Button(this).apply {
        text = t; setTextColor(Color.WHITE); isAllCaps = false; textSize = 16f
        background = GradientDrawable().apply { setColor(c); cornerRadius = dp(14).toFloat() }
        setOnClickListener { f() }
        layoutParams = LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(10) }
    }

    private fun txt(t: String, sz: Float, c: Int) = TextView(this).apply { text = t; textSize = sz; setTextColor(c) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val l = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF0F111A.toInt()); setPadding(dp(20), dp(48), dp(20), dp(20))
        }
        l.addView(txt("🤖 Helix Bot", 28f, Color.WHITE))
        l.addView(txt("Joga o Helix Fall 3D sozinho: gira a torre e desvia do preto.", 15f, 0xFF9CA3AF.toInt()))
        l.addView(txt("\nPasso 1", 13f, 0xFF22C55E.toInt()))
        s1 = txt("", 14f, Color.WHITE); l.addView(s1)
        l.addView(btn("Permitir desenhar sobre outros apps", 0xFF374151.toInt()) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        l.addView(txt("\nPasso 2", 13f, 0xFF22C55E.toInt()))
        s2 = txt("", 14f, Color.WHITE); l.addView(s2)
        l.addView(btn("Ativar acessibilidade (Helix Bot)", 0xFF374151.toInt()) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        l.addView(txt("\nPasso 3", 13f, 0xFF22C55E.toInt()))
        l.addView(btn("▶ Iniciar bot", 0xFF16A34A.toInt()) {
            if (!Settings.canDrawOverlays(this)) { s1.text = "❌ Faça o passo 1 primeiro" }
            else if (BotAccessibility.i == null) { s2.text = "❌ Faça o passo 2 primeiro" }
            else startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(), 100)
        })
        l.addView(txt("\nDepois abra o jogo: o painel do bot aparece embaixo da tela. Toque em Iniciar nele.", 14f, 0xFF9CA3AF.toInt()))
        setContentView(l)
    }

    override fun onResume() {
        super.onResume()
        s1.text = if (Settings.canDrawOverlays(this)) "✅ Permitido" else "Pendente"
        s2.text = if (BotAccessibility.i != null) "✅ Ativada" else "Pendente: procure Helix Bot em Apps instalados"
    }

    override fun onActivityResult(rc: Int, res: Int, data: Intent?) {
        super.onActivityResult(rc, res, data)
        if (rc == 100 && res == RESULT_OK && data != null) {
            startForegroundService(Intent(this, ScreenBot::class.java).putExtra("code", res).putExtra("data", data))
            moveTaskToBack(true)
        }
    }
}
