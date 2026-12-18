package com.procesos.monitor

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.BatteryManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Deflater
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** Prueba de CPU: 4 tareas reales (números primos, cálculo con decimales, cifrado, compresión). */
object CpuBench {
    @Volatile var cancel = false
    private val data = ByteArray(65536) { (it * 31 + it / 7).toByte() }

    private fun primes(): Int { val n = 60000; val s = BooleanArray(n + 1); var c = 0
        for (i in 2..n) { if (!s[i]) { c++; var j = i.toLong() * i; while (j <= n) { s[j.toInt()] = true; j += i } } }; return c }
    private val ma = Array(48) { i -> DoubleArray(48) { j -> (i * j % 7) * 0.5 + 1 } }
    private fun matrix(): Double { val n = 48; val r = Array(n) { DoubleArray(n) }; var s = 0.0
        for (i in 0 until n) for (k in 0 until n) { val a = ma[i][k]; val row = ma[k]; val ri = r[i]; for (j in 0 until n) ri[j] += a * row[j] }
        for (i in 0 until n) s += r[i][i]; return s }
    private fun hash(md: MessageDigest) = md.digest(data)[0].toInt()
    private fun zip(d: Deflater, out: ByteArray): Int { d.reset(); d.setInput(data, 0, 16384); d.finish(); var t = 0; while (!d.finished()) t += d.deflate(out); return t }

    val names = listOf("Números primos", "Cálculo con decimales", "Cifrado (SHA-256)", "Compresión")
    private val weights = doubleArrayOf(2.2, 0.55, 0.9, 1.4)

    /** Ejecuta la tarea k durante ms en un hilo; devuelve iteraciones/s. */
    private fun task(k: Int, ms: Long): Double {
        val md = MessageDigest.getInstance("SHA-256"); val d = Deflater(6); val out = ByteArray(32768)
        var it = 0; var sink = 0.0; val end = System.nanoTime() + ms * 1_000_000
        val t0 = System.nanoTime()
        while (System.nanoTime() < end && !cancel) { sink += when (k) { 0 -> primes().toDouble(); 1 -> matrix(); 2 -> hash(md).toDouble(); else -> zip(d, out).toDouble() }; it++ }
        d.end(); if (sink == -1.0) println()
        return it / ((System.nanoTime() - t0) / 1e9)
    }
    private fun parallel(k: Int, ms: Long, threads: Int): Double {
        val res = DoubleArray(threads)
        val ts = List(threads) { i -> Thread { res[i] = task(k, ms) }.apply { start() } }
        ts.forEach { it.join() }; return res.sum()
    }
    class Result(val single: Int, val multi: Int, val parts: List<Pair<Int, Int>>)
    fun run(progress: (String, Float) -> Unit): Result {
        cancel = false
        val n = Runtime.getRuntime().availableProcessors()
        task(0, 400) // calentamiento (JIT)
        val parts = ArrayList<Pair<Int, Int>>()
        for (k in 0..3) {
            progress("Un núcleo: ${names[k]}", k / 8f); val s = task(k, 1500) * weights[k]
            progress("$n núcleos: ${names[k]}", (k + 4) / 8f); val m = parallel(k, 1500, n) * weights[k]
            parts.add(s.toInt() to m.toInt())
        }
        progress("Listo", 1f)
        return Result(parts.sumOf { it.first } / 4, parts.sumOf { it.second } / 4, parts)
    }
    /** Un paso de la prueba de estrés: puntuación multinúcleo corta. */
    fun stressStep(ms: Long): Int { val n = Runtime.getRuntime().availableProcessors(); return ((0..3).sumOf { parallel(it, ms / 4, n) * weights[it] } / 4).toInt() }
}

