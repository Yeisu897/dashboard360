package com.procesos.monitor

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.min

/** Vigila qué app está abierta; si es un juego, muestra la burbuja de la Game Bar. */
class GameService : Service() {
    companion object {
        @Volatile var running = false
        fun start(ctx: Context) {
            val i = Intent(ctx, GameService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }
        fun stop(ctx: Context) = ctx.stopService(Intent(ctx, GameService::class.java))
        fun canOverlay(ctx: Context) = Settings.canDrawOverlays(ctx)
    }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private var bubble: Bubble? = null
    private var bubbleLp: WindowManager.LayoutParams? = null
    private var panel: LinearLayout? = null
    private var stats: TextView? = null
    private var current: String? = null
    private var lastGame = 0L
    private var games: Set<String> = emptySet()
    private var gamesAt = 0L
    @Volatile private var barOn = true
    private val dp get() = resources.displayMetrics.density
    private fun px(v: Float) = (v * dp).toInt()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("gamebar", "Game Bar", NotificationManager.IMPORTANCE_MIN))
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "gamebar") else @Suppress("DEPRECATION") Notification.Builder(this))
            .setContentTitle("Game Bar activa").setContentText("La burbuja aparece cuando abres un juego").setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(pi).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(7, n)
        AudioBoost.load(this)
        h.post(poll)
    }

    override fun onDestroy() { running = false; AudioBoost.release(); h.removeCallbacksAndMessages(null); hideBubble(); super.onDestroy() }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    private val poll = object : Runnable {
        override fun run() {
            thread {
                val now = System.currentTimeMillis()
                if (now - gamesAt > 30000) { games = GameStore(this@GameService).gamePkgs(this@GameService); gamesAt = now }
                barOn = GameStore(this@GameService).barOn
                val fg = foreground()
                h.post {
                    if (fg != null) current = fg
                    val isGame = current != null && current in games
                    if (isGame) { lastGame = now; if (bubble == null && barOn && canOverlay(this@GameService)) showBubble() }
                    else if (bubble != null && now - lastGame > 4000) { hideBubble(); thread { Boost.restore(this@GameService) } }
                    updateStats()
                }
            }
            h.postDelayed(this, 2000)
        }
    }

    /** App que está en pantalla (según las estadísticas de uso). */
    private fun foreground(): String? = runCatching {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val ev = usm.queryEvents(now - 60_000, now); val e = UsageEvents.Event()
        var last: String? = null
        while (ev.hasNextEvent()) { ev.getNextEvent(e); if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED && e.packageName != packageName) last = e.packageName }
        last
    }.getOrNull()

    private fun type() = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    // ---------------------------------------------------------------- burbuja
    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        val b = Bubble(this)
        val lp = WindowManager.LayoutParams(px(52f), px(52f), type(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.START
        val sp = getSharedPreferences("procesos", MODE_PRIVATE)
        lp.x = sp.getInt("bx", 0); lp.y = sp.getInt("by", px(160f))
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false
        b.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { dx = ev.rawX; dy = ev.rawY; sx = lp.x; sy = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> { if (abs(ev.rawX - dx) + abs(ev.rawY - dy) > px(8f)) moved = true
                    lp.x = sx + (ev.rawX - dx).toInt(); lp.y = sy + (ev.rawY - dy).toInt(); runCatching { wm.updateViewLayout(b, lp) } }
                MotionEvent.ACTION_UP -> {
                    if (!moved) togglePanel()
                    else {   // se pega al borde más cercano
                        val w = resources.displayMetrics.widthPixels
                        lp.x = if (lp.x + px(26f) < w / 2) 0 else w - px(52f); runCatching { wm.updateViewLayout(b, lp) }
                        sp.edit().putInt("bx", lp.x).putInt("by", lp.y).apply()
                    }
                }
            }
            true
        }
        runCatching { wm.addView(b, lp); bubble = b; bubbleLp = lp }
    }

    private fun hideBubble() {
        panel?.let { runCatching { wm.removeView(it) } }; panel = null; stats = null
        bubble?.let { runCatching { wm.removeView(it) } }; bubble = null
    }

    // ---------------------------------------------------------------- panel
    private fun round(c: Int, r: Float, stroke: Int = 0) = GradientDrawable().apply { setColor(c); cornerRadius = r * dp; if (stroke != 0) setStroke(px(1.2f), stroke) }
    private fun tv(s: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply { text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD }

    private fun togglePanel() {
        panel?.let { runCatching { wm.removeView(it) }; panel = null; stats = null; return }
        val p = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = round(0xE60A1020.toInt(), 22f, 0x8822E3FF.toInt()); setPadding(px(14f), px(12f), px(14f), px(12f))
        }
        val title = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        title.addView(tv("🎮 GAME BAR", 15f, 0xFF22E3FF.toInt(), true), LinearLayout.LayoutParams(0, -2, 1f))
        title.addView(tv("✕", 18f, Color.WHITE, true).apply { setPadding(px(10f), 0, px(4f), 0); setOnClickListener { togglePanel() } })
        p.addView(title)
        stats = tv("", 13f, 0xFFCFE7FF.toInt()).apply { setPadding(0, px(6f), 0, px(8f)) }
        p.addView(stats)
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val acts = listOf<Pair<String, () -> Unit>>(
            "🧹 Limpiar RAM" to { thread { val r = Boost.apply(this, current).also { }; h.post { toast("Liberados ${r.mb} MB") } } },
            (if (dndOn()) "🔔 Avisos" else "🔕 No molestar") to { toggleDnd() },
            "📸 Captura" to { screenshot() },
            "☀️ Brillo máx" to { brightMax() },
            "⚡ Boost" to { thread { val r = Boost.apply(this, current); h.post { toast("Boost: ${r.apps} apps cerradas · ${r.mb} MB") } } },
            "👁 Ocultar" to { hideBubble(); lastGame = Long.MAX_VALUE / 2 }
        )
        acts.chunked(2).forEach { row ->
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.forEach { (l, run) -> r.addView(tv(l, 13f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER; background = round(0x5522E3FF, 14f); setPadding(px(8f), px(10f), px(8f), px(10f))
                setOnClickListener { run(); if (!l.startsWith("👁")) h.postDelayed({ if (panel != null) { togglePanel(); togglePanel() } }, 600) }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(px(3f), px(3f), px(3f), px(3f)) }) }
            grid.addView(r)
        }
        p.addView(grid)
        val lp = WindowManager.LayoutParams(px(260f), WindowManager.LayoutParams.WRAP_CONTENT, type(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.START
        val bl = bubbleLp
        val w = resources.displayMetrics.widthPixels
        lp.x = if (bl == null || bl.x < w / 2) px(58f) else w - px(318f)
        lp.y = (bl?.y ?: px(160f)).coerceAtMost(resources.displayMetrics.heightPixels - px(330f))
        runCatching { wm.addView(p, lp); panel = p }
        updateStats()
    }

    private fun updateStats() {
        val s = stats ?: return
        val m = Sys.mem(this); val b = Sys.battery(this)
        val used = ((m.totalMem - m.availMem) * 100 / m.totalMem)
        @Suppress("DEPRECATION") val hz = wm.defaultDisplay.refreshRate.toInt()
        s.text = "⏰ ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())}   🔋 ${b.pct}% · ${b.tempC} °C\n🧠 RAM ${used}% usada · libre ${mb(m.availMem / 1024)}\n🖥️ Pantalla a $hz Hz"
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun dndOn() = (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
    private fun toggleDnd() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) { toast("Da el permiso de No molestar en la app Procesos → Juegos"); return }
        nm.setInterruptionFilter(if (dndOn()) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        toast(if (dndOn()) "No molestar activado" else "Avisos activados")
    }
    private fun screenshot() {
        val s = StopService.instance ?: run { toast("Para capturas, activa la accesibilidad de Procesos"); return }
        panel?.let { runCatching { wm.removeView(it) } }; panel = null; stats = null
        bubble?.visibility = View.INVISIBLE
        h.postDelayed({ if (Build.VERSION.SDK_INT >= 28) s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT); h.postDelayed({ bubble?.visibility = View.VISIBLE }, 1200) }, 350)
    }
    private fun brightMax() {
        if (!Settings.System.canWrite(this)) { toast("Da el permiso de brillo en Procesos → Juegos"); return }
        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 255); toast("Brillo al máximo")
    }
}

/** La burbuja: círculo de neón que gira. */
class Bubble(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private var a = 0f
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); val cx = s / 2
        p.style = Paint.Style.FILL; p.shader = RadialGradient(cx, cx, cx, intArrayOf(0xFF1A2A55.toInt(), 0xFF070B14.toInt()), null, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cx, cx * 0.92f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.08f
        p.shader = SweepGradient(cx, cx, intArrayOf(0xFF22E3FF.toInt(), 0xFFFF3DCB.toInt(), 0x0022E3FF, 0xFF22E3FF.toInt()), null)
        c.save(); c.rotate(a, cx, cx); c.drawCircle(cx, cx, cx * 0.84f, p); c.restore(); p.shader = null
        t.textSize = s * 0.42f; c.drawText("🎮", cx, cx + s * 0.15f, t)
        a = (a + 4f) % 360f; postInvalidateDelayed(40)
    }
}
