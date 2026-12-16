package com.monitos.vida

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.util.LruCache
import android.view.View
import org.json.JSONObject
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Avatar chibi (piezas del pack CC0 de nonemo, pintadas en código).
 * Estilos: índice (-1 = "sin" en pelo, pelo largo, barba y lentes).
 * Colores: guardados como color ARGB. sleeveColor = 0 significa "igual que la camisa".
 * mangas: 0 = sin mangas, 1 = cortas, 2 = largas. camisa: 0 = playera, 1 = vestido.
 * piernas: 0 = pantalón, 1 = short, 2 = sin nada.
 */
class AvatarCfg(val v: IntArray) {
    fun get(cat: String): Int = v[KEYS.indexOf(cat)]
    fun with(cat: String, value: Int): AvatarCfg = AvatarCfg(v.copyOf().also { it[KEYS.indexOf(cat)] = value })
    fun encode() = "c3:" + v.joinToString(",")

    companion object {
        val KEYS = listOf(
            "skin", "hair", "hairBack", "hairColor", "eyes", "eyeColor", "mouth", "beard",
            "glasses", "glassesColor", "shirt", "shirtColor", "sleeves", "sleeveColor",
            "pants", "pantsColor", "shoeColor"
        )
        /** Categorías que se eligen con la rueda de color. */
        val COLOR_KEYS = setOf("skin", "hairColor", "eyeColor", "glassesColor", "shirtColor", "sleeveColor", "pantsColor", "shoeColor")

        val DEFAULT = AvatarCfg(intArrayOf(
            Color.rgb(255, 194, 163), 0, -1, Color.rgb(130, 63, 48), 0, Color.BLACK, 0, -1,
            -1, Color.BLACK, 0, Color.rgb(87, 245, 255), 1, 0,
            0, Color.rgb(84, 90, 242), Color.BLACK
        ))

        fun decode(s: String?): AvatarCfg {
            if (s == null || !s.startsWith("c3:")) return DEFAULT
            val p = s.removePrefix("c3:").split(",").mapNotNull { it.trim().toIntOrNull() }
            if (p.size != KEYS.size) return DEFAULT
            return AvatarCfg(p.toIntArray())
        }

        /** Colores rápidos para la piel. */
        val SKIN = intArrayOf(
            Color.rgb(255, 222, 196), Color.rgb(255, 194, 163), Color.rgb(240, 172, 132), Color.rgb(208, 130, 105),
            Color.rgb(170, 104, 74), Color.rgb(133, 80, 62), Color.rgb(103, 58, 52), Color.rgb(72, 44, 40),
            Color.rgb(130, 205, 130), Color.rgb(125, 175, 245), Color.rgb(185, 140, 235), Color.rgb(175, 175, 180)
        )

        /** Colores rápidos para todo lo demás. */
        val QUICK = intArrayOf(
            Color.rgb(32, 30, 36), Color.WHITE, Color.rgb(150, 150, 160), Color.rgb(130, 63, 48), Color.rgb(185, 115, 70),
            Color.rgb(255, 233, 148), Color.rgb(255, 104, 51), Color.rgb(255, 53, 82), Color.rgb(255, 140, 190),
            Color.rgb(143, 0, 255), Color.rgb(190, 150, 255), Color.rgb(60, 110, 255), Color.rgb(87, 245, 255),
            Color.rgb(61, 250, 126), Color.rgb(18, 150, 60)
        )
    }
}

class AvatarKit(private val ctx: Context) {

    private val lists = HashMap<String, List<String>>()
    private val shirtW = ArrayList<Int>()

    // Lienzo a 2x: la cabeza ocupa 290x286 y el cuerpo va abajo
    val unitW = 290f
    val unitH = 330f

    init {
        val txt = ctx.resources.openRawResource(R.raw.avatar_meta).bufferedReader().use { it.readText() }
        val o = JSONObject(txt)
        for (k in listOf("hair", "hairBack", "beard", "glasses", "eyes", "mouth", "shirt", "sleeves", "pants")) {
            val a = o.optJSONArray(k) ?: continue
            lists[k] = (0 until a.length()).map { a.getString(it) }
        }
        o.optJSONArray("shirtW")?.let { a -> for (i in 0 until a.length()) shirtW.add(a.getInt(i)) }
    }

