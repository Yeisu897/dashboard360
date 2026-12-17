package com.procesos.monitor

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

/** Botón en los ajustes rápidos: cierra lo que está en segundo plano y dice cuánta RAM liberó. */
class CleanTile : TileService() {
    override fun onStartListening() {
        qsTile?.let { t ->
            val m = Sys.mem(this)
            t.state = Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= 29) t.subtitle = "Libre: ${mb(m.availMem / 1024)}"
            t.updateTile()
        }
    }

    override fun onClick() {
        qsTile?.let { it.state = Tile.STATE_ACTIVE; it.updateTile() }
        Thread {
            val freed = Sys.cleanAll(this)
            val free = Sys.mem(this).availMem / 1024
            android.os.Handler(mainLooper).post {
                Toast.makeText(this, "Liberados $freed MB · libre ${mb(free)}", Toast.LENGTH_SHORT).show()
                qsTile?.let { t -> t.state = Tile.STATE_INACTIVE; if (Build.VERSION.SDK_INT >= 29) t.subtitle = "Libre: ${mb(free)}"; t.updateTile() }
            }
        }.start()
    }
}
