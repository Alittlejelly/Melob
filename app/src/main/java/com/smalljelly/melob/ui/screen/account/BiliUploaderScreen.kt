package com.smalljelly.melob.ui.screen.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smalljelly.melob.data.bili.BiliSpaceCardInner
import com.smalljelly.melob.data.bili.BiliTrack
import com.smalljelly.melob.ui.component.LazyColumn
import com.smalljelly.melob.ui.component.bili.BiliCoverImage
import com.smalljelly.melob.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * UP 主个人主页（参考 MeiloB 的 BiliUploaderScreen，改用 Miuix 组件）。
 *
 * 结构：头像 + 昵称 + 粉丝数/签名 → 「播放全部」→ 投稿列表。
 * 顶栏标题由宿主 PlayerPage 提供，滚动时由同一个 scrollBehavior 驱动大标题收起与渐进模糊。
 */
@Composable
internal fun BiliUploaderScreen(
    card: BiliSpaceCardInner?,
    tracks: List<BiliTrack>,
    totalCount: Int,
    fullList: Boolean,
    loading: Boolean,
    loadingMore: Boolean,
    error: String?,
    contentPadding: PaddingValues,
    scrollBehavior: top.yukonga.miuix.kmp.basic.ScrollBehavior,
    onPlay: (List<BiliTrack>, Int) -> Unit,
    onLoadMore: () -> Unit,
) {
    val coverShape = CircleShape
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .scrollEndHaptic()
            .overScrollVertical(scrollBehavior = scrollBehavior)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            // 每行已经是独立卡片并自带左右边距，这里只补到常规 16dp 的视觉边距。
            start = 8.dp,
            end = 8.dp,
            // 顶部留白沿用外层（含大标题区域），这里只加一点呼吸空间。
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        overscrollEffect = null,
    ) {
        // --- 名片 ---
        item(key = "uploader-card") {
            Column(
                // 和顶栏大标题的左边缘对齐：列表本身留 8dp，这里再补 8dp，合计 16dp。
                // 之前只吃列表的 8dp，UP 主信息比大标题明显偏左。
                modifier = Modifier.fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp),
                // UP 主信息整块居左：头像、昵称、粉丝数、签名左侧对齐。
                horizontalAlignment = Alignment.Start,
            ) {
                val face = card?.face.orEmpty()
                if (face.isNotBlank()) {
                    BiliCoverImage(
                        url = face,
                        contentDescription = card?.name,
                        width = 96.dp,
                        modifier = Modifier.size(96.dp).clip(coverShape),
                    )
                } else {
                    Box(
                        Modifier
                            .size(96.dp)
                            .clip(coverShape)
                            .background(MiuixTheme.colorScheme.secondaryContainer),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = card?.name?.takeIf { it.isNotBlank() } ?: "UP 主",
                    modifier = Modifier.fillMaxWidth(),
                    style = MiuixTheme.textStyles.headline1,
                    textAlign = TextAlign.Start,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val infoLine = buildString {
                    if (card != null && card.fans > 0L) append("${formatBiliUploaderCount(card.fans)}粉丝")
                    if (card != null && card.archiveCount > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("${card.archiveCount} 个投稿")
                    }
                }
                if (infoLine.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = infoLine,
                        modifier = Modifier.fillMaxWidth(),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Start,
                    )
                }
                val sign = card?.sign?.takeIf { it.isNotBlank() }
                if (sign != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = sign,
                        modifier = Modifier.fillMaxWidth(),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Start,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { onPlay(tracks, 0) },
                    enabled = tracks.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        if (totalCount > 0) "播放全部 · $totalCount 个投稿" else "播放全部",
                    )
                }
            }
        }

        // --- 投稿标题 ---
        if (tracks.isNotEmpty()) {
            item(key = "uploader-section") {
                Text(
                    text = if (fullList) "全部投稿" else "最近投稿",
                    modifier = Modifier.padding(top = 12.dp, start = 4.dp),
                    style = MiuixTheme.textStyles.headline2,
                )
            }
        }

        // --- 投稿列表 ---
        itemsIndexed(tracks, key = { _, track -> track.mediaId }) { index, track ->
            BiliTrackRow(track = track, onClick = { onPlay(tracks, index) })
        }

        if (loading || loadingMore) {
            item(key = "uploader-loading") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InfiniteProgressIndicator(color = MiuixTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "加载中…",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        if (!loading && error != null && tracks.isEmpty()) {
            item(key = "uploader-error") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.defaultColors(
                        color = MiuixTheme.colorScheme.surfaceContainer,
                    ),
                ) {
                    Text(
                        text = error,
                        modifier = Modifier.padding(16.dp),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        if (!loading && error == null && tracks.isEmpty()) {
            item(key = "uploader-empty") {
                Text(
                    text = "这个 UP 主还没有投稿",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (fullList && tracks.isNotEmpty()) {
            item(key = "uploader-load-more") {
                Button(
                    onClick = onLoadMore,
                    enabled = !loadingMore,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("加载更多") }
            }
        }
    }
}

private fun formatBiliUploaderCount(count: Long): String = when {
    count >= 100_000_000L -> "%.1f亿".format(count / 100_000_000.0)
    count >= 10_000L -> "%.1f万".format(count / 10_000.0)
    else -> count.toString()
}
