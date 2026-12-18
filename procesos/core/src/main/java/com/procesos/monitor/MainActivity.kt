package com.procesos.monitor

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.min

private var BG = 0xFF060A14.toInt()
private var CARD = 0xB3111A2E.toInt()          // cristal oscuro
private var CARD2 = 0x99263A5E.toInt()
private var GREEN = 0xFF3DFFA8.toInt()
private const val ORANGE = 0xFFFFB13D.toInt()
private const val RED = 0xFFFF4D6D.toInt()
private var BLUE = 0xFF22D3FF.toInt()
private var PINK = 0xFFFF3DCB.toInt()
private var SUB = 0xFF9DB0CF.toInt()
private var FG = Color.WHITE
private var TRACK = 0x22FFFFFF
private var RAD = 1f
private var SKIN = Skin.NEON
/** Pone los colores del estilo: el de tu consola (dentro de ConsLauncher) o el que elegiste. */
private fun applySkin(ctx: Context) {
    val s = Skin.current(ctx); SKIN = s
    BG = s.bg1; CARD = s.card; CARD2 = s.card2; SUB = s.sub; FG = s.fg; GREEN = s.good; BLUE = s.accent; PINK = s.accent2; EDGE = s.edgeColor; RAD = s.radius
    TRACK = if (s.light) 0x22000000 else 0x22FFFFFF
    if (s === Skin.NEON) applyTheme(ctx.getSharedPreferences("procesos", Context.MODE_PRIVATE).getInt("tema", 0))
}
private var EDGE = 0x5522E3FF                  // borde neón de las tarjetas

class Theme(val name: String, val c1: Int, val c2: Int, val c3: Int)
private val THEMES = listOf(
    Theme("Neón (azul y rosa)", 0xFF3DFFA8.toInt(), 0xFF22D3FF.toInt(), 0xFFFF3DCB.toInt()),
    Theme("Rojo gamer", 0xFFFF8A3D.toInt(), 0xFFFF2D55.toInt(), 0xFFFFD23D.toInt()),
    Theme("Morado galaxia", 0xFFB98CFF.toInt(), 0xFF7C5CFF.toInt(), 0xFFFF5CD6.toInt()),
    Theme("Verde Matrix", 0xFF3DFF6E.toInt(), 0xFF00E5A0.toInt(), 0xFFB6FF3D.toInt()),
    Theme("Hielo", 0xFFBFF6FF.toInt(), 0xFF5AC8FA.toInt(), 0xFFE0E7FF.toInt()),
    Theme("Dorado", 0xFFFFE08A.toInt(), 0xFFFFB800.toInt(), 0xFFFF6B3D.toInt()))
private fun applyTheme(i: Int) { val t = THEMES[i.coerceIn(0, THEMES.size - 1)]; GREEN = t.c1; BLUE = t.c2; PINK = t.c3; EDGE = (t.c2 and 0x00FFFFFF) or 0x55000000 }

fun dur(ms: Long): String {
    val m = ms / 60000
    return if (m < 1) "menos de 1 min" else if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
}

class MainActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var content: FrameLayout
    private lateinit var rootFrame: FrameLayout
    private lateinit var prefs: Prefs
    private val tabs = ArrayList<LinearLayout>()
    private var tab = 0
    private var sub = 0                          // dentro de "Más": 0 menú, 1 historial, 2 ajustes
    private var resumed = false
    private var filter = 0                       // 0 activas, 1 todas
    private val selected = HashSet<String>()
    private var apps: List<AppItem> = emptyList()
    private val icons = HashMap<String, Drawable>()
    private val labels = HashMap<String, String>()
    private val dp get() = resources.displayMetrics.density
    private val title: Typeface get() = SKIN.titleFace()

    // ---------------------------------------------------------------- pequeños ayudantes de vistas
    private fun px(v: Float) = (v * dp).toInt()
    private fun round(color: Int, r: Float = 14f, stroke: Int = 0) = GradientDrawable().apply { setColor(color); cornerRadius = r * dp * RAD; if (stroke != 0) setStroke(px(1.2f), stroke) }
    private fun grad(a: Int, b: Int, r: Float) = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(a, b)).apply { cornerRadius = r * dp * RAD }
    private fun text(s: String, size: Float = 15f, color: Int = FG, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); typeface = Typeface.create(SKIN.bodyFace(), if (bold) Typeface.BOLD else Typeface.NORMAL)
    }
    private fun button(s: String, color: Int = GREEN, fg: Int = Color.BLACK, small: Boolean = false, run: () -> Unit) = TextView(this).apply {
        text = s; textSize = if (small) 13f else 15f; typeface = Typeface.create(SKIN.bodyFace(), Typeface.BOLD); gravity = Gravity.CENTER
        setTextColor(if (fg == Color.BLACK && Color.luminance(color) < 0.33f) Color.WHITE else if (fg == FG && Color.luminance(color) > 0.6f && !SKIN.light) Color.BLACK else fg)
        background = if (color == GREEN) grad(GREEN, BLUE, 22f) else if (color == BLUE) grad(BLUE, PINK, 22f) else round(color, 22f, if (color == CARD2) EDGE else 0)
        setPadding(px(if (small) 14f else 18f), px(if (small) 8f else 12f), px(if (small) 14f else 18f), px(if (small) 8f else 12f))
        setOnClickListener { v -> v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(70).withEndAction { v.animate().scaleX(1f).scaleY(1f).setDuration(110).start() }.start(); run() }
    }
    private fun card(vararg v: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = round(CARD, 22f, EDGE); setPadding(px(16f), px(14f), px(16f), px(14f))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(px(14f), px(6f), px(14f), px(6f)) }
        v.forEach { addView(it) }
    }
    private fun head(s: String, size: Float = 17f, color: Int = FG, bold: Boolean = true) = text(s, size, color, bold).apply { typeface = title; letterSpacing = 0.04f }
    private fun lp(w: Int = -1, h: Int = -2, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun label(pkg: String) = labels[pkg] ?: runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg).also { labels[pkg] = it }
    private fun icon(pkg: String) = icons[pkg] ?: runCatching { packageManager.getApplicationIcon(pkg) }.getOrElse { packageManager.defaultActivityIcon }.also { icons[pkg] = it }

    // ---------------------------------------------------------------- pantalla
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySkin(this); skinId = SKIN.id
        prefs = Prefs(this)
        window.statusBarColor = BG; window.navigationBarColor = SKIN.navColor or 0xFF000000.toInt()
        @Suppress("DEPRECATION") if (SKIN.light) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        rootFrame = FrameLayout(this).apply { setBackgroundColor(BG) }
        rootFrame.addView(SkinBg(this, SKIN), FrameLayout.LayoutParams(-1, -1))
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        val headRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(18f), px(12f), px(12f), px(4f)) }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(text(SKIN.title, 26f, bold = true).apply { typeface = title; letterSpacing = if (SKIN.upper) 0.12f else 0f
            paint.shader = android.graphics.LinearGradient(0f, 0f, 400f, 0f, BLUE, PINK, android.graphics.Shader.TileMode.CLAMP) })
        titles.addView(text(SKIN.subtitle, 12.5f, SUB))
        headRow.addView(titles, lp(0, -2, 1f))
        headRow.addView(button("⟳", CARD2, FG) { show(tab) })
        root.addView(headRow)
        content = FrameLayout(this)
        root.addView(content, lp(-1, 0, 1f))
        // barra de abajo con íconos
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(px(8f), px(6f), px(8f), px(8f)); background = round(SKIN.navColor, 0f) }
        listOf("🏠" to "Inicio", "🎮" to "Juegos", "📱" to "Apps", "📊" to "Sistema", "☰" to "Más").forEachIndexed { i, (ic, s) ->
            val t = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(0, px(6f), 0, px(6f)); setOnClickListener { if (i == 4) sub = 0; show(i) } }
            t.addView(text(ic, 19f).apply { gravity = Gravity.CENTER })
            t.addView(text(s, 11f, SUB, true).apply { gravity = Gravity.CENTER })
            tabs.add(t); bar.addView(t, lp(0, -2, 1f).apply { setMargins(px(3f), 0, px(3f), 0) })
        }
        root.addView(bar)
        rootFrame.addView(root, FrameLayout.LayoutParams(-1, -1))
        setContentView(rootFrame)
        thread { Root.check() }
        if (Sys.hasUsage(this)) show(0) else { sub = 2; show(4) }
        thread { SysInfo.loadGpu() }
        if (Sys.hasUsage(this)) runCatching { GameService.sync(this) }
        runCatching { ProcWidget.refresh(this) }
        if (intent?.getBooleanExtra("haptic", false) == true) { show(1); h.postDelayed({ startHaptic() }, 500) }
        intent?.getIntExtra("open", -1)?.let { if (it >= 0) { sub = it; show(4) } }
    }

    private var skinId = ""
    override fun onResume() { super.onResume(); resumed = true
        if (Skin.current(this).id != skinId) { recreate(); return }
        if (Shell.shizukuGranted() && !Tune.canWriteSecure(this)) thread { Shell.run("pm grant $packageName android.permission.WRITE_SECURE_SETTINGS") }
        when (tab) { 0 -> show(0); 3 -> sysTick(); else -> show(tab) } }
    override fun onPause() { super.onPause(); resumed = false }
    @Deprecated("") override fun onBackPressed() {
        overlayView?.let { it.onExit?.invoke(); overlayView = null; return }
        if (tab == 4 && sub != 0) { sub = 0; show(4) } else if (tab != 0) show(0) else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun show(i: Int) {
        CpuBench.cancel = true; stressOn = false; drainOn = false; keepOn(false); padTest = null; keysT = null
        sensorL?.let { (getSystemService(SENSOR_SERVICE) as android.hardware.SensorManager).unregisterListener(it) }; sensorL = null
        val same = i == lastTab && (i != 4 || sub == lastSub)
        val keepY = if (same) (content.getChildAt(0) as? ScrollView)?.scrollY ?: 0 else 0
        lastTab = i; lastSub = sub
        tab = i
        tabs.forEachIndexed { k, t ->
            t.background = if (k == i) round(0x3322D3FF, 16f, 0x8822D3FF.toInt()) else null
            (t.getChildAt(1) as TextView).setTextColor(if (k == i) BLUE else SUB)
            t.animate().scaleX(if (k == i) 1.08f else 1f).scaleY(if (k == i) 1.08f else 1f).setDuration(160).start()
        }
        content.removeAllViews()
        when (i) { 0 -> home(); 1 -> gamesTab(); 2 -> appsTab(); 3 -> systemTab(); else -> when (sub) { 1 -> historyTab(); 2 -> settingsTab(); 3 -> soundTab(); 4 -> storageTab(); 5 -> usageTab(); 6 -> videoTab(); 7 -> displayTab(); 8 -> cpuTab(); 9 -> gpuTab(); 10 -> batteryTab(); 11 -> stressTab(); 12 -> padTestTab(); 13 -> cleanerTab(); 14 -> wifiTab(); 15 -> dataTab(); 16 -> autoTab(); 17 -> benchHistTab(); 18 -> hardwareTab(); 19 -> logrosTab(); 20 -> themeTab(); else -> moreTab() } }
        if (same) {
            // mismo apartado (cambiaste un ajuste): quedarse donde estabas, sin brincar arriba
            (content.getChildAt(0) as? ScrollView)?.let { sv -> sv.post { sv.scrollTo(0, keepY) }; listOf(150L, 450L, 900L).forEach { d -> sv.postDelayed({ if (sv.scrollY < keepY) sv.scrollTo(0, keepY) }, d) } }
        } else content.getChildAt(0)?.let { it.alpha = 0f; it.translationY = px(18f).toFloat(); it.animate().alpha(1f).translationY(0f).setDuration(260).start() }
    }
    private var lastTab = -1
    private var lastSub = -1

    private fun scroll(inner: LinearLayout) = ScrollView(this).apply { addView(inner); isFillViewport = true; isVerticalScrollBarEnabled = false }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, px(4f), 0, px(16f)) }

    // ================================================================ INICIO
    private lateinit var health: HealthRing
    private lateinit var miniRam: Gauge
    private lateinit var miniBat: Gauge
    private lateinit var miniTemp: Gauge
    private lateinit var healthTxt: TextView
    private var boosting = false

    private fun score(): Int {
        val m = Sys.mem(this); val b = Sys.battery(this)
        val ram = (m.availMem.toFloat() / m.totalMem / 0.4f).coerceIn(0f, 1f)
        val temp = ((45f - b.tempC) / 10f).coerceIn(0f, 1f)
        val bat = if (b.charging) 1f else (b.pct / 40f).coerceIn(0f, 1f)
        return (ram * 45 + temp * 35 + bat * 20).toInt().coerceIn(1, 100)
    }

    private fun home() {
        val col = column()
        health = HealthRing(this)
        val box = FrameLayout(this)
        box.addView(health, FrameLayout.LayoutParams(-1, px(250f)))
        col.addView(box)
        healthTxt = text("", 14f, SUB).apply { gravity = Gravity.CENTER; setPadding(px(20f), 0, px(20f), px(4f)) }
        col.addView(healthTxt, lp())
        // botón grande de optimizar
        val boost = text("⚡  OPTIMIZAR", 20f, Color.BLACK, true).apply {
            typeface = title; letterSpacing = 0.12f; gravity = Gravity.CENTER; background = grad(GREEN, BLUE, 34f)
            setPadding(0, px(16f), 0, px(16f)); elevation = px(8f).toFloat()
            setOnClickListener { optimize() }
        }
        col.addView(boost, lp().apply { setMargins(px(48f), px(10f), px(48f), px(12f)) })
        boost.animate().scaleX(1.03f).scaleY(1.03f).setDuration(900).withEndAction(object : Runnable { var up = false
            override fun run() { if (!boost.isAttachedToWindow) return; boost.animate().scaleX(if (up) 1.03f else 1f).scaleY(if (up) 1.03f else 1f).setDuration(900).withEndAction(this).start(); up = !up } }).start()
        // tres medidores pequeños
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(px(10f), 0, px(10f), 0) }
        fun mini(g: Gauge, l: String): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = round(CARD, 20f, EDGE); setPadding(0, px(10f), 0, px(8f))
            addView(g, LinearLayout.LayoutParams(px(82f), px(82f))); addView(text(l, 12.5f, SUB, true).apply { gravity = Gravity.CENTER })
        }
        miniRam = Gauge(this); miniBat = Gauge(this); miniTemp = Gauge(this)
        listOf(mini(miniRam, "Memoria"), mini(miniBat, "Batería"), mini(miniTemp, "Calor")).forEach { row.addView(it, lp(0, -2, 1f).apply { setMargins(px(4f), 0, px(4f), 0) }) }
        col.addView(row)
        // accesos rápidos
        fun tile(ic: String, t: String, d: String, c1: Int, run: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = round(CARD, 22f, (c1 and 0x00FFFFFF) or 0x66000000); setPadding(px(14f), px(14f), px(14f), px(14f))
            addView(text(ic, 26f)); addView(text(t, 15f, FG, true).apply { typeface = title; setPadding(0, px(6f), 0, 0) }); addView(text(d, 12f, SUB))
            setOnClickListener { run() }
        }
        val g1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(px(10f), px(10f), px(10f), 0) }
        g1.addView(tile("🎮", "Modo juego", "Boost y Game Bar", PINK) { show(1) }, lp(0, -2, 1f).apply { setMargins(px(4f), 0, px(4f), 0) })
        g1.addView(tile("🌐", "Velocidad", "Prueba tu Internet", BLUE) { startActivity(Intent(this, SpeedActivity::class.java)) }, lp(0, -2, 1f).apply { setMargins(px(4f), 0, px(4f), 0) })
        val g2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(px(10f), px(8f), px(10f), 0) }
        g2.addView(tile("📱", "Apps activas", "Ciérralas o detenlas", GREEN) { show(2) }, lp(0, -2, 1f).apply { setMargins(px(4f), 0, px(4f), 0) })
        g2.addView(tile("🕘", "Historial", "Quién corrió atrás", ORANGE) { sub = 1; show(4) }, lp(0, -2, 1f).apply { setMargins(px(4f), 0, px(4f), 0) })
        val g3 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(px(10f), px(8f), px(10f), 0) }
        g3.addView(tile("🗑️", "Limpiador", "Archivos basura", PINK) { sub = 13; show(4) }, lp(0, -2, 1f).apply { setMargins(px(4f), 0, px(4f), 0) })
        g3.addView(tile("🔋", "Ahorro extremo", "Un toque y dura más", ORANGE) { extremeSaver() }, lp(0, -2, 1f).apply { setMargins(px(4f), 0, px(4f), 0) })
        col.addView(g1); col.addView(g2); col.addView(g3)
        content.addView(scroll(col))
        tick()
    }

    private fun tick() {
        if (!resumed || tab != 0 || !::health.isInitialized) return
        val m = Sys.mem(this); val b = Sys.battery(this)
        val usedPct = ((m.totalMem - m.availMem) * 100 / m.totalMem).toInt()
        if (!boosting) {
            val s = score()
            val (word, col) = when { s >= 80 -> "EXCELENTE" to GREEN; s >= 60 -> "BIEN" to BLUE; s >= 40 -> "REGULAR" to ORANGE; else -> "NECESITA AYUDA" to RED }
            health.set(s / 100f, "$s", word, col)
            healthTxt.text = when {
                usedPct > 80 -> "La memoria está muy llena. Toca OPTIMIZAR para liberar espacio."
                b.tempC > 42 -> "Tu cel está caliente (${b.tempC} °C). Cierra juegos o apps pesadas un rato."
                !b.charging && b.pct < 20 -> "Batería baja (${b.pct}%). Conecta el cargador pronto."
                else -> "Todo se ve bien. Memoria libre: ${mb(m.availMem / 1024)}."
            }
        }
        miniRam.set(usedPct / 100f, "$usedPct%")
        miniBat.set(b.pct / 100f, "${b.pct}%", inverse = true)
        miniTemp.set(((b.tempC - 20f) / 30f).coerceIn(0f, 1f), "${b.tempC.toInt()}°")
        h.postDelayed({ tick() }, 1500)
    }

    /** Animación de optimizar: el anillo gira, se cierran apps y se muestra cuánto se liberó. */
    private fun optimize() {
        if (boosting) return
        boosting = true
        health.spin(true); health.set(0f, "…", "OPTIMIZANDO", BLUE); healthTxt.text = "Cerrando apps en segundo plano…"
        thread {
            val r = Boost.apply(this, null)
            Logros.add(this, "opt", 1); Logros.add(this, "mb", r.mb)
            Thread.sleep(900)
            h.post {
                boosting = false; health.spin(false)
                health.set(score() / 100f, "+${r.mb}", "MB LIBERADOS", GREEN)
                healthTxt.text = "Se revisaron ${r.apps} apps. ${if (r.mb > 0) "Tu cel tiene ${r.mb} MB más de memoria libre." else "La memoria ya estaba en buen estado."}"
                h.postDelayed({ if (tab == 0) tick() }, 3500)
            }
        }
    }

    private fun cleanAll() = optimize()

    // ================================================================ JUEGOS
    private fun gamesTab() {
        val col = column()
        val gs = GameStore(this)
        col.addView(card(head("🚀 GAME BOOST"), text("Toca un juego: antes de abrirlo se cierran las apps de fondo y se aplican tus opciones. Al salir del juego todo vuelve a como estaba.", 13.5f, SUB)))
        // opciones
        val opts = card(head("Al jugar…"))
        fun opt(k: String, t: String, def: Boolean, ok: Boolean, fix: (() -> Unit)?) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(6f), 0, px(6f)) }
            r.addView(text(t, 14.5f), lp(0, -2, 1f))
            if (!ok && fix != null) r.addView(button("Dar permiso", ORANGE, Color.BLACK, true) { fix() })
            else r.addView(android.widget.Switch(this).apply { isChecked = gs.opt(k, def); setOnCheckedChangeListener { _, v -> gs.setOpt(k, v) }
                thumbTintList = android.content.res.ColorStateList.valueOf(BLUE) })
            opts.addView(r)
        }
        opt("kill", "🧹 Cerrar apps en segundo plano", true, true, null)
        opt("dnd", "🔕 No molestar (sin notificaciones)", true, Boost.canDnd(this)) { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); toast("Activa Procesos") }
        opt("bright", "☀️ Brillo al máximo", false, Boost.canBrightness(this)) { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))) }
        opt("anim", "✨ Apagar animaciones", true, Tune.canWriteSecure(this), null)
        col.addView(opts)
        // game bar
        val overlay = GameService.canOverlay(this)
        val barCard = card(head("🎮 GAME BAR"), text("Una burbuja flotante que aparece sola cuando abres un juego: hora, batería, temperatura, RAM, limpiar memoria, No molestar, captura y brillo.", 13.5f, SUB))
        val br = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(8f), 0, 0) }
        br.addView(text(if (gs.barOn && GameService.running) "Activada" else "Desactivada", 15f, if (gs.barOn) GREEN else SUB, true), lp(0, -2, 1f))
        if (!overlay) br.addView(button("Permitir burbuja", ORANGE, Color.BLACK, true) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))); toast("Activa \"Mostrar sobre otras apps\"") })
        else br.addView(android.widget.Switch(this).apply { isChecked = gs.barOn && GameService.running; thumbTintList = android.content.res.ColorStateList.valueOf(PINK)
            setOnCheckedChangeListener { _, v ->
                gs.barOn = v
                if (v) { if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 3)
                    runCatching { GameService.start(this@MainActivity) }; toast("Game Bar activada: abre un juego") }
                else GameService.sync(this@MainActivity)
                h.postDelayed({ show(1) }, 300)
            } })
        barCard.addView(br)
        if (Build.MANUFACTURER.equals("HUAWEI", true) || Build.MANUFACTURER.equals("HONOR", true))
            barCard.addView(text("En Huawei: Ajustes → Batería → Inicio de apps → Procesos → manual y todo activado, para que la burbuja no se cierre.", 12f, ORANGE).apply { setPadding(0, px(8f), 0, 0) })
        col.addView(barCard)
        gameExtras(col)
        // lista de juegos
        val listCard = card(head("Tus juegos"))
        col.addView(listCard)
        listCard.addView(text("Buscando juegos…", 13f, SUB))
        content.addView(scroll(col))
        thread {
            val games = gs.games(this)
            h.post {
                if (tab != 1) return@post
                listCard.removeViewAt(1)
                if (games.isEmpty()) listCard.addView(text("No encontré juegos. Agrega los tuyos con el botón de abajo.", 13.5f, SUB))
                games.chunked(3).forEach { rowG ->
                    val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(6f), 0, 0) }
                    rowG.forEach { g ->
                        val cell = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = round(0x66101828, 20f, 0x44FF3DCB); setPadding(px(6f), px(12f), px(6f), px(10f))
                            addView(android.widget.ImageView(this@MainActivity).apply { setImageDrawable(g.icon) }, LinearLayout.LayoutParams(px(56f), px(56f)))
                            addView(text(g.label, 12.5f, FG, true).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, px(6f), 0, 0) })
                            addView(text("⚡ BOOST", 11f, PINK, true).apply { gravity = Gravity.CENTER })
                            setOnClickListener { boostAndPlay(g) }
                            setOnLongClickListener {
                                AlertDialog.Builder(this@MainActivity).setTitle(g.label).setItems(arrayOf("Abrir sin boost", "Quitar de mis juegos")) { _, i ->
                                    if (i == 0) packageManager.getLaunchIntentForPackage(g.pkg)?.let { startActivity(it) }
                                    else { gs.removed = gs.removed + g.pkg; gs.added = gs.added - g.pkg; show(1) }
                                }.show(); true }
                        }
                        r.addView(cell, lp(0, -2, 1f).apply { setMargins(px(4f), 0, px(4f), 0) })
                    }
                    repeat(3 - rowG.size) { r.addView(View(this), lp(0, 1, 1f).apply { setMargins(px(4f), 0, px(4f), 0) }) }
                    listCard.addView(r)
                }
                listCard.addView(button("+ Agregar juego", CARD2, FG, true) { addGame() }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(10f) } })
            }
        }
    }

    private fun addGame() {
        thread {
            val pm = packageManager; val gs = GameStore(this); val have = gs.gamePkgs(this)
            @Suppress("DEPRECATION")
            val list = pm.getInstalledApplications(0).filter { it.packageName != packageName && pm.getLaunchIntentForPackage(it.packageName) != null && it.packageName !in have }
                .map { it.packageName to pm.getApplicationLabel(it).toString() }.sortedBy { it.second.lowercase() }
            h.post {
                AlertDialog.Builder(this).setTitle("¿Qué juego agregas?").setItems(list.map { it.second }.toTypedArray()) { _, i ->
                    gs.added = gs.added + list[i].first; gs.removed = gs.removed - list[i].first; show(1)
                }.show()
            }
        }
    }

    /** Pantalla de boost con animación y luego abre el juego. */
    private fun boostAndPlay(g: GameStore.Game) {
        val ov = FrameLayout(this).apply { setBackgroundColor(0xEE040810.toInt()); isClickable = true }
        val ring = HealthRing(this)
        ov.addView(ring, FrameLayout.LayoutParams(-1, px(300f), Gravity.CENTER))
        val msg = text("Preparando ${g.label}…", 16f, FG, true).apply { gravity = Gravity.CENTER }
        ov.addView(msg, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = px(120f) })
        rootFrame.addView(ov, FrameLayout.LayoutParams(-1, -1))
        ov.alpha = 0f; ov.animate().alpha(1f).setDuration(200).start()
        ring.spin(true); ring.set(0f, "🚀", "GAME BOOST", PINK)
        thread {
            val r = Boost.apply(this, g.pkg)
            Logros.add(this, "boost", 1); Logros.add(this, "mb", r.mb)
            h.post { ring.spin(false); ring.set(1f, "+${r.mb}", "MB LIBRES", GREEN); msg.text = "${r.done.joinToString(" · ").ifEmpty { "Listo" }}\n¡A jugar!" }
            Thread.sleep(1300)
            h.post {
                packageManager.getLaunchIntentForPackage(g.pkg)?.let { startActivity(it) }
                h.postDelayed({ rootFrame.removeView(ov) }, 600)
            }
        }
    }

    // ================================================================ MÁS
    private fun moreTab() {
        val col = column()
        fun big(ic: String, t: String, d: String, run: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = round(CARD, 22f, EDGE); setPadding(px(16f), px(16f), px(16f), px(16f))
            layoutParams = lp().apply { setMargins(px(14f), px(6f), px(14f), px(6f)) }
            addView(text(ic, 28f), lp(px(52f), -2))
            addView(LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL; addView(text(t, 16f, FG, true).apply { typeface = title }); addView(text(d, 12.5f, SUB)) }, lp(0, -2, 1f))
            addView(text("›", 26f, BLUE, true))
            setOnClickListener { run() }
        }
        col.addView(head("  HERRAMIENTAS", 13f, SUB).apply { setPadding(px(18f), px(6f), 0, px(2f)) })
        col.addView(big("🗑️", "Limpiador", "APKs, temporales, miniaturas y fotos duplicadas") { sub = 13; show(4) })
        col.addView(big("📡", "Analizador de Wi-Fi", "Redes cercanas, canales y cuál conviene") { sub = 14; show(4) })
        col.addView(big("📶", "Uso de datos", "Datos móviles por app y alerta de límite") { sub = 15; show(4) })
        col.addView(big("🤖", "Automático y widget", "Optimizar solo, ahorro extremo, widget") { sub = 16; show(4) })
        col.addView(big("🔊", "Sonido", "Amplificador de volumen, ecualizador y control por canal") { sub = 3; show(4) })
        col.addView(big("💾", "Almacenamiento", "Capacidad, espacio libre y apps que más ocupan") { sub = 4; show(4) })
        col.addView(big("⏱️", "Tiempo de uso", "Cuánto usas el cel hoy y en la semana, por app") { sub = 5; show(4) })
        col.addView(big("🖥️", "Pantalla", "Brillo, saturación, contraste y prueba de píxeles") { sub = 7; show(4) })
        col.addView(head("  PRUEBAS DE RENDIMIENTO", 13f, SUB).apply { setPadding(px(18f), px(12f), 0, px(2f)) })
        col.addView(big("🧠", "Prueba de CPU", "Velocidad del procesador: un núcleo y todos") { sub = 8; show(4) })
        col.addView(big("🎮", "Prueba de GPU", "Gráficos 3D: FPS en 3 escenas") { sub = 9; show(4) })
        col.addView(big("🔥", "Prueba de estrés", "3 min al 100%: ¿se calienta y baja la velocidad?") { sub = 11; show(4) })
        col.addView(big("🔋", "Prueba de batería", "Salud, capacidad real, cargador y duración") { sub = 10; show(4) })
        col.addView(big("🔧", "Prueba de hardware", "Bocinas, micrófono, vibración, linterna, sensores") { sub = 18; show(4) })
        col.addView(big("📈", "Historial de pruebas", "Compara tus resultados con el tiempo") { sub = 17; show(4) })
        col.addView(big("🎬", "Prueba de video", "Fluidez, FPS, pantalla y formatos de video") { sub = 6; show(4) })
        col.addView(big("🕘", "Historial de segundo plano", "Las últimas apps que corrieron sin estar en pantalla") { sub = 1; show(4) })
        col.addView(big("🌐", "Prueba de velocidad", "Ping, bajada, subida y tu versión de Wi-Fi") { startActivity(Intent(this, SpeedActivity::class.java)) })
        col.addView(head("  TÚ", 13f, SUB).apply { setPadding(px(18f), px(12f), 0, px(2f)) })
        col.addView(big("🏆", "Logros", "Tus medallas y estadísticas") { sub = 19; show(4) })
        col.addView(big("🎨", "Temas", "Cambia los colores de la app") { sub = 20; show(4) })
        col.addView(big("🕹️", "Probar mi control", "Ve en vivo los botones y joysticks") { sub = 12; show(4) })
        col.addView(big("⚙️", "Ajustes y permisos", "Acceso al uso, accesibilidad, lista blanca") { sub = 2; show(4) })
        col.addView(big("📊", "Sistema completo", "CPU, GPU, memoria, temperaturas, rendimiento") { show(3) })
        content.addView(scroll(col))
    }


    // ================================================================ SONIDO
    private fun seek(max: Int, value: Int, color: Int, onChange: (Int) -> Unit) = android.widget.SeekBar(this).apply {
        this.max = max; progress = value
        progressTintList = android.content.res.ColorStateList.valueOf(color); thumbTintList = android.content.res.ColorStateList.valueOf(color)
        setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: android.widget.SeekBar?, p: Int, user: Boolean) { if (user) onChange(p) }
            override fun onStartTrackingTouch(s: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(s: android.widget.SeekBar?) {}
        })
    }

    private fun soundTab() {
        val col = column(); backToMore(col)
        val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
        // amplificador
        val g = AudioBoost.gain(this)
        val db = text("", 34f, PINK, true).apply { typeface = title; gravity = Gravity.CENTER }
        fun dbTxt(p: Int) { db.text = if (p == 0) "APAGADO" else "+${"%.1f".format(p * 0.2f)} dB"; db.setTextColor(if (p > 70) RED else if (p > 40) ORANGE else PINK) }
        dbTxt(g)
        val amp = card(head("🔊 AMPLIFICADOR DE VOLUMEN"),
            text("Sube el volumen por encima del máximo normal (hasta +20 dB). Funciona en música, videos y juegos.", 13f, SUB), db)
        amp.addView(seek(100, g, PINK) { p -> AudioBoost.setGain(this, p); dbTxt(p)
            if (p > 0 && !GameService.running) runCatching { GameService.start(this) } })
        val presetsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(6f), 0, 0) }
        listOf("Apagado" to 0, "+25%" to 25, "+50%" to 50, "Máximo" to 100).forEach { (l, v) ->
            presetsRow.addView(button(l, CARD2, FG, true) { AudioBoost.setGain(this, v); if (v > 0 && !GameService.running) runCatching { GameService.start(this) }; show(4) }, lp(0, -2, 1f).apply { setMargins(px(3f), 0, px(3f), 0) })
        }
        amp.addView(presetsRow)
        amp.addView(text("⚠️ Arriba de +50% el sonido puede distorsionar y forzar la bocina. Úsalo con volumen moderado y no por horas con audífonos.", 12f, ORANGE).apply { setPadding(0, px(8f), 0, 0) })
        AudioBoost.ensure()
        if (AudioBoost.error != null && !AudioBoost.active && g == 0) amp.addView(text("Tu sistema podría bloquear el amplificador global: ${AudioBoost.error}", 11.5f, SUB))
        col.addView(amp)
        // ecualizador
        val eqCard = card(head("🎚️ ECUALIZADOR"))
        val info = AudioBoost.eqInfo()
        if (info == null) eqCard.addView(text("Tu cel no permite ecualizador global.", 13f, SUB))
        else {
            val (n, freqs, range) = info
            val lv = AudioBoost.bands(this, n)
            val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) }
            val es = mapOf("Normal" to "Normal", "Classical" to "Clásica", "Dance" to "Dance", "Flat" to "Plano", "Folk" to "Folk", "Heavy Metal" to "Metal", "Hip Hop" to "Hip Hop", "Jazz" to "Jazz", "Pop" to "Pop", "Rock" to "Rock")
            chips.addView(button(if (AudioBoost.eqOn(this)) "Apagar" else "Apagado", if (AudioBoost.eqOn(this)) RED else CARD2, FG, true) { AudioBoost.eqOff(this); show(4) }.apply { layoutParams = lp(-2, -2).apply { marginEnd = px(6f) } })
            AudioBoost.presets().forEachIndexed { i, nm ->
                val on = AudioBoost.eqOn(this) && AudioBoost.preset(this) == i
                chips.addView(button(es[nm] ?: nm, if (on) BLUE else CARD2, FG, true) { AudioBoost.usePreset(this, i); if (!GameService.running) runCatching { GameService.start(this) }; show(4) }.apply { layoutParams = lp(-2, -2).apply { marginEnd = px(6f) } })
            }
            eqCard.addView(hs)
            for (b in 0 until n) {
                val f = freqs[b] / 1000
                val lab = text("", 13f, FG)
                fun lt(m: Int) { lab.text = "${if (f >= 1000) "${f / 1000} kHz" else "$f Hz"}   ${if (m >= 0) "+" else ""}${"%.1f".format(m / 100f)} dB" }
                lt(lv[b])
                eqCard.addView(lab.apply { setPadding(0, px(8f), 0, 0) })
                eqCard.addView(seek(range[1] - range[0], lv[b] - range[0], BLUE) { p -> val m = p + range[0]; AudioBoost.setBand(this, b, m); lt(m)
                    if (!GameService.running) runCatching { GameService.start(this) } })
            }
            eqCard.addView(text("Graves ← → Agudos", 11.5f, SUB).apply { gravity = Gravity.CENTER })
        }
        col.addView(eqCard)
        // controlador por canal
        val vc = card(head("🎛️ CONTROL DE VOLUMEN AVANZADO"), text("Cada tipo de sonido por separado, con su nivel exacto.", 13f, SUB))
        AudioBoost.streams.forEach { (st, name) ->
            val mx = am.getStreamMaxVolume(st); val mn = if (Build.VERSION.SDK_INT >= 28) am.getStreamMinVolume(st) else 0
            val lab = text("", 13.5f)
            fun lt(v: Int) { lab.text = "$name   $v/$mx  (${v * 100 / maxOf(mx, 1)}%)" }
            lt(am.getStreamVolume(st))
            vc.addView(lab.apply { setPadding(0, px(8f), 0, 0) })
            vc.addView(seek(mx - mn, am.getStreamVolume(st) - mn, GREEN) { p ->
                runCatching { am.setStreamVolume(st, p + mn, if (st == android.media.AudioManager.STREAM_MUSIC) android.media.AudioManager.FLAG_PLAY_SOUND else 0); lt(p + mn) }
                    .onFailure { toast("Para cambiar este canal activa el permiso de No molestar") } })
        }
        val mode = when (am.ringerMode) { android.media.AudioManager.RINGER_MODE_SILENT -> "Silencio"; android.media.AudioManager.RINGER_MODE_VIBRATE -> "Vibrar"; else -> "Sonido" }
        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(10f), 0, 0) }
        listOf("🔔 Sonido" to android.media.AudioManager.RINGER_MODE_NORMAL, "📳 Vibrar" to android.media.AudioManager.RINGER_MODE_VIBRATE, "🔕 Silencio" to android.media.AudioManager.RINGER_MODE_SILENT).forEach { (l, m) ->
            modes.addView(button(l, if (am.ringerMode == m) BLUE else CARD2, FG, true) {
                runCatching { am.ringerMode = m; show(4) }.onFailure { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); toast("Activa Procesos para cambiar el modo") } },
                lp(0, -2, 1f).apply { setMargins(px(3f), 0, px(3f), 0) })
        }
        vc.addView(modes)
        val devs = runCatching { am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).map { d -> when (d.type) {
            android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Bocina"; android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Auricular"
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Audífonos con cable"
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth: ${d.productName}"; android.media.AudioDeviceInfo.TYPE_USB_HEADSET -> "USB: ${d.productName}"; else -> null } }.filterNotNull().distinct() }.getOrDefault(emptyList())
        val rate = am.getProperty(android.media.AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE) ?: "?"
        val frames = am.getProperty(android.media.AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER) ?: "?"
        vc.addView(text("Modo: $mode\nSalidas: ${devs.joinToString(", ")}\nFrecuencia de salida: $rate Hz · búfer $frames muestras" +
            "\nAudio de baja latencia: ${if (packageManager.hasSystemFeature("android.hardware.audio.low_latency")) "sí" else "no"} · Pro audio: ${if (packageManager.hasSystemFeature("android.hardware.audio.pro")) "sí" else "no"}", 12.5f, SUB).apply { setPadding(0, px(10f), 0, 0) })
        col.addView(vc)
        content.addView(scroll(col))
    }

    // ================================================================ ALMACENAMIENTO
    private fun storageTab() {
        val col = column(); backToMore(col)
        val (total, used, free) = StorageInfo.totals(this)
        val ring = Gauge(this); ring.set(used.toFloat() / total, "${used * 100 / total}%")
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(ring, LinearLayout.LayoutParams(px(120f), px(120f)))
        top.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(14f), 0, 0, 0)
            addView(text("Capacidad: ${StorageInfo.gb(total)}", 16f, FG, true))
            addView(text("Usado: ${StorageInfo.gb(used)}", 14f, ORANGE)); addView(text("Libre: ${StorageInfo.gb(free)}", 14f, GREEN)) }, lp(0, -2, 1f))
        col.addView(card(head("💾 ALMACENAMIENTO"), top))
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val legend = text("Calculando cuánto ocupa cada app…", 12.5f, SUB)
        val cats = card(head("¿Qué ocupa espacio?"), bar, legend)
        col.addView(cats)
        val list = card(head("Apps más pesadas"))
        col.addView(list)
        content.addView(scroll(col))
        if (!Sys.hasUsage(this)) { legend.text = "Activa \"Acceso al uso\" en Ajustes para ver cuánto ocupa cada app."; return }
        thread {
            val apps = StorageInfo.apps(this)
            h.post {
                if (tab != 4 || sub != 4) return@post
                val a = apps.sumOf { it.app }; val d = apps.sumOf { it.data }; val c = apps.sumOf { it.cache }
                val other = (used - a - d - c).coerceAtLeast(0)
                val parts = listOf(Triple("Apps", a, BLUE), Triple("Datos de apps", d, PINK), Triple("Caché", c, ORANGE), Triple("Fotos, videos, sistema y otros", other, GREEN))
                parts.forEach { (_, v, col2) -> bar.addView(View(this).apply { background = round(col2, 4f) }, lp(0, px(18f), maxOf(v.toFloat(), 1f)).apply { marginEnd = px(2f) }) }
                legend.text = parts.joinToString("\n") { (n, v, _) -> "● $n: ${StorageInfo.gb(v)}" }
                legend.setTextColor(FG); legend.setPadding(0, px(8f), 0, 0)
                apps.take(25).forEach { s ->
                    val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(6f), 0, px(6f))
                        setOnClickListener { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${s.pkg}"))) } }
                    r.addView(ImageView(this).apply { setImageDrawable(icon(s.pkg)) }, LinearLayout.LayoutParams(px(36f), px(36f)))
                    r.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(10f), 0, 0, 0)
                        addView(text(label(s.pkg), 14f, FG, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                        addView(text("App ${StorageInfo.gb(s.app)} · datos ${StorageInfo.gb(s.data)} · caché ${StorageInfo.gb(s.cache)}", 11.5f, SUB)) }, lp(0, -2, 1f))
                    r.addView(text(StorageInfo.gb(s.total), 14f, BLUE, true))
                    list.addView(r)
                }
                list.addView(text("Toca una app para abrir su información y borrar caché o datos.", 12f, SUB).apply { setPadding(0, px(6f), 0, 0) })
            }
        }
    }

    // ================================================================ TIEMPO DE USO
    private fun usageTab() {
        val col = column(); backToMore(col)
        val big = text("…", 40f, FG, true).apply { typeface = title }
        val subt = text("", 13f, SUB)
        col.addView(card(head("⏱️ TIEMPO DE PANTALLA HOY"), big, subt))
        val chart = WeekBars(this)
        col.addView(card(head("Últimos 7 días"), chart.apply { layoutParams = lp(-1, px(150f)) }))
        val list = card(head("Por app (hoy)"))
        col.addView(list)
        content.addView(scroll(col))
        if (!Sys.hasUsage(this)) { big.text = "—"; subt.text = "Activa \"Acceso al uso\" en Ajustes."; return }
        thread {
            val today = ScreenTime.today(this); val week = ScreenTime.week(this); val unl = ScreenTime.unlocks(this)
            h.post {
                if (tab != 4 || sub != 5) return@post
                val tot = today.sumOf { it.second }
                big.text = dur(tot)
                val avg = week.dropLast(1).filter { it.total > 0 }.map { it.total }.average().let { if (it.isNaN()) 0L else it.toLong() }
                subt.text = "Desbloqueos hoy: $unl" + if (avg > 0) " · promedio diario: ${dur(avg)}" else ""
                chart.set(week)
                val mx = today.firstOrNull()?.second ?: 1L
                today.take(30).forEach { (p, t) ->
                    val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(6f), 0, px(6f)) }
                    r.addView(ImageView(this).apply { setImageDrawable(icon(p)) }, LinearLayout.LayoutParams(px(34f), px(34f)))
                    val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(10f), 0, px(8f), 0) }
                    mid.addView(text(label(p), 14f, FG, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                    val track = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; background = round(TRACK, 4f) }
                    track.addView(View(this).apply { background = grad(BLUE, PINK, 4f) }, lp(0, px(6f), t.toFloat()))
                    track.addView(View(this), lp(0, px(6f), (mx - t).toFloat().coerceAtLeast(0.0001f)))
                    mid.addView(track, lp(-1, px(6f)).apply { topMargin = px(4f) })
                    r.addView(mid, lp(0, -2, 1f)); r.addView(text(dur(t), 13f, BLUE, true))
                    list.addView(r)
                }
                if (today.isEmpty()) list.addView(text("Sin datos todavía.", 13f, SUB))
            }
        }
    }

    // ================================================================ PRUEBA DE VIDEO
    private fun videoTab() {
        val col = column(); backToMore(col)
        val hz = (if (Build.VERSION.SDK_INT >= 30) display?.refreshRate else @Suppress("DEPRECATION") windowManager.defaultDisplay.refreshRate) ?: 60f
        val modes = runCatching { (if (Build.VERSION.SDK_INT >= 30) display!! else @Suppress("DEPRECATION") windowManager.defaultDisplay).supportedModes.map { it.refreshRate.toInt() }.distinct().sorted() }.getOrDefault(emptyList())
        val hdr = runCatching { (if (Build.VERSION.SDK_INT >= 30) display!! else @Suppress("DEPRECATION") windowManager.defaultDisplay).hdrCapabilities.supportedHdrTypes.map { when (it) { 1 -> "Dolby Vision"; 2 -> "HDR10"; 3 -> "HLG"; 4 -> "HDR10+"; else -> "?" } } }.getOrDefault(emptyList())
        val dm = resources.displayMetrics
        // prueba de fluidez
        val stage = FluidTest(this)
        val res = text("Toca INICIAR: se dibujan cientos de partículas durante 8 s y se mide cuántos cuadros por segundo logra tu pantalla.", 13f, SUB)
        lateinit var go: TextView
        go = button("▶  INICIAR PRUEBA", GREEN) {
            go.isEnabled = false; go.text = "Probando…"; res.text = "Midiendo…"
            stage.run(hz) { fps, drops, jank ->
                go.isEnabled = true; go.text = "▶  REPETIR"
                val pct = (fps / hz * 100).toInt().coerceAtMost(100)
                val (w, c) = when { pct >= 95 -> "Súper fluido" to GREEN; pct >= 80 -> "Fluido" to BLUE; pct >= 60 -> "Aceptable" to ORANGE; else -> "Se traba" to RED }
                res.text = "$w — ${"%.1f".format(fps)} FPS de ${hz.toInt()} Hz posibles ($pct%)\nCuadros perdidos: $drops · tirones fuertes: $jank"
                res.setTextColor(c)
            }
        }
        col.addView(card(head("🎬 PRUEBA DE FLUIDEZ"), stage.apply { layoutParams = lp(-1, px(220f)).apply { setMargins(0, px(8f), 0, px(8f)) } }, res, go.apply { layoutParams = lp().apply { topMargin = px(10f) } }))
        // pantalla
        col.addView(card(head("📺 TU PANTALLA"), text("Resolución: ${dm.widthPixels} × ${dm.heightPixels} · ${dm.densityDpi} dpi\nFrecuencia actual: ${hz.toInt()} Hz" +
            (if (modes.size > 1) "\nModos disponibles: ${modes.joinToString(" / ")} Hz" else "") +
            "\nHDR: ${if (hdr.isEmpty()) "no" else hdr.joinToString(", ")}", 13.5f)))
        // códecs
        val cc = card(head("🎞️ ¿QUÉ VIDEO PUEDE REPRODUCIR?"), text("Formatos que tu procesador decodifica (por hardware = sin gastar mucha batería).", 12.5f, SUB))
        thread {
            val cs = runCatching { VideoInfo.codecs() }.getOrDefault(emptyList())
            h.post {
                if (tab != 4 || sub != 6) return@post
                cs.forEach { c ->
                    val q = when { c.fps4k != null -> "4K hasta ${c.fps4k.toInt()} fps"; c.fps1080 != null -> "1080p hasta ${c.fps1080.toInt()} fps"; else -> "hasta ${c.maxW}×${c.maxH}" }
                    val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(7f), 0, px(7f)) }
                    r.addView(text(if (c.hw) "✅" else "⚠️", 18f), lp(px(34f), -2))
                    r.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
                        addView(text(c.name, 14.5f, FG, true)); addView(text("$q · ${if (c.hw) "por hardware" else "por software"}${if (c.hdr) " · HDR" else ""}", 12f, SUB)) }, lp(0, -2, 1f))
                    cc.addView(r)
                }
                val yt = cs.filter { it.hw }.map { it.name }
                cc.addView(text("YouTube/Netflix: " + when { yt.any { it.startsWith("AV1") } -> "reproduce la mejor calidad con AV1."; yt.any { it.startsWith("VP9") } -> "usa VP9, bien para 1080p."; else -> "usa H.264, calidad estándar." }, 12.5f, BLUE).apply { setPadding(0, px(6f), 0, 0) })
            }
        }
        col.addView(cc)
        content.addView(scroll(col))
    }


    // ================================================================ PANTALLA
    private fun bp() = getSharedPreferences("bench", MODE_PRIVATE)
    private fun keepOn(on: Boolean) { if (on) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    private fun displayTab() {
        val col = column(); backToMore(col)
        val cr = contentResolver
        // brillo
        val bc = card(head("☀️ BRILLO"))
        if (!Boost.canBrightness(this)) bc.addView(button("Dar permiso para cambiar el brillo", ORANGE, Color.BLACK, true) { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))) })
        else {
            val auto = runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE) == 1 }.getOrDefault(false)
            val cur = runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(128)
            val lab = text("Nivel: ${cur * 100 / 255}%", 14f)
            bc.addView(lab)
            bc.addView(seek(255, cur, ORANGE) { v -> runCatching { Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0); Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, v.coerceAtLeast(1)) }; lab.text = "Nivel: ${v * 100 / 255}%" })
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(6f), 0, 0) }
            r.addView(button(if (auto) "Automático: sí" else "Automático: no", if (auto) BLUE else CARD2, FG, true) { runCatching { Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, if (auto) 0 else 1) }; show(4) }, lp(0, -2, 1f).apply { marginEnd = px(6f) })
            r.addView(button("☀️ Máximo", ORANGE, Color.BLACK, true) { runCatching { Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0); Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, 255) }; show(4) }, lp(0, -2, 1f))
            bc.addView(r)
        }
        col.addView(bc)
        // modo noche
        val nc = card(head("🌙 MODO NOCHE (luz azul)"), text("Pone un filtro cálido encima de todo para cansar menos la vista de noche.", 13f, SUB))
        if (!GameService.canOverlay(this)) nc.addView(button("Permitir mostrar sobre otras apps", ORANGE, Color.BLACK, true) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }.apply { layoutParams = lp().apply { topMargin = px(6f) } })
        else {
            nc.addView(switchRow("Activar filtro", Auto.b(this, "night"), ORANGE) { Auto.set(this, "night", it); if (it) Logros.add(this, "night", 1) })
            nc.addView(text("Intensidad", 13.5f)); nc.addView(seek(100, Auto.i(this, "nlevel", 40), ORANGE) { Auto.p(this).edit().putInt("nlevel", it).apply() })
            nc.addView(switchRow("Solo de noche (horario)", Auto.b(this, "nightsched")) { Auto.set(this, "nightsched", it) })
            val fr = listOf(19, 20, 21, 22, 23); val to = listOf(5, 6, 7, 8, 9)
            nc.addView(text("Desde", 12.5f, SUB)); nc.addView(chipRow(fr.map { "$it:00" }, fr.indexOf(Auto.i(this, "nfrom", 21)).coerceAtLeast(0), ORANGE) { Auto.set(this, "nfrom", fr[it]); show(4) })
            nc.addView(text("Hasta", 12.5f, SUB)); nc.addView(chipRow(to.map { "$it:00" }, to.indexOf(Auto.i(this, "nto", 7)).coerceAtLeast(0), ORANGE) { Auto.set(this, "nto", to[it]); show(4) })
        }
        col.addView(nc)
        // saturación: root o Shizuku
        val cc = card(head("🌈 SATURACIÓN Y CONTRASTE"))
        if (Shell.available()) {
            val satL = text("Saturación: ${ColorFx.sat(this)}%", 14f); val conL = text("Contraste: ${ColorFx.con(this)}%", 14f)
            cc.addView(text("✅ Activo con ${Shell.mode()}: cambia los colores de TODA la pantalla, también dentro de los juegos. Lo controlas igual desde la burbuja → 🌈.", 13f, GREEN))
            cc.addView(chipRow(ColorFx.presets.map { it.first }, ColorFx.presets.indexOfFirst { it.second == ColorFx.sat(this) && it.third == ColorFx.con(this) }, PINK) { ColorFx.set(this, ColorFx.presets[it].second, ColorFx.presets[it].third); show(4) })
            cc.addView(satL.apply { setPadding(0, px(6f), 0, 0) }); cc.addView(seek(250, ColorFx.sat(this), PINK) { v -> ColorFx.set(this, v, ColorFx.con(this)); satL.text = "Saturación: $v%" })
            cc.addView(conL); cc.addView(seek(60, ColorFx.con(this) - 80, BLUE) { v -> ColorFx.set(this, ColorFx.sat(this), v + 80); conL.text = "Contraste: ${v + 80}%" })
            cc.addView(small("Si al mover la barra no cambia nada, tu Huawei no permite este ajuste; usa el modo Vivo de abajo."))
        } else {
            cc.addView(text("Para subir la saturación de toda la pantalla (también en juegos) sin root se usa la app gratuita Shizuku. Se configura una sola vez:", 13.5f, SUB))
            cc.addView(text("1. Instala Shizuku (botón de abajo).\n2. En tu cel: Ajustes → Acerca del teléfono → toca 7 veces \"Número de compilación\" para activar Opciones de desarrollador.\n3. Ajustes → Sistema → Opciones de desarrollador → activa \"Depuración inalámbrica\" (conectado a Wi-Fi).\n4. Abre Shizuku → \"Iniciar vía depuración inalámbrica\" → Emparejar, y escribe el código que te sale en la notificación.\n5. Regresa aquí y toca \"Conectar con Shizuku\".\n\nDespués de reiniciar el cel hay que tocar Iniciar en Shizuku otra vez.", 13f).apply { setPadding(0, px(8f), 0, px(8f)); setLineSpacing(0f, 1.15f) })
            val inst = Shell.shizukuInstalled(this)
            cc.addView(button(if (inst) "✔ Shizuku instalado: abrir" else "⬇️ Descargar Shizuku", if (inst) CARD2 else BLUE, if (inst) FG else Color.BLACK, true) {
                if (inst) packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let { startActivity(it) }
                else runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RikkaApps/Shizuku/releases/latest"))) } }.apply { layoutParams = lp().apply { topMargin = px(4f) } })
            cc.addView(button("🔗 Conectar con Shizuku", GREEN) {
                if (!Shell.shizukuRunning()) toast(if (inst) "Shizuku no está iniciado: ábrelo y toca Iniciar" else "Primero instala Shizuku")
                else if (!Shell.shizukuGranted()) { Shell.askShizuku(); h.postDelayed({ show(4) }, 3000) } else show(4)
            }.apply { layoutParams = lp().apply { topMargin = px(8f) } })
            cc.addView(small("Mientras tanto, tu Huawei trae su propio modo vívido:"))
            cc.addView(button("Abrir modo de color de Huawei (elige \"Vivo\")", CARD2, FG, true) { runCatching { startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS)) } }.apply { layoutParams = lp().apply { topMargin = px(6f) } })
        }
        col.addView(cc)
        // prueba de pantalla
        col.addView(card(head("🔍 PRUEBA DE PANTALLA"), text("Colores sólidos para encontrar píxeles muertos, degradados para ver el contraste, líneas finas para la nitidez y prueba táctil. Toca la pantalla para pasar a la siguiente; atrás para salir.", 13f, SUB),
            button("▶  Iniciar prueba de pantalla", GREEN) { screenTest() }.apply { layoutParams = lp().apply { topMargin = px(10f) } }))
        content.addView(scroll(col))
    }

    private fun screenTest() {
        val v = ScreenTestView(this)
        rootFrame.addView(v, FrameLayout.LayoutParams(-1, -1))
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        v.onExit = { rootFrame.removeView(v); window.decorView.systemUiVisibility = 0 }
        overlayView = v
    }
    private var overlayView: ScreenTestView? = null

    // ================================================================ CPU
    private fun cpuTab() {
        val col = column(); backToMore(col)
        val sp = bp()
        val ring = HealthRing(this).apply { set(0f, "CPU", SysInfo.socName().uppercase(), BLUE) }
        col.addView(ring, lp(-1, px(220f)))
        val prog = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progressTintList = android.content.res.ColorStateList.valueOf(BLUE) }
        val st = text("Mide qué tan rápido es tu procesador con tareas reales: primero con un núcleo y luego con todos (${Runtime.getRuntime().availableProcessors()}). Tarda unos 15 segundos.", 13f, SUB)
        val res = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lateinit var go: TextView
        go = button("▶  INICIAR PRUEBA DE CPU", GREEN) {
            go.isEnabled = false; go.alpha = 0.5f; keepOn(true); ring.spin(true); res.removeAllViews()
            thread {
                val t0 = SysInfo.temps().maxOfOrNull { it.second }
                val r = CpuBench.run { s, f -> h.post { st.text = s; prog.progress = (f * 100).toInt() } }
                val t1 = SysInfo.temps().maxOfOrNull { it.second }
                h.post {
                    keepOn(false); go.isEnabled = true; go.alpha = 1f; go.text = "▶  REPETIR"; ring.spin(false)
                    if (CpuBench.cancel) return@post
                    BenchHistory.add(this, "cpu", r.multi, "${r.single}"); Logros.add(this, "cpu", 1)
                    val bestM = maxOf(sp.getInt("cpu_m", 0), r.multi)
                    sp.edit().putInt("cpu_s", maxOf(sp.getInt("cpu_s", 0), r.single)).putInt("cpu_m", bestM).putInt("cpu_last_s", r.single).putInt("cpu_last_m", r.multi).apply()
                    ring.set((r.multi.toFloat() / bestM).coerceIn(0f, 1f), "${r.multi}", "MULTINÚCLEO", GREEN)
                    st.text = "Un núcleo: ${r.single} puntos · Todos los núcleos: ${r.multi} puntos"
                    r.parts.forEachIndexed { i, (s, m) -> res.addView(text("${CpuBench.names[i]}:  $s  /  $m", 13.5f).apply { setPadding(0, px(4f), 0, 0) }) }
                    if (t0 != null && t1 != null) res.addView(text("Temperatura: ${t0.toInt()} °C → ${t1.toInt()} °C", 13f, ORANGE).apply { setPadding(0, px(6f), 0, 0) })
                    res.addView(text("Mejor resultado guardado: ${sp.getInt("cpu_s", 0)} / $bestM. Más puntos = más rápido. Compara antes y después de usar el Boost, o con la batería en ahorro.", 12f, SUB).apply { setPadding(0, px(6f), 0, 0) })
                }
            }
        }
        col.addView(card(head("🧠 PRUEBA DE CPU"), st, prog.apply { layoutParams = lp().apply { setMargins(0, px(8f), 0, px(8f)) } }, res, go.apply { layoutParams = lp().apply { topMargin = px(10f) } }))
        if (sp.getInt("cpu_last_m", 0) > 0) st.text = "Último resultado: ${sp.getInt("cpu_last_s", 0)} (un núcleo) · ${sp.getInt("cpu_last_m", 0)} (todos)"
        content.addView(scroll(col))
    }

    // ================================================================ GPU
    private fun gpuTab() {
        val col = column(); backToMore(col)
        val sp = bp()
        val box = FrameLayout(this).apply { background = round(0xFF000000.toInt(), 18f) }
        val fpsT = text("", 22f, FG, true).apply { typeface = title; setShadowLayer(6f, 0f, 0f, Color.BLACK); setPadding(px(12f), px(8f), 0, 0) }
        val st = text("Dibuja un fractal 3 veces cada vez más pesado (7 s cada escena) y mide los FPS. Tarda ~21 segundos. GPU: ${SysInfo.gpu?.renderer ?: "—"}", 13f, SUB)
        val res = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lateinit var go: TextView
        go = button("▶  INICIAR PRUEBA DE GPU", GREEN) {
            go.isEnabled = false; go.alpha = 0.5f; keepOn(true); res.removeAllViews(); box.removeAllViews()
            val gl = GLSurfaceView(this)
            gl.setEGLContextClientVersion(2)
            val r = GpuBench({ s, f -> h.post { fpsT.text = "${GpuBench.sceneNames[s]} · ${"%.1f".format(f)} FPS" } }) { list ->
                h.post {
                    keepOn(false); go.isEnabled = true; go.alpha = 1f; go.text = "▶  REPETIR"
                    val sc = GpuBench.score(list)
                    BenchHistory.add(this, "gpu", sc); Logros.add(this, "gpu", 1)
                    sp.edit().putInt("gpu", maxOf(sp.getInt("gpu", 0), sc)).putInt("gpu_last", sc).apply()
                    fpsT.text = "Puntuación: $sc"
                    list.forEachIndexed { i, f -> res.addView(text("${GpuBench.sceneNames[i]}: ${"%.1f".format(f)} FPS", 14f).apply { setPadding(0, px(4f), 0, 0) }) }
                    val worst = list.last()
                    res.addView(text(when { worst >= 30 -> "Excelente: aguanta juegos pesados."; list[1] >= 30 -> "Bien: juegos medianos fluidos; en los pesados baja gráficos."; list[0] >= 30 -> "Básica: mejor jugar en calidad baja."; else -> "Muy limitada para juegos 3D." }, 13.5f, BLUE).apply { setPadding(0, px(6f), 0, 0) })
                    res.addView(text("Mejor resultado guardado: ${sp.getInt("gpu", 0)}", 12f, SUB))
                    h.postDelayed({ runCatching { box.removeView(gl) } }, 300)
                }
            }
            gl.setRenderer(r); gl.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            box.addView(gl, FrameLayout.LayoutParams(-1, -1)); box.addView(fpsT)
        }
        col.addView(card(head("🎮 PRUEBA DE GPU"), box.apply { layoutParams = lp(-1, px(260f)).apply { setMargins(0, px(8f), 0, px(8f)) } }, st, res, go.apply { layoutParams = lp().apply { topMargin = px(10f) } }))
        if (sp.getInt("gpu_last", 0) > 0) fpsT.text = "Último: ${sp.getInt("gpu_last", 0)}"
        box.addView(fpsT)
        content.addView(scroll(col))
    }

    // ================================================================ ESTRÉS
    private var stressOn = false
    private fun stressTab() {
        val col = column(); backToMore(col)
        val chart = Chart(this, PINK); val tchart = Chart(this, ORANGE)
        val st = text("Pone el procesador al 100% durante 3 minutos y mide si baja su velocidad por el calor (\"throttling\"). Es normal que el cel se caliente.", 13f, SUB)
        val res = text("", 14f, FG, true)
        lateinit var go: TextView
        go = button("▶  INICIAR ESTRÉS (3 min)", GREEN) {
            if (stressOn) { stressOn = false; return@button }
            stressOn = true; CpuBench.cancel = false; go.text = "■  DETENER"; keepOn(true)
            val scores = ArrayList<Float>(); val temps = ArrayList<Float>(); var first = 0
            thread {
                val end = System.currentTimeMillis() + 180_000
                while (stressOn && System.currentTimeMillis() < end) {
                    val s = CpuBench.stressStep(3000); if (first <= 0) first = maxOf(s, 1)
                    scores.add(s.toFloat()); temps.add(BatteryTest.intent(this)?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0)?.div(10f) ?: 0f)
                    val left = (end - System.currentTimeMillis()) / 1000
                    val sc = scores.toList(); val tc = temps.toList()
                    h.post {
                        chart.set(sc.map { it / (first * 1.15f) }, "$s pts"); tchart.set(tc.map { (it - 20f) / 30f }, "${tc.last().toInt()} °C")
                        st.text = "Corriendo… faltan ${left.coerceAtLeast(0)} s"
                    }
                }
                h.post {
                    stressOn = false; keepOn(false); go.text = "▶  REPETIR"
                    if (scores.size < 3) { st.text = "Detenido."; return@post }
                    val last = scores.takeLast(3).average(); val best = scores.max()
                    val stab = (last / best * 100).toInt()
                    if (scores.size >= 30) { BenchHistory.add(this, "stress", stab); Logros.add(this, "stress", 1) }
                    st.text = "Terminado."
                    res.text = "Estabilidad: $stab%  ·  ${if (stab >= 90) "No baja casi nada, excelente." else if (stab >= 75) "Baja un poco con el calor, normal." else "Baja bastante con el calor: en juegos largos puede trabarse."}\nTemperatura: ${temps.first().toInt()} °C → ${temps.max().toInt()} °C"
                    res.setTextColor(if (stab >= 90) GREEN else if (stab >= 75) ORANGE else RED)
                }
            }
        }
        col.addView(card(head("🔥 PRUEBA DE ESTRÉS"), st, text("Rendimiento", 12.5f, SUB).apply { setPadding(0, px(8f), 0, 0) }, chart.apply { layoutParams = lp(-1, px(120f)) },
            text("Temperatura de la batería", 12.5f, SUB).apply { setPadding(0, px(8f), 0, 0) }, tchart.apply { layoutParams = lp(-1, px(100f)) }, res.apply { setPadding(0, px(8f), 0, 0) },
            go.apply { layoutParams = lp().apply { topMargin = px(10f) } }))
        content.addView(scroll(col))
    }

    // ================================================================ BATERÍA
    private var drainOn = false
    private fun batteryTab() {
        val col = column(); backToMore(col)
        val design = BatteryTest.design(this); val est = BatteryTest.estimatedFull(this).let { if (design > 0 && it > design * 13 / 10) 0 else it }
        val healthPct = if (design > 0 && est > 0) (est * 100 / design).coerceAtMost(100) else -1
        val ring = HealthRing(this)
        if (healthPct > 0) ring.set(healthPct / 100f, "$healthPct%", "SALUD DE BATERÍA", if (healthPct >= 85) GREEN else if (healthPct >= 70) ORANGE else RED)
        else ring.set(BatteryTest.pct(this) / 100f, "${BatteryTest.pct(this)}%", "CARGA", GREEN)
        col.addView(ring, lp(-1, px(220f)))
        val b = BatteryTest.intent(this)
        val cyc = b?.getIntExtra("android.os.extra.CYCLE_COUNT", -1) ?: -1
        col.addView(card(head("🔋 TU BATERÍA"), text(
            "Estado: ${BatteryTest.health(this)}" +
            (if (design > 0) "\nCapacidad de fábrica: $design mAh" else "") +
            (if (est > 0) "\nCapacidad real estimada: ~$est mAh" else "\nCapacidad real: carga arriba de 15% para estimarla") +
            (if (cyc >= 0) "\nCiclos de carga: $cyc" else "") +
            "\nTemperatura: ${(b?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f} °C · Voltaje: ${(b?.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000f} V", 14f).apply { setLineSpacing(0f, 1.25f) },
            text("La capacidad real es un cálculo aproximado con lo que reporta el sistema; es más exacta con la carga entre 50% y 100%.", 11.5f, SUB).apply { setPadding(0, px(6f), 0, 0) }))
        // cargador
        val live = text("", 26f, GREEN, true).apply { typeface = title }
        val liveSub = text("", 13f, SUB)
        var maxW = 0f
        col.addView(card(head("⚡ PRUEBA DEL CARGADOR"), live, liveSub))
        fun chargeTick() {
            if (tab != 4 || sub != 10) return
            val (ma, v) = BatteryTest.current(this)
            if (BatteryTest.charging(this)) {
                val w = ma * v / 1000f; maxW = maxOf(maxW, w)
                live.text = "${"%.1f".format(w)} W"; live.setTextColor(GREEN)
                liveSub.text = "$ma mA · ${"%.2f".format(v)} V · máximo: ${"%.1f".format(maxW)} W\n" + when { maxW >= 25 -> "Carga súper rápida ✅"; maxW >= 15 -> "Carga rápida"; maxW >= 7.5 -> "Carga normal"; else -> "Carga lenta: revisa el cable o usa el cargador original" } +
                    "\nTip: con la pantalla prendida y el cel caliente carga más lento."
            } else { live.text = "Desconectado"; live.setTextColor(SUB); liveSub.text = "Conecta el cargador para medir su velocidad real en watts. Consumo ahora: $ma mA" }
            h.postDelayed({ chargeTick() }, 1000)
        }
        val ca = card(head("🔔 AVISO AL CARGAR"), text("Cargar siempre al 100% gasta la batería más rápido. Te aviso para que desconectes.", 13f, SUB))
        ca.addView(switchRow("Avisarme al llegar a…", Auto.b(this, "charge"), GREEN) { Auto.set(this, "charge", it) })
        val chg = listOf(80, 85, 90, 100)
        ca.addView(chipRow(chg.map { "$it%" }, chg.indexOf(Auto.i(this, "chargemax", 80)).coerceAtLeast(0), GREEN) { Auto.set(this, "chargemax", chg[it]); show(4) })
        col.addView(ca)
        // prueba de duración
        val chart = Chart(this, BLUE)
        val dst = text("Mide cuánto consume tu cel durante 3 minutos y calcula cuántas horas te duraría la batería. Desconecta el cargador antes.", 13f, SUB)
        val dres = text("", 14f, FG, true)
        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(8f), 0, 0) }
        fun startDrain(heavy: Boolean) {
            if (drainOn) { drainOn = false; return }
            if (BatteryTest.charging(this)) { toast("Desconecta el cargador primero"); return }
            drainOn = true; keepOn(true); dres.text = ""
            val samples = ArrayList<Float>(); val p0 = BatteryTest.pct(this)
            val workers = if (heavy) List(Runtime.getRuntime().availableProcessors()) { thread { var x = 0.0; while (drainOn) { x += Math.sin(x) + 1 } } } else emptyList()
            thread {
                val end = System.currentTimeMillis() + 180_000
                while (drainOn && System.currentTimeMillis() < end) {
                    Thread.sleep(1000); samples.add(BatteryTest.current(this).first.toFloat())
                    val left = (end - System.currentTimeMillis()) / 1000; val avg = samples.average(); val sm = samples.toList()
                    h.post { val mx = maxOf(sm.max(), 1f); chart.set(sm.map { it / (mx * 1.1f) }, "${sm.last().toInt()} mA"); dst.text = "Midiendo (${if (heavy) "uso pesado" else "uso ligero"})… faltan ${left.coerceAtLeast(0)} s · promedio ${avg.toInt()} mA" }
                }
                val ok = System.currentTimeMillis() >= end
                drainOn = false; workers.forEach { it.join(200) }
                h.post {
                    keepOn(false)
                    if (!ok || samples.isEmpty()) { dst.text = "Prueba detenida."; return@post }
                    val avg = samples.average().toFloat(); val cap = if (est > 0) est else if (design > 0) design else 5000
                    val full = cap / avg; val now = full * BatteryTest.pct(this) / 100f
                    dst.text = "Terminado. Consumo promedio: ${avg.toInt()} mA"
                    BenchHistory.add(this, if (heavy) "bat" else "bat", (full * 10).toInt(), if (heavy) "pesado" else "ligero"); Logros.add(this, "battery", 1)
                    dres.text = "Con batería llena: ~${"%.1f".format(full)} h de ${if (heavy) "juego pesado" else "uso ligero"}\nCon tu ${BatteryTest.pct(this)}% actual: ~${"%.1f".format(now)} h" +
                        (if (p0 != BatteryTest.pct(this)) "\nBajó ${p0 - BatteryTest.pct(this)}% en 3 minutos" else "")
                }
            }
        }
        modes.addView(button("📖 Uso ligero", CARD2, FG, true) { startDrain(false) }, lp(0, -2, 1f).apply { marginEnd = px(6f) })
        modes.addView(button("🔥 Uso pesado", PINK, Color.BLACK, true) { startDrain(true) }, lp(0, -2, 1f))
        col.addView(card(head("⏳ PRUEBA DE DURACIÓN"), dst, chart.apply { layoutParams = lp(-1, px(110f)).apply { topMargin = px(8f) } }, dres.apply { setPadding(0, px(8f), 0, 0) }, modes,
            text("Toca el mismo botón otra vez para detener.", 11.5f, SUB).apply { setPadding(0, px(4f), 0, 0) }))
        content.addView(scroll(col))
        chargeTick()
    }


    // ================================================================ utilidades nuevas
    private fun chipRow(opts: List<String>, selected: Int, color: Int = BLUE, pick: (Int) -> Unit): HorizontalScrollView {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(6f), 0, px(2f)) }
        opts.forEachIndexed { i, s -> r.addView(button(s, if (i == selected) color else CARD2, if (i == selected) Color.BLACK else FG, true) { pick(i) }, lp(-2, -2).apply { marginEnd = px(6f) }) }
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(r) }
    }
    private fun switchRow(label: String, on: Boolean, color: Int = BLUE, change: (Boolean) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(6f), 0, px(6f))
        addView(text(label, 14.5f), lp(0, -2, 1f))
        addView(android.widget.Switch(this@MainActivity).apply { isChecked = on; thumbTintList = android.content.res.ColorStateList.valueOf(color); setOnCheckedChangeListener { _, v -> change(v) } })
    }
    private fun small(s: String, c: Int = SUB) = text(s, 12f, c).apply { setPadding(0, px(6f), 0, 0) }

    // ================================================================ vibración
    private var hapticWanted = false
    private fun startHaptic() {
        if (Build.VERSION.SDK_INT < 29) { toast("La vibración por sonido necesita Android 10 o más nuevo"); return }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            hapticWanted = true; requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 9); return }
        toast("Toca \"Iniciar ahora\": solo se usa el SONIDO del juego para saber cuándo vibrar")
        HapticService.ask(this, 77)
    }
    @Deprecated("") override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(req, res, data)
        if (req == 77) {
            if (res == RESULT_OK && data != null) { HapticService.start(this, res, data); Logros.add(this, "haptic", 1); toast("📳 Vibración activada: abre tu juego") }
            else toast("Sin ese permiso no puedo saber cuándo vibrar")
            h.postDelayed({ if (tab == 1) show(1) }, 600)
        }
    }
    override fun onRequestPermissionsResult(req: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(req, perms, res)
        val ok = res.isNotEmpty() && res.all { it == android.content.pm.PackageManager.PERMISSION_GRANTED }
        when (req) {
            9 -> if (ok && hapticWanted) { hapticWanted = false; HapticService.ask(this, 77) } else if (!ok) toast("Necesito el permiso de audio para la vibración")
            10 -> if (ok) show(4) else toast("Sin ubicación Android no deja ver las redes Wi-Fi")
            11 -> if (ok) show(4)
            12 -> if (ok) show(4)
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); intent.getIntExtra("open", -1).let { if (it >= 0) { sub = it; show(4) } }; if (intent.getBooleanExtra("haptic", false)) { show(1); h.postDelayed({ startHaptic() }, 400) } }

    // ================================================================ JUEGOS: extras
    private fun gameExtras(col: LinearLayout) {
        // --- vibración
        val hp = HapticService.prefs(this)
        val hc = card(head("📳 VIBRACIÓN TIPO CONTROL"), text("Tu cel vibra con los disparos, saltos, golpes y explosiones del juego, como un control. Usa el sonido del juego para saber cuándo vibrar (no graba nada).", 13f, SUB))
        hc.addView(switchRow(if (HapticService.running) "Activada" else "Desactivada", HapticService.running, PINK) { v -> if (v) startHaptic() else { HapticService.stop(this); h.postDelayed({ show(1) }, 300) } })
        val meter = View(this).apply { background = grad(BLUE, PINK, 6f) }
        val meterBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; background = round(TRACK, 6f) }
        meterBox.addView(meter, lp(0, px(8f), 0.01f)); val rest = View(this); meterBox.addView(rest, lp(0, px(8f), 1f))
        val hitsT = small("")
        if (HapticService.running) { hc.addView(meterBox.apply { layoutParams = lp().apply { topMargin = px(4f) } }); hc.addView(hitsT)
            fun tickM() { if (tab != 1 || !meterBox.isAttachedToWindow) return; (meter.layoutParams as LinearLayout.LayoutParams).weight = HapticService.level + 0.01f
                (rest.layoutParams as LinearLayout.LayoutParams).weight = 1.01f - HapticService.level; meterBox.requestLayout(); hitsT.text = "Sonido del juego en vivo · vibraciones: ${HapticService.hits}"; h.postDelayed({ tickM() }, 80) }
            tickM() }
        hc.addView(text("Fuerza de la vibración", 13.5f).apply { setPadding(0, px(8f), 0, 0) })
        hc.addView(seek(100, HapticService.intensity(this), PINK) { hp.edit().putInt("int", it).apply() })
        hc.addView(text("Sensibilidad (más = vibra con sonidos más suaves)", 13.5f))
        hc.addView(seek(100, HapticService.sensitivity(this), BLUE) { hp.edit().putInt("sens", it).apply() })
        hc.addView(text("Vibrar con…", 13.5f).apply { setPadding(0, px(6f), 0, 0) })
        hc.addView(chipRow(listOf("💥 Todo", "💣 Explosiones y saltos", "🔫 Disparos"), HapticService.mode(this), PINK) { hp.edit().putInt("mode", it).apply(); show(1) })
        hc.addView(switchRow("Solo dentro de juegos", HapticService.onlyGames(this)) { hp.edit().putBoolean("games", it).apply() })
        hc.addView(button("Probar vibración", CARD2, FG, true) { val v = HapticService.vibrator(this); thread { listOf(40L to 1f, 25L to 0.6f, 25L to 0.6f, 90L to 1f).forEach { (ms, s) -> HapticService.pulse(v, ms, s * HapticService.intensity(this) / 100f); Thread.sleep(ms + 140) } } }
            .apply { layoutParams = lp(-2, -2).apply { topMargin = px(6f) } })
        hc.addView(small("Algunos juegos no dejan que otras apps escuchen su sonido; en esos no vibrará. Si vibra con la música, activa \"Solo dentro de juegos\"."))
        col.addView(hc)
        // --- control físico
        val pads = Pad.controllers()
        val pc = card(head("🕹️ CONTROL FÍSICO (tipo Octopus)"), text("Conecta un control por Bluetooth o cable y úsalo en juegos que solo tienen botones en pantalla: cada botón del control \"toca\" el botón del juego.", 13f, SUB))
        pc.addView(text(if (pads.isEmpty()) "🔌 No hay control conectado" else "✅ Conectado: ${pads.joinToString(", ")}", 14.5f, if (pads.isEmpty()) ORANGE else GREEN, true).apply { setPadding(0, px(8f), 0, 0) })
        if (StopService.instance == null) pc.addView(button("Activar accesibilidad de Procesos", ORANGE, Color.BLACK, true) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); toast("Busca Procesos y actívalo") }.apply { layoutParams = lp().apply { topMargin = px(6f) } })
        pc.addView(switchRow("Usar mi control en los juegos", Pad.enabled(this), GREEN) { Pad.setEnabled(this, it); GameService.sync(this) })
        pc.addView(switchRow("Joysticks analógicos", Pad.analog(this)) { Pad.setAnalog(this, it) })
        pc.addView(text("Velocidad de la cámara (joystick derecho)", 13.5f))
        pc.addView(seek(100, Pad.lookSpeed(this), BLUE) { getSharedPreferences("pad", MODE_PRIVATE).edit().putInt("look", it).apply() })
        val mapped = Pad.mappedGames(this)
        pc.addView(small(if (mapped.isEmpty()) "Todavía no tienes juegos mapeados." else "Juegos mapeados: ${mapped.joinToString(", ") { label(it) }}", if (mapped.isEmpty()) SUB else FG))
        pc.addView(text("Cómo se usa:\n1. Abre tu juego (con la Game Bar activada).\n2. Toca la burbuja 🎮 → 🕹️ Control.\n3. \"+ Botón\" y presiona el botón de tu control; arrastra el círculo encima del botón del juego.\n4. \"+ Mover\" va sobre el joystick del juego y \"+ Cámara\" donde se gira la vista.\n5. Guardar ✔. Se acuerda para cada juego.", 12.5f).apply { setPadding(0, px(8f), 0, 0); setLineSpacing(0f, 1.15f) })
        pc.addView(button("🎮 Probar mi control", BLUE, Color.BLACK, true) { sub = 12; show(4) }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(8f) } })
        pc.addView(small("Si \"Joysticks analógicos\" hace que el juego se pause o no responda, apágalo: los botones y la cruceta seguirán funcionando."))
        col.addView(pc)
        // --- mira
        val ap = Auto.p(this)
        val prev = CrossView(this).apply { load(this@MainActivity) }
        val crc = card(head("🎯 MIRA PARA DISPAROS"), text("Un punto de mira fijo en el centro de la pantalla mientras juegas. También la prendes y apagas desde la burbuja.", 13f, SUB))
        crc.addView(switchRow("Mostrar mira en juegos", Auto.b(this, "cross"), PINK) { Auto.set(this, "cross", it) })
        crc.addView(FrameLayout(this).apply { background = round(0xFF2A3A2A.toInt(), 16f); addView(prev, FrameLayout.LayoutParams(-1, -1)) }, lp(-1, px(110f)).apply { setMargins(0, px(6f), 0, px(4f)) })
        crc.addView(chipRow(CrossView.styles, ap.getInt("cs", 3)) { ap.edit().putInt("cs", it).apply(); prev.load(this); show(1) })
        crc.addView(chipRow(CrossView.names, ap.getInt("cc", 0), PINK) { ap.edit().putInt("cc", it).apply(); prev.load(this); show(1) })
        crc.addView(text("Tamaño", 13.5f)); crc.addView(seek(100, ap.getInt("csz", 50), PINK) { ap.edit().putInt("csz", it).apply(); prev.load(this) })
        crc.addView(text("Mover a los lados / arriba-abajo (si el centro del juego no es el de la pantalla)", 12.5f, SUB))
        crc.addView(seek(200, ap.getInt("cx", 0) + 100, BLUE) { ap.edit().putInt("cx", it - 100).apply(); prev.load(this) })
        crc.addView(seek(200, ap.getInt("cy", 0) + 100, BLUE) { ap.edit().putInt("cy", it - 100).apply(); prev.load(this) })
        col.addView(crc)
        // --- descanso, calor, perfiles
        val brkOpts = listOf(0, 30, 60, 90, 120)
        val dc = card(head("⏰ DESCANSO, CALOR Y PERFILES"))
        dc.addView(text("Avisarme después de jugar…", 13.5f))
        dc.addView(chipRow(listOf("Nunca", "30 min", "1 h", "1 h 30", "2 h"), brkOpts.indexOf(Auto.i(this, "break", 60)).coerceAtLeast(0)) { Auto.set(this, "break", brkOpts[it]); show(1) })
        dc.addView(switchRow("Alerta si el cel se calienta", Auto.b(this, "heat", true), ORANGE) { Auto.set(this, "heat", it) })
        val heatOpts = listOf(40, 42, 43, 45)
        dc.addView(chipRow(heatOpts.map { "$it °C" }, heatOpts.indexOf(Auto.i(this, "heatmax", 43)).coerceAtLeast(0), ORANGE) { Auto.set(this, "heatmax", heatOpts[it]); show(1) })
        dc.addView(small("💾 Perfil por juego: dentro del juego, acomoda brillo, volumen y amplificador como te guste y toca la burbuja → \"Guardar perfil\". Cada vez que abras ese juego se pone igual, y al salir regresa como estaba."))
        dc.addView(small("Las alertas de calor y descanso necesitan que la Game Bar esté activada.", ORANGE))
        col.addView(dc)
    }

    // ================================================================ PROBAR CONTROL
    private var padTest: PadTestView? = null
    private fun padTestTab() {
        val col = column(); backToMore(col)
        val pads = Pad.controllers()
        val v = PadTestView(this); padTest = v
        col.addView(card(head("🎮 PROBAR MI CONTROL"), text(if (pads.isEmpty()) "No veo ningún control. Conéctalo por Bluetooth (modo Android/X-input) o con cable OTG y vuelve a entrar." else "Conectado: ${pads.joinToString(", ")}", 13.5f, if (pads.isEmpty()) ORANGE else GREEN),
            v.apply { layoutParams = lp(-1, px(230f)).apply { topMargin = px(8f) } }, small("Presiona botones y mueve los joysticks: se iluminan aquí. Si algo no se ilumina, tu control no lo envía y no se podrá mapear.")))
        content.addView(scroll(col))
    }
    override fun dispatchKeyEvent(e: android.view.KeyEvent): Boolean {
        if (tab == 4 && sub == 12 && Pad.isPad(e) && e.keyCode != android.view.KeyEvent.KEYCODE_BACK) { padTest?.key(e); return true }
        if (tab == 4 && sub == 18 && (e.keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP || e.keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (e.action == android.view.KeyEvent.ACTION_DOWN) { keysSeen.add(e.keyCode); keysT?.text = keysText() }; return true }
        return super.dispatchKeyEvent(e)
    }
    override fun dispatchGenericMotionEvent(e: android.view.MotionEvent): Boolean {
        if (tab == 4 && sub == 12 && (e.source and android.view.InputDevice.SOURCE_JOYSTICK) == android.view.InputDevice.SOURCE_JOYSTICK) { padTest?.motion(e); return true }
        return super.dispatchGenericMotionEvent(e)
    }

    // ================================================================ LIMPIADOR
    private fun cleanerTab() {
        val col = column(); backToMore(col)
        val cc = card(head("🗑️ LIMPIADOR DE ARCHIVOS BASURA"), text("Busca APKs que ya no necesitas, miniaturas, temporales, carpetas vacías, descargas viejas y fotos duplicadas.", 13f, SUB))
        col.addView(cc)
        if (!Junk.hasAccess(this)) {
            cc.addView(button("Dar permiso de archivos", ORANGE, Color.BLACK, true) {
                if (Build.VERSION.SDK_INT >= 30) runCatching { startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) }.onFailure { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                else requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 11)
            }.apply { layoutParams = lp().apply { topMargin = px(8f) } })
            cc.addView(small("Android pide \"Acceso a todos los archivos\" para poder encontrar y borrar basura. Nada se borra sin que tú lo confirmes."))
            content.addView(scroll(col)); return
        }
        val st = text("", 13.5f, BLUE)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lateinit var go: TextView
        go = button("🔍 ANALIZAR", GREEN) {
            go.isEnabled = false; go.alpha = 0.5f; list.removeAllViews(); st.text = "Analizando…"
            thread {
                val cats = Junk.scan(this) { d -> h.post { st.text = "Analizando… $d" } }
                h.post {
                    if (tab != 4 || sub != 13) return@post
                    go.isEnabled = true; go.alpha = 1f; go.text = "🔍 ANALIZAR DE NUEVO"
                    if (cats.isEmpty()) { st.text = "✨ ¡Tu cel está limpio! No encontré basura."; return@post }
                    st.text = "Encontré ${StorageInfo.gb(cats.sumOf { it.size })} que puedes borrar"
                    val checks = HashMap<Junk.Cat, CheckBox>()
                    cats.forEach { c ->
                        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(6f), 0, px(6f)) }
                        val cb = CheckBox(this).apply { isChecked = !c.name.startsWith("Fotos") && !c.name.startsWith("Descargas"); buttonTintList = android.content.res.ColorStateList.valueOf(BLUE) }
                        checks[c] = cb; r.addView(cb)
                        r.addView(text(c.icon, 22f), lp(px(36f), -2))
                        r.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
                            addView(text(c.name, 14.5f, FG, true)); addView(text("${c.files.size} · ${c.desc}", 11.5f, SUB)) }, lp(0, -2, 1f))
                        r.addView(text(StorageInfo.gb(c.size), 14f, PINK, true))
                        r.setOnClickListener { AlertDialog.Builder(this).setTitle(c.name).setMessage(c.files.take(40).joinToString("\n") { it.absolutePath.removePrefix("/storage/emulated/0/") } + if (c.files.size > 40) "\n… y ${c.files.size - 40} más" else "").setPositiveButton("OK", null).show() }
                        list.addView(r)
                    }
                    list.addView(small("Toca una categoría para ver qué archivos son. Fotos duplicadas y descargas pesadas vienen sin marcar: revísalas antes."))
                    list.addView(button("🗑️ BORRAR LO MARCADO", RED, FG) {
                        val sel = cats.filter { checks[it]?.isChecked == true }
                        if (sel.isEmpty()) return@button
                        AlertDialog.Builder(this).setTitle("¿Borrar ${StorageInfo.gb(sel.sumOf { it.size })}?").setMessage("Se borrarán ${sel.sumOf { it.files.size }} archivos. No se pueden recuperar.")
                            .setPositiveButton("Borrar") { _, _ -> thread { val fr = Junk.delete(sel); Logros.add(this, "junk", fr / 1_000_000); h.post { toast("✔ Liberaste ${StorageInfo.gb(fr)}"); show(4) } } }
                            .setNegativeButton("Cancelar", null).show()
                    }.apply { layoutParams = lp().apply { topMargin = px(10f) } })
                }
            }
        }
        cc.addView(st.apply { setPadding(0, px(8f), 0, 0) }); cc.addView(list); cc.addView(go.apply { layoutParams = lp().apply { topMargin = px(10f) } })
        cc.addView(small("La caché de otras apps solo la puede borrar el sistema: Ajustes → Almacenamiento → Limpiar."))
        content.addView(scroll(col))
    }

    // ================================================================ WI-FI
    private var band5 = false
    private fun wifiTab() {
        val col = column(); backToMore(col)
        val wc = card(head("📡 ANALIZADOR DE WI-FI"), text("Ve las redes a tu alrededor, en qué canal están y cuál canal le conviene a tu módem para que tu Wi-Fi vaya más rápido.", 13f, SUB))
        col.addView(wc)
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            wc.addView(button("Dar permiso de ubicación", ORANGE, Color.BLACK, true) { requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION), 10) }.apply { layoutParams = lp().apply { topMargin = px(8f) } })
            wc.addView(small("Android pide ubicación para ver redes Wi-Fi. No se guarda ni se envía a ningún lado.")); content.addView(scroll(col)); return
        }
        val lm = getSystemService(LOCATION_SERVICE) as android.location.LocationManager
        if (Build.VERSION.SDK_INT >= 28 && !lm.isLocationEnabled) wc.addView(button("Prende la ubicación (GPS) para escanear", ORANGE, Color.BLACK, true) { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }.apply { layoutParams = lp().apply { topMargin = px(8f) } })
        val (gen, band, link) = runCatching { SysInfo.wifiGen(this) }.getOrNull() ?: Triple("", "", 0)
        if (gen.isNotEmpty()) wc.addView(text("Tu conexión: $gen · $band · $link Mbps", 14f, GREEN, true).apply { setPadding(0, px(8f), 0, 0) })
        val chart = WifiChart(this).apply { band5 = this@MainActivity.band5 }
        wc.addView(chipRow(listOf("2.4 GHz", "5 GHz"), if (band5) 1 else 0) { band5 = it == 1; show(4) })
        wc.addView(chart, lp(-1, px(190f)).apply { topMargin = px(6f) })
        val rec = text("Escaneando…", 14f, BLUE, true).apply { setPadding(0, px(8f), 0, 0) }
        wc.addView(rec)
        val list = card(head("Redes cercanas"))
        col.addView(list)
        content.addView(scroll(col))
        thread {
            val nets = runCatching { WifiScan.scan(this) }.getOrDefault(emptyList())
            Thread.sleep(1500)
            val nets2 = runCatching { WifiScan.scan(this) }.getOrDefault(nets).ifEmpty { nets }
            h.post {
                if (tab != 4 || sub != 14) return@post
                chart.nets = nets2; chart.invalidate()
                val mine = nets2.firstOrNull { it.mine }
                val b24 = WifiScan.best24(nets2); val b5 = WifiScan.best5(nets2)
                rec.text = (if (mine != null) "Tu red está en el canal ${mine.ch} (${if (mine.freq < 3000) "2.4" else "5"} GHz).\n" else "") +
                    "Mejores canales ahora → 2.4 GHz: $b24 · 5 GHz: $b5" + (if (mine != null && mine.freq < 3000 && mine.ch != b24) "\n💡 Cambia tu módem al canal $b24 (desde 192.168.1.1 o la app de tu compañía)." else "") +
                    (if (mine != null && mine.freq < 3000 && nets2.any { it.ssid == mine.ssid && it.freq > 5000 }) "\n💡 Tu módem también tiene 5 GHz: conéctate a esa, es mucho más rápida." else "")
                if (nets2.isEmpty()) list.addView(text("No se encontraron redes (¿ubicación apagada?).", 13f, SUB))
                nets2.take(30).forEach { n ->
                    val bars = when { n.dbm > -55 -> "▂▄▆█"; n.dbm > -67 -> "▂▄▆_"; n.dbm > -78 -> "▂▄__"; else -> "▂___" }
                    val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(5f), 0, px(5f)) }
                    r.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
                        addView(text((if (n.mine) "⭐ " else "") + n.ssid, 14f, if (n.mine) GREEN else FG, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                        addView(text("Canal ${n.ch} · ${if (n.freq < 3000) "2.4" else if (n.freq < 5900) "5" else "6"} GHz · ${n.width} MHz ${n.std}", 11.5f, SUB)) }, lp(0, -2, 1f))
                    r.addView(text("$bars\n${n.dbm} dBm", 12f, if (n.dbm > -67) GREEN else if (n.dbm > -78) ORANGE else RED, true).apply { gravity = Gravity.END })
                    list.addView(r)
                }
            }
        }
    }

    // ================================================================ DATOS MÓVILES
    private fun dataTab() {
        val col = column(); backToMore(col)
        val dc = card(head("📶 USO DE DATOS"))
        col.addView(dc)
        if (!Sys.hasUsage(this)) { dc.addView(text("Activa \"Acceso al uso\" en Ajustes para ver tus datos.", 13.5f, ORANGE)); content.addView(scroll(col)); return }
        val tot = text("Calculando…", 14f); dc.addView(tot)
        val ac = card(head("Alerta de límite"))
        ac.addView(switchRow("Avisarme si paso mi límite del mes", Auto.b(this, "datalimit"), PINK) { Auto.set(this, "datalimit", it) })
        val gbs = listOf(1, 2, 3, 5, 10, 20, 50)
        ac.addView(chipRow(gbs.map { "$it GB" }, gbs.indexOf(Auto.i(this, "datagb", 5)).coerceAtLeast(0), PINK) { Auto.set(this, "datagb", gbs[it]); show(4) })
        col.addView(ac)
        val list = card(head("Apps que más datos móviles usan (este mes)"))
        col.addView(list)
        content.addView(scroll(col))
        thread {
            val mDay = DataUse.total(this, DataUse.MOBILE, DataUse.dayStart()); val mMonth = DataUse.total(this, DataUse.MOBILE, DataUse.monthStart())
            val wMonth = DataUse.total(this, DataUse.WIFI, DataUse.monthStart())
            val per = DataUse.perUid(this, DataUse.MOBILE, DataUse.monthStart()).toList().sortedByDescending { it.second }.filter { it.second > 100_000 }
            val names = per.take(25).map { DataUse.names(this, it.first) }
            h.post {
                if (tab != 4 || sub != 15) return@post
                val lim = Auto.i(this, "datagb", 5) * 1_000_000_000L
                tot.text = "📱 Móviles hoy: ${StorageInfo.gb(mDay)}\n📱 Móviles este mes: ${StorageInfo.gb(mMonth)}" + (if (Auto.b(this, "datalimit")) "  (${mMonth * 100 / lim}% de tu límite)" else "") + "\n📡 Wi-Fi este mes: ${StorageInfo.gb(wMonth)}"
                tot.setLineSpacing(0f, 1.3f)
                if (per.isEmpty()) list.addView(text("Sin datos móviles este mes (o tu cel no los reporta).", 13f, SUB))
                val mx = per.firstOrNull()?.second ?: 1L
                per.take(25).forEachIndexed { i, (_, bytes) ->
                    val (nm, pk) = names[i]
                    val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(5f), 0, px(5f)) }
                    r.addView(ImageView(this).apply { setImageDrawable(if (pk != null) icon(pk) else packageManager.defaultActivityIcon) }, LinearLayout.LayoutParams(px(32f), px(32f)))
                    val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(10f), 0, px(8f), 0) }
                    mid.addView(text(nm, 14f, FG, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                    val track = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; background = round(TRACK, 4f) }
                    track.addView(View(this).apply { background = grad(BLUE, PINK, 4f) }, lp(0, px(5f), bytes.toFloat())); track.addView(View(this), lp(0, px(5f), (mx - bytes).toFloat().coerceAtLeast(0.001f)))
                    mid.addView(track, lp(-1, px(5f)).apply { topMargin = px(4f) })
                    r.addView(mid, lp(0, -2, 1f)); r.addView(text(StorageInfo.gb(bytes), 13f, BLUE, true))
                    if (pk != null) r.setOnClickListener { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pk"))) }
                    list.addView(r)
                }
            }
        }
    }

    // ================================================================ AUTOMÁTICO
    private fun extremeSaver() {
        thread {
            val r = Boost.apply(this, null)
            h.post {
                if (Boost.canBrightness(this)) runCatching { Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0); Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 35) }
                if (Tune.canWriteSecure(this)) runCatching { Tune.setAnim(this, 0f) }
                if (HapticService.running) HapticService.stop(this)
                AudioBoost.setGain(this, 0)
                toast("🔋 Ahorro extremo: ${r.apps} apps cerradas, brillo bajo. Activa también el Ahorro de energía.")
                runCatching { startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
            }
        }
    }
    private fun autoTab() {
        val col = column(); backToMore(col)
        val oc = card(head("🤖 OPTIMIZACIÓN AUTOMÁTICA"))
        oc.addView(switchRow("Al apagar la pantalla, cerrar apps de fondo", Auto.b(this, "screenoff"), GREEN) { Auto.set(this, "screenoff", it) })
        oc.addView(switchRow("Optimizar cada noche (3:00 am)", Auto.b(this, "nightly"), GREEN) { Auto.set(this, "nightly", it); Auto.scheduleNightly(this) })
        val last = Auto.p(this).getLong("lastAuto", 0)
        if (last > 0) oc.addView(small("Última optimización automática: hace ${dur(System.currentTimeMillis() - last)} · liberó ${Auto.p(this).getLong("lastAutoMb", 0)} MB"))
        col.addView(oc)
        val sc = card(head("🔋 AHORRO EXTREMO"), text("Con un toque: cierra apps de fondo, baja el brillo, apaga animaciones, vibración y amplificador, y te lleva a activar el ahorro de energía.", 13f, SUB),
            button("🔋 ACTIVAR AHORRO EXTREMO", ORANGE, Color.BLACK) { extremeSaver() }.apply { layoutParams = lp().apply { topMargin = px(10f) } })
        col.addView(sc)
        val wc = card(head("🧩 WIDGET"), text("Pon Procesos en tu pantalla de inicio: RAM, batería, temperatura y botón de OPTIMIZAR.", 13f, SUB))
        wc.addView(button("➕ Agregar widget", BLUE, Color.BLACK, true) {
            val am = android.appwidget.AppWidgetManager.getInstance(this)
            if (Build.VERSION.SDK_INT >= 26 && am.isRequestPinAppWidgetSupported) am.requestPinAppWidget(android.content.ComponentName(this, ProcWidget::class.java), null, null)
            else toast("Mantén presionada la pantalla de inicio → Widgets → Procesos")
        }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(8f) } })
        wc.addView(small("Si no aparece el aviso: mantén presionada la pantalla de inicio → Widgets → Procesos."))
        col.addView(wc)
        col.addView(card(head("🔔 ALERTAS"), text("La alerta de carga está en Prueba de batería, el modo noche en Pantalla, y la de datos en Uso de datos. Las de calor y descanso están en Juegos.", 13f, SUB)))
        content.addView(scroll(col))
    }

    // ================================================================ HISTORIAL DE PRUEBAS
    private fun benchHistTab() {
        val col = column(); backToMore(col)
        val all = BenchHistory.list(this)
        val names = mapOf("cpu" to "🧠 CPU (todos los núcleos)", "gpu" to "🎮 GPU", "stress" to "🔥 Estabilidad en estrés (%)", "bat" to "🔋 Duración estimada (h ×10)")
        if (all.isEmpty()) col.addView(card(head("📈 HISTORIAL DE PRUEBAS"), text("Todavía no hay resultados. Haz las pruebas de CPU, GPU, estrés o batería y aquí verás cómo cambian con el tiempo (por ejemplo, antes y después del Boost).", 13.5f, SUB)))
        val df = SimpleDateFormat("d MMM HH:mm", Locale("es"))
        names.forEach { (k, nm) ->
            val l = all.filter { it.type == k }; if (l.isEmpty()) return@forEach
            val mx = l.maxOf { it.value }.toFloat().coerceAtLeast(1f)
            val ch = Chart(this, if (k == "gpu") PINK else if (k == "bat") GREEN else BLUE).apply { set(l.takeLast(30).map { it.value / (mx * 1.1f) }, "mejor: ${l.maxOf { it.value }}") }
            val c = card(head(nm), ch.apply { layoutParams = lp(-1, px(110f)).apply { setMargins(0, px(6f), 0, px(6f)) } })
            l.takeLast(6).reversed().forEach { e -> c.addView(text("${df.format(Date(e.date))}   →   ${e.value}${if (e.extra.isNotEmpty()) "  (1 núcleo: ${e.extra})" else ""}", 13f)) }
            col.addView(c)
        }
        content.addView(scroll(col))
    }

    // ================================================================ HARDWARE
    private val keysSeen = HashSet<Int>()
    private var keysT: TextView? = null
    private fun keysText() = "Subir volumen: ${if (android.view.KeyEvent.KEYCODE_VOLUME_UP in keysSeen) "✅" else "⬜"}    Bajar volumen: ${if (android.view.KeyEvent.KEYCODE_VOLUME_DOWN in keysSeen) "✅" else "⬜"}"
    private var sensorL: android.hardware.SensorEventListener? = null
    private var torch = false
    private fun hardwareTab() {
        val col = column(); backToMore(col)
        Logros.add(this, "hw", 1)
        // bocina
        fun tone(hz: Double, ms: Int, left: Float, right: Float) = thread {
            val rate = 44100; val n = rate * ms / 1000; val buf = ShortArray(n * 2)
            for (i in 0 until n) { val env = minOf(1.0, i / 2000.0, (n - i) / 2000.0); val s = (Math.sin(2 * Math.PI * hz * i / rate) * 12000 * env).toInt()
                buf[2 * i] = (s * left).toInt().toShort(); buf[2 * i + 1] = (s * right).toInt().toShort() }
            val at = android.media.AudioTrack.Builder().setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).build())
                .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(rate).setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(buf.size * 2).setTransferMode(android.media.AudioTrack.MODE_STATIC).build()
            at.write(buf, 0, buf.size); at.play(); Thread.sleep(ms + 100L); at.release()
        }
        val spk = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(6f), 0, 0) }
        listOf("◀ Izq" to (1f to 0f), "Ambos" to (1f to 1f), "Der ▶" to (0f to 1f)).forEach { (l, lr) -> spk.addView(button(l, CARD2, FG, true) { tone(880.0, 700, lr.first, lr.second) }, lp(0, -2, 1f).apply { setMargins(px(3f), 0, px(3f), 0) }) }
        val sw = button("🎵 Barrido de graves a agudos", BLUE, Color.BLACK, true) { thread { listOf(60.0, 120.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 12000.0).forEach { tone(it, 350, 1f, 1f).join() } } }
        col.addView(card(head("🔊 BOCINAS"), text("Escucha si suenan las dos bocinas y si hay ruido o distorsión. En audífonos, revisa izquierda y derecha.", 13f, SUB), spk, sw.apply { layoutParams = lp().apply { topMargin = px(8f) } }))
        // micrófono
        val micBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progressTintList = android.content.res.ColorStateList.valueOf(GREEN) }
        val micT = text("Toca y habla o sopla al micrófono", 13f, SUB)
        val micB = button("🎤 Probar micrófono (5 s)", GREEN) {
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) { requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 12); return@button }
            thread {
                @Suppress("MissingPermission") val rec = runCatching { android.media.AudioRecord(android.media.MediaRecorder.AudioSource.MIC, 44100, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, 8192) }.getOrNull()
                if (rec == null || rec.state != android.media.AudioRecord.STATE_INITIALIZED) { h.post { micT.text = "No se pudo abrir el micrófono" }; return@thread }
                val b = ShortArray(2048); var peak = 0; rec.startRecording(); val end = System.currentTimeMillis() + 5000
                while (System.currentTimeMillis() < end) { val n = rec.read(b, 0, b.size); var m = 0; for (i in 0 until n) m = maxOf(m, kotlin.math.abs(b[i].toInt())); peak = maxOf(peak, m)
                    val db = if (m > 0) (20 * Math.log10(m / 32768.0) + 90).toInt() else 0; h.post { micBar.progress = (m * 100 / 32768); micT.text = "Nivel: ~$db dB" } }
                rec.stop(); rec.release()
                h.post { micT.text = if (peak > 3000) "✅ El micrófono funciona bien" else if (peak > 300) "⚠️ Se escucha muy bajito: revisa que no esté tapado" else "❌ No captó sonido"; micBar.progress = 0 }
            }
        }
        col.addView(card(head("🎤 MICRÓFONO"), micT, micBar.apply { layoutParams = lp().apply { setMargins(0, px(6f), 0, px(6f)) } }, micB))
        // vibración
        val vb = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(6f), 0, 0) }
        val v = HapticService.vibrator(this)
        listOf("Corta" to { HapticService.pulse(v, 40, 1f) }, "Larga" to { HapticService.pulse(v, 700, 1f) },
            "Latido" to { thread { repeat(3) { HapticService.pulse(v, 60, 1f); Thread.sleep(160); HapticService.pulse(v, 60, 0.6f); Thread.sleep(600) } } },
            "Suave→Fuerte" to { thread { for (i in 1..8) { HapticService.pulse(v, 90, i / 8f); Thread.sleep(160) } } })
            .forEach { (l, run) -> vb.addView(button(l, CARD2, FG, true) { run() }, lp(0, -2, 1f).apply { setMargins(px(2f), 0, px(2f), 0) }) }
        col.addView(card(head("📳 VIBRACIÓN"), text(if (v.hasAmplitudeControl()) "Tu motor de vibración permite controlar la fuerza ✅" else "Tu motor solo vibra a una fuerza", 13f, SUB), vb))
        // linterna
        col.addView(card(head("🔦 LINTERNA Y BOTONES"), button(if (torch) "Apagar linterna" else "Prender linterna", if (torch) ORANGE else CARD2, if (torch) Color.BLACK else FG, true) {
            val cm = getSystemService(CAMERA_SERVICE) as android.hardware.camera2.CameraManager
            runCatching { val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }; torch = !torch; cm.setTorchMode(id, torch) }.onFailure { toast("No se encontró linterna") }
            show(4) }.apply { layoutParams = lp(-2, -2) },
            text("Presiona los botones de volumen:", 13f, SUB).apply { setPadding(0, px(10f), 0, 0) }, text(keysText(), 14f, FG, true).also { keysT = it }))
        // sensores
        val sm = getSystemService(SENSOR_SERVICE) as android.hardware.SensorManager
        val types = listOf(android.hardware.Sensor.TYPE_ACCELEROMETER to "Acelerómetro", android.hardware.Sensor.TYPE_GYROSCOPE to "Giroscopio", android.hardware.Sensor.TYPE_MAGNETIC_FIELD to "Brújula (magnético)",
            android.hardware.Sensor.TYPE_LIGHT to "Luz", android.hardware.Sensor.TYPE_PROXIMITY to "Proximidad", android.hardware.Sensor.TYPE_PRESSURE to "Barómetro", android.hardware.Sensor.TYPE_STEP_COUNTER to "Pasos")
        val sc = card(head("🧭 SENSORES EN VIVO"), small("Mueve el cel, tapa la parte de arriba o apunta a una luz para ver que cambien."))
        val rows = HashMap<Int, TextView>()
        types.forEach { (t, nm) -> val s = sm.getDefaultSensor(t); val tv = text("$nm: ${if (s == null) "❌ no tiene" else "…"}", 13.5f, if (s == null) SUB else FG); rows[t] = tv; sc.addView(tv.apply { setPadding(0, px(4f), 0, 0) }) }
        col.addView(sc)
        sensorL?.let { sm.unregisterListener(it) }
        val l = object : android.hardware.SensorEventListener {
            var at = 0L
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                val now = System.currentTimeMillis(); if (now - at < 120) return; at = now
                if (tab != 4 || sub != 18) { sm.unregisterListener(this); return }
                val nm = types.firstOrNull { it.first == e.sensor.type }?.second ?: return
                val vtxt = when (e.sensor.type) { android.hardware.Sensor.TYPE_LIGHT -> "${e.values[0].toInt()} lux"; android.hardware.Sensor.TYPE_PROXIMITY -> if (e.values[0] < e.sensor.maximumRange) "cerca ✋" else "lejos"
                    android.hardware.Sensor.TYPE_PRESSURE -> "${e.values[0].toInt()} hPa"; android.hardware.Sensor.TYPE_STEP_COUNTER -> "${e.values[0].toInt()} pasos"
                    else -> e.values.take(3).joinToString("  ") { "%.1f".format(it) } }
                rows[e.sensor.type]?.text = "$nm: $vtxt"
            }
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
        }
        sensorL = l
        types.forEach { (t, _) -> sm.getDefaultSensor(t)?.let { sm.registerListener(l, it, android.hardware.SensorManager.SENSOR_DELAY_UI) } }
        col.addView(card(head("👆 PANTALLA TÁCTIL"), small("La prueba táctil y de píxeles está en Más → Pantalla → Prueba de pantalla.")))
        content.addView(scroll(col))
    }

    // ================================================================ LOGROS
    private fun logrosTab() {
        val col = column(); backToMore(col)
        val got = Logros.all.count { Logros.unlocked(this, it) }
        col.addView(card(head("🏆 LOGROS  $got / ${Logros.all.size}"), text("RAM liberada en total: ${Logros.get(this, "mb")} MB · Optimizaciones: ${Logros.get(this, "opt")} · Boosts: ${Logros.get(this, "boost")}" +
            "\nTiempo jugado: ${dur(getSharedPreferences("procesos", MODE_PRIVATE).getLong("played", 0))}", 13f, SUB)))
        Logros.all.chunked(2).forEach { pair ->
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(px(10f), 0, px(10f), 0) }
            pair.forEach { lg ->
                val ok = Logros.unlocked(this, lg); val prog = (Logros.get(this, lg.key).toFloat() / lg.goal).coerceAtMost(1f)
                r.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = round(if (ok) 0x3322D3FF else CARD, 20f, if (ok) 0xAAFFD23D.toInt() else EDGE); setPadding(px(8f), px(12f), px(8f), px(12f))
                    addView(text(if (ok) lg.icon else "🔒", 30f).apply { gravity = Gravity.CENTER; alpha = if (ok) 1f else 0.6f })
                    addView(text(lg.name, 13.5f, if (ok) 0xFFFFD23D.toInt() else FG, true).apply { gravity = Gravity.CENTER; typeface = title })
                    addView(text(lg.desc, 11f, SUB).apply { gravity = Gravity.CENTER })
                    if (!ok) addView(ProgressBar(this@MainActivity, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = (prog * 100).toInt(); progressTintList = android.content.res.ColorStateList.valueOf(BLUE) }, lp(-1, px(6f)).apply { topMargin = px(6f) })
                }, lp(0, -2, 1f).apply { setMargins(px(4f), px(4f), px(4f), px(4f)) })
            }
            if (pair.size == 1) r.addView(View(this), lp(0, 1, 1f))
            col.addView(r)
        }
        content.addView(scroll(col))
    }

    // ================================================================ TEMAS
    private fun themeTab() {
        val col = column(); backToMore(col)
        val sp = getSharedPreferences("procesos", MODE_PRIVATE)
        val mode = sp.getString("skin", "auto") ?: "auto"
        val cons = Skin.console(this)
        col.addView(card(head("🎨 ESTILO DE PROCESOS"), text(if (cons != null) "En automático, Procesos se viste igual que la consola que tienes en ConsLauncher. También puedes fijar uno." else "Elige cómo se ve la app.", 13f, SUB)))
        fun row(name: String, sw: List<Int>, sel: Boolean, pick: () -> Unit) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = round(CARD, 22f, if (sel) BLUE else EDGE); setPadding(px(16f), px(12f), px(16f), px(12f))
                setOnClickListener { pick(); recreate() } }
            sw.forEach { c -> r.addView(View(this).apply { background = round(c, 14f, TRACK) }, lp(px(24f), px(24f)).apply { marginEnd = px(5f) }) }
            r.addView(text(name, 15f, FG, true).apply { typeface = title; setPadding(px(8f), 0, 0, 0) }, lp(0, -2, 1f))
            if (sel) r.addView(text("✔", 20f, BLUE, true))
            col.addView(r, lp().apply { setMargins(px(14f), px(4f), px(14f), px(4f)) })
        }
        val auto = cons?.let { Skin.ALL[it] }
        row("Automático" + (auto?.let { " (${it.name})" } ?: ""), auto?.let { listOf(it.bg1, it.accent, it.accent2) } ?: listOf(0xFF070B18.toInt(), 0xFF22D3FF.toInt(), 0xFFFF3DCB.toInt()), mode == "auto") { sp.edit().putString("skin", "auto").apply() }
        col.addView(head("  NEÓN", 13f, SUB).apply { setPadding(px(18f), px(10f), 0, px(2f)) })
        THEMES.forEachIndexed { i, t -> row(t.name, listOf(t.c1, t.c2, t.c3), mode == "neon" && sp.getInt("tema", 0) == i) { sp.edit().putString("skin", "neon").putInt("tema", i).apply() } }
        col.addView(head("  CONSOLAS", 13f, SUB).apply { setPadding(px(18f), px(10f), 0, px(2f)) })
        Skin.ALL.values.forEach { k -> row(k.name, listOf(k.bg1, k.accent, k.accent2), mode == k.id) { sp.edit().putString("skin", k.id).apply() } }
        content.addView(scroll(col))
    }

    private fun backToMore(col: LinearLayout) = col.addView(button("‹  Más", CARD2, FG, true) { sub = 0; show(4) }.apply { layoutParams = lp(-2, -2).apply { setMargins(px(14f), px(2f), 0, px(4f)) } })


    // ================================================================ SISTEMA
    private lateinit var cpuChart: Chart
    private lateinit var gpuChart: Chart
    private lateinit var batChart: Chart
    private lateinit var cpuNow: TextView
    private lateinit var gpuNow: TextView
    private lateinit var batNow: TextView
    private lateinit var memNow: TextView
    private lateinit var tempBox: LinearLayout
    private lateinit var tempState: TextView
    private val cpuHist = ArrayDeque<Float>(); private val gpuHist = ArrayDeque<Float>(); private val batHist = ArrayDeque<Float>()

    private fun kv(k: String, v: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; setPadding(0, px(4f), 0, px(4f))
        addView(text(k, 14f, SUB), lp(0, -2, 0.9f))
        addView(text(v, 14f, FG).apply { gravity = Gravity.END }, lp(0, -2, 1.3f))
    }
    private fun section(title: String, rows: List<Pair<String, String>>) = card(text(title, 17f, bold = true)).apply { rows.forEach { (k, v) -> addView(kv(k, v)) } }

    private fun systemTab() {
        val col = column()
        // encabezado
        col.addView(card(head("${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}", 19f, bold = true),
            text("${SysInfo.socName()} · Android ${Build.VERSION.RELEASE}", 14f, SUB)))
        // CPU en vivo
        cpuChart = Chart(this, GREEN); cpuNow = text("", 14f, SUB)
        col.addView(card(head("CPU en vivo", 17f, bold = true), cpuNow, cpuChart.apply { layoutParams = lp(-1, px(110f)).apply { topMargin = px(8f) } },
            text("Carga estimada por la velocidad de los núcleos (Android no deja ver el % exacto sin root).", 12f, SUB).apply { setPadding(0, px(6f), 0, 0) }))
        // GPU en vivo
        gpuChart = Chart(this, BLUE); gpuNow = text("Leyendo GPU…", 14f, SUB)
        col.addView(card(head("GPU", 17f, bold = true), gpuNow, gpuChart.apply { layoutParams = lp(-1, px(90f)).apply { topMargin = px(8f) } }))
        // memoria
        memNow = text("", 14f, SUB)
        col.addView(card(head("Memoria", 17f, bold = true), memNow))
        // batería en vivo
        batChart = Chart(this, ORANGE, signed = true); batNow = text("", 14f, SUB)
        col.addView(card(head("Batería en vivo", 17f, bold = true), batNow, batChart.apply { layoutParams = lp(-1, px(90f)).apply { topMargin = px(8f) } }).apply {
            SysInfo.batteryStatic(this@MainActivity).forEach { (k, v) -> addView(kv(k, v)) } })
        // temperaturas
        tempState = text("", 14f, SUB); tempBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(card(head("Temperaturas", 17f, bold = true), tempState, tempBox))
        // datos fijos
        col.addView(section("Procesador", listOf("Chip" to SysInfo.socName(), "Fabricante" to SysInfo.socVendor(), "Núcleos" to "${Runtime.getRuntime().availableProcessors()}",
            "Grupos" to SysInfo.clusters().joinToString(" + "), "Mínima" to "${SysInfo.minFreq()} MHz", "Gobernador" to SysInfo.governor(), "Arquitectura" to (Build.SUPPORTED_ABIS.firstOrNull() ?: "—"))))
        val gpuCard = section("Gráficos", emptyList())
        col.addView(gpuCard)
        thread {
            SysInfo.loadGpu(); val g = SysInfo.gpu
            val vk = SysInfo.vulkan(this)
            h.post { g?.let { listOf("GPU" to it.renderer, "Fabricante" to it.vendor, "OpenGL ES" to it.gl.removePrefix("OpenGL ES "), "Extensiones" to "${it.exts}", "Vulkan" to vk).forEach { (k, v) -> gpuCard.addView(kv(k, v)) } } }
        }
        col.addView(section("Pantalla", SysInfo.display(this)))
        col.addView(section("Red", SysInfo.network(this)).apply { addView(button("🌐 Prueba de velocidad", BLUE, Color.BLACK, true) { startActivity(Intent(this@MainActivity, SpeedActivity::class.java)) }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(8f) } }) })
        col.addView(section("Dispositivo", SysInfo.device()))
        val cams = SysInfo.cameras(this)
        if (cams.isNotEmpty()) col.addView(section("Cámaras", cams))
        col.addView(perfCard())
        val sens = SysInfo.sensors(this)
        val sensCard = card(head("Sensores (${sens.size})", 17f, bold = true), text("Toca para ver la lista", 13f, SUB))
        sensCard.setOnClickListener { AlertDialog.Builder(this).setTitle("Sensores (${sens.size})").setItems(sens.toTypedArray(), null).setPositiveButton("Cerrar", null).show() }
        col.addView(sensCard)
        content.addView(scroll(col))
        sysTick()
    }

    /** Rendimiento: perfiles y límites con root; atajos y animaciones sin root. */
    private fun perfCard(): View {
        val box = card(head("⚡ Rendimiento", 17f, bold = true))
        if (Root.available) {
            box.addView(text("Root detectado: puedes limitar o subir al máximo la CPU y la GPU. Los cambios se quitan al reiniciar.", 13f, SUB))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(8f), 0, px(4f)) }
            listOf(Triple("🔋 Ahorro", GREEN, 0), Triple("⚖️ Normal", BLUE, 1), Triple("🚀 Rendimiento", RED, 2)).forEach { (l, c, k) ->
                row.addView(button(l, c, if (c == RED) FG else Color.BLACK, true) {
                    if (k == 2) AlertDialog.Builder(this).setTitle("Modo rendimiento").setMessage("La CPU y la GPU se quedarán a su velocidad máxima. El cel se calentará más y gastará más batería. ¿Seguir?")
                        .setPositiveButton("Sí") { _, _ -> applyProfile(k) }.setNegativeButton("No", null).show()
                    else applyProfile(k)
                }, lp(0, -2, 1f).apply { marginEnd = px(6f) })
            }
            box.addView(row)
            box.addView(button("Ajustar velocidad máxima por núcleos…", CARD2, FG, true) { tuneDialog() }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(6f) } })
        } else {
            box.addView(text("Sin root, Android no deja cambiar la velocidad de la CPU ni de la GPU (ninguna app puede). Esto es lo que sí se puede:", 13f, SUB))
            fun opt(t: String, d: String, run: () -> Unit) = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; background = round(CARD2, 14f); setPadding(px(12f), px(10f), px(12f), px(10f))
                layoutParams = lp().apply { topMargin = px(8f) }; setOnClickListener { run() }
                addView(text(t, 15f, bold = true)); addView(text(d, 12.5f, SUB))
            }
            box.addView(opt("Limitar procesos en segundo plano", "Opciones de desarrollador → \"Límite de procesos en segundo plano\" (por ejemplo, 2 o 3 procesos).") { openDev() })
            box.addView(opt("Modo de rendimiento (Huawei)", "Ajustes → Batería → \"Modo de rendimiento\": el cel usa más velocidad para juegos.") { runCatching { startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }.onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) } })
            box.addView(opt("Restringir apps que gastan batería", "Optimización de batería: evita que apps corran en segundo plano.") { runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } })
            // animaciones
            val cur = Tune.animScale(this)
            box.addView(text("Velocidad de animaciones: ${if (cur == 0f) "apagadas" else "${cur}x"}", 15f, bold = true).apply { setPadding(0, px(12f), 0, px(2f)) })
            if (Tune.canWriteSecure(this)) {
                val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(4f), 0, 0) }
                listOf("Apagadas" to 0f, "0.5x rápido" to 0.5f, "1x normal" to 1f).forEach { (l, v) ->
                    r.addView(button(l, if (cur == v) GREEN else CARD2, if (cur == v) Color.BLACK else FG, true) {
                        toast(if (Tune.setAnim(this, v)) "Animaciones: $l" else "No se pudo cambiar"); show(3) }, lp(0, -2, 1f).apply { marginEnd = px(6f) })
                }
                box.addView(r)
            } else {
                box.addView(text("Para que la app pueda cambiarlas, conecta el cel a una PC con depuración USB y escribe una sola vez:", 12.5f, SUB))
                box.addView(text(Tune.ADB, 12.5f, GREEN).apply { typeface = Typeface.MONOSPACE; background = round(0xFF0A0F18.toInt(), 10f); setPadding(px(10f), px(8f), px(10f), px(8f))
                    layoutParams = lp().apply { topMargin = px(6f) }
                    setOnClickListener { (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("adb", Tune.ADB)); toast("Comando copiado") } })
                box.addView(text("O cámbialas a mano en Opciones de desarrollador (\"Escala de animación\").", 12.5f, SUB).apply { setPadding(0, px(6f), 0, 0) })
            }
        }
        return box
    }

    private fun applyProfile(k: Int) {
        thread { val ok = Tune.profile(k); h.post { toast(if (ok) listOf("Modo ahorro activado", "Velocidad normal de fábrica", "Modo rendimiento activado")[k] else "No se pudo cambiar (tu kernel no lo permite)"); show(3) } }
    }

    private fun tuneDialog() {
        thread {
            val ps = Tune.policies(); val gf = Tune.gpuFreqs(); val gm = Tune.gpuMax()
            h.post {
                if (ps.isEmpty()) { toast("Tu kernel no deja cambiar las velocidades"); return@post }
                val items = ps.map { p -> "Núcleos ${p.cpus}: máx ${p.maxNow / 1000} MHz (${p.gov})" } + (if (gf.isNotEmpty()) listOf("GPU: máx ${gm / 1_000_000} MHz") else emptyList())
                AlertDialog.Builder(this).setTitle("¿Qué quieres ajustar?").setItems(items.toTypedArray()) { _, i ->
                    if (i < ps.size) {
                        val p = ps[i]
                        AlertDialog.Builder(this).setTitle("Velocidad máxima · núcleos ${p.cpus}").setItems(p.freqs.reversed().map { "${it / 1000} MHz" + if (it == p.freqs.last()) " (de fábrica)" else "" }.toTypedArray()) { _, j ->
                            thread { val ok = Tune.setMax(p, p.freqs.reversed()[j]); h.post { toast(if (ok) "Listo" else "No se pudo"); show(3) } }
                        }.setNeutralButton("Gobernador…") { _, _ ->
                            AlertDialog.Builder(this).setTitle("Gobernador").setItems(p.govs.toTypedArray()) { _, j -> thread { Tune.setGov(p, p.govs[j]); h.post { show(3) } } }.show()
                        }.show()
                    } else {
                        AlertDialog.Builder(this).setTitle("Velocidad máxima de la GPU").setItems(gf.reversed().map { "${it / 1_000_000} MHz" }.toTypedArray()) { _, j ->
                            thread { val ok = Tune.setGpuMax(gf.reversed()[j]); h.post { toast(if (ok) "Listo" else "No se pudo"); show(3) } }
                        }.show()
                    }
                }.show()
            }
        }
    }

    private fun openDev() {
        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }.onFailure {
            AlertDialog.Builder(this).setTitle("Opciones de desarrollador").setMessage("Primero actívalas: Ajustes → Acerca del teléfono → toca 7 veces \"Número de compilación\". Luego vuelve aquí.").setPositiveButton("Ir a Acerca del teléfono") { _, _ -> runCatching { startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) } }.show()
        }
    }

    private fun push(q: ArrayDeque<Float>, v: Float) { q.addLast(v); while (q.size > 60) q.removeFirst() }

    private fun sysTick() {
        if (!resumed || tab != 3 || !::cpuChart.isInitialized) return
        // CPU
        val cpu = Sys.cpu()
        val load = cpu.filter { it.second > 0 }.let { l -> if (l.isEmpty()) -1f else l.map { it.first.toFloat() / it.second }.average().toFloat() }
        if (load >= 0) { push(cpuHist, load); cpuChart.set(cpuHist.toList(), "${(load * 100).toInt()}%") }
        cpuNow.text = if (load < 0) "Tu sistema no deja leer la velocidad de los núcleos." else
            cpu.mapIndexed { i, (c, _) -> "N${i + 1}: ${if (c > 0) "$c" else "—"}" }.chunked(4).joinToString("\n") { it.joinToString("   ") } + "  (MHz)"
        // GPU
        val gl = SysInfo.gpuLoad(); val (gc, gm) = SysInfo.gpuClock()
        val name = SysInfo.gpu?.renderer ?: "GPU"
        if (gl >= 0) { push(gpuHist, gl / 100f); gpuChart.set(gpuHist.toList(), "$gl%") }
        else if (gc > 0 && gm > 0) { push(gpuHist, gc.toFloat() / gm); gpuChart.set(gpuHist.toList(), "$gc MHz") }
        gpuNow.text = name + when { gl >= 0 -> " · uso $gl%" + (if (gc > 0) " · $gc MHz" else ""); gc > 0 -> " · $gc de $gm MHz"; else -> "\nTu cel no deja ver el uso de la GPU sin root." }
        gpuChart.visibility = if (gl >= 0 || gc > 0) View.VISIBLE else View.GONE
        // memoria
        val mi = SysInfo.meminfo(); val m = Sys.mem(this)
        val swT = mi["SwapTotal"] ?: 0; val swF = mi["SwapFree"] ?: 0
        memNow.text = "RAM: ${mb((m.totalMem - m.availMem) / 1024)} usada de ${mb(m.totalMem / 1024)}" +
            (mi["Cached"]?.let { "\nEn caché: ${mb(it)}" } ?: "") + (mi["Buffers"]?.let { " · Búferes: ${mb(it)}" } ?: "") +
            (if (swT > 0) "\nRAM extendida / swap: ${mb(swT - swF)} usada de ${mb(swT)}" else "") +
            "\nAndroid empieza a cerrar apps con menos de ${mb(m.threshold / 1024)} libres"
        // batería
        val (ma, v) = SysInfo.batteryNow(this); val b = Sys.battery(this)
        push(batHist, (ma / 3000f).coerceIn(-1f, 1f)); batChart.set(batHist.toList(), "${ma} mA")
        val w = kotlin.math.abs(ma) / 1000f * v
        batNow.text = "${b.pct}% · ${if (ma > 0 || b.charging) "cargando" else "descargando"} · ${kotlin.math.abs(ma)} mA · ${String.format("%.2f", w)} W\n${String.format("%.2f", v)} V · ${b.tempC} °C · salud ${b.health}"
        // temperaturas
        tempState.text = "Estado: ${SysInfo.thermalStatus(this)}"
        tempBox.removeAllViews()
        val ts = SysInfo.temps()
        if (ts.isEmpty()) tempBox.addView(text("Tu sistema no deja leer los sensores de temperatura (batería: ${b.tempC} °C).", 13f, SUB))
        ts.forEach { (n, c) -> tempBox.addView(kv(n, String.format("%.1f °C", c)).apply { (getChildAt(1) as TextView).setTextColor(if (c > 60) RED else if (c > 45) ORANGE else GREEN) }) }
        h.postDelayed({ sysTick() }, 1000)
    }

    // ================================================================ APPS
    private fun appsTab() {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (!Sys.hasUsage(this)) wrap.addView(card(text("Falta el permiso de Acceso al uso", 16f, ORANGE, true),
            text("Sin él no se puede saber qué apps están en segundo plano. Actívalo para Procesos.", 14f, SUB),
            button("Dar permiso", ORANGE, Color.BLACK, true) { openUsage() }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(8f) } }))
        // filtros
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(px(14f), px(4f), px(14f), px(4f)) }
        fun chip(s: String, on: Boolean, run: () -> Unit) = text(s, 13f, if (on) Color.BLACK else FG, true).apply {
            background = round(if (on) BLUE else CARD, 16f); setPadding(px(12f), px(7f), px(12f), px(7f)); setOnClickListener { run() }
            layoutParams = lp(-2, -2).apply { marginEnd = px(8f) }
        }
        chips.addView(chip("Activas", filter == 0) { filter = 0; show(2) })
        chips.addView(chip("Todas", filter == 1) { filter = 1; show(2) })
        chips.addView(chip(if (prefs.showSystem) "Sistema: sí" else "Sistema: no", prefs.showSystem) { prefs.showSystem = !prefs.showSystem; show(2) })
        chips.addView(chip("Elegir activas", false) { apps.filter { (it.service || it.recent) && !it.stopped && !it.foreground && it.pkg !in prefs.whitelist }.forEach { selected.add(it.pkg) }; show(2) })
        wrap.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        val list = column()
        list.addView(text("Cargando apps…", 15f, SUB).apply { setPadding(px(18f), px(16f), 0, 0) })
        wrap.addView(ScrollView(this).apply { addView(list) }, lp(-1, 0, 1f))
        // barra de acciones
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(px(12f), px(8f), px(12f), px(10f)); setBackgroundColor(0xFF121A29.toInt()) }
        closeBtn = button("", CARD2, FG) { closeBg(selected.toList()) }
        forceBtn = button("", RED, FG) { forceStop(selected.toList()) }
        actions.addView(closeBtn, lp(0, -2, 1f).apply { marginEnd = px(8f) })
        actions.addView(forceBtn, lp(0, -2, 1.4f))
        updateCount()
        wrap.addView(actions)
        content.addView(wrap)
        thread {
            val l = Sys.apps(this, prefs.showSystem)
            h.post {
                if (tab != 2) return@post
                apps = l
                list.removeAllViews()
                val shown = if (filter == 0) l.filter { it.foreground || it.service || (!it.stopped && it.lastUsed > 0) } else l
                list.addView(text("${shown.size} apps · ${l.count { it.service }} con servicio activo · ${l.count { !it.stopped }} sin detener" + if (Root.available) " · root ✓" else "", 13f, SUB).apply { setPadding(px(18f), px(6f), px(18f), px(4f)) })
                if (shown.isEmpty()) list.addView(text("No hay apps activas en segundo plano 🎉", 15f, SUB).apply { setPadding(px(18f), px(16f), 0, 0) })
                shown.forEach { list.addView(appRow(it)) }
            }
        }
    }

    private var closeBtn: TextView? = null
    private var forceBtn: TextView? = null
    private fun updateCount() { closeBtn?.text = "Cerrar (${selected.size})"; forceBtn?.text = "Forzar detención (${selected.size})" }

    private fun appRow(a: AppItem): View {
        val white = a.pkg in prefs.whitelist
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = round(CARD, 16f); setPadding(px(8f), px(10f), px(10f), px(10f))
            layoutParams = lp().apply { setMargins(px(12f), px(4f), px(12f), px(4f)) }
        }
        val cb = CheckBox(this).apply { isChecked = a.pkg in selected; buttonTintList = android.content.res.ColorStateList.valueOf(GREEN)
            setOnCheckedChangeListener { _, on -> if (on) selected.add(a.pkg) else selected.remove(a.pkg); updateCount() } }
        row.addView(cb)
        row.addView(ImageView(this).apply { setImageDrawable(a.icon) }, LinearLayout.LayoutParams(px(42f), px(42f)))
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(10f), 0, px(6f), 0) }
        info.addView(text((if (white) "⭐ " else "") + a.label, 15f, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        val col = when { a.foreground -> BLUE; a.service -> ORANGE; a.stopped -> SUB; a.recent -> GREEN; else -> 0xFFCFD8E8.toInt() }
        info.addView(text(a.status(), 13f, col).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        val extra = buildList {
            if (a.fgToday > 60000) add("En pantalla hoy: ${dur(a.fgToday)}")
            if (a.rssKb > 0) add("RAM: ${mb(a.rssKb)}")
            if (a.system) add("Sistema")
        }.joinToString(" · ")
        if (extra.isNotEmpty()) info.addView(text(extra, 12f, SUB).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        row.addView(info, lp(0, -2, 1f))
        row.addView(button("Cerrar", CARD2, FG, true) { closeBg(listOf(a.pkg)) }, lp(-2, -2).apply { marginEnd = px(6f) })
        row.addView(button("Forzar", RED, FG, true) { forceStop(listOf(a.pkg)) })
        row.setOnClickListener { cb.isChecked = !cb.isChecked }
        row.setOnLongClickListener { appMenu(a.pkg); true }
        return row
    }

    private fun appMenu(pkg: String) {
        val white = pkg in prefs.whitelist
        val opts = arrayOf("Forzar detención", "Cerrar en segundo plano", "Información de la app", if (white) "Quitar de la lista blanca" else "Agregar a la lista blanca (nunca cerrar)")
        AlertDialog.Builder(this).setTitle(label(pkg)).setItems(opts) { _, i ->
            when (i) {
                0 -> forceStop(listOf(pkg), ignoreWhitelist = true)
                1 -> closeBg(listOf(pkg))
                2 -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
                else -> { prefs.whitelist = if (white) prefs.whitelist - pkg else prefs.whitelist + pkg; selected.remove(pkg); show(tab) }
            }
        }.show()
    }

    // ---------------------------------------------------------------- cerrar y forzar
    private fun closeBg(pkgs: List<String>) {
        val l = pkgs.filter { it !in prefs.whitelist }
        if (l.isEmpty()) { toast("Elige al menos una app (las de la lista blanca no se cierran)"); return }
        thread {
            val before = Sys.mem(this).availMem
            l.forEach { Sys.killBg(this, it) }
            Thread.sleep(500)
            val freed = ((Sys.mem(this).availMem - before) / 1048576).coerceAtLeast(0)
            h.post {
                toast(if (l.size == 1) "Se cerraron los procesos en segundo plano de ${label(l[0])} (+$freed MB)" else "Se cerraron ${l.size} apps en segundo plano (+$freed MB)")
                selected.removeAll(l.toSet()); show(tab)
            }
        }
    }

    private fun forceStop(pkgs: List<String>, ignoreWhitelist: Boolean = false) {
        val l = if (ignoreWhitelist) pkgs else pkgs.filter { it !in prefs.whitelist }
        if (l.isEmpty()) { toast("Elige al menos una app (las de la lista blanca no se detienen)"); return }
        if (Root.available) {
            thread { val ok = l.count { Root.forceStop(it) }; h.post { toast("Detenidas $ok de ${l.size} (root)"); selected.removeAll(l.toSet()); show(tab) } }
            return
        }
        if (Sys.hasAccessibility(this)) {
            toast("Deteniendo ${l.size} app${if (l.size > 1) "s" else ""}… no toques la pantalla")
            StopService.start(this, l) { d, t -> toast("Listo: se detuvieron $d de $t"); selected.removeAll(l.toSet()); show(tab) }
            return
        }
        AlertDialog.Builder(this).setTitle("Forzar detención")
            .setMessage("Android no deja que una app detenga a otras por sí sola.\n\nSi activas \"Procesos: forzar detención\" en Accesibilidad, la app presionará el botón \"Forzar detención\" por ti, una o varias a la vez.\n\nTambién puedes hacerlo a mano: te abro la información de la app y tú presionas el botón.")
            .setPositiveButton("Activar accesibilidad") { _, _ -> openAccessibility() }
            .setNegativeButton("Hacerlo a mano") { _, _ -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${l[0]}"))) }
            .setNeutralButton("Cancelar", null).show()
    }

    // ================================================================ HISTORIAL
    private fun historyTab() {
        val col = column()
        backToMore(col)
        if (!Sys.hasUsage(this)) {
            col.addView(card(text("Falta el permiso de Acceso al uso", 16f, ORANGE, true), text("El historial sale de las estadísticas de uso de Android.", 14f, SUB),
                button("Dar permiso", ORANGE, Color.BLACK, true) { openUsage() }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(8f) } }))
            content.addView(scroll(col)); return
        }
        col.addView(text("Cargando historial…", 15f, SUB).apply { setPadding(px(18f), px(16f), 0, 0) })
        content.addView(scroll(col))
        thread {
            val (events, summary) = Sys.history(this)
            h.post {
                if (tab != 4 || sub != 1) return@post
                col.removeAllViews(); backToMore(col)
                col.addView(text("Últimas apps en segundo plano (24 h)", 18f, bold = true).apply { setPadding(px(18f), px(8f), px(18f), px(2f)) })
                col.addView(text("Las más recientes primero. \"Servicio\" es cuando la app siguió trabajando sin estar en pantalla (música, ubicación, descargas…).", 13f, SUB).apply { setPadding(px(18f), 0, px(18f), px(6f)) })
                if (summary.isEmpty()) col.addView(text("No hay registros todavía.", 15f, SUB).apply { setPadding(px(18f), px(10f), 0, 0) })
                summary.take(60).forEach { s -> col.addView(summaryRow(s)) }
                col.addView(text("Línea de tiempo", 18f, bold = true).apply { setPadding(px(18f), px(18f), px(18f), px(4f)) })
                val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
                var lastDay = ""
                val dayFmt = SimpleDateFormat("EEEE d 'de' MMMM", Locale("es"))
                events.take(200).forEach { e ->
                    val day = dayFmt.format(Date(e.time))
                    if (day != lastDay) { lastDay = day; col.addView(text(day.replaceFirstChar { it.uppercase() }, 13f, BLUE, true).apply { setPadding(px(18f), px(10f), 0, px(2f)) }) }
                    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(18f), px(6f), px(14f), px(6f)) }
                    row.addView(text(fmt.format(Date(e.time)), 13f, SUB), lp(px(52f), -2))
                    row.addView(View(this).apply { background = round(when (e.kind) { 1 -> ORANGE; 2 -> GREEN; else -> BLUE }, 6f) }, LinearLayout.LayoutParams(px(8f), px(8f)).apply { marginEnd = px(8f) })
                    row.addView(ImageView(this).apply { setImageDrawable(icon(e.pkg)) }, LinearLayout.LayoutParams(px(26f), px(26f)).apply { marginEnd = px(8f) })
                    val t = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    t.addView(text(label(e.pkg), 14f, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                    t.addView(text(e.what, 12f, SUB))
                    row.addView(t, lp(0, -2, 1f))
                    row.setOnLongClickListener { appMenu(e.pkg); true }
                    col.addView(row)
                }
            }
        }
    }

    private fun summaryRow(s: Sys.BgSummary): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = round(CARD, 16f); setPadding(px(12f), px(10f), px(10f), px(10f))
            layoutParams = lp().apply { setMargins(px(12f), px(4f), px(12f), px(4f)) }
        }
        row.addView(ImageView(this).apply { setImageDrawable(icon(s.pkg)) }, LinearLayout.LayoutParams(px(40f), px(40f)))
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(10f), 0, px(6f), 0) }
        info.addView(text(label(s.pkg), 15f, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        if (s.lastBg > 0) info.addView(text("Pasó a segundo plano ${ago(s.lastBg)}", 13f, BLUE))
        if (s.lastService > 0) info.addView(text("Servicio en segundo plano ${ago(s.lastService)}" + if (s.serviceToday > 60000) " · ${dur(s.serviceToday)} hoy" else "", 13f, ORANGE))
        row.addView(info, lp(0, -2, 1f))
        row.addView(button("Forzar", RED, FG, true) { forceStop(listOf(s.pkg)) })
        row.setOnLongClickListener { appMenu(s.pkg); true }
        return row
    }

    // ================================================================ AJUSTES
    private fun settingsTab() {
        val col = column()
        backToMore(col)
        val usage = Sys.hasUsage(this); val acc = Sys.hasAccessibility(this)
        col.addView(card(text((if (usage) "✅ " else "⚠️ ") + "Acceso al uso", 16f, if (usage) GREEN else ORANGE, true),
            text("Necesario para ver qué apps están en segundo plano, sus servicios y el historial.", 14f, SUB),
            button(if (usage) "Abrir ajuste" else "Dar permiso", if (usage) CARD2 else ORANGE, if (usage) FG else Color.BLACK, true) { openUsage() }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(8f) } }))
        col.addView(card(text((if (acc) "✅ " else "➖ ") + "Forzar detención automática", 16f, if (acc) GREEN else FG, true),
            text("Activa \"Procesos: forzar detención\" en Accesibilidad para que la app presione \"Forzar detención\" por ti. Solo actúa cuando tú lo pides.", 14f, SUB),
            button(if (acc) "Abrir Accesibilidad" else "Activar", CARD2, FG, true) { openAccessibility() }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(8f) } }))
        col.addView(card(text((if (Root.available) "✅ " else "➖ ") + "Root", 16f, if (Root.available) GREEN else FG, true),
            text(if (Root.available) "Detectado: se muestra la RAM real de cada app y se detienen al instante." else "No detectado. Con root verías la memoria de cada app y se detendrían sin abrir ajustes.", 14f, SUB)))
        col.addView(card(head("Botón rápido \"Liberar RAM\"", 16f, bold = true),
            text("Baja la barra de notificaciones, toca el lápiz para editar los ajustes rápidos y arrastra \"Liberar RAM\" a tus botones.", 14f, SUB)))
        val wl = prefs.whitelist
        val wlBox = card(head("⭐ Lista blanca (nunca se cierran)", 16f, bold = true))
        if (wl.isEmpty()) wlBox.addView(text("Vacía. Mantén presionada una app para agregarla.", 14f, SUB))
        wl.sorted().forEach { p ->
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(6f), 0, 0) }
            r.addView(ImageView(this).apply { setImageDrawable(icon(p)) }, LinearLayout.LayoutParams(px(28f), px(28f)).apply { marginEnd = px(8f) })
            r.addView(text(label(p), 14f), lp(0, -2, 1f))
            r.addView(button("Quitar", CARD2, FG, true) { prefs.whitelist = prefs.whitelist - p; show(4) })
            wlBox.addView(r)
        }
        col.addView(wlBox)
        col.addView(card(head("Cómo funciona", 16f, bold = true),
            text("• \"Cerrar\" termina los procesos que la app dejó en segundo plano. Si la app tiene un servicio activo (música, ubicación…), puede volver a abrirse sola.\n" +
                "• \"Forzar detención\" la apaga por completo hasta que la vuelvas a abrir (igual que el botón de Ajustes).\n" +
                "• En Huawei (EMUI), las apps también se controlan en Ajustes → Batería → Inicio de apps. Ahí puedes evitar que se abran solas.\n" +
                "• No detengas apps del sistema que no conozcas: el celular podría fallar hasta reiniciarlo.", 14f, SUB),
            button("Inicio de apps (Huawei)", CARD2, FG, true) { openHuaweiStartup() }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(8f) } }))
        content.addView(scroll(col))
    }

    private fun openUsage() = runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }.onFailure { toast("Busca \"Acceso al uso\" en Ajustes") }
    private fun openAccessibility() { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); toast("Busca \"Procesos: forzar detención\" y actívalo") }
    private fun openHuaweiStartup() {
        val tries = listOf(
            Intent().setClassName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            Intent().setClassName("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        for (i in tries) if (runCatching { startActivity(i) }.isSuccess) return
        toast("Búscalo en Ajustes → Batería → Inicio de apps")
    }
}

/** Medidor circular de la RAM. */
class Gauge(ctx: Context) : View(ctx) {
    private var v = 0f
    private var shown = 0f
    private var label = ""
    private var inverse = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FG; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD) }
    /** inverse: más alto = mejor (batería). */
    fun set(value: Float, l: String, inverse: Boolean = false) { v = value.coerceIn(0f, 1f); label = l; this.inverse = inverse; invalidate() }
    override fun onDraw(c: Canvas) {
        shown += (v - shown) * 0.15f
        val s = min(width, height).toFloat(); val sw = s * 0.09f
        val r = RectF(sw, sw, s - sw, s - sw)
        p.shader = null; p.strokeWidth = sw; p.color = TRACK; c.drawArc(r, 135f, 270f, false, p)
        val bad = if (inverse) 1f - shown else shown
        val col = if (bad > 0.85f) RED else if (bad > 0.65f) ORANGE else GREEN
        p.shader = android.graphics.SweepGradient(s / 2, s / 2, intArrayOf(BLUE, col, col, BLUE), floatArrayOf(0f, 0.35f, 0.8f, 1f))
        c.save(); c.rotate(90f, s / 2, s / 2); c.drawArc(r, 45f, 270f * shown, false, p); c.restore(); p.shader = null
        t.textSize = s * 0.24f; c.drawText(label, s / 2, s / 2 + s * 0.09f, t)
        if (kotlin.math.abs(v - shown) > 0.002f) postInvalidateOnAnimation()
    }
}

