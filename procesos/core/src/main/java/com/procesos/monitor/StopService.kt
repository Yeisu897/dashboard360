package com.procesos.monitor

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Presiona por ti "Forzar detención" y "Aceptar" en la información de cada app de la fila.
 * Solo hace algo cuando la app le manda una lista; el resto del tiempo no toca nada.
 */
class StopService : AccessibilityService() {
    companion object {
        var instance: StopService? = null
        private val queue = ArrayDeque<String>()
        var current: String? = null
            private set
        private var step = 0
        var done = 0
            private set
        var total = 0
            private set
        var onFinish: ((Int, Int) -> Unit)? = null
        private val h = Handler(Looper.getMainLooper())

        // textos del botón en distintas marcas y versiones
        private val FORCE = listOf("Forzar detención", "Forzar detencion", "Forzar cierre", "Forzar parada", "Forzar detener", "Forzar la detención",
            "Detener", "Finalizar", "Forzar", "Force stop", "Force Stop", "FORCE STOP")
        private val CONFIRM = listOf("Aceptar", "ACEPTAR", "OK", "Ok", "Sí", "Si", "Forzar detención", "Forzar cierre", "Detener", "Force stop", "Confirmar")

        fun start(ctx: Context, pkgs: List<String>, finish: (Int, Int) -> Unit) {
            queue.clear(); queue.addAll(pkgs); done = 0; total = pkgs.size; onFinish = finish
            next(ctx)
        }

        fun cancel() { queue.clear(); current = null }

        private fun next(ctx: Context) {
            h.removeCallbacksAndMessages(null)
            val p = queue.removeFirstOrNull()
            current = p; step = 0
            if (p == null) {
                // terminamos: volver a Procesos
                ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                h.postDelayed({ onFinish?.invoke(done, total); onFinish = null }, 400)
                return
            }
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$p"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            // si en 7 s no encontramos el botón, pasamos a la siguiente
            h.postDelayed({ if (current == p) { instance?.performGlobalAction(GLOBAL_ACTION_BACK); next(ctx) } }, 7000)
        }
    }

    override fun onServiceConnected() { instance = this }
    override fun onKeyEvent(event: android.view.KeyEvent): Boolean = Pad.active && Pad.isPad(event) && Pad.onKey(event)
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = current ?: return
        val root = rootInActiveWindow ?: return
        when (step) {
            0 -> {
                val b = find(root, FORCE) ?: return
                if (!b.isEnabled) { step = 9; later { performGlobalAction(GLOBAL_ACTION_BACK); next(this) } ; return }   // ya estaba detenida
                if (click(b)) step = 1
            }
            1 -> {
                // el cuadro de confirmación: primero el botón principal del diálogo
                val b = root.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull() ?: find(root, CONFIRM, dialogOnly = true) ?: return
                if (click(b)) {
                    step = 2; done++
                    later { if (current == pkg) { performGlobalAction(GLOBAL_ACTION_BACK); next(this) } }
                }
            }
        }
    }

    private fun later(r: () -> Unit) = h.postDelayed(r, 450)

    private fun find(root: AccessibilityNodeInfo, texts: List<String>, dialogOnly: Boolean = false): AccessibilityNodeInfo? {
        for (t in texts) {
            val hit = root.findAccessibilityNodeInfosByText(t).firstOrNull { n ->
                val s = n.text?.toString()?.trim() ?: n.contentDescription?.toString()?.trim() ?: return@firstOrNull false
                s.equals(t, ignoreCase = true) && (!dialogOnly || n.className?.contains("Button") == true || n.isClickable)
            }
            if (hit != null) return hit
        }
        return null
    }

    private fun click(n: AccessibilityNodeInfo): Boolean {
        var x: AccessibilityNodeInfo? = n
        while (x != null && !x.isClickable) x = x.parent
        return (x ?: n).performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }
}
