package com.smalljelly.melob.ui.rear

import android.hardware.display.DisplayManager
import android.view.Display
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * 背屏模式判定（移植自 MGAide 的 RearModeSpec）。
 *
 * 「上背屏」由 Shizuku 投送（或 MRSS 等第三方）把任务搬到 displayId=1 完成：
 * 任务迁移后 Activity 还是同一个实例，只是所在 Display 换了，因此判据优先看
 * `View.display.displayId`。任务迁移时 `LocalConfiguration` 的尺寸不保证更新，
 * 所以同时挂三条更新源：
 *  1. `LocalConfiguration` 变化（投屏/回主屏必经的配置变更）；
 *  2. `DisplayManager.DisplayListener.onDisplayChanged`（背屏亮灭）；
 *  3. 低频轮询兜底（值不变不写 state，不触发重组）。
 */
object RearModeSpec {

    /** 背屏固定是 displayId = 1（0 是主屏）。 */
    private const val REAR_DISPLAY_ID = 1

    /**
     * 尺寸兜底阈值（dp）：displayId 尚未更新到位时，用极小的窗口尺寸认背屏。
     * 实测小米 18 Pro 背屏 324×212dp，主屏竖 373×812dp、横 812×373dp，
     * 高度这一维差得最开，两个值都卡得比背屏略宽。
     */
    private const val FALLBACK_MAX_HEIGHT_DP = 300
    private const val FALLBACK_MAX_WIDTH_DP = 420

    @Composable
    fun isActive(): Boolean {
        val view = LocalView.current
        val context = LocalContext.current
        val cfg = LocalConfiguration.current

        var displayId by remember {
            mutableIntStateOf(view.display?.displayId ?: Display.DEFAULT_DISPLAY)
        }

        LaunchedEffect(cfg) {
            view.display?.displayId?.let { if (it != displayId) displayId = it }
        }

        DisposableEffect(view) {
            val dm = context.getSystemService(DisplayManager::class.java)
            val listener = object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(id: Int) = Unit
                override fun onDisplayRemoved(id: Int) = Unit
                override fun onDisplayChanged(id: Int) {
                    view.display?.displayId?.let { if (it != displayId) displayId = it }
                }
            }
            dm?.registerDisplayListener(listener, null)
            onDispose { dm?.unregisterDisplayListener(listener) }
        }

        LaunchedEffect(view) {
            while (true) {
                kotlinx.coroutines.delay(400)
                val now = view.display?.displayId ?: continue
                if (now != displayId) displayId = now
            }
        }

        val byDisplay = displayId == REAR_DISPLAY_ID
        val bySize = cfg.screenHeightDp <= FALLBACK_MAX_HEIGHT_DP &&
            cfg.screenWidthDp <= FALLBACK_MAX_WIDTH_DP
        return byDisplay || bySize
    }

    /**
     * 背屏左侧摄像头挖孔宽度（dp）。
     *
     * 实测小米 18 Pro：`DisplayCutout.boundingRect = Rect(0, 0, 296, 596)`，
     * 即屏幕左边 296px（≈105.24dp @450dpi）整条是镜头区，内容必须让开；
     * 扣掉后可用宽度约 219dp。优先读 `WindowInsets.displayCutout`，若超过窗口
     * 宽度 45% 说明是脏数据，退回按 0.325 比例（296/912）估算。
     *
     * @param windowWidthDp 当前背屏窗口的实际宽度，由 BoxWithConstraints 提供。
     */
    @Composable
    fun cameraInsetDp(windowWidthDp: Dp): Dp {
        val fromInsets = WindowInsets.displayCutout
            .asPaddingValues()
            .calculateLeftPadding(LayoutDirection.Ltr)
        val sane = fromInsets > 0.dp && fromInsets < windowWidthDp * 0.45f
        return if (sane) fromInsets else (windowWidthDp * 0.325f)
    }
}
