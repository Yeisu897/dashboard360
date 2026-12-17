package com.procesos.monitor

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** Un botón del mapa: tipo 0 botón, 1 joystick de movimiento, 2 cámara (joystick derecho). Posiciones en fracción de pantalla. */
class PadItem(var kind: Int, var key: Int, var x: Float, var y: Float, var r: Float) {
    fun json() = JSONObject().put("k", kind).put("key", key).put("x", x.toDouble()).put("y", y.toDouble()).put("r", r.toDouble())
    companion object { fun of(o: JSONObject) = PadItem(o.getInt("k"), o.getInt("key"), o.getDouble("x").toFloat(), o.getDouble("y").toFloat(), o.getDouble("r").toFloat()) }
}

object Pad {
    private fun p(ctx: Context) = ctx.getSharedPreferences("pad", Context.MODE_PRIVATE)
    fun enabled(ctx: Context) = p(ctx).getBoolean("on", false)
    fun setEnabled(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("on", v).apply()
    fun analog(ctx: Context) = p(ctx).getBoolean("analog", true)
    fun setAnalog(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("analog", v).apply()
    fun lookSpeed(ctx: Context) = p(ctx).getInt("look", 50)
    fun load(ctx: Context, pkg: String): MutableList<PadItem> = runCatching {
        val a = JSONArray(p(ctx).getString("map_$pkg", "[]")); MutableList(a.length()) { PadItem.of(a.getJSONObject(it)) }
    }.getOrDefault(mutableListOf())
    fun save(ctx: Context, pkg: String, l: List<PadItem>) = p(ctx).edit().putString("map_$pkg", JSONArray().apply { l.forEach { put(it.json()) } }.toString()).apply()
    fun mappedGames(ctx: Context) = p(ctx).all.keys.filter { it.startsWith("map_") }.map { it.removePrefix("map_") }.filter { load(ctx, it).isNotEmpty() }

    fun controllers(): List<String> {
        val out = ArrayList<String>()
        for (id in InputDevice.getDeviceIds()) {
            val d: InputDevice = InputDevice.getDevice(id) ?: continue
            val src = d.sources
            if ((src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD || (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) out.add(d.name)
        }
        return out.distinct()
    }

    fun label(key: Int) = when (key) {
        KeyEvent.KEYCODE_BUTTON_A -> "A"; KeyEvent.KEYCODE_BUTTON_B -> "B"; KeyEvent.KEYCODE_BUTTON_X -> "X"; KeyEvent.KEYCODE_BUTTON_Y -> "Y"
        KeyEvent.KEYCODE_BUTTON_L1 -> "L1"; KeyEvent.KEYCODE_BUTTON_R1 -> "R1"; KeyEvent.KEYCODE_BUTTON_L2 -> "L2"; KeyEvent.KEYCODE_BUTTON_R2 -> "R2"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "L3"; KeyEvent.KEYCODE_BUTTON_THUMBR -> "R3"; KeyEvent.KEYCODE_BUTTON_START -> "START"; KeyEvent.KEYCODE_BUTTON_SELECT -> "SELECT"
        KeyEvent.KEYCODE_DPAD_UP -> "▲"; KeyEvent.KEYCODE_DPAD_DOWN -> "▼"; KeyEvent.KEYCODE_DPAD_LEFT -> "◀"; KeyEvent.KEYCODE_DPAD_RIGHT -> "▶"
        KeyEvent.KEYCODE_BUTTON_MODE -> "HOME"; else -> KeyEvent.keyCodeToString(key).removePrefix("KEYCODE_").removePrefix("BUTTON_")
    }
    val pickKeys = listOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2,
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT)

    // ------------------------------------------------------------ motor en vivo
    @Volatile var active = false
    private var items: List<PadItem> = emptyList()
    private var sw = 1080f; private var sh = 2400f
    private var speed = 1f
    private val dpad = BooleanArray(4)       // arriba, abajo, izq, der
    private var lx = 0f; private var ly = 0f
    private var lookX = 0f; private var lookY = 0f; private var looking = false; private var rx = 0f; private var ry = 0f
    private var trigL = false; private var trigR = false
    private var hatX = 0f; private var hatY = 0f
    private val h = Handler(Looper.getMainLooper())

    fun start(ctx: Context, pkg: String): Boolean {
        items = load(ctx, pkg); if (items.isEmpty()) { active = false; return false }
        val dm = DisplayMetrics(); @Suppress("DEPRECATION") (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        sw = dm.widthPixels.toFloat(); sh = dm.heightPixels.toFloat(); speed = 0.4f + lookSpeed(ctx) / 50f
        active = true; return true
    }
    fun stop() { active = false; looking = false; Touch.releaseAll(); h.removeCallbacks(lookTick) }

    private fun stick() = items.firstOrNull { it.kind == 1 }
    private fun look() = items.firstOrNull { it.kind == 2 }
    private fun r(it: PadItem) = it.r * min(sw, sh)

    fun isPad(e: KeyEvent) = (e.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD || (e.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
        (e.source and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD || KeyEvent.isGamepadButton(e.keyCode)

    /** Devuelve true si el botón está en el mapa (lo consumimos). */
    fun onKey(e: KeyEvent): Boolean {
        if (!active || e.repeatCount > 0 && e.action == KeyEvent.ACTION_DOWN) return active && items.any { it.key == e.keyCode }
        return key(e.keyCode, e.action == KeyEvent.ACTION_DOWN)
    }
    private fun key(code: Int, down: Boolean): Boolean {
        var used = false
        items.filter { it.kind == 0 && it.key == code }.forEach { Touch.set("k$code", it.x * sw, it.y * sh, down); used = true }
        if (!used) {
            val d = when (code) { KeyEvent.KEYCODE_DPAD_UP -> 0; KeyEvent.KEYCODE_DPAD_DOWN -> 1; KeyEvent.KEYCODE_DPAD_LEFT -> 2; KeyEvent.KEYCODE_DPAD_RIGHT -> 3; else -> -1 }
            if (d >= 0 && stick() != null) { dpad[d] = down; updateStick(); used = true }
        }
        return used
    }

    fun onMotion(e: MotionEvent): Boolean {
        if (!active) return false
        fun ax(a: Int) = e.getAxisValue(a)
        lx = ax(MotionEvent.AXIS_X); ly = ax(MotionEvent.AXIS_Y)
        rx = ax(MotionEvent.AXIS_Z); ry = ax(MotionEvent.AXIS_RZ)
        // cruceta como ejes
        val nhx = ax(MotionEvent.AXIS_HAT_X); val nhy = ax(MotionEvent.AXIS_HAT_Y)
        if (nhx != hatX) { if (hatX < -0.5f) key(KeyEvent.KEYCODE_DPAD_LEFT, false); if (hatX > 0.5f) key(KeyEvent.KEYCODE_DPAD_RIGHT, false)
            if (nhx < -0.5f) key(KeyEvent.KEYCODE_DPAD_LEFT, true); if (nhx > 0.5f) key(KeyEvent.KEYCODE_DPAD_RIGHT, true); hatX = nhx }
        if (nhy != hatY) { if (hatY < -0.5f) key(KeyEvent.KEYCODE_DPAD_UP, false); if (hatY > 0.5f) key(KeyEvent.KEYCODE_DPAD_DOWN, false)
            if (nhy < -0.5f) key(KeyEvent.KEYCODE_DPAD_UP, true); if (nhy > 0.5f) key(KeyEvent.KEYCODE_DPAD_DOWN, true); hatY = nhy }
        // gatillos analógicos como L2/R2
        val lt = maxOf(ax(MotionEvent.AXIS_LTRIGGER), ax(MotionEvent.AXIS_BRAKE)) > 0.5f
        val rt = maxOf(ax(MotionEvent.AXIS_RTRIGGER), ax(MotionEvent.AXIS_GAS)) > 0.5f
        if (lt != trigL) { trigL = lt; key(KeyEvent.KEYCODE_BUTTON_L2, lt) }
        if (rt != trigR) { trigR = rt; key(KeyEvent.KEYCODE_BUTTON_R2, rt) }
        updateStick()
        val lk = look()
        if (lk != null) {
            val on = hypot(rx, ry) > 0.15f
            if (on && !looking) { looking = true; lookX = lk.x * sw; lookY = lk.y * sh; Touch.set("look", lookX, lookY, true); h.post(lookTick) }
            if (!on && looking) { looking = false; Touch.set("look", lookX, lookY, false) }
        }
        return true
    }

    private fun updateStick() {
        val s = stick() ?: return
        var x = lx; var y = ly
        if (dpad.any { it }) { x = (if (dpad[3]) 1f else 0f) - (if (dpad[2]) 1f else 0f); y = (if (dpad[1]) 1f else 0f) - (if (dpad[0]) 1f else 0f) }
        val m = hypot(x, y)
        if (m < 0.18f) { Touch.set("stick", s.x * sw, s.y * sh, false); return }
        val k = if (m > 1f) 1f / m else 1f
        Touch.set("stick", s.x * sw + x * k * r(s), s.y * sh + y * k * r(s), true)
    }

    /** La cámara arrastra el dedo mientras empujas el joystick derecho; si llega al borde, lo vuelve a centrar. */
    private val lookTick = object : Runnable {
        override fun run() {
            val lk = look() ?: return
            if (!active || !looking) return
            lookX += rx * 14f * speed * (sw / 1080f); lookY += ry * 14f * speed * (sw / 1080f)
            val cx = lk.x * sw; val cy = lk.y * sh
            if (hypot(lookX - cx, lookY - cy) > r(lk)) {
                Touch.set("look", lookX, lookY, false)
                lookX = cx; lookY = cy
                h.postDelayed({ if (looking) Touch.set("look", lookX, lookY, true) }, 40)
            } else Touch.set("look", lookX, lookY, true)
            h.postDelayed(this, 16)
        }
    }
}

/** Convierte "dedos virtuales" en gestos reales usando el servicio de accesibilidad (sin root). */
object Touch {
    private class P(var x: Float, var y: Float, var held: Boolean) { var stroke: GestureDescription.StrokeDescription? = null; var lx = 0f; var ly = 0f }
    private val ptrs = LinkedHashMap<String, P>()
    private var busy = false
    private val h = Handler(Looper.getMainLooper())
    private const val FRAME = 34L

    fun set(id: String, x: Float, y: Float, held: Boolean) = h.post {
        val p = ptrs[id]
        if (p == null) { if (held) ptrs[id] = P(x, y, true) } else { p.x = x; p.y = y; p.held = held }
        if (!busy) frame()
    }
    fun releaseAll() = h.post { ptrs.values.forEach { it.held = false }; if (!busy) frame() }

    private fun frame() {
        val s = StopService.instance
        if (s == null || ptrs.isEmpty()) { busy = false; ptrs.clear(); return }
        val b = GestureDescription.Builder(); val ended = ArrayList<String>(); var n = 0
        for ((id, p) in ptrs) {
            if (n >= GestureDescription.getMaxStrokeCount()) break
            val path = Path()
            val prev = p.stroke
            val st = if (prev == null) { path.moveTo(p.x, p.y); GestureDescription.StrokeDescription(path, 0, FRAME, p.held) }
                else { path.moveTo(p.lx, p.ly); if (p.lx != p.x || p.ly != p.y) path.lineTo(p.x, p.y); prev.continueStroke(path, 0, FRAME, p.held) }
            p.stroke = st; p.lx = p.x; p.ly = p.y
            if (!p.held) ended.add(id)
            b.addStroke(st); n++
        }
        ended.forEach { ptrs.remove(it) }
        busy = s.dispatchGesture(b.build(), object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) { h.post { frame() } }
            override fun onCancelled(g: GestureDescription?) { h.post { ptrs.values.forEach { it.stroke = null }; frame() } }
        }, null)
        if (!busy) ptrs.values.forEach { it.stroke = null }
    }
}

/** Ventanita invisible que recibe los botones y joysticks del control mientras juegas. */
@SuppressLint("ViewConstructor")
class PadInput(ctx: Context) : View(ctx) {
    init { isFocusable = true; isFocusableInTouchMode = true }
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_BACK && !KeyEvent.isGamepadButton(e.keyCode)) {
            if (e.action == KeyEvent.ACTION_UP) StopService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); return true }
        if (e.keyCode == KeyEvent.KEYCODE_BUTTON_B && !Pad.onKey(e)) { if (e.action == KeyEvent.ACTION_UP) StopService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); return true }
        return Pad.onKey(e) || super.dispatchKeyEvent(e)
    }
    override fun dispatchGenericMotionEvent(e: MotionEvent) = Pad.onMotion(e) || super.dispatchGenericMotionEvent(e)
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (!f) post { requestFocus() } }
}

