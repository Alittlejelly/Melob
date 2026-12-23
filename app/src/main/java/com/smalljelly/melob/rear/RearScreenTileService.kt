package com.smalljelly.melob.rear

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.smalljelly.melob.MainActivity
import com.smalljelly.melob.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 控制中心磁贴：一键投送到小米背屏 / 收回背屏。
 *
 * 已授予 Shizuku 权限时直接在磁贴上切换投送状态；未授权或 Shizuku 未运行时
 * 打开 Melox 引导用户到「设置 → 背屏播放」授权。
 */
class RearScreenTileService : TileService() {
    private var listeningScope: CoroutineScope? = null
    private var listeningJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        RearScreenProjection.initialize(applicationContext)
        updateTile()
        listeningJob?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        listeningScope = scope
        listeningJob = scope.launch {
            RearScreenProjection.state.collect { updateTile() }
        }
    }

    override fun onStopListening() {
        listeningJob?.cancel()
        listeningJob = null
        listeningScope?.cancel()
        listeningScope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        // QS 磁贴切到后台后无法直接弹 Activity 或启动部分前台服务，放到解锁回调里执行。
        unlockAndRun {
            val current = RearScreenProjection.state.value
            if (!current.permissionGranted) {
                Toast.makeText(
                    applicationContext,
                    R.string.rear_screen_tile_need_permission,
                    Toast.LENGTH_SHORT,
                ).show()
                openAppFromTile()
                return@unlockAndRun
            }
            if (current.busy) return@unlockAndRun
            if (current.projectedToRear) {
                RearScreenProjection.exitRear()
            } else {
                RearScreenProjection.projectToRear()
            }
            updateTile()
        }
    }

    private fun openAppFromTile() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    @Suppress("DEPRECATION")
    private fun updateTile() {
        val tile: Tile = qsTile ?: return
        val state = RearScreenProjection.state.value
        tile.icon = Icon.createWithResource(applicationContext, R.drawable.ic_qs_rear_screen)
        tile.label = getString(R.string.rear_screen_tile_label)
        tile.state = when {
            state.busy -> Tile.STATE_UNAVAILABLE
            state.projectedToRear -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(
                when {
                    state.busy -> R.string.rear_screen_tile_subtitle_busy
                    !state.shizukuRunning || !state.permissionGranted ->
                        R.string.rear_screen_tile_subtitle_need_permission
                    state.projectedToRear -> R.string.rear_screen_tile_subtitle_on
                    else -> R.string.rear_screen_tile_subtitle_off
                },
            )
        }
        tile.updateTile()
    }
}
