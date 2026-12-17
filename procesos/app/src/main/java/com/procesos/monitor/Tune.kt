package com.procesos.monitor

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import java.io.File

/** Ajustes de rendimiento: con root (CPU/GPU) y sin root (animaciones). */
object Tune {
    class Policy(val path: String, val cpus: String, val freqs: List<Int>, val maxNow: Int, val govs: List<String>, val gov: String)

    private fun read(p: String): String? = runCatching { File(p).readText().trim() }.getOrNull()
    private fun rootRead(p: String): String? = read(p) ?: Root.run("cat $p")?.trim()

    /** Grupos de núcleos que se pueden ajustar (cada uno con sus velocidades posibles en kHz). */
    fun policies(): List<Policy> {
        val dir = File("/sys/devices/system/cpu/cpufreq")
        val names = (dir.list()?.filter { it.startsWith("policy") } ?: emptyList()).ifEmpty {
            Root.run("ls /sys/devices/system/cpu/cpufreq")?.split(Regex("\\s+"))?.filter { it.startsWith("policy") } ?: emptyList()
        }
        return names.sortedBy { it.removePrefix("policy").toIntOrNull() ?: 0 }.mapNotNull { n ->
            val p = "/sys/devices/system/cpu/cpufreq/$n"
            val freqs = rootRead("$p/scaling_available_frequencies")?.split(Regex("\\s+"))?.mapNotNull { it.toIntOrNull() }?.sorted()
                ?: listOfNotNull(rootRead("$p/cpuinfo_min_freq")?.toIntOrNull(), rootRead("$p/cpuinfo_max_freq")?.toIntOrNull())
            if (freqs.isEmpty()) return@mapNotNull null
            Policy(p, rootRead("$p/related_cpus") ?: "?", freqs, rootRead("$p/scaling_max_freq")?.toIntOrNull() ?: freqs.last(),
                rootRead("$p/scaling_available_governors")?.split(Regex("\\s+"))?.filter { it.isNotBlank() } ?: emptyList(), rootRead("$p/scaling_governor") ?: "—")
        }
    }

    fun setMax(p: Policy, khz: Int) = Root.run("echo $khz > ${p.path}/scaling_max_freq") != null
    fun setGov(p: Policy, g: String) = Root.run("echo $g > ${p.path}/scaling_governor") != null

    /** Perfiles: 0 ahorro (máximo al 60 %), 1 normal (de fábrica), 2 rendimiento (siempre al máximo). */
    fun profile(which: Int): Boolean {
        val ps = policies(); if (ps.isEmpty()) return false
        for (p in ps) {
            val top = p.freqs.last()
            when (which) {
                0 -> { setMax(p, p.freqs.lastOrNull { it <= top * 0.6 } ?: p.freqs.first()); if ("schedutil" in p.govs) setGov(p, "schedutil") }
                1 -> { setMax(p, top); setGov(p, if ("schedutil" in p.govs) "schedutil" else p.govs.firstOrNull { it == "interactive" } ?: p.gov) }
                else -> { setMax(p, top); if ("performance" in p.govs) setGov(p, "performance") }
            }
        }
        gpuProfile(which)
        return true
    }

    // ---------------------------------------------------------------- GPU (Adreno: kgsl)
    private const val KG = "/sys/class/kgsl/kgsl-3d0/devfreq"
    fun gpuFreqs(): List<Long> = rootRead("$KG/available_frequencies")?.split(Regex("\\s+"))?.mapNotNull { it.toLongOrNull() }?.sorted() ?: emptyList()
    fun gpuMax(): Long = rootRead("$KG/max_freq")?.toLongOrNull() ?: 0
    fun setGpuMax(hz: Long) = Root.run("echo $hz > $KG/max_freq") != null
    private fun gpuProfile(which: Int) {
        val f = gpuFreqs(); if (f.isEmpty()) return
        when (which) {
            0 -> setGpuMax(f.lastOrNull { it <= f.last() * 0.6 } ?: f.first())
            1 -> { setGpuMax(f.last()); Root.run("echo ${f.first()} > $KG/min_freq") }
            else -> { setGpuMax(f.last()); Root.run("echo ${f[(f.size * 0.6).toInt().coerceAtMost(f.size - 1)]} > $KG/min_freq") }
        }
    }

    // ---------------------------------------------------------------- sin root: animaciones
    fun canWriteSecure(ctx: Context) = ctx.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED
    fun animScale(ctx: Context): Float = runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE) }.getOrDefault(1f)
    fun setAnim(ctx: Context, s: Float): Boolean = runCatching {
        Settings.Global.putFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, s)
        Settings.Global.putFloat(ctx.contentResolver, Settings.Global.TRANSITION_ANIMATION_SCALE, s)
        Settings.Global.putFloat(ctx.contentResolver, Settings.Global.WINDOW_ANIMATION_SCALE, s)
    }.isSuccess
    const val ADB = "adb shell pm grant com.procesos.monitor android.permission.WRITE_SECURE_SETTINGS"
}