/** Prueba de GPU: shader pesado (fractal + luz) dibujado en 3 escenas cada vez más pesadas. */
class GpuBench(private val onFps: (scene: Int, fps: Float) -> Unit, private val onDone: (List<Float>) -> Unit) : GLSurfaceView.Renderer {
    private val iters = intArrayOf(24, 80, 200)
    private var prog = 0; private var uT = 0; private var uR = 0; private var uI = 0
    private var w = 1; private var h = 1
    private var scene = 0; private var t0 = 0L; private var frames = 0; private var lastRep = 0L
    private val fps = ArrayList<Float>()
    @Volatile var finished = false
    private val quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); position(0) }
    private val vs = "attribute vec2 p; varying vec2 uv; void main(){ uv=p; gl_Position=vec4(p,0.,1.); }"
    private val fs = """
        precision highp float; varying vec2 uv; uniform float t; uniform vec2 r; uniform int it;
        void main(){
          vec2 c = vec2(-0.745 + 0.02*sin(t*0.3), 0.186 + 0.02*cos(t*0.2)) + uv*vec2(r.x/r.y,1.)*(0.9+0.6*sin(t*0.15));
          vec2 z = vec2(0.); float n = 0.;
          for (int i = 0; i < 400; i++) { if (i >= it) break; z = vec2(z.x*z.x - z.y*z.y, 2.*z.x*z.y) + c; if (dot(z,z) > 16.) break; n += 1.; }
          float f = n / float(it);
          vec3 col = 0.5 + 0.5*cos(6.2831*(f*3. + vec3(0.55,0.25,0.85) + t*0.1));
          float l = 0.; vec2 q = uv; for (int k = 0; k < 24; k++) { q = abs(q)/dot(q,q) - 0.8; l += exp(-abs(length(q)-0.5)*6.); }
          gl_FragColor = vec4(col * (0.4 + f) + vec3(0.1,0.6,1.)*l*0.04, 1.);
        }"""
    private fun sh(type: Int, src: String) = GLES20.glCreateShader(type).also { GLES20.glShaderSource(it, src); GLES20.glCompileShader(it) }
    override fun onSurfaceCreated(gl: GL10?, c: EGLConfig?) {
        prog = GLES20.glCreateProgram(); GLES20.glAttachShader(prog, sh(GLES20.GL_VERTEX_SHADER, vs)); GLES20.glAttachShader(prog, sh(GLES20.GL_FRAGMENT_SHADER, fs))
        GLES20.glBindAttribLocation(prog, 0, "p"); GLES20.glLinkProgram(prog)
        uT = GLES20.glGetUniformLocation(prog, "t"); uR = GLES20.glGetUniformLocation(prog, "r"); uI = GLES20.glGetUniformLocation(prog, "it")
    }
    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) { w = width; h = height; GLES20.glViewport(0, 0, w, h) }
    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        if (t0 == 0L) { t0 = now; lastRep = now }
        if (finished) { GLES20.glClearColor(0f, 0f, 0f, 1f); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT); return }
        GLES20.glUseProgram(prog)
        GLES20.glUniform1f(uT, (now - t0) / 1e9f + scene * 10); GLES20.glUniform2f(uR, w.toFloat(), h.toFloat()); GLES20.glUniform1i(uI, iters[scene])
        GLES20.glEnableVertexAttribArray(0); GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        frames++
        if (now - lastRep > 500_000_000L) { onFps(scene, frames / ((now - t0) / 1e9f)); lastRep = now }
        if (now - t0 > 7_000_000_000L) {
            fps.add(frames / ((now - t0) / 1e9f)); scene++; frames = 0; t0 = now
            if (scene >= iters.size) { finished = true; onDone(fps.toList()) }
        }
    }
    companion object {
        val sceneNames = listOf("Escena ligera", "Escena media", "Escena pesada")
        fun score(f: List<Float>) = (f[0] * 8 + f[1] * 25 + f[2] * 70).toInt()
    }
}

/** Batería: salud, capacidad estimada, consumo y prueba de duración. */
object BatteryTest {
    fun intent(ctx: Context): Intent? = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    fun charging(ctx: Context) = intent(ctx)?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)?.let { it != 0 } ?: false
    fun pct(ctx: Context) = intent(ctx)?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / maxOf(it.getIntExtra(BatteryManager.EXTRA_SCALE, 100), 1) } ?: 0
    /** Capacidad de fábrica (mAh) leída del perfil de energía del sistema. */
    fun design(ctx: Context): Int = runCatching {
        val c = Class.forName("com.android.internal.os.PowerProfile")
        val pp = c.getConstructor(Context::class.java).newInstance(ctx)
        (c.getMethod("getBatteryCapacity").invoke(pp) as Double).toInt()
    }.getOrDefault(0)
    /** Capacidad real estimada a partir de la carga actual y el %. */
    fun estimatedFull(ctx: Context): Int {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val cc = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val p = pct(ctx); if (cc <= 0 || p < 15) return 0
        val mah = if (cc > 100000) cc / 1000 else cc
        return mah * 100 / p
    }
    fun health(ctx: Context) = when (intent(ctx)?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Buena"; BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Sobrecalentada"; BatteryManager.BATTERY_HEALTH_DEAD -> "Agotada"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Sobrevoltaje"; BatteryManager.BATTERY_HEALTH_COLD -> "Fría"; else -> "Desconocida" }
    /** Corriente en mA (siempre positiva) y voltaje. */
    fun current(ctx: Context): Pair<Int, Float> { val (ma, v) = SysInfo.batteryNow(ctx); return kotlin.math.abs(ma) to v }
}