/** Anillo grande de "salud" del cel, con brillo y anillos que giran. */
class HealthRing(ctx: Context) : View(ctx) {
    private var v = 0f
    private var shown = 0f
    private var big = ""
    private var small = ""
    private var color = GREEN
    private var spinning = false
    private var a = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FG; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD) }
    fun set(value: Float, b: String, s: String, c: Int) { v = value.coerceIn(0f, 1f); big = b; small = s; color = c; invalidate() }
    fun spin(on: Boolean) { spinning = on; invalidate() }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2; val cy = h / 2
        val R = min(w, h) * 0.38f
        shown += (v - shown) * 0.08f
        a = (a + if (spinning) 9f else 1.2f) % 360f
        // resplandor
        glow.shader = android.graphics.RadialGradient(cx, cy, R * 1.5f, (color and 0x00FFFFFF) or 0x55000000, 0x00000000, android.graphics.Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, R * 1.5f, glow)
        // anillos punteados que giran
        p.shader = null; p.strokeWidth = R * 0.02f; p.color = 0x5522D3FF
        p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(R * 0.04f, R * 0.06f), 0f)
        c.save(); c.rotate(a, cx, cy); c.drawCircle(cx, cy, R * 1.18f, p); c.restore()
        p.color = 0x44FF3DCB
        c.save(); c.rotate(-a * 1.6f, cx, cy); c.drawCircle(cx, cy, R * 1.28f, p); c.restore()
        p.pathEffect = null
        // fondo y valor
        val rect = RectF(cx - R, cy - R, cx + R, cy + R)
        p.strokeWidth = R * 0.13f; p.color = TRACK; c.drawArc(rect, 0f, 360f, false, p)
        p.shader = android.graphics.SweepGradient(cx, cy, intArrayOf(BLUE, PINK, color, BLUE), null)
        c.save(); c.rotate(-90f + (if (spinning) a * 2 else 0f), cx, cy)
        c.drawArc(rect, 0f, if (spinning) 110f else 360f * shown, false, p); c.restore(); p.shader = null
        t.textSize = R * 0.55f; t.color = FG; c.drawText(big, cx, cy + R * 0.16f, t)
        t.textSize = R * 0.15f; t.color = color; t.letterSpacing = 0.15f; c.drawText(small, cx, cy + R * 0.45f, t); t.letterSpacing = 0f
        postInvalidateOnAnimation()
    }
}

