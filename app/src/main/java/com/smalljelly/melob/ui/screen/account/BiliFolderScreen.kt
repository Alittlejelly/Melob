package com.smalljelly.melob.ui.screen.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.smalljelly.melob.data.bili.BiliFolder
import com.smalljelly.melob.data.bili.BiliTrack
import com.smalljelly.melob.data.library.searchTokens
import com.smalljelly.melob.ui.component.AudioItemCardCornerRadius
import com.smalljelly.melob.ui.component.AudioItemCardHorizontalGap
import com.smalljelly.melob.ui.component.AudioItemCardVerticalGap
import com.smalljelly.melob.ui.component.LazyColumn
import com.smalljelly.melob.ui.component.audioItemCardColor
import com.smalljelly.melob.ui.component.bili.BiliCoverImage
import com.smalljelly.melob.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
internal fun BiliFolderScreen(
    folder: BiliFolder?,
    tracks: List<BiliTrack>,
    hasMore: Boolean,
    busy: Boolean,
    bottomPadding: PaddingValues,
    onBack: () -> Unit,
    onLoadMore: () -> Unit,
    onPlay: (List<BiliTrack>, Int) -> Unit,
    onUploaderClick: (Long) -> Unit = {},
    showBackButton: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(),
    scrollBehavior: top.yukonga.miuix.kmp.basic.ScrollBehavior? = null,
) {
    Column(
        Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                // 必须接上顶栏滚动行为：大标题收起与顶栏渐进模糊都由它驱动。
                .then(
                    if (scrollBehavior != null) {
                        Modifier
                            .scrollEndHaptic()
                            .overScrollVertical(scrollBehavior = scrollBehavior)
                            .nestedScroll(scrollBehavior.nestedScrollConnection)
                    } else Modifier,
                ),
            contentPadding = PaddingValues(
                // 曲目行自己带 AudioItemCardHorizontalGap，这里只补到常规 16dp 的视觉边距。
                start = 8.dp,
                end = 8.dp,
                // 顶部留白由外层给（含大标题区域），这里只加一点呼吸空间。
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = bottomPadding.calculateBottomPadding() + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            overscrollEffect = null,
        ) {
            // 独立路由进入时才需要返回按钮；音乐库内就地展开由系统返回处理，
            // 标题由顶栏大标题负责，这里不再重复渲染第二行标题。
            if (showBackButton) {
                item(key = "back") {
                    Button(
                        onClick = onBack,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    ) { Text("返回") }
                }
            }
            itemsIndexed(tracks, key = { _, track -> track.mediaId }) { index, track ->
                BiliTrackRow(
                    track = track,
                    onUploaderClick = uploaderClickFor(track, onUploaderClick),
                    onClick = { onPlay(tracks, index) },
                )
            }
            if (hasMore) item(key = "load-more") {
                Button(onClick = onLoadMore, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("加载更多") }
            }
        }
    }
}

/** 列表封面尺寸与首页视频流一致（宽 130dp，16:10）。播放器里的封面才是 1:1。 */
internal val BILI_ROW_COVER_WIDTH = 130.dp

/**
 * 收藏内容条目：左侧 16:10 封面 + 标题/UP 主/时长。
 * [highlightQuery] 不为空时把命中的关键词高亮，搜索页与普通列表共用同一行布局。
 */
