package com.procesos.monitor

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.util.DisplayMetrics
import android.view.WindowManager
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

/** Datos del hardware y del sistema que Android deja leer sin root. */
object SysInfo {
    private fun read(p: String): String? = runCatching { File(p).readText().trim() }.getOrNull()

    // ---------------------------------------------------------------- chip
    private val socNames = mapOf(
        "SM6225" to "Snapdragon 680", "SM6115" to "Snapdragon 662", "SM4250" to "Snapdragon 460", "SM6125" to "Snapdragon 665",
        "SM6150" to "Snapdragon 675", "SM7125" to "Snapdragon 720G", "SM7150" to "Snapdragon 730", "SM6350" to "Snapdragon 690",
        "SM6375" to "Snapdragon 695", "SM4375" to "Snapdragon 4 Gen 1", "SM4450" to "Snapdragon 4 Gen 2", "SM6450" to "Snapdragon 6 Gen 1",
        "SM7225" to "Snapdragon 750G", "SM7250" to "Snapdragon 765G", "SM7325" to "Snapdragon 778G", "SM7435" to "Snapdragon 7s Gen 2",
        "SM7450" to "Snapdragon 7 Gen 1", "SM8150" to "Snapdragon 855", "SM8250" to "Snapdragon 865", "SM8350" to "Snapdragon 888",
        "SM8450" to "Snapdragon 8 Gen 1", "SM8475" to "Snapdragon 8+ Gen 1", "SM8550" to "Snapdragon 8 Gen 2", "SM8650" to "Snapdragon 8 Gen 3",
        "SM8750" to "Snapdragon 8 Elite", "MT6768" to "Helio G85/G88", "MT6769" to "Helio G85", "MT6781" to "Helio G96", "MT6789" to "Helio G99",
        "MT6833" to "Dimensity 700", "MT6853" to "Dimensity 720", "MT6877" to "Dimensity 900/1080", "MT6893" to "Dimensity 1200",
        "MT6895" to "Dimensity 8100", "MT6983" to "Dimensity 9000", "MT6765" to "Helio G35/P35", "MT6762" to "Helio P22/G25"
    )

    fun socModel(): String = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE
    fun socVendor(): String = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MANUFACTURER else Build.BOARD
    fun socName(): String {
        val m = socModel().uppercase()
        socNames.entries.firstOrNull { m.startsWith(it.key) }?.let { return "${it.value} ($m)" }
        val hw = read("/proc/cpuinfo")?.lines()?.firstOrNull { it.startsWith("Hardware") }?.substringAfter(':')?.trim()
        return listOfNotNull(socVendor().takeIf { it.isNotBlank() && it != "unknown" }, hw ?: m).joinToString(" ")
    }

    /** Grupos de núcleos (clusters) por frecuencia máxima: "4× 2.40 GHz", etc. */
    fun clusters(): List<String> {
        val n = Runtime.getRuntime().availableProcessors()
        val maxes = (0 until n).map { read("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq")?.toIntOrNull() ?: 0 }
        if (maxes.all { it == 0 }) return listOf("$n núcleos")
        return maxes.groupingBy { it }.eachCount().entries.sortedByDescending { it.key }.map { (f, c) -> "$c× ${String.format("%.2f", f / 1_000_000f)} GHz" }
    }
    fun governor(): String = read("/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor") ?: "—"
    fun minFreq(): Int = (read("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_min_freq")?.toIntOrNull() ?: 0) / 1000

    // ---------------------------------------------------------------- GPU
    class Gpu(val renderer: String, val vendor: String, val gl: String, val exts: Int)
    @Volatile var gpu: Gpu? = null
        private set