/** Editor que se pone encima del juego para acomodar los botones del control. */
@SuppressLint("ViewConstructor")
class PadEditor(ctx: Context, private val pkg: String, private val onClose: () -> Unit) : FrameLayout(ctx) {
    private val items = Pad.load(ctx, pkg)
    private var sel: PadItem? = null
    private var waitKey = false
    private val dp = resources.displayMetrics.density
    private val hint: TextView
    private val chips: LinearLayout
    private val canvasV: View

    private fun px(v: Float) = (v * dp).toInt()
    private fun bg(c: Int) = GradientDrawable().apply { setColor(c); cornerRadius = 14 * dp }
    private fun btn(s: String, c: Int = 0xCC1B2A4A.toInt(), run: () -> Unit) = TextView(context).apply {
        text = s; textSize = 12.5f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        background = bg(c); setPadding(px(10f), px(8f), px(10f), px(8f)); setOnClickListener { run() }
    }

    init {
        isFocusable = true; isFocusableInTouchMode = true
        setBackgroundColor(0x55000000)
        canvasV = object : View(ctx) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG); val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
            var drag: PadItem? = null; var ox = 0f; var oy = 0f
            override fun onDraw(c: Canvas) {
                val w = width.toFloat(); val hh = height.toFloat(); val m = min(w, hh)
                for (it in items) {
                    val cx = it.x * w; val cy = it.y * hh; val rr = it.r * m
                    val col = when (it.kind) { 1 -> 0xFF3DFFA8.toInt(); 2 -> 0xFFFFB13D.toInt(); else -> 0xFF22D3FF.toInt() }
                    p.style = Paint.Style.FILL; p.color = (col and 0x00FFFFFF) or 0x44000000; c.drawCircle(cx, cy, rr, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = if (it === sel) 5 * dp else 2.5f * dp; p.color = if (it === sel) Color.WHITE else col; c.drawCircle(cx, cy, rr, p)
                    t.textSize = (rr * 0.6f).coerceIn(11 * dp, 22 * dp)
                    c.drawText(when (it.kind) { 1 -> "🕹 MOVER"; 2 -> "👁 CÁMARA"; else -> Pad.label(it.key) }, cx, cy + t.textSize * 0.35f, t)
                }
            }
            override fun onTouchEvent(e: MotionEvent): Boolean {
                val w = width.toFloat(); val hh = height.toFloat(); val m = min(w, hh)
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { drag = items.lastOrNull { hypot(e.x - it.x * w, e.y - it.y * hh) < maxOf(it.r * m, 28 * dp) }; sel = drag ?: sel
                        drag?.let { ox = e.x - it.x * w; oy = e.y - it.y * hh }; invalidate() }
                    MotionEvent.ACTION_MOVE -> drag?.let { it.x = ((e.x - ox) / w).coerceIn(0f, 1f); it.y = ((e.y - oy) / hh).coerceIn(0f, 1f); invalidate() }
                    MotionEvent.ACTION_UP -> drag = null
                }
                return true
            }
        }
        addView(canvasV, LayoutParams(-1, -1))
        val bar = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = bg(0xE60A1020.toInt()); setPadding(px(8f), px(8f), px(8f), px(8f)) }
        hint = TextView(ctx).apply { textSize = 12.5f; setTextColor(0xFFCFE7FF.toInt()); gravity = Gravity.CENTER; text = "Arrastra los círculos sobre los botones del juego" }
        bar.addView(hint)
        val r1 = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(6f), 0, 0) }
        fun add(v: View) = r1.addView(v, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = px(5f) })
        add(btn("+ Botón") { waitKey = true; chips.visibility = VISIBLE; hint.text = "Presiona un botón del control… o elige uno abajo"; requestFocus() })
        add(btn("+ Mover") { if (items.none { it.kind == 1 }) { items.add(PadItem(1, -1, 0.2f, 0.7f, 0.12f).also { sel = it }); canvasV.invalidate() } })
        add(btn("+ Cámara") { if (items.none { it.kind == 2 }) { items.add(PadItem(2, -1, 0.7f, 0.45f, 0.2f).also { sel = it }); canvasV.invalidate() } })
        add(btn("−") { sel?.let { it.r = (it.r - 0.01f).coerceAtLeast(0.03f); canvasV.invalidate() } })
        add(btn("+") { sel?.let { it.r = (it.r + 0.01f).coerceAtMost(0.35f); canvasV.invalidate() } })
        add(btn("🗑") { sel?.let { items.remove(it); sel = null; canvasV.invalidate() } })
        add(btn("✔ Guardar", 0xFF1C8C5A.toInt()) { Pad.save(context, pkg, items); Logros.add(context, "pad", 1); onClose() })
        add(btn("✕", 0xFF8C1C3A.toInt()) { onClose() })
        bar.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(r1) })
        chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; visibility = GONE; setPadding(0, px(6f), 0, 0) }
        Pad.pickKeys.forEach { k -> chips.addView(btn(Pad.label(k), 0xCC22305A.toInt()) { addKey(k) }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = px(4f) }) }
        bar.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        addView(bar, LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = px(24f) })
    }

    private fun addKey(k: Int) {
        waitKey = false; chips.visibility = GONE
        items.add(PadItem(0, k, 0.8f, 0.7f, 0.06f).also { sel = it })
        hint.text = "Botón ${Pad.label(k)} agregado: arrástralo encima del botón del juego"
        canvasV.invalidate()
    }
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_BACK && !KeyEvent.isGamepadButton(e.keyCode)) { if (e.action == KeyEvent.ACTION_UP) onClose(); return true }
        if (waitKey && Pad.isPad(e) && e.action == KeyEvent.ACTION_UP) { addKey(e.keyCode); return true }
        if (Pad.isPad(e)) return true
        return super.dispatchKeyEvent(e)
    }
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
        if (waitKey) {
            if (e.getAxisValue(MotionEvent.AXIS_RTRIGGER) > 0.6f || e.getAxisValue(MotionEvent.AXIS_GAS) > 0.6f) { addKey(KeyEvent.KEYCODE_BUTTON_R2); return true }
            if (e.getAxisValue(MotionEvent.AXIS_LTRIGGER) > 0.6f || e.getAxisValue(MotionEvent.AXIS_BRAKE) > 0.6f) { addKey(KeyEvent.KEYCODE_BUTTON_L2); return true }
        }
        return true
    }
}

