package com.procesos.monitor

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.max

/** Una app instalada con lo que sabemos de ella. */
class AppItem(
    val pkg: String,
    val label: String,
    val icon: Drawable,
    val system: Boolean,
    val stopped: Boolean,       // Android la marca como detenida (no corre nada)
    val lastUsed: Long,         // última vez en primer plano (ms), 0 si no se sabe
    val fgToday: Long,          // tiempo en pantalla en las últimas 24 h (ms)
    val service: Boolean,       // tiene un servicio activo en segundo plano
    val foreground: Boolean,    // está abierta ahora mismo
    var rssKb: Long = -1        // memoria real (solo con root)
) {
    val recent get() = lastUsed > 0 && System.currentTimeMillis() - lastUsed < TimeUnit.HOURS.toMillis(3)
    fun status(): String = when {
        foreground -> "Abierta ahora"
        service -> "Servicio en segundo plano"
        stopped -> "Detenida"
        recent -> "En memoria · usada " + ago(lastUsed)
        lastUsed > 0 -> "Puede ejecutarse · usada " + ago(lastUsed)
        else -> "Puede ejecutarse"
    }
}

fun ago(t: Long): String {
    val m = (System.currentTimeMillis() - t) / 60000
    return when { m < 1 -> "hace un momento"; m < 60 -> "hace $m min"; m < 1440 -> "hace ${m / 60} h"; else -> "hace ${m / 1440} d" }
}

fun mb(kb: Long) = if (kb >= 1024 * 1024) String.format("%.1f GB", kb / 1048576.0) else "${kb / 1024} MB"