/** Barras de los últimos 7 días. */
class WeekBars(ctx: Context) : View(ctx) {
    private var days: List<ScreenTime.Day> = emptyList()
    private var anim = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SUB; textAlign = Paint.Align.CENTER }
    private val names = arrayOf("D", "L", "M", "M", "J", "V", "S")
    fun set(d: List<ScreenTime.Day>) { days = d; anim = 0f; invalidate() }
    override fun onDraw(c: Canvas) {
        if (days.isEmpty()) return
        anim = (anim + 0.06f).coerceAtMost(1f)
        val w = width.toFloat(); val h = height.toFloat(); val bw = w / days.size; val mx = days.maxOf { it.total }.coerceAtLeast(1L)
        t.textSize = h * 0.11f
        days.forEachIndexed { i, d ->
            val bh = (h * 0.68f) * d.total / mx * anim
            val x = i * bw + bw * 0.22f; val r = RectF(x, h * 0.78f - bh, x + bw * 0.56f, h * 0.78f)
            p.shader = android.graphics.LinearGradient(0f, r.top, 0f, r.bottom, if (i == days.size - 1) PINK else BLUE, 0x3322D3FF, android.graphics.Shader.TileMode.CLAMP)
            c.drawRoundRect(r, bw * 0.12f, bw * 0.12f, p)
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = d.start }
            t.color = if (i == days.size - 1) FG else SUB
            c.drawText(names[cal.get(java.util.Calendar.DAY_OF_WEEK) - 1], i * bw + bw / 2, h * 0.93f, t)
            val hrs = d.total / 3_600_000f
            if (d.total > 0) c.drawText(if (hrs >= 1) "%.1fh".format(hrs) else "${d.total / 60000}m", i * bw + bw / 2, r.top - h * 0.03f, t)
        }
        if (anim < 1f) postInvalidateOnAnimation()
    }
}

