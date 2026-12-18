package com.procesos.monitor

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.ConnectivityManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Calendar
import kotlin.concurrent.thread
import kotlin.math.min

// ================================================================ LOGROS
object Logros {
    class L(val id: String, val icon: String, val name: String, val desc: String, val key: String, val goal: Long)
    val all = listOf(
        L("opt1", "⚡", "Primer impulso", "Optimiza por primera vez", "opt", 1),
        L("opt50", "🚀", "Siempre veloz", "Optimiza 50 veces", "opt", 50),
        L("mb1", "🧹", "Barrendero", "Libera 1 GB de RAM en total", "mb", 1024),
        L("mb10", "🌪️", "Huracán de memoria", "Libera 10 GB de RAM en total", "mb", 10240),
        L("boost", "🎮", "Modo gamer", "Usa el Game Boost 10 veces", "boost", 10),
        L("cpu", "🧠", "Cerebro probado", "Haz la prueba de CPU", "cpu", 1),
        L("gpu", "🎨", "Gráficos al límite", "Haz la prueba de GPU", "gpu", 1),
        L("stress", "🔥", "Sobreviviente", "Termina la prueba de estrés", "stress", 1),
        L("speed", "🌐", "Velocista", "Haz 5 pruebas de Internet", "speed", 5),
        L("junk", "🗑️", "Limpieza profunda", "Borra 1 GB de archivos basura", "junk", 1024),
        L("pad", "🕹️", "Control en mano", "Mapea tu control en un juego", "pad", 1),
        L("haptic", "📳", "Lo sentí", "Activa la vibración de juegos", "haptic", 1),
        L("night", "🌙", "Ojos descansados", "Usa el modo noche", "night", 1),
        L("hw", "🔧", "Técnico", "Prueba el hardware de tu cel", "hw", 1),
        L("battery", "🔋", "Cuidador", "Haz la prueba de batería", "battery", 1))
    private fun p(ctx: Context) = ctx.getSharedPreferences("logros", Context.MODE_PRIVATE)
    fun get(ctx: Context, key: String) = p(ctx).getLong(key, 0)
    fun unlocked(ctx: Context, l: L) = get(ctx, l.key) >= l.goal
    fun add(ctx: Context, key: String, n: Long) {
        if (n <= 0) return
        val before = all.filter { it.key == key && unlocked(ctx, it) }.map { it.id }.toSet()
        p(ctx).edit().putLong(key, get(ctx, key) + n).apply()
        all.filter { it.key == key && unlocked(ctx, it) && it.id !in before }.forEach { l ->
            android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(ctx, "🏆 Logro: ${l.icon} ${l.name}", Toast.LENGTH_LONG).show() }
        }
    }
}

// ================================================================ HISTORIAL DE PRUEBAS
object BenchHistory {
    private fun p(ctx: Context) = ctx.getSharedPreferences("bench", Context.MODE_PRIVATE)
    fun add(ctx: Context, type: String, value: Int, extra: String = "") {
        val a = runCatching { JSONArray(p(ctx).getString("hist", "[]")) }.getOrDefault(JSONArray())
        a.put(JSONObject().put("t", type).put("v", value).put("e", extra).put("d", System.currentTimeMillis()))
        while (a.length() > 120) a.remove(0)
        p(ctx).edit().putString("hist", a.toString()).apply()
    }
    class E(val type: String, val value: Int, val extra: String, val date: Long)
    fun list(ctx: Context): List<E> = runCatching { val a = JSONArray(p(ctx).getString("hist", "[]")); List(a.length()) { val o = a.getJSONObject(it); E(o.getString("t"), o.getInt("v"), o.optString("e"), o.getLong("d")) } }.getOrDefault(emptyList())
}

