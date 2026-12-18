package com.procesos.monitor

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.concurrent.thread
import kotlin.math.sqrt

/**
 * Vibración tipo control: escucha el sonido que sale del juego (con tu permiso)
 * y vibra en cada golpe fuerte: disparos, saltos, explosiones, choques.
 */
class HapticService : Service() {
    companion object {
        @Volatile var running = false
        @Volatile var level = 0f            // para la barrita en vivo de la app
        @Volatile var hits = 0
        fun prefs(ctx: Context) = ctx.getSharedPreferences("haptic", Context.MODE_PRIVATE)
        fun intensity(ctx: Context) = prefs(ctx).getInt("int", 70)
        fun sensitivity(ctx: Context) = prefs(ctx).getInt("sens", 55)
        fun mode(ctx: Context) = prefs(ctx).getInt("mode", 0)          // 0 todo, 1 solo graves (explosiones), 2 solo agudos (disparos)
        fun onlyGames(ctx: Context) = prefs(ctx).getBoolean("games", true)
        /** Pide el permiso de capturar el audio (lo maneja MainActivity en onActivityResult). */
        fun ask(a: Activity, req: Int) {
            val mpm = a.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            a.startActivityForResult(mpm.createScreenCaptureIntent(), req)
        }
        fun start(ctx: Context, code: Int, data: Intent) {
            val i = Intent(ctx, HapticService::class.java).putExtra("code", code).putExtra("data", data)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }
        fun stop(ctx: Context) = ctx.stopService(Intent(ctx, HapticService::class.java))
        fun vibrator(ctx: Context): Vibrator = if (Build.VERSION.SDK_INT >= 31) (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            else @Suppress("DEPRECATION") ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        /** Un golpe de vibración con fuerza 0..1. */
        fun pulse(v: Vibrator, ms: Long, strength: Float) {
            val amp = (strength.coerceIn(0.05f, 1f) * 255).toInt().coerceIn(1, 255)
            runCatching { v.vibrate(VibrationEffect.createOneShot(ms, if (v.hasAmplitudeControl()) amp else VibrationEffect.DEFAULT_AMPLITUDE)) }
        }
    }

    private var projection: MediaProjection? = null
    @Volatile private var loop = false
    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("haptic", "Vibración de juegos", NotificationManager.IMPORTANCE_MIN))
        val n = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "haptic") else @Suppress("DEPRECATION") Notification.Builder(this))
            .setContentTitle("Vibración de juegos activa").setContentText("Vibra con disparos, saltos y explosiones").setSmallIcon(android.R.drawable.ic_lock_silent_mode_off).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(8, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) else startForeground(8, n)
        if (loop) return START_NOT_STICKY
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra("data", Intent::class.java) else @Suppress("DEPRECATION") intent?.getParcelableExtra("data")
        val code = intent?.getIntExtra("code", 0) ?: 0
        if (data == null || Build.VERSION.SDK_INT < 29) { stopSelf(); return START_NOT_STICKY }
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = runCatching { mpm.getMediaProjection(code, data) }.getOrNull()
        val pr = projection ?: run { stopSelf(); return START_NOT_STICKY }
        pr.registerCallback(object : MediaProjection.Callback() { override fun onStop() { loop = false; stopSelf() } }, null)
        running = true; loop = true
        thread(name = "haptic") { listen(pr) }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun listen(pr: MediaProjection) {
        val rate = 48000
        val cfg = AudioPlaybackCaptureConfiguration.Builder(pr)
            .addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = runCatching {
            AudioRecord.Builder().setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                .setBufferSizeInBytes(maxOf(minBuf, 8192)).setAudioPlaybackCaptureConfig(cfg).build()
        }.getOrNull()
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) { loop = false; stopSelf(); return }
        val vib = vibrator(this)
        val buf = ShortArray(480)                       // 10 ms
        var lp = 0.0; var hpPrev = 0.0; var hp = 0.0
        var avgAll = 0.0005; var avgLow = 0.0005; var avgHigh = 0.0005
        var last = 0L; var cfgAt = 0L
        var sens = 2.4; var inten = 0.7f; var mode = 0; var onlyG = true
        rec.startRecording()
        while (loop) {
            val n = rec.read(buf, 0, buf.size); if (n <= 0) continue
            val now = System.currentTimeMillis()
            if (now - cfgAt > 1000) { cfgAt = now; sens = 3.6 - sensitivity(this) / 100.0 * 2.4; inten = intensity(this) / 100f; mode = mode(this); onlyG = onlyGames(this) }
            var eAll = 0.0; var eLow = 0.0; var eHigh = 0.0
            for (i in 0 until n) {
                val x = buf[i] / 32768.0
                lp += 0.025 * (x - lp)                 // pasa-bajos ~200 Hz: golpes graves, explosiones, saltos
                hp = 0.9 * (hp + x - hpPrev); hpPrev = x  // pasa-altos: disparos, chasquidos
                eAll += x * x; eLow += lp * lp; eHigh += hp * hp
            }
            eAll = sqrt(eAll / n); eLow = sqrt(eLow / n); eHigh = sqrt(eHigh / n)
            level = (eAll * 4).toFloat().coerceAtMost(1f)
            val rAll = eAll / avgAll; val rLow = eLow / avgLow; val rHigh = eHigh / avgHigh
            avgAll += 0.015 * (eAll - avgAll); avgLow += 0.015 * (eLow - avgLow); avgHigh += 0.015 * (eHigh - avgHigh)
            val r = when (mode) { 1 -> rLow; 2 -> rHigh; else -> maxOf(rAll, rLow * 1.1) }
            val e = when (mode) { 1 -> eLow; 2 -> eHigh; else -> eAll }
            if (r > sens && e > 0.02 && now - last > 70 && (!onlyG || GameService.inGame || !GameService.running)) {
                last = now; hits++
                val strength = (((r - sens) / 4 + 0.35) * inten).toFloat()
                val bassy = eLow / (eAll + 1e-6)
                val ms = (22 + bassy.coerceAtMost(1.0) * 60).toLong()    // explosiones vibran más largo
                pulse(vib, ms, strength)
            }
        }
        runCatching { rec.stop() }; rec.release()
    }

    override fun onDestroy() { loop = false; running = false; level = 0f; runCatching { projection?.stop() }; super.onDestroy() }
}