/** Prueba de fluidez: muchas partículas animadas; mide FPS con Choreographer. */
class FluidTest(ctx: Context) : View(ctx) {
    private val n = 700
    private val pts = Array(n) { floatArrayOf(Math.random().toFloat(), Math.random().toFloat(), (Math.random().toFloat() - 0.5f) * 0.01f, (Math.random().toFloat() - 0.5f) * 0.01f, Math.random().toFloat()) }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var running = false
    private var fpsNow = 0f
    private var t0 = 0L
    private var last = 0L
    private var frames = 0
    private var drops = 0
    private var jank = 0
    private var hz = 60f
    private var done: ((Float, Int, Int) -> Unit)? = null
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD) }
    private val cb = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(ns: Long) {
            if (!running) return
            if (last != 0L) {
                val dt = (ns - last) / 1e6f; val frame = 1000f / hz
                if (dt > frame * 1.5f) drops += (dt / frame).toInt() - 1
                if (dt > 50f) jank++
                fpsNow = fpsNow * 0.9f + (1000f / dt) * 0.1f
            }
            last = ns; frames++
            if ((ns - t0) / 1e9 >= 8.0) { running = false; val fps = frames / ((ns - t0) / 1e9f); invalidate(); done?.invoke(fps, drops, jank); return }
            invalidate(); android.view.Choreographer.getInstance().postFrameCallback(this)
        }
    }
    fun run(refresh: Float, onDone: (Float, Int, Int) -> Unit) {
        hz = refresh; done = onDone; frames = 0; drops = 0; jank = 0; last = 0L; fpsNow = refresh
        t0 = System.nanoTime(); running = true
        android.view.Choreographer.getInstance().postFrameCallback(cb)
    }
    override fun onDetachedFromWindow() { running = false; super.onDetachedFromWindow() }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.shader = null; p.color = 0xFF050914.toInt(); c.drawRoundRect(0f, 0f, w, h, 30f, 30f, p)
        for (q in pts) {
            if (running) { q[0] += q[2]; q[1] += q[3]; if (q[0] < 0 || q[0] > 1) q[2] = -q[2]; if (q[1] < 0 || q[1] > 1) q[3] = -q[3] }
            p.color = Color.HSVToColor(200, floatArrayOf(180f + q[4] * 140f, 0.8f, 1f))
            c.drawCircle(q[0] * w, q[1] * h, 3f + q[4] * 6f, p)
        }
        txt.textSize = h * 0.2f
        c.drawText(if (running) "${fpsNow.toInt()} FPS" else if (frames > 0) "LISTO" else "${hz.toInt()} Hz", w / 2, h / 2 + h * 0.07f, txt)
    }
}