// ================================================================ AJUSTES AUTOMÁTICOS (servicio)
object Auto {
    fun p(ctx: Context) = ctx.getSharedPreferences("auto", Context.MODE_PRIVATE)
    fun b(ctx: Context, k: String, d: Boolean = false) = p(ctx).getBoolean(k, d)
    fun i(ctx: Context, k: String, d: Int) = p(ctx).getInt(k, d)
    fun set(ctx: Context, k: String, v: Boolean) { p(ctx).edit().putBoolean(k, v).apply(); GameService.sync(ctx) }
    fun set(ctx: Context, k: String, v: Int) { p(ctx).edit().putInt(k, v).apply(); GameService.sync(ctx) }
    /** ¿Algo necesita que el servicio de fondo esté prendido? */
    fun needsService(ctx: Context) = GameStore(ctx).barOn || AudioBoost.anyOn(ctx) || b(ctx, "night") || b(ctx, "charge") || b(ctx, "screenoff") ||
        b(ctx, "cross") || Pad.enabled(ctx) || b(ctx, "datalimit") || b(ctx, "heat", true) && GameStore(ctx).barOn
    fun nightActive(ctx: Context): Boolean {
        if (!b(ctx, "night")) return false
        if (!b(ctx, "nightsched")) return true
        val hNow = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); val from = i(ctx, "nfrom", 21); val to = i(ctx, "nto", 7)
        return if (from <= to) hNow in from until to else hNow >= from || hNow < to
    }
    fun scheduleNightly(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(ctx, 5, Intent(ctx, OptimizeReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(pi)
        if (!b(ctx, "nightly")) return
        val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 3); set(Calendar.MINUTE, 0); if (timeInMillis < System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1) }
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, c.timeInMillis, AlarmManager.INTERVAL_DAY, pi)
    }
}

/** Optimización programada (cada noche) y arranque al encender el cel. */
class OptimizeReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Auto.scheduleNightly(ctx); runCatching { GameService.sync(ctx) }; return
        }
        val pr = goAsync()
        thread { runCatching { val mb = Sys.cleanAll(ctx); Logros.add(ctx, "mb", mb); Auto.p(ctx).edit().putLong("lastAuto", System.currentTimeMillis()).putLong("lastAutoMb", mb).apply() }; pr.finish() }
    }
}

// ================================================================ VISTAS FLOTANTES
/** Filtro de luz azul / modo noche. */
class NightView(ctx: Context) : View(ctx) {
    var level = 40
    override fun onDraw(c: Canvas) { c.drawColor(Color.argb((level * 2.2f).toInt().coerceIn(0, 255), 255, 120, 20)) }
}

/** Mira para juegos de disparos. */
class CrossView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    companion object { val colors = intArrayOf(0xFFFF2D55.toInt(), 0xFF3DFF6E.toInt(), 0xFF22D3FF.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFE53D.toInt(), 0xFFFF3DCB.toInt())
        val names = listOf("Rojo", "Verde", "Azul", "Blanco", "Amarillo", "Rosa"); val styles = listOf("Punto", "Cruz", "Círculo", "Cruz + punto") }
    var style = 3; var color = 0; var size = 50; var ox = 0; var oy = 0
    var inWindow = false   // en la ventana flotante el desplazamiento lo hace la ventana
    fun load(ctx: Context) { val a = Auto.p(ctx); style = a.getInt("cs", 3); color = a.getInt("cc", 0); size = a.getInt("csz", 50); ox = a.getInt("cx", 0); oy = a.getInt("cy", 0); invalidate() }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val cx = width / 2f + (if (inWindow) 0 else ox) * d; val cy = height / 2f + (if (inWindow) 0 else oy) * d; val s = (6 + size / 4f) * d
        val col = colors[color.coerceIn(0, colors.size - 1)]
        // borde oscuro para que se vea en cualquier fondo
        for (pass in 0..1) {
            p.color = if (pass == 0) 0x99000000.toInt() else col; p.strokeWidth = (if (pass == 0) 4.5f else 2.2f) * d
            when (style) {
                0 -> { p.style = Paint.Style.FILL; c.drawCircle(cx, cy, s * 0.22f + (if (pass == 0) d else 0f), p) }
                1, 3 -> { p.style = Paint.Style.STROKE; val g = s * 0.3f
                    c.drawLine(cx - s, cy, cx - g, cy, p); c.drawLine(cx + g, cy, cx + s, cy, p); c.drawLine(cx, cy - s, cx, cy - g, p); c.drawLine(cx, cy + g, cx, cy + s, p)
                    if (style == 3) { p.style = Paint.Style.FILL; c.drawCircle(cx, cy, s * 0.12f + (if (pass == 0) d else 0f), p) } }
                2 -> { p.style = Paint.Style.STROKE; c.drawCircle(cx, cy, s * 0.7f, p); p.style = Paint.Style.FILL; c.drawCircle(cx, cy, s * 0.1f, p) }
            }
        }
    }
}

