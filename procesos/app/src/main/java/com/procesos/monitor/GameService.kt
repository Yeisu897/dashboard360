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
        @Volatile var inGame = false
        @Volatile var gamePkg: String? = null
        /** Prende o apaga el servicio según lo que el usuario activó. */
        fun sync(ctx: Context) { if (Auto.needsService(ctx)) { if (!running) runCatching { start(ctx) } } else if (running) stop(ctx) }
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
    private var padWin: PadInput? = null
    private var editor: PadEditor? = null
    private var cross: CrossView? = null
    private var night: NightView? = null
    private var profileOld: IntArray? = null
    private var sessionStart = 0L
    private var breakShown = 0L
    private var heatAt = 0L
    private var chargeAlerted = false
    private var dataAt = 0L
    private var widgetAt = 0L
    private var gameNow: String? = null
    private val screenOff = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { if (Auto.b(c, "screenoff")) thread { val mb = Sys.cleanAll(c); Logros.add(c, "mb", mb) } }
    }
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
            .setContentTitle("Procesos activo").setContentText("Game Bar, alertas y funciones automáticas").setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(pi).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(7, n)
        AudioBoost.load(this)
        registerReceiver(screenOff, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF))
        h.post(poll)
    }

    override fun onDestroy() { running = false; inGame = false; runCatching { unregisterReceiver(screenOff) }; leaveGame(); showNight(false); AudioBoost.release(); h.removeCallbacksAndMessages(null); hideBubble(); super.onDestroy() }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    private val poll = object : Runnable {
        override fun run() {
            thread {
                val now = System.currentTimeMillis()
                if (now - gamesAt > 30000) { games = GameStore(this@GameService).gamePkgs(this@GameService); gamesAt = now }
                barOn = GameStore(this@GameService).barOn
                val fg = foreground()
                val b = Sys.battery(this@GameService)
                h.post {
                    if (fg != null) current = fg
                    val isGame = current != null && current in games
                    if (isGame) {
                        lastGame = now
                        if (gameNow != current) { if (gameNow != null) leaveGame(); enterGame(current!!) }
                        if (bubble == null && barOn && canOverlay(this@GameService)) showBubble()
                    } else if (gameNow != null && now - lastGame > 4000) { leaveGame(); thread { Boost.restore(this@GameService) } }
                    if (bubble != null && !barOn) hideBubble()
                    updateStats()
                    extras(now, b)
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
            "🕹️ Control" to { openEditor() },
            (if (cross != null) "🎯 Quitar mira" else "🎯 Mira") to { val on = cross == null; Auto.p(this).edit().putBoolean("cross", on).apply(); showCross(on) },
            "💾 Guardar perfil" to { (gameNow ?: current)?.let { GameProfile.save(this, it); toast("Perfil guardado: este juego abrirá con este brillo y volumen") } },
            (if (HapticService.running) "📳 Vibración: sí" else "📳 Vibración") to {
                if (HapticService.running) HapticService.stop(this) else startActivity(Intent(this, MainActivity::class.java).putExtra("haptic", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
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
        s.text = "⏰ ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())} · 🎮 ${if (inGame) dur(System.currentTimeMillis() - sessionStart) else "-"}   🔋 ${b.pct}% · ${b.tempC} °C\n🧠 RAM ${used}% usada · libre ${mb(m.availMem / 1024)}\n🖥️ Pantalla a $hz Hz"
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
    // ---------------------------------------------------------------- juego: entrar / salir
    private fun enterGame(pkg: String) {
        gameNow = pkg; gamePkg = pkg; inGame = true; sessionStart = System.currentTimeMillis(); breakShown = 0
        profileOld = GameProfile.apply(this, pkg)
        startPad(pkg)
        showCross(Auto.b(this, "cross"))
    }
    private fun leaveGame() {
        if (gameNow == null) return
        val played = System.currentTimeMillis() - sessionStart
        if (played > 60_000) getSharedPreferences("procesos", MODE_PRIVATE).edit().putLong("played", getSharedPreferences("procesos", MODE_PRIVATE).getLong("played", 0) + played).apply()
        gameNow = null; gamePkg = null; inGame = false
        profileOld?.let { GameProfile.restore(this, it) }; profileOld = null
        stopPad(); closeEditor(); showCross(false); hideBubble()
    }
    private fun startPad(pkg: String) {
        stopPad()
        if (!Pad.enabled(this) || StopService.instance == null || !Pad.start(this, pkg)) return
        if (Pad.analog(this) && canOverlay(this)) {
            val v = PadInput(this)
            val lp = WindowManager.LayoutParams(1, 1, type(), WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT)
            lp.gravity = Gravity.TOP or Gravity.START
            runCatching { wm.addView(v, lp); padWin = v; v.requestFocus() }
        }
    }
    private fun stopPad() { Pad.stop(); padWin?.let { runCatching { wm.removeView(it) } }; padWin = null }
    private fun openEditor() {
        val pkg = gameNow ?: current ?: return
        if (StopService.instance == null) { toast("Primero activa la accesibilidad de Procesos (Ajustes de la app)"); return }
        panel?.let { runCatching { wm.removeView(it) } }; panel = null; stats = null
        stopPad()
        val e = PadEditor(this, pkg) { closeEditor(); startPad(pkg) }
        val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, type(),
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
        runCatching { wm.addView(e, lp); editor = e; e.requestFocus(); bubble?.visibility = View.GONE }
    }
    private fun closeEditor() { editor?.let { runCatching { wm.removeView(it) } }; editor = null; bubble?.visibility = View.VISIBLE }
    private var crossLp: WindowManager.LayoutParams? = null
    /** Ventana chiquita solo del tamaño de la mira: así los toques pasan al juego (Android 12+ bloquea ventanas que tapan toda la pantalla). */
    private fun showCross(on: Boolean) {
        if (!on) { cross?.let { runCatching { wm.removeView(it) } }; cross = null; crossLp = null; return }
        if (!canOverlay(this)) return
        val ap = Auto.p(this)
        val v = cross ?: CrossView(this).apply { inWindow = true }
        v.load(this)
        val lp = crossLp ?: WindowManager.LayoutParams(px(120f), px(120f), type(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.CENTER; lp.x = px(ap.getInt("cx", 0).toFloat()); lp.y = px(ap.getInt("cy", 0).toFloat())
        lp.alpha = 0.8f
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (cross == null) runCatching { wm.addView(v, lp); cross = v; crossLp = lp } else runCatching { wm.updateViewLayout(v, lp) }
    }
    private fun showNight(on: Boolean) {
        if (!on) { night?.let { runCatching { wm.removeView(it) } }; night = null; return }
        val lvl = Auto.i(this, "nlevel", 40)
        night?.let { if (it.level != lvl) { it.level = lvl; it.invalidate() }; return }
        if (!canOverlay(this)) return
        val v = NightView(this).apply { level = lvl }
        val dm = android.util.DisplayMetrics(); @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(dm)
        val lp = WindowManager.LayoutParams(dm.widthPixels, dm.heightPixels + px(200f), type(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.START; lp.y = -px(100f)
        lp.alpha = 0.8f   // con más opacidad Android 12+ bloquea los toques debajo
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        runCatching { wm.addView(v, lp); night = v }
    }

    /** Alertas y funciones automáticas (cada 2 s). */
    private fun extras(now: Long, b: Sys.Battery) {
        showNight(Auto.nightActive(this))
        // descanso
        val brk = Auto.i(this, "break", 60)
        if (inGame && brk > 0) { val mins = (now - sessionStart) / 60000; if (mins >= brk && mins / brk > breakShown) { breakShown = mins / brk
            notify(20, "⏰ Llevas ${dur(now - sessionStart)} jugando", "Descansa la vista unos minutos y estira las manos 🙌"); HapticService.pulse(HapticService.vibrator(this), 300, 0.6f) } }
        // calor
        if (Auto.b(this, "heat", true) && b.tempC >= Auto.i(this, "heatmax", 43) && now - heatAt > 300_000) { heatAt = now
            notify(21, "🔥 Tu cel está a ${b.tempC} °C", if (inGame) "Baja los gráficos del juego o descansa un rato para que no se trabe" else "Deja que se enfríe: quítale la funda o cierra apps pesadas") }
        // carga
        if (Auto.b(this, "charge")) {
            if (b.charging && b.pct >= Auto.i(this, "chargemax", 80) && !chargeAlerted) { chargeAlerted = true
                notify(22, "🔋 Batería al ${b.pct}%", "Desconecta el cargador para que tu batería dure más años"); HapticService.pulse(HapticService.vibrator(this), 500, 0.8f) }
            if (!b.charging) chargeAlerted = false
        }
        // datos móviles
        if (Auto.b(this, "datalimit") && now - dataAt > 1_800_000) { dataAt = now
            thread { val used = DataUse.total(this, DataUse.MOBILE, DataUse.monthStart()); val lim = Auto.i(this, "datagb", 5) * 1_000_000_000L
                val month = java.util.Calendar.getInstance().get(java.util.Calendar.MONTH)
                if (used >= lim && Auto.i(this, "dataalerted", -1) != month) { Auto.p(this).edit().putInt("dataalerted", month).apply()
                    notify(23, "📶 Usaste ${StorageInfo.gb(used)} de datos este mes", "Pasaste tu límite de ${Auto.i(this, "datagb", 5)} GB") } } }
        if (now - widgetAt > 60_000) { widgetAt = now; runCatching { ProcWidget.refresh(this) } }
    }
    private fun notify(id: Int, title: String, text: String) {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("alertas", "Alertas", NotificationManager.IMPORTANCE_HIGH))
        val n = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "alertas") else @Suppress("DEPRECATION") Notification.Builder(this))
            .setContentTitle(title).setContentText(text).setSmallIcon(android.R.drawable.ic_dialog_info).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(this, id, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build()
        runCatching { nm.notify(id, n) }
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
