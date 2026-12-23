package com.smalljelly.melob.ui.rear

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smalljelly.melob.R
import com.smalljelly.melob.data.bili.BiliArtworkUrls
import com.smalljelly.melob.model.AppSettings
import com.smalljelly.melob.model.CoverShape
import com.smalljelly.melob.model.LyricAnimationMode
import com.smalljelly.melob.model.LyricsUiState
import com.smalljelly.melob.model.PlaybackBackgroundStyle
import com.smalljelly.melob.model.PlaybackQueueItem
import com.smalljelly.melob.model.PlaybackUiState
import com.smalljelly.melob.ui.component.Icon
import com.smalljelly.melob.ui.component.playback.BlurredArtworkBackground
import com.smalljelly.melob.ui.component.playback.DynamicFlowBackground
import com.smalljelly.melob.ui.component.playback.PLAYER_FULL_ARTWORK_CORNER_RADIUS
import com.smalljelly.melob.ui.component.playback.PLAYER_FULL_ARTWORK_REQUEST_SIZE
import com.smalljelly.melob.ui.component.playback.PlayerTrackSkipButton
import com.smalljelly.melob.ui.component.playback.rememberDynamicFlowBackgroundState
import com.smalljelly.melob.ui.component.playback.rememberPlaybackArtworkResource
import com.smalljelly.melob.ui.screen.playback.AnimatedPlayPauseButton
import com.smalljelly.melob.ui.screen.playback.PlayerArtwork
import com.smalljelly.melob.ui.screen.playback.SyncedLyrics
import com.smalljelly.melob.ui.screen.playback.compactLyricsDocument
import com.smalljelly.melob.ui.screen.playback.rememberArtworkBlend
import com.smalljelly.melob.ui.screen.playback.rememberPlayerLyricLayout
import com.smalljelly.melob.ui.viewmodel.MeloxViewModel
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector

/**
 * 背屏「正在播放」界面（移植自 MGAide 的 RearNowPlayingScreen，按 Melox 的播放状态与组件改写）。
 *
 * 尺寸来源（小米 18 Pro 实测）：背屏 912×596 px @450dpi = 324.27×211.91dp，
 * 左侧 296px（105.24dp）是摄像头挖孔，扣掉后可用宽度约 219dp、高度 212dp。
 *
 * 交互：
 *  - 左右横滑切换页面：0 = 控件页（初始页），左滑进入 1 = 歌词页；
 *  - 控件页：封面 + 歌名 + 歌手 + 上一首 / 播放暂停 / 下一首；
 *  - 右上角：返回主屏按钮 + 时间胶囊；
 *  - 系统返回键（BackHandler）也会把任务收回主屏。
 */
private val CONTENT_LEADING_PAD = 2.dp
private val CONTENT_TRAILING_PAD = 26.dp
private val COVER_SIZE = 64.dp
private val CONTENT_TOP_PAD = 18.dp

/** 背屏歌词字号（sp / 24sp 基准）：与背屏主页歌名相同大小的 17sp。 */
private const val REAR_LYRIC_FONT_SCALE = 17f / 24f

private const val REAR_PAGE_CONTROLS = 0
private const val REAR_PAGE_LYRICS = 1

private val NoRearLyricPreview: () -> Long? = { null }

private val RearFallbackColors = listOf(
    Color(0xFF8C4A6B),
    Color(0xFF6B54A0),
    Color(0xFF4E7CA6),
    Color(0xFFA6714E),
)