// ================================================================ WIDGET
class ProcWidget : AppWidgetProvider() {
    companion object {
        const val ACT = "com.procesos.monitor.WIDGET_OPT"
        fun refresh(ctx: Context, msg: String? = null) {
            val am = AppWidgetManager.getInstance(ctx)
            val ids = am.getAppWidgetIds(ComponentName(ctx, ProcWidget::class.java)); if (ids.isEmpty()) return
            val m = Sys.mem(ctx); val b = Sys.battery(ctx)
            val used = ((m.totalMem - m.availMem) * 100 / m.totalMem).toInt()
            val v = RemoteViews(ctx.packageName, R.layout.widget)
            v.setTextViewText(R.id.w_ram, "$used%"); v.setProgressBar(R.id.w_ram_bar, 100, used, false)
            v.setTextViewText(R.id.w_bat, "${b.pct}%"); v.setTextViewText(R.id.w_temp, "${b.tempC.toInt()}°C")
            v.setTextViewText(R.id.w_msg, msg ?: "Libre: ${mb(m.availMem / 1024)}")
            v.setOnClickPendingIntent(R.id.w_btn, PendingIntent.getBroadcast(ctx, 1, Intent(ctx, ProcWidget::class.java).setAction(ACT), PendingIntent.FLAG_IMMUTABLE))
            v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            am.updateAppWidget(ids, v)
        }
    }
    override fun onUpdate(ctx: Context, am: AppWidgetManager, ids: IntArray) = refresh(ctx)
    override fun onReceive(ctx: Context, i: Intent) {
        super.onReceive(ctx, i)
        if (i.action == ACT) {
            refresh(ctx, "Optimizando…")
            val pr = goAsync()
            thread { val mb = runCatching { Sys.cleanAll(ctx) }.getOrDefault(0); Logros.add(ctx, "opt", 1); Logros.add(ctx, "mb", mb); Thread.sleep(600); refresh(ctx, "+$mb MB liberados ✔"); pr.finish() }
        }
    }
}

