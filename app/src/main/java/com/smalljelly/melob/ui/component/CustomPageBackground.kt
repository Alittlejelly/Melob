package com.smalljelly.melob.ui.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.layout.ContentScale
import com.smalljelly.melob.ui.LocalFloatingNavigationRailInset
import com.smalljelly.melob.ui.LocalOriginalNavigationRailInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.smalljelly.melob.R
import com.smalljelly.melob.ui.navigation.LocalPlayerOverlayMounted
import com.smalljelly.melob.ui.navigation.LocalWindowBackDispatcherOwner
import top.yukonga.miuix.kmp.upstream.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.upstream.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.upstream.glass.rememberGlassSearchBarAlpha
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import com.smalljelly.melob.data.repository.CustomBackgroundRepository
import com.smalljelly.melob.data.repository.LoadedCustomBackground
import com.smalljelly.melob.model.AppSettings
import com.smalljelly.melob.model.normalizeCustomBackgroundBlurPercent
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LocalAlphabetIndexBottomPadding = compositionLocalOf { 0.dp }
internal val LocalAlphabetIndexTopBarHeight = compositionLocalOf<MutableIntState?> { null }
internal val LocalPageAlphabetIndexPadding = compositionLocalOf<PaddingValues> { PaddingValues() }

internal val LocalCustomPageBackground = compositionLocalOf<ImageBitmap?> { null }
internal val LocalCustomBackgroundDimAlpha = compositionLocalOf { 0f }
internal val LocalCustomBackgroundBlurRadius = compositionLocalOf { 0f }
internal val LocalTopBarWallpaperVisible = compositionLocalOf { false }
internal val LocalRootPageWallpaperFixed = compositionLocalOf { false }
internal val LocalFixedPageBackground = compositionLocalOf<FixedPageBackground?> { null }

internal class FixedPageBackground(
    val backdrop: LayerBackdrop,
    refreshSignal: () -> Float,
) {
    var motionPosition by mutableStateOf(IntOffset.Zero)
    val refreshSignal: () -> Float = {
        refreshSignal() + motionPosition.x + motionPosition.y
    }
}

@Composable
internal fun Modifier.trackFixedWallpaperMotion(): Modifier {
    val background = LocalFixedPageBackground.current ?: return this
    return onLayoutRectChanged(throttleMillis = 0, debounceMillis = 0) {
        background.motionPosition = it.positionInRoot
    }
}

@Composable
internal fun FixedPageBackgroundHost(
    modifier: Modifier = Modifier,
    refreshSignal: () -> Float,
    opaqueContent: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val parentBackground = LocalFixedPageBackground.current
    val image = LocalCustomPageBackground.current
    val dimAlpha = LocalCustomBackgroundDimAlpha.current
    val currentRefreshSignal by rememberUpdatedState(refreshSignal)
    val fixedBackground = if (image != null) {
        val backdrop = parentBackground?.backdrop ?: rememberLayerBackdrop()
        remember(backdrop, parentBackground) {
            FixedPageBackground(backdrop) {
                currentRefreshSignal() + (parentBackground?.refreshSignal?.invoke() ?: 0f)
            }
        }
    } else null
    // Keep the pager mounted when an image is selected, removed or still decoding.
    Box(modifier) {
        if (parentBackground == null && (image != null || !opaqueContent)) {
            // Match GlassPage's Wallpaper: capture the image separately from page controls.
            val capture = fixedBackground?.let { Modifier.layerBackdrop(it.backdrop) } ?: Modifier
            PageWallpaper(image, dimAlpha, fixedWallpaper = null, modifier = Modifier.matchParentSize().then(capture))
        }
        if (image != null && parentBackground != null) {
            // Fill exposed pager edges even when an intervening navigation host is opaque.
            Box(Modifier.matchParentSize().fixedWallpaperRegion(parentBackground))
        }
        CompositionLocalProvider(LocalFixedPageBackground provides fixedBackground) {
            content()
        }
    }
}

@Composable
private fun Modifier.fixedWallpaperRegion(background: FixedPageBackground): Modifier {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var positionInRoot by remember { mutableStateOf(IntOffset.Zero) }
    return onGloballyPositioned { coordinates = it }.onLayoutRectChanged(throttleMillis = 0, debounceMillis = 0) {
        positionInRoot = it.positionInRoot
    }.drawWithCache {
        onDrawBehind {
            // Read inside this drawing layer so pager motion invalidates the sample.
            background.refreshSignal()
            @Suppress("UNUSED_VARIABLE")
            val regionPosition = positionInRoot
            val currentCoordinates = coordinates?.takeIf { it.isAttached }
            if (currentCoordinates != null) {
                clipRect {
                    with(background.backdrop) {
                        drawBackdrop(density = this@onDrawBehind, coordinates = currentCoordinates)
                    }
                }
            }
        }
    }
}