/** Prueba de pantalla: colores, degradados, nitidez y táctil. */
class ScreenTestView(ctx: Context) : View(ctx) {
    var onExit: (() -> Unit)? = null
    private var step = 0
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trail = android.graphics.Path()
    private val names = listOf("Negro", "Blanco", "Rojo", "Verde", "Azul", "Gris", "Degradado", "Nitidez", "Táctil")
    init { isClickable = true }
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        if (step == 8) {
            when (e.actionMasked) { android.view.MotionEvent.ACTION_DOWN -> { if (e.y < height * 0.08f) { onExit?.invoke(); return true }; trail.moveTo(e.x, e.y) }; android.view.MotionEvent.ACTION_MOVE -> trail.lineTo(e.x, e.y) }
            invalidate(); return true
        }
        if (e.action == android.view.MotionEvent.ACTION_UP) { step++; invalidate() }
        return true
    }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val d = resources.displayMetrics.density
        p.shader = null; p.style = Paint.Style.FILL; p.color = Color.BLACK
        when (step) {
            0 -> c.drawColor(Color.BLACK); 1 -> c.drawColor(Color.WHITE); 2 -> c.drawColor(Color.RED); 3 -> c.drawColor(Color.GREEN); 4 -> c.drawColor(Color.BLUE); 5 -> c.drawColor(0xFF808080.toInt())
            6 -> { val cols = intArrayOf(Color.WHITE, Color.RED, Color.GREEN, Color.BLUE); for (i in 0..3) { p.shader = android.graphics.LinearGradient(0f, 0f, w, 0f, Color.BLACK, cols[i], android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, h * i / 4, w, h * (i + 1) / 4, p) }; p.shader = null
                for (k in 0 until 16) { p.color = Color.rgb(k * 17, k * 17, k * 17); c.drawRect(w * k / 16, h * 0.46f, w * (k + 1) / 16, h * 0.54f, p) } }
            7 -> { c.drawColor(Color.WHITE); p.color = Color.BLACK; var x = 0f; while (x < w / 2) { c.drawRect(x, 0f, x + 1, h / 2, p); x += 2 }; var y = 0f; while (y < h / 2) { c.drawRect(w / 2, y, w, y + 1, p); y += 2 }
                p.textSize = 7f * d; for (i in 0 until 14) c.drawText("Nitidez ABCDEFGHIJ abcdefghij 0123456789 ¿Se lee bien?", 8f, h / 2 + 12f * d + i * 9f * d, p)
                p.textSize = 11f * d; for (i in 0 until 6) c.drawText("Texto mediano: ¿se ve nítido o borroso?", 8f, h * 0.8f + i * 15f * d, p) }
            8 -> { c.drawColor(0xFF0A0F1C.toInt()); p.color = 0x2222D3FF; var gx = 0f; while (gx < w) { c.drawLine(gx, 0f, gx, h, p); gx += 60 }; var gy = 0f; while (gy < h) { c.drawLine(0f, gy, w, gy, p); gy += 60 }
                p.style = Paint.Style.STROKE; p.strokeWidth = 10f; p.color = 0xFF3DFFA8.toInt(); p.strokeCap = Paint.Cap.ROUND; c.drawPath(trail, p) }
            else -> { onExit?.invoke(); return }
        }
        p.style = Paint.Style.FILL; p.shader = null; p.textSize = 13f * d; p.textAlign = Paint.Align.CENTER
        p.color = if (step == 1 || step == 7) 0x88000000.toInt() else 0x88FFFFFF.toInt()
        c.drawText(if (step == 8) "Táctil: dibuja por toda la pantalla · toca aquí arriba para salir" else "${names[step]} (${step + 1}/9) · busca puntos raros · toca para seguir", w / 2, h * 0.05f, p)
        p.textAlign = Paint.Align.LEFT
    }
}

