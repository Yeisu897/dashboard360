package com.monitos.vida

import android.content.Context
import android.graphics.Color
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot

val PERS = listOf("Alegre", "Tímido", "Flojo", "Estudioso", "Romántico", "Gruñón", "Aventurero")
val PERS_EMO = listOf("😄", "😳", "😴", "🤓", "😍", "😠", "🤠")
val JOBS = listOf("Sin ocupación", "Oficinista", "Estudiante", "Pescador", "Chef")
val DAYS = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom")
val NAMES = listOf("Ana", "Beto", "Caro", "Dani", "Eli", "Fer", "Gabo", "Hana", "Iker", "Jime", "Kevin", "Luz", "Memo", "Nati", "Omar", "Pau")

fun statusName(s: Int) = when (s) { -1 -> "Rivales"; 1 -> "Amigos"; 2 -> "Mejores amigos"; 3 -> "Novios"; else -> "Conocidos" }
fun statusEmo(s: Int) = when (s) { -1 -> "💢"; 1 -> "🙂"; 2 -> "🤝"; 3 -> "💕"; else -> "👋" }

enum class St { IDLE, WALK, INSIDE, FISH, PLAY, CHAT, HELD }

class Rel(var v: Int = 0, var status: Int = 0)

/** El cerebro de animación de un monito (usa las caras y burbujas de AvatarActor). */
class Agent(kit: AvatarKit) : AvatarActor(kit) {
    override fun actions() = listOf("wave", "look", "spin", "jump", "laugh", "bored", "think", "wink", "surprised")
    fun custom(a: String) { start(a, 1e6f); walking = false; wave = 0f; jump = 0f; eyes = -1; mouth = -1 }
    fun held() {
        if (action != "held") custom("held")
        eyes = e("x_sorpresa"); mouth = m("x_o"); wave = 80f; view = 0
    }
    fun angry() { start("bored", 1.8f); bubble("💢", Color.rgb(230, 40, 40)) }
    fun happy() { start(listOf("laugh", "jump", "love").random(), 1.8f) }
    fun walkDir(dx: Float, dy: Float, dt: Float) {
        if (action != "walk") { custom("walk") }
        walking = true; walkPhase += dt * 9f
        view = if (abs(dx) > abs(dy) * 0.8f) (if (dx > 0) 1 else 3) else (if (dy > 0) 0 else 2)
    }
    fun clear() { action = null; walking = false; view = 0; eyes = -1; mouth = -1; wave = 0f; jump = 0f; nextIn = 1f + Math.random().toFloat() * 3f }
    fun face(dx: Float) { view = if (dx > 0) 1 else 3 }
    fun happyEyes() = e("x_feliz")
}

class Monito(var id: Int, var name: String, var cfg: AvatarCfg, var pers: Int, var job: Int, var home: Int) {
    var x = 1300f
    var y = 900f
    var energy = 85f
    var hunger = 80f
    var fun_ = 70f
    var social = 60f
    var fish = 0
    var wish = 0              // 0 nada, 1 comida, 2 regalo, 3 amigo, 4 ropa nueva
    var wishTarget = -1
    var wishCool = 300f
    val rel = HashMap<Int, Rel>()

    // simulación
    var state = St.IDLE
    var tx = 0f
    var ty = 0f
    var arrive: (() -> Unit)? = null
    var place = -1
    var until = 0f
    var partner = -1
    var timer = 0f
    var workedDay = -1
    var activity = "Paseando"
    var ix = 0.5f             // posición dentro de la casa
    var iy = 0.6f
    @Transient var agent: Agent? = null

