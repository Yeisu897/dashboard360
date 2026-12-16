package com.monitos.vida

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class GameView(val act: MainActivity) : View(act) {
    val kit = AvatarKit(act)
    val world = World.load(act, kit)
    private val dp = resources.displayMetrics.density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rr = RectF()
    private val path = Path()
    private val bold: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
    private val med: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    // cámara de la isla
    private var camX = 1250f
    private var camY = 820f
    private var zoom = 0f

    var mode = 0          // 0 isla, 1 casa, 2 editor, 3 lista, 4 noticias
    private var cardId = -1
    private var cardMenu = false
    private var cardSay = ""
    private var cardSayUntil = 0f
    private var houseIdx = 0
    private var selFurni = -1
    private var catScroll = 0f
    private var listScroll = 0f
    private var newsScroll = 0f

    // editor
    private var edTarget: Monito? = null
    private var edName = ""
    private var edCfg = AvatarCfg.DEFAULT
    private var edPers = 0
    private var edJob = 0
    private var edHome = 0
    private var edCat = 1
    private var edScroll = 0f
    private val edAgent = Agent(kit)

    private var msg = ""
    private var msgUntil = 0f
    private val speech = HashMap<Int, Pair<String, Float>>()
    private var t = 0f
    private var last = 0L
    var running = true
    private val hits = ArrayList<Pair<RectF, () -> Unit>>()
    private var saveIn = 20f
    private var held = -1

    private class Tree(val x: Float, val y: Float, val s: Float, val kind: Int)
    private val trees = ArrayList<Tree>()
    private val flowers = ArrayList<Triple<Float, Float, Int>>()
    private val roads = listOf(
        floatArrayOf(120f, 470f, 2480f, 470f), floatArrayOf(1400f, 470f, 1400f, 1560f), floatArrayOf(1400f, 1180f, 2350f, 1180f),
        floatArrayOf(1400f, 1300f, 860f, 1300f), floatArrayOf(2300f, 470f, 2300f, 780f), floatArrayOf(150f, 880f, 1400f, 880f),
        floatArrayOf(1400f, 800f, 1580f, 800f), floatArrayOf(1900f, 400f, 1900f, 470f), floatArrayOf(1250f, 1110f, 1400f, 1110f)
    ) + P.houses.mapIndexed { i, (hx, hy) -> if (i < 4) floatArrayOf(hx, hy + 10f, hx, 470f) else floatArrayOf(hx, hy + 10f, hx, 880f) }

    private val edCats = listOf(
        "Piel" to "skin", "Pelo" to "hair", "Pelo largo" to "hairBack", "Color pelo" to "hairColor", "Ojos" to "eyes",
        "Color ojos" to "eyeColor", "Boca" to "mouth", "Barba" to "beard", "Lentes" to "glasses", "Color lentes" to "glassesColor",
        "Ropa" to "shirt", "Color ropa" to "shirtColor", "Mangas" to "sleeves", "Color mangas" to "sleeveColor",
        "Pantalón" to "pants", "Color pantalón" to "pantsColor", "Zapatos" to "shoeColor"
    )

    private val scaleDet = ScaleGestureDetector(act, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            if (mode != 0 || held >= 0) return false
            val fx = toWX(d.focusX); val fy = toWY(d.focusY)
            zoom = (zoom * d.scaleFactor).coerceIn(minZoom(), maxZoom())
            camX = fx - (d.focusX - width / 2f) / zoom; camY = fy - (d.focusY - height / 2f) / zoom
            clampCam(); pinching = true
            return true
        }
    })
    private var pinching = false

    init {
        world.monitos.forEach { attach(it) }
        val rnd = java.util.Random(42)
        var tries = 0
        while (trees.size < 95 && tries < 3000) {
            tries++
            val x = 120f + rnd.nextFloat() * (P.W - 240f); val y = 150f + rnd.nextFloat() * (P.H - 260f)
            if (P.blocked(x, y, 40f) || P.inLake(x, y, 60f) || nearRoad(x, y, 70f) || hypot(x - P.plaza.first, y - P.plaza.second) < 170f) continue
            if (x in 650f..960f && y in 1240f..1360f) continue
            trees.add(Tree(x, y, 0.8f + rnd.nextFloat() * 0.5f, rnd.nextInt(3)))
        }
        for (k in 0 until 220) {
            val x = 100f + rnd.nextFloat() * (P.W - 200f); val y = 120f + rnd.nextFloat() * (P.H - 220f)
            if (P.blocked(x, y) || P.inLake(x, y, 20f) || nearRoad(x, y, 40f)) continue
            flowers.add(Triple(x, y, rnd.nextInt(4)))
        }
        world.monitos.filter { it.state != St.INSIDE }.forEach { if (P.blocked(it.x, it.y) || P.inLake(it.x, it.y)) { it.x = 1400f; it.y = 520f } }
    }

    private fun nearRoad(x: Float, y: Float, d: Float): Boolean = roads.any { r ->
        val vx = r[2] - r[0]; val vy = r[3] - r[1]; val l2 = vx * vx + vy * vy
        val k = (((x - r[0]) * vx + (y - r[1]) * vy) / l2).coerceIn(0f, 1f)
        hypot(x - (r[0] + vx * k), y - (r[1] + vy * k)) < d
    }

    fun attach(m: Monito) { m.agent = Agent(kit).also { if (m.sleeping()) it.custom("sleep") } }
    private fun toast(s: String) { msg = s; msgUntil = t + 2.6f }

    private fun minZoom() = max(width / P.W, height / P.H)
    private fun maxZoom() = height / 380f
    private fun toWX(sx: Float) = (sx - width / 2f) / zoom + camX
    private fun toWY(sy: Float) = (sy - height / 2f) / zoom + camY
    private fun clampCam() {
        val hw = width / 2f / zoom; val hh = height / 2f / zoom
        camX = camX.coerceIn(min(hw, P.W / 2), max(P.W - hw, P.W / 2)); camY = camY.coerceIn(min(hh, P.H / 2), max(P.H - hh, P.H / 2))
    }

    // =================================================================== bucle
    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else min(0.05f, (now - last) / 1e9f)
        last = now; t += dt
        if (zoom == 0f && width > 0) { zoom = (min(width, height) / 800f).coerceIn(minZoom(), maxZoom()); clampCam() }
        if (running) update(dt)
        hits.clear()
        when (mode) {
            0 -> drawIsland(c)
            1 -> drawHouse(c)
            2 -> drawEditor(c)
            3 -> drawList(c)
            else -> drawNews(c)
        }
        if (cardId >= 0 && (mode == 0 || mode == 1)) drawCard(c)
        if (t < msgUntil) {
            val u = min(width, height).toFloat()
            text.typeface = med; text.textSize = u * 0.04f
            val tw = text.measureText(msg)
            rr.set(width / 2f - tw / 2 - u * 0.04f, height * 0.13f, width / 2f + tw / 2 + u * 0.04f, height * 0.13f + u * 0.08f)
            fill.shader = null; fill.color = Color.argb(225, 40, 40, 55); c.drawRoundRect(rr, u * 0.04f, u * 0.04f, fill)
            txt(c, msg, width / 2f, rr.centerY() + u * 0.014f, u * 0.04f, Color.WHITE, Paint.Align.CENTER, med)
        }
        postInvalidateOnAnimation()
    }

    private fun update(dt: Float) {
        val sdt = dt * world.speed
        val gm = dt * 2f * world.speed
        world.gameMin += gm
        for (m in world.monitos.toList()) sim(m, sdt, gm)
        if (downActive && !moved && pendingMonito >= 0 && held < 0 && t - downT > 0.45f && mode == 0) pickUp(pendingMonito)
        edAgent.update(dt, 1f)
        saveIn -= dt
        if (saveIn <= 0f) { saveIn = 20f; world.save(act) }
    }

    // =================================================================== vida de los monitos
    private fun sim(m: Monito, sdt: Float, gm: Float) {
        val a = m.agent ?: return
        m.energy += if (m.sleeping()) 0.4f * gm else -0.055f * gm
        m.hunger -= 0.065f * gm
        m.fun_ += if (m.state == St.PLAY || m.state == St.FISH) 0.35f * gm else -0.05f * gm
        m.social -= if (m.state == St.CHAT) -1.2f * gm else 0.04f * gm
        m.energy = m.energy.coerceIn(0f, 100f); m.hunger = m.hunger.coerceIn(0f, 100f)
        m.fun_ = m.fun_.coerceIn(0f, 100f); m.social = m.social.coerceIn(0f, 100f)
        if (m.wish == 0 && !m.sleeping()) { m.wishCool -= gm; if (m.wishCool <= 0f) newWish(m) }
        when (m.state) {
            St.WALK -> {
                val dx = m.tx - m.x; val dy = m.ty - m.y; val d = hypot(dx, dy)
                val step = 95f * sdt
                if (d <= step + 1f) {
                    m.x = m.tx; m.y = m.ty; a.clear(); m.state = St.IDLE; m.timer = 2f
                    val f = m.arrive; m.arrive = null; f?.invoke()
                } else { m.x += dx / d * step; m.y += dy / d * step; a.walkDir(dx, dy, sdt) }
            }
            St.INSIDE -> if (world.gameMin >= m.until) leave(m)
            St.FISH -> {
                a.view = 3
                if (Math.random() < sdt * 0.05) catchFish(m)
                if (world.gameMin >= m.until) { a.clear(); m.state = St.IDLE; m.timer = 1f }
            }
            St.PLAY -> {
                if (world.gameMin >= m.until) { a.clear(); m.state = St.IDLE; m.timer = 1f }
                else if (a.action == null) a.start(listOf("dance", "jump", "spin", "laugh", "dance").random(), 2.6f)
            }
            St.CHAT -> {
                m.timer -= sdt
                world.byId(m.partner)?.let { o -> if (a.action == "talk") a.face(o.x - m.x) }
                if (m.timer <= 0f) {
                    val o = world.byId(m.partner)
                    if (o != null && o.state == St.CHAT && o.partner == m.id) resolveChat(m, o)
                    else { a.clear(); m.state = St.IDLE; m.timer = 1f }
                }
            }
            St.HELD -> a.held()
            St.IDLE -> { m.timer -= sdt; if (m.timer <= 0f) decide(m) }
        }
        a.update(sdt, 1f)
    }

    private fun walkTo(m: Monito, x: Float, y: Float, label: String, then: () -> Unit) {
        m.state = St.WALK; m.tx = x; m.ty = y; m.activity = label; m.arrive = then
    }

    private fun goInside(m: Monito, place: Int, activity: String, untilMin: Float, label: String) {
        val (dx, dy) = P.door(place)
        walkTo(m, dx, dy, label) { enter(m, place, activity, untilMin) }
    }

    private fun enter(m: Monito, place: Int, activity: String, untilMin: Float) {
        m.state = St.INSIDE; m.place = place; m.until = untilMin; m.activity = activity
        m.ix = 0.2f + Math.random().toFloat() * 0.6f; m.iy = 0.45f + Math.random().toFloat() * 0.45f
        val a = m.agent ?: return
        if (activity == "Durmiendo") a.custom("sleep") else a.clear()
    }

    private fun leave(m: Monito) {
        val (dx, dy) = P.door(m.place)
        m.x = dx; m.y = dy + 8f
        when (m.activity) {
            "Durmiendo" -> m.energy = max(m.energy, 96f)
            "Comiendo", "Comiendo en casa" -> m.hunger = 100f
            "Trabajando" -> { world.money += 80; if (Math.random() < 0.3) world.log("💼 ${m.name} terminó su turno (+$80)") }
            "Cocinando" -> { world.money += 70; m.hunger = 100f }
            "Estudiando" -> { world.money += 20; m.fun_ -= 5f; if (Math.random() < 0.25) world.log("📚 ${m.name} sacó 10 en el examen") }
            "Descansando", "De visita" -> { m.energy = min(100f, m.energy + 20f); m.fun_ = min(100f, m.fun_ + 15f) }
        }
        m.place = -1; m.state = St.IDLE; m.timer = 0.5f; m.activity = "Paseando"
        m.agent?.clear()
    }

    private fun goFish(m: Monito, untilMin: Float, label: String) {
        val x = 715f + Math.random().toFloat() * 80f
        walkTo(m, x, 1306f, "Va a pescar") {
            m.state = St.FISH; m.until = untilMin; m.activity = label
            m.agent?.custom("fish"); m.agent?.view = 3
        }
    }

    private fun goPlay(m: Monito) {
        val ang = Math.random() * Math.PI * 2; val r = 140 + Math.random() * 60
        val x = P.park.first + (cos(ang) * r).toFloat(); val y = P.park.second + (sin(ang) * r * 0.6).toFloat()
        walkTo(m, x, y, "Va al parque") {
            m.state = St.PLAY; m.until = world.gameMin + 60f + (Math.random() * 60).toFloat(); m.activity = "Jugando en el parque"
        }
    }

    private fun randomSpot(): Pair<Float, Float> {
        repeat(30) {
            val x = 180f + Math.random().toFloat() * (P.W - 360f); val y = 500f + Math.random().toFloat() * (P.H - 650f)
            if (!P.blocked(x, y, 20f) && !P.inLake(x, y, 50f)) return x to y
        }
        return P.plaza
    }

    private fun wander(m: Monito) {
        val (x, y) = if (Math.random() < 0.3) (P.plaza.first + (Math.random().toFloat() - 0.5f) * 240f) to (P.plaza.second + (Math.random().toFloat() - 0.5f) * 120f) else randomSpot()
        walkTo(m, x, y, "Paseando") { m.timer = 3f + Math.random().toFloat() * 5f }
    }

    private fun partnerOf(m: Monito) = m.rel.entries.firstOrNull { it.value.status == 3 }?.key ?: -1

    private fun seekChat(m: Monito, forced: Monito? = null): Boolean {
        val cands = world.monitos.filter { it !== m && (it.state == St.IDLE || (it.state == St.WALK && it.activity == "Paseando")) }
        val o = forced ?: run {
            if (cands.isEmpty()) return false
            val ws = cands.map { c -> val r = m.rel[c.id]; if (r == null) 1.2f else if (r.status == -1) 0.3f else 1f + max(0, r.v) / 30f }
            var k = Math.random().toFloat() * ws.sum(); var pick = cands[0]
            for (i in cands.indices) { k -= ws[i]; if (k <= 0f) { pick = cands[i]; break } }
            pick
        }
        if (o.state == St.INSIDE) leave(o)
        o.state = St.IDLE; o.timer = 25f; o.arrive = null; o.agent?.clear(); o.activity = "Esperando a ${m.name}"
        val side = if (m.x < o.x) -55f else 55f
        walkTo(m, o.x + side, o.y, "Va con ${o.name}") {
            if (hypot(o.x - m.x, o.y - m.y) < 90f && o.state == St.IDLE) startChat(m, o, 6f)
        }
        return true
    }

    private fun startChat(a: Monito, b: Monito, secs: Float) {
        for ((x, y) in listOf(a to b, b to a)) {
            x.state = St.CHAT; x.partner = y.id; x.timer = secs; x.arrive = null; x.activity = "Platicando con ${y.name}"
            x.agent?.custom("talk"); x.agent?.face(y.x - x.x)
        }
    }

    private fun resolveChat(a: Monito, b: Monito) {
        val comp = compat(a.pers, b.pers) + (-6..6).random()
        val ra = a.relOf(b.id); val rb = b.relOf(a.id)
        val old = ra.status
        ra.v = (ra.v + comp).coerceIn(-100, 100); rb.v = ra.v
        var ns = when { ra.v <= -20 -> -1; old == 3 && ra.v >= 40 -> 3; ra.v >= 70 -> 2; ra.v >= 30 -> 1; else -> 0 }
        if (ns in 1..2 && ra.v >= 55 && partnerOf(a) == -1 && partnerOf(b) == -1 &&
            (a.pers == 4 || b.pers == 4 || Math.random() < 0.3) && Math.random() < 0.35) ns = 3
        ra.status = ns; rb.status = ns
        if (ns != old) {
            val s = when (ns) {
                -1 -> "💢 ${a.name} y ${b.name} se pelearon y ahora son rivales"
                1 -> if (old < 1) "🙂 ${a.name} y ${b.name} ahora son amigos" else "${a.name} y ${b.name} se distanciaron un poco"
                2 -> "🤝 ${a.name} y ${b.name} ahora son mejores amigos"
                3 -> "💕 ¡${a.name} y ${b.name} ahora son novios!"
                else -> "${a.name} y ${b.name} ya no se hablan tanto"
            }
            world.log(s); toast(s)
        }
        for (x in listOf(a, b)) {
            x.social = min(100f, x.social + 30f); x.fun_ = min(100f, x.fun_ + 8f)
            x.state = St.IDLE; x.timer = 2.5f; x.activity = "Paseando"; x.agent?.clear()
            if (comp > 0) x.agent?.happy() else x.agent?.angry()
            if (ns == 3 && comp > 0) repeat(3) { x.agent?.bubble("♥", Color.rgb(255, 70, 110)) }
        }
        if (a.wish == 3 && a.wishTarget == b.id) fulfill(a)
        if (b.wish == 3 && b.wishTarget == a.id) fulfill(b)
    }

    private fun catchFish(m: Monito) {
        m.fish++; world.fishTotal++
        val rare = Math.random() < 0.06
        val earn = if (m.job == 3) (if (rare) 60 else 15) else (if (rare) 30 else 5)
        world.money += earn
        m.agent?.bubble(if (rare) "🐠" else "🐟", Color.rgb(40, 140, 230))
        if (rare) world.log("🐠 ${m.name} pescó un pez dorado (+$$earn)")
    }

    private fun newWish(m: Monito) {
        m.wishCool = 500f + (Math.random() * 700).toFloat()
        var w = (1..4).random()
        if (w == 3) {
            val o = world.monitos.filter { it !== m && (m.rel[it.id]?.v ?: 0) < 15 }.randomOrNull()
            if (o == null) w = 1 else m.wishTarget = o.id
        }
        m.wish = w
        m.agent?.bubble("!", Color.rgb(255, 170, 0))
    }

    private fun fulfill(m: Monito) {
        m.wish = 0; world.money += 25; m.fun_ = min(100f, m.fun_ + 25f)
        m.agent?.happy(); m.agent?.bubble("✨", Color.rgb(255, 190, 0))
        world.log("✨ Cumpliste el deseo de ${m.name} (+$25)"); toast("✨ ¡${m.name} está feliz! +$25")
    }

    private fun decide(m: Monito) {
        val hr = world.hour; val now = world.gameMin
        val dayStart = (world.day - 1) * 1440f
        if (hr >= 22 || hr < 7 || m.energy < 15f) {
            val wake = if (hr >= 22) dayStart + 1440f + 7 * 60f else if (hr < 7) dayStart + 7 * 60f else now + 180f
            goInside(m, m.home, "Durmiendo", wake, "Va a dormir"); return
        }
        if (m.hunger < 35f) {
            if (Math.random() < 0.6) goInside(m, P.CAFE, "Comiendo", now + 45f, "Va a comer")
            else goInside(m, m.home, "Comiendo en casa", now + 40f, "Va a comer a casa")
            return
        }
        if (!world.weekend && m.workedDay != world.day) {
            when (m.job) {
                1 -> if (hr in 9..15) { m.workedDay = world.day; goInside(m, P.OFFICE, "Trabajando", dayStart + 17 * 60f, "Va al trabajo"); return }
                2 -> if (hr in 8..13) { m.workedDay = world.day; goInside(m, P.SCHOOL, "Estudiando", dayStart + 15 * 60f, "Va a la escuela"); return }
                3 -> if (hr in 8..14) { m.workedDay = world.day; goFish(m, dayStart + 16 * 60f, "Pescando (trabajo)"); return }
                4 -> if (hr in 9..15) { m.workedDay = world.day; goInside(m, P.CAFE, "Cocinando", dayStart + 17 * 60f, "Va a cocinar"); return }
            }
        }
        val opts = listOf("fish", "play", "chat", "home", "wander", "study")
        val ws = floatArrayOf(
            1f + (if (m.pers == 6) 1.5f else 0f) + (100f - m.fun_) / 80f,
            1f + (100f - m.fun_) / 40f + (if (m.pers == 0) 1f else 0f),
            1f + (100f - m.social) / 30f + (if (m.pers == 1) -0.6f else 0f) + (if (m.pers == 4) 0.8f else 0f),
            0.5f + (if (m.pers == 2) 2f else 0f) + (100f - m.energy) / 60f,
            1.2f + (if (m.pers == 6) 1f else 0f),
            if (m.pers == 3) 1.2f else 0.15f
        )
        var k = Math.random().toFloat() * ws.sum(); var pick = opts[0]
        for (i in opts.indices) { k -= ws[i]; if (k <= 0f) { pick = opts[i]; break } }
        when (pick) {
            "fish" -> goFish(m, now + 80f + (Math.random() * 60).toFloat(), "Pescando")
            "play" -> goPlay(m)
            "chat" -> if (!seekChat(m)) wander(m)
            "home" -> goInside(m, m.home, "Descansando", now + 90f, "Va a casa")
            "study" -> goInside(m, P.SCHOOL, "Estudiando", now + 90f, "Va a estudiar")
            else -> wander(m)
        }
    }

    private fun command(m: Monito, what: String) {
        if (m.state == St.INSIDE) leave(m)
        if (m.state == St.CHAT) { world.byId(m.partner)?.let { o -> o.state = St.IDLE; o.timer = 1f; o.agent?.clear() } }
        m.agent?.clear(); m.state = St.IDLE
        val now = world.gameMin
        when (what) {
            "work" -> when (m.job) {
                2 -> goInside(m, P.SCHOOL, "Estudiando", now + 240f, "Va a la escuela")
                3 -> goFish(m, now + 240f, "Pescando (trabajo)")
                4 -> goInside(m, P.CAFE, "Cocinando", now + 240f, "Va a cocinar")
                else -> goInside(m, P.OFFICE, "Trabajando", now + 240f, "Va al trabajo")
            }
            "study" -> goInside(m, P.SCHOOL, "Estudiando", now + 120f, "Va a estudiar")
            "fish" -> goFish(m, now + 120f, "Pescando")
            "play" -> goPlay(m)
            "sleep" -> goInside(m, m.home, "Durmiendo", now + 300f, "Va a dormir")
            "eat" -> goInside(m, P.CAFE, "Comiendo", now + 45f, "Va a comer")
            "home" -> goInside(m, m.home, "Descansando", now + 90f, "Va a casa")
            "chat" -> if (!seekChat(m)) toast("No hay nadie libre para platicar")
        }
        m.agent?.start("wave", 1.2f)
    }

    // =================================================================== agarrar y soltar
    private fun pickUp(id: Int) {
        val m = world.byId(id) ?: return
        if (m.state == St.INSIDE) return
        if (m.state == St.CHAT) world.byId(m.partner)?.let { o -> o.state = St.IDLE; o.timer = 1f; o.agent?.clear() }
        m.state = St.HELD; m.arrive = null; m.activity = "¡Lo cargas!"
        m.agent?.held(); held = id; pendingMonito = -1
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    private fun drop(m: Monito) {
        held = -1
        m.agent?.clear()
        val other = world.monitos.firstOrNull { it !== m && it.state != St.INSIDE && it.state != St.HELD && hypot(it.x - m.x, it.y - m.y) < 70f }
        val b = buildingAt(m.x, m.y - 30f)
        when {
            other != null -> { startChat(m, other, 6f); toast("¡${m.name} y ${other.name} a platicar!") }
            b != null -> {
                when (b) {
                    P.CAFE -> enter(m, b, "Comiendo", world.gameMin + 45f)
                    P.OFFICE -> enter(m, b, "Trabajando", world.gameMin + 180f)
                    P.SCHOOL -> enter(m, b, "Estudiando", world.gameMin + 120f)
                    else -> enter(m, b, if (b == m.home) "Descansando" else "De visita", world.gameMin + 90f)
                }
                toast("${m.name} entró a ${P.placeName(b)}")
            }
            P.inLake(m.x, m.y) -> {
                val ang = kotlin.math.atan2((m.y - P.lakeCy) / P.lakeRy, (m.x - P.lakeCx) / P.lakeRx)
                m.x = P.lakeCx + cos(ang) * (P.lakeRx + 30f); m.y = P.lakeCy + sin(ang) * (P.lakeRy + 30f)
                m.state = St.IDLE; m.timer = 2f; m.activity = "Paseando"
                m.agent?.start("surprised", 1.4f); m.agent?.bubble("💦", Color.rgb(60, 160, 240)); m.fun_ = min(100f, m.fun_ + 10f)
                toast("¡Splash! ${m.name} se dio un chapuzón")
            }
            else -> { m.state = St.IDLE; m.timer = 2.5f; m.activity = "Paseando"; m.agent?.start("surprised", 1.2f) }
        }
    }

    private fun buildingAt(x: Float, y: Float): Int? {
        P.houses.forEachIndexed { i, (hx, hy) -> if (x in hx - 115..hx + 115 && y in hy - 230..hy + 10) return i }
        if (x in P.office.first - 155..P.office.first + 155 && y in P.office.second - 350..P.office.second + 10) return P.OFFICE
        if (x in P.school.first - 175..P.school.first + 175 && y in P.school.second - 250..P.school.second + 10) return P.SCHOOL
        if (x in P.cafe.first - 135..P.cafe.first + 135 && y in P.cafe.second - 185..P.cafe.second + 10) return P.CAFE
        return null
    }

    // =================================================================== dibujo: isla
    private fun nightF(): Float {
        val h = (world.gameMin % 1440f) / 60f
        return when { h < 5.5f -> 1f; h < 7f -> 1f - (h - 5.5f) / 1.5f; h < 18.5f -> 0f; h < 20.5f -> (h - 18.5f) / 2f; else -> 1f }
    }

    private fun drawIsland(c: Canvas) {
        val W = width.toFloat(); val H = height.toFloat()
        c.drawColor(Color.rgb(70, 175, 230))
        c.save()
        c.translate(W / 2, H / 2); c.scale(zoom, zoom); c.translate(-camX, -camY)
        drawWorld(c, toWX(0f) - 150, toWX(W) + 150, toWY(0f) - 300, toWY(H) + 150)
        c.restore()
        drawNight(c, W, H)
        drawHud(c, W, H)
    }

    private var exporting = false

    private fun drawWorld(c: Canvas, vl: Float, vr: Float, vt: Float, vb: Float) {
        // mar con olitas
        stroke.shader = null; stroke.strokeWidth = 5f; stroke.color = Color.argb(110, 255, 255, 255)
        for (k in 0 until 14) {
            val off = sin(t * 0.8f + k) * 10f
            rr.set(20f - k % 3 * 6f + off, 20f + off, P.W - 20f - off, P.H - 20f - off)
            if (k < 3) c.drawRoundRect(rr, 240f, 240f, stroke)
        }
        fill.shader = null; fill.color = Color.rgb(245, 225, 160); rr.set(40f, 40f, P.W - 40f, P.H - 40f); c.drawRoundRect(rr, 220f, 220f, fill)
        fill.color = Color.rgb(120, 200, 90); rr.set(85f, 85f, P.W - 85f, P.H - 85f); c.drawRoundRect(rr, 190f, 190f, fill)
        // pasto con manchas
        fill.color = Color.rgb(108, 190, 80)
        for (k in 0 until 40) { val x = (k * 397f) % (P.W - 300f) + 150f; val y = (k * 251f) % (P.H - 300f) + 150f; c.drawOval(x - 120f, y - 50f, x + 120f, y + 50f, fill) }
        // caminos
        for (r in roads) {
            stroke.color = Color.rgb(215, 190, 130); stroke.strokeWidth = 76f; c.drawLine(r[0], r[1], r[2], r[3], stroke)
            stroke.color = Color.rgb(238, 218, 160); stroke.strokeWidth = 62f; c.drawLine(r[0], r[1], r[2], r[3], stroke)
        }
        // plaza
        fill.color = Color.rgb(225, 215, 200); c.drawOval(P.plaza.first - 190f, P.plaza.second - 100f, P.plaza.first + 190f, P.plaza.second + 100f, fill)
        stroke.color = Color.rgb(200, 185, 165); stroke.strokeWidth = 4f
        for (k in 1..3) c.drawOval(P.plaza.first - 190f * k / 3.5f, P.plaza.second - 100f * k / 3.5f, P.plaza.first + 190f * k / 3.5f, P.plaza.second + 100f * k / 3.5f, stroke)
        // lago
        fill.color = Color.rgb(230, 215, 160); c.drawOval(P.lakeCx - P.lakeRx - 22, P.lakeCy - P.lakeRy - 18, P.lakeCx + P.lakeRx + 22, P.lakeCy + P.lakeRy + 18, fill)
        fill.shader = RadialGradient(P.lakeCx, P.lakeCy, P.lakeRx, Color.rgb(40, 130, 210), Color.rgb(90, 190, 240), Shader.TileMode.CLAMP)
        c.drawOval(P.lakeCx - P.lakeRx, P.lakeCy - P.lakeRy, P.lakeCx + P.lakeRx, P.lakeCy + P.lakeRy, fill); fill.shader = null
        stroke.color = Color.argb(90, 255, 255, 255); stroke.strokeWidth = 4f
        for (k in 0 until 6) {
            val ph = (t * 0.3f + k / 6f) % 1f
            val cx = P.lakeCx - 200f + (k * 97 % 300); val cy = P.lakeCy - 100f + (k * 53 % 200)
            c.drawOval(cx - 40f * ph - 10, cy - 14f * ph - 4, cx + 40f * ph + 10, cy + 14f * ph + 4, stroke)
        }
        // muelle
        fill.color = Color.rgb(150, 100, 60); c.drawRect(690f, 1282f, 930f, 1322f, fill)
        stroke.color = Color.rgb(110, 70, 40); stroke.strokeWidth = 3f
        var px = 700f; while (px < 930f) { c.drawLine(px, 1282f, px, 1322f, stroke); px += 24f }
        fill.color = Color.rgb(110, 70, 40); for (x in listOf(700f, 780f, 860f)) c.drawRect(x, 1322f, x + 10f, 1345f, fill)
        // flores
        val fc = intArrayOf(Color.rgb(255, 90, 120), Color.rgb(255, 220, 60), Color.WHITE, Color.rgb(170, 120, 255))
        for ((x, y, k) in flowers) {
            if (x < vl || x > vr || y < vt || y > vb) continue
            fill.color = fc[k]; c.drawCircle(x, y, 7f, fill); fill.color = Color.rgb(255, 230, 120); c.drawCircle(x, y, 3f, fill)
        }
        // cosas ordenadas por profundidad
        val items = ArrayList<Pair<Float, () -> Unit>>()
        for (tr in trees) if (tr.x in vl..vr && tr.y in vt..vb + 200) items.add(tr.y to { tree(c, tr) })
        P.houses.forEachIndexed { i, (hx, hy) -> if (hx in vl - 200..vr + 200) items.add(hy to { house(c, i, false) }) }
        items.add(P.office.second to { office(c, false) })
        items.add(P.school.second to { school(c, false) })
        items.add(P.cafe.second to { cafe(c, false) })
        items.add(P.park.second + 40f to { park(c) })
        for (x in listOf(400f, 800f, 1100f, 1650f, 2100f)) items.add(445f to { lamp(c, x, 440f, false) })
        if (!exporting) for (m in world.monitos) if (m.state != St.INSIDE && m.state != St.HELD) items.add(m.y to { drawMonito(c, m, 0f) })
        items.sortBy { it.first }
        for ((_, f) in items) f()
        if (!exporting) world.byId(held)?.let { drawMonito(c, it, 40f) }
    }

    private fun drawNight(c: Canvas, W: Float, H: Float) {
        // noche
        val nf = nightF()
        if (nf > 0f) {
            fill.shader = null; fill.color = Color.argb((nf * 150).toInt(), 10, 20, 70); c.drawRect(0f, 0f, W, H, fill)
            c.save(); c.translate(W / 2, H / 2); c.scale(zoom, zoom); c.translate(-camX, -camY)
            P.houses.indices.forEach { house(c, it, true) }
            office(c, true); school(c, true); cafe(c, true)
            for (x in listOf(400f, 800f, 1100f, 1650f, 2100f)) lamp(c, x, 440f, true)
            c.restore()
        }
    }

    private fun tree(c: Canvas, tr: Tree) {
        val s = tr.s * 60f; val sw = sin(t * 1.1f + tr.x) * 3f
        fill.shader = null; fill.color = Color.argb(50, 0, 0, 0); c.drawOval(tr.x - s * 0.8f, tr.y - s * 0.15f, tr.x + s * 0.8f, tr.y + s * 0.2f, fill)
        fill.color = Color.rgb(130, 85, 50); c.drawRect(tr.x - s * 0.13f, tr.y - s * 1.2f, tr.x + s * 0.13f, tr.y, fill)
        val g1 = intArrayOf(Color.rgb(60, 150, 60), Color.rgb(80, 170, 70), Color.rgb(50, 135, 80))[tr.kind]
        val g2 = intArrayOf(Color.rgb(90, 185, 80), Color.rgb(120, 200, 90), Color.rgb(80, 170, 100))[tr.kind]
        if (tr.kind == 2) {
            fill.color = g1; path.reset(); path.moveTo(tr.x + sw, tr.y - s * 2.6f); path.lineTo(tr.x + s * 0.8f, tr.y - s * 0.8f); path.lineTo(tr.x - s * 0.8f, tr.y - s * 0.8f); path.close(); c.drawPath(path, fill)
            fill.color = g2; path.reset(); path.moveTo(tr.x + sw, tr.y - s * 2.6f); path.lineTo(tr.x + s * 0.2f, tr.y - s * 0.9f); path.lineTo(tr.x - s * 0.8f, tr.y - s * 0.8f); path.close(); c.drawPath(path, fill)
        } else {
            fill.color = g1; c.drawCircle(tr.x - s * 0.4f + sw, tr.y - s * 1.4f, s * 0.6f, fill); c.drawCircle(tr.x + s * 0.4f + sw, tr.y - s * 1.4f, s * 0.6f, fill)
            fill.color = g2; c.drawCircle(tr.x + sw, tr.y - s * 1.85f, s * 0.7f, fill)
            if (tr.kind == 1) { fill.color = Color.rgb(230, 60, 60); for (k in 0 until 4) c.drawCircle(tr.x - s * 0.5f + k * s * 0.33f + sw, tr.y - s * (1.3f + (k % 2) * 0.5f), s * 0.09f, fill) }
        }
    }

    private val wallsExt = intArrayOf(Color.rgb(255, 240, 215), Color.rgb(215, 235, 255), Color.rgb(225, 250, 215), Color.rgb(255, 220, 230), Color.rgb(240, 225, 255), Color.rgb(255, 245, 200))
    private val roofs = intArrayOf(Color.rgb(220, 80, 70), Color.rgb(70, 120, 210), Color.rgb(70, 160, 90), Color.rgb(220, 110, 160), Color.rgb(140, 90, 200), Color.rgb(230, 160, 50))

    private fun badge(c: Canvas, x: Float, y: Float, s: String) {
        if (exporting) return
        text.typeface = bold; text.textSize = 26f
        val tw = text.measureText(s)
        rr.set(x - tw / 2 - 14f, y - 30f, x + tw / 2 + 14f, y + 8f)
        fill.shader = null; fill.color = Color.argb(230, 255, 255, 255); c.drawRoundRect(rr, 19f, 19f, fill)
        stroke.color = Color.argb(60, 0, 0, 0); stroke.strokeWidth = 2f; c.drawRoundRect(rr, 19f, 19f, stroke)
        txt(c, s, x, y - 2f, 26f, Color.rgb(60, 60, 70), Paint.Align.CENTER, bold)
    }

    private fun house(c: Canvas, i: Int, lights: Boolean) {
        val (hx, hy) = P.houses[i]
        if (lights) {
            val on = world.monitos.any { it.place == i && !it.sleeping() }
            if (!on) return
            fill.shader = null; fill.color = Color.argb(230, 255, 220, 120)
            c.drawRect(hx - 80f, hy - 110f, hx - 40f, hy - 70f, fill); c.drawRect(hx + 40f, hy - 110f, hx + 80f, hy - 70f, fill)
            fill.shader = RadialGradient(hx, hy - 90f, 140f, Color.argb(90, 255, 210, 100), Color.TRANSPARENT, Shader.TileMode.CLAMP); c.drawCircle(hx, hy - 90f, 140f, fill); fill.shader = null
            return
        }
        fill.shader = null; fill.color = Color.argb(55, 0, 0, 0); c.drawOval(hx - 135f, hy - 18f, hx + 135f, hy + 18f, fill)
        fill.color = Color.rgb(150, 110, 100); c.drawRect(hx + 50f, hy - 230f, hx + 80f, hy - 160f, fill)
        fill.shader = LinearGradient(0f, hy - 140f, 0f, hy, wallsExt[i], Furn.shade(wallsExt[i], 0.85f), Shader.TileMode.CLAMP)
        c.drawRect(hx - 110f, hy - 140f, hx + 110f, hy, fill); fill.shader = null
        fill.color = roofs[i]; path.reset(); path.moveTo(hx - 135f, hy - 132f); path.lineTo(hx, hy - 235f); path.lineTo(hx + 135f, hy - 132f); path.close(); c.drawPath(path, fill)
        stroke.color = Furn.shade(roofs[i], 0.7f); stroke.strokeWidth = 8f; c.drawPath(path, stroke)
        fill.color = Furn.shade(roofs[i], 0.75f); rr.set(hx - 24f, hy - 72f, hx + 24f, hy); c.drawRoundRect(rr, 20f, 20f, fill); c.drawRect(hx - 24f, hy - 40f, hx + 24f, hy, fill)
        fill.color = Color.rgb(255, 215, 80); c.drawCircle(hx + 14f, hy - 34f, 4f, fill)
        for (wx in listOf(hx - 80f, hx + 40f)) {
            fill.color = Color.rgb(170, 220, 255); c.drawRect(wx, hy - 110f, wx + 40f, hy - 70f, fill)
            stroke.color = Color.WHITE; stroke.strokeWidth = 5f; c.drawRect(wx, hy - 110f, wx + 40f, hy - 70f, stroke)
            c.drawLine(wx + 20f, hy - 110f, wx + 20f, hy - 70f, stroke); c.drawLine(wx, hy - 90f, wx + 40f, hy - 90f, stroke)
        }
        fill.color = Color.WHITE; c.drawCircle(hx, hy - 175f, 20f, fill)
        txt(c, "${i + 1}", hx, hy - 166f, 26f, roofs[i], Paint.Align.CENTER, bold)
        val inside = world.monitos.filter { it.place == i }
        if (inside.isNotEmpty()) badge(c, hx, hy - 245f, (if (inside.any { it.sleeping() }) "💤" else "🏠") + inside.size)
    }

    private fun office(c: Canvas, lights: Boolean) {
        val (x, y) = P.office
        if (lights) {
            val any = world.monitos.any { it.place == P.OFFICE }
            fill.shader = null
            for (r in 0 until 7) for (k in 0 until 5) if (any || (r * 7 + k * 3) % 5 == 0) {
                fill.color = Color.argb(220, 255, 225, 130); c.drawRect(x - 125f + k * 52f, y - 320f + r * 40f, x - 95f + k * 52f, y - 295f + r * 40f, fill)
            }
            return
        }
        fill.shader = null; fill.color = Color.argb(55, 0, 0, 0); c.drawOval(x - 175f, y - 20f, x + 175f, y + 20f, fill)
        fill.shader = LinearGradient(x - 150f, 0f, x + 150f, 0f, Color.rgb(150, 170, 200), Color.rgb(100, 120, 150), Shader.TileMode.CLAMP)
        c.drawRect(x - 150f, y - 345f, x + 150f, y, fill); fill.shader = null
        fill.color = Color.rgb(80, 95, 120); c.drawRect(x - 160f, y - 360f, x + 160f, y - 335f, fill)
        for (r in 0 until 7) for (k in 0 until 5) { fill.color = Color.rgb(180, 220, 250); c.drawRect(x - 125f + k * 52f, y - 320f + r * 40f, x - 95f + k * 52f, y - 295f + r * 40f, fill) }
        fill.color = Color.rgb(120, 200, 240); c.drawRect(x - 35f, y - 60f, x + 35f, y, fill)
        stroke.color = Color.rgb(70, 80, 100); stroke.strokeWidth = 4f; c.drawLine(x, y - 60f, x, y, stroke)
        fill.color = Color.rgb(40, 60, 100); rr.set(x - 90f, y - 395f, x + 90f, y - 362f); c.drawRoundRect(rr, 8f, 8f, fill)
        txt(c, "OFICINA", x, y - 369f, 26f, Color.WHITE, Paint.Align.CENTER, bold)
        val n = world.monitos.count { it.place == P.OFFICE }
        if (n > 0) badge(c, x, y - 405f, "💼$n")
    }

    private fun school(c: Canvas, lights: Boolean) {
        val (x, y) = P.school
        if (lights) {
            if (world.monitos.none { it.place == P.SCHOOL }) return
            fill.shader = null; fill.color = Color.argb(220, 255, 225, 130)
            for (k in 0 until 3) { c.drawRect(x - 150f + k * 40f, y - 140f, x - 122f + k * 40f, y - 100f, fill); c.drawRect(x + 70f + k * 40f, y - 140f, x + 98f + k * 40f, y - 100f, fill) }
            return
        }
        fill.shader = null; fill.color = Color.argb(55, 0, 0, 0); c.drawOval(x - 185f, y - 20f, x + 185f, y + 20f, fill)
        fill.color = Color.rgb(200, 90, 70); c.drawRect(x - 170f, y - 180f, x + 170f, y, fill)
        stroke.color = Color.argb(60, 255, 255, 255); stroke.strokeWidth = 2f
        var by = y - 170f; while (by < y) { c.drawLine(x - 170f, by, x + 170f, by, stroke); by += 18f }
        fill.color = Color.rgb(240, 235, 225); path.reset(); path.moveTo(x - 190f, y - 175f); path.lineTo(x, y - 255f); path.lineTo(x + 190f, y - 175f); path.close(); c.drawPath(path, fill)
        fill.color = Color.WHITE; c.drawCircle(x, y - 205f, 24f, fill)
        stroke.color = Color.rgb(50, 50, 60); stroke.strokeWidth = 4f
        val hrA = (world.hour % 12 + world.minute / 60f) / 12f * 6.283f; val mnA = world.minute / 60f * 6.283f
        c.drawLine(x, y - 205f, x + sin(hrA) * 12f, y - 205f - cos(hrA) * 12f, stroke); c.drawLine(x, y - 205f, x + sin(mnA) * 18f, y - 205f - cos(mnA) * 18f, stroke)
        for (k in 0 until 3) {
            fill.color = Color.rgb(180, 220, 250)
            c.drawRect(x - 150f + k * 40f, y - 140f, x - 122f + k * 40f, y - 100f, fill); c.drawRect(x + 70f + k * 40f, y - 140f, x + 98f + k * 40f, y - 100f, fill)
        }
        fill.color = Color.rgb(120, 70, 50); c.drawRect(x - 40f, y - 80f, x + 40f, y, fill)
        stroke.color = Color.rgb(90, 50, 35); stroke.strokeWidth = 3f; c.drawLine(x, y - 80f, x, y, stroke)
        stroke.color = Color.rgb(160, 160, 170); stroke.strokeWidth = 5f; c.drawLine(x + 150f, y - 180f, x + 150f, y - 320f, stroke)
        fill.color = Color.rgb(60, 160, 90); path.reset(); path.moveTo(x + 152f, y - 318f)
        path.quadTo(x + 185f, y - 312f + sin(t * 4f) * 6f, x + 215f, y - 305f); path.lineTo(x + 215f, y - 275f)
        path.quadTo(x + 185f, y - 282f + sin(t * 4f + 1f) * 6f, x + 152f, y - 288f); path.close(); c.drawPath(path, fill)
        fill.color = Color.rgb(250, 240, 200); rr.set(x - 90f, y - 98f, x + 90f, y - 82f)
        txt(c, "ESCUELA", x, y - 150f, 26f, Color.WHITE, Paint.Align.CENTER, bold)
        val n = world.monitos.count { it.place == P.SCHOOL }
        if (n > 0) badge(c, x, y - 265f, "📚$n")
    }

    private fun cafe(c: Canvas, lights: Boolean) {
        val (x, y) = P.cafe
        if (lights) {
            fill.shader = null; fill.color = Color.argb(220, 255, 225, 130); c.drawRect(x - 110f, y - 100f, x - 30f, y - 40f, fill); c.drawRect(x + 30f, y - 100f, x + 110f, y - 40f, fill)
            fill.shader = RadialGradient(x, y - 60f, 180f, Color.argb(80, 255, 200, 100), Color.TRANSPARENT, Shader.TileMode.CLAMP); c.drawCircle(x, y - 60f, 180f, fill); fill.shader = null
            return
        }
        fill.shader = null; fill.color = Color.argb(55, 0, 0, 0); c.drawOval(x - 150f, y - 18f, x + 150f, y + 18f, fill)
        fill.color = Color.rgb(250, 235, 210); c.drawRect(x - 130f, y - 160f, x + 130f, y, fill)
        fill.color = Color.rgb(160, 100, 70); c.drawRect(x - 140f, y - 175f, x + 140f, y - 158f, fill)
        for (k in 0 until 8) {
            fill.color = if (k % 2 == 0) Color.rgb(230, 70, 70) else Color.WHITE
            path.reset(); val l = x - 140f + k * 35f
            path.moveTo(l, y - 135f); path.lineTo(l + 35f, y - 135f); path.lineTo(l + 35f, y - 105f); path.quadTo(l + 17f, y - 92f, l, y - 105f); path.close(); c.drawPath(path, fill)
        }
        fill.color = Color.rgb(180, 220, 250); c.drawRect(x - 110f, y - 100f, x - 30f, y - 40f, fill); c.drawRect(x + 30f, y - 100f, x + 110f, y - 40f, fill)
        fill.color = Color.rgb(140, 90, 60); c.drawRect(x - 22f, y - 75f, x + 22f, y, fill)
        fill.color = Color.rgb(90, 60, 40); rr.set(x - 70f, y - 215f, x + 70f, y - 178f); c.drawRoundRect(rr, 10f, 10f, fill)
        txt(c, "CAFÉ ☕", x, y - 187f, 26f, Color.rgb(255, 240, 210), Paint.Align.CENTER, bold)
        for (tx in listOf(x - 170f, x + 170f)) {
            fill.color = Color.rgb(140, 90, 60); c.drawRect(tx - 3f, y - 70f, tx + 3f, y + 30f, fill)
            fill.color = Color.rgb(240, 90, 80); path.reset(); path.moveTo(tx - 50f, y - 60f); path.quadTo(tx, y - 100f, tx + 50f, y - 60f); path.close(); c.drawPath(path, fill)
            fill.color = Color.WHITE; c.drawOval(tx - 30f, y + 20f, tx + 30f, y + 34f, fill)
        }
        val n = world.monitos.count { it.place == P.CAFE }
        if (n > 0) badge(c, x, y - 225f, "☕$n")
    }

    private fun park(c: Canvas) {
        val (x, y) = P.park
        fill.shader = null; fill.color = Color.rgb(95, 180, 75); c.drawOval(x - 200f, y - 110f, x + 200f, y + 110f, fill)
        fill.color = Color.rgb(200, 200, 210); c.drawOval(x - 90f, y - 45f, x + 90f, y + 45f, fill)
        fill.color = Color.rgb(90, 180, 240); c.drawOval(x - 76f, y - 36f, x + 76f, y + 36f, fill)
        fill.color = Color.rgb(200, 200, 210); c.drawRect(x - 10f, y - 70f, x + 10f, y, fill)
        fill.color = Color.argb(200, 200, 235, 255)
        for (k in 0 until 6) {
            val ph = (t * 1.2f + k / 6f) % 1f; val ang = k * 1.047f
            c.drawCircle(x + cos(ang) * 50f * ph, y - 75f + 120f * ph * ph - 70f * ph + sin(ang) * 10f, 6f * (1f - ph * 0.5f), fill)
        }
        fill.color = Color.rgb(150, 100, 60)
        for (bx in listOf(x - 160f, x + 120f)) { c.drawRect(bx, y + 50f, bx + 60f, y + 60f, fill); c.drawRect(bx, y + 30f, bx + 60f, y + 38f, fill) }
        fill.color = Color.rgb(90, 60, 40); rr.set(x + 120f, y - 120f, x + 220f, y - 88f); c.drawRoundRect(rr, 8f, 8f, fill)
        txt(c, "PARQUE", x + 170f, y - 96f, 22f, Color.WHITE, Paint.Align.CENTER, bold)
    }

    private fun lamp(c: Canvas, x: Float, y: Float, lights: Boolean) {
        if (lights) {
            fill.shader = RadialGradient(x, y - 110f, 120f, Color.argb(120, 255, 220, 120), Color.TRANSPARENT, Shader.TileMode.CLAMP); c.drawCircle(x, y - 110f, 120f, fill); fill.shader = null
            fill.color = Color.rgb(255, 240, 170); c.drawCircle(x, y - 110f, 12f, fill); return
        }
        fill.shader = null; fill.color = Color.rgb(70, 70, 80); c.drawRect(x - 4f, y - 110f, x + 4f, y, fill)
        fill.color = Color.rgb(240, 230, 190); c.drawCircle(x, y - 110f, 12f, fill)
    }

    private fun drawMonito(c: Canvas, m: Monito, lift: Float) {
        val a = m.agent ?: return
        val hpx = ((110f * zoom) / 6f).roundToInt().coerceIn(3, 80) * 6
        val b = a.bitmap(m.cfg, hpx)
        val bw = b.width / zoom; val bh = b.height / zoom
        val jy = a.jump * 330f - a.bob * 110f + lift
        fill.shader = null; fill.color = Color.argb(60, 0, 0, 0); c.drawOval(m.x - 28f, m.y - 8f, m.x + 28f, m.y + 7f, fill)
        rr.set(m.x - bw / 2, m.y - bh - jy, m.x + bw / 2, m.y - jy)
        val top = rr.top
        c.drawBitmap(b, null, rr, bmp)
        if (m.state == St.FISH) {
            val bob = sin(t * 3f) * 4f
            stroke.color = Color.rgb(120, 80, 40); stroke.strokeWidth = 5f; c.drawLine(m.x - 22f, m.y - 45f, m.x - 95f, m.y - 115f, stroke)
            stroke.color = Color.argb(200, 255, 255, 255); stroke.strokeWidth = 1.5f; c.drawLine(m.x - 95f, m.y - 115f, m.x - 150f, m.y + 14f + bob, stroke)
            fill.color = Color.rgb(240, 60, 60); c.drawCircle(m.x - 150f, m.y + 14f + bob, 7f, fill)
            fill.color = Color.WHITE; c.drawCircle(m.x - 150f, m.y + 10f + bob, 4f, fill)
        }
        if (zoom > 0.5f) {
            text.typeface = bold; text.textSize = 20f
            val tw = text.measureText(m.name)
            rr.set(m.x - tw / 2 - 10f, m.y + 10f, m.x + tw / 2 + 10f, m.y + 38f)
            fill.color = if (m.id == cardId) Color.argb(230, 255, 170, 0) else Color.argb(150, 0, 0, 0); c.drawRoundRect(rr, 14f, 14f, fill)
            txt(c, m.name, m.x, m.y + 31f, 20f, Color.WHITE, Paint.Align.CENTER, bold)
        }
        if (m.wish != 0 && m.state != St.HELD) {
            val wy = top - 26f - abs(sin(t * 4f)) * 10f
            fill.color = Color.rgb(255, 200, 0); c.drawCircle(m.x + 30f, wy, 20f, fill)
            stroke.color = Color.WHITE; stroke.strokeWidth = 3f; c.drawCircle(m.x + 30f, wy, 20f, stroke)
            txt(c, "!", m.x + 30f, wy + 10f, 30f, Color.WHITE, Paint.Align.CENTER, bold)
        }
        a.drawBubbles(c, m.x, top, 28f)
        speech[m.id]?.let { (s, until) -> if (t < until) balloon(c, m.x, top - 14f, s, 24f) else speech.remove(m.id) }
    }

    private fun balloon(c: Canvas, x: Float, y: Float, s: String, size: Float) {
        text.typeface = med; text.textSize = size
        val tw = text.measureText(s)
        rr.set(x - tw / 2 - size * 0.7f, y - size * 2f, x + tw / 2 + size * 0.7f, y - size * 0.3f)
        fill.shader = null; fill.color = Color.WHITE; c.drawRoundRect(rr, size * 0.8f, size * 0.8f, fill)
        path.reset(); path.moveTo(x - size * 0.4f, rr.bottom - 1f); path.lineTo(x, y); path.lineTo(x + size * 0.4f, rr.bottom - 1f); path.close(); c.drawPath(path, fill)
        stroke.color = Color.argb(70, 0, 0, 0); stroke.strokeWidth = 2f; c.drawRoundRect(rr, size * 0.8f, size * 0.8f, stroke)
        txt(c, s, x, rr.centerY() + size * 0.35f, size, Color.rgb(50, 50, 60), Paint.Align.CENTER, med)
    }

    // =================================================================== HUD
    private fun pill(c: Canvas, x: Float, y: Float, s: String, size: Float, bg: Int, fg: Int, align: Paint.Align = Paint.Align.LEFT, run: (() -> Unit)? = null): RectF {
        text.typeface = bold; text.textSize = size
        val tw = text.measureText(s)
        val w = tw + size * 1.3f; val h = size * 1.9f
        val l = when (align) { Paint.Align.LEFT -> x; Paint.Align.RIGHT -> x - w; else -> x - w / 2 }
        val r = RectF(l, y, l + w, y + h)
        fill.shader = null; fill.color = Color.argb(60, 0, 0, 0); c.drawRoundRect(r.left, r.top + size * 0.12f, r.right, r.bottom + size * 0.12f, h / 2, h / 2, fill)
        fill.color = bg; c.drawRoundRect(r, h / 2, h / 2, fill)
        txt(c, s, r.centerX(), r.centerY() + size * 0.36f, size, fg, Paint.Align.CENTER, bold)
        if (run != null) hits.add(r to run)
        return r
    }

    private fun drawHud(c: Canvas, W: Float, H: Float) {
        val u = min(W, H)
        val s = u * 0.036f
        val nf = nightF()
        pill(c, u * 0.03f, u * 0.03f, "${if (nf > 0.5f) "🌙" else "☀️"} Día ${world.day} · ${DAYS[world.weekday]} ${world.clock()}", s, Color.argb(235, 255, 255, 255), Color.rgb(60, 60, 75))
        txt(c, world.island, u * 0.05f, u * 0.03f + s * 3.1f, s * 0.8f, Color.WHITE, face = bold)
        val r = pill(c, W - u * 0.03f, u * 0.03f, if (world.speed == 0) "⏸" else "⏩ x${world.speed}", s, Color.argb(235, 255, 255, 255), Color.rgb(60, 60, 75), Paint.Align.RIGHT) {
            world.speed = when (world.speed) { 1 -> 2; 2 -> 4; 4 -> 0; else -> 1 }
        }
        pill(c, r.left - u * 0.02f, u * 0.03f, "💰 $${world.money}", s, Color.argb(235, 255, 230, 120), Color.rgb(90, 60, 0), Paint.Align.RIGHT)
        // noticia más reciente
        world.news.firstOrNull()?.let { n ->
            text.typeface = med; text.textSize = s * 0.85f
            val line = fitW(n, W * 0.8f)
            val tw = text.measureText(line)
            rr.set(W / 2 - tw / 2 - s, H - u * 0.2f, W / 2 + tw / 2 + s, H - u * 0.2f + s * 1.7f)
            fill.color = Color.argb(140, 0, 0, 0); c.drawRoundRect(rr, s, s, fill)
            txt(c, line, W / 2, rr.centerY() + s * 0.3f, s * 0.85f, Color.WHITE, Paint.Align.CENTER, med)
            hits.add(RectF(rr) to { mode = 4; newsScroll = 0f })
        }
        // botones de abajo
        val labels = listOf("➕ Nuevo" to { openEditor(null) }, "👥 Monitos" to { mode = 3; listScroll = 0f }, "🏠 Casas" to { houseIdx = 0; selFurni = -1; mode = 1 },
            "📰 Noticias" to { mode = 4; newsScroll = 0f }, "📥 Importar" to { importDialog() })
        text.typeface = bold; text.textSize = s
        val widths = labels.map { text.measureText(it.first) + s * 1.3f }
        val gap = u * 0.02f
        var total = widths.sum() + gap * (labels.size - 1)
        var bs = s
        if (total > W * 0.96f) { bs = s * W * 0.96f / total; total = W * 0.96f }
        var x = W / 2 - total / 2
        labels.forEachIndexed { i, (l, run) ->
            val rect = pill(c, x, H - u * 0.115f, l, bs, Color.argb(240, 255, 255, 255), Color.rgb(60, 60, 75), Paint.Align.LEFT, run)
            x = rect.right + gap
        }
    }

    private fun fitW(s: String, maxW: Float): String {
        if (text.measureText(s) <= maxW) return s
        var e = s.length
        while (e > 1 && text.measureText(s.substring(0, e) + "…") > maxW) e--
        return s.substring(0, e) + "…"
    }

    private fun txt(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT, face: Typeface = med) {
        text.shader = null; text.typeface = face; text.textSize = size; text.color = color; text.textAlign = align
        c.drawText(s, x, y, text)
        text.textAlign = Paint.Align.LEFT
    }

    // =================================================================== tarjeta del monito
    private fun drawCard(c: Canvas) {
        val m = world.byId(cardId) ?: run { cardId = -1; return }
        val W = width.toFloat(); val H = height.toFloat(); val u = min(W, H)
        val land = W > H
        val sheet = if (land) RectF(W * 0.06f, H * 0.42f, W * 0.94f, H * 0.97f) else RectF(W * 0.03f, H * 0.4f, W * 0.97f, H * 0.985f)
        fill.shader = null; fill.color = Color.argb(70, 0, 0, 0); c.drawRoundRect(sheet.left, sheet.top + 6f, sheet.right, sheet.bottom + 6f, u * 0.04f, u * 0.04f, fill)
        fill.color = Color.rgb(255, 252, 245); c.drawRoundRect(sheet, u * 0.04f, u * 0.04f, fill)
        hits.add(RectF(sheet) to {})
        val pad = u * 0.03f
        // avatar
        val av = if (land) RectF(sheet.left + pad, sheet.top + pad, sheet.left + pad + sheet.height() * 0.62f, sheet.bottom - pad)
                 else RectF(sheet.left + pad, sheet.top + pad, sheet.left + pad + sheet.width() * 0.3f, sheet.top + sheet.height() * 0.42f)
        fill.color = Color.rgb(235, 245, 255); c.drawRoundRect(av, u * 0.03f, u * 0.03f, fill)
        m.agent?.let { a ->
            val hp = ((av.height() * 0.9f) / 6f).roundToInt() * 6
            val b = a.bitmap(m.cfg, hp)
            val k = min(av.width() * 0.95f / b.width, av.height() * 0.92f / b.height)
            rr.set(av.centerX() - b.width * k / 2, av.bottom - b.height * k - u * 0.01f, av.centerX() + b.width * k / 2, av.bottom - u * 0.01f)
            c.drawBitmap(b, null, rr, bmp)
            hits.add(RectF(av) to { a.react() })
        }
        // datos
        val ix = av.right + pad
        val infoR = if (land) sheet.left + sheet.width() * 0.62f else sheet.right - pad
        var y = sheet.top + pad + u * 0.045f
        txt(c, "${m.name} ${m.moodEmo()}", ix, y, u * 0.05f, Color.rgb(50, 50, 65), face = bold)
        y += u * 0.045f
        txt(c, "${PERS_EMO[m.pers]} ${PERS[m.pers]} · ${JOBS[m.job]} · Casa ${m.home + 1}", ix, y, u * 0.03f, Color.rgb(110, 110, 125))
        y += u * 0.04f
        val where = if (m.state == St.INSIDE) "${m.activity} (${P.placeName(m.place)})" else m.activity
        text.typeface = med; text.textSize = u * 0.032f
        txt(c, fitW("Ahora: $where", infoR - ix), ix, y, u * 0.032f, Color.rgb(40, 120, 200))
        y += u * 0.025f
        val bars = listOf("⚡ Energía" to m.energy, "🍔 Hambre" to m.hunger, "🎈 Diversión" to m.fun_, "💬 Amigos" to m.social)
        val bw = (infoR - ix)
        bars.forEachIndexed { i, (l, v) ->
            val col = i % 2; val row = i / 2
            val bx = ix + col * bw / 2; val by = y + row * u * 0.075f + u * 0.035f
            txt(c, l, bx, by, u * 0.026f, Color.rgb(90, 90, 105))
            rr.set(bx, by + u * 0.012f, bx + bw / 2 - u * 0.03f, by + u * 0.034f)
            fill.color = Color.rgb(225, 225, 232); c.drawRoundRect(rr, u * 0.011f, u * 0.011f, fill)
            fill.color = if (v > 60) Color.rgb(90, 200, 100) else if (v > 30) Color.rgb(255, 190, 40) else Color.rgb(240, 80, 70)
            rr.right = rr.left + (rr.width() * v / 100f).coerceAtLeast(rr.height()); c.drawRoundRect(rr, u * 0.011f, u * 0.011f, fill)
        }
        y += u * 0.17f
        val rels = m.rel.entries.filter { world.byId(it.key) != null && (it.value.status != 0 || it.value.v != 0) }.sortedByDescending { abs(it.value.v) }.take(3)
        if (rels.isEmpty()) { txt(c, "Todavía no conoce a nadie", ix, y, u * 0.028f, Color.rgb(140, 140, 150)); y += u * 0.04f }
        for ((id, r) in rels) { txt(c, "${statusEmo(r.status)} ${world.byId(id)?.name}: ${statusName(r.status)}", ix, y, u * 0.028f, Color.rgb(80, 80, 95)); y += u * 0.036f }
        val wishTxt = when (m.wish) { 1 -> "🍔 Quiere comer algo rico"; 2 -> "🎁 Quiere un regalo"; 3 -> "👋 Quiere conocer a ${world.byId(m.wishTarget)?.name ?: "alguien"}"; 4 -> "👕 Quiere ropa nueva (edítalo)"; else -> "" }
        if (wishTxt.isNotEmpty()) txt(c, "Deseo: $wishTxt", ix, y + u * 0.01f, u * 0.03f, Color.rgb(220, 130, 0), face = bold)
        if (t < cardSayUntil) balloon(c, av.centerX() + av.width() * 0.3f, av.top + av.height() * 0.25f, cardSay, u * 0.03f)
        // botones
        val ba = if (land) RectF(infoR + pad * 0.5f, sheet.top + pad, sheet.right - pad, sheet.bottom - pad)
                 else RectF(sheet.left + pad, sheet.top + sheet.height() * 0.62f, sheet.right - pad, sheet.bottom - pad)
        val btns: List<Pair<String, () -> Unit>> = if (cardMenu) listOf(
            "💼 Trabajar" to { command(m, "work"); cardMenu = false }, "📚 Estudiar" to { command(m, "study"); cardMenu = false },
            "🎣 Pescar" to { command(m, "fish"); cardMenu = false }, "🎈 Jugar" to { command(m, "play"); cardMenu = false },
            "💬 Platicar" to { command(m, "chat"); cardMenu = false }, "🍔 Comer" to { command(m, "eat"); cardMenu = false },
            "😴 Dormir" to { command(m, "sleep"); cardMenu = false }, "↩ Atrás" to { cardMenu = false }
        ) else listOf(
            "💬 Hablar" to { say(m) },
            "🍔 Comida $10" to { give(m, 10) },
            "🎁 Regalo $30" to { give(m, 30) },
            (if (m.wish == 3) "👋 Presentar" else "📣 Mandar…") to {
                if (m.wish == 3) world.byId(m.wishTarget)?.let { o -> if (m.state == St.INSIDE) leave(m); m.agent?.clear(); m.state = St.IDLE; seekChat(m, o) } else { cardMenu = true }
            },
            "✏️ Editar" to { openEditor(m) },
            "📤 Compartir" to { act.share(exportCode(m), m.name) },
            "🏠 Su casa" to { houseIdx = m.home; selFurni = -1; mode = 1; cardId = -1 },
            "✖ Cerrar" to { cardId = -1 }
        )
        val cols = if (land) 2 else 4
        val rows = (btns.size + cols - 1) / cols
        val g = u * 0.015f
        val bwid = (ba.width() - g * (cols - 1)) / cols; val bh = (ba.height() - g * (rows - 1)) / rows
        btns.forEachIndexed { i, (l, run) ->
            val r = RectF(ba.left + (i % cols) * (bwid + g), ba.top + (i / cols) * (bh + g), ba.left + (i % cols) * (bwid + g) + bwid, ba.top + (i / cols) * (bh + g) + bh)
            fill.color = if (l.startsWith("✖") || l.startsWith("↩")) Color.rgb(235, 235, 240) else Color.rgb(255, 225, 120)
            c.drawRoundRect(r, bh * 0.35f, bh * 0.35f, fill)
            val ts = min(bh * 0.36f, u * 0.032f)
            text.typeface = bold; text.textSize = ts
            txt(c, fitW(l, r.width() * 0.92f), r.centerX(), r.centerY() + ts * 0.36f, ts, Color.rgb(70, 55, 20), Paint.Align.CENTER, bold)
            hits.add(r to run)
        }
    }

    private fun say(m: Monito) {
        val p = phrase(m, world)
        speech[m.id] = p to t + 4f
        cardSay = p; cardSayUntil = t + 4f
        if (m.state == St.IDLE || m.state == St.PLAY) m.agent?.start("talk", 2.5f)
    }

    private fun give(m: Monito, cost: Int) {
        if (world.money < cost) { toast("No te alcanza 💸"); return }
        world.money -= cost
        if (cost == 10) { m.hunger = 100f; m.agent?.start("laugh", 1.5f); m.agent?.bubble("😋", Color.rgb(255, 120, 0)); if (m.wish == 1) fulfill(m) else toast("${m.name}: ¡Qué rico!") }
        else { m.fun_ = min(100f, m.fun_ + 40f); m.agent?.start("love", 1.8f); if (m.wish == 2) fulfill(m) else toast("${m.name}: ¡Gracias por el regalo!") }
    }

    // =================================================================== exportar los dibujos a PNG
    fun exportAssets(dir: java.io.File) {
        dir.mkdirs()
        exporting = true
        val oldZoom = zoom; zoom = 1f
        fun save(name: String, w: Int, h: Int, draw: (Canvas) -> Unit) {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            draw(Canvas(b))
            java.io.FileOutputStream(java.io.File(dir, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            b.recycle()
        }
        fun slug(n: String) = n.lowercase().replace("á", "a").replace("é", "e").replace("í", "i").replace("ó", "o").replace("ú", "u").replace(" ", "_")
        runCatching {
            Furn.kinds.forEachIndexed { k, kind ->
                save("mueble_%02d_%s".format(k, slug(kind.name)), 512, 512) { c ->
                    Furn.draw(c, k, 256f, if (kind.wall || k == 8) 256f else 470f, 200f, kind.color, false, 0f, 4)
                }
            }
            P.houses.forEachIndexed { i, (hx, hy) -> save("casa_${i + 1}", 300, 280) { c -> c.translate(150f - hx, 260f - hy); house(c, i, false) } }
            save("oficina", 380, 440) { c -> c.translate(190f - P.office.first, 420f - P.office.second); office(c, false) }
            save("escuela", 460, 380) { c -> c.translate(230f - P.school.first, 350f - P.school.second); school(c, false) }
            save("cafe", 460, 300) { c -> c.translate(230f - P.cafe.first, 250f - P.cafe.second); cafe(c, false) }
            save("parque", 460, 260) { c -> c.translate(230f - P.park.first, 135f - P.park.second); park(c) }
            for (k in 0 until 3) save("arbol_${k + 1}", 200, 220) { c -> tree(c, Tree(100f, 205f, 1f, k)) }
            save("farol", 60, 150) { c -> lamp(c, 30f, 140f, false) }
            save("mapa_isla_completa", P.W.toInt(), P.H.toInt()) { c ->
                c.drawColor(Color.rgb(70, 175, 230)); drawWorld(c, -500f, P.W + 500f, -500f, P.H + 500f)
            }
            save("icono_app", 512, 512) { c ->
                val d = act.resources.getDrawable(R.drawable.ic_monito, null); d.setBounds(0, 0, 512, 512); d.draw(c)
            }
            // un monito de ejemplo en sus 4 vistas
            world.monitos.firstOrNull()?.let { m ->
                for (v in 0 until 4) save("monito_ejemplo_vista_$v", 300, 340) { c ->
                    val b = kit.render(m.cfg, 330, view = v); c.drawBitmap(b, (300 - b.width) / 2f, 5f, bmp)
                }
            }
            java.io.File(dir, "listo.txt").writeText("ok")
        }
        zoom = oldZoom; exporting = false
    }

    // =================================================================== casa por dentro
    private var y0 = 0f; private var yw = 0f; private var yf = 0f
    private val itemRects = ArrayList<RectF>()
    private fun floorL(fy: Float) = width * 0.12f * (1f - fy)
    private fun floorR(fy: Float) = width - width * 0.12f * (1f - fy)
    private fun unit() = (yf - yw) * 0.42f

    private fun itemPos(f: Furni): Triple<Float, Float, Float> {
        val k = Furn.kinds[f.kind]
        return if (k.wall) {
            val x = width * 0.12f + width * 0.76f * f.x; val y = y0 + (yw - y0) * f.y
            Triple(x, y, unit() * 0.8f)
        } else {
            val y = yw + (yf - yw) * f.y; val x = floorL(f.y) + (floorR(f.y) - floorL(f.y)) * f.x
            Triple(x, y, unit() * (0.7f + 0.45f * f.y))
        }
    }

    private fun drawHouse(c: Canvas) {
        val W = width.toFloat(); val H = height.toFloat(); val u = min(W, H)
        val h = world.houses[houseIdx]
        y0 = H * 0.11f; yw = H * 0.48f; yf = H * 0.84f
        c.drawColor(Color.rgb(60, 50, 50))
        // pared del fondo
        val bl = W * 0.12f; val br = W * 0.88f
        fill.shader = null; fill.color = h.wallColor; c.drawRect(bl, y0, br, yw, fill)
        val dark = Furn.shade(h.wallColor, 0.9f)
        fill.color = dark; stroke.color = dark
        when (h.wall) {
            1 -> { var x = bl; var k = 0; while (x < br) { if (k % 2 == 0) c.drawRect(x, y0, x + u * 0.04f, yw, fill); x += u * 0.04f; k++ } }
            2 -> { var yy = y0 + u * 0.03f; var r = 0; while (yy < yw) { var x = bl + (if (r % 2 == 0) u * 0.02f else u * 0.05f); while (x < br) { c.drawCircle(x, yy, u * 0.008f, fill); x += u * 0.06f }; yy += u * 0.045f; r++ } }
            3 -> { stroke.strokeWidth = 2f; var yy = y0; var r = 0; while (yy < yw) { c.drawLine(bl, yy, br, yy, stroke); var x = bl + (if (r % 2 == 0) 0f else u * 0.05f); while (x < br) { c.drawLine(x, yy, x, yy + u * 0.035f, stroke); x += u * 0.1f }; yy += u * 0.035f; r++ } }
            4 -> { var yy = y0 + u * 0.04f; var r = 0; while (yy < yw) { var x = bl + (if (r % 2 == 0) u * 0.03f else u * 0.07f); while (x < br) { heart(c, x, yy, u * 0.012f); x += u * 0.08f }; yy += u * 0.06f; r++ } }
        }
        // paredes de los lados
        fill.color = Furn.shade(h.wallColor, 0.78f)
        path.reset(); path.moveTo(0f, y0); path.lineTo(bl, y0); path.lineTo(bl, yw); path.lineTo(0f, yf); path.close(); c.drawPath(path, fill)
        path.reset(); path.moveTo(W, y0); path.lineTo(br, y0); path.lineTo(br, yw); path.lineTo(W, yf); path.close(); c.drawPath(path, fill)
        // piso
        fill.color = h.floorColor
        path.reset(); path.moveTo(bl, yw); path.lineTo(br, yw); path.lineTo(W, yf); path.lineTo(0f, yf); path.close(); c.drawPath(path, fill)
        stroke.color = Furn.shade(h.floorColor, 0.82f); stroke.strokeWidth = 2f
        when (h.floor) {
            0, 3 -> { for (k in 0..10) { val f = k / 10f; c.drawLine(bl + (br - bl) * f, yw, W * f, yf, stroke) } }
            1 -> { for (k in 0..6) { val fy = (k / 6f); val y = yw + (yf - yw) * fy; c.drawLine(floorL(fy), y, floorR(fy), y, stroke) }; for (k in 0..10) { val f = k / 10f; c.drawLine(bl + (br - bl) * f, yw, W * f, yf, stroke) } }
            2 -> { fill.color = Furn.shade(h.floorColor, 1.15f); for (k in 0 until 40) { val fy = (k * 37 % 100) / 100f; val fx = (k * 61 % 100) / 100f; c.drawCircle(floorL(fy) + (floorR(fy) - floorL(fy)) * fx, yw + (yf - yw) * fy, u * 0.005f, fill) } }
        }
        stroke.color = Furn.shade(h.wallColor, 0.6f); stroke.strokeWidth = u * 0.008f; c.drawLine(bl, yw, br, yw, stroke)
        // muebles
        itemRects.clear(); repeat(h.items.size) { itemRects.add(RectF()) }
        val order = h.items.indices.sortedWith(compareBy({ if (Furn.kinds[h.items[it].kind].wall) 0 else if (h.items[it].kind == 8) 1 else 2 }, { h.items[it].y }))
        val fishN = world.monitos.filter { it.home == houseIdx }.sumOf { it.fish }
        val residentsIn = world.monitos.filter { it.place == houseIdx }
        val beds = h.items.filter { it.kind == 0 }
        val drawLater = ArrayList<Pair<Float, () -> Unit>>()
        for (i in order) {
            val f = h.items[i]; val (x, y, s) = itemPos(f)
            val wall = Furn.kinds[f.kind].wall
            val r = if (wall) RectF(x - s * 0.55f, y - s * 0.5f, x + s * 0.55f, y + s * 0.5f) else if (f.kind == 8) RectF(x - s * 1.2f, y - s * 0.35f, x + s * 1.2f, y + s * 0.35f) else RectF(x - s * 1.0f, y - s * 1.6f, x + s * 1.0f, y + s * 0.05f)
            itemRects[i] = r
            val draw = {
                Furn.draw(c, f.kind, x, y, s, f.color, f.flip, t, fishN)
                if (i == selFurni) { stroke.color = Color.rgb(255, 200, 0); stroke.strokeWidth = u * 0.006f; c.drawRoundRect(r, u * 0.02f, u * 0.02f, stroke) }
            }
            if (wall || f.kind == 8) draw() else drawLater.add(y to draw)
        }
        // habitantes
        var bedK = 0
        for (m in residentsIn) {
            val a = m.agent ?: continue
            if (m.sleeping() && bedK < beds.size) {
                val (bx, by, s) = itemPos(beds[bedK]); bedK++
                drawLater.add(by + 1f to {
                    val hp = ((s * 1.5f) / 6f).roundToInt().coerceAtLeast(3) * 6
                    val b = a.bitmap(m.cfg, hp)
                    c.save(); c.rotate(-90f, bx - s * 0.2f, by - s * 0.62f)
                    rr.set(bx - s * 0.2f - b.width / 2f, by - s * 0.62f - b.height / 2f, bx - s * 0.2f + b.width / 2f, by - s * 0.62f + b.height / 2f)
                    c.drawBitmap(b, null, rr, bmp); c.restore()
                    fill.color = beds[0].color.let { Furn.shade(it, 1.05f) }
                    rr.set(bx - s * 0.05f, by - s * 0.78f, bx + s * 0.9f, by - s * 0.36f); c.drawRoundRect(rr, s * 0.1f, s * 0.1f, fill)
                    a.drawBubbles(c, bx - s * 0.6f, by - s * 1f, s * 0.3f)
                })
            } else {
                val y = yw + (yf - yw) * m.iy; val x = floorL(m.iy) + (floorR(m.iy) - floorL(m.iy)) * m.ix
                val s = unit() * (0.7f + 0.45f * m.iy)
                drawLater.add(y to {
                    val hp = ((s * 2.2f) / 6f).roundToInt().coerceAtLeast(3) * 6
                    val b = a.bitmap(m.cfg, hp)
                    fill.color = Color.argb(50, 0, 0, 0); c.drawOval(x - s * 0.4f, y - s * 0.08f, x + s * 0.4f, y + s * 0.08f, fill)
                    rr.set(x - b.width / 2f, y - b.height - a.jump * s * 6f, x + b.width / 2f, y - a.jump * s * 6f); c.drawBitmap(b, null, rr, bmp)
                    a.drawBubbles(c, x, rr.top, s * 0.3f)
                    hits.add(RectF(rr) to { cardId = m.id; cardMenu = false })
                    txt(c, m.name, x, y + s * 0.3f, s * 0.22f, Color.WHITE, Paint.Align.CENTER, bold)
                })
            }
        }
        drawLater.sortBy { it.first }
        for ((_, f) in drawLater) f()
        // noche: un poco más oscuro y las lámparas brillan
        val nf = nightF()
        if (nf > 0f) {
            fill.color = Color.argb((nf * 110).toInt(), 10, 15, 50); c.drawRect(0f, y0, W, yf, fill)
            for (f in h.items) if (f.kind == 6 || f.kind == 4 || f.kind == 14) {
                val (x, y, s) = itemPos(f)
                val ly = if (f.kind == 6) y - s * 1.6f else y - s * 0.8f
                fill.shader = RadialGradient(x, ly, s * 2.4f, Color.argb(110, 255, 220, 130), Color.TRANSPARENT, Shader.TileMode.CLAMP); c.drawCircle(x, ly, s * 2.4f, fill); fill.shader = null
            }
        }
        // barra de arriba
        fill.color = Color.rgb(255, 250, 240); c.drawRect(0f, 0f, W, y0, fill)
        val bs = u * 0.032f
        pill(c, u * 0.02f, (y0 - bs * 1.9f) / 2, "◀ Isla", bs, Color.rgb(255, 225, 120), Color.rgb(70, 55, 20)) { mode = 0; selFurni = -1 }
        val names = world.monitos.filter { it.home == houseIdx }.joinToString(", ") { it.name }.ifEmpty { "nadie" }
        text.typeface = bold; text.textSize = bs
        txt(c, fitW("Casa ${houseIdx + 1} · Viven: $names", W * 0.45f), W / 2, y0 * 0.6f, bs, Color.rgb(70, 70, 85), Paint.Align.CENTER, bold)
        val rp = pill(c, W - u * 0.02f, (y0 - bs * 1.9f) / 2, "▶", bs, Color.rgb(235, 235, 240), Color.rgb(70, 70, 85), Paint.Align.RIGHT) { houseIdx = (houseIdx + 1) % 6; selFurni = -1 }
        val lp = pill(c, rp.left - u * 0.015f, (y0 - bs * 1.9f) / 2, "◀", bs, Color.rgb(235, 235, 240), Color.rgb(70, 70, 85), Paint.Align.RIGHT) { houseIdx = (houseIdx + 5) % 6; selFurni = -1 }
        pill(c, lp.left - u * 0.02f, (y0 - bs * 1.9f) / 2, "💰 $${world.money}", bs, Color.rgb(255, 230, 120), Color.rgb(90, 60, 0), Paint.Align.RIGHT)
        // estilo de pared y piso (en la pared izquierda)
        val ss = u * 0.026f
        var sy = y0 + u * 0.02f
        val wallCols = intArrayOf(Color.rgb(255, 236, 210), Color.rgb(220, 240, 255), Color.rgb(230, 255, 220), Color.rgb(255, 225, 235), Color.rgb(245, 235, 255), Color.rgb(255, 250, 215), Color.rgb(200, 200, 210), Color.rgb(120, 160, 200), Color.rgb(250, 200, 150))
        val floorCols = intArrayOf(Color.rgb(196, 140, 90), Color.rgb(150, 100, 60), Color.rgb(230, 230, 235), Color.rgb(120, 170, 220), Color.rgb(220, 120, 140), Color.rgb(150, 200, 130), Color.rgb(90, 70, 60))
        for ((l, run) in listOf<Pair<String, () -> Unit>>(
            "🧱 Pared" to { h.wall = (h.wall + 1) % 5 }, "🎨 Color pared" to { h.wallColor = wallCols[(wallCols.indexOf(h.wallColor) + 1) % wallCols.size] },
            "🟫 Piso" to { h.floor = (h.floor + 1) % 4 }, "🎨 Color piso" to { h.floorColor = floorCols[(floorCols.indexOf(h.floorColor) + 1) % floorCols.size] })) {
            val r = pill(c, u * 0.015f, sy, l, ss, Color.argb(230, 255, 255, 255), Color.rgb(70, 70, 85), Paint.Align.LEFT, run)
            sy = r.bottom + u * 0.012f
        }
        // catálogo
        fill.color = Color.rgb(255, 250, 240); c.drawRect(0f, yf, W, H, fill)
        val ch = (H - yf) * 0.86f; val cw = ch * 0.95f; val cg = u * 0.015f
        val maxScroll = max(0f, Furn.kinds.size * (cw + cg) - W + cg * 2)
        catScroll = catScroll.coerceIn(0f, maxScroll)
        Furn.kinds.forEachIndexed { k, kind ->
            val x = cg + k * (cw + cg) - catScroll
            if (x > W || x + cw < 0) return@forEachIndexed
            val r = RectF(x, yf + (H - yf - ch) / 2, x + cw, yf + (H - yf + ch) / 2)
            fill.color = Color.rgb(245, 238, 225); c.drawRoundRect(r, ch * 0.15f, ch * 0.15f, fill)
            Furn.draw(c, k, r.centerX(), if (kind.wall) r.top + ch * 0.4f else r.top + ch * 0.62f, ch * 0.28f, kind.color, false, t, 3)
            txt(c, kind.name, r.centerX(), r.bottom - ch * 0.2f, ch * 0.12f, Color.rgb(70, 70, 85), Paint.Align.CENTER, bold)
            txt(c, "$${kind.price}", r.centerX(), r.bottom - ch * 0.06f, ch * 0.11f, Color.rgb(200, 130, 0), Paint.Align.CENTER, bold)
            hits.add(r to { buy(h, k) })
        }
        // herramientas del mueble elegido
        if (selFurni in h.items.indices) {
            val f = h.items[selFurni]
            val tools = listOf<Pair<String, () -> Unit>>(
                "🎨 Color" to { f.color = Furn.PALETTE[(Furn.PALETTE.indexOf(f.color) + 1) % Furn.PALETTE.size] },
                "↔ Voltear" to { f.flip = !f.flip },
                "🗑 Vender (+$${Furn.kinds[f.kind].price / 2})" to { world.money += Furn.kinds[f.kind].price / 2; h.items.removeAt(selFurni); selFurni = -1 },
                "✔ Listo" to { selFurni = -1 })
            text.typeface = bold; text.textSize = bs
            val tw = tools.sumOf { (text.measureText(it.first) + bs * 1.3f).toDouble() }.toFloat() + u * 0.015f * 3
            var x = W / 2 - tw / 2
            for ((l, run) in tools) { val r = pill(c, x, yf - bs * 2.6f, l, bs, Color.rgb(255, 225, 120), Color.rgb(70, 55, 20), Paint.Align.LEFT, run); x = r.right + u * 0.015f }
        }
    }

    private fun heart(c: Canvas, x: Float, y: Float, s: Float) {
        path.reset(); path.moveTo(x, y + s); path.cubicTo(x - s * 2f, y - s * 0.5f, x - s * 0.8f, y - s * 1.8f, x, y - s * 0.6f)
        path.cubicTo(x + s * 0.8f, y - s * 1.8f, x + s * 2f, y - s * 0.5f, x, y + s); c.drawPath(path, fill)
    }

    private fun buy(h: House, k: Int) {
        val kind = Furn.kinds[k]
        if (world.money < kind.price) { toast("No te alcanza 💸 (cuesta $${kind.price})"); return }
        world.money -= kind.price
        h.items.add(Furni(k, 0.5f, if (kind.wall) 0.45f else 0.55f, kind.color))
        selFurni = h.items.size - 1
        toast("Compraste: ${kind.name}. Arrástralo a donde quieras")
    }

    // =================================================================== editor de monitos
    fun openEditor(m: Monito?) {
        edTarget = m
        if (m == null) {
            edName = NAMES.filter { n -> world.monitos.none { it.name == n } }.randomOrNull() ?: "Monito"
            edCfg = kit.random(); edPers = (0 until PERS.size).random(); edJob = (1 until JOBS.size).random(); edHome = world.freeHouse()
        } else { edName = m.name; edCfg = m.cfg; edPers = m.pers; edJob = m.job; edHome = m.home }
        edCat = 1; edScroll = 0f; edAgent.clear(); edAgent.start("wave", 1.5f)
        mode = 2; cardId = -1
    }

    private fun saveEditor() {
        val m = edTarget
        if (m == null) {
            val n = Monito(world.nextId++, edName, edCfg, edPers, edJob, edHome)
            val (dx, dy) = P.door(edHome); n.x = dx; n.y = dy + 10f
            attach(n); world.monitos.add(n)
            world.log("🎉 ${n.name} llegó a ${world.island}")
            toast("¡Bienvenid@, ${n.name}!")
            camX = n.x; camY = n.y; clampCam()
            n.agent?.start("wave", 2f)
        } else {
            val changed = m.cfg.encode() != edCfg.encode()
            m.name = edName; m.cfg = edCfg; m.pers = edPers; m.job = edJob; m.home = edHome
            if (changed && m.wish == 4) fulfill(m)
        }
        world.save(act)
        mode = 0
    }

    private fun drawEditor(c: Canvas) {
        val W = width.toFloat(); val H = height.toFloat(); val u = min(W, H)
        fill.shader = LinearGradient(0f, 0f, 0f, H, Color.rgb(255, 244, 220), Color.rgb(255, 220, 200), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, H, fill); fill.shader = null
        val land = W > H
        val left = if (land) RectF(0f, 0f, W * 0.36f, H) else RectF(0f, 0f, W, H * 0.36f)
        // vista previa
        val pv = if (land) RectF(left.left + u * 0.04f, u * 0.04f, left.right - u * 0.02f, H * 0.6f) else RectF(u * 0.03f, u * 0.03f, W * 0.45f, left.bottom - u * 0.02f)
        fill.color = Color.argb(140, 255, 255, 255); c.drawRoundRect(pv, u * 0.04f, u * 0.04f, fill)
        val hp = ((pv.height() * 0.9f) / 6f).roundToInt() * 6
        val b = edAgent.bitmap(edCfg, hp)
        val k = min(pv.width() * 0.95f / b.width, pv.height() * 0.92f / b.height)
        rr.set(pv.centerX() - b.width * k / 2, pv.bottom - b.height * k - u * 0.015f, pv.centerX() + b.width * k / 2, pv.bottom - u * 0.015f)
        c.drawBitmap(b, null, rr, bmp)
        edAgent.drawBubbles(c, pv.centerX(), rr.top, u * 0.05f)
        hits.add(RectF(pv) to { edAgent.react() })
        // datos
        val fx = if (land) left.left + u * 0.04f else W * 0.48f
        var fy = if (land) H * 0.63f else u * 0.04f
        val fs = u * 0.032f
        val fw = if (land) left.width() - u * 0.06f else W * 0.49f
        for ((l, run) in listOf<Pair<String, () -> Unit>>(
            "✏️ $edName" to { act.askText("Nombre del monito", edName) { s -> if (s.isNotBlank()) edName = s.trim().take(14) } },
            "${PERS_EMO[edPers]} ${PERS[edPers]}" to { edPers = (edPers + 1) % PERS.size },
            "💼 ${JOBS[edJob]}" to { edJob = (edJob + 1) % JOBS.size },
            "🏠 Casa ${edHome + 1}" to { edHome = (edHome + 1) % 6 })) {
            val r = RectF(fx, fy, fx + fw, fy + fs * 1.9f)
            fill.color = Color.argb(230, 255, 255, 255); c.drawRoundRect(r, fs, fs, fill)
            text.typeface = bold; text.textSize = fs
            txt(c, fitW(l, fw - fs * 2.5f), r.left + fs * 0.7f, r.centerY() + fs * 0.36f, fs, Color.rgb(60, 60, 75), face = bold)
            txt(c, "▸", r.right - fs * 0.8f, r.centerY() + fs * 0.36f, fs, Color.rgb(200, 130, 0), Paint.Align.CENTER, bold)
            hits.add(r to run)
            fy = r.bottom + u * 0.012f
        }
        // categorías
        val right = if (land) RectF(left.right + u * 0.02f, u * 0.03f, W - u * 0.03f, H - u * 0.03f) else RectF(u * 0.03f, left.bottom + u * 0.01f, W - u * 0.03f, H - u * 0.03f)
        val cs = u * 0.026f
        var cx = right.left; var cy = right.top
        edCats.forEachIndexed { i, (l, _) ->
            text.typeface = bold; text.textSize = cs
            val w = text.measureText(l) + cs * 1.3f
            if (cx + w > right.right) { cx = right.left; cy += cs * 2.2f }
            val r = RectF(cx, cy, cx + w, cy + cs * 1.9f)
            fill.color = if (i == edCat) Color.rgb(255, 150, 60) else Color.argb(220, 255, 255, 255)
            c.drawRoundRect(r, cs, cs, fill)
            txt(c, l, r.centerX(), r.centerY() + cs * 0.36f, cs, if (i == edCat) Color.WHITE else Color.rgb(80, 80, 95), Paint.Align.CENTER, bold)
            hits.add(r to { edCat = i; edScroll = 0f })
            cx = r.right + u * 0.01f
        }
        // opciones
        val bottomH = u * 0.09f
        val area = RectF(right.left, cy + cs * 2.4f, right.right, right.bottom - bottomH - u * 0.015f)
        optsArea.set(area)
        fill.color = Color.argb(120, 255, 255, 255); c.drawRoundRect(area, u * 0.03f, u * 0.03f, fill)
        val (_, key) = edCats[edCat]
        val isColor = key in AvatarCfg.COLOR_KEYS
        val opts: List<Int> = if (isColor) (if (key == "skin") AvatarCfg.SKIN.toList() else (if (key == "sleeveColor") listOf(0) else emptyList<Int>()) + AvatarCfg.QUICK.toList()) else kit.options(key)
        val cell = if (isColor) u * 0.085f else u * 0.13f
        val cols = max(1, ((area.width() - u * 0.02f) / (cell + u * 0.012f)).toInt())
        val gap = (area.width() - cols * cell) / (cols + 1)
        val rows = (opts.size + cols - 1) / cols
        edScroll = edScroll.coerceIn(0f, max(0f, rows * (cell + gap) + gap - area.height()))
        c.save(); c.clipRect(area)
        val cur = edCfg.get(key)
        opts.forEachIndexed { i, o ->
            val x = area.left + gap + (i % cols) * (cell + gap); val y = area.top + gap + (i / cols) * (cell + gap) - edScroll
            if (y > area.bottom || y + cell < area.top) return@forEachIndexed
            val r = RectF(x, y, x + cell, y + cell)
            val on = o == cur
            if (isColor) {
                if (o == 0 && key == "sleeveColor") { fill.color = Color.WHITE; c.drawRoundRect(r, cell * 0.3f, cell * 0.3f, fill); txt(c, "=", r.centerX(), r.centerY() + cell * 0.15f, cell * 0.45f, Color.rgb(90, 90, 100), Paint.Align.CENTER, bold) }
                else { fill.color = o or 0xFF000000.toInt(); c.drawRoundRect(r, cell * 0.3f, cell * 0.3f, fill) }
            } else {
                fill.color = Color.WHITE; c.drawRoundRect(r, cell * 0.18f, cell * 0.18f, fill)
                if (o == -1) txt(c, "✕", r.centerX(), r.centerY() + cell * 0.15f, cell * 0.4f, Color.rgb(200, 80, 80), Paint.Align.CENTER, bold)
                else {
                    val body = key in setOf("shirt", "sleeves", "pants")
                    val th = kit.thumb(edCfg.with(key, o), if (body) (cell * 0.92f).toInt() else (cell * 1.25f).toInt())
                    val src = if (body) Rect(0, 0, th.width, th.height) else Rect(0, 0, th.width, (th.height * 0.86f).toInt())
                    val sk = min(cell * 0.9f / src.width(), cell * 0.9f / src.height())
                    rr.set(r.centerX() - src.width() * sk / 2, r.centerY() - src.height() * sk / 2, r.centerX() + src.width() * sk / 2, r.centerY() + src.height() * sk / 2)
                    c.drawBitmap(th, src, rr, bmp)
                }
            }
            if (on) { stroke.color = Color.rgb(255, 120, 30); stroke.strokeWidth = u * 0.007f; c.drawRoundRect(r, cell * 0.2f, cell * 0.2f, stroke) }
            val vis = RectF(r.left, max(r.top, area.top), r.right, min(r.bottom, area.bottom))
            hits.add(vis to { edCfg = edCfg.with(key, o); edAgent.start(listOf("wave", "laugh", "spin", "jump").random(), 1.2f) })
        }
        c.restore()
        // botones
        val by = right.bottom - bottomH
        val btns = ArrayList<Pair<String, () -> Unit>>()
        btns.add("🎲 Al azar" to { edCfg = kit.random(); edAgent.react() })
        if (edTarget != null) btns.add("🗑 Mudar" to { val m = edTarget!!; act.confirm("¿${m.name} se muda de la isla?", "Se borrará para siempre (puedes compartirlo antes).") { removeMonito(m) } })
        btns.add("Cancelar" to { mode = 0 })
        btns.add("💾 Guardar" to { saveEditor() })
        val g = u * 0.015f
        val bw = (right.width() - g * (btns.size - 1)) / btns.size
        btns.forEachIndexed { i, (l, run) ->
            val r = RectF(right.left + i * (bw + g), by, right.left + i * (bw + g) + bw, right.bottom)
            fill.color = if (l.startsWith("💾")) Color.rgb(90, 200, 100) else Color.argb(235, 255, 255, 255)
            c.drawRoundRect(r, r.height() * 0.4f, r.height() * 0.4f, fill)
            val ts = min(r.height() * 0.36f, u * 0.034f)
            text.typeface = bold; text.textSize = ts
            txt(c, fitW(l, r.width() * 0.9f), r.centerX(), r.centerY() + ts * 0.36f, ts, if (l.startsWith("💾")) Color.WHITE else Color.rgb(70, 70, 85), Paint.Align.CENTER, bold)
            hits.add(r to run)
        }
    }
    private val optsArea = RectF()

    private fun removeMonito(m: Monito) {
        world.monitos.remove(m)
        world.monitos.forEach { it.rel.remove(m.id); if (it.partner == m.id && it.state == St.CHAT) { it.state = St.IDLE; it.timer = 1f; it.agent?.clear() }; if (it.wishTarget == m.id && it.wish == 3) it.wish = 0 }
        world.log("👋 ${m.name} se mudó de la isla")
        mode = 0; cardId = -1
    }

    private fun importDialog() {
        act.askText("Pega el código del monito (empieza con MONITO1:)", act.clip()?.takeIf { it.contains("MONITO1:") } ?: "") { s ->
            val m = importCode(s)
            if (m == null) toast("Ese código no sirve 😕")
            else {
                m.id = world.nextId++; m.home = world.freeHouse()
                var nm = m.name; var k = 2
                while (world.monitos.any { it.name == nm }) nm = "${m.name} $k".also { k++ }
                m.name = nm
                val (dx, dy) = P.door(m.home); m.x = dx; m.y = dy + 10f
                attach(m); world.monitos.add(m)
                world.log("📥 ${m.name} llegó de otra isla"); toast("¡${m.name} llegó a tu isla!")
                camX = m.x; camY = m.y; clampCam(); cardId = m.id; cardMenu = false
                m.agent?.start("wave", 2f)
            }
        }
    }

    // =================================================================== lista y noticias
    private fun drawList(c: Canvas) {
        val W = width.toFloat(); val H = height.toFloat(); val u = min(W, H)
        fill.shader = LinearGradient(0f, 0f, 0f, H, Color.rgb(220, 240, 255), Color.rgb(200, 225, 250), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, W, H, fill); fill.shader = null
        val top = u * 0.15f
        val cols = if (W > H) 4 else 2
        val g = u * 0.025f
        val cw = (W - g * (cols + 1)) / cols; val ch = cw * 0.55f
        val l = world.monitos
        val rows = (l.size + cols - 1) / cols
        listScroll = listScroll.coerceIn(0f, max(0f, rows * (ch + g) + g - (H - top)))
        c.save(); c.clipRect(0f, top, W, H)
        l.forEachIndexed { i, m ->
            val x = g + (i % cols) * (cw + g); val y = top + g + (i / cols) * (ch + g) - listScroll
            if (y > H || y + ch < top) return@forEachIndexed
            val r = RectF(x, y, x + cw, y + ch)
            fill.color = Color.WHITE; c.drawRoundRect(r, u * 0.03f, u * 0.03f, fill)
            m.agent?.let { a ->
                val hp = ((ch * 0.85f) / 6f).roundToInt() * 6
                val b = a.bitmap(m.cfg, hp)
                c.drawBitmap(b, r.left + ch * 0.08f, r.bottom - b.height - ch * 0.04f, bmp)
            }
            val tx = r.left + ch * 0.75f
            txt(c, "${m.name} ${m.moodEmo()}", tx, r.top + ch * 0.28f, ch * 0.15f, Color.rgb(50, 50, 65), face = bold)
            text.typeface = med; text.textSize = ch * 0.1f
            txt(c, fitW(if (m.state == St.INSIDE) "${m.activity} · ${P.placeName(m.place)}" else m.activity, r.right - tx - ch * 0.08f), tx, r.top + ch * 0.48f, ch * 0.1f, Color.rgb(40, 120, 200))
            txt(c, "${PERS_EMO[m.pers]} ${PERS[m.pers]} · ${JOBS[m.job]}", tx, r.top + ch * 0.66f, ch * 0.095f, Color.rgb(110, 110, 125))
            if (m.wish != 0) txt(c, "❗ Tiene un deseo", tx, r.top + ch * 0.84f, ch * 0.095f, Color.rgb(220, 130, 0), face = bold)
            val vis = RectF(r.left, max(r.top, top), r.right, min(r.bottom, H))
            hits.add(vis to {
                mode = 0; cardId = m.id; cardMenu = false
                if (m.state == St.INSIDE) { val (dx, dy) = P.door(m.place); camX = dx; camY = dy } else { camX = m.x; camY = m.y }
                clampCam()
            })
        }
        c.restore()
        fill.color = Color.argb(240, 255, 255, 255); c.drawRect(0f, 0f, W, top, fill)
        pill(c, u * 0.03f, (top - u * 0.068f) / 2, "◀ Isla", u * 0.036f, Color.rgb(255, 225, 120), Color.rgb(70, 55, 20)) { mode = 0 }
        txt(c, "Monitos de ${world.island} (${l.size})", W / 2, top * 0.6f, u * 0.045f, Color.rgb(50, 50, 65), Paint.Align.CENTER, bold)
        pill(c, W - u * 0.03f, (top - u * 0.068f) / 2, "➕ Nuevo", u * 0.036f, Color.rgb(90, 200, 100), Color.WHITE, Paint.Align.RIGHT) { openEditor(null) }
    }

    private fun drawNews(c: Canvas) {
        val W = width.toFloat(); val H = height.toFloat(); val u = min(W, H)
        fill.shader = LinearGradient(0f, 0f, 0f, H, Color.rgb(255, 250, 235), Color.rgb(245, 235, 210), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, W, H, fill); fill.shader = null
        val top = u * 0.15f; val lh = u * 0.07f
        newsScroll = newsScroll.coerceIn(0f, max(0f, world.news.size * lh - (H - top - u * 0.03f)))
        c.save(); c.clipRect(0f, top, W, H)
        world.news.forEachIndexed { i, n ->
            val y = top + u * 0.02f + i * lh - newsScroll
            if (y > H || y + lh < top) return@forEachIndexed
            rr.set(u * 0.04f, y, W - u * 0.04f, y + lh * 0.86f)
            fill.color = if (i % 2 == 0) Color.WHITE else Color.rgb(255, 248, 230); c.drawRoundRect(rr, u * 0.02f, u * 0.02f, fill)
            text.typeface = med; text.textSize = u * 0.032f
            txt(c, fitW(n, rr.width() - u * 0.04f), rr.left + u * 0.02f, rr.centerY() + u * 0.012f, u * 0.032f, Color.rgb(60, 60, 75))
        }
        if (world.news.isEmpty()) txt(c, "No ha pasado nada todavía", W / 2, H / 2, u * 0.04f, Color.rgb(140, 140, 150), Paint.Align.CENTER)
        c.restore()
        fill.color = Color.argb(240, 255, 255, 255); c.drawRect(0f, 0f, W, top, fill)
        pill(c, u * 0.03f, (top - u * 0.068f) / 2, "◀ Isla", u * 0.036f, Color.rgb(255, 225, 120), Color.rgb(70, 55, 20)) { mode = 0 }
        txt(c, "📰 Noticias de ${world.island}", W / 2, top * 0.6f, u * 0.045f, Color.rgb(50, 50, 65), Paint.Align.CENTER, bold)
        txt(c, "🐟 ${world.fishTotal} peces", W - u * 0.04f, top * 0.6f, u * 0.032f, Color.rgb(40, 120, 200), Paint.Align.RIGHT, bold)
    }

    // =================================================================== toque
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var downT = 0f
    private var downActive = false
    private var moved = false
    private var dragKind = 0      // 0 nada, 1 mover isla, 2 mueble, 3 catálogo, 4 opciones, 5 lista, 6 noticias
    private var pendingMonito = -1
    private var grabDX = 0f
    private var grabDY = 0f

    private fun monitoAt(sx: Float, sy: Float): Monito? {
        val wx = toWX(sx); val wy = toWY(sy)
        return world.monitos.filter { it.state != St.INSIDE && wx in it.x - 40f..it.x + 40f && wy in it.y - 120f..it.y + 15f }.maxByOrNull { it.y }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (mode == 0) scaleDet.onTouchEvent(e)
        val x = e.x; val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x; downY = y; lastX = x; lastY = y; downT = t; downActive = true; moved = false; pinching = false
                pendingMonito = -1; dragKind = 0
                val onUi = hits.any { it.first.contains(x, y) }
                when (mode) {
                    0 -> if (!onUi) { dragKind = 1; pendingMonito = monitoAt(x, y)?.id ?: -1 }
                    1 -> {
                        val h = world.houses[houseIdx]
                        if (y > yf) dragKind = 3
                        else if (!onUi) {
                            val idx = itemRects.indices.reversed().firstOrNull { it < h.items.size && itemRects[it].contains(x, y) && !Furn.kinds[h.items[it].kind].wall && h.items[it].kind != 8 }
                                ?: itemRects.indices.reversed().firstOrNull { it < h.items.size && itemRects[it].contains(x, y) }
                            if (idx != null && cardId < 0) { selFurni = idx; dragKind = 2 }
                        }
                    }
                    2 -> if (optsArea.contains(x, y)) dragKind = 4
                    3 -> dragKind = 5
                    4 -> dragKind = 6
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> { moved = true; pendingMonito = -1 }
            MotionEvent.ACTION_MOVE -> {
                if (hypot(x - downX, y - downY) > 12 * dp) { moved = true; if (held < 0) pendingMonito = -1 }
                val dx = x - lastX; val dy = y - lastY
                lastX = x; lastY = y
                val hm = world.byId(held)
                if (hm != null) { hm.x = toWX(x).coerceIn(120f, P.W - 120f); hm.y = (toWY(y) + 40f).coerceIn(160f, P.H - 120f) }
                else if (e.pointerCount == 1 && !pinching) when (dragKind) {
                    1 -> if (moved) { camX -= dx / zoom; camY -= dy / zoom; clampCam() }
                    2 -> if (moved) moveFurni(x, y)
                    3 -> catScroll -= dx
                    4 -> edScroll -= dy
                    5 -> listScroll -= dy
                    6 -> newsScroll -= dy
                }
            }
            MotionEvent.ACTION_UP -> {
                downActive = false
                val hm = world.byId(held)
                if (hm != null) drop(hm)
                else if (!moved && !pinching) tap(x, y)
                pendingMonito = -1
            }
            MotionEvent.ACTION_CANCEL -> { downActive = false; world.byId(held)?.let { drop(it) }; pendingMonito = -1 }
        }
        return true
    }

    private fun moveFurni(x: Float, y: Float) {
        val h = world.houses[houseIdx]
        val f = h.items.getOrNull(selFurni) ?: return
        if (Furn.kinds[f.kind].wall) {
            f.y = ((y - y0) / (yw - y0)).coerceIn(0.2f, 0.8f); f.x = ((x - width * 0.12f) / (width * 0.76f)).coerceIn(0.06f, 0.94f)
        } else {
            f.y = ((y - yw) / (yf - yw)).coerceIn(0.02f, 1f)
            f.x = ((x - floorL(f.y)) / (floorR(f.y) - floorL(f.y))).coerceIn(0.06f, 0.94f)
        }
    }

    private fun tap(x: Float, y: Float) {
        hits.lastOrNull { it.first.contains(x, y) }?.let { it.second(); return }
        when (mode) {
            0 -> {
                if (cardId >= 0) { cardId = -1; cardMenu = false; return }
                val m = monitoAt(x, y)
                if (m != null) { cardId = m.id; cardMenu = false; m.agent?.start("wave", 1.2f); return }
                val b = buildingAt(toWX(x), toWY(y))
                if (b != null) {
                    if (b < 6) { houseIdx = b; selFurni = -1; mode = 1 }
                    else {
                        val inside = world.monitos.filter { it.place == b }
                        toast(if (inside.isEmpty()) "${P.placeName(b)}: no hay nadie" else "${P.placeName(b)}: " + inside.joinToString(", ") { it.name })
                    }
                }
            }
            1 -> { if (cardId >= 0) cardId = -1 else if (dragKind != 2) selFurni = -1 }
        }
    }

    /** Botón atrás del celular. Devuelve false si hay que salir. */
    fun back(): Boolean {
        when {
            cardMenu -> cardMenu = false
            cardId >= 0 -> cardId = -1
            mode == 1 && selFurni >= 0 -> selFurni = -1
            mode != 0 -> mode = 0
            else -> return false
        }
        return true
    }
}