    /** Opciones del selector para cada categoría. */
    fun options(cat: String): List<Int> = when (cat) {
        "sleeves" -> listOf(0, 1, 2)
        "hair", "hairBack", "beard", "glasses" -> listOf(-1) + (lists[cat]?.indices?.toList() ?: emptyList())
        else -> lists[cat]?.indices?.toList() ?: emptyList()
    }

    fun random(): AvatarCfg {
        fun maybe(cat: String, chance: Double) =
            if (Math.random() < chance) options(cat).filter { it >= 0 }.random() else -1
        val q = AvatarCfg.QUICK
        return AvatarCfg(intArrayOf(
            AvatarCfg.SKIN.random(), options("hair").filter { it >= 0 }.random(), maybe("hairBack", 0.35), q.random(),
            (0..3).random(), Color.BLACK, (0..2).random(), maybe("beard", 0.15),
            maybe("glasses", 0.2), q.random(), (0..1).random(), q.random(), (0..2).random(), 0,
            (0..1).random(), q.random(), Color.BLACK
        ))
    }

    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    private fun bmp(name: String): Bitmap? {
        cache.get(name)?.let { return it }
        val id = ctx.resources.getIdentifier(name, "drawable", ctx.packageName)
        if (id == 0) return null
        val b = BitmapFactory.decodeResource(ctx.resources, id, BitmapFactory.Options().apply { inScaled = false }) ?: return null
        cache.put(name, b)
        return b
    }

    private val thumbs = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun thumb(cfg: AvatarCfg, heightPx: Int): Bitmap {
        val key = cfg.encode() + "@" + heightPx
        thumbs.get(key)?.let { return it }
        val b = render(cfg, heightPx)
        thumbs.put(key, b)
        return b
    }