@Composable
internal fun BiliTrackRow(
    track: BiliTrack,
    modifier: Modifier = Modifier,
    highlightQuery: String? = null,
    /** 卡片左右边距。网格布局里由外层 spacing 负责，传 0.dp 即可。 */
    cardHorizontalGap: Dp = AudioItemCardHorizontalGap,
    /** 传入后副标题里的 UP 主名可点，用于进入 UP 主主页。 */
    onUploaderClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val titleStyle = MiuixTheme.textStyles.body1
    val highlightColor = MiuixTheme.colorScheme.primary
    // 每条内容独立成卡：浅色纯白、深色 #242424，与本地曲目行保持一致。
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = cardHorizontalGap, vertical = AudioItemCardVerticalGap)
            .clip(RoundedCornerShape(AudioItemCardCornerRadius))
            .background(audioItemCardColor())
            // 整行点击 = 播放。必须用 clickable（标准命中测试 + 语义），
            // 不能用 pointerInput/detectTapGestures：平板二级页是叠在内容区之上的浮层，
            // 上层节点会在 Initial/Main 遍消费事件，detectTapGestures 收不到按下，
            // 表现就是「平板上点列表音频没反应」。
            // 子元素（UP 主名字）自己的 clickable 仍优先，不会被整行吞掉。
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
            Box {
                BiliCoverImage(
                    url = track.cover,
                    contentDescription = track.title,
                    width = BILI_ROW_COVER_WIDTH,
                    modifier = Modifier
                        .width(BILI_ROW_COVER_WIDTH)
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(10.dp)),
                )
                Text(
                    text = formatBiliRowDuration(track.durationMs),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    style = MiuixTheme.textStyles.footnote1,
                    color = Color.White,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = highlightBiliMatch(track.title, highlightQuery, highlightColor),
                    style = titleStyle,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    if (track.playCount > 0) add("${formatBiliRowCount(track.playCount)}播放")
                    if (track.durationMs > 0) add(formatBiliRowDuration(track.durationMs))
                }.joinToString(" / ")
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (track.uploader.isNotBlank()) {
                        // 只有这一小块文字区域可点进 UP 主主页，标题/封面/空白处都走整行播放。
                        Text(
                            text = track.uploader,
                            modifier = if (onUploaderClick != null) {
                                Modifier
                                    .weight(1f, fill = false)
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = onUploaderClick,
                                    )
                            } else {
                                Modifier.weight(1f, fill = false)
                            },
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (meta.isNotEmpty()) {
                        Text(
                            text = if (track.uploader.isNotBlank()) " / $meta" else meta,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // 发布时间单独占一行，不跟「UP 主 / 播放量 / 时长」挤在一起。
                formatBiliPublishDate(track.publishedAtEpochSeconds)?.let { published ->
                    Text(
                        text = published,
                        modifier = Modifier.padding(top = 2.dp),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
            }
        }
    }

/**
 * 关键词高亮：命中片段只把文字染成主题色，不再加底色。
 *
 * 多关键词搜索现在是「每个词都要命中」，所以这里按词分别高亮，
 * 否则整串查询（含空格）在原文本里找不到，等于完全没有高亮。
 */
internal fun highlightBiliMatch(
    text: String,
    query: String?,
    highlightColor: Color,
): AnnotatedString {
    val tokens = searchTokens(query.orEmpty())
    if (tokens.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        for (token in tokens) {
            var index = text.indexOf(token, ignoreCase = true)
            while (index >= 0) {
                addStyle(SpanStyle(color = highlightColor), index, index + token.length)
                index = text.indexOf(token, index + token.length, ignoreCase = true)
            }
        }
    }
}

/** 只有登记了 mid 的条目才允许点名字跳转；否则返回 null，退化成纯文本。 */
internal fun uploaderClickFor(track: BiliTrack, onUploaderClick: (Long) -> Unit): (() -> Unit)? =
    track.uploaderMid.takeIf { it > 0L }?.let { mid -> { onUploaderClick(mid) } }

private fun formatBiliRowDuration(durationMs: Long): String {
    val total = durationMs.coerceAtLeast(0L) / 1000L
    val hours = total / 3600L
    val minutes = (total % 3600L) / 60L
    val seconds = total % 60L
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}

/**
 * 视频发布时间（yyyy-MM-dd）。
 *
 * B 站各个接口给的发布时间字段名不同（收藏 pubtime / 搜索 pubdate / UP 主投稿 created），
 * 数据层已经统一换算进 [BiliTrack.publishedAtEpochSeconds]；为 0 表示该接口没返回，直接省略。
 */
private fun formatBiliPublishDate(epochSeconds: Long): String? {
    if (epochSeconds <= 0L) return null
    return runCatching {
        java.time.Instant.ofEpochSecond(epochSeconds)
            .atZone(java.time.ZoneId.systemDefault())
            .toLocalDate()
            .toString()
    }.getOrNull()
}

private fun formatBiliRowCount(count: Long): String = when {
    count >= 100_000_000L -> "%.1f亿".format(count / 100_000_000.0)
    count >= 10_000L -> "%.1f万".format(count / 10_000.0)
    else -> count.toString()
}