object Sys {
    // ---------------------------------------------------------------- permisos
    fun hasUsage(ctx: Context): Boolean {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun hasAccessibility(ctx: Context): Boolean {
        val on = android.provider.Settings.Secure.getString(ctx.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return on.contains(ctx.packageName + "/") && StopService.instance != null
    }

    // ---------------------------------------------------------------- memoria, CPU, batería
    fun mem(ctx: Context): ActivityManager.MemoryInfo {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    }

    /** Frecuencia actual y máxima de cada núcleo (MHz). Puede venir vacío si el sistema no deja leerlo. */
    fun cpu(): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        for (i in 0 until Runtime.getRuntime().availableProcessors()) {
            val cur = read("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")?.toIntOrNull()
            val max = read("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")?.toIntOrNull()
            out.add((cur ?: 0) / 1000 to (max ?: 0) / 1000)
        }
        return out
    }

    private fun read(p: String): String? = runCatching { File(p).readText().trim() }.getOrNull()

    class Battery(val pct: Int, val tempC: Float, val volts: Float, val charging: Boolean, val health: String)
    fun battery(ctx: Context): Battery {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val sc = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val h = when (i?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Buena"; BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Muy caliente"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dañada"; BatteryManager.BATTERY_HEALTH_COLD -> "Fría"; else -> "—"
        }
        return Battery(if (lvl >= 0) lvl * 100 / sc else -1, (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f,
            (i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000f,
            st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL, h)
    }

    fun storage(): Pair<Long, Long> {
        val s = StatFs(Environment.getDataDirectory().path)
        return s.totalBytes to s.availableBytes
    }

    fun uptime(): String {
        val m = SystemClock.elapsedRealtime() / 60000
        return if (m >= 1440) "${m / 1440} d ${(m % 1440) / 60} h" else "${m / 60} h ${m % 60} min"
    }

    // ---------------------------------------------------------------- apps
    fun apps(ctx: Context, showSystem: Boolean): List<AppItem> {
        val pm = ctx.packageManager
        val now = System.currentTimeMillis()
        val last = HashMap<String, Long>(); val fg = HashMap<String, Long>()
        val services = HashSet<String>(); var top: String? = null
        if (hasUsage(ctx)) {
            val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            runCatching {
                usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - TimeUnit.DAYS.toMillis(2), now)?.forEach { u ->
                    if (u.lastTimeUsed > (last[u.packageName] ?: 0)) last[u.packageName] = u.lastTimeUsed
                    if (u.lastTimeUsed > now - TimeUnit.DAYS.toMillis(1)) fg[u.packageName] = (fg[u.packageName] ?: 0) + u.totalTimeInForeground
                }
            }
            // eventos: qué servicios en primer plano siguen activos y qué app está abierta
            runCatching {
                val ev = usm.queryEvents(now - TimeUnit.HOURS.toMillis(12), now)
                val e = UsageEvents.Event()
                val active = HashSet<String>()
                while (ev.hasNextEvent()) {
                    ev.getNextEvent(e)
                    val key = e.packageName + "/" + (e.className ?: "")
                    when (e.eventType) {
                        UsageEvents.Event.ACTIVITY_RESUMED -> top = e.packageName
                        UsageEvents.Event.ACTIVITY_PAUSED -> if (top == e.packageName) top = null
                        19 -> active.add(key)      // FOREGROUND_SERVICE_START (Android 10+)
                        20 -> active.remove(key)   // FOREGROUND_SERVICE_STOP
                    }
                }
                active.forEach { services.add(it.substringBefore('/')) }
            }
        }
        val out = ArrayList<AppItem>()
        @Suppress("DEPRECATION")
        for (ai in pm.getInstalledApplications(0)) {
            if (ai.packageName == ctx.packageName) continue
            val sys = ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            val launchable = pm.getLaunchIntentForPackage(ai.packageName) != null
            if (sys && !showSystem && !(launchable && (last.containsKey(ai.packageName) || services.contains(ai.packageName)))) continue
            if (!sys && !launchable && !services.contains(ai.packageName) && !showSystem) continue
            out.add(AppItem(ai.packageName, runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(ai.packageName),
                runCatching { pm.getApplicationIcon(ai) }.getOrElse { pm.defaultActivityIcon }, sys,
                ai.flags and ApplicationInfo.FLAG_STOPPED != 0, last[ai.packageName] ?: 0, fg[ai.packageName] ?: 0,
                services.contains(ai.packageName), top == ai.packageName))
        }
        Root.memByPackage()?.let { m -> out.forEach { a -> a.rssKb = m[a.pkg] ?: -1 } }
        return out.sortedWith(compareByDescending<AppItem> { it.foreground }.thenByDescending { it.service }.thenByDescending { !it.stopped && it.recent }
            .thenByDescending { it.rssKb }.thenByDescending { it.lastUsed }.thenBy { it.label.lowercase() })
    }

    // ---------------------------------------------------------------- historial de segundo plano
    class Hist(val pkg: String, val time: Long, val what: String, val kind: Int)   // kind: 0 a segundo plano, 1 servicio inició, 2 servicio terminó
    class BgSummary(val pkg: String, val lastBg: Long, val lastService: Long, val serviceToday: Long)

    /** Eventos de las últimas 24 h: apps que pasaron a segundo plano y servicios que arrancaron o terminaron (lo más nuevo primero). */
    fun history(ctx: Context): Pair<List<Hist>, List<BgSummary>> {
        if (!hasUsage(ctx)) return emptyList<Hist>() to emptyList()
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val out = ArrayList<Hist>()
        val lastBg = HashMap<String, Long>(); val lastSvc = HashMap<String, Long>()
        runCatching {
            val ev = usm.queryEvents(now - TimeUnit.DAYS.toMillis(1), now)
            val e = UsageEvents.Event()
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e)
                if (e.packageName == ctx.packageName) continue
                when (e.eventType) {
                    UsageEvents.Event.ACTIVITY_PAUSED, 23 -> {
                        val prev = out.lastOrNull()
                        if (prev != null && prev.pkg == e.packageName && prev.kind == 0 && e.timeStamp - prev.time < 5000) continue
                        out.add(Hist(e.packageName, e.timeStamp, "Pasó a segundo plano", 0)); lastBg[e.packageName] = e.timeStamp
                    }
                    19 -> {
                        val prev = out.lastOrNull()
                        if (prev != null && prev.pkg == e.packageName && prev.kind == 1 && e.timeStamp - prev.time < 3000) continue
                        out.add(Hist(e.packageName, e.timeStamp, "Inició un servicio en segundo plano", 1)); lastSvc[e.packageName] = e.timeStamp
                    }
                    20 -> {
                        val prev = out.lastOrNull()
                        if (prev != null && prev.pkg == e.packageName && prev.kind == 2 && e.timeStamp - prev.time < 3000) continue
                        out.add(Hist(e.packageName, e.timeStamp, "Terminó su servicio en segundo plano", 2))
                    }
                }
            }
        }
        val svcToday = HashMap<String, Long>()
        if (Build.VERSION.SDK_INT >= 29) runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - TimeUnit.DAYS.toMillis(1), now)?.forEach { u ->
                if (u.totalTimeForegroundServiceUsed > 0) svcToday[u.packageName] = (svcToday[u.packageName] ?: 0) + u.totalTimeForegroundServiceUsed
                if (u.lastTimeForegroundServiceUsed > (lastSvc[u.packageName] ?: 0) && u.lastTimeForegroundServiceUsed > now - TimeUnit.DAYS.toMillis(1)) lastSvc[u.packageName] = u.lastTimeForegroundServiceUsed
            }
        }
        val pkgs = (lastBg.keys + lastSvc.keys).toSet()
        val sum = pkgs.map { BgSummary(it, lastBg[it] ?: 0, lastSvc[it] ?: 0, svcToday[it] ?: 0) }
            .sortedByDescending { max(it.lastBg, it.lastService) }
        return out.reversed().take(400) to sum
    }

    /** Cierra los procesos en segundo plano de una app (lo que Android permite sin root). */
    fun killBg(ctx: Context, pkg: String) {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        runCatching { am.killBackgroundProcesses(pkg) }
    }

    /** Cierra en segundo plano todas las apps (menos la lista blanca). Devuelve los MB que se liberaron. */
    fun cleanAll(ctx: Context): Long {
        val before = mem(ctx).availMem
        val keep = Prefs(ctx).whitelist
        @Suppress("DEPRECATION")
        for (ai in ctx.packageManager.getInstalledApplications(0)) {
            if (ai.packageName == ctx.packageName || ai.packageName in keep) continue
            killBg(ctx, ai.packageName)
        }
        Thread.sleep(600)
        return ((mem(ctx).availMem - before) / 1048576).coerceAtLeast(0)
    }
}

