package com.flipx.hinge

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick settings tile that pauses launcher switching. A long press opens [MainActivity], through
 *  the QS_TILE_PREFERENCES filter in the manifest. */
class PauseTile : TileService() {

    /** Runs each time the shade opens, so a change made in the app shows up too. */
    override fun onStartListening() = render()

    override fun onClick() {
        Prefs.setPaused(this, !Prefs.pause(this).active)
        // If this process has only just started, onServiceConnected sends it instead.
        ShizukuBridge.pushPause(this)
        render()
    }

    private fun render() {
        val tile = qsTile ?: return
        val paused = Prefs.pause(this).active
        tile.label = getString(R.string.app_name)
        tile.state = if (paused) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(if (paused) R.string.tile_paused else R.string.tile_on)
        }
        tile.updateTile()
    }
}