// ================================================================ LIMPIADOR
object Junk {
    class Cat(val name: String, val icon: String, val desc: String, val files: MutableList<File> = ArrayList()) { val size get() = files.sumOf { it.length() } }
    fun hasAccess(ctx: Context) = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ctx.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
    fun scan(ctx: Context, progress: (String) -> Unit): List<Cat> {
        val root = Environment.getExternalStorageDirectory()
        val apks = Cat("APKs ya instalados o viejos", "📦", "Instaladores que ya no necesitas")
        val thumbs = Cat("Miniaturas", "🖼️", "Vistas previas que el sistema vuelve a crear")
        val tmp = Cat("Temporales y registros", "📄", ".tmp, .log y cachés de apps en tu almacenamiento")
        val empty = Cat("Carpetas vacías", "📁", "Carpetas sin nada adentro")
        val big = Cat("Descargas viejas y pesadas", "⬇️", "Más de 50 MB y más de 30 días en Descargas")
        val dup = Cat("Fotos y videos duplicados", "👯", "Copias exactas (se deja el original)")
        val cache = Cat("Caché de Procesos", "🧽", "La caché de esta app")
        ctx.cacheDir.walkTopDown().filter { it.isFile }.forEach { cache.files.add(it) }
        val old = System.currentTimeMillis() - 30L * 86_400_000
        val bySize = HashMap<Long, MutableList<File>>()
        var n = 0
        root.walkTopDown().onEnter { d -> !(d.name.startsWith(".") && d.name != ".thumbnails") && d.absolutePath != File(root, "Android/obb").absolutePath }.forEach { f ->
            if (++n % 400 == 0) progress(f.parentFile?.name ?: "")
            val nm = f.name.lowercase()
            if (f.isDirectory) {
                if (f != root && f.listFiles()?.isEmpty() == true && !f.absolutePath.contains("/Android/")) empty.files.add(f)
                return@forEach
            }
            when {
                nm.endsWith(".apk") -> apks.files.add(f)
                f.parentFile?.name == ".thumbnails" -> thumbs.files.add(f)
                nm.endsWith(".tmp") || nm.endsWith(".log") || nm.endsWith(".temp") || (f.absolutePath.contains("/Android/data/") && f.absolutePath.contains("/cache/")) -> tmp.files.add(f)
                f.parentFile?.name.equals("Download", true) && f.length() > 50_000_000 && f.lastModified() < old -> big.files.add(f)
            }
            if ((f.absolutePath.contains("/DCIM/") || f.absolutePath.contains("/Pictures/") || f.absolutePath.contains("/WhatsApp/")) && f.length() > 30_000 &&
                (nm.endsWith(".jpg") || nm.endsWith(".jpeg") || nm.endsWith(".png") || nm.endsWith(".mp4") || nm.endsWith(".webp")))
                bySize.getOrPut(f.length()) { ArrayList() }.add(f)
        }
        progress("Buscando duplicados…")
        bySize.values.filter { it.size > 1 }.forEach { group ->
            val seen = HashMap<String, File>()
            group.sortedBy { it.lastModified() }.forEach { f -> val hsh = quickHash(f); if (hsh != null) { if (seen.containsKey(hsh)) dup.files.add(f) else seen[hsh] = f } }
        }
        return listOf(apks, thumbs, tmp, big, dup, empty, cache).filter { it.files.isNotEmpty() }
    }
    private fun quickHash(f: File): String? = runCatching {
        val md = MessageDigest.getInstance("MD5"); f.inputStream().use { s -> val b = ByteArray(65536); val r = s.read(b); if (r > 0) md.update(b, 0, r) }
        md.update(f.length().toString().toByteArray()); md.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()
    fun delete(cats: List<Cat>): Long { var freed = 0L; cats.forEach { c -> c.files.forEach { f -> val l = f.length(); if (runCatching { f.delete() }.getOrDefault(false)) freed += l } }; return freed }
}

// ================================================================ WI-FI
object WifiScan {
    class Net(val ssid: String, val bssid: String, val dbm: Int, val freq: Int, val ch: Int, val width: Int, val std: String, val mine: Boolean)
    fun channel(f: Int) = when { f == 2484 -> 14; f in 2412..2472 -> (f - 2407) / 5; f in 5000..5900 -> (f - 5000) / 5; f in 5925..7125 -> (f - 5950) / 5; else -> 0 }
    @Suppress("DEPRECATION")
    fun scan(ctx: Context): List<Net> {
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        runCatching { wm.startScan() }
        val myB = runCatching { wm.connectionInfo.bssid }.getOrNull()
        return wm.scanResults.map { r ->
            val w = when (r.channelWidth) { ScanResult.CHANNEL_WIDTH_40MHZ -> 40; ScanResult.CHANNEL_WIDTH_80MHZ -> 80; ScanResult.CHANNEL_WIDTH_160MHZ -> 160; else -> 20 }
            val std = if (Build.VERSION.SDK_INT >= 30) when (r.wifiStandard) { 4 -> "Wi-Fi 4"; 5 -> "Wi-Fi 5"; 6 -> if (r.frequency > 5925) "Wi-Fi 6E" else "Wi-Fi 6"; 8 -> "Wi-Fi 7"; else -> "" } else ""
            val ssid = if (Build.VERSION.SDK_INT >= 33) (r.wifiSsid?.toString()?.trim('"') ?: "") else r.SSID
            Net(ssid.ifEmpty { "(oculta)" }, r.BSSID, r.level, r.frequency, channel(r.frequency), w, std, r.BSSID == myB)
        }.sortedByDescending { it.dbm }
    }
    /** Mejor canal de 2.4 GHz (1, 6 u 11) según cuántas redes fuertes hay encima. */
    fun best24(l: List<Net>) = listOf(1, 6, 11).minByOrNull { c -> l.filter { it.freq < 3000 && kotlin.math.abs(it.ch - c) < 5 }.sumOf { (100 + it.dbm).coerceAtLeast(0) } } ?: 6
    fun best5(l: List<Net>) = listOf(36, 40, 44, 48, 149, 153, 157, 161).minByOrNull { c -> l.filter { it.freq in 5000..5900 && kotlin.math.abs(it.ch - c) < it.width / 10 + 2 }.sumOf { (100 + it.dbm).coerceAtLeast(0) } } ?: 36
}

/** Gráfica de canales (campanas como en los analizadores de Wi-Fi). */
class WifiChart(ctx: Context) : View(ctx) {
    var nets: List<WifiScan.Net> = emptyList(); var band5 = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9DB0CF.toInt(); textAlign = Paint.Align.CENTER }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val d = resources.displayMetrics.density
        p.style = Paint.Style.FILL; p.color = 0xFF0A1020.toInt(); c.drawRoundRect(0f, 0f, w, h, 24f, 24f, p)
        val lo = if (band5) 32 else -1; val hi = if (band5) 170 else 15
        fun x(ch: Float) = 10 * d + (ch - lo) / (hi - lo) * (w - 20 * d)
        val base = h - 22 * d
        t.textSize = 10 * d
        (if (band5) listOf(36, 52, 100, 120, 149, 165) else (1..13).toList()).forEach { c.drawText("$it", x(it.toFloat()), h - 6 * d, t) }
        val list = nets.filter { if (band5) it.freq in 5000..5900 else it.freq < 3000 }
        list.forEachIndexed { i, n ->
            val col = if (n.mine) 0xFF3DFFA8.toInt() else Color.HSVToColor(floatArrayOf((i * 47f) % 360, 0.7f, 1f))
            val span = n.width / 5f / 2f + (if (band5) 0f else 2f)
            val top = base - (base - 12 * d) * ((n.dbm + 100).coerceIn(0, 70) / 70f)
            val path = android.graphics.Path(); path.moveTo(x(n.ch - span), base)
            path.cubicTo(x(n.ch - span * 0.6f), top, x(n.ch + span * 0.6f), top, x(n.ch + span), base)
            p.style = Paint.Style.FILL; p.color = (col and 0x00FFFFFF) or 0x30000000; c.drawPath(path, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = (if (n.mine) 3f else 1.6f) * d; p.color = col; c.drawPath(path, p)
            if (i < 8 || n.mine) { t.color = col; c.drawText(n.ssid.take(12), x(n.ch.toFloat()), top + (top - base) * 0.04f - 3 * d, t); t.color = 0xFF9DB0CF.toInt() }
        }
    }
}