    /** Crea un contexto OpenGL invisible para preguntarle a la GPU cómo se llama. */
    fun loadGpu() {
        if (gpu != null) return
        gpu = runCatching {
            val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val v = IntArray(2); EGL14.eglInitialize(dpy, v, 0, v, 1)
            val cfgs = arrayOfNulls<EGLConfig>(1); val num = IntArray(1)
            EGL14.eglChooseConfig(dpy, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 4, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE), 0, cfgs, 0, 1, num, 0)
            val ctx = EGL14.eglCreateContext(dpy, cfgs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(0x3098, 2, EGL14.EGL_NONE), 0)
            val surf = EGL14.eglCreatePbufferSurface(dpy, cfgs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            EGL14.eglMakeCurrent(dpy, surf, surf, ctx)
            val g = Gpu(GLES20.glGetString(GLES20.GL_RENDERER) ?: "—", GLES20.glGetString(GLES20.GL_VENDOR) ?: "—",
                GLES20.glGetString(GLES20.GL_VERSION) ?: "—", (GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: "").split(' ').count { it.isNotBlank() })
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(dpy, surf); EGL14.eglDestroyContext(dpy, ctx); EGL14.eglTerminate(dpy)
            g
        }.getOrNull() ?: Gpu("No disponible", "—", "—", 0)
    }

