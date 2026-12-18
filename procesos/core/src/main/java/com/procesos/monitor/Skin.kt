package com.procesos.monitor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Estilo visual de Procesos. Dentro de ConsLauncher se toma el de la consola elegida,
 * para que Procesos se vea como el "menú de sistema" de esa consola.
 */
class Skin(
    val id: String, val name: String,
    val bg1: Int, val bg2: Int,                // degradado del fondo
    val card: Int, val card2: Int,             // tarjetas y botones secundarios
    val fg: Int, val sub: Int,                 // texto principal y secundario
    val good: Int, val accent: Int, val accent2: Int,   // verde/principal, azul, rosa
    val radius: Float = 1f,                    // 0 = esquinas cuadradas, 1 = normal, 1.6 = muy redondo
    val font: String = "sans-serif-condensed", // fuente de títulos
    val body: String = "sans-serif",
    val style: Int = SPACE,                    // dibujo del fondo
    val title: String = "PROCESOS",
    val subtitle: String = "Optimizador y Game Boost",
    val upper: Boolean = true,
    val edge: Int = 0,                         // borde de las tarjetas (0 = del acento)
    val nav: Int = 0                           // fondo de la barra de abajo (0 = automático)
) {
    val light get() = Color.luminance(bg1) > 0.45f
    val edgeColor get() = if (edge != 0) edge else (accent and 0x00FFFFFF) or 0x55000000
    val navColor get() = if (nav != 0) nav else if (light) 0xF2FFFFFF.toInt() else 0xE6080E1C.toInt()
    fun titleFace(): Typeface = Typeface.create(font, if (font == "sans-serif-light" || font == "sans-serif-thin") Typeface.NORMAL else Typeface.BOLD)
    fun bodyFace(): Typeface = Typeface.create(body, Typeface.NORMAL)

    companion object {
        const val SPACE = 0; const val BLADES = 1; const val ORB = 2; const val FLAT = 3; const val AURORA = 4; const val WAVE = 5
        const val PARTICLES = 6; const val BUBBLES = 7; const val PIXEL = 8; const val STRIPES = 9; const val STARS = 10; const val CUBES = 11
        const val WII = 12; const val DOTS = 13; const val GRID = 14; const val SWIRL = 15; const val MICA = 16; const val TOWERS = 17

        private fun c(v: Long) = v.toInt()
        val NEON = Skin("neon", "Neón", c(0xFF070B18), c(0xFF120A26), c(0xB3111A2E), c(0x99263A5E), Color.WHITE, c(0xFF9DB0CF), c(0xFF3DFFA8), c(0xFF22D3FF), c(0xFFFF3DCB))

        val ALL: Map<String, Skin> = listOf(
            // Microsoft
            Skin("xboxog", "Xbox clásico", c(0xFF051004), c(0xFF183D08), c(0xB30C2006), c(0x99285A12), Color.WHITE, c(0xFFA8D890), c(0xFF8CFF3A), c(0xFF5FD016), c(0xFFD4FF7A), 0.6f, style = ORB, subtitle = "Panel del sistema"),
            Skin("xbox", "Xbox 360", c(0xFFEDEDED), c(0xFF9C9C9C), c(0xF2FFFFFF), c(0xFFE0E0E0), c(0xFF1E1E1E), c(0xFF5A5A5A), c(0xFF5DC21E), c(0xFF4CA81A), c(0xFF107C10), 0.25f, "sans-serif", style = BLADES, title = "procesos", subtitle = "configuración del sistema", upper = false, edge = c(0x33000000)),
            Skin("xone", "Xbox One", c(0xFF0E0E0E), c(0xFF1C1C1C), c(0xFF232323), c(0xFF2F2F2F), Color.WHITE, c(0xFFA0A0A0), c(0xFF52B043), c(0xFF107C10), c(0xFF3AB03A), 0f, "sans-serif-light", style = FLAT, title = "Procesos", upper = false, edge = c(0x22FFFFFF)),
            Skin("xseries", "Xbox Series", c(0xFF0B0B0C), c(0xFF17201A), c(0xE61A1C1D), c(0xFF2A2D2E), Color.WHITE, c(0xFFA5ABAE), c(0xFF9BF00B), c(0xFF0FB04C), c(0xFF9BF00B), 0.45f, "sans-serif-medium", style = FLAT, title = "Procesos", upper = false, edge = c(0x33FFFFFF)),
            Skin("aurora", "Aurora", c(0xFF020A1C), c(0xFF0B3A6E), c(0xB3081A38), c(0x99143A6A), Color.WHITE, c(0xFF9EC3EC), c(0xFF4FE3A8), c(0xFF39A0FF), c(0xFF8FD3FF), 0.4f, style = AURORA),
            // Sony
            Skin("ps1", "PlayStation", c(0xFF55555E), c(0xFF1E1E24), c(0xCC2A2A30), c(0xCC3C3C44), Color.WHITE, c(0xFFB5B5C0), c(0xFF00A0E9), c(0xFFE60012), c(0xFFFFD100), 0.2f, "sans-serif", style = FLAT, subtitle = "Administrador del sistema"),
            Skin("ps2", "PlayStation 2", c(0xFF000510), c(0xFF0A1A4A), c(0xAA0A1530), c(0x99183070), Color.WHITE, c(0xFF8FA8D8), c(0xFF6FC3FF), c(0xFF2E6BFF), c(0xFFB5D4FF), 0.2f, "sans-serif-light", style = TOWERS, title = "Procesos", upper = false, subtitle = "System Configuration"),
            Skin("ps3", "PlayStation 3", c(0xFF0A2A6E), c(0xFF4F8FD9), c(0x55000814), c(0x44FFFFFF), Color.WHITE, c(0xFFD8E6F8), c(0xFFFFFFFF), c(0xFF9CC8FF), c(0xFFFFFFFF), 0.3f, "sans-serif-light", style = WAVE, title = "Procesos", upper = false, subtitle = "Ajustes del sistema", edge = c(0x44FFFFFF), nav = c(0x66000814)),
            Skin("ps4", "PlayStation 4", c(0xFF003791), c(0xFF0070D1), c(0x66001A44), c(0x55FFFFFF), Color.WHITE, c(0xFFCFE2FF), c(0xFF57D2FF), c(0xFF00B4FF), c(0xFFFFFFFF), 0.3f, "sans-serif-light", style = PARTICLES, title = "Procesos", upper = false, edge = c(0x55FFFFFF), nav = c(0x88001A44)),
            Skin("ps5", "PlayStation 5", c(0xFF06090F), c(0xFF1B2A48), c(0xB3121A2B), c(0x22FFFFFF), Color.WHITE, c(0xFFAFBCD4), c(0xFFFFFFFF), c(0xFF3B82F6), c(0xFFA9C7FF), 1.3f, "sans-serif-light", style = PARTICLES, title = "Procesos", upper = false, edge = c(0x33FFFFFF)),
            Skin("psp", "PSP", c(0xFF1E0B3A), c(0xFF6A2BB0), c(0x55000000), c(0x44FFFFFF), Color.WHITE, c(0xFFE0D2F5), c(0xFFFFFFFF), c(0xFFC9A6FF), c(0xFFFFFFFF), 0.3f, "sans-serif-light", style = WAVE, title = "Procesos", upper = false, edge = c(0x44FFFFFF), nav = c(0x66000000)),
            Skin("vita", "PS Vita", c(0xFF0A4F9E), c(0xFF3CB4FF), c(0xE6FFFFFF), c(0xCCFFFFFF), c(0xFF0F2D52), c(0xFF4A6E96), c(0xFF1CA05A), c(0xFF0A7BD8), c(0xFF8A2BE2), 1.7f, "sans-serif", style = BUBBLES, title = "Procesos", upper = false, edge = c(0x55FFFFFF)),
            // Nintendo
            Skin("nes", "NES", c(0xFF161616), c(0xFF3A3A3E), c(0xFF26262A), c(0xFF5A5A60), Color.WHITE, c(0xFFB0B0B0), c(0xFF4ACC4A), c(0xFFE4000F), c(0xFFFFFFFF), 0f, "monospace", "monospace", PIXEL, edge = c(0xFFE4000F)),
            Skin("snes", "Super Nintendo", c(0xFFD9D9E0), c(0xFFA8A8B6), c(0xF2EFEFF4), c(0xFFCFCFDA), c(0xFF26243A), c(0xFF5D5A78), c(0xFF22A84A), c(0xFF5B4E9E), c(0xFFD62828), 0.6f, "sans-serif-condensed", style = STRIPES, edge = c(0x665B4E9E)),
            Skin("n64", "Nintendo 64", c(0xFF050820), c(0xFF161C5E), c(0xB30C1240), c(0x99232B7A), Color.WHITE, c(0xFFAAB4E8), c(0xFF1FB34A), c(0xFF2B5BE0), c(0xFFFFC800), 0.3f, style = STARS, edge = c(0xAAE4000F)),
            Skin("gc", "GameCube", c(0xFF1A0C40), c(0xFF5B3BB0), c(0xB3241452), c(0x99443088), Color.WHITE, c(0xFFC8B8F0), c(0xFF8CE07A), c(0xFFA88BFF), c(0xFFFFD34E), 0.8f, style = CUBES),
            Skin("wii", "Wii", c(0xFFFFFFFF), c(0xFFE4E7EC), c(0xF7FFFFFF), c(0xFFEDEFF2), c(0xFF4A4A4E), c(0xFF8A8F96), c(0xFF3FBF3F), c(0xFF34BEED), c(0xFF34BEED), 1.8f, "sans-serif", style = WII, title = "Procesos", upper = false, subtitle = "Ajustes de la consola Wii", edge = c(0xFFC9CED6)),
            Skin("wiiu", "Wii U", c(0xFFF7FAFC), c(0xFFD9E5EF), c(0xF7FFFFFF), c(0xFFE8F0F6), c(0xFF33363A), c(0xFF7B8794), c(0xFF4CC24C), c(0xFF00A6E0), c(0xFF00A6E0), 1.2f, "sans-serif", style = DOTS, title = "Procesos", upper = false, edge = c(0xFFCFDCE6)),
            Skin("switch", "Nintendo Switch", c(0xFFEBEBEB), c(0xFFDCDCDC), c(0xFFFFFFFF), c(0xFFF2F2F2), c(0xFF2D2D2D), c(0xFF6E6E6E), c(0xFF2CB84A), c(0xFF00C3E3), c(0xFFE60012), 0.5f, "sans-serif-medium", style = FLAT, title = "Procesos", upper = false, subtitle = "Configuración de la consola", edge = c(0xFFD6D6D6)),
            Skin("switch2", "Switch 2", c(0xFF16161A), c(0xFF26262C), c(0xFF222228), c(0xFF33333A), Color.WHITE, c(0xFFA8A8B0), c(0xFF2CD86A), c(0xFF00C3E3), c(0xFFFF4554), 0.7f, "sans-serif-medium", style = FLAT, title = "Procesos", upper = false, edge = c(0x33FFFFFF)),
            Skin("gb", "Game Boy", c(0xFF9BBC0F), c(0xFF8BAC0F), c(0xFF8BAC0F), c(0xFF306230), c(0xFF0F380F), c(0xFF306230), c(0xFF0F380F), c(0xFF306230), c(0xFF0F380F), 0f, "monospace", "monospace", PIXEL, edge = c(0xFF0F380F), nav = c(0xFF8BAC0F)),
            Skin("gbc", "Game Boy Color", c(0xFF1F1240), c(0xFF6A3FB0), c(0xCC2A1A55), c(0xCC4A2E88), Color.WHITE, c(0xFFD2C2F5), c(0xFF7CE04E), c(0xFFFFD400), c(0xFFFF5AA0), 0f, "monospace", "monospace", PIXEL),
            Skin("gba", "Game Boy Advance", c(0xFF14114A), c(0xFF4A3FA5), c(0xB31E1A5E), c(0x99382F99), Color.WHITE, c(0xFFC0C6F5), c(0xFF6FE06F), c(0xFF8EA2FF), c(0xFFFFC94E), 0.4f, style = STARS),
            Skin("nds", "Nintendo DS", c(0xFFF2F2F5), c(0xFFC4C8D0), c(0xF7FFFFFF), c(0xFFE6E8EC), c(0xFF333438), c(0xFF71757D), c(0xFF34B34A), c(0xFF0086D1), c(0xFF0086D1), 0.5f, "sans-serif", style = STRIPES, edge = c(0xFFB9BEC7)),
            Skin("3ds", "Nintendo 3DS", c(0xFFF9F9F9), c(0xFFE2E6EA), c(0xF7FFFFFF), c(0xFFEDF0F3), c(0xFF303236), c(0xFF7A8088), c(0xFF34B34A), c(0xFF00A0DC), c(0xFFE60012), 0.9f, "sans-serif", style = DOTS, title = "Procesos", upper = false, edge = c(0xFFD0D6DC)),
            // Sega
            Skin("sms", "Master System", c(0xFF000000), c(0xFF1C0003), c(0xCC120204), c(0xCC2E0A0C), Color.WHITE, c(0xFFC8A0A2), c(0xFF3CE05A), c(0xFFE4000F), c(0xFFFFFFFF), 0f, "monospace", "monospace", GRID),
            Skin("genesis", "Sega Genesis", c(0xFF000000), c(0xFF001A66), c(0xCC020A28), c(0xCC0A2266), Color.WHITE, c(0xFFA8BCEC), c(0xFF3CE05A), c(0xFF1E6BFF), c(0xFFE4000F), 0.15f, style = STARS, edge = c(0x991E6BFF)),
            Skin("gamegear", "Game Gear", c(0xFF0A1028), c(0xFF25335E), c(0xCC111A3A), c(0xCC223366), Color.WHITE, c(0xFFA8B8E0), c(0xFF3CE05A), c(0xFF39A0FF), c(0xFFFFD400), 0.2f, "monospace", "monospace", GRID),
            Skin("saturn", "Sega Saturn", c(0xFF03030C), c(0xFF10183A), c(0xB30A1030), c(0x991A2660), Color.WHITE, c(0xFFA0B4E0), c(0xFF5AE08A), c(0xFF8EC8FF), c(0xFFFF8A3D), 0.3f, style = ORB),
            Skin("dreamcast", "Dreamcast", c(0xFFFFFFFF), c(0xFFF0F0F0), c(0xF7FFFFFF), c(0xFFF3F3F3), c(0xFF33302E), c(0xFF7D746E), c(0xFF35B34A), c(0xFFF06E14), c(0xFFF06E14), 1.1f, "sans-serif", style = SWIRL, edge = c(0xFFF3C9AA)),
            // Otras clásicas
            Skin("atari", "Atari 2600", c(0xFF1C0F05), c(0xFF5A3A1C), c(0xCC2A1709), c(0xCC4A2C12), Color.WHITE, c(0xFFD8B898), c(0xFF6AE04A), c(0xFFFF6A00), c(0xFFFFC200), 0f, "monospace", "monospace", PIXEL),
            Skin("lynx", "Atari Lynx", c(0xFF141416), c(0xFF34343A), c(0xCC202024), c(0xCC3A3A42), Color.WHITE, c(0xFFB8B8C0), c(0xFF6AE04A), c(0xFFFFB000), c(0xFFFF6A00), 0.1f, "monospace", "monospace", GRID),
            Skin("jaguar", "Atari Jaguar", c(0xFF0A0000), c(0xFF3A0005), c(0xCC1A0204), c(0xCC3A0A0E), Color.WHITE, c(0xFFDAA0A4), c(0xFF6AE04A), c(0xFFFF1A1A), c(0xFFFFB000), 0.15f, style = GRID),
            Skin("neogeo", "Neo Geo", c(0xFF050818), c(0xFF141C48), c(0xCC0A1030), c(0xCC1A2458), Color.WHITE, c(0xFFC8C0A0), c(0xFF5AE08A), c(0xFFE8B84A), c(0xFFFF3D3D), 0.15f, style = STARS, edge = c(0x99E8B84A)),
            Skin("pce", "TurboGrafx-16", c(0xFF140A04), c(0xFF3A1E08), c(0xCC24120A), c(0xCC452810), Color.WHITE, c(0xFFE0C0A0), c(0xFF6AE04A), c(0xFFF06E14), c(0xFFFFC200), 0f, "monospace", "monospace", PIXEL),
            Skin("arcade", "Maquinitas", c(0xFF0C0016), c(0xFF2A0048), c(0xB3180A2E), c(0x99381060), Color.WHITE, c(0xFFC8A8E8), c(0xFF00F0FF), c(0xFFFF2BD6), c(0xFFFFE600), 0.4f, style = GRID),
            // PC y celular
            Skin("windows", "Windows 11", c(0xFFF3F3F3), c(0xFFE4EAF4), c(0xE6FFFFFF), c(0xFFF7F7F7), c(0xFF1A1A1A), c(0xFF5F5F5F), c(0xFF0F7B0F), c(0xFF0067C0), c(0xFF0067C0), 0.6f, "sans-serif-medium", style = MICA, title = "Procesos", upper = false, subtitle = "Administrador de tareas", edge = c(0xFFE0E0E0)),
            Skin("macos", "macOS", c(0xFFF5F5F7), c(0xFFE6E0F5), c(0xE6FFFFFF), c(0xFFF2F2F4), c(0xFF1D1D1F), c(0xFF6E6E73), c(0xFF28C840), c(0xFF007AFF), c(0xFFAF52DE), 1.0f, "sans-serif-medium", style = MICA, title = "Procesos", upper = false, subtitle = "Monitor de Actividad", edge = c(0xFFE0E0E5)),
            Skin("steamdeck", "Steam Deck", c(0xFF0E141B), c(0xFF23262E), c(0xFF1B2028), c(0xFF2A303A), Color.WHITE, c(0xFF8B929A), c(0xFF5BA32B), c(0xFF1A9FFF), c(0xFF1A9FFF), 0.3f, "sans-serif-medium", style = FLAT, title = "Procesos", upper = false, edge = c(0x331A9FFF)),
            Skin("android", "Android", c(0xFFF4FBF0), c(0xFFDDEBD5), c(0xFFFFFFFF), c(0xFFE3EEDC), c(0xFF1A1C18), c(0xFF5A6152), c(0xFF386A20), c(0xFF4F7A36), c(0xFF386A20), 1.6f, "sans-serif-medium", style = FLAT, title = "Procesos", upper = false, edge = c(0xFFD2DECA)),
            Skin("ios", "iPhone", c(0xFFF2F2F7), c(0xFFE5E5EA), c(0xFFFFFFFF), c(0xFFF2F2F7), c(0xFF000000), c(0xFF6C6C70), c(0xFF34C759), c(0xFF007AFF), c(0xFFFF2D55), 1.0f, "sans-serif-medium", style = FLAT, title = "Procesos", upper = false, edge = c(0xFFE0E0E5))
        ).associateBy { it.id }

        /** Consola elegida en ConsLauncher (si Procesos vive dentro del launcher). */
        fun console(ctx: Context): String? = ctx.getSharedPreferences("dash360", Context.MODE_PRIVATE).getString("console", null)
        /** Estilo en uso: el de la consola (automático) o el que elegiste en Temas. */
        fun current(ctx: Context): Skin {
            val p = ctx.getSharedPreferences("procesos", Context.MODE_PRIVATE)
            val mode = p.getString("skin", "auto") ?: "auto"
            if (mode != "auto") return ALL[mode] ?: NEON
            return console(ctx)?.let { ALL[it] } ?: NEON
        }
    }
}

