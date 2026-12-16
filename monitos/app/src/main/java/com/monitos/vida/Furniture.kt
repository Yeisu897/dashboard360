package com.monitos.vida

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.sin

/** Catálogo de muebles: nombre, precio, si va en la pared, color de fábrica. */
object Furn {
    class Kind(val name: String, val price: Int, val wall: Boolean, val color: Int, val emoji: String)
    val kinds = listOf(
        Kind("Cama", 120, false, Color.rgb(90, 140, 230), "🛏️"),
        Kind("Sofá", 150, false, Color.rgb(230, 110, 90), "🛋️"),
        Kind("Mesa", 60, false, Color.rgb(170, 110, 60), "🪵"),
        Kind("Silla", 30, false, Color.rgb(170, 110, 60), "🪑"),
        Kind("Tele", 200, false, Color.rgb(50, 50, 60), "📺"),
        Kind("Planta", 25, false, Color.rgb(60, 170, 80), "🪴"),
        Kind("Lámpara", 40, false, Color.rgb(255, 210, 90), "💡"),
        Kind("Librero", 90, false, Color.rgb(140, 90, 50), "📚"),
        Kind("Alfombra", 50, false, Color.rgb(220, 90, 110), "🟥"),
        Kind("Refri", 160, false, Color.rgb(235, 240, 245), "🧊"),
        Kind("Estufa", 140, false, Color.rgb(200, 200, 210), "🍳"),
        Kind("Cuadro", 35, true, Color.rgb(90, 160, 220), "🖼️"),
        Kind("Reloj", 45, true, Color.rgb(250, 250, 250), "🕒"),
        Kind("Escritorio", 180, false, Color.rgb(120, 80, 50), "💻"),
        Kind("Videojuegos", 220, false, Color.rgb(140, 80, 220), "🎮"),
        Kind("Acuario", 130, false, Color.rgb(80, 180, 240), "🐠"),
        Kind("Ventana", 60, true, Color.rgb(255, 255, 255), "🪟"),
        Kind("Peluche", 35, false, Color.rgb(200, 150, 100), "🧸")
    )
    val PALETTE = intArrayOf(
        Color.rgb(230, 80, 80), Color.rgb(255, 150, 60), Color.rgb(255, 210, 70), Color.rgb(110, 200, 90), Color.rgb(60, 170, 120),
        Color.rgb(80, 180, 240), Color.rgb(90, 120, 230), Color.rgb(160, 100, 230), Color.rgb(240, 120, 180), Color.rgb(170, 110, 60),
        Color.rgb(120, 80, 50), Color.rgb(245, 245, 245), Color.rgb(150, 150, 160), Color.rgb(50, 50, 60)
    )

    private val f = Paint(Paint.ANTI_ALIAS_FLAG)
    private val st = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val r = RectF()
    private val p = Path()

    fun shade(c: Int, k: Float): Int {
        val hsv = FloatArray(3); Color.colorToHSV(c, hsv); hsv[2] = (hsv[2] * k).coerceIn(0f, 1f); return Color.HSVToColor(hsv)
    }

    private fun box(c: Canvas, l: Float, t: Float, rt: Float, b: Float, col: Int, rad: Float, s: Float) {
        f.shader = null
        f.color = shade(col, 0.7f); r.set(l, t + s * 0.03f, rt, b + s * 0.03f); c.drawRoundRect(r, rad, rad, f)
        f.color = col; r.set(l, t, rt, b); c.drawRoundRect(r, rad, rad, f)
        st.color = shade(col, 0.55f); st.strokeWidth = s * 0.025f; c.drawRoundRect(r, rad, rad, st)
    }