/** Fondo espacial: degradado, brillos que se mueven, partículas y una rejilla en perspectiva. */
class SpaceBg(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint().apply { strokeWidth = 1.5f }
    private val stars = List(46) { floatArrayOf(Math.random().toFloat(), Math.random().toFloat(), 0.3f + Math.random().toFloat(), Math.random().toFloat() * 6f) }
    private val t0 = System.currentTimeMillis()
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val t = (System.currentTimeMillis() - t0) / 1000f
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h, intArrayOf(0xFF070B18.toInt(), 0xFF0B1230.toInt(), 0xFF120A26.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        fun blob(x: Float, y: Float, r: Float, col: Int) { p.shader = android.graphics.RadialGradient(x, y, r, col, 0x00000000, android.graphics.Shader.TileMode.CLAMP); c.drawCircle(x, y, r, p) }
        blob(w * (0.2f + 0.1f * kotlin.math.sin(t * 0.21f)), h * (0.18f + 0.05f * kotlin.math.cos(t * 0.17f)), w * 0.7f, 0x3322D3FF)
        blob(w * (0.85f + 0.08f * kotlin.math.cos(t * 0.16f)), h * (0.45f + 0.06f * kotlin.math.sin(t * 0.13f)), w * 0.65f, 0x30FF3DCB)
        blob(w * 0.5f, h * (0.95f + 0.03f * kotlin.math.sin(t * 0.3f)), w * 0.8f, 0x223DFFA8)
        p.shader = null
        // partículas
        for (s in stars) {
            val y = (s[1] * h - t * 12f * s[2]) % h; val yy = if (y < 0) y + h else y
            p.color = Color.argb((90 * (0.5f + 0.5f * kotlin.math.sin(t * 1.5f + s[3]))).toInt(), 180, 230, 255)
            c.drawCircle(s[0] * w, yy, 1.6f * s[2] * resources.displayMetrics.density, p)
        }
        // rejilla abajo
        val hz = h * 0.78f
        for (k in -10..10) { line.color = 0x1822D3FF; c.drawLine(w / 2 + k * w * 0.03f, hz, w / 2 + k * w * 0.25f, h, line) }
        var d = 0.04f; val off = (t * 0.15f) % 1f
        while (d < 1f) { val y = hz + (h - hz) * ((d + 0.04f * off) * (d + 0.04f * off)) * 1.2f; line.color = 0x1822D3FF; c.drawLine(0f, y, w, y, line); d += 0.08f }
        postInvalidateDelayed(33)
    }
}