    fun mood() = (energy + hunger + fun_ + social) / 4f
    fun moodEmo() = mood().let { if (it > 75) "😄" else if (it > 55) "🙂" else if (it > 35) "😐" else "😢" }
    fun relOf(o: Int) = rel.getOrPut(o) { Rel() }
    fun sleeping() = state == St.INSIDE && activity == "Durmiendo"

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("n", name); put("c", cfg.encode()); put("p", pers); put("j", job); put("h", home)
        put("x", x.toDouble()); put("y", y.toDouble())
        put("e", energy.toDouble()); put("hu", hunger.toDouble()); put("f", fun_.toDouble()); put("s", social.toDouble())
        put("fish", fish); put("wd", workedDay)
        if (state == St.INSIDE) { put("pl", place); put("un", until.toDouble()); put("ac", activity) }
        val r = JSONObject(); rel.forEach { (k, v) -> r.put(k.toString(), JSONArray().put(v.v).put(v.status)) }; put("r", r)
    }

    companion object {
        fun fromJson(o: JSONObject): Monito {
            val m = Monito(o.getInt("id"), o.getString("n"), AvatarCfg.decode(o.optString("c")), o.optInt("p"), o.optInt("j"), o.optInt("h"))
            m.x = o.optDouble("x", 1300.0).toFloat(); m.y = o.optDouble("y", 900.0).toFloat()
            m.energy = o.optDouble("e", 80.0).toFloat(); m.hunger = o.optDouble("hu", 80.0).toFloat()
            m.fun_ = o.optDouble("f", 70.0).toFloat(); m.social = o.optDouble("s", 60.0).toFloat()
            m.fish = o.optInt("fish"); m.workedDay = o.optInt("wd", -1)
            if (o.has("pl")) { m.state = St.INSIDE; m.place = o.getInt("pl"); m.until = o.optDouble("un").toFloat(); m.activity = o.optString("ac", "Descansando") }
            o.optJSONObject("r")?.let { r -> r.keys().forEach { k -> val a = r.getJSONArray(k); m.rel[k.toInt()] = Rel(a.getInt(0), a.getInt(1)) } }
            return m
        }
    }
}

/** Un mueble dentro de una casa. x 0..1 a lo ancho; y 0..1 profundidad (en la pared: altura). */
class Furni(var kind: Int, var x: Float, var y: Float, var color: Int, var flip: Boolean = false) {
    fun toJson() = JSONArray().put(kind).put(x.toDouble()).put(y.toDouble()).put(color).put(flip)
    companion object { fun from(a: JSONArray) = Furni(a.getInt(0), a.getDouble(1).toFloat(), a.getDouble(2).toFloat(), a.getInt(3), a.optBoolean(4)) }
}

class House(val idx: Int) {
    var wall = 0
    var wallColor = Color.rgb(255, 236, 210)
    var floor = 0
    var floorColor = Color.rgb(196, 140, 90)
    val items = ArrayList<Furni>()
    fun toJson() = JSONObject().apply {
        put("w", wall); put("wc", wallColor); put("f", floor); put("fc", floorColor)
        put("i", JSONArray().apply { items.forEach { put(it.toJson()) } })
    }
    fun load(o: JSONObject) {
        wall = o.optInt("w"); wallColor = o.optInt("wc", wallColor); floor = o.optInt("f"); floorColor = o.optInt("fc", floorColor)
        items.clear(); o.optJSONArray("i")?.let { a -> for (k in 0 until a.length()) items.add(Furni.from(a.getJSONArray(k))) }
    }
    fun defaults() {
        items.clear()
        items.add(Furni(8, 0.5f, 0.55f, Color.rgb(220, 90, 110)))
        items.add(Furni(0, 0.18f, 0.25f, Color.rgb(90, 140, 230)))
        items.add(Furni(2, 0.62f, 0.5f, Color.rgb(170, 110, 60)))
        items.add(Furni(3, 0.78f, 0.52f, Color.rgb(170, 110, 60)))
        items.add(Furni(5, 0.9f, 0.15f, Color.rgb(60, 170, 80)))
        items.add(Furni(6, 0.35f, 0.15f, Color.rgb(255, 210, 90)))
        items.add(Furni(11, 0.6f, 0.35f, Color.rgb(90, 160, 220)))
    }
}