    private val tinted = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Cambia colores exactos de una pieza (p. ej. el azul de la playera) por los elegidos. */
    private fun recolor(name: String, swaps: List<Pair<Int, Int>>): Bitmap? {
        val key = name + swaps.joinToString { "${it.first}>${it.second}" }
        tinted.get(key)?.let { return it }
        val src = bmp(name) ?: return null
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val c = px[i]
            val a = c ushr 24
            if (a == 0) continue
            for ((from, to) in swaps) {
                if (Math.abs(Color.red(c) - Color.red(from)) < 12 && Math.abs(Color.green(c) - Color.green(from)) < 12 &&
                    Math.abs(Color.blue(c) - Color.blue(from)) < 12) {
                    px[i] = (a shl 24) or (to and 0xFFFFFF)
                    break
                }
            }
        }
        val out = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        tinted.put(key, out)
        return out
    }

    /** Ojos: lo negro toma el color elegido y los brillos blancos se quedan. */
    private fun eyeFilter(color: Int): ColorMatrixColorFilter {
        val r = Color.red(color); val g = Color.green(color); val b = Color.blue(color)
        return ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
            1f - r / 255f, 0f, 0f, 0f, r.toFloat(),
            0f, 1f - g / 255f, 0f, 0f, g.toFloat(),
            0f, 0f, 1f - b / 255f, 0f, b.toFloat(),
            0f, 0f, 0f, 1f, 0f
        )))
    }

    private fun skinFilter(color: Int): ColorMatrixColorFilter {
        // el tono base del pack es (255,194,163): se escala cada canal hasta el tono elegido
        val m = ColorMatrix()
        m.setScale(Color.red(color) / 255f, Color.green(color) / 194f, Color.blue(color) / 163f, 1f)
        return ColorMatrixColorFilter(m)
    }

    /**
     * Dibuja el avatar. blink = ojos cerrados; wave = ángulo del brazo saludando (0 = abajo);
     * mouth = boca temporal (-1 = la suya).
     */
    fun render(
        cfg: AvatarCfg, heightPx: Int, blink: Boolean = false, wave: Float = 0f, mouth: Int = -1,
        view: Int = 0, walk: Float = 0f, eyes: Int = -1
    ): Bitmap {
        val hp = heightPx.coerceAtLeast(16)
        val s = hp / unitH
        val out = Bitmap.createBitmap((unitW * s).roundToInt().coerceAtLeast(1), hp, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val plain = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val skinP = Paint(plain).apply { colorFilter = skinFilter(cfg.get("skin")) }
        val skinFlat = Paint(plain).apply { colorFilter = PorterDuffColorFilter(cfg.get("skin") or 0xFF000000.toInt(), PorterDuff.Mode.SRC_IN) }
        val hairP = Paint(plain).apply { colorFilter = PorterDuffColorFilter(cfg.get("hairColor") or 0xFF000000.toInt(), PorterDuff.Mode.SRC_IN) }
        val glassP = Paint(plain).apply { colorFilter = PorterDuffColorFilter(cfg.get("glassesColor") or 0xFF000000.toInt(), PorterDuff.Mode.SRC_IN) }
        val eyeP = Paint(plain).apply { colorFilter = eyeFilter(cfg.get("eyeColor")) }

        fun put(b: Bitmap?, x: Float, y: Float, p: Paint = plain, mirror: Boolean = false, rot: Float = 0f, px: Float = 0f, py: Float = 0f) {
            if (b == null) return
            val r = RectF(x * s, y * s, (x + b.width) * s, (y + b.height) * s)
            c.save()
            if (rot != 0f) c.rotate(rot, px * s, py * s)
            if (mirror) c.scale(-1f, 1f, r.centerX(), r.centerY())
            c.drawBitmap(b, null, r, p)
            c.restore()
        }
        fun draw(name: String?, x: Float, y: Float, p: Paint = plain, mirror: Boolean = false) {
            if (name != null) put(bmp(name), x, y, p, mirror)
        }
        fun item(cat: String, i: Int = cfg.get(cat)): String? = if (i < 0) null else lists[cat]?.getOrNull(i)

        val side = view == 1 || view == 3
        val back = view == 2
        if (view == 3) c.scale(-1f, 1f, out.width / 2f, 0f)
        val sw = sin(walk) * 22f
        val hasHair = item("hair") != null || item("hairBack") != null

        val blue = Color.rgb(84, 90, 242)
        val top = Color.rgb(87, 245, 255)
        val shirtC = cfg.get("shirtColor")
        val pantsC = cfg.get("pantsColor")
        val sleeveC = cfg.get("sleeveColor").let { if (it == 0) shirtC else it }

        if (view == 0) draw(item("hairBack"), 0f, 0f, hairP)
        if (side) draw(item("hairBack"), -14f, 0f, hairP)
        val pants = item("pants")?.let { recolor(it, listOf(blue to pantsC, Color.BLACK to cfg.get("shoeColor"))) }
        val legB = bmp("av_skin_leg")
        if (side) {
            for (an in listOf(sw, -sw)) {
                put(legB, 132f, 265f, skinP, false, an, 145f, 268f); put(pants, 132f, 265f, plain, false, an, 145f, 268f)
            }
        } else {
            for ((x, m, an) in listOf(Triple(116f, false, sw), Triple(148f, true, -sw))) {
                put(legB, x, 265f, skinP, m, an, x + 13f, 268f); put(pants, x, 265f, plain, m, an, x + 13f, 268f)
            }
        }
        val sleeve = when (cfg.get("sleeves")) {
            1 -> lists["sleeves"]?.getOrNull(0)
            2 -> lists["sleeves"]?.getOrNull(1)
            else -> null
        }?.let { recolor(it, listOf(top to sleeveC)) }
        val armB = bmp("av_skin_arm")
        val shirtIdx = cfg.get("shirt").coerceIn(0, 1)
        val sw0 = shirtW.getOrNull(shirtIdx) ?: 70
        val shirt = item("shirt", shirtIdx)?.let { recolor(it, listOf(top to shirtC, blue to pantsC)) }
        if (side) {
            put(armB, 133f, 222f, skinP, false, sw * 1.2f, 145f, 230f); put(sleeve, 133f, 222f, plain, false, sw * 1.2f, 145f, 230f)
            c.save(); c.scale(0.6f, 1f, 145f * s, 0f)
            draw("av_skin_body", 110f, 230f, skinP); put(shirt, 145f - sw0 / 2f, 230f)
            c.restore()
            put(armB, 133f, 222f, skinP, false, -sw * 1.2f, 145f, 230f); put(sleeve, 133f, 222f, plain, false, -sw * 1.2f, 145f, 230f)
        } else {
            put(armB, 86f, 222f, skinP, false, -sw, 98f, 230f); put(sleeve, 86f, 222f, plain, false, -sw, 98f, 230f)
            if (wave == 0f || back) {
                put(armB, 180f, 222f, skinP, true, sw, 192f, 230f); put(sleeve, 180f, 222f, plain, true, sw, 192f, 230f)
            }
            draw("av_skin_body", 110f, 230f, skinP)
            put(shirt, 145f - sw0 / 2f, 230f)
        }
        val headB = bmp("av_skin_head")
        put(headB, 0f, 0f, if (view == 0) skinP else skinFlat)
        if (back) {
            if (hasHair) { c.save(); c.clipRect(0f, 0f, unitW * s, 200f * s); put(headB, 0f, 0f, hairP); c.restore() }
            draw(item("hair"), 0f, 0f, hairP)
            draw(item("hairBack"), 0f, 0f, hairP)
            return out
        }
        val eyesIdx = if (blink) 4 else if (eyes >= 0) eyes else cfg.get("eyes")
        fun face() {
            draw(item("eyes", eyesIdx), 0f, 0f, if (eyesIdx == 3) plain else eyeP)
            draw(item("mouth", if (mouth >= 0) mouth else cfg.get("mouth")), 0f, 0f)
            draw(item("beard"), 0f, 0f, hairP)
            draw(item("glasses"), 0f, 0f, glassP)
        }
        if (side) {
            c.save(); c.translate(32f * s, 0f); c.scale(0.72f, 1f, 145f * s, 0f); face(); c.restore()
            if (hasHair) {
                val clip = android.graphics.Path().apply {
                    moveTo(0f, 0f); lineTo(150f * s, 0f); lineTo(110f * s, 120f * s); lineTo(80f * s, 210f * s); lineTo(0f, 210f * s); close()
                }
                c.save(); c.clipPath(clip); put(headB, 0f, 0f, hairP); c.restore()
            }
            c.save(); c.translate(12f * s, 0f); c.scale(0.9f, 1f, 145f * s, 0f); draw(item("hair"), 0f, 0f, hairP); c.restore()
        } else {
            face()
            draw(item("hair"), 0f, 0f, hairP)
            if (wave != 0f) {
                // brazo derecho levantado, girando desde el hombro
                put(armB, 180f, 222f, skinP, true, -wave, 192f, 230f)
                put(sleeve, 180f, 222f, plain, true, -wave, 192f, 230f)
            }
        }
        return out
    }

    fun idx(cat: String, name: String): Int = lists[cat]?.indexOf(name) ?: -1

    private val frameCache = object : LruCache<String, Bitmap>(14 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Cuadro de animación con caché (walkStep 0..7 = fase de la caminata). */
    fun frame(cfg: AvatarCfg, h: Int, view: Int, walkStep: Int, eyes: Int, mouth: Int, blink: Boolean, wave: Int): Bitmap {
        val key = "${cfg.encode()}|$h|$view|$walkStep|$eyes|$mouth|$blink|$wave"
        frameCache.get(key)?.let { return it }
        val b = render(cfg, h, blink, wave.toFloat(), mouth, view, if (walkStep < 0) 0f else walkStep * (Math.PI.toFloat() / 4f), eyes)
        frameCache.put(key, b)
        return b
    }
}

/** Avatar con vida: respira, parpadea, se voltea, baila, se ríe, camina y reacciona cuando lo tocas. */
class AvatarView(ctx: Context, private val kit: AvatarKit) : View(ctx) {
    var cfg: AvatarCfg = AvatarCfg.DEFAULT
        set(v) { field = v; invalidate() }

    private val actor = AvatarActor(kit)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var last = 0L
    private var running = false

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
        last = now
        actor.update(dt, width.toFloat())
        val h = (height * 0.9f).toInt().coerceAtLeast(16)
        val b = actor.bitmap(cfg, h)
        val w = b.width.toFloat()
        val x = (width - w) / 2f + actor.x * width * 0.25f
        val y = height - b.height - actor.jump * height + actor.bob * height
        canvas.drawBitmap(b, x, y, paint)
        actor.drawBubbles(canvas, x + w / 2, y + b.height * 0.05f, height * 0.08f)
        if (running) postInvalidateOnAnimation()
    }

    /** Reacción al tocarlo (saludo, risa, brinco, corazones…). */
    fun wave() = actor.react()

    override fun onAttachedToWindow() { super.onAttachedToWindow(); running = true; last = 0L; invalidate() }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); running = false }
}
