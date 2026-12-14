// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.annotation.TargetApi
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

/**
 * Quick Settings tile: pull the shade down, tap, and junk plus RAM are cleaned without opening the app.
 * Only the system can bind this service (BIND_QUICK_SETTINGS_TILE). API 24+.
 */
@TargetApi(Build.VERSION_CODES.N)
class CleanTileService : TileService() {
    @Volatile
    private var running = false

    override fun onStartListening() {
        paint(running)
    }

    override fun onClick() {
        if (running) return
        running = true
        paint(true)
        val app = applicationContext
        Thread {
            val msg = try {
                val prefs = Prefs(app)
                val r = Engine.quick(app)
                val ram = Ram.boost(app, prefs.keep)
                prefs.saveLast(r.freed)
                app.getString(R.string.tile_done, Fmt.size(r.freed), Fmt.size(ram))
            } catch (_: Throwable) {
                app.getString(R.string.tile_fail)
            }
            Handler(Looper.getMainLooper()).post {
                running = false
                paint(false)
                Toast.makeText(app, msg, Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun paint(busy: Boolean) {
        val t = qsTile ?: return
        t.state = if (busy) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = getString(if (busy) R.string.tile_busy else R.string.tile_label)
        t.updateTile()
    }
}