/** Lugares fijos de la isla (unidades del mundo). */
object P {
    const val W = 2600f
    const val H = 1700f
    val houses = listOf(300f to 360f, 600f to 360f, 900f to 360f, 1200f to 360f, 300f to 760f, 600f to 760f)
    val office = 1900f to 380f
    val school = 2300f to 760f
    val cafe = 1580f to 760f
    val park = 1250f to 1110f
    val plaza = 1980f to 1180f
    const val lakeCx = 430f
    const val lakeCy = 1300f
    const val lakeRx = 360f
    const val lakeRy = 230f
    const val OFFICE = 10
    const val SCHOOL = 11
    const val CAFE = 12
    fun door(place: Int): Pair<Float, Float> = when (place) {
        OFFICE -> office.first to office.second + 18f
        SCHOOL -> school.first to school.second + 18f
        CAFE -> cafe.first to cafe.second + 18f
        else -> houses[place.coerceIn(0, houses.size - 1)].let { it.first to it.second + 18f }
    }
    fun placeName(place: Int) = when (place) { OFFICE -> "Oficina"; SCHOOL -> "Escuela"; CAFE -> "Café"; else -> "Casa ${place + 1}" }
    fun inLake(x: Float, y: Float, margin: Float = 0f): Boolean {
        val dx = (x - lakeCx) / (lakeRx + margin); val dy = (y - lakeCy) / (lakeRy + margin)
        return dx * dx + dy * dy < 1f
    }
    /** Zonas ocupadas por edificios (para que no caminen ni crezcan árboles ahí). */
    fun blocked(x: Float, y: Float, m: Float = 0f): Boolean {
        for ((hx, hy) in houses) if (x in hx - 120 - m..hx + 120 + m && y in hy - 230 - m..hy + 10 + m) return true
        if (x in office.first - 170 - m..office.first + 170 + m && y in office.second - 360 - m..office.second + 10 + m) return true
        if (x in school.first - 180 - m..school.first + 180 + m && y in school.second - 260 - m..school.second + 10 + m) return true
        if (x in cafe.first - 200 - m..cafe.first + 200 + m && y in cafe.second - 190 - m..cafe.second + 70 + m) return true
        if (hypot(x - park.first, y - park.second) < 110 + m) return true
        return false
    }
}

class World {
    val monitos = ArrayList<Monito>()
    val houses = List(6) { House(it) }
    var money = 500
    var gameMin = 8 * 60f
    var speed = 1
    var nextId = 1
    var fishTotal = 0
    var island = "Isla Monitos"
    val news = ArrayList<String>()

    val day get() = (gameMin / 1440f).toInt() + 1
    val hour get() = ((gameMin % 1440f) / 60f).toInt()
    val minute get() = (gameMin % 60f).toInt()
    val weekday get() = (day - 1) % 7
    val weekend get() = weekday >= 5
    fun clock() = String.format("%02d:%02d", hour, minute)
    fun byId(id: Int) = monitos.firstOrNull { it.id == id }

    fun log(s: String) { news.add(0, "${DAYS[weekday]} ${clock()} · $s"); while (news.size > 80) news.removeAt(news.size - 1) }

    fun freeHouse(): Int = (0 until houses.size).minByOrNull { h -> monitos.count { it.home == h } } ?: 0

    fun save(ctx: Context) {
        val o = JSONObject()
        o.put("money", money); o.put("min", gameMin.toDouble()); o.put("speed", speed); o.put("next", nextId); o.put("fish", fishTotal); o.put("isla", island)
        o.put("m", JSONArray().apply { monitos.forEach { put(it.toJson()) } })
        o.put("h", JSONArray().apply { houses.forEach { put(it.toJson()) } })
        o.put("news", JSONArray().apply { news.take(40).forEach { put(it) } })
        ctx.getSharedPreferences("monitos", Context.MODE_PRIVATE).edit().putString("world", o.toString()).apply()
    }

    companion object {
        fun load(ctx: Context, kit: AvatarKit): World {
            val w = World()
            val s = ctx.getSharedPreferences("monitos", Context.MODE_PRIVATE).getString("world", null)
            if (s != null) runCatching {
                val o = JSONObject(s)
                w.money = o.optInt("money", 500); w.gameMin = o.optDouble("min", 480.0).toFloat(); w.speed = o.optInt("speed", 1)
                w.nextId = o.optInt("next", 1); w.fishTotal = o.optInt("fish"); w.island = o.optString("isla", w.island)
                o.optJSONArray("m")?.let { a -> for (k in 0 until a.length()) w.monitos.add(Monito.fromJson(a.getJSONObject(k))) }
                o.optJSONArray("h")?.let { a -> for (k in 0 until minOf(a.length(), w.houses.size)) w.houses[k].load(a.getJSONObject(k)) }
                o.optJSONArray("news")?.let { a -> for (k in 0 until a.length()) w.news.add(a.getString(k)) }
                return w
            }
            // isla nueva con 4 monitos
            w.houses.forEach { it.defaults() }
            val cols = listOf(Color.rgb(255, 236, 210), Color.rgb(220, 240, 255), Color.rgb(230, 255, 220), Color.rgb(255, 225, 235), Color.rgb(245, 235, 255), Color.rgb(255, 250, 215))
            w.houses.forEachIndexed { i, h -> h.wallColor = cols[i] }
            for (k in 0 until 4) {
                val m = Monito(w.nextId++, NAMES[k], kit.random(), (0 until PERS.size).random(), listOf(1, 2, 3, 4)[k], k)
                m.x = 900f + k * 180f; m.y = 560f
                w.monitos.add(m)
            }
            w.log("¡Bienvenido a ${w.island}!")
            return w
        }
    }
}

