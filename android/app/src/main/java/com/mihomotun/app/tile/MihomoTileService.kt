package com.mihomotun.app.tile

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.mihomotun.app.data.RootBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Android Quick Settings Tile for one-tap Mihomo TUN start/stop from the notification shade.
 */
class MihomoTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        val tile = qsTile ?: return
        tile.label = "Mihomo TUN"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = "切换中…"
        }
        tile.updateTile()

        scope.launch {
            runCatching { RootBridge.toggle() }
            syncTileState()
        }
    }

    private fun syncTileState() {
        scope.launch {
            val env = runCatching { RootBridge.checkEnvironment() }.getOrNull()
            if (env == null || !env.hasRoot || !env.moduleInstalled) {
                applyTile(
                    state = Tile.STATE_UNAVAILABLE,
                    subtitle = if (env?.hasRoot == false) "无 Root 权限" else "未安装模块"
                )
                return@launch
            }
            val info = runCatching { RootBridge.getInfo() }.getOrNull()
            val running = info?.running == true
            val paused = info?.paused == true
            val nextState = if (running && !paused) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            val sub = when {
                running && paused -> "已暂停"
                running -> "${info.mode.label} · 运行中"
                else -> "已停止"
            }
            applyTile(nextState, sub)
        }
    }

    private fun applyTile(state: Int, subtitle: String) {
        val tile = qsTile ?: return
        tile.state = state
        tile.label = "Mihomo TUN"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
