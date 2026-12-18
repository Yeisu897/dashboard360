package com.procesos.monitor

import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.media.AudioManager
import android.media.MediaCodecList
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import java.util.Calendar

/** Amplificador de volumen (LoudnessEnhancer) + ecualizador sobre la mezcla global (sesión 0). */
object AudioBoost {
    private var le: LoudnessEnhancer? = null
    private var eq: Equalizer? = null
    var error: String? = null
    private fun p(ctx: Context) = ctx.getSharedPreferences("audio", Context.MODE_PRIVATE)
    fun gain(ctx: Context) = p(ctx).getInt("gain", 0)              // 0..100 (%)
    fun bands(ctx: Context, n: Int) = IntArray(n) { p(ctx).getInt("b$it", 0) }  // milibeles
    fun preset(ctx: Context) = p(ctx).getInt("preset", -1)
    val active get() = le?.enabled == true || eq?.enabled == true

    @Synchronized fun ensure(): Boolean {
        error = null
        if (le == null) le = runCatching { LoudnessEnhancer(0) }.onFailure { error = it.message }.getOrNull()
        if (eq == null) eq = runCatching { Equalizer(1000, 0) }.onFailure { if (error == null) error = it.message }.getOrNull()
        return le != null || eq != null
    }
    fun eqInfo(): Triple<Int, IntArray, ShortArray>? {   // bandas, frecuencias centrales (mHz), rango [min,max]
        ensure(); val e = eq ?: return null
        return runCatching { Triple(e.numberOfBands.toInt(), IntArray(e.numberOfBands.toInt()) { e.getCenterFreq(it.toShort()) }, e.bandLevelRange) }.getOrNull()
    }
    fun presets(): List<String> { ensure(); val e = eq ?: return emptyList(); return runCatching { List(e.numberOfPresets.toInt()) { e.getPresetName(it.toShort()) } }.getOrDefault(emptyList()) }

    fun setGain(ctx: Context, pct: Int) {
        p(ctx).edit().putInt("gain", pct).apply(); ensure()
        runCatching { le?.setTargetGain(pct * 20); le?.enabled = pct > 0 }      // 100% = +20 dB
    }
    fun setBand(ctx: Context, b: Int, mB: Int) {
        p(ctx).edit().putInt("b$b", mB).putInt("preset", -1).putBoolean("eq", true).apply(); ensure()
        runCatching { eq?.setBandLevel(b.toShort(), mB.toShort()); eq?.enabled = true }
    }
    fun usePreset(ctx: Context, i: Int) {
        ensure(); val e = eq ?: return
        runCatching { e.usePreset(i.toShort()); e.enabled = true
            val ed = p(ctx).edit().putInt("preset", i).putBoolean("eq", true)
            for (b in 0 until e.numberOfBands) ed.putInt("b$b", e.getBandLevel(b.toShort()).toInt()); ed.apply() }
    }
    fun eqOff(ctx: Context) { p(ctx).edit().putBoolean("eq", false).apply(); runCatching { eq?.enabled = false } }
    fun eqOn(ctx: Context) = p(ctx).getBoolean("eq", false)
    fun anyOn(ctx: Context) = gain(ctx) > 0 || eqOn(ctx)

    /** Vuelve a aplicar lo guardado (al arrancar el servicio). */
    fun load(ctx: Context) {
        if (!anyOn(ctx)) return
        ensure(); setGain(ctx, gain(ctx))
        if (eqOn(ctx)) { val pr = preset(ctx); if (pr >= 0) usePreset(ctx, pr) else eq?.let { e -> runCatching { for (b in 0 until e.numberOfBands) e.setBandLevel(b.toShort(), p(ctx).getInt("b$b", 0).toShort()); e.enabled = true } } }
    }
    fun release() { runCatching { le?.release() }; runCatching { eq?.release() }; le = null; eq = null }

    /** Canales de volumen del sistema. */
    val streams = listOf(
        AudioManager.STREAM_MUSIC to "🎵 Multimedia / juegos", AudioManager.STREAM_RING to "📞 Tono de llamada",
        AudioManager.STREAM_NOTIFICATION to "🔔 Notificaciones", AudioManager.STREAM_ALARM to "⏰ Alarmas",
        AudioManager.STREAM_VOICE_CALL to "🗣️ Llamadas", AudioManager.STREAM_SYSTEM to "⚙️ Sistema")
}

