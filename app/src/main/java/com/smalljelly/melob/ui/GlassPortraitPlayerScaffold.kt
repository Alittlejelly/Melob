package com.smalljelly.melob.ui

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.zIndex
import com.smalljelly.melob.R
import com.smalljelly.melob.model.BottomBarStyle
import com.smalljelly.melob.ui.component.BottomSearchAction
import com.smalljelly.melob.ui.component.LocalCustomPageBackground
import com.smalljelly.melob.ui.component.playback.miniPlayerHeight
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.material.GlassShadows

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun GlassPortraitPlayerScaffold(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    navigationItems: List<NavigationItem>,
    blurEnabled: Boolean,
    effectsSupported: Boolean,
    isDark: Boolean,
    showNavigation: Boolean,
    playerNavigationOffset: () -> Float,
    miniPlayer: @Composable (MiniPlayerChrome) -> Unit,
    bottomSearchAction: BottomSearchAction?,
    showBottomSearch: Boolean,
    searchOpen: Boolean = false,
    searchExpanded: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    val surfaceColor = MiuixTheme.colorScheme.surface
    val blurActive = blurEnabled && effectsSupported
    val backdrop = if (!blurActive) null else if (LocalCustomPageBackground.current == null && surfaceColor.alpha == 1f) {
        rememberLayerBackdrop(backgroundColor = surfaceColor)
    } else {
        rememberLayerBackdrop(onDrawUnderlay = { drawRect(surfaceColor) })
    }
    val items = remember(navigationItems) {
        navigationItems.map { GlassNavigationItem(icon = it.icon, label = it.label) }
    }
    val bottomInsets = WindowInsets.navigationBarsIgnoringVisibility
        .union(WindowInsets.captionBar).union(WindowInsets.displayCutout)

    // 搜索时底栏向下滑出并淡出：避免搜索结果页上出现一排无意义的 tab，
    // 也避免指示器在切换中途乱跳。
    val navigationHiddenForSearch = searchOpen || searchExpanded
    val navigationSearchHide = remember { Animatable(0f) }
    LaunchedEffect(navigationHiddenForSearch) {
        navigationSearchHide.animateTo(
            targetValue = if (navigationHiddenForSearch) 1f else 0f,
            animationSpec = tween(
                durationMillis = if (navigationHiddenForSearch) 220 else 280,
                easing = if (navigationHiddenForSearch) {
                    androidx.compose.animation.core.FastOutLinearInEasing
                } else {
                    androidx.compose.animation.core.LinearOutSlowInEasing
                },
            ),
        )
    }
    val navigationSearchHideOffset = with(LocalDensity.current) {
        // 搜索期间只让 tab 栏滑出屏幕，mini 播放器保持原位（用户要求搜索结果页底部保留 mini）。
        (
            GlassNavigationBarDefaults.Height +
                bottomInsets.getBottom(this).toDp() +
                24.dp
            ).toPx() * navigationSearchHide.value
    }

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            // The mini player and navigation share the same horizontal gutters.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // mini 播放器必须浮在页面内容之上：详情页（含收藏形变层）铺满整屏时，
                    // Scaffold 的 bottomBar 与 content 是同级节点，靠 zIndex 保证绘制在上层。
                    .zIndex(1f)
                    .windowInsetsPadding(
                        WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal),
                    )
                    .padding(horizontal = 16.dp)
                    // 搜索期间只让 tab 栏滑出并淡出，mini 播放器保持可见：
                    // 整条底栏一起滑出会让搜索结果页底部空着，用户看不到正在播放的曲目。
                    .layout { measurable, constraints ->
                        val bottom = maxOf(24.dp.roundToPx(), bottomInsets.getBottom(this) + 8.dp.roundToPx())
                            .coerceAtMost(constraints.maxHeight)
                        val placeable = measurable.measure(constraints.offset(vertical = -bottom))
                        layout(placeable.width, placeable.height + bottom) {
                            placeable.placeRelative(0, 0)
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                miniPlayer(
                    MiniPlayerChrome(
                        style = BottomBarStyle.GLASS,
                        backdrop = null,
                        blurActive = blurActive,
                        liquidGlassActive = false,
                        isDark = isDark,
                        glassBackdrop = backdrop,
                    ),
                )
                // 用 AnimatedVisibility 包住 tab 栏：隐藏时高度真正收起，
                // mini 播放器会顺势往下挪到安全区附近，不会孤零零悬在半空。
                AnimatedVisibility(
                    visible = showNavigation && !navigationHiddenForSearch,
                    enter = slideInVertically(tween(280)) { it } +
                        expandVertically(tween(280), clip = false) +
                        fadeIn(tween(180)),
                    exit = slideOutVertically(tween(220)) { it } +
                        shrinkVertically(tween(220), clip = false) +
                        fadeOut(tween(140)),
                ) {
                GlassNavigationBar(
                    items = items,
                    selectedIndex = selectedTab,
                    onSelect = onTabSelected,
                    backdrop = backdrop,
                    // 显隐交给外层 AnimatedVisibility，这里始终绘制。
                    visible = true,
                    defaultWindowInsetsPadding = false,
                    modifier = Modifier.graphicsLayer {
                        // 搜索时 tab 栏额外向下滑出（mini 播放器不参与这次位移）。
                        translationY = playerNavigationOffset() + navigationSearchHideOffset
                    },
                    // Reserve the destination action before its page registers the callback.
                    trailingAction = if (showBottomSearch) {
                        {
                            // 搜索打开时按钮进入灰色「选中」态，给出明确的状态反馈。
                            val selected = searchOpen
                            GlassIconButton(
                                onClick = {
                                    bottomSearchAction?.let { action ->
                                        if (action.enabled.value) action.onClick.value()
                                    }
                                },
                                backdrop = backdrop,
                                size = GlassNavigationBarDefaults.Height,
                                shadow = GlassShadows.Float,
                                fill = if (selected) {
                                    MiuixTheme.colorScheme.onSurface.copy(alpha = 0.14f)
                                } else {
                                    GlassTopAppBarDefaults.buttonFill()
                                },
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                                    contentDescription = bottomSearchAction?.label?.value.orEmpty().ifEmpty { stringResource(R.string.search_hint) },
                                    modifier = Modifier.size(28.dp),
                                    tint = if (selected) {
                                        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                    } else {
                                        MiuixTheme.colorScheme.onSurface
                                    },
                                )
                            }
                        }
                    } else null,
                )
                }
            }
        },
    ) { innerPadding ->
        Box(
            Modifier.fillMaxSize()
                .then(backdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier),
        ) {
            content(innerPadding)
        }
    }
}
