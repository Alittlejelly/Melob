package com.smalljelly.melob.ui.screen.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn as ComposeLazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smalljelly.melob.R
import com.smalljelly.melob.rear.RearScreenProjection
import com.smalljelly.melob.ui.component.Icon
import com.smalljelly.melob.ui.component.IconButton
import com.smalljelly.melob.ui.component.PageCard
import com.smalljelly.melob.ui.component.PageScaffold
import com.smalljelly.melob.ui.component.TopAppBar
import com.smalljelly.melob.ui.component.TopBarBackdrop
import com.smalljelly.melob.ui.component.adjustPadding
import com.smalljelly.melob.ui.component.navigationBackIcon
import com.smalljelly.melob.ui.component.overScrollVertical
import com.smalljelly.melob.ui.component.topBarIconSize
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 设置 → 背屏播放。
 *
 * 通过 Shizuku 把 Melox 的任务投送到小米背屏（displayId=1）：
 *  - 授权状态与一键授权；
 *  - 背屏常亮开关；
 *  - 投送按钮（投送成功后任务切到背屏，界面自动变为专用背屏播放页）；
 *  - 背屏上按返回键或右上角主页按钮可收回主屏。
 */
@Composable
internal fun RearScreenSettingsScreen(
    bottomContentPadding: Dp,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val projectionState by RearScreenProjection.state.collectAsStateWithLifecycle()
    var keepScreenOn by remember { mutableStateOf(RearScreenProjection.keepScreenOn) }

    LaunchedEffect(Unit) {
        RearScreenProjection.messages.collect { resId ->
            Toast.makeText(context, resId, Toast.LENGTH_SHORT).show()
        }
    }

    val shizukuSummary = when {
        !projectionState.shizukuRunning -> stringResource(R.string.rear_screen_shizuku_not_running)
        !projectionState.permissionGranted ->
            stringResource(R.string.rear_screen_shizuku_permission_required)
        projectionState.serviceConnected -> stringResource(R.string.rear_screen_service_ready)
        else -> stringResource(R.string.rear_screen_service_connecting)
    }
    val projected = projectionState.projectedToRear
    val projectSummary = if (projectionState.busy) {
        stringResource(R.string.rear_screen_project_busy)
    } else if (projected) {
        stringResource(R.string.rear_screen_stop_summary)
    } else {
        stringResource(R.string.rear_screen_project_summary)
    }

    PageScaffold(
        modifier = modifier,
        topBar = {
            TopBarBackdrop {
                TopAppBar(
                    title = stringResource(R.string.rear_screen_title),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = navigationBackIcon(),
                                contentDescription = stringResource(R.string.back),
                                modifier = Modifier.topBarIconSize(),
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            ComposeLazyColumn(
                modifier = Modifier.fillMaxSize()
                    .scrollEndHaptic()
                    .overScrollVertical(scrollBehavior = scrollBehavior)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                state = listState,
                contentPadding = padding.adjustPadding(
                    top = { it + 12.dp },
                    bottom = { maxOf(it, bottomContentPadding) + 16.dp },
                ),
            ) {
                item(key = "shizuku") {
                    PageCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        ArrowPreference(
                            title = stringResource(R.string.rear_screen_shizuku_title),
                            summary = shizukuSummary,
                            onClick = {
                                if (!projectionState.permissionGranted) {
                                    RearScreenProjection.requestPermission()
                                }
                            },
                        )
                    }
                }
                item(key = "project") {
                    PageCard(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(top = 12.dp),
                    ) {
                        ArrowPreference(
                            title = stringResource(
                                if (projected) R.string.rear_screen_stop_title
                                else R.string.rear_screen_project_title,
                            ),
                            summary = projectSummary,
                            onClick = {
                                if (!projectionState.permissionGranted) {
                                    RearScreenProjection.requestPermission()
                                } else if (projected) {
                                    RearScreenProjection.exitRear()
                                } else {
                                    RearScreenProjection.projectToRear()
                                }
                            },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.rear_screen_keep_on_title),
                            summary = stringResource(R.string.rear_screen_keep_on_summary),
                            checked = keepScreenOn,
                            onCheckedChange = {
                                keepScreenOn = it
                                RearScreenProjection.keepScreenOn = it
                            },
                        )
                    }
                }
                item(key = "tips") {
                    top.yukonga.miuix.kmp.basic.Text(
                        text = stringResource(R.string.rear_screen_tips),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(top = 16.dp),
                    )
                }
            }
        }
    }
}
