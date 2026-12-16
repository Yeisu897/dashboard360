package com.monitos.vida

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * El "cerebro" de un avatar: elige qué hacer (saludar, bailar, reírse, voltearse, caminar,
 * dormirse…), cambia sus caras y suelta burbujas (corazones, notas, zzz).
 */
open class AvatarActor(val kit: AvatarKit) {
    var x = 0f              // desplazamiento horizontal (-1..1) cuando está solo
    var view = 0            // 0 frente, 1 derecha, 2 espalda, 3 izquierda
    var walking = false
    var walkPhase = 0f
    var eyes = -1
    var mouth = -1
    var wave = 0f
    var jump = 0f
    var bob = 0f
    var blink = false
    var action: String? = null
    var actT = 0f
    var actDur = 0f
    var nextIn = 2f
    var time = 0f
    private var blinkIn = 3f
    private var targetX = 0f
    private var talkFlip = 0f

    class Bub(val text: String, val color: Int, var age: Float, val dx: Float)
    val bubbles = ArrayList<Bub>()

    protected fun e(n: String) = kit.idx("eyes", "av_eyes_$n")
    protected fun m(n: String) = kit.idx("mouth", "av_mouth_$n")

    open fun actions() = listOf("wave", "look", "spin", "jump", "dance", "laugh", "bored", "surprised", "love", "stroll", "think", "wink")

    fun start(a: String, dur: Float) { action = a; actT = 0f; actDur = dur }

    fun react() {
        start(listOf("jump", "laugh", "wave", "love", "surprised", "spin", "dance").random(), 1.6f)
        if (action == "dance") actDur = 3f
    }

    fun bubble(text: String, color: Int) { bubbles.add(Bub(text, color, 0f, (Math.random().toFloat() - 0.5f) * 0.6f)) }

    open fun duration(a: String) = when (a) {
        "dance" -> 3.2f; "stroll" -> 3.5f; "bored" -> 2.6f; "look" -> 2f; "spin" -> 1.3f; "think" -> 2.2f
        "sleep" -> 4f; "talk" -> 3f; else -> 1.6f
    }

    open fun update(dt: Float, width: Float) {
        time += dt
        blinkIn -= dt
        if (blinkIn <= 0f) { blink = true; if (blinkIn < -0.13f) { blink = false; blinkIn = 2.5f + Math.random().toFloat() * 2.5f } }
        bob = sin(time * 2.4f) * 0.008f
        bubbles.forEach { it.age += dt }
        bubbles.removeAll { it.age > 1.6f }
        val a = action
        if (a == null) {
            view = 0; eyes = -1; mouth = -1; wave = 0f; jump = 0f; walking = false
            nextIn -= dt
            if (nextIn <= 0f) { val n = actions().random(); start(n, duration(n)); targetX = (Math.random().toFloat() * 1.6f - 0.8f) }
            return
        }
        actT += dt
        val p = (actT / actDur).coerceIn(0f, 1f)
        when (a) {
            "wave" -> { wave = if (p < 0.95f) 80f + 22f * sin(p * 6f * PI.toFloat()) else 0f; mouth = 1; eyes = e("x_feliz") }
            "look" -> { view = if (p < 0.5f) 1 else 3; eyes = -1 }
            "spin" -> { view = intArrayOf(0, 1, 2, 3)[(p * 4f).toInt().coerceAtMost(3)]; jump = sin(p * PI.toFloat()) * 0.04f }
            "jump" -> { jump = abs(sin(p * 2f * PI.toFloat())) * 0.1f; eyes = e("x_feliz"); mouth = m("x_risa") }
            "dance" -> {
                walking = true; walkPhase += dt * 10f
                view = if ((actT * 2f).toInt() % 4 == 3) 2 else if ((actT * 2f).toInt() % 2 == 0) 1 else 3
                eyes = e("x_estrellas"); mouth = m("x_feliz"); jump = abs(sin(actT * 6f)) * 0.03f
                if ((actT * 3f).toInt() != ((actT - dt) * 3f).toInt()) bubble("♪", Color.rgb(90, 140, 255))
            }
            "laugh" -> { eyes = e("x_risa"); mouth = m("x_risa"); jump = abs(sin(actT * 14f)) * 0.015f }
            "bored" -> { eyes = e("x_aburrido"); mouth = if (p in 0.4f..0.7f) m("x_o") else m("x_plana") }
            "surprised" -> { eyes = e("x_sorpresa"); mouth = m("x_o"); jump = if (p < 0.3f) sin(p / 0.3f * PI.toFloat()) * 0.05f else 0f
                if (actT < dt * 1.5f) bubble("!", Color.rgb(255, 170, 0)) }
            "love" -> { eyes = 3; mouth = m("x_beso"); if ((actT * 3f).toInt() != ((actT - dt) * 3f).toInt()) bubble("♥", Color.rgb(255, 70, 110)) }
            "think" -> { eyes = e("x_picaro"); view = 1; if (actT < dt * 1.5f) bubble("?", Color.rgb(120, 120, 140)) }
            "wink" -> { eyes = e("x_guino"); mouth = m("x_picara") }
            "sleep" -> { eyes = e("x_sueno"); mouth = m("x_o"); bob = sin(time * 1.2f) * 0.012f
                if ((actT * 1.2f).toInt() != ((actT - dt) * 1.2f).toInt()) bubble("z", Color.rgb(140, 160, 220)) }
            "talk" -> {
                talkFlip += dt
                mouth = if ((talkFlip * 5f).toInt() % 2 == 0) m("open_mouth") else m("x_feliz")
                if ((actT * 1.1f).toInt() != ((actT - dt) * 1.1f).toInt()) bubble(listOf("♥", "♪", "★", "☺", "!", "?").random(), Color.rgb(60, 150, 230))
            }
            "stroll" -> {
                val d = targetX - x
                if (abs(d) > 0.02f && p < 0.9f) {
                    walking = true; walkPhase += dt * 9f; view = if (d > 0) 1 else 3
                    x += kotlin.math.sign(d) * min(abs(d), dt * 0.35f)
                } else { walking = false; view = 0 }
            }
            else -> {}
        }
        if (p >= 1f) {
            action = null; nextIn = 1.5f + Math.random().toFloat() * 3.5f
            if (a == "stroll" && abs(x) > 0.5f) { targetX = 0f; start("stroll", 2.5f) }
        }
    }

    fun bitmap(cfg: AvatarCfg, h: Int): Bitmap {
        val step = if (walking) ((walkPhase / (PI.toFloat() / 4f)).toInt() and 7) else -1
        val wq = (wave / 5f).roundToInt() * 5
        return kit.frame(cfg, h, view, step, eyes, mouth, blink && view != 2, wq)
    }

    private val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    fun drawBubbles(c: Canvas, cx: Float, topY: Float, size: Float) {
        for (b in bubbles) {
            val k = b.age / 1.6f
            bp.textSize = size * (0.8f + k * 0.4f)
            bp.color = (b.color and 0x00FFFFFF) or (((1f - k) * 255).toInt().coerceIn(0, 255) shl 24)
            c.drawText(b.text, cx + b.dx * size * 3f + sin(b.age * 5f) * size * 0.2f, topY - k * size * 3f, bp)
        }
    }
}

