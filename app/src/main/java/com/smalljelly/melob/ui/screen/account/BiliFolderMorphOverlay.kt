package com.smalljelly.melob.ui.screen.account

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import android.content.Context
import android.content.ContextWrapper
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.haooz.nexioui.motion.morphClip
import com.haooz.nexioui.motion.rememberMorphTransition
import com.haooz.nexioui.navigationback.LocalNexioPredictiveBackEnabled
import com.haooz.nexioui.window.ScreenCornerRadiiPx
import com.smalljelly.melob.data.bili.BiliFolder
import com.smalljelly.melob.data.bili.BiliTrack
import com.smalljelly.melob.ui.PlayerPage
import com.smalljelly.melob.ui.component.IconButton
import com.smalljelly.melob.ui.component.navigationBackIcon
import com.smalljelly.melob.ui.component.topBarIconSize
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.getRoundedCorner

/**
 * 收藏夹 / 收藏合集卡片的「一镜到底」展开层。
 *
 * 点击卡片时记下卡片在窗口里的矩形，本层直接从这块矩形长满全屏
 * （NexioUI 的 MorphTransition：缩放 + 位移 + 圆角收敛 + 背景压暗），返回时缩回卡片位置。
 *
 * 内容就是正常二级页（[PlayerPage] + [BiliFolderScreen]），所以展开后的大标题、小标题、
 * 顶栏渐进模糊、滚动收起都和从路由进入时完全一致。
 */
@Composable
internal fun BiliFolderMorphOverlay(
    folder: BiliFolder?,
    cardBounds: Rect?,
    cardSnapshot: ImageBitmap?,
    tracks: List<BiliTrack>,
    hasMore: Boolean,
    busy: Boolean,
    title: String,
    outerPadding: PaddingValues,
    predictiveBackEnabled: Boolean,
    /**
     * 内嵌模式：只当作一张已经展开好的静态页面用（不播形变、不拦返回、不画压暗）。
     * 进 UP 主主页时靠它把二级页原样留在下层，返回时不用重新播一遍展开动画。
     */
    embedded: Boolean = false,
    modifier: Modifier = Modifier,
    onLoadMore: () -> Unit,
    onPlay: (List<BiliTrack>, Int) -> Unit,
    onUploaderClick: (Long) -> Unit,
    /** 退场动画刚开始时立即回调，用来让 tab 栏与卡片缩回同步出现。 */
    onCloseStart: () -> Unit = {},
    onClose: () -> Unit,
) {
    // 几何没到手之前不组合，避免首帧拿到 0 尺寸导致展开动画被跳过。
    if (folder == null || cardBounds == null) return
    val windowSize = LocalWindowInfo.current.containerSize
    if (windowSize.width <= 0 || windowSize.height <= 0) return

    // 预测性返回：必须把 Activity 自己的 NavigationEventDispatcherOwner 交给 NexioUI，
    // 它的 rememberNavigationEventState 才能真正注册到系统 OnBackInvoked 回调上。
    // 用子分发器（或新建的独立分发器）都收不到系统的 progress 事件，手势就完全不跟手。
    val activityBackOwner = rememberActivityBackOwner()
    val ownerLocals = if (activityBackOwner != null) {
        arrayOf(LocalNavigationEventDispatcherOwner provides activityBackOwner)
    } else {
        emptyArray()
    }
    CompositionLocalProvider(
        *ownerLocals,
        LocalNexioPredictiveBackEnabled provides predictiveBackEnabled,
    ) {
        BiliFolderMorphContent(
            folder = folder,
            cardBounds = cardBounds,
            cardSnapshot = cardSnapshot,
            tracks = tracks,
            hasMore = hasMore,
            busy = busy,
            title = title,
            outerPadding = outerPadding,
            predictiveBackEnabled = predictiveBackEnabled,
            embedded = embedded,
            modifier = modifier,
            onLoadMore = onLoadMore,
            onPlay = onPlay,
            onUploaderClick = onUploaderClick,
            onCloseStart = onCloseStart,
            onClose = onClose,
        )
    }
}

