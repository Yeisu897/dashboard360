package com.procesos.monitor

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.sin

/** Prueba de velocidad de Internet (servidores de Cloudflare) y comparación con 2G–6G. */
class SpeedActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private val dp get() = resources.displayMetrics.density
    private fun px(v: Float) = (v * dp).toInt()
    private lateinit var meter: Speedo
    private lateinit var phase: TextView
    private lateinit var pingT: TextView
    private lateinit var downT: TextView
    private lateinit var upT: TextView
    private lateinit var netT: TextView
    private lateinit var startB: TextView
    private lateinit var genBox: LinearLayout
    private lateinit var histBox: LinearLayout
    private val running = AtomicBoolean(false)
    private var lastDown = -1.0

    private val BG = 0xFF0E1420.toInt(); private val CARD = 0xFF182234.toInt(); private val SUB = 0xFF9AA7BD.toInt()
    private val GREEN = 0xFF3DDC84.toInt(); private val BLUE = 0xFF5AA9FF.toInt(); private val ORANGE = 0xFFFFA43D.toInt()

    private fun round(c: Int, r: Float = 16f) = GradientDrawable().apply { setColor(c); cornerRadius = r * dp }
    private fun text(s: String, size: Float = 15f, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply { text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD }
    private fun card(vararg v: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = round(CARD, 18f); setPadding(px(16f), px(14f), px(16f), px(14f))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(px(14f), px(6f), px(14f), px(6f)) }; v.forEach { addView(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG; window.navigationBarColor = BG
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG); setPadding(0, px(10f), 0, px(20f)) }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(14f), px(6f), px(14f), px(6f)) }
        head.addView(text("←", 24f, bold = true).apply { setPadding(px(6f), 0, px(14f), 0); setOnClickListener { finish() } })
        head.addView(text("Prueba de velocidad", 22f, bold = true))
        col.addView(head)
        netT = text("", 14f, SUB).apply { setPadding(px(20f), 0, px(20f), px(4f)) }
        col.addView(netT)
        meter = Speedo(this)
        col.addView(meter, LinearLayout.LayoutParams(-1, px(260f)))
        phase = text("Listo para empezar", 15f, SUB).apply { gravity = Gravity.CENTER }
        col.addView(phase, LinearLayout.LayoutParams(-1, -2))
        val res = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(px(10f), px(10f), px(10f), 0) }
        fun stat(label: String, color: Int): TextView {
            val v = text("—", 22f, color, true).apply { gravity = Gravity.CENTER }
            val b = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = round(CARD, 16f); setPadding(0, px(10f), 0, px(10f)) }
            b.addView(text(label, 13f, SUB).apply { gravity = Gravity.CENTER }); b.addView(v)
            res.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(px(4f), 0, px(4f), 0) })
            return v
        }
        pingT = stat("Ping", ORANGE); downT = stat("↓ Bajada Mbps", GREEN); upT = stat("↑ Subida Mbps", BLUE)
        col.addView(res)
        startB = text("INICIAR", 18f, Color.BLACK, true).apply {
            gravity = Gravity.CENTER; background = round(GREEN, 30f); setPadding(0, px(14f), 0, px(14f)); setOnClickListener { start() }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(px(60f), px(16f), px(60f), px(8f)) }
        }
        col.addView(startB)
        genBox = card(text("¿A qué red equivale?", 17f, bold = true))
        col.addView(genBox)
        histBox = card(text("Pruebas anteriores", 17f, bold = true))
        col.addView(histBox)
        setContentView(ScrollView(this).apply { addView(col); setBackgroundColor(BG) })
        drawGens(-1.0); drawHistory(); netT.text = netLabel()
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) { netT.text = netLabel() }
    override fun onDestroy() { running.set(false); super.onDestroy() }

    // ---------------------------------------------------------------- qué red es
    private fun cellular(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    }
    private fun netLabel(): String = runCatching {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Sin conexión a Internet"
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> SysInfo.wifiGen(this)?.let { "Conectado por ${it.first} · banda ${it.second} · enlace ${it.third} Mbps" } ?: "Conectado por Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Datos móviles · " + cellGen()
            else -> "Conectado"
        }
    }.getOrDefault("Conectado")

    private fun cellGen(): String {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return "toca Permitir para ver si es 3G/4G/5G"
        val tm = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        return when (runCatching { tm.dataNetworkType }.getOrDefault(0)) {
            TelephonyManager.NETWORK_TYPE_GPRS -> "2G (GPRS)"; TelephonyManager.NETWORK_TYPE_EDGE -> "2G (EDGE)"
            TelephonyManager.NETWORK_TYPE_CDMA, TelephonyManager.NETWORK_TYPE_1xRTT, TelephonyManager.NETWORK_TYPE_IDEN, TelephonyManager.NETWORK_TYPE_GSM -> "2G"
            TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_EVDO_0, TelephonyManager.NETWORK_TYPE_EVDO_A, TelephonyManager.NETWORK_TYPE_EVDO_B,
            TelephonyManager.NETWORK_TYPE_TD_SCDMA, TelephonyManager.NETWORK_TYPE_EHRPD -> "3G"
            TelephonyManager.NETWORK_TYPE_HSDPA, TelephonyManager.NETWORK_TYPE_HSUPA, TelephonyManager.NETWORK_TYPE_HSPA -> "3G (HSPA)"
            TelephonyManager.NETWORK_TYPE_HSPAP -> "3G+ (HSPA+)"
            TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
            TelephonyManager.NETWORK_TYPE_NR -> "5G"
            TelephonyManager.NETWORK_TYPE_IWLAN -> "Wi-Fi del operador"
            else -> "red desconocida"
        }
    }

    // ---------------------------------------------------------------- la prueba
    private fun start() {
        if (running.get()) { running.set(false); return }
        if (cellular()) {
            AlertDialog.Builder(this).setTitle("Estás con datos móviles").setMessage("La prueba puede gastar entre 20 y 150 MB de tus datos, según qué tan rápida sea tu red. ¿Seguir?")
                .setPositiveButton("Sí, probar") { _, _ -> run() }.setNegativeButton("Cancelar", null).show()
        } else run()
    }

    private fun run() {
        running.set(true); startB.text = "DETENER"; startB.background = round(0xFFFF5A5A.toInt(), 30f)
        pingT.text = "—"; downT.text = "—"; upT.text = "—"; netT.text = netLabel()
        thread {
            val cell = cellular()
            // 1. ping
            ui { phase.text = "Midiendo ping…"; meter.set(0.0, "ping") }
            val times = ArrayList<Long>()
            repeat(8) {
                if (!running.get()) return@repeat
                runCatching {
                    val t0 = System.nanoTime()
                    val c = URL("https://speed.cloudflare.com/__down?bytes=0").openConnection() as HttpURLConnection
                    c.connectTimeout = 5000; c.readTimeout = 5000; c.useCaches = false
                    c.inputStream.use { it.read() }; c.disconnect()
                    times.add((System.nanoTime() - t0) / 1_000_000)
                }
            }
            if (times.isEmpty()) { ui { phase.text = "No hay conexión con el servidor de prueba 😕"; finishRun() }; return@thread }
            val sorted = times.sorted(); val ping = sorted[sorted.size / 3]
            val jitter = times.zipWithNext { a, b -> kotlin.math.abs(a - b) }.average().toLong()
            ui { pingT.text = "$ping ms"; phase.text = "Ping $ping ms · variación $jitter ms" }
            // 2. bajada
            val down = measure(true, if (cell) 120_000_000L else 600_000_000L)
            ui { downT.text = fmt(down); lastDown = down; drawGens(down) }
            // 3. subida
            val up = if (running.get()) measure(false, if (cell) 30_000_000L else 150_000_000L) else 0.0
            ui {
                upT.text = fmt(up); meter.set(down, "↓ ${fmt(down)} Mbps")
                phase.text = if (onWifi) "Listo · ${fmt(down)} Mbps por Wi-Fi" else "Listo · equivale a ${genFor(down)}"
                save(ping, down, up); drawHistory(); finishRun()
            }
        }
    }

    private fun finishRun() { running.set(false); startB.text = "PROBAR DE NUEVO"; startB.background = round(GREEN, 30f) }
    private fun ui(r: () -> Unit) = h.post(r)
    private fun fmt(v: Double) = if (v >= 100) "${v.toInt()}" else String.format("%.1f", v)

    /** Mide bajada o subida con 4 conexiones durante unos 8 segundos. Devuelve Mbps. */
    private fun measure(download: Boolean, cap: Long): Double {
        val bytes = AtomicLong(0); val stop = AtomicBoolean(false)
        val dur = 8000L; val warm = 1200L
        ui { phase.text = if (download) "Midiendo bajada…" else "Midiendo subida…" }
        val chunk = ByteArray(256 * 1024).also { java.util.Random().nextBytes(it) }
        val workers = (0 until 4).map {
            thread {
                while (!stop.get() && running.get() && bytes.get() < cap) {
                    runCatching {
                        if (download) {
                            val c = URL("https://speed.cloudflare.com/__down?bytes=25000000").openConnection() as HttpURLConnection
                            c.connectTimeout = 6000; c.readTimeout = 6000; c.useCaches = false
                            c.inputStream.use { ins -> val buf = ByteArray(64 * 1024); while (!stop.get() && running.get()) { val n = ins.read(buf); if (n < 0) break; bytes.addAndGet(n.toLong()) } }
                            c.disconnect()
                        } else {
                            val size = 4 * 1024 * 1024
                            val c = URL("https://speed.cloudflare.com/__up").openConnection() as HttpURLConnection
                            c.doOutput = true; c.requestMethod = "POST"; c.connectTimeout = 6000; c.readTimeout = 10000
                            c.setFixedLengthStreamingMode(size); c.setRequestProperty("Content-Type", "application/octet-stream")
                            c.outputStream.use { o -> var sent = 0; while (sent < size && !stop.get() && running.get()) { val n = min(chunk.size, size - sent); o.write(chunk, 0, n); sent += n; bytes.addAndGet(n.toLong()) } }
                            runCatching { c.inputStream.use { it.readBytes() } }; c.disconnect()
                        }
                    }
                }
            }
        }
        val t0 = System.currentTimeMillis(); var warmBytes = 0L; var lastB = 0L; var lastT = t0; var ema = 0.0
        while (System.currentTimeMillis() - t0 < dur && running.get() && bytes.get() < cap) {
            Thread.sleep(200)
            val now = System.currentTimeMillis(); val b = bytes.get()
            val inst = (b - lastB) * 8.0 / ((now - lastT).coerceAtLeast(1) / 1000.0) / 1_000_000
            ema = if (ema == 0.0) inst else ema * 0.7 + inst * 0.3
            lastB = b; lastT = now
            if (now - t0 < warm) warmBytes = b
            val e = ema
            ui { meter.set(e, if (download) "↓ Mbps" else "↑ Mbps") }
        }
        val elapsed = System.currentTimeMillis() - t0
        stop.set(true); workers.forEach { runCatching { it.join(1500) } }
        val useful = bytes.get() - warmBytes; val secs = (elapsed - warm).coerceAtLeast(500) / 1000.0
        return (useful * 8 / secs / 1_000_000).coerceAtLeast(0.0)
    }

    // ---------------------------------------------------------------- comparación 2G–6G
    private data class Gen(val name: String, val range: String, val lo: Double, val hi: Double, val note: String, val color: Int)
    private val cellGens = listOf(
        Gen("2G", "0.05 – 0.3 Mbps", 0.0, 0.3, "Llamadas, SMS y mensajes de texto", 0xFF8E8E93.toInt()),
        Gen("3G", "0.3 – 10 Mbps", 0.3, 10.0, "Redes sociales, música, video en baja calidad", 0xFFFFA43D.toInt()),
        Gen("4G", "10 – 150 Mbps", 10.0, 150.0, "Video HD, videollamadas, juegos en línea", 0xFF3DDC84.toInt()),
        Gen("5G", "150 – 2,000 Mbps", 150.0, 1e9, "Video 4K, descargas de juegos en segundos", 0xFF5AA9FF.toInt())
    )
    // velocidades reales típicas en un celular (no las de la caja del router)
    private val wifiGens = listOf(
        Gen("Wi-Fi 4", "hasta ~150 Mbps · 2009", 0.0, 150.0, "802.11n · 2.4 y 5 GHz", 0xFF8E8E93.toInt()),
        Gen("Wi-Fi 5", "hasta ~600 Mbps · 2014", 150.0, 600.0, "802.11ac · solo 5 GHz", 0xFFFFA43D.toInt()),
        Gen("Wi-Fi 6", "hasta ~1,200 Mbps · 2019", 600.0, 1200.0, "802.11ax · más rápido con muchos aparatos conectados", 0xFF3DDC84.toInt()),
        Gen("Wi-Fi 6E", "hasta ~1,500 Mbps · 2021", 1200.0, 1500.0, "Wi-Fi 6 en la nueva banda de 6 GHz, con menos interferencia", 0xFF5AA9FF.toInt()),
        Gen("Wi-Fi 7", "hasta ~3,000+ Mbps · 2024", 1500.0, 1e9, "802.11be · el más nuevo", 0xFFB37CFF.toInt())
    )
    private var onWifi = false
    private val gens get() = if (onWifi) wifiGens else cellGens
    private fun genFor(m: Double) = gens.firstOrNull { m < it.hi }?.name ?: gens.last().name

    private fun drawGens(m: Double) {
        onWifi = runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }.getOrDefault(false)
        while (genBox.childCount > 1) genBox.removeViewAt(1)
        (genBox.getChildAt(0) as TextView).text = if (onWifi) "Generaciones de Wi-Fi" else "¿A qué red celular equivale?"
        val wg = if (onWifi) SysInfo.wifiGen(this) else null
        if (onWifi) {
            genBox.addView(text(wg?.let { "Tu Wi-Fi: ${it.first} en ${it.second} (enlace de ${it.third} Mbps)" } ?: "Tu Wi-Fi: no se pudo saber la versión", 14f, GREEN, true).apply { setPadding(0, px(4f), 0, px(2f)) })
            if (m >= 0) {
                val top = wifiGens.firstOrNull { it.name == wg?.first }?.hi ?: 0.0
                val nota = if (top in 1.0..1e8 && m < top * 0.3) "Tu Wi-Fi aguanta mucho más: lo que te limita es tu plan de Internet o el módem." else if (m < 30) "Algo lenta: acércate al módem o usa la banda de 5 GHz." else "¡Buena velocidad!"
                genBox.addView(text("Tu Internet dio ${fmt(m)} Mbps. $nota", 13.5f, SUB).apply { setPadding(0, px(2f), 0, px(6f)) })
            }
        } else if (m >= 0) genBox.addView(text("Tu bajada de ${fmt(m)} Mbps equivale a ${genFor(m)}", 14f, GREEN, true).apply { setPadding(0, px(4f), 0, px(6f)) })
        for (g in gens) {
            val on = if (onWifi) wg?.first == g.name else m >= 0 && genFor(m) == g.name
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(10f), px(10f), px(10f), px(10f))
                background = round(if (on) 0xFF22304A.toInt() else 0x00000000, 14f)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(4f) }
            }
            row.addView(text(g.name, if (onWifi) 15f else 20f, g.color, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(px(if (onWifi) 76f else 54f), -2))
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            info.addView(text(g.range, 14f, Color.WHITE, true)); info.addView(text(g.note, 12.5f, SUB))
            row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            if (on) row.addView(text(if (onWifi) "← TU WI-FI" else "← TÚ", 13f, GREEN, true))
            genBox.addView(row)
        }
    }

    // ---------------------------------------------------------------- historial
    private fun save(ping: Long, down: Double, up: Double) {
        val sp = getSharedPreferences("procesos", Context.MODE_PRIVATE)
        val line = "${System.currentTimeMillis()}|$ping|$down|$up|${netLabel()}"
        val old = sp.getString("speed", "")!!.split("\n").filter { it.isNotBlank() }
        sp.edit().putString("speed", (listOf(line) + old).take(15).joinToString("\n")).apply()
        Logros.add(this, "speed", 1)
    }
    private fun drawHistory() {
        while (histBox.childCount > 1) histBox.removeViewAt(1)
        val l = getSharedPreferences("procesos", Context.MODE_PRIVATE).getString("speed", "")!!.split("\n").filter { it.isNotBlank() }
        if (l.isEmpty()) { histBox.addView(text("Todavía no hay pruebas.", 14f, SUB)); return }
        val f = SimpleDateFormat("d MMM HH:mm", Locale("es"))
        l.forEach { s ->
            val p = s.split("|"); if (p.size < 5) return@forEach
            val d = p[2].toDoubleOrNull() ?: 0.0
            histBox.addView(text("${f.format(Date(p[0].toLong()))} · ${p[4]}\n↓ ${fmt(d)}  ↑ ${fmt(p[3].toDoubleOrNull() ?: 0.0)} Mbps · ping ${p[1]} ms", 13f, Color.WHITE).apply { setPadding(0, px(6f), 0, px(6f)) })
        }
    }
}

