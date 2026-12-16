package com.monitos.vida

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.EditText
import android.widget.Toast

class MainActivity : Activity() {
    lateinit var game: GameView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        game = GameView(this)
        setContentView(game)
        immersive()
        if (intent.getBooleanExtra("export", false)) game.post { game.exportAssets(java.io.File(filesDir, "assets")) }
    }

    private fun immersive() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) immersive() }
    override fun onPause() { super.onPause(); game.running = false; game.world.save(this) }
    override fun onResume() { super.onResume(); game.running = true }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!game.back()) { game.world.save(this); @Suppress("DEPRECATION") super.onBackPressed() }
    }

    fun askText(title: String, initial: String, done: (String) -> Unit) {
        val et = EditText(this).apply { setText(initial); setSelection(text.length); setSingleLine(false); maxLines = 4 }
        AlertDialog.Builder(this).setTitle(title).setView(et)
            .setPositiveButton("Aceptar") { _, _ -> done(et.text.toString()) }
            .setNegativeButton("Cancelar", null).show()
    }

    fun confirm(title: String, msg: String, yes: () -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setMessage(msg)
            .setPositiveButton("Sí") { _, _ -> yes() }.setNegativeButton("No", null).show()
    }

    fun clip(): String? = runCatching {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
    }.getOrNull()

    /** Comparte el código del monito (WhatsApp, etc.) y lo copia al portapapeles. */
    fun share(code: String, name: String) {
        runCatching { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Monito", code)) }
        Toast.makeText(this, "Código de $name copiado", Toast.LENGTH_SHORT).show()
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "¡Te paso a mi monito $name! Ábrelo en Monitos → Importar y pega este código:\n\n$code")
        }
        runCatching { startActivity(Intent.createChooser(i, "Compartir a $name")) }
    }
}
