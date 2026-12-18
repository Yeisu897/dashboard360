package com.procesos.monitor

import android.app.NotificationManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.provider.Settings

/** Juegos del usuario y opciones del Game Boost. */
class GameStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("procesos", Context.MODE_PRIVATE)
    var added: Set<String>
        get() = sp.getStringSet("games_add", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("games_add", v).apply()
    var removed: Set<String>
        get() = sp.getStringSet("games_rm", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("games_rm", v).apply()
    fun opt(k: String, def: Boolean = true) = sp.getBoolean("boost_$k", def)
    fun setOpt(k: String, v: Boolean) = sp.edit().putBoolean("boost_$k", v).apply()
    var barOn: Boolean
        get() = sp.getBoolean("gamebar", false)
        set(v) = sp.edit().putBoolean("gamebar", v).apply()

    class Game(val pkg: String, val label: String, val icon: Drawable)

    /** Juegos: los que Android marca como juego + los que agregaste, menos los que quitaste. */
    fun games(ctx: Context): List<Game> {
        val pm = ctx.packageManager
        val add = added; val rm = removed
        @Suppress("DEPRECATION")
        return pm.getInstalledApplications(0).filter { ai ->
            if (ai.packageName in rm || pm.getLaunchIntentForPackage(ai.packageName) == null) return@filter false
            @Suppress("DEPRECATION")
            ai.packageName in add || ai.category == ApplicationInfo.CATEGORY_GAME || (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
        }.map { Game(it.packageName, pm.getApplicationLabel(it).toString(), pm.getApplicationIcon(it)) }.sortedBy { it.label.lowercase() }
    }

    fun gamePkgs(ctx: Context): Set<String> = games(ctx).map { it.pkg }.toSet()
}

/** Lo que hace el Game Boost antes de abrir un juego, y cómo deshacerlo al salir. */
object Boost {
    class Result(val apps: Int, val mb: Long, val done: List<String>)

    fun canDnd(ctx: Context) = (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted
    fun canBrightness(ctx: Context) = Settings.System.canWrite(ctx)

    fun apply(ctx: Context, game: String?): Result {
        val gs = GameStore(ctx); val sp = ctx.getSharedPreferences("procesos", Context.MODE_PRIVATE)
        val done = ArrayList<String>()
        var apps = 0; var mb = 0L
        if (gs.opt("kill")) {
            val before = Sys.mem(ctx).availMem
            val keep = Prefs(ctx).whitelist + listOfNotNull(game, ctx.packageName)
            @Suppress("DEPRECATION")
            for (ai in ctx.packageManager.getInstalledApplications(0)) {
                if (ai.packageName in keep || (ai.flags and ApplicationInfo.FLAG_STOPPED) != 0) continue
                Sys.killBg(ctx, ai.packageName); apps++
            }
            Thread.sleep(500)
            mb = ((Sys.mem(ctx).availMem - before) / 1048576).coerceAtLeast(0)
            done.add("Memoria liberada")
        }
        val ed = sp.edit()
        if (!sp.getBoolean("boosted", false)) ed.putBoolean("boosted", true)
        if (gs.opt("dnd") && canDnd(ctx)) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!sp.contains("b_dnd")) ed.putInt("b_dnd", nm.currentInterruptionFilter)
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY); done.add("No molestar")
        }
        if (gs.opt("bright", false) && canBrightness(ctx)) runCatching {
            val cr = ctx.contentResolver
            if (!sp.contains("b_bright")) { ed.putInt("b_bright", Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS)); ed.putInt("b_bmode", Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE)) }
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, 255); done.add("Brillo al máximo")
        }
        if (gs.opt("anim") && Tune.canWriteSecure(ctx)) {
            if (!sp.contains("b_anim")) ed.putFloat("b_anim", Tune.animScale(ctx))
            Tune.setAnim(ctx, 0f); done.add("Animaciones apagadas")
        }
        ed.apply()
        return Result(apps, mb, done)
    }

    /** Regresa todo como estaba antes del boost. */
    fun restore(ctx: Context) {
        val sp = ctx.getSharedPreferences("procesos", Context.MODE_PRIVATE)
        if (!sp.getBoolean("boosted", false)) return
        runCatching { if (sp.contains("b_dnd") && canDnd(ctx)) (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).setInterruptionFilter(sp.getInt("b_dnd", NotificationManager.INTERRUPTION_FILTER_ALL)) }
        runCatching { if (sp.contains("b_bright") && canBrightness(ctx)) {
            Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, sp.getInt("b_bright", 128))
            Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, sp.getInt("b_bmode", 1)) } }
        runCatching { if (sp.contains("b_anim")) Tune.setAnim(ctx, sp.getFloat("b_anim", 1f)) }
        sp.edit().remove("boosted").remove("b_dnd").remove("b_bright").remove("b_bmode").remove("b_anim").apply()
    }
}
