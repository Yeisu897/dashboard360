package com.procesos.monitor

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

/** Comandos con permisos de "shell" sin root, usando la app Shizuku. */
object Shell {
    fun shizukuRunning() = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
    fun shizukuGranted() = shizukuRunning() && runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
    fun askShizuku(code: Int = 41) { if (shizukuRunning() && !shizukuGranted()) runCatching { Shizuku.requestPermission(code) } }
    fun shizukuInstalled(ctx: Context) = runCatching { ctx.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0); true }.getOrDefault(false)
    /** ¿Hay forma de correr comandos avanzados? root o Shizuku. */
    fun available() = Root.available || shizukuGranted()
    fun mode() = if (Root.available) "root" else if (shizukuGranted()) "Shizuku" else "ninguno"

    fun run(cmd: String): String? {
        if (Root.available) return Root.run(cmd)
        if (!shizukuGranted()) return null
        return runCatching {
            val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
            m.isAccessible = true
            val p = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
            val out = p.inputStream.bufferedReader().readText(); p.waitFor(); out
        }.getOrNull()
    }
}

/** Saturación y contraste de TODA la pantalla (también dentro de los juegos). Necesita root o Shizuku. */
object ColorFx {
    fun p(ctx: Context) = ctx.getSharedPreferences("color", Context.MODE_PRIVATE)
    fun sat(ctx: Context) = p(ctx).getInt("sat", 100)       // 0..250 (%)
    fun con(ctx: Context) = p(ctx).getInt("con", 100)       // 80..140 (%)
    @Volatile private var pending: Pair<Int, Int>? = null
    @Volatile private var busy = false

    fun set(ctx: Context, sat: Int, con: Int) {
        p(ctx).edit().putInt("sat", sat).putInt("con", con).apply()
        pending = sat to con
        if (busy) return
        busy = true
        thread {
            while (true) {
                val (s, c) = pending ?: break; pending = null
                applyNow(s, c)
            }
            busy = false
        }
    }
    private fun applyNow(sat: Int, con: Int) {
        val s = sat / 100f; val c = con / 100f; val off = (1f - c) / 2f
        Shell.run("service call SurfaceFlinger 1022 f $s")
        if (con == 100) Shell.run("service call SurfaceFlinger 1015 i32 0")
        else Shell.run("service call SurfaceFlinger 1015 i32 1 f $c f 0 f 0 f 0 f 0 f $c f 0 f 0 f 0 f 0 f $c f 0 f $off f $off f $off f 1")
    }
    /** Al prender el cel se borra; lo volvemos a poner. */
    fun reapply(ctx: Context) { if ((sat(ctx) != 100 || con(ctx) != 100) && Shell.available()) set(ctx, sat(ctx), con(ctx)) }
    val presets = listOf(Triple("Normal", 100, 100), Triple("Vívido", 135, 105), Triple("Gamer", 165, 112), Triple("Extremo", 210, 118))
}

/** Pide el permiso de audio para la vibración sin sacarte del juego: aparece encima y se cierra sola. */
class HapticAskActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT < 29) { finish(); return }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 9)
        else HapticService.ask(this, 77)
    }
    override fun onRequestPermissionsResult(req: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(req, perms, res)
        if (res.isNotEmpty() && res[0] == PackageManager.PERMISSION_GRANTED) HapticService.ask(this, 77) else finish()
    }
    @Deprecated("") override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(req, res, data)
        if (req == 77 && res == RESULT_OK && data != null) { HapticService.start(this, res, data); Logros.add(this, "haptic", 1) }
        finish()
    }
}
