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
        l.addView(status)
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
            h.postDelayed(this, 70)
        }
    }

    private fun ok(i: Int): Boolean {
        for (j in i - 12..i + 12) if (j in 0..199 && row[j] == 2) return false
        return true
    }

    private fun find(strict: Boolean): Int? {
        for (d in 0..100) for (s in intArrayOf(-1, 1)) {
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
            row[i] = if ((r + g + bl) / 3 < 60) 2 else if (r > 140 && r > g * 1.8 && r > bl * 1.8) 1 else 0
        }
        img.close()
        strip.d = row; strip.invalidate()
        val best = find(true) ?: find(false)
        val dx = if (best == null) 0f else (100 - best) * (W / 200f) * 0.9f
        if (abs(dx) < 6f) status.text = "🤖 Na posição ✅"
        else {
            val a = BotAccessibility.i
            if (a == null) status.text = "Ative a acessibilidade"
            else { status.text = "🤖 Girando…"; a.drag(W / 2f, H * 0.65f, dx.coerceIn(-W * 0.4f, W * 0.4f)) }
        }
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        try { wm.removeView(panel); wm.removeView(line) } catch (e: Exception) {}
        vd?.release(); reader?.close(); proj?.stop()
        super.onDestroy()
    }
}