/** Velocímetro con escala logarítmica de 0.1 a 1000 Mbps. */
class Speedo(ctx: Context) : View(ctx) {
    private var v = 0.0
    private var shown = 0.0
    private var label = ""
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val ticks = listOf(0.1, 1.0, 10.0, 100.0, 1000.0)
    fun set(value: Double, l: String) { v = value; label = l; invalidate() }
    private fun frac(x: Double) = ((log10(x.coerceAtLeast(0.1)) + 1) / 4).coerceIn(0.0, 1.0).toFloat()
    override fun onDraw(c: Canvas) {
        shown += (v - shown) * 0.25
        val w = width.toFloat(); val h = height.toFloat(); val r = min(w * 0.4f, h * 0.48f)
        val cx = w / 2; val cy = h * 0.58f
        val rect = RectF(cx - r, cy - r, cx + r, cy + r)
        arc.strokeWidth = r * 0.12f; arc.color = 0xFF22304A.toInt(); c.drawArc(rect, 150f, 240f, false, arc)
        val f = frac(shown)
        arc.shader = android.graphics.SweepGradient(cx, cy, intArrayOf(0xFF8E8E93.toInt(), 0xFFFFA43D.toInt(), 0xFF3DDC84.toInt(), 0xFF5AA9FF.toInt(), 0xFFB37CFF.toInt(), 0xFF8E8E93.toInt()), floatArrayOf(0f, 0.2f, 0.35f, 0.5f, 0.66f, 1f))
        c.save(); c.rotate(140f, cx, cy); c.drawArc(rect, 10f, 240f * f, false, arc); c.restore(); arc.shader = null
        t.textSize = r * 0.1f; t.color = 0xFF9AA7BD.toInt()
        for (k in ticks) {
            val a = Math.toRadians((150 + 240 * frac(k)).toDouble())
            c.drawText(if (k < 1) "0.1" else k.toInt().toString(), cx + (r * 0.75f * cos(a)).toFloat(), cy + (r * 0.75f * sin(a)).toFloat() + t.textSize / 3, t)
        }
        val a = Math.toRadians((150 + 240 * f).toDouble())
        arc.strokeWidth = r * 0.035f; arc.color = Color.WHITE
        c.drawLine(cx, cy, cx + (r * 0.62f * cos(a)).toFloat(), cy + (r * 0.62f * sin(a)).toFloat(), arc)
        t.color = Color.WHITE; t.textSize = r * 0.3f
        c.drawText(if (shown >= 100) "${shown.toInt()}" else String.format("%.1f", shown), cx, cy + r * 0.45f, t)
        t.textSize = r * 0.11f; t.color = 0xFF9AA7BD.toInt(); c.drawText(label, cx, cy + r * 0.62f, t)
        if (kotlin.math.abs(v - shown) > 0.01) postInvalidateOnAnimation()
    }
}