/** Tiempo de uso de pantalla por día y por app (necesita "Acceso al uso"). */
object ScreenTime {
    class Day(val start: Long, val total: Long)
    private fun dayStart(daysAgo: Int) = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0); add(Calendar.DAY_OF_YEAR, -daysAgo) }.timeInMillis

    /** Calcula el tiempo en primer plano a partir de eventos (más preciso que los totales agregados). */
    fun perApp(ctx: Context, from: Long, to: Long): Map<String, Long> {
        val um = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val ev = um.queryEvents(from, to); val e = android.app.usage.UsageEvents.Event()
        val open = HashMap<String, Long>(); val tot = HashMap<String, Long>()
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            when (e.eventType) {
                android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED -> if (open[e.packageName] == null) open[e.packageName] = e.timeStamp
                android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED, android.app.usage.UsageEvents.Event.ACTIVITY_STOPPED ->
                    open.remove(e.packageName)?.let { tot[e.packageName] = (tot[e.packageName] ?: 0) + (e.timeStamp - it) }
                android.app.usage.UsageEvents.Event.SCREEN_NON_INTERACTIVE -> { open.forEach { (k, s) -> tot[k] = (tot[k] ?: 0) + (e.timeStamp - s) }; open.clear() }
            }
        }
        val end = minOf(to, System.currentTimeMillis())
        open.forEach { (k, s) -> tot[k] = (tot[k] ?: 0) + (end - s) }
        return tot.filterValues { it > 30_000 }
    }
    fun launcherPkgs(ctx: Context): Set<String> {
        val i = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION") return ctx.packageManager.queryIntentActivities(i, 0).map { it.activityInfo.packageName }.toSet() + "com.android.systemui"
    }
    fun today(ctx: Context): List<Pair<String, Long>> {
        val skip = launcherPkgs(ctx)
        return perApp(ctx, dayStart(0), System.currentTimeMillis()).filterKeys { it !in skip }.toList().sortedByDescending { it.second }
    }
    fun week(ctx: Context): List<Day> {
        val skip = launcherPkgs(ctx)
        return (6 downTo 0).map { d -> val s = dayStart(d); Day(s, perApp(ctx, s, s + 86_400_000L).filterKeys { it !in skip }.values.sum()) }
    }
    fun unlocks(ctx: Context): Int {
        val um = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val ev = um.queryEvents(dayStart(0), System.currentTimeMillis()); val e = android.app.usage.UsageEvents.Event(); var n = 0
        while (ev.hasNextEvent()) { ev.getNextEvent(e); if (e.eventType == android.app.usage.UsageEvents.Event.KEYGUARD_HIDDEN) n++ }
        return n
    }
}

/** Almacenamiento detallado. */
object StorageInfo {
    class AppSize(val pkg: String, val app: Long, val data: Long, val cache: Long) { val total get() = app + data + cache }
    fun totals(ctx: Context): Triple<Long, Long, Long> {   // total real del chip, usado, libre
        val ssm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
        val total = runCatching { ssm.getTotalBytes(StorageManager.UUID_DEFAULT) }.getOrElse { StatFs(Environment.getDataDirectory().path).totalBytes }
        val free = runCatching { ssm.getFreeBytes(StorageManager.UUID_DEFAULT) }.getOrElse { StatFs(Environment.getDataDirectory().path).availableBytes }
        return Triple(total, total - free, free)
    }
    fun apps(ctx: Context): List<AppSize> {
        val ssm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
        val user = android.os.Process.myUserHandle()
        @Suppress("DEPRECATION")
        return ctx.packageManager.getInstalledApplications(0).mapNotNull { ai ->
            runCatching { val s = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, ai.packageName, user); AppSize(ai.packageName, s.appBytes, s.dataBytes - s.cacheBytes, s.cacheBytes) }.getOrNull()
        }.sortedByDescending { it.total }
    }
    fun isSystem(ctx: Context, pkg: String) = runCatching { ctx.packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 }.getOrDefault(false)
    fun gb(b: Long) = if (b >= 1_000_000_000L) String.format("%.1f GB", b / 1e9) else if (b >= 1_000_000L) String.format("%.0f MB", b / 1e6) else String.format("%.0f KB", b / 1e3)
}

/** Qué video puede reproducir el cel (decodificadores por hardware). */
object VideoInfo {
    class Codec(val name: String, val hw: Boolean, val maxW: Int, val maxH: Int, val fps4k: Double?, val fps1080: Double?, val hdr: Boolean)
    private val types = listOf("video/avc" to "H.264 (AVC)", "video/hevc" to "H.265 (HEVC)", "video/x-vnd.on2.vp9" to "VP9 (YouTube)", "video/av01" to "AV1", "video/x-vnd.on2.vp8" to "VP8", "video/dolby-vision" to "Dolby Vision")
    fun codecs(): List<Codec> {
        val all = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
        return types.mapNotNull { (mime, name) ->
            val list = all.filter { c -> c.supportedTypes.any { it.equals(mime, true) } }
            if (list.isEmpty()) return@mapNotNull null
            val best = list.firstOrNull { c -> if (android.os.Build.VERSION.SDK_INT >= 29) c.isHardwareAccelerated else !c.name.startsWith("OMX.google") && !c.name.startsWith("c2.android") } ?: list.first()
            val hw = if (android.os.Build.VERSION.SDK_INT >= 29) best.isHardwareAccelerated else !best.name.startsWith("OMX.google") && !best.name.startsWith("c2.android")
            val caps = best.getCapabilitiesForType(mime); val v = caps.videoCapabilities
            fun fps(w: Int, h: Int) = runCatching { if (v.isSizeSupported(w, h)) v.getSupportedFrameRatesFor(w, h).upper else null }.getOrNull()
            val hdr = caps.profileLevels.any { pl -> when (mime) { "video/hevc" -> pl.profile == 0x1000 || pl.profile == 0x2000 || pl.profile == 2; "video/x-vnd.on2.vp9" -> pl.profile >= 0x1000; "video/av01" -> pl.profile >= 2; "video/dolby-vision" -> true; else -> false } }
            Codec(name, hw, v.supportedWidths.upper, v.supportedHeights.upper, fps(3840, 2160), fps(1920, 1080), hdr)
        }
    }
}