/** Si el cel tiene root: lista real de procesos y cierre directo. */
object Root {
    @Volatile private var checked = false
    @Volatile var available = false
        private set

    fun check(): Boolean {
        if (checked) return available
        checked = true
        available = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/debug_ramdisk/su").any { File(it).exists() } &&
            run("id")?.contains("uid=0") == true
        return available
    }

    fun run(cmd: String): String? = runCatching {
        val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(4, TimeUnit.SECONDS)) { p.destroy(); null } else out
    }.getOrNull()

    /** Memoria (kB) que usa cada paquete, sumando sus procesos. */
    fun memByPackage(): Map<String, Long>? {
        if (!available) return null
        val txt = run("ps -A -o RSS,NAME") ?: return null
        val m = HashMap<String, Long>()
        txt.lines().drop(1).forEach { l ->
            val parts = l.trim().split(Regex("\\s+"))
            if (parts.size >= 2) {
                val rss = parts[0].toLongOrNull() ?: return@forEach
                val pkg = parts[1].substringBefore(':')
                if (pkg.contains('.')) m[pkg] = (m[pkg] ?: 0) + rss
            }
        }
        return m
    }

    fun forceStop(pkg: String) = run("am force-stop $pkg") != null
}

/** Ajustes guardados: lista blanca y opciones. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("procesos", Context.MODE_PRIVATE)
    var whitelist: Set<String>
        get() = sp.getStringSet("white", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("white", v).apply()
    var showSystem: Boolean
        get() = sp.getBoolean("system", false)
        set(v) = sp.edit().putBoolean("system", v).apply()
}