// ------------------------------------------------------------ compartir monitos
fun exportCode(m: Monito): String {
    val o = JSONObject().put("n", m.name).put("c", m.cfg.encode()).put("p", m.pers).put("j", m.job)
    return "MONITO1:" + Base64.encodeToString(o.toString().toByteArray(), Base64.NO_WRAP or Base64.URL_SAFE)
}

/** Devuelve (nombre, avatar, personalidad, ocupación) o null si el código no sirve. */
fun importCode(text: String): Monito? {
    val i = text.indexOf("MONITO1:")
    if (i < 0) return null
    return runCatching {
    val tok = text.substring(i + 8).trim().split(Regex("\\s+"))[0]
    val o = JSONObject(String(Base64.decode(tok, Base64.NO_WRAP or Base64.URL_SAFE)))
    Monito(0, o.getString("n").take(14), AvatarCfg.decode(o.getString("c")), o.optInt("p").coerceIn(0, PERS.size - 1), o.optInt("j").coerceIn(0, JOBS.size - 1), 0)
    }.getOrNull()
}

/** Compatibilidad entre personalidades (cuánto sube la amistad al platicar). */
fun compat(a: Int, b: Int): Int {
    if (a == 5 || b == 5) return if (a == b) 3 else -5
    var v = 4
    if (a == b) v += 5
    if (a == 0 || b == 0) v += 4
    if (a == 4 || b == 4) v += 2
    if ((a == 1 && b == 6) || (a == 6 && b == 1)) v -= 3
    if ((a == 2 && b == 3) || (a == 3 && b == 2)) v -= 2
    return v
}

/** Lo que dice un monito cuando le hablas. */
fun phrase(m: Monito, w: World): String {
    val opts = ArrayList<String>()
    if (m.hunger < 40) opts += listOf("¡Tengo mucha hambre! 🍔", "Mi panza está rugiendo…")
    if (m.energy < 30) opts += listOf("Tengo sueñito… 😴", "Ya me quiero ir a dormir")
    if (m.fun_ < 35) opts += listOf("Estoy aburrid@… vamos a jugar", "Quisiera ir al parque")
    if (m.social < 35) opts += listOf("Me siento solit@", "Quiero platicar con alguien")
    when (m.wish) {
        1 -> opts += "¿Me invitas algo de comer? 🙏"
        2 -> opts += "Ojalá alguien me diera un regalo 🎁"
        3 -> w.byId(m.wishTarget)?.let { opts += "Me gustaría conocer a ${it.name}" }
        4 -> opts += "Quiero ropa nueva 👕"
    }
    val best = m.rel.entries.maxByOrNull { it.value.v }
    best?.let { (id, r) -> w.byId(id)?.let { o ->
        when (r.status) {
            3 -> opts += "Amo a ${o.name} 💕"
            2 -> opts += "${o.name} es mi mejor amig@"
            1 -> opts += "${o.name} me cae muy bien"
            else -> {}
        }
    } }
    m.rel.entries.firstOrNull { it.value.status == -1 }?.let { (id, _) -> w.byId(id)?.let { opts += "No soporto a ${it.name} 😤" } }
    if (m.fish > 0) opts += "¡Ya pesqué ${m.fish} peces! 🐟"
    opts += when (m.pers) {
        0 -> listOf("¡Qué día tan bonito! ☀️", "¡Jajaja! Todo me da risa")
        1 -> listOf("A-ah… hola…", "Me da pena hablar…")
        2 -> listOf("Cinco minutitos más…", "Trabajar es cansado")
        3 -> listOf("¿Sabías que los pulpos tienen tres corazones?", "Hoy aprendí algo nuevo 📚")
        4 -> listOf("Estoy buscando el amor 💘", "¿Crees en el amor a primera vista?")
        5 -> listOf("¿Qué me ves?", "Hmph.")
        else -> listOf("¡Quiero explorar toda la isla!", "¡A la aventura! 🗺️")
    }
    opts += listOf("¡Hola! Soy ${m.name}", "Me gusta vivir en ${w.island}")
    return opts.random()
}