    fun vulkan(ctx: Context): String {
        val pm = ctx.packageManager
        val ver = pm.systemAvailableFeatures.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }?.version ?: 0
        if (ver == 0) return "No"
        return "Sí · versión ${ver shr 22}.${(ver shr 12) and 0x3ff}"
    }

    /** Uso de la GPU (0–100) si el sistema lo deja leer (Adreno/Mali). -1 si no. */
    fun gpuLoad(): Int {
        read("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")?.replace("%", "")?.trim()?.toIntOrNull()?.let { return it }
        read("/sys/class/kgsl/kgsl-3d0/gpubusy")?.split(Regex("\\s+"))?.let { p -> val a = p.getOrNull(0)?.toLongOrNull(); val b = p.getOrNull(1)?.toLongOrNull(); if (a != null && b != null && b > 0) return (a * 100 / b).toInt() }
        read("/sys/kernel/gpu/gpu_busy")?.replace("%", "")?.trim()?.toIntOrNull()?.let { return it }
        read("/sys/devices/platform/13000000.mali/utilization")?.toIntOrNull()?.let { return it }
        return -1
    }
    /** Frecuencia actual y máxima de la GPU en MHz (0 si no se puede leer). */
    fun gpuClock(): Pair<Int, Int> {
        val cur = read("/sys/class/kgsl/kgsl-3d0/gpuclk")?.toLongOrNull() ?: read("/sys/kernel/gpu/gpu_clock")?.toLongOrNull()?.times(1_000_000) ?: 0
        val max = read("/sys/class/kgsl/kgsl-3d0/max_gpuclk")?.toLongOrNull() ?: read("/sys/kernel/gpu/gpu_max_clock")?.toLongOrNull()?.times(1_000_000) ?: 0
        return (cur / 1_000_000).toInt() to (max / 1_000_000).toInt()
    }

    // ---------------------------------------------------------------- memoria
    fun meminfo(): Map<String, Long> {
        val m = HashMap<String, Long>()
        read("/proc/meminfo")?.lines()?.forEach { l ->
            val k = l.substringBefore(':'); val v = l.substringAfter(':').trim().split(' ')[0].toLongOrNull()
            if (v != null) m[k] = v
        }
        return m
    }

    // ---------------------------------------------------------------- temperaturas
    /** Sensores de temperatura que se pueden leer (nombre, °C). */
    fun temps(): List<Pair<String, Float>> {
        val out = ArrayList<Pair<String, Float>>()
        val dirs = File("/sys/class/thermal").listFiles { f -> f.name.startsWith("thermal_zone") } ?: return out
        for (d in dirs.sortedBy { it.name.removePrefix("thermal_zone").toIntOrNull() ?: 0 }) {
            val type = read("${d.path}/type") ?: continue
            val raw = read("${d.path}/temp")?.toFloatOrNull() ?: continue
            val c = if (raw > 1000) raw / 1000f else if (raw > 200) raw / 10f else raw
            if (c in 5f..130f) out.add(niceZone(type) to c)
        }
        return out.distinctBy { it.first }.take(16)
    }
    private fun niceZone(t: String): String {
        val s = t.lowercase()
        return when {
            s.contains("cpu") || s.contains("cpuss") || s.contains("apc") -> "CPU · $t"
            s.contains("gpu") -> "GPU · $t"
            s.contains("batt") || s == "battery" -> "Batería · $t"
            s.contains("skin") || s.contains("quiet") || s.contains("xo") -> "Carcasa · $t"
            s.contains("pa") || s.contains("modem") || s.contains("mdm") -> "Módem · $t"
            s.contains("camera") || s.contains("cam") -> "Cámara · $t"
            s.contains("charger") || s.contains("usb") -> "Carga · $t"
            else -> t
        }
    }
    fun thermalStatus(ctx: Context): String {
        if (Build.VERSION.SDK_INT < 29) return "—"
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        return when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "Normal ❄️"; PowerManager.THERMAL_STATUS_LIGHT -> "Tibio"
            PowerManager.THERMAL_STATUS_MODERATE -> "Caliente (moderado)"; PowerManager.THERMAL_STATUS_SEVERE -> "Muy caliente 🔥"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Crítico 🔥"; else -> "Al límite (se va a apagar)"
        }
    }

    // ---------------------------------------------------------------- batería
    /** Corriente (mA, positiva = cargando) y voltaje (V). */
    fun batteryNow(ctx: Context): Pair<Int, Float> {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        var ua = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).toLong()
        if (ua == Int.MIN_VALUE.toLong()) ua = 0
        val ma = if (kotlin.math.abs(ua) > 20000) (ua / 1000).toInt() else ua.toInt()   // algunos cels ya lo dan en mA
        val v = (ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000f
        return ma to v
    }
    fun batteryStatic(ctx: Context): List<Pair<String, String>> {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val out = ArrayList<Pair<String, String>>()
        out.add("Tecnología" to (i?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "—"))
        val plug = when (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) { BatteryManager.BATTERY_PLUGGED_AC -> "Cargador"; BatteryManager.BATTERY_PLUGGED_USB -> "USB"; BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Inalámbrica"; else -> "Desconectado" }
        out.add("Conexión" to plug)
        val cc = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        if (cc > 0) out.add("Carga restante" to "${cc / 1000} mAh")
        val cyc = i?.getIntExtra("android.os.extra.CYCLE_COUNT", -1) ?: -1
        if (cyc >= 0) out.add("Ciclos de carga" to "$cyc")
        if (Build.VERSION.SDK_INT >= 28 && bm.computeChargeTimeRemaining() > 0) out.add("Tiempo para cargar" to dur(bm.computeChargeTimeRemaining()))
        return out
    }

    // ---------------------------------------------------------------- dispositivo, pantalla, red, cámaras, sensores
    fun device(): List<Pair<String, String>> = listOf(
        "Modelo" to "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
        "Código" to "${Build.DEVICE} · ${Build.PRODUCT}",
        "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        "Parche de seguridad" to (if (Build.VERSION.SDK_INT >= 23) Build.VERSION.SECURITY_PATCH else "—"),
        "Compilación" to Build.DISPLAY,
        "Kernel" to (System.getProperty("os.version") ?: "—"),
        "Arquitectura" to Build.SUPPORTED_ABIS.joinToString(", "),
        "Placa / bootloader" to "${Build.BOARD} · ${Build.BOOTLOADER}",
        "Java VM" to (System.getProperty("java.vm.version") ?: "—")
    )

    fun display(ctx: Context): List<Pair<String, String>> {
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION") val d = wm.defaultDisplay
        val dm = DisplayMetrics(); @Suppress("DEPRECATION") d.getRealMetrics(dm)
        val inches = kotlin.math.sqrt(Math.pow(dm.widthPixels / dm.xdpi.toDouble(), 2.0) + Math.pow(dm.heightPixels / dm.ydpi.toDouble(), 2.0))
        val rates = d.supportedModes.map { it.refreshRate.toInt() }.distinct().sorted().joinToString(" / ") { "$it Hz" }
        val out = arrayListOf(
            "Resolución" to "${maxOf(dm.widthPixels, dm.heightPixels)} × ${minOf(dm.widthPixels, dm.heightPixels)}",
            "Tamaño aprox." to String.format("%.1f pulgadas", inches),
            "Densidad" to "${dm.densityDpi} dpi",
            "Frecuencia ahora" to "${d.refreshRate.toInt()} Hz",
            "Frecuencias posibles" to rates)
        if (Build.VERSION.SDK_INT >= 24) d.hdrCapabilities?.supportedHdrTypes?.let { t ->
            out.add("HDR" to if (t.isEmpty()) "No" else t.joinToString(", ") { when (it) { 1 -> "Dolby Vision"; 2 -> "HDR10"; 3 -> "HLG"; 4 -> "HDR10+"; else -> "Tipo $it" } })
        }
        return out
    }

    fun network(ctx: Context): List<Pair<String, String>> = runCatching { networkInner(ctx) }.getOrDefault(listOf("Red" to "No se pudo leer"))
    private fun networkInner(ctx: Context): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        out.add("Conexión" to when {
            caps == null -> "Sin conexión"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Datos móviles"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Cable"
            else -> "Otra"
        })
        caps?.let { out.add("Velocidad estimada" to "↓ ${it.linkDownstreamBandwidthKbps / 1000} Mbps · ↑ ${it.linkUpstreamBandwidthKbps / 1000} Mbps") }
        runCatching {
            @Suppress("DEPRECATION") val wi = (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true && wi != null) {
                val g = wifiGen(ctx)
                out.add("Wi-Fi" to "${g?.first ?: "Wi-Fi"} · ${g?.second ?: ""} · enlace ${wi.linkSpeed} Mbps · señal ${wi.rssi} dBm")
            }
        }
        runCatching {
            val ip = NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
            ip?.let { out.add("IP local" to (it.hostAddress ?: "—")) }
        }
        return out
    }

    /** Generación del Wi-Fi conectado: (nombre, banda, velocidad del enlace Mbps). Null si no hay Wi-Fi. */
    fun wifiGen(ctx: Context): Triple<String, String, Int>? = runCatching {
        @Suppress("DEPRECATION") val wi = (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo ?: return null
        if (wi.networkId == -1 && wi.linkSpeed <= 0) return null
        val f = wi.frequency
        val band = when { f >= 5925 -> "6 GHz"; f >= 4900 -> "5 GHz"; f > 0 -> "2.4 GHz"; else -> "—" }
        val std = if (Build.VERSION.SDK_INT >= 30) wi.wifiStandard else 0
        val name = when (std) {
            8 -> "Wi-Fi 7"
            6 -> if (f >= 5925) "Wi-Fi 6E" else "Wi-Fi 6"
            5 -> "Wi-Fi 5"
            4 -> "Wi-Fi 4"
            7 -> "WiGig (802.11ad)"
            1 -> "Wi-Fi antiguo (a/b/g)"
            else -> "Wi-Fi"
        }
        Triple(name, band, maxOf(wi.linkSpeed, if (Build.VERSION.SDK_INT >= 29) wi.rxLinkSpeedMbps else 0))
    }.getOrNull()

    fun cameras(ctx: Context): List<Pair<String, String>> = runCatching {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        cm.cameraIdList.map { id ->
            val ch = cm.getCameraCharacteristics(id)
            val facing = when (ch.get(CameraCharacteristics.LENS_FACING)) { CameraCharacteristics.LENS_FACING_FRONT -> "Frontal"; CameraCharacteristics.LENS_FACING_BACK -> "Trasera"; else -> "Externa" }
            val px = ch.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
            val mp = if (px != null) String.format("%.1f MP", px.width * px.height / 1_000_000f) else "—"
            val flash = if (ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) " · flash" else ""
            "Cámara $id ($facing)" to "$mp$flash"
        }
    }.getOrDefault(emptyList())

    fun sensors(ctx: Context): List<String> =
        (ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager).getSensorList(Sensor.TYPE_ALL).map { "${it.name} · ${it.vendor}" }.distinct()
}
