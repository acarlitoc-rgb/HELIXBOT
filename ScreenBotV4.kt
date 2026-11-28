package com.crls.helixbot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.abs

class StripView(c: Context) : View(c) {
    var d = IntArray(200)
    private val p = Paint()
    override fun onDraw(cv: Canvas) {
        val w = width / 200f
        for (i in 0 until 200) {
            p.color = when (d[i]) { 0 -> 0xFF22C55E.toInt(); 1 -> 0xFFEF4444.toInt(); else -> Color.BLACK }
            cv.drawRect(i * w, 0f, (i + 1) * w, height.toFloat(), p)
        }
        p.color = Color.WHITE
        cv.drawRect(width / 2f - 2, 0f, width / 2f + 2, height.toFloat(), p)
    }
}

class ScreenBot : Service() {
    private var proj: MediaProjection? = null
    private var reader: ImageReader? = null
    private var vd: VirtualDisplay? = null
    private val h = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private lateinit var panel: View
    private lateinit var line: View
    private lateinit var strip: StripView
    private lateinit var status: TextView
    private val row = IntArray(200)
    private var on = false
    private var lvl = 0.38f
    private var W = 0
    private var H = 0
    private var gain = 0.9f
    private val prev = IntArray(200)
    private var pending = 0f
    private var lastSign = 1
    private var n = 0
    private var acc = 0f

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("bot", "Bot", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "bot").setContentTitle("Helix Bot ativo")
            .setSmallIcon(android.R.drawable.ic_menu_view).build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        val mp = getSystemService(MediaProjectionManager::class.java)
            .getMediaProjection(i!!.getIntExtra("code", 0), i.getParcelableExtra<Intent>("data")!!)
        mp.registerCallback(object : MediaProjection.Callback() { override fun onStop() { stopSelf() } }, h)
        proj = mp
        gain = getSharedPreferences("bot", 0).getFloat("gain2", 1.0f)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(dm)
        W = dm.widthPixels; H = dm.heightPixels
        reader = ImageReader.newInstance(W, H, PixelFormat.RGBA_8888, 2)
        vd = mp.createVirtualDisplay("bot", W, H, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader!!.surface, null, null)
        overlay()
        h.post(loop)
        return START_NOT_STICKY
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun overlay() {
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val l = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(12))
            background = GradientDrawable().apply { setColor(0xEE14161F.toInt()); cornerRadius = dp(18).toFloat() }
        }
        status = TextView(this).apply { text = "🤖 Helix Bot · Parado"; setTextColor(Color.WHITE); textSize = 15f }
        strip = StripView(this)
        val sb = SeekBar(this).apply {
            max = 55; progress = 23
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { lvl = (15 + p) / 100f; moveLine() }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        val b = Button(this).apply {
            text = "▶ Iniciar"; isAllCaps = false; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(0xFF16A34A.toInt()); cornerRadius = dp(12).toFloat() }
            setOnClickListener {
                on = !on
                text = if (on) "■ Parar" else "▶ Iniciar"
                status.text = if (on) "🤖 Jogando…" else "🤖 Helix Bot · Parado"
            }
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val fechar = Button(this).apply {
            text = "✕ Fechar"; isAllCaps = false; setTextColor(Color.WHITE); textSize = 13f
            background = GradientDrawable().apply { setColor(0xFFDC2626.toInt()); cornerRadius = dp(10).toFloat() }
            setOnClickListener { stopSelf() }
        }
        top.addView(status, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(fechar, LinearLayout.LayoutParams(-2, dp(38)))
        l.addView(top)
        l.addView(strip, LinearLayout.LayoutParams(-1, dp(18)).apply { topMargin = dp(8) })
        l.addView(TextView(this).apply { text = "Altura da leitura (linha verde)"; setTextColor(0xFF9CA3AF.toInt()); textSize = 12f })
        l.addView(sb)
        l.addView(b, LinearLayout.LayoutParams(-1, dp(46)))
        panel = l
        wm.addView(panel, WindowManager.LayoutParams(-1, -2, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.BOTTOM; y = dp(8); x = 0; horizontalMargin = 0.02f
        })
        line = View(this).apply { setBackgroundColor(0xFF22C55E.toInt()) }
        wm.addView(line, WindowManager.LayoutParams(-1, 3, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP; y = (H * lvl).toInt() - 10 })
    }

    private fun moveLine() {
        val lp = line.layoutParams as WindowManager.LayoutParams
        lp.y = (H * lvl).toInt() - 10
        wm.updateViewLayout(line, lp)
    }

    private val loop = object : Runnable {
        override fun run() {
            try { if (on) step() } catch (e: Exception) { status.text = "Erro: " + e.message }
            h.postDelayed(this, 16)
        }
    }

    // 2 = preto (evitar), 1 = plataforma (qualquer tom de vermelho/rosa, claro ou escuro), 0 = buraco/fundo
    private fun cls(r: Int, g: Int, b: Int): Int {
        val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
        if (mx < 55) return 2
        if (r < mx || (mx - mn) < mx * 0.2f) return 0
        val h = (g - b).toFloat() / (mx - mn)
        return if (h in -0.67f..0.34f) 1 else 0
    }

    private var mg = 12

    private fun ok(i: Int): Boolean {
        for (j in i - mg..i + mg) if (j in 0..199 && row[j] == 2) return false
        return true
    }

    private fun find(strict: Boolean): Int? {
        for (d in 0..100) for (s in if (lastSign > 0) intArrayOf(-1, 1) else intArrayOf(1, -1)) {
            val i = 100 + s * d
            if (i < 0 || i > 199) continue
            if ((if (strict) row[i] == 0 else row[i] != 2) && ok(i)) return i
        }
        return null
    }

    private fun step() {
        val img = reader!!.acquireLatestImage() ?: return
        val pl = img.planes[0]; val b = pl.buffer; val rs = pl.rowStride; val ps = pl.pixelStride
        val y = (H * lvl).toInt()
        for (i in 0 until 200) {
            val o = y * rs + (i * W / 200) * ps
            val r = b.get(o).toInt() and 255; val g = b.get(o + 1).toInt() and 255; val bl = b.get(o + 2).toInt() and 255
            row[i] = cls(r, g, bl)
        }
        img.close()
        strip.d = row; strip.invalidate()
        if (row.count { it != 0 } < 10) { BotAccessibility.i?.release(); acc = 0f; status.text = "⚠️ Não vejo a torre: ajuste a altura"; return }
        val busy = BotAccessibility.busy
        val a = BotAccessibility.i
        if (a == null) { status.text = "Ative a acessibilidade"; return }
        if (abs(acc) >= 12f && !busy) { learn(acc); row.copyInto(prev); acc = 0f }
        var best: Int? = null
        for ((st, m) in listOf(true to 12, true to 6, false to 12, true to 2, false to 2)) { mg = m; best = find(st); if (best != null) break }
        val need = if (best == null) 0f else (100 - best) * (W / 200f)
        if (abs(need) < 6f) {
            a.release(); acc = 0f; row.copyInto(prev)
            status.text = "🤖 Buraco embaixo ✅ · 🧠 ${"%.2f".format(gain)} ($n)"
            return
        }
        if (busy) return
        lastSign = if (need > 0) 1 else -1
        val px = (need * gain * 0.6f).coerceIn(-W * 0.15f, W * 0.15f)
        if (acc == 0f) row.copyInto(prev)
        acc += px / (W / 200f)
        status.text = "🤖 Girando p/ buraco · 🧠 ${"%.2f".format(gain)} ($n)"
        a.hold(W / 2f, H * 0.65f, px, 35)
    }

    // Aprende: compara a faixa de antes e de agora para ver quanto (e para que lado) a torre girou de verdade
    private fun learn(c: Float) {
        var bestS = 0; var bestE = Int.MAX_VALUE; var e0 = 0
        for (s in -70..70) {
            var e = 0; var cnt = 0
            for (i in 0 until 200) { val j = i - s; if (j in 0..199) { if (row[i] != prev[j]) e++; cnt++ } }
            e = e * 200 / cnt
            if (s == 0) e0 = e
            if (e < bestE) { bestE = e; bestS = s }
        }
        if (bestE > 70 || e0 - bestE < 10) return
        val k = bestS / c
        if (abs(k) < 0.05f) return
        val g = 1f / k
        if (abs(g) < 0.4f || abs(g) > 1.6f) return
        val al = maxOf(0.1f, 1f / (n + 3f))
        gain = (1 - al) * gain + al * g
        n++
        getSharedPreferences("bot", 0).edit().putFloat("gain2", gain).apply()
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        try { wm.removeView(panel); wm.removeView(line) } catch (e: Exception) {}
        vd?.release(); reader?.close(); proj?.stop()
        super.onDestroy()
    }
}