@Composable
private fun BiliFolderMorphContent(
    folder: BiliFolder,
    cardBounds: Rect,
    cardSnapshot: ImageBitmap?,
    tracks: List<BiliTrack>,
    hasMore: Boolean,
    busy: Boolean,
    title: String,
    outerPadding: PaddingValues,
    predictiveBackEnabled: Boolean,
    embedded: Boolean,
    modifier: Modifier,
    onLoadMore: () -> Unit,
    onPlay: (List<BiliTrack>, Int) -> Unit,
    onUploaderClick: (Long) -> Unit,
    onCloseStart: () -> Unit,
    onClose: () -> Unit,
) {
    val windowSize = LocalWindowInfo.current.containerSize

    // 卡片矩形是窗口坐标，本层一般就贴在窗口原点；量一次位置做保险的换算。
    var origin by remember { mutableStateOf(Offset.Zero) }
    val local = cardBounds.translate(-origin.x, -origin.y)

    val density = LocalDensity.current
    // 全屏页面用设备物理圆角，动画过程中圆角才和手机对得上。
    val deviceCornerRadiusDp = getRoundedCorner()
    val screenCorner = remember(density, deviceCornerRadiusDp) {
        ScreenCornerRadiiPx.uniform(with(density) { deviceCornerRadiusDp.toPx() })
    }
    val scrollBehavior = MiuixScrollBehavior()

    val morph = rememberMorphTransition(
        cardLeft = local.left,
        cardTop = local.top,
        cardWidth = local.width,
        cardHeight = local.height,
        screenWidth = windowSize.width.toFloat(),
        screenHeight = windowSize.height.toFloat(),
        screenCornerRadius = screenCorner,
        startCornerRadiusDp = MORPH_CARD_CORNER_DP,
        embedded = embedded,
        // 退场动画起手即回调：tab 栏在同一个位置开始滑入，
        // 不用等收起动画（含 520ms 背景收尾）播完才出现。
        onBackStart = onCloseStart,
        onBack = onClose,
        predictiveBackEnabled = { predictiveBackEnabled },
    )

    // 注意：navigationevent 的处理器按 LIFO 调用，最后注册的先收到。
    // NexioUI 在 rememberMorphTransition 里已经注册了 NavigationBackHandler（手势 + 返回键都管），
    // 这里再叠一个 BackHandler 会排在它后面、抢先吃掉返回，手势进度就永远进不来 ——
    // 表现就是「预测性返回开了，但退场还是普通动画、手指不跟手」。
    // 因此只在关闭预测性返回时注册这个兜底。
    // embedded（进 UP 主主页期间）绝不能注册这个兜底：那时返回键属于上层路由，
    // 这里再吃一次返回会把二级页一起关掉，表现就是「返回直接回到收藏首页」。
    BackHandler(
        enabled = !embedded && !predictiveBackEnabled && !morph.animating.value,
    ) { morph.close() }

    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.boundsInWindow().topLeft }
            // 注意：这里曾经在 Final 遍把「所有未消费的触摸」都 consume 掉，用来防点穿。
            // 但那会把页面内部的点击一起吞掉 —— clickable 在 Main 遍记录按下、Final 遍之后
            // 才判定抬起，被这里 consume 后整页（收藏/合集列表）都点不动。
            // 页面内容本身是不透明全屏的，不需要这层兜底，直接去掉。
            // 状态只在绘制期读取（drawBehind / graphicsLayer 都是延迟的），
            // 不要在组合期读 morph.state，否则每帧重组整页，滑动就会卡手。
            .drawBehind { drawRect(Color.Black.copy(alpha = morph.state.value.bgAlpha)) },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = morph.state.value
                    scaleX = s.scale
                    scaleY = s.scale
                    translationX = s.translationX
                    translationY = s.translationY
                    transformOrigin = TransformOrigin(s.anchorX, 0.5f)
                }
                .morphClip(morph)
                .background(MiuixTheme.colorScheme.surface),
        ) {
            // 页面内容：展开时淡入，收起时先淡出，让位给下面的卡片快照。
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = morph.state.value.contentAlpha
                },
            ) {
                CompositionLocalProvider(LocalNexioPredictiveBackEnabled provides predictiveBackEnabled) {
                    PlayerPage(
                        title = title,
                        outerPadding = outerPadding,
                        scrollBehavior = scrollBehavior,
                        useSmallTopAppBar = false,
                        isRootPage = false,
                        navigationIcon = {
                            // 顶栏按钮：PlayerPage 的 TopAppBar 会把这里包进 TopBarButtonHaptics，
                            // 于是 com.smalljelly.melob.ui.component.IconButton 自动走 Miuix GlassIconButton。
                            IconButton(onClick = { morph.close() }) {
                                Icon(
                                    imageVector = navigationBackIcon(),
                                    contentDescription = "返回",
                                    modifier = Modifier.topBarIconSize(),
                                )
                            }
                        },
                    ) { contentPadding, behavior ->
                        BiliFolderScreen(
                            folder = folder,
                            tracks = tracks,
                            hasMore = hasMore,
                            busy = busy,
                            bottomPadding = outerPadding,
                            onBack = { morph.close() },
                            onLoadMore = onLoadMore,
                            onPlay = onPlay,
                            onUploaderClick = onUploaderClick,
                            showBackButton = false,
                            contentPadding = contentPadding,
                            scrollBehavior = behavior,
                        )
                    }
                }
            }
            // 卡片快照：收起末段（snapshotAlpha 抬升）画在内容之上，
            // 于是最后收成的那个小方块就是卡片本身，而不是一片空白。
            // 用 fillMaxWidth + FillWidth：进度 0 时它的高度恰好等于卡片高度。
            if (cardSnapshot != null) {
                Image(
                    bitmap = cardSnapshot,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .graphicsLayer { alpha = morph.state.value.snapshotAlpha },
                    contentScale = ContentScale.FillWidth,
                )
            }
        }
    }
}

/** 收藏夹卡片展开时的圆角，和列表里卡片一致才不会跳。 */
private val MORPH_CARD_CORNER_DP = 16f

/**
 * 拿真正连着系统返回手势的分发器：Activity 本身就是 `NavigationEventDispatcherOwner`
 * （androidx.activity 1.11+）。CompositionLocal 在本层往往是 null，直接用它新建的
 * dispatcher 不接系统回调，手势进度就永远进不来 —— 这正是「预测性返回没反应」的原因。
 */
@Composable
private fun rememberActivityBackOwner(): NavigationEventDispatcherOwner? {
    val context = LocalContext.current
    val localOwner = LocalNavigationEventDispatcherOwner.current
    return remember(context, localOwner) {
        // Activity 本身就是连着系统的分发器持有者；实在找不到才退回 Local。
        context.findActivityDispatcherOwner() ?: localOwner
    }
}

private tailrec fun Context.findActivityDispatcherOwner(): NavigationEventDispatcherOwner? = when (this) {
    is NavigationEventDispatcherOwner -> this
    is ContextWrapper -> baseContext.findActivityDispatcherOwner()
    else -> null
}