@Composable
fun RearNowPlayingScreen(
    viewModel: MeloxViewModel,
    onExitRear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onExitRear)

    val playback by viewModel.compactPlaybackState.collectAsStateWithLifecycle()
    val lyrics by viewModel.lyricsState.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = uiState.settings
    val song = playback.currentItem
    val isPlaying = playback.isPlaying
    // 与播放界面同口径：缓冲 / 切歌空窗算"在播"，封面呼吸不被加载中途打断。
    val coverExpanded = playback.playWhenReady || playback.isPlaying

    // ── 封面与背景资源（与播放界面同一套缓存链路）──
    val biliArtworkRevision = if (song?.contentUri?.startsWith("bili_") == true) {
        BiliArtworkUrls.registrationRevision
    } else 0
    val artworkResource = rememberPlaybackArtworkResource(
        contentUri = song?.contentUri.orEmpty(),
        dateModifiedEpochSeconds = song?.dateModifiedEpochSeconds ?: 0L,
        fileSizeBytes = song?.fileSizeBytes ?: 0L,
        requestSize = PLAYER_FULL_ARTWORK_REQUEST_SIZE,
        prioritizeBlurredBackground =
            settings.playbackBackgroundStyle == PlaybackBackgroundStyle.BLURRED_ARTWORK,
        classifyArtwork = false,
        retryKey = biliArtworkRevision,
    )
    val coverBlend = rememberArtworkBlend(
        targetBitmap = artworkResource.artwork,
        animate = true,
        contentKey = song?.mediaId,
        transitionDirection = playback.trackChangeDirection,
        flipAnimationEnabled = settings.artworkFlipAnimation,
        targetReady = artworkResource.isArtworkReady,
    )
    val dynamicFlowState = rememberDynamicFlowBackgroundState()

    val pagerState = rememberPagerState(
        initialPage = REAR_PAGE_CONTROLS,
        pageCount = { 2 },
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val cameraInset = RearModeSpec.cameraInsetDp(maxWidth)

        RearBackdropLayer(
            settings = settings,
            resource = artworkResource,
            dynamicFlowState = dynamicFlowState,
            playing = isPlaying,
            modifier = Modifier.fillMaxSize(),
        )
        // 压一层薄暗：背屏只有 212dp 高，亮色背景会顶掉白字的对比度。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x33000000)),
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 0,
        ) { page ->
            when (page) {
                REAR_PAGE_CONTROLS -> RearControlsPage(
                    song = song,
                    isPlaying = isPlaying,
                    playWhenReady = playback.playWhenReady,
                    coverExpanded = coverExpanded,
                    coverBlend = coverBlend,
                    squareArtwork = true,
                    circularArtwork = settings.coverShape == CoverShape.CIRCLE,
                    cameraInset = cameraInset,
                    onPlayPause = viewModel::togglePlayPause,
                    onPrevious = viewModel::previous,
                    onNext = viewModel::next,
                )

                else -> RearLyricsPage(
                    viewModel = viewModel,
                    playback = playback,
                    lyrics = lyrics,
                    settings = settings,
                    cameraInset = cameraInset,
                )
            }
        }

        // 右上角：返回主屏按钮 + 时间胶囊（只挂在控件页，歌词页顶部留给歌词内容）。
        val timeAlpha by animateFloatAsState(
            targetValue = if (pagerState.currentPage == REAR_PAGE_CONTROLS) 1f else 0f,
            animationSpec = tween(180),
            label = "rearTimeCapsuleAlpha",
        )
        if (timeAlpha > 0.01f) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .graphicsLayer { alpha = timeAlpha }
                    .padding(top = 20.dp, end = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(0x40000000))
                        .clickable(onClick = onExitRear),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.HomeScreen.toImageVector(),
                        contentDescription = stringResource(R.string.rear_screen_exit),
                        modifier = Modifier.size(15.dp),
                        tint = Color(0xF0FFFFFF),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .height(26.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x40000000))
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = rememberCurrentTime(),
                        color = Color(0xF0FFFFFF),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

/**
 * 控件页（pager 第 0 页）：封面 + 歌名 + 歌手 + 三个按钮。
 * 摄像头避让只作用在这一页；歌词页整宽但同样避让摄像头。
 */
@Composable
private fun RearControlsPage(
    song: PlaybackQueueItem?,
    isPlaying: Boolean,
    playWhenReady: Boolean,
    coverExpanded: Boolean,
    coverBlend: com.smalljelly.melob.ui.screen.playback.ArtworkBlend,
    squareArtwork: Boolean,
    circularArtwork: Boolean,
    cameraInset: Dp,
    onPlayPause: () -> Unit,
    onPrevious: () -> Boolean,
    onNext: () -> Boolean,
) {
    // 封面"呼吸"：播放 0dp / 暂停 6dp，与播放界面同款 spring；缩放会连圆角一起缩变形，
    // 所以用内边距收缩内容盒。
    val artworkPadding by animateDpAsState(
        targetValue = if (coverExpanded) 0.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 200f),
        label = "rearArtworkPadding",
    )
    val hasSong = song != null
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = cameraInset + CONTENT_LEADING_PAD, end = CONTENT_TRAILING_PAD),
        horizontalAlignment = Alignment.Start,
    ) {
        Spacer(Modifier.height(CONTENT_TOP_PAD))

        Box(
            modifier = Modifier.size(COVER_SIZE + 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            PlayerArtwork(
                size = COVER_SIZE,
                artworkPadding = artworkPadding,
                artworkBlend = coverBlend,
                cornerRadius = PLAYER_FULL_ARTWORK_CORNER_RADIUS,
                sharedArtworkVisible = true,
                onArtworkBoundsChanged = {},
                squareArtwork = squareArtwork,
                circularArtwork = circularArtwork,
                showArtwork = hasSong,
            )
        }

        Spacer(Modifier.height(12.dp))

        Text(
            text = song?.title?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.rear_now_playing_empty),
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(1.dp))

        Text(
            text = song?.artist?.takeIf { it.isNotBlank() } ?: "—",
            color = Color(0x8CFFFFFF),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.weight(1f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayerTrackSkipButton(
                direction = -1,
                tint = Color.White,
                iconSize = 24.dp,
                touchSize = 32.dp,
                onClick = { if (hasSong) onPrevious() else false },
                enabled = hasSong,
            )
            AnimatedPlayPauseButton(
                playWhenReady = playWhenReady || isPlaying,
                tint = Color.White,
                onClick = onPlayPause,
                enabled = hasSong,
                touchSize = 32.dp,
                iconSize = 30.dp,
            )
            PlayerTrackSkipButton(
                direction = 1,
                tint = Color.White,
                iconSize = 24.dp,
                touchSize = 32.dp,
                onClick = { if (hasSong) onNext() else false },
                enabled = hasSong,
            )
        }

        Spacer(Modifier.height(CONTENT_TOP_PAD))
    }
}