/** Gráfica de línea con relleno (valores 0..1, o -1..1 si signed). */
class Chart(ctx: Context, private val color: Int, private val signed: Boolean = false) : View(ctx) {
    private var data: List<Float> = emptyList()
    private var label = ""
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * ctx.resources.displayMetrics.density; this.color = color; strokeJoin = Paint.Join.ROUND }
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grid = Paint().apply { this.color = TRACK; strokeWidth = 1f }
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = FG; textAlign = Paint.Align.RIGHT; typeface = Typeface.DEFAULT_BOLD; textSize = 13f * ctx.resources.displayMetrics.scaledDensity }
    private val path = android.graphics.Path()
    fun set(d: List<Float>, l: String) { data = d; label = l; invalidate() }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val bg = Paint().apply { this.color = 0xFF111A2A.toInt() }
        c.drawRoundRect(0f, 0f, w, h, 18f, 18f, bg)
        for (k in 1..3) c.drawLine(0f, h * k / 4, w, h * k / 4, grid)
        if (data.size >= 2) {
            fun y(v: Float) = if (signed) h / 2 - v * h * 0.45f else h - v.coerceIn(0f, 1f) * h * 0.9f - h * 0.05f
            val step = w / 59f; val x0 = w - (data.size - 1) * step
            path.reset(); path.moveTo(x0, y(data[0]))
            data.forEachIndexed { i, v -> if (i > 0) path.lineTo(x0 + i * step, y(v)) }
            val fp = android.graphics.Path(path); fp.lineTo(w, if (signed) h / 2 else h); fp.lineTo(x0, if (signed) h / 2 else h); fp.close()
            fillP.shader = android.graphics.LinearGradient(0f, 0f, 0f, h, (color and 0x00FFFFFF) or 0x66000000, color and 0x00FFFFFF, android.graphics.Shader.TileMode.CLAMP)
            c.drawPath(fp, fillP); c.drawPath(path, line)
        }
        c.drawText(label, w - 12f, t.textSize + 8f, t)
    }
}
