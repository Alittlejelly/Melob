package com.smalljelly.melob.ui.rear

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smalljelly.melob.MeloxApplication
import com.smalljelly.melob.rear.RearScreenProjection
import com.smalljelly.melob.ui.theme.MeloxTheme
import com.smalljelly.melob.ui.viewmodel.MeloxViewModel
import java.lang.ref.WeakReference

/**
 * 背屏专用 Activity：由 Shizuku 壳进程通过 `am start --display 1` 启动到背屏（displayId=1）。
 *
 * 与主界面 [com.smalljelly.melob.MainActivity] 互不干扰：
 *  - 主屏任务保持不动，不再整包搬去背屏，不会出现"点了投送像应用闪退"；
 *  - 背屏 Activity 只承载 [RearNowPlayingScreen]（播放控件 + 歌词页），
 *    与主界面共享 [MeloxApplication.sharedViewModel]，两边播放状态实时同步；
 *  - Manifest 固定 `screenOrientation="landscape"`，背屏界面恒为横屏样式。
 */
class RearScreenActivity : AppCompatActivity() {

    private val viewModel: MeloxViewModel
        get() = (application as MeloxApplication).sharedViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val insetsController = WindowInsetsControllerCompat(window, window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
        active = WeakReference(this)

        val sharedViewModel = viewModel
        setContent {
            val appState = sharedViewModel.uiState.collectAsStateWithLifecycle()
            val settings by remember(appState, sharedViewModel) {
                derivedStateOf(structuralEqualityPolicy()) { appState.value.settings }
            }
            MeloxTheme(settings = settings) {
                RearNowPlayingScreen(
                    viewModel = sharedViewModel,
                    onExitRear = { finish() },
                )
            }
        }
    }

    override fun onDestroy() {
        if (active?.get() === this) active = null
        super.onDestroy()
        if (isFinishing) {
            RearScreenProjection.onRearActivityFinished()
        }
    }

    companion object {
        @Volatile
        private var active: WeakReference<RearScreenActivity>? = null

        /** 由主线程调用：如果背屏页面正在显示则结束它。 */
        fun finishIfActive(): Boolean {
            val activity = active?.get() ?: return false
            activity.finish()
            return true
        }
    }
}