/** 歌词页（pager 第 1 页）：复用 Melox 的 SyncedLyrics，固定 17sp 字号、关闭上下渐隐。 */
@Composable
private fun RearLyricsPage(
    viewModel: MeloxViewModel,
    playback: PlaybackUiState,
    lyrics: LyricsUiState,
    settings: AppSettings,
    cameraInset: Dp,
) {
    val playbackState = viewModel.playbackState.collectAsStateWithLifecycle()
    val positionState = remember(playbackState) {
        derivedStateOf(structuralEqualityPolicy()) { playbackState.value.positionMs }
    }
    val playbackPosition = remember(positionState) { { positionState.value } }
    val playbackSampleTime = remember(playbackState) {
        { playbackState.value.positionUpdateElapsedRealtimeMs }
    }
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = cameraInset + CONTENT_LEADING_PAD, end = CONTENT_TRAILING_PAD),
    ) {
        val lyricsContentWidth = maxWidth
        val lyricViewportWidthPx = with(density) { maxWidth.roundToPx() }
        val mediaId = playback.currentItem?.mediaId
        val preparedLyrics = rememberPlayerLyricLayout(
            compactLyricsDocument(lyrics, mediaId),
            REAR_LYRIC_FONT_SCALE,
            settings.lyricFontWeight,
            lyricsContentWidth,
            { lyricViewportWidthPx },
            playbackPosition,
            Color.White,
            settings.lyricAnimationMode,
            settings.lyricAdvanceEnabled,
            settings.showLyricsRomanization,
            warm = true,
        )
        RearLyricsPane(preparedLyrics, Modifier.fillMaxSize()) {
            SyncedLyrics(
                lyrics = lyrics,
                positionMs = playbackPosition,
                positionUpdateElapsedRealtimeMs = playbackSampleTime,
                playbackIteration = playback.playbackIteration,
                playbackSpeed = playback.playbackSpeed,
                previewPositionMs = NoRearLyricPreview,
                isPlaying = playback.isPlaying,
                active = true,
                onSeek = viewModel::seekTo,
                contentWidth = lyricsContentWidth,
                controlColor = Color.White.copy(alpha = 0.6f),
                emphasisControlColor = Color.White,
                lyricFontScale = REAR_LYRIC_FONT_SCALE,
                lyricFontWeight = settings.lyricFontWeight,
                lyricAnimationMode = settings.lyricAnimationMode,
                lyricBlurEnabled = settings.lyricBlurEnabled,
                lyricAdvanceEnabled = settings.lyricAdvanceEnabled,
                centerLyrics = settings.centerLyrics,
                lyricCenterOffsetY = 0.dp,
                showLyricsTranslation = settings.showLyricsTranslation,
                showLyricsRomanization = settings.showLyricsRomanization,
                lyricsTranslationLanguage = settings.lyricsTranslationLanguage,
                showBottomFade = false,
                applyEdgeFade = false,
                resumeFollowRequestKey = 0,
                seekRequestKey = 0,
                seekPositionMs = 0L,
                currentMediaId = mediaId,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun RearLyricsPane(
    layout: ProvidedValue<*>,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    CompositionLocalProvider(layout) { Box(modifier, content = content) }
}

/** 背景层：跟随播放页的两档背景材质（模糊封面 / 动态流光），恒为深色底。 */
@Composable
private fun RearBackdropLayer(
    settings: AppSettings,
    resource: com.smalljelly.melob.ui.component.playback.PlaybackArtworkResource,
    dynamicFlowState: com.smalljelly.melob.ui.component.playback.DynamicFlowBackgroundState,
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    when (settings.playbackBackgroundStyle) {
        PlaybackBackgroundStyle.DYNAMIC_FLOW -> DynamicFlowBackground(
            state = dynamicFlowState,
            artwork = resource.flowArtwork,
            artworkLoading = resource.isLoading,
            backgroundColor = resource.backgroundColor(dark = true),
            animate = playing,
            dark = true,
            modifier = modifier,
        )

        else -> BlurredArtworkBackground(
            resource = resource,
            animate = playing,
            modifier = modifier,
        )
    }
}

/** 当前时间 `HH:mm`，每分钟整点刷新。 */
@Composable
private fun rememberCurrentTime(): String {
    val time by produceState(initialValue = currentHhMm()) {
        while (true) {
            value = currentHhMm()
            val now = System.currentTimeMillis()
            delay(60_000L - now % 60_000L)
        }
    }
    return time
}

private fun currentHhMm(): String {
    val cal = java.util.Calendar.getInstance()
    return String.format(
        java.util.Locale.US,
        "%02d:%02d",
        cal.get(java.util.Calendar.HOUR_OF_DAY),
        cal.get(java.util.Calendar.MINUTE),
    )
}
