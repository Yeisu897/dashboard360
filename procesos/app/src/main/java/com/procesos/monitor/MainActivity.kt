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

private const val BG = 0xFF0E1420.toInt()
private const val CARD = 0xFF182234.toInt()
private const val CARD2 = 0xFF22304A.toInt()
private const val GREEN = 0xFF3DDC84.toInt()
private const val ORANGE = 0xFFFFA43D.toInt()
private const val RED = 0xFFFF5A5A.toInt()
private const val BLUE = 0xFF5AA9FF.toInt()
private const val SUB = 0xFF9AA7BD.toInt()

fun dur(ms: Long): String {
    val m = ms / 60000
    return if (m < 1) "menos de 1 min" else if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
}

class MainActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var content: FrameLayout
    private lateinit var prefs: Prefs
    private val tabs = ArrayList<TextView>()
    private var tab = 0
    private var resumed = false
    private var filter = 0                       // 0 activas, 1 todas
    private val selected = HashSet<String>()
    private var apps: List<AppItem> = emptyList()
    private val icons = HashMap<String, Drawable>()
    private val labels = HashMap<String, String>()
    private val dp get() = resources.displayMetrics.density

    // ---------------------------------------------------------------- pequeños ayudantes de vistas
    private fun px(v: Float) = (v * dp).toInt()
    private fun round(color: Int, r: Float = 14f, stroke: Int = 0) = GradientDrawable().apply { setColor(color); cornerRadius = r * dp; if (stroke != 0) setStroke(px(1.5f), stroke) }
    private fun text(s: String, size: Float = 15f, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun button(s: String, color: Int = GREEN, fg: Int = Color.BLACK, small: Boolean = false, run: () -> Unit) = TextView(this).apply {
        text = s; textSize = if (small) 13f else 15f; setTextColor(fg); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        background = round(color, 20f); setPadding(px(if (small) 12f else 16f), px(if (small) 7f else 11f), px(if (small) 12f else 16f), px(if (small) 7f else 11f))
        setOnClickListener { run() }
    }
    private fun card(vararg v: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = round(CARD, 18f); setPadding(px(16f), px(14f), px(16f), px(14f))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(px(14f), px(6f), px(14f), px(6f)) }
        v.forEach { addView(it) }
    }
    private fun lp(w: Int = -1, h: Int = -2, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun label(pkg: String) = labels[pkg] ?: runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg).also { labels[pkg] = it }
    private fun icon(pkg: String) = icons[pkg] ?: runCatching { packageManager.getApplicationIcon(pkg) }.getOrElse { packageManager.defaultActivityIcon }.also { icons[pkg] = it }

    // ---------------------------------------------------------------- pantalla
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        window.statusBarColor = BG; window.navigationBarColor = BG
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG); fitsSystemWindows = true }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(18f), px(14f), px(12f), px(6f)) }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(text("Procesos", 24f, bold = true))
        titles.addView(text("Monitor de segundo plano", 13f, SUB))
        head.addView(titles, lp(0, -2, 1f))
        head.addView(button("⟳", CARD2, Color.WHITE) { show(tab) })
        root.addView(head)
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(px(10f), px(4f), px(10f), px(6f)) }
        listOf("Monitor", "Sistema", "Apps", "Historial", "Ajustes").forEachIndexed { i, s ->
            val t = text(s, 12.5f, bold = true).apply { maxLines = 1 }.apply { gravity = Gravity.CENTER; setPadding(0, px(10f), 0, px(10f)); setOnClickListener { show(i) } }
            tabs.add(t); bar.addView(t, lp(0, -2, 1f).apply { setMargins(px(2.5f), 0, px(2.5f), 0) })
        }
        root.addView(bar)
        content = FrameLayout(this)
        root.addView(content, lp(-1, 0, 1f))
        setContentView(root)
        thread { Root.check() }
        show(if (Sys.hasUsage(this)) 0 else 4)
        thread { SysInfo.loadGpu() }
    }

    override fun onResume() { super.onResume(); resumed = true; if (tab >= 2) show(tab) else if (tab == 1) sysTick() else tick() }
    override fun onPause() { super.onPause(); resumed = false }

    private fun show(i: Int) {
        tab = i
        tabs.forEachIndexed { k, t -> t.background = if (k == i) round(GREEN, 18f) else round(CARD, 18f); t.setTextColor(if (k == i) Color.BLACK else Color.WHITE) }
        content.removeAllViews()
        when (i) { 0 -> monitor(); 1 -> systemTab(); 2 -> appsTab(); 3 -> historyTab(); else -> settingsTab() }
    }

    private fun scroll(inner: LinearLayout) = ScrollView(this).apply { addView(inner); isFillViewport = true }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, px(4f), 0, px(16f)) }

    // ================================================================ MONITOR
    private lateinit var ramGauge: Gauge
    private lateinit var ramTxt: TextView
    private lateinit var cpuBox: LinearLayout
    private lateinit var batTxt: TextView
    private lateinit var stoTxt: TextView
    private lateinit var upTxt: TextView

    private fun monitor() {
        val col = column()
        ramGauge = Gauge(this)
        ramTxt = text("", 14f, SUB)
        val ramRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        ramRow.addView(ramGauge, LinearLayout.LayoutParams(px(130f), px(130f)))
        val ramInfo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(14f), 0, 0, 0) }
        ramInfo.addView(text("Memoria RAM", 17f, bold = true)); ramInfo.addView(ramTxt)
        ramInfo.addView(button("🧹 Liberar RAM", GREEN) { cleanAll() }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(10f) } })
        ramRow.addView(ramInfo, lp(0, -2, 1f))
        col.addView(card(ramRow))
        col.addView(card(text("🌐 Prueba de velocidad de Internet", 17f, bold = true), text("Ping, bajada y subida. Te dice tu versión de Wi-Fi (4, 5, 6, 6E o 7) o si estás en 2G, 3G, 4G o 5G.", 14f, SUB),
            button("Probar mi Internet", BLUE, Color.BLACK, true) { startActivity(Intent(this, SpeedActivity::class.java)) }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(8f) } }))
        cpuBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(card(text("Procesador", 17f, bold = true), cpuBox))
        batTxt = text("", 14f, SUB); stoTxt = text("", 14f, SUB); upTxt = text("", 14f, SUB)
        col.addView(card(text("Batería", 17f, bold = true), batTxt))
        col.addView(card(text("Almacenamiento", 17f, bold = true), stoTxt))
        col.addView(card(text("Encendido desde hace", 17f, bold = true), upTxt))
        col.addView(card(text("Apps en segundo plano ahora", 17f, bold = true), text("Toca la pestaña Apps para verlas y cerrarlas.", 14f, SUB),
            button("Ver apps", CARD2, Color.WHITE, true) { show(2) }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(8f) } }))
        content.addView(scroll(col))
        tick()
    }

    private fun tick() {
        if (!resumed || tab != 0 || !::ramGauge.isInitialized) return
        val m = Sys.mem(this)
        val used = m.totalMem - m.availMem
        ramGauge.set(used.toFloat() / m.totalMem, "${(used * 100 / m.totalMem)}%")
        ramTxt.text = "En uso: ${mb(used / 1024)}\nLibre: ${mb(m.availMem / 1024)}\nTotal: ${mb(m.totalMem / 1024)}" + if (m.lowMemory) "\n⚠️ Memoria baja" else ""
        cpuBox.removeAllViews()
        val cpu = Sys.cpu()
        if (cpu.all { it.first == 0 }) cpuBox.addView(text("Tu sistema no deja leer la velocidad de los núcleos (${cpu.size} núcleos).", 14f, SUB))
        else cpu.forEachIndexed { i, (cur, max) ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(3f), 0, px(3f)) }
            row.addView(text("Núcleo ${i + 1}", 13f, SUB), lp(px(70f), -2))
            val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { this.max = if (max > 0) max else 1; progress = cur; progressTintList = android.content.res.ColorStateList.valueOf(if (max > 0 && cur > max * 0.8) ORANGE else GREEN) }
            row.addView(pb, lp(0, px(10f), 1f))
            row.addView(text(if (cur > 0) "$cur MHz" else "dormido", 13f, Color.WHITE).apply { gravity = Gravity.END }, lp(px(84f), -2))
            cpuBox.addView(row)
        }
        val b = Sys.battery(this)
        batTxt.text = "${b.pct}% ${if (b.charging) "· cargando ⚡" else ""}\nTemperatura: ${b.tempC} °C · ${String.format("%.2f", b.volts)} V\nSalud: ${b.health}"
        val (tot, free) = Sys.storage()
        stoTxt.text = "Libre: ${mb(free / 1024)} de ${mb(tot / 1024)}"
        upTxt.text = Sys.uptime()
        h.postDelayed({ tick() }, 1500)
    }

    private fun cleanAll() {
        toast("Cerrando apps en segundo plano…")
        thread {
            val freed = Sys.cleanAll(this)
            h.post { toast("Listo: se liberaron $freed MB"); if (tab == 2) show(2) }
        }
    }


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
        addView(text(v, 14f, Color.WHITE).apply { gravity = Gravity.END }, lp(0, -2, 1.3f))
    }
    private fun section(title: String, rows: List<Pair<String, String>>) = card(text(title, 17f, bold = true)).apply { rows.forEach { (k, v) -> addView(kv(k, v)) } }

    private fun systemTab() {
        val col = column()
        // encabezado
        col.addView(card(text("${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}", 19f, bold = true),
            text("${SysInfo.socName()} · Android ${Build.VERSION.RELEASE}", 14f, SUB)))
        // CPU en vivo
        cpuChart = Chart(this, GREEN); cpuNow = text("", 14f, SUB)
        col.addView(card(text("CPU en vivo", 17f, bold = true), cpuNow, cpuChart.apply { layoutParams = lp(-1, px(110f)).apply { topMargin = px(8f) } },
            text("Carga estimada por la velocidad de los núcleos (Android no deja ver el % exacto sin root).", 12f, SUB).apply { setPadding(0, px(6f), 0, 0) }))
        // GPU en vivo
        gpuChart = Chart(this, BLUE); gpuNow = text("Leyendo GPU…", 14f, SUB)
        col.addView(card(text("GPU", 17f, bold = true), gpuNow, gpuChart.apply { layoutParams = lp(-1, px(90f)).apply { topMargin = px(8f) } }))
        // memoria
        memNow = text("", 14f, SUB)
        col.addView(card(text("Memoria", 17f, bold = true), memNow))
        // batería en vivo
        batChart = Chart(this, ORANGE, signed = true); batNow = text("", 14f, SUB)
        col.addView(card(text("Batería en vivo", 17f, bold = true), batNow, batChart.apply { layoutParams = lp(-1, px(90f)).apply { topMargin = px(8f) } }).apply {
            SysInfo.batteryStatic(this@MainActivity).forEach { (k, v) -> addView(kv(k, v)) } })
        // temperaturas
        tempState = text("", 14f, SUB); tempBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(card(text("Temperaturas", 17f, bold = true), tempState, tempBox))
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
        val sensCard = card(text("Sensores (${sens.size})", 17f, bold = true), text("Toca para ver la lista", 13f, SUB))
        sensCard.setOnClickListener { AlertDialog.Builder(this).setTitle("Sensores (${sens.size})").setItems(sens.toTypedArray(), null).setPositiveButton("Cerrar", null).show() }
        col.addView(sensCard)
        content.addView(scroll(col))
        sysTick()
    }

    /** Rendimiento: perfiles y límites con root; atajos y animaciones sin root. */
    private fun perfCard(): View {
        val box = card(text("⚡ Rendimiento", 17f, bold = true))
        if (Root.available) {
            box.addView(text("Root detectado: puedes limitar o subir al máximo la CPU y la GPU. Los cambios se quitan al reiniciar.", 13f, SUB))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(8f), 0, px(4f)) }
            listOf(Triple("🔋 Ahorro", GREEN, 0), Triple("⚖️ Normal", BLUE, 1), Triple("🚀 Rendimiento", RED, 2)).forEach { (l, c, k) ->
                row.addView(button(l, c, if (c == RED) Color.WHITE else Color.BLACK, true) {
                    if (k == 2) AlertDialog.Builder(this).setTitle("Modo rendimiento").setMessage("La CPU y la GPU se quedarán a su velocidad máxima. El cel se calentará más y gastará más batería. ¿Seguir?")
                        .setPositiveButton("Sí") { _, _ -> applyProfile(k) }.setNegativeButton("No", null).show()
                    else applyProfile(k)
                }, lp(0, -2, 1f).apply { marginEnd = px(6f) })
            }
            box.addView(row)
            box.addView(button("Ajustar velocidad máxima por núcleos…", CARD2, Color.WHITE, true) { tuneDialog() }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(6f) } })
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
                    r.addView(button(l, if (cur == v) GREEN else CARD2, if (cur == v) Color.BLACK else Color.WHITE, true) {
                        toast(if (Tune.setAnim(this, v)) "Animaciones: $l" else "No se pudo cambiar"); show(1) }, lp(0, -2, 1f).apply { marginEnd = px(6f) })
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
        thread { val ok = Tune.profile(k); h.post { toast(if (ok) listOf("Modo ahorro activado", "Velocidad normal de fábrica", "Modo rendimiento activado")[k] else "No se pudo cambiar (tu kernel no lo permite)"); show(1) } }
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
                            thread { val ok = Tune.setMax(p, p.freqs.reversed()[j]); h.post { toast(if (ok) "Listo" else "No se pudo"); show(1) } }
                        }.setNeutralButton("Gobernador…") { _, _ ->
                            AlertDialog.Builder(this).setTitle("Gobernador").setItems(p.govs.toTypedArray()) { _, j -> thread { Tune.setGov(p, p.govs[j]); h.post { show(1) } } }.show()
                        }.show()
                    } else {
                        AlertDialog.Builder(this).setTitle("Velocidad máxima de la GPU").setItems(gf.reversed().map { "${it / 1_000_000} MHz" }.toTypedArray()) { _, j ->
                            thread { val ok = Tune.setGpuMax(gf.reversed()[j]); h.post { toast(if (ok) "Listo" else "No se pudo"); show(1) } }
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
        if (!resumed || tab != 1 || !::cpuChart.isInitialized) return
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
        fun chip(s: String, on: Boolean, run: () -> Unit) = text(s, 13f, if (on) Color.BLACK else Color.WHITE, true).apply {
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
        closeBtn = button("", CARD2, Color.WHITE) { closeBg(selected.toList()) }
        forceBtn = button("", RED, Color.WHITE) { forceStop(selected.toList()) }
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
        row.addView(button("Cerrar", CARD2, Color.WHITE, true) { closeBg(listOf(a.pkg)) }, lp(-2, -2).apply { marginEnd = px(6f) })
        row.addView(button("Forzar", RED, Color.WHITE, true) { forceStop(listOf(a.pkg)) })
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
                if (tab != 3) return@post
                col.removeAllViews()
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
        row.addView(button("Forzar", RED, Color.WHITE, true) { forceStop(listOf(s.pkg)) })
        row.setOnLongClickListener { appMenu(s.pkg); true }
        return row
    }

    // ================================================================ AJUSTES
    private fun settingsTab() {
        val col = column()
        val usage = Sys.hasUsage(this); val acc = Sys.hasAccessibility(this)
        col.addView(card(text((if (usage) "✅ " else "⚠️ ") + "Acceso al uso", 16f, if (usage) GREEN else ORANGE, true),
            text("Necesario para ver qué apps están en segundo plano, sus servicios y el historial.", 14f, SUB),
            button(if (usage) "Abrir ajuste" else "Dar permiso", if (usage) CARD2 else ORANGE, if (usage) Color.WHITE else Color.BLACK, true) { openUsage() }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(8f) } }))
        col.addView(card(text((if (acc) "✅ " else "➖ ") + "Forzar detención automática", 16f, if (acc) GREEN else Color.WHITE, true),
            text("Activa \"Procesos: forzar detención\" en Accesibilidad para que la app presione \"Forzar detención\" por ti. Solo actúa cuando tú lo pides.", 14f, SUB),
            button(if (acc) "Abrir Accesibilidad" else "Activar", CARD2, Color.WHITE, true) { openAccessibility() }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(8f) } }))
        col.addView(card(text((if (Root.available) "✅ " else "➖ ") + "Root", 16f, if (Root.available) GREEN else Color.WHITE, true),
            text(if (Root.available) "Detectado: se muestra la RAM real de cada app y se detienen al instante." else "No detectado. Con root verías la memoria de cada app y se detendrían sin abrir ajustes.", 14f, SUB)))
        col.addView(card(text("Botón rápido \"Liberar RAM\"", 16f, bold = true),
            text("Baja la barra de notificaciones, toca el lápiz para editar los ajustes rápidos y arrastra \"Liberar RAM\" a tus botones.", 14f, SUB)))
        val wl = prefs.whitelist
        val wlBox = card(text("⭐ Lista blanca (nunca se cierran)", 16f, bold = true))
        if (wl.isEmpty()) wlBox.addView(text("Vacía. Mantén presionada una app para agregarla.", 14f, SUB))
        wl.sorted().forEach { p ->
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(6f), 0, 0) }
            r.addView(ImageView(this).apply { setImageDrawable(icon(p)) }, LinearLayout.LayoutParams(px(28f), px(28f)).apply { marginEnd = px(8f) })
            r.addView(text(label(p), 14f), lp(0, -2, 1f))
            r.addView(button("Quitar", CARD2, Color.WHITE, true) { prefs.whitelist = prefs.whitelist - p; show(4) })
            wlBox.addView(r)
        }
        col.addView(wlBox)
        col.addView(card(text("Cómo funciona", 16f, bold = true),
            text("• \"Cerrar\" termina los procesos que la app dejó en segundo plano. Si la app tiene un servicio activo (música, ubicación…), puede volver a abrirse sola.\n" +
                "• \"Forzar detención\" la apaga por completo hasta que la vuelvas a abrir (igual que el botón de Ajustes).\n" +
                "• En Huawei (EMUI), las apps también se controlan en Ajustes → Batería → Inicio de apps. Ahí puedes evitar que se abran solas.\n" +
                "• No detengas apps del sistema que no conozcas: el celular podría fallar hasta reiniciarlo.", 14f, SUB),
            button("Inicio de apps (Huawei)", CARD2, Color.WHITE, true) { openHuaweiStartup() }.apply { layoutParams = lp(-2, -2).apply { topMargin = px(8f) } }))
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
    private var label = ""
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    fun set(value: Float, l: String) { v = value.coerceIn(0f, 1f); label = l; invalidate() }
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); val sw = s * 0.1f
        val r = RectF(sw, sw, s - sw, s - sw)
        p.strokeWidth = sw; p.color = CARD2; c.drawArc(r, 135f, 270f, false, p)
        p.color = if (v > 0.85f) RED else if (v > 0.7f) ORANGE else GREEN; c.drawArc(r, 135f, 270f * v, false, p)
        t.textSize = s * 0.22f; c.drawText(label, s / 2, s / 2 + s * 0.08f, t)
        t.textSize = s * 0.09f; t.color = SUB; c.drawText("usada", s / 2, s / 2 + s * 0.22f, t); t.color = Color.WHITE
    }
}

/** Gráfica de línea con relleno (valores 0..1, o -1..1 si signed). */
class Chart(ctx: Context, private val color: Int, private val signed: Boolean = false) : View(ctx) {
    private var data: List<Float> = emptyList()
    private var label = ""
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * ctx.resources.displayMetrics.density; this.color = color; strokeJoin = Paint.Join.ROUND }
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grid = Paint().apply { this.color = 0x22FFFFFF; strokeWidth = 1f }
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.WHITE; textAlign = Paint.Align.RIGHT; typeface = Typeface.DEFAULT_BOLD; textSize = 13f * ctx.resources.displayMetrics.scaledDensity }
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