// ================================================================ DATOS MÓVILES
object DataUse {
    fun monthStart(): Long = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
    fun dayStart(): Long = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
    /** Bytes por UID para un tipo de red (móvil o Wi-Fi). */
    fun perUid(ctx: Context, type: Int, from: Long): Map<Int, Long> {
        val nsm = ctx.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
        val out = HashMap<Int, Long>()
        runCatching {
            @Suppress("DEPRECATION") val st = nsm.querySummary(type, null, from, System.currentTimeMillis())
            val b = NetworkStats.Bucket()
            while (st.hasNextBucket()) { st.getNextBucket(b); out[b.uid] = (out[b.uid] ?: 0) + b.rxBytes + b.txBytes }
            st.close()
        }
        return out
    }
    fun total(ctx: Context, type: Int, from: Long): Long = runCatching {
        val nsm = ctx.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
        @Suppress("DEPRECATION") val b = nsm.querySummaryForDevice(type, null, from, System.currentTimeMillis()); b.rxBytes + b.txBytes
    }.getOrDefault(0L)
    const val MOBILE = ConnectivityManager.TYPE_MOBILE
    @Suppress("DEPRECATION") const val WIFI = ConnectivityManager.TYPE_WIFI
    fun names(ctx: Context, uid: Int): Pair<String, String?> {
        val pm = ctx.packageManager
        val pk = pm.getPackagesForUid(uid)?.firstOrNull()
        return when { uid == android.os.Process.SYSTEM_UID || uid == 0 -> "Sistema Android" to null; uid == -5 -> "Anclaje (hotspot)" to null; uid == -4 -> "Apps desinstaladas" to null
            pk == null -> "UID $uid" to null; else -> (runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pk, 0)).toString() }.getOrDefault(pk)) to pk }
    }
}