/** Probador de control: muestra en vivo qué botón y joystick estás moviendo. */
class PadTestView(ctx: Context) : View(ctx) {
    private val down = HashSet<Int>()
    private var lx = 0f; private var ly = 0f; private var rx = 0f; private var ry = 0f; private var lt = 0f; private var rt = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    var last = "Mueve o presiona algo en tu control"
    fun key(e: KeyEvent) { if (e.action == KeyEvent.ACTION_DOWN) down.add(e.keyCode) else down.remove(e.keyCode); last = "Botón: ${Pad.label(e.keyCode)}"; invalidate() }
    fun motion(e: MotionEvent) {
        lx = e.getAxisValue(MotionEvent.AXIS_X); ly = e.getAxisValue(MotionEvent.AXIS_Y); rx = e.getAxisValue(MotionEvent.AXIS_Z); ry = e.getAxisValue(MotionEvent.AXIS_RZ)
        lt = maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)); rt = maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X); val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        listOf(KeyEvent.KEYCODE_DPAD_LEFT to (hx < -0.5f), KeyEvent.KEYCODE_DPAD_RIGHT to (hx > 0.5f), KeyEvent.KEYCODE_DPAD_UP to (hy < -0.5f), KeyEvent.KEYCODE_DPAD_DOWN to (hy > 0.5f))
            .forEach { (k, on) -> if (on) down.add(k) else down.remove(k) }
        last = "Joysticks: izq ${"%.2f".format(lx)}, ${"%.2f".format(ly)} · der ${"%.2f".format(rx)}, ${"%.2f".format(ry)}"; invalidate()
    }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val u = min(w / 10f, h / 5f)
        p.style = Paint.Style.FILL; p.color = 0xFF0A1020.toInt(); c.drawRoundRect(0f, 0f, w, h, 30f, 30f, p)
        fun stick(cx: Float, cy: Float, x: Float, y: Float, lab: String) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = 0x6622D3FF; c.drawCircle(cx, cy, u, p)
            p.style = Paint.Style.FILL; p.color = 0xFF22D3FF.toInt(); c.drawCircle(cx + x * u, cy + y * u, u * 0.35f, p)
            t.textSize = u * 0.3f; c.drawText(lab, cx, cy + u * 1.5f, t)
        }
        fun b(cx: Float, cy: Float, k: Int) {
            p.style = Paint.Style.FILL; p.color = if (k in down) 0xFFFF3DCB.toInt() else 0x33FFFFFF; c.drawCircle(cx, cy, u * 0.38f, p)
            t.textSize = u * 0.3f; c.drawText(Pad.label(k), cx, cy + u * 0.11f, t)
        }
        stick(w * 0.3f, h * 0.62f, lx, ly, "L"); stick(w * 0.62f, h * 0.62f, rx, ry, "R")
        b(w * 0.84f, h * 0.28f, KeyEvent.KEYCODE_BUTTON_Y); b(w * 0.84f, h * 0.58f, KeyEvent.KEYCODE_BUTTON_A); b(w * 0.76f, h * 0.43f, KeyEvent.KEYCODE_BUTTON_X); b(w * 0.92f, h * 0.43f, KeyEvent.KEYCODE_BUTTON_B)
        b(w * 0.12f, h * 0.22f, KeyEvent.KEYCODE_DPAD_UP); b(w * 0.12f, h * 0.5f, KeyEvent.KEYCODE_DPAD_DOWN); b(w * 0.05f, h * 0.36f, KeyEvent.KEYCODE_DPAD_LEFT); b(w * 0.19f, h * 0.36f, KeyEvent.KEYCODE_DPAD_RIGHT)
        b(w * 0.3f, h * 0.12f, KeyEvent.KEYCODE_BUTTON_L1); b(w * 0.62f, h * 0.12f, KeyEvent.KEYCODE_BUTTON_R1)
        p.color = 0xFFFF3DCB.toInt(); c.drawRect(w * 0.4f, h * 0.08f, w * 0.4f + w * 0.08f * lt, h * 0.12f, p); c.drawRect(w * 0.5f, h * 0.08f, w * 0.5f + w * 0.08f * rt, h * 0.12f, p)
        t.textSize = u * 0.28f; c.drawText("L2 / R2", w * 0.49f, h * 0.2f, t)
        t.textSize = u * 0.3f; t.color = 0xFF9DB0CF.toInt(); c.drawText(last, w / 2, h * 0.95f, t); t.color = Color.WHITE
    }
}
