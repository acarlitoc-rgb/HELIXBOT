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

class RingView(c: Context) : View(c) {
    var cx = 0f; var cy = 0f; var rx = 0f; var ry = 0f
    private val p = Paint().apply { color = 0xFF22C55E.toInt(); style = Paint.Style.STROKE; strokeWidth = 6f }
    override fun onDraw(cv: Canvas) {
        cv.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, p)
        cv.drawCircle(cx, cy + ry, 16f, p)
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
    private var lvl = 0.28f
    private var W = 0
    private var H = 0
    private var gain = 0.9f
    private val prev = IntArray(200)
    private var pending = 0f
    private var lastSign = 1
    private var n = 0
    private var acc = 0f
    private val last = IntArray(200)
    private var vel = 0f
    private var lead = 6f
    private var moving = false
    private var lastBest: Int? = null
    private val disp = IntArray(200)
    private var gm = 7
    private var bm = 10
    private lateinit var ring: RingView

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
        gain = getSharedPreferences("bot", 0).getFloat("gain4", 1.0f)
        lead = getSharedPreferences("bot", 0).getFloat("lead", 6f)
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
            max = 55; progress = 13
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
                ring.visibility = if (on) View.GONE else View.VISIBLE
                if (!on) BotAccessibility.i?.release()
            }
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val fechar = Button(this).apply {
            text = "✕ Fechar"; isAllCaps = false; setTextColor(Color.WHITE); textSize = 13f
            background = GradientDrawable().apply { setColor(0xFFDC2626.toInt()); cornerRadius = dp(10).toFloat() }
            setOnClickListener { stopSelf() }
        }
        val inv = Button(this).apply {
            text = "⇄"; isAllCaps = false; setTextColor(Color.WHITE); textSize = 16f
            background = GradientDrawable().apply { setColor(0xFF2563EB.toInt()); cornerRadius = dp(10).toFloat() }
            setOnClickListener { gain = -gain; getSharedPreferences("bot", 0).edit().putFloat("gain4", gain).apply() }
        }
        top.addView(status, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(inv, LinearLayout.LayoutParams(dp(48), dp(38)).apply { rightMargin = dp(8) })
        top.addView(fechar, LinearLayout.LayoutParams(-2, dp(38)))
        l.addView(top)
        l.addView(strip, LinearLayout.LayoutParams(-1, dp(18)).apply { topMargin = dp(8) })
        l.addView(TextView(this).apply { text = "Círculo verde: encaixe no anel da bolinha"; setTextColor(0xFF9CA3AF.toInt()); textSize = 12f })
        l.addView(sb)
        l.addView(b, LinearLayout.LayoutParams(-1, dp(46)))
        panel = l
        wm.addView(panel, WindowManager.LayoutParams(-1, -2, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.BOTTOM; y = dp(8); x = 0; horizontalMargin = 0.02f
        })
        ring = RingView(this); line = ring
        moveLine()
        wm.addView(ring, WindowManager.LayoutParams(-1, -1, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT))
    }

    private fun moveLine() {
        ring.cx = W / 2f; ring.cy = H * lvl; ring.rx = W * 0.25f; ring.ry = ring.rx * 0.6f
        ring.invalidate()
    }

    private val loop = object : Runnable {
        override fun run() {
            try { if (on) step() } catch (e: Exception) { status.text = "Erro: " + e.message }
            h.postDelayed(this, 16)
        }
    }

    // 2 = preto (evitar), 1 = plataforma (qualquer tom de vermelho/rosa), 0 = buraco/fundo
    private fun cls(r: Int, g: Int, b: Int): Int {
        val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
        if (mx < 55) return 2
        if (r < mx || (mx - mn) < mx * 0.2f) return 0
        val h = (g - b).toFloat() / (mx - mn)
        return if (h in -0.67f..0.34f) 1 else 0
    }

    private fun at(i: Int) = row[((i % 200) + 200) % 200]

    private fun good(i: Int): Boolean {
        for (j in -gm..gm) if (at(i + j) != 0) return false
        for (j in -bm..bm) if (at(i + j) == 2) return false
        return true
    }

    private fun run0(i: Int): Int { var c = 0; while (c < 7 && at(i + c + 1) == 0 && at(i - c - 1) == 0) c++; return c }
    private fun blk(i: Int): Int { for (d in 0..10) if (at(i + d) == 2 || at(i - d) == 2) return d; return 10 }

    // escolhe o melhor buraco pesando: distância + largura do buraco + folga do preto (sem trocar de lado à toa)
    private fun find(): Int? {
        var best: Int? = null; var bc = 1e9f
        for (i in -100..100) {
            if (at(i) != 0) continue
            val cg = run0(i); val cb = blk(i)
            if (cg < 2 || cb < 3) continue
            var c = abs(i) + 2f * (7 - cg) + 3f * (10 - cb)
            if (i != 0 && (i > 0) != (lastSign < 0)) c += 8f
            if (c < bc) { bc = c; best = i }
        }
        return best
    }

    private fun samp(b: java.nio.ByteBuffer, rs: Int, ps: Int, x: Int, y: Int): Int {
        val o = y.coerceIn(0, H - 1) * rs + x.coerceIn(0, W - 1) * ps
        return cls(b.get(o).toInt() and 255, b.get(o + 1).toInt() and 255, b.get(o + 2).toInt() and 255)
    }

    private fun step() {
        val img = reader!!.acquireLatestImage() ?: return
        val pl = img.planes[0]; val b = pl.buffer; val rs = pl.rowStride; val ps = pl.pixelStride
        val cx = W / 2f; val cy = H * lvl; val rx = W * 0.25f; val ry = rx * 0.6f
        for (k in 0 until 200) {
            val ang = 2.0 * Math.PI * k / 200
            val sx = Math.sin(ang).toFloat(); val co = Math.cos(ang).toFloat()
            row[k] = if (co < 0 && abs(sx) * rx < W * 0.17f) 1 else samp(b, rs, ps, (cx + rx * sx).toInt(), (cy + ry * co).toInt())
        }
        img.close()
        for (p in 0 until 200) disp[p] = row[(p + 100) % 200]
        strip.d = disp; strip.invalidate()
        val busy = BotAccessibility.busy
        val a = BotAccessibility.i
        if (a == null) { status.text = "Ative a acessibilidade"; return }
        if (row.count { it == 1 } < 20) { a.release(); acc = 0f; status.text = "⚠️ Não vejo o anel: ajuste o círculo"; return }
        // velocidade da torre (amostras por quadro), comparando com o quadro anterior
        var bs = 0; var be = Int.MAX_VALUE; var e0 = 0
        for (s in -15..15) {
            var e = 0
            for (i in 0 until 200) if (row[i] != last[((i - s) % 200 + 200) % 200]) e++
            if (s == 0) e0 = e
            if (e < be) { be = e; bs = s }
        }
        vel = 0.5f * vel + 0.5f * (if (e0 - be >= 6) bs.toFloat() else 0f)
        row.copyInto(last)
        if (abs(acc) >= 12f && !busy) { learn(acc); row.copyInto(prev); acc = 0f }
        val best = find()
        val pxs = rx * 6.2832f / 200f
        val ahead = Math.round(-vel * lead)
        val tag = " · 🧠 ${"%.2f".format(gain)} · ⏱ ${"%.1f".format(lead)}"
        // se o buraco vai estar embaixo da bolinha quando o toque chegar: solta o dedo e deixa ela cair
        if (at(ahead) == 0 && run0(ahead) >= 5 && blk(ahead) >= 3) {
            if (moving) { moving = false; lead = maxOf(2f, lead - 0.1f); saveLead() }
            a.release(); acc = 0f; row.copyInto(prev)
            status.text = "🤖 Buraco embaixo ✅" + tag
            return
        }
        // passou do buraco (ele trocou de lado): aprende a frear mais cedo
        val lb = lastBest
        if (best != null && lb != null && best * lb < 0 && abs(best) >= 4 && abs(lb) >= 4) { lead = minOf(15f, lead + 0.3f); saveLead() }
        lastBest = best
        if (busy) return
        val needPx = if (best != null) -(best + vel * lead) * pxs else lastSign * 12 * pxs
        lastSign = if (needPx > 0) 1 else -1
        val px = (needPx * gain * 0.7f).coerceIn(-W * 0.08f, W * 0.08f)
        if (acc == 0f) row.copyInto(prev)
        acc += px / pxs
        moving = true
        status.text = (if (best != null) "🤖 Girando p/ buraco" else "🤖 Procurando buraco") + " · alvo ${best ?: "-"}" + tag
        a.hold(W / 2f, H * 0.65f, px, 35)
    }

    private fun saveLead() { getSharedPreferences("bot", 0).edit().putFloat("lead", lead).apply() }

    // Aprende: compara o círculo de antes e de agora para ver quanto (e para que lado) a torre girou de verdade
    private fun learn(c: Float) {
        var bestS = 0; var bestE = Int.MAX_VALUE; var e0 = 0
        for (s in -40..40) {
            var e = 0
            for (i in 0 until 200) if (row[i] != prev[((i - s) % 200 + 200) % 200]) e++
            if (s == 0) e0 = e
            if (e < bestE) { bestE = e; bestS = s }
        }
        if (bestE > 70 || e0 - bestE < 20) return
        val k = bestS / c
        if (abs(k) < 0.05f) return
        val g = 1f / k
        if (abs(g) < 0.3f || abs(g) > 3f) return
        if (g < 0f) gain = -gain
        else { val al = maxOf(0.1f, 1f / (n + 3f)); gain = (1 - al) * gain + al * g * (if (gain < 0f) -1f else 1f) }
        n++
        getSharedPreferences("bot", 0).edit().putFloat("gain4", gain).apply()
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        try { wm.removeView(panel); wm.removeView(line) } catch (e: Exception) {}
        vd?.release(); reader?.close(); proj?.stop()
        super.onDestroy()
    }
}