/** Perfil por juego: brillo y volumen que se ponen solos al abrirlo. */
object GameProfile {
    private fun p(ctx: Context) = ctx.getSharedPreferences("perfil", Context.MODE_PRIVATE)
    fun has(ctx: Context, pkg: String) = p(ctx).contains("b_$pkg")
    fun save(ctx: Context, pkg: String) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val br = runCatching { android.provider.Settings.System.getInt(ctx.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(-1)
        p(ctx).edit().putInt("b_$pkg", br).putInt("v_$pkg", am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)).putInt("g_$pkg", AudioBoost.gain(ctx)).putInt("s_$pkg", ColorFx.sat(ctx)).putInt("c_$pkg", ColorFx.con(ctx)).apply()
    }
    fun clear(ctx: Context, pkg: String) = p(ctx).edit().remove("b_$pkg").remove("v_$pkg").remove("g_$pkg").apply()
    /** Aplica y devuelve los valores anteriores para restaurarlos al salir. */
    fun apply(ctx: Context, pkg: String): IntArray? {
        if (!has(ctx, pkg)) return null
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val cr = ctx.contentResolver
        val old = intArrayOf(runCatching { android.provider.Settings.System.getInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(-1),
            runCatching { android.provider.Settings.System.getInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE) }.getOrDefault(0),
            am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC), AudioBoost.gain(ctx), ColorFx.sat(ctx), ColorFx.con(ctx))
        val b = p(ctx).getInt("b_$pkg", -1)
        if (b >= 0 && android.provider.Settings.System.canWrite(ctx)) runCatching { android.provider.Settings.System.putInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, 0); android.provider.Settings.System.putInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS, b) }
        runCatching { am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, p(ctx).getInt("v_$pkg", old[2]), 0) }
        AudioBoost.setGain(ctx, p(ctx).getInt("g_$pkg", old[3]))
        if (Shell.available() && p(ctx).contains("s_$pkg")) ColorFx.set(ctx, p(ctx).getInt("s_$pkg", 100), p(ctx).getInt("c_$pkg", 100))
        return old
    }
    fun restore(ctx: Context, old: IntArray) {
        val cr = ctx.contentResolver
        if (old[0] >= 0 && android.provider.Settings.System.canWrite(ctx)) runCatching { android.provider.Settings.System.putInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS, old[0]); android.provider.Settings.System.putInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, old[1]) }
        runCatching { (ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager).setStreamVolume(android.media.AudioManager.STREAM_MUSIC, old[2], 0) }
        AudioBoost.setGain(ctx, old[3])
        if (old.size > 5 && Shell.available() && (old[4] != ColorFx.sat(ctx) || old[5] != ColorFx.con(ctx))) ColorFx.set(ctx, old[4], old[5])
    }
}