/** Fondo animado según el estilo. */
class SkinBg(ctx: Context, private val s: Skin) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rnd = java.util.Random(7)
    private val pts = List(60) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), 0.3f + rnd.nextFloat(), rnd.nextFloat() * 6f) }
    private val t0 = System.currentTimeMillis()
    private val d = resources.displayMetrics.density
    private fun a(c: Int, al: Int) = (c and 0x00FFFFFF) or (al shl 24)
    private fun blob(c: Canvas, x: Float, y: Float, r: Float, col: Int) { p.shader = RadialGradient(x, y, r, col, 0, Shader.TileMode.CLAMP); c.drawCircle(x, y, r, p); p.shader = null }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val t = (System.currentTimeMillis() - t0) / 1000f
        p.shader = LinearGradient(0f, 0f, 0f, h, s.bg1, s.bg2, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, p); p.shader = null
        var anim = true
        when (s.style) {
            Skin.SPACE -> {
                blob(c, w * (0.2f + 0.1f * sin(t * 0.21f)), h * (0.18f + 0.05f * cos(t * 0.17f)), w * 0.7f, 0x3322D3FF)
                blob(c, w * (0.85f + 0.08f * cos(t * 0.16f)), h * (0.45f + 0.06f * sin(t * 0.13f)), w * 0.65f, 0x30FF3DCB)
                blob(c, w * 0.5f, h * (0.95f + 0.03f * sin(t * 0.3f)), w * 0.8f, 0x223DFFA8)
                stars(c, w, h, t, Color.rgb(180, 230, 255), 90)
                val hz = h * 0.78f; line.strokeWidth = 1.5f; line.color = 0x1822D3FF
                for (k in -10..10) c.drawLine(w / 2 + k * w * 0.03f, hz, w / 2 + k * w * 0.25f, h, line)
                var q = 0.04f; val off = (t * 0.15f) % 1f
                while (q < 1f) { val y = hz + (h - hz) * ((q + 0.04f * off) * (q + 0.04f * off)) * 1.2f; c.drawLine(0f, y, w, y, line); q += 0.08f }
            }
            Skin.BLADES -> { // Xbox 360: barras de luz horizontales y brillo verde
                blob(c, w * 0.5f, h * 0.35f, w * 0.9f, 0x55FFFFFF)
                for (i in 0 until 6) { val y = h * (0.12f + i * 0.16f) + sin(t * 0.4f + i) * 8 * d
                    p.shader = LinearGradient(0f, y, w, y, 0x00FFFFFF, 0x40FFFFFF, Shader.TileMode.MIRROR); c.drawRect(0f, y, w, y + 3 * d, p); p.shader = null }
                blob(c, w * (0.5f + 0.3f * sin(t * 0.2f)), h, w * 0.8f, 0x335DC21E)
            }
            Skin.ORB -> { // esfera de energía (Xbox clásico / Saturn)
                val cx = w * 0.5f; val cy = h * 0.32f
                blob(c, cx, cy, w * (0.75f + 0.05f * sin(t)), a(s.accent, 0x66))
                line.strokeWidth = 2 * d
                for (i in 0 until 5) { line.color = a(s.good, 40 + i * 12); val r = w * (0.2f + i * 0.09f) + 6 * d * sin(t * 1.3f + i)
                    c.drawOval(RectF(cx - r, cy - r * 0.35f, cx + r, cy + r * 0.35f), line) }
                stars(c, w, h, t, s.good, 70)
            }
            Skin.FLAT -> { blob(c, w * 0.9f, h * 0.05f, w * 0.9f, a(s.accent, if (s.light) 0x22 else 0x30)); anim = false }
            Skin.AURORA -> { for (i in 0 until 7) { val x = w * (i / 6f) + 30 * d * sin(t * 0.3f + i)
                p.shader = LinearGradient(x, 0f, x + w * 0.2f, h, a(s.accent, 0x30), 0, Shader.TileMode.CLAMP)
                val path = Path().apply { moveTo(x, 0f); lineTo(x + w * 0.12f, 0f); lineTo(x + w * 0.45f, h); lineTo(x + w * 0.3f, h); close() }; c.drawPath(path, p); p.shader = null }
                stars(c, w, h, t, Color.WHITE, 80) }
            Skin.WAVE -> { // XMB
                for (k in 0 until 3) { val path = Path(); path.moveTo(0f, h * 0.55f)
                    var x = 0f; while (x <= w) { path.lineTo(x, h * (0.55f + k * 0.03f) + sin(x / w * 6.28f * (1.1f + k * 0.3f) + t * (0.5f + k * 0.2f)) * h * 0.05f); x += 8 * d }
                    line.strokeWidth = (2.5f - k * 0.6f) * d; line.color = 0x88FFFFFF.toInt() - k * 0x20000000; c.drawPath(path, line)
                    path.lineTo(w, h); path.lineTo(0f, h); path.close(); p.color = 0x10FFFFFF; c.drawPath(path, p) }
            }
            Skin.PARTICLES -> { blob(c, w * 0.5f, h * 0.2f, w, a(s.accent, 0x44)); stars(c, w, h, t, Color.WHITE, 120)
                line.strokeWidth = d; line.color = 0x22FFFFFF; for (i in 0 until 3) c.drawCircle(w * 0.5f, h * 1.1f, w * (0.6f + i * 0.25f) + 10 * d * sin(t + i), line) }
            Skin.BUBBLES -> for (i in pts.indices.take(18)) { val q = pts[i]; val y = ((q[1] * h - t * 20 * d * q[2]) % h + h) % h
                p.color = 0x33FFFFFF; c.drawCircle(q[0] * w, y, (12 + q[3] * 8) * d, p); line.color = 0x55FFFFFF; line.strokeWidth = d; c.drawCircle(q[0] * w, y, (12 + q[3] * 8) * d, line) }
            Skin.PIXEL -> { // retro: rejilla de pixeles y líneas de TV
                val cell = 6 * d; p.color = a(s.fg, 0x10); var y = 0f
                while (y < h) { c.drawRect(0f, y, w, y + d, p); y += cell / 2 }
                val n = (t * 2).toInt(); for (i in 0 until 14) { val q = pts[(i + n) % pts.size]; p.color = a(s.accent, 0x40)
                    val x = (q[0] * w / cell).toInt() * cell; val yy = (q[1] * h / cell).toInt() * cell; c.drawRect(x, yy, x + cell * 2, yy + cell * 2, p) }
            }
            Skin.STRIPES -> { line.strokeWidth = 2 * d; line.color = a(s.fg, 0x0C); var y = 0f; while (y < h) { c.drawLine(0f, y, w, y, line); y += 6 * d }; anim = false }
            Skin.STARS -> { stars(c, w, h, t, Color.WHITE, 150); blob(c, w * 0.8f, h * 0.15f, w * 0.6f, a(s.accent, 0x33)) }
            Skin.CUBES -> for (i in 0 until 9) { val q = pts[i]; val sz = (30 + q[3] * 10) * d; val x = q[0] * w; val y = ((q[1] * h + t * 15 * d * q[2]) % (h + sz)) - sz
                c.save(); c.rotate(t * 20 * q[2] + i * 30, x, y); p.color = a(s.accent, 0x30); c.drawRect(x - sz / 2, y - sz / 2, x + sz / 2, y + sz / 2, p)
                line.color = a(s.accent, 0x70); line.strokeWidth = 1.5f * d; c.drawRect(x - sz / 2, y - sz / 2, x + sz / 2, y + sz / 2, line); c.restore() }
            Skin.WII -> { line.strokeWidth = 1.2f * d; line.color = 0x14000000; var y = 0f; while (y < h) { c.drawLine(0f, y, w, y, line); y += 5 * d }
                blob(c, w * 0.5f, h * 1.05f, w * 0.9f, 0x2234BEED); anim = false }
            Skin.DOTS -> { p.color = a(s.accent, 0x18); var y = 10 * d; var row = 0
                while (y < h) { var x = if (row % 2 == 0) 10 * d else 22 * d; while (x < w) { c.drawCircle(x, y, 2.2f * d, p); x += 24 * d }; y += 20 * d; row++ }; anim = false }
            Skin.GRID -> { val hz = h * 0.62f; line.strokeWidth = 1.5f * d; line.color = a(s.accent, 0x50)
                for (k in -12..12) c.drawLine(w / 2 + k * w * 0.025f, hz, w / 2 + k * w * 0.3f, h, line)
                var q = 0.0f; val off = (t * 0.25f) % 1f; while (q < 1f) { val y = hz + (h - hz) * (q + 0.08f * off) * (q + 0.08f * off); c.drawLine(0f, y, w, y, line); q += 0.08f }
                blob(c, w * 0.5f, hz, w * 0.6f, a(s.accent2, 0x40)) }
            Skin.SWIRL -> { val cx = w * 0.82f; val cy = h * 0.18f; line.strokeWidth = 9 * d; line.color = a(s.accent, 0x30); line.strokeCap = Paint.Cap.ROUND
                val path = Path(); var ang = t * 0.4; var r = 4 * d; path.moveTo(cx, cy)
                while (r < w * 0.45f) { path.lineTo(cx + (cos(ang) * r).toFloat(), cy + (sin(ang) * r).toFloat()); ang += 0.15; r += 1.6f * d }; c.drawPath(path, line) }
            Skin.MICA -> { blob(c, w * (0.15f + 0.05f * sin(t * 0.2f)), h * 0.1f, w * 0.9f, a(s.accent, 0x30)); blob(c, w * 0.95f, h * (0.6f + 0.05f * cos(t * 0.15f)), w * 0.8f, a(s.accent2, 0x28)) }
            Skin.TOWERS -> { // PS2: torres de luz azul
                for (i in 0 until 12) { val q = pts[i]; val x = q[0] * w; val th = h * (0.15f + q[2] * 0.35f) * (0.8f + 0.2f * sin(t * 0.7f + q[3]))
                    p.shader = LinearGradient(x, h, x, h - th, a(s.accent, 0x70), 0, Shader.TileMode.CLAMP); c.drawRect(x, h - th, x + (10 + q[3] * 4) * d, h, p); p.shader = null }
                stars(c, w, h, t, s.good, 60) }
        }
        if (anim) postInvalidateDelayed(40)
    }
    private fun stars(c: Canvas, w: Float, h: Float, t: Float, col: Int, alpha: Int) {
        for (q in pts) { val y = ((q[1] * h - t * 10 * q[2] * d) % h + h) % h
            p.color = Color.argb((alpha * (0.5f + 0.5f * sin(t * 1.5f + q[3]))).toInt().coerceIn(0, 255), Color.red(col), Color.green(col), Color.blue(col))
            c.drawCircle(q[0] * w, y, 1.4f * q[2] * d, p) }
    }
}