@Composable
internal fun rememberCustomPageBackground(
    settings: AppSettings,
    prepared: LoadedCustomBackground?,
    blurPercentOverride: Int? = null,
): ImageBitmap? {
    if (!settings.customBackgroundEnabled) return null
    val id = settings.customBackgroundId ?: return null
    val percent = if (isRuntimeShaderSupported()) 0 else {
        normalizeCustomBackgroundBlurPercent(blurPercentOverride ?: settings.customBackgroundBlurPercent)
    }
    val preparedImage = remember(prepared?.rendered) { prepared?.rendered?.asImageBitmap() }
    // A prepared startup image is usable immediately, without another composition cycle.
    if (prepared?.id == id && prepared.blurPercent == percent) return preparedImage
    val context = LocalContext.current.applicationContext
    val repository = remember(context) { CustomBackgroundRepository(context) }
    return produceState<ImageBitmap?>(preparedImage, prepared, percent, id) {
        if (prepared == null) {
            value = null
        } else if (prepared.id == id) {
            value = if (prepared.blurPercent == percent) {
                preparedImage
            } else {
                repository.blurImage(prepared.source, percent)?.asImageBitmap()
            }
        }
    }.value
}

internal fun customWallpaperBlurRadius(percent: Int): Float {
    val strength = normalizeCustomBackgroundBlurPercent(percent) / 100f
    // Preserve the old slider's gradual low end and stronger upper range.
    return 100f * strength * (1f + 7f * strength * strength) / 8f
}

@Composable
internal fun Modifier.customPageBackground(): Modifier {
    val background = LocalFixedPageBackground.current ?: return this
    return fixedWallpaperRegion(background)
}

@Composable
internal fun rootPageContainerColor(): Color {
    val surface = MiuixTheme.colorScheme.surface
    if (LocalCustomPageBackground.current != null) return Color.Transparent
    // The root body paints opaque surfaces inside the overlay capture.
    return if (surface.alpha == 1f) Color.Unspecified else surface
}