    /** Dibuja un mueble con su base (pies) en (cx, by) y tamaño s (≈ alto de una silla). */
    fun draw(c: Canvas, kind: Int, cx: Float, by: Float, s: Float, col: Int, flip: Boolean, t: Float, fish: Int = 0) {
        c.save()
        if (flip) c.scale(-1f, 1f, cx, by)
        f.shader = null; st.shader = null
        when (kind) {
            0 -> { // cama
                box(c, cx - s * 0.9f, by - s * 0.55f, cx + s * 0.9f, by, Color.rgb(150, 100, 60), s * 0.06f, s)
                box(c, cx - s * 0.95f, by - s * 1.0f, cx - s * 0.72f, by, Color.rgb(140, 90, 50), s * 0.06f, s)
                box(c, cx - s * 0.75f, by - s * 0.72f, cx + s * 0.88f, by - s * 0.4f, Color.WHITE, s * 0.1f, s)
                box(c, cx - s * 0.2f, by - s * 0.75f, cx + s * 0.9f, by - s * 0.38f, col, s * 0.1f, s)
                box(c, cx - s * 0.7f, by - s * 0.8f, cx - s * 0.32f, by - s * 0.6f, Color.rgb(250, 250, 255), s * 0.08f, s)
            }
            1 -> { // sofá
                box(c, cx - s * 0.95f, by - s * 0.95f, cx + s * 0.95f, by - s * 0.35f, shade(col, 0.9f), s * 0.18f, s)
                box(c, cx - s * 0.85f, by - s * 0.55f, cx + s * 0.85f, by - s * 0.15f, col, s * 0.12f, s)
                box(c, cx - s * 1.05f, by - s * 0.7f, cx - s * 0.75f, by - s * 0.1f, shade(col, 0.85f), s * 0.12f, s)
                box(c, cx + s * 0.75f, by - s * 0.7f, cx + s * 1.05f, by - s * 0.1f, shade(col, 0.85f), s * 0.12f, s)
                f.color = Color.rgb(80, 60, 40); c.drawRect(cx - s * 0.9f, by - s * 0.12f, cx - s * 0.8f, by, f); c.drawRect(cx + s * 0.8f, by - s * 0.12f, cx + s * 0.9f, by, f)
            }
            2 -> { // mesa
                f.color = shade(col, 0.7f); c.drawRect(cx - s * 0.6f, by - s * 0.62f, cx - s * 0.5f, by, f); c.drawRect(cx + s * 0.5f, by - s * 0.62f, cx + s * 0.6f, by, f)
                box(c, cx - s * 0.75f, by - s * 0.75f, cx + s * 0.75f, by - s * 0.6f, col, s * 0.05f, s)
                f.color = Color.rgb(255, 255, 255); c.drawOval(cx - s * 0.2f, by - s * 0.82f, cx + s * 0.05f, by - s * 0.74f, f)
                f.color = Color.rgb(240, 120, 60); c.drawCircle(cx - s * 0.08f, by - s * 0.8f, s * 0.05f, f)
            }
            3 -> { // silla
                f.color = shade(col, 0.7f); c.drawRect(cx - s * 0.3f, by - s * 0.45f, cx - s * 0.22f, by, f); c.drawRect(cx + s * 0.22f, by - s * 0.45f, cx + s * 0.3f, by, f)
                box(c, cx - s * 0.3f, by - s * 1.0f, cx + s * 0.3f, by - s * 0.85f, col, s * 0.05f, s)
                c.drawRect(cx - s * 0.28f, by - s * 0.9f, cx - s * 0.2f, by - s * 0.45f, f); c.drawRect(cx + s * 0.2f, by - s * 0.9f, cx + s * 0.28f, by - s * 0.45f, f)
                box(c, cx - s * 0.34f, by - s * 0.52f, cx + s * 0.34f, by - s * 0.42f, col, s * 0.04f, s)
            }
            4 -> { // tele con mueble
                box(c, cx - s * 0.8f, by - s * 0.35f, cx + s * 0.8f, by, Color.rgb(150, 100, 60), s * 0.04f, s)
                box(c, cx - s * 0.75f, by - s * 1.25f, cx + s * 0.75f, by - s * 0.42f, col, s * 0.06f, s)
                f.shader = LinearGradient(0f, by - s * 1.2f, 0f, by - s * 0.47f, Color.rgb(60, 140, 220), Color.rgb(140, 220, 120), Shader.TileMode.CLAMP)
                r.set(cx - s * 0.68f, by - s * 1.18f, cx + s * 0.68f, by - s * 0.49f); c.drawRect(r, f); f.shader = null
                f.color = Color.argb(140, 255, 255, 255); c.drawCircle(cx + sin(t * 2f) * s * 0.4f, by - s * 0.8f, s * 0.12f, f)
                f.color = Color.rgb(40, 40, 45); c.drawRect(cx - s * 0.08f, by - s * 0.43f, cx + s * 0.08f, by - s * 0.35f, f)
            }
            5 -> { // planta
                val sway = sin(t * 1.3f) * s * 0.03f
                f.color = Color.rgb(200, 110, 70); p.reset(); p.moveTo(cx - s * 0.28f, by - s * 0.45f); p.lineTo(cx + s * 0.28f, by - s * 0.45f)
                p.lineTo(cx + s * 0.2f, by); p.lineTo(cx - s * 0.2f, by); p.close(); c.drawPath(p, f)
                for (k in 0 until 7) {
                    val a = -1.2f + k * 0.4f
                    f.color = if (k % 2 == 0) col else shade(col, 0.75f)
                    c.save(); c.rotate(a * 40f + sway * 10f, cx, by - s * 0.45f)
                    c.drawOval(cx - s * 0.12f, by - s * 1.35f, cx + s * 0.12f, by - s * 0.45f, f); c.restore()
                }
            }
            6 -> { // lámpara de pie
                f.color = Color.rgb(80, 80, 90); c.drawRect(cx - s * 0.03f, by - s * 1.5f, cx + s * 0.03f, by, f)
                c.drawOval(cx - s * 0.25f, by - s * 0.08f, cx + s * 0.25f, by + s * 0.03f, f)
                f.color = col; p.reset(); p.moveTo(cx - s * 0.18f, by - s * 1.85f); p.lineTo(cx + s * 0.18f, by - s * 1.85f)
                p.lineTo(cx + s * 0.32f, by - s * 1.45f); p.lineTo(cx - s * 0.32f, by - s * 1.45f); p.close(); c.drawPath(p, f)
            }
            7 -> { // librero
                box(c, cx - s * 0.55f, by - s * 1.6f, cx + s * 0.55f, by, col, s * 0.04f, s)
                val bookCols = intArrayOf(Color.rgb(220, 70, 70), Color.rgb(70, 130, 220), Color.rgb(240, 200, 60), Color.rgb(80, 180, 100), Color.rgb(160, 90, 200))
                for (sh in 0 until 3) {
                    val y = by - s * (0.12f + sh * 0.5f)
                    f.color = shade(col, 0.6f); c.drawRect(cx - s * 0.48f, y - s * 0.4f, cx + s * 0.48f, y, f)
                    var x = cx - s * 0.45f; var k = sh
                    while (x < cx + s * 0.4f) {
                        val bw = s * (0.07f + (k % 3) * 0.02f)
                        f.color = bookCols[k % 5]; c.drawRect(x, y - s * (0.28f + (k % 2) * 0.08f), x + bw, y, f)
                        x += bw + s * 0.01f; k += 2
                    }
                }
            }
            8 -> { // alfombra (va plana en el piso)
                f.color = shade(col, 0.8f); c.drawOval(cx - s * 1.3f, by - s * 0.35f, cx + s * 1.3f, by + s * 0.35f, f)
                f.color = col; c.drawOval(cx - s * 1.15f, by - s * 0.28f, cx + s * 1.15f, by + s * 0.28f, f)
                st.color = Color.argb(120, 255, 255, 255); st.strokeWidth = s * 0.03f; c.drawOval(cx - s * 0.8f, by - s * 0.18f, cx + s * 0.8f, by + s * 0.18f, st)
            }
            9 -> { // refri
                box(c, cx - s * 0.45f, by - s * 1.9f, cx + s * 0.45f, by, col, s * 0.1f, s)
                st.color = shade(col, 0.6f); st.strokeWidth = s * 0.025f; c.drawLine(cx - s * 0.45f, by - s * 1.2f, cx + s * 0.45f, by - s * 1.2f, st)
                f.color = Color.rgb(150, 150, 160); c.drawRect(cx + s * 0.28f, by - s * 1.7f, cx + s * 0.34f, by - s * 1.35f, f); c.drawRect(cx + s * 0.28f, by - s * 1.05f, cx + s * 0.34f, by - s * 0.7f, f)
                f.color = Color.rgb(255, 90, 90); c.drawCircle(cx - s * 0.15f, by - s * 1.55f, s * 0.05f, f)
            }
            10 -> { // estufa
                box(c, cx - s * 0.55f, by - s * 0.9f, cx + s * 0.55f, by, col, s * 0.05f, s)
                f.color = Color.rgb(40, 40, 45); r.set(cx - s * 0.4f, by - s * 0.65f, cx + s * 0.4f, by - s * 0.15f); c.drawRoundRect(r, s * 0.05f, s * 0.05f, f)
                f.color = Color.rgb(255, 140, 40); c.drawRect(cx - s * 0.3f, by - s * 0.3f, cx + s * 0.3f, by - s * 0.22f, f)
                f.color = Color.rgb(60, 60, 70); c.drawOval(cx - s * 0.45f, by - s * 1.0f, cx - s * 0.05f, by - s * 0.88f, f); c.drawOval(cx + s * 0.05f, by - s * 1.0f, cx + s * 0.45f, by - s * 0.88f, f)
                f.color = Color.rgb(90, 90, 100); r.set(cx + s * 0.1f, by - s * 1.18f, cx + s * 0.4f, by - s * 0.95f); c.drawRoundRect(r, s * 0.04f, s * 0.04f, f)
                f.color = Color.argb((100 + 60 * sin(t * 3f)).toInt().coerceIn(0, 255), 255, 255, 255); c.drawCircle(cx + s * 0.25f, by - s * 1.3f - (t * 20f % 20f) * s * 0.01f, s * 0.06f, f)
            }
            11 -> { // cuadro (pared): cx,by = centro
                box(c, cx - s * 0.5f, by - s * 0.38f, cx + s * 0.5f, by + s * 0.38f, Color.rgb(170, 120, 60), s * 0.03f, s)
                f.color = Color.rgb(200, 235, 255); c.drawRect(cx - s * 0.42f, by - s * 0.3f, cx + s * 0.42f, by + s * 0.3f, f)
                f.color = col; p.reset(); p.moveTo(cx - s * 0.42f, by + s * 0.3f); p.lineTo(cx - s * 0.1f, by - s * 0.12f); p.lineTo(cx + s * 0.1f, by + s * 0.1f)
                p.lineTo(cx + s * 0.22f, by - s * 0.02f); p.lineTo(cx + s * 0.42f, by + s * 0.3f); p.close(); c.drawPath(p, f)
                f.color = Color.rgb(255, 210, 60); c.drawCircle(cx + s * 0.22f, by - s * 0.15f, s * 0.07f, f)
            }
            12 -> { // reloj (pared)
                f.color = shade(col, 0.7f); c.drawCircle(cx, by, s * 0.32f, f)
                f.color = col; c.drawCircle(cx, by, s * 0.27f, f)
                st.color = Color.rgb(40, 40, 50); st.strokeWidth = s * 0.03f
                c.drawLine(cx, by, cx + sin(t * 0.2f) * s * 0.15f, by - kotlin.math.cos(t * 0.2f) * s * 0.15f, st)
                c.drawLine(cx, by, cx + sin(t * 2f) * s * 0.22f, by - kotlin.math.cos(t * 2f) * s * 0.22f, st)
            }
            13 -> { // escritorio con compu
                f.color = shade(col, 0.7f); c.drawRect(cx - s * 0.75f, by - s * 0.65f, cx - s * 0.65f, by, f); c.drawRect(cx + s * 0.65f, by - s * 0.65f, cx + s * 0.75f, by, f)
                box(c, cx + s * 0.2f, by - s * 0.65f, cx + s * 0.7f, by, col, s * 0.03f, s)
                box(c, cx - s * 0.85f, by - s * 0.78f, cx + s * 0.85f, by - s * 0.62f, col, s * 0.04f, s)
                box(c, cx - s * 0.4f, by - s * 1.35f, cx + s * 0.3f, by - s * 0.88f, Color.rgb(50, 50, 60), s * 0.04f, s)
                f.color = Color.rgb(90, 200, 255); c.drawRect(cx - s * 0.35f, by - s * 1.3f, cx + s * 0.25f, by - s * 0.93f, f)
                f.color = Color.rgb(50, 50, 60); c.drawRect(cx - s * 0.08f, by - s * 0.88f, cx, by - s * 0.78f, f)
            }
            14 -> { // consola de videojuegos con tele chiquita
                box(c, cx - s * 0.7f, by - s * 0.3f, cx + s * 0.7f, by, Color.rgb(150, 100, 60), s * 0.04f, s)
                box(c, cx - s * 0.6f, by - s * 1.05f, cx + s * 0.6f, by - s * 0.36f, Color.rgb(40, 40, 48), s * 0.05f, s)
                val k = ((t * 2f).toInt() % 3)
                f.color = intArrayOf(Color.rgb(255, 90, 90), Color.rgb(90, 200, 120), Color.rgb(90, 140, 255))[k]
                c.drawRect(cx - s * 0.52f, by - s * 0.98f, cx + s * 0.52f, by - s * 0.43f, f)
                f.color = Color.WHITE; c.drawRect(cx - s * 0.1f + sin(t * 3f) * s * 0.3f, by - s * 0.7f, cx + s * 0.02f + sin(t * 3f) * s * 0.3f, by - s * 0.58f, f)
                box(c, cx - s * 0.25f, by - s * 0.5f, cx + s * 0.25f, by - s * 0.32f, col, s * 0.06f, s)
            }
            15 -> { // acuario (los peces que pescaron)
                box(c, cx - s * 0.6f, by - s * 0.45f, cx + s * 0.6f, by, Color.rgb(120, 80, 50), s * 0.04f, s)
                f.color = Color.argb(200, 120, 200, 255); r.set(cx - s * 0.58f, by - s * 1.15f, cx + s * 0.58f, by - s * 0.47f); c.drawRect(r, f)
                st.color = Color.rgb(200, 230, 255); st.strokeWidth = s * 0.03f; c.drawRect(r, st)
                f.color = Color.rgb(60, 160, 80); for (k in 0 until 4) c.drawOval(cx - s * 0.5f + k * s * 0.3f, by - s * 0.75f, cx - s * 0.44f + k * s * 0.3f, by - s * 0.48f, f)
                val n = (fish.coerceAtMost(6)).coerceAtLeast(2)
                for (k in 0 until n) {
                    val fx = cx + sin(t * (0.6f + k * 0.17f) + k) * s * 0.42f
                    val fy = by - s * (0.65f + (k % 3) * 0.14f)
                    f.color = intArrayOf(Color.rgb(255, 140, 40), Color.rgb(255, 210, 60), Color.rgb(240, 80, 120))[k % 3]
                    c.drawOval(fx - s * 0.07f, fy - s * 0.04f, fx + s * 0.07f, fy + s * 0.04f, f)
                }
            }
            16 -> { // ventana (pared)
                box(c, cx - s * 0.5f, by - s * 0.45f, cx + s * 0.5f, by + s * 0.45f, col, s * 0.03f, s)
                f.color = Color.rgb(150, 210, 255); c.drawRect(cx - s * 0.42f, by - s * 0.37f, cx + s * 0.42f, by + s * 0.37f, f)
                st.color = col; st.strokeWidth = s * 0.05f; c.drawLine(cx, by - s * 0.37f, cx, by + s * 0.37f, st); c.drawLine(cx - s * 0.42f, by, cx + s * 0.42f, by, st)
                f.color = Color.WHITE; c.drawOval(cx - s * 0.3f, by - s * 0.25f, cx - s * 0.05f, by - s * 0.15f, f)
            }
            else -> { // peluche
                f.color = shade(col, 0.8f); c.drawCircle(cx - s * 0.2f, by - s * 0.75f, s * 0.1f, f); c.drawCircle(cx + s * 0.2f, by - s * 0.75f, s * 0.1f, f)
                f.color = col; c.drawOval(cx - s * 0.28f, by - s * 0.42f, cx + s * 0.28f, by, f); c.drawCircle(cx, by - s * 0.58f, s * 0.24f, f)
                f.color = Color.rgb(40, 30, 30); c.drawCircle(cx - s * 0.08f, by - s * 0.62f, s * 0.03f, f); c.drawCircle(cx + s * 0.08f, by - s * 0.62f, s * 0.03f, f)
                f.color = shade(col, 1.3f); c.drawOval(cx - s * 0.08f, by - s * 0.55f, cx + s * 0.08f, by - s * 0.45f, f)
            }
        }
        c.restore()
    }
}