@Composable
private fun PageWallpaper(
    image: ImageBitmap?,
    dimAlpha: Float,
    fixedWallpaper: FixedPageBackground?,
    modifier: Modifier = Modifier,
) {
    val surfaceColor = MiuixTheme.colorScheme.surface
    Box(modifier.background(surfaceColor)
        .then(fixedWallpaper?.let { Modifier.fixedWallpaperRegion(it) } ?: Modifier)) {
        if (image != null && fixedWallpaper == null) {
            val blurRadius = LocalCustomBackgroundBlurRadius.current
            val source = if (blurRadius > 0f && isRuntimeShaderSupported()) {
                rememberLayerBackdrop(backgroundColor = surfaceColor)
            } else null
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().then(source?.let { Modifier.layerBackdrop(it) } ?: Modifier),
                contentScale = ContentScale.Crop,
            )
            if (source != null) {
                Box(
                    Modifier.matchParentSize().textureBlur(
                        backdrop = source,
                        shape = RectangleShape,
                        blurRadius = blurRadius,
                        noiseCoefficient = 0f,
                    ),
                )
            }
            if (dimAlpha > 0f) Box(Modifier.matchParentSize()
                .background(Color.Black.copy(alpha = dimAlpha.coerceIn(0f, 1f))))
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun PageScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    hasAlphabetIndex: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    val indexTopBarHeight = remember(hasAlphabetIndex) {
        if (hasAlphabetIndex) mutableIntStateOf(0) else null
    }
    val indexBottomPadding = LocalAlphabetIndexBottomPadding.current
    val floatingRailInset = LocalFloatingNavigationRailInset.current
    val originalRailInsets = LocalOriginalNavigationRailInsets.current
    val landscapeNavigation = com.smalljelly.melob.ui.LocalLandscapeNavigation.current
    val blurSettings = LocalTopBarBlurSettings.current
    val effectsActive = blurSettings.blurEnabled && isRuntimeShaderSupported()
    val topBackdrop = if (effectsActive) rememberLayerBackdrop() else null
    val scrollContent = remember { TopBarScrollContent() }
    val searchPage = remember { GlassSearchPage() }
    val searchExpanded = searchPage.isExpanded
    val searchAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current
    val image = LocalCustomPageBackground.current
    val dimAlpha = LocalCustomBackgroundDimAlpha.current
    val surfaceColor = MiuixTheme.colorScheme.surface
    val fixedWallpaper = LocalFixedPageBackground.current.takeIf { LocalRootPageWallpaperFixed.current }
    val surfaceBackdrop = if (image != null && effectsActive) rememberLayerBackdrop() else null
    val safeInsets = WindowInsets.systemBars.union(WindowInsets.captionBar).union(WindowInsets.displayCutout)
    val statusBarSpace = WindowInsets.statusBarsIgnoringVisibility.only(WindowInsetsSides.Top)
    val searchTopInsets = safeInsets.only(WindowInsetsSides.Top)
    val searchTopPadding = landscapeNavigation?.searchTopPadding ?: { 0.dp }
    val searchStartInset = WindowInsets(
        left = if (layoutDirection == LayoutDirection.Ltr) floatingRailInset else 0.dp,
        right = if (layoutDirection == LayoutDirection.Rtl) floatingRailInset else 0.dp,
    )
    val railOverlayInsets = landscapeNavigation?.overlayInsets ?: originalRailInsets
    val originalRailPadding = originalRailInsets?.asPaddingValues()
    val searchHorizontalInsets = safeInsets.only(WindowInsetsSides.Horizontal)
        .add(railOverlayInsets ?: searchStartInset)
    Box(modifier = modifier.onGloballyPositioned { scrollContent.bounds = it.boundsInRoot() }) {
        // Miuix 的 Scaffold 只按顶栏「收起后」的高度给内容留白，而大标题是盖在内容之上的。
        // 这里直接量顶栏实际总高度（取展开态最大值，滚动收起时保持不变以免抖动），
        // 作为内容顶部留白，页面就不会再和大标题重叠。
        var measuredTopBarHeight by remember { mutableStateOf(0.dp) }
        CompositionLocalProvider(LocalPageSurfaceBackdrop provides surfaceBackdrop, LocalGlassSearchPage provides searchPage, LocalTopBarScrollContent provides scrollContent) {
            Scaffold(
                modifier = Modifier.fillMaxSize()
                    .graphicsLayer { alpha = searchAlpha.value }
                    .then(if (searchExpanded || searchPage.transitionActive) Modifier.clearAndSetSemantics { } else Modifier),
                // PageWallpaper fills the body, including insets, before the top bar samples it.
                containerColor = if (surfaceColor.alpha == 1f) Color.Unspecified else surfaceColor,
                contentWindowInsets = safeInsets.union(statusBarSpace),
                topBar = {
                    CompositionLocalProvider(
                        LocalTopBarWallpaperVisible provides (image != null),
                        LocalWideTopBackdrop provides topBackdrop,
                        LocalAlphabetIndexTopBarHeight provides indexTopBarHeight,
                    ) {
                        Box(
                            (if (originalRailPadding != null) Modifier.padding(originalRailPadding) else Modifier)
                                .onSizeChanged { size ->
                                    val height = with(density) { size.height.toDp() }
                                    if (height > measuredTopBarHeight) measuredTopBarHeight = height
                                },
                        ) {
                            topBar()
                        }
                    }
                },
            ) { padding ->
                // 注意：railOverlayInsets 是一个动态 WindowInsets（内部读侧边栏动画进度），
                // 不能先 asPaddingValues() 再 remember —— 那样会缓存住首帧的 0 值，
                // 之后侧边栏展开也不会更新，表现为「内容一直压在侧边栏下面」。
                // 这里把 insets 对象本身作为 key，并在 lambda 里实时读取。
                val pagePadding = remember(padding, railOverlayInsets, floatingRailInset, layoutDirection, measuredTopBarHeight) {
                    padding.adjustPadding(
                        start = {
                            it + floatingRailInset +
                                (railOverlayInsets?.let { insets ->
                                    with(density) { insets.getLeft(this, layoutDirection).toDp() }
                                } ?: 0.dp)
                        },
                        // 取两者较大值：Scaffold 已给收起高度，不足部分用实测顶栏高度补齐。
                        top = { it.coerceAtLeast(measuredTopBarHeight) },
                    )
                }
                val indexPadding = remember(padding, density, indexTopBarHeight, indexBottomPadding) {
                    object : PaddingValues {
                        override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
                            if (layoutDirection == LayoutDirection.Rtl) padding.calculateLeftPadding(layoutDirection) else 0.dp

                        override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
                            if (layoutDirection == LayoutDirection.Ltr) padding.calculateRightPadding(layoutDirection) else 0.dp

                        override fun calculateTopPadding(): Dp =
                            indexTopBarHeight?.intValue?.takeIf { it > 0 }?.let { with(density) { it.toDp() } }
                                ?: padding.calculateTopPadding()

                        override fun calculateBottomPadding(): Dp = indexBottomPadding
                    }
                }
                Box(Modifier.fillMaxSize().then(topBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier)) {
                    // Root pages sample the stationary window image; secondary pages crop locally.
                    PageWallpaper(image, dimAlpha, fixedWallpaper,
                        Modifier.matchParentSize().then(surfaceBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier))
                    CompositionLocalProvider(LocalPageAlphabetIndexPadding provides indexPadding) {
                        content(pagePadding)
                    }
                }
            }
            searchPage.session?.let { session ->
                val searchScrollContent = remember { TopBarScrollContent() }
                val searchSafeTopPadding = searchTopInsets.asPaddingValues()
                val searchSafePadding = safeInsets.asPaddingValues()
                val searchResultPadding = remember(searchSafeTopPadding, searchSafePadding, searchTopPadding) {
                    object : PaddingValues {
                        override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = 0.dp

                        override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = 0.dp

                        // contentPadding 是随内容一起滚动的留白：这里让搜索结果初始排在
                        // 搜索栏下方，滚动时内容自然滑入栏下的渐进模糊带。
                        override fun calculateTopPadding(): Dp =
                            searchSafeTopPadding.calculateTopPadding() + searchTopPadding() +
                                GlassSearchOverlayDefaults.BarHeight +
                                GlassSearchOverlayDefaults.VerticalPadding * 2

                        override fun calculateBottomPadding(): Dp = searchSafePadding.calculateBottomPadding()
                    }
                }
                val searchWallpaperBackdrop = if (image != null && effectsActive) rememberLayerBackdrop() else null
                val searchWallpaper: (@Composable BoxScope.() -> Unit)? = if (image != null) {
                    {
                        val layer = searchWallpaperBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier
                        PageWallpaper(image, dimAlpha, fixedWallpaper, Modifier.matchParentSize().then(layer))
                    }
                } else null
                val playerOverlayMounted = LocalPlayerOverlayMounted.current
                // 全屏播放器在最上层时，搜索覆盖层的 NavigationBackHandler 必须失效，
                // 否则系统返回会先被它吃掉去关闭搜索页（播放器底下那一层），播放器反而没关。
                val inactiveBackOwner = remember {
                    object : NavigationEventDispatcherOwner {
                        override val navigationEventDispatcher =
                            NavigationEventDispatcher().also { it.isEnabled = false }
                    }
                }
                DisposableEffect(inactiveBackOwner) {
                    onDispose { inactiveBackOwner.navigationEventDispatcher.dispose() }
                }
                val backOwner = if (playerOverlayMounted) {
                    inactiveBackOwner
                } else {
                    LocalWindowBackDispatcherOwner.current ?: LocalNavigationEventDispatcherOwner.current
                }
                DisposableEffect(searchPage) {
                    onDispose {
                        searchPage.transitionActive = false
                    }
                }
                val backOwnerLocals = if (backOwner != null) {
                    arrayOf(LocalNavigationEventDispatcherOwner provides backOwner)
                } else emptyArray()
                CompositionLocalProvider(*backOwnerLocals) {
                    GlassSearchOverlay(
                        expanded = session.expanded.value,
                        scrollMaterialThreshold = 0.dp,
                        onDismissRequest = session.onDismiss.value,
                        label = session.label.value,
                        horizontalInsetsModifier = Modifier.windowInsetsPadding(searchHorizontalInsets),
                        topInsets = searchTopInsets,
                        searchTopPadding = searchTopPadding,
                        scrollOffset = { searchScrollContent.distance ?: 0f },
                        blurEnabled = effectsActive,
                        searchIcon = glassSearchIcon,
                        closeIcon = glassCloseIcon,
                        queryState = session.queryState.value,
                        pageActive = session.pageActive.value,
                        requestFocusOnExpand = session.focused.value,
                        onFocusedChange = session.onFocusedChange.value,
                        onActiveChange = { searchPage.transitionActive = it },
                        clearContentDescription = stringResource(R.string.search_clear),
                        cancelContentDescription = stringResource(R.string.search_cancel),
                        background = searchWallpaper,
                    ) { draft ->
                        val exiting = if (searchExpanded) Modifier else Modifier.clearAndSetSemantics { }
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                    }
                                }
                            }
                        Box(
                            Modifier.fillMaxSize().then(exiting)
                                .windowInsetsPadding(searchHorizontalInsets)
                                .onGloballyPositioned { searchScrollContent.bounds = it.boundsInRoot() },
                        ) {
                            CompositionLocalProvider(
                                LocalPageSurfaceBackdrop provides searchWallpaperBackdrop,
                                LocalTopBarScrollContent provides searchScrollContent,
                                LocalGlassSearchPage provides null,
                                LocalGlassSearchQuery provides draft,
                            ) {
                                content(searchResultPadding)
                            }
                        }
                    }
                }
            }
        }
    }
}
