package com.smalljelly.melob.ui.screen.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.smalljelly.melob.data.bili.BiliTrack
import com.smalljelly.melob.ui.component.LazyColumn
import com.smalljelly.melob.ui.screen.account.BiliTrackRow
import com.smalljelly.melob.ui.screen.account.uploaderClickFor
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Switches the song search between the local library and Bilibili. */
@Composable
internal fun SearchSourceSwitcher(
    biliSelected: Boolean,
    onSelectLocal: () -> Unit,
    onSelectBili: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SourceChip("本地", !biliSelected, onSelectLocal)
        SourceChip("哔哩哔哩", biliSelected, onSelectBili)
    }
}

@Composable
private fun SourceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp),
        style = MiuixTheme.textStyles.body2,
        color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

/**
 * 搜索结果列表：每条结果自己是一张卡片（左侧封面 + 标题 + `/` 分隔的层级路径），
 * 关键词在标题与路径里高亮。
 */
@Composable
internal fun BiliSearchResults(
    tracks: List<BiliTrack>,
    loading: Boolean,
    error: String?,
    query: String,
    onPlay: (List<BiliTrack>, Int) -> Unit,
    onUploaderClick: (Long) -> Unit = {},
    contentPadding: PaddingValues,
) {
    val highlightColor = MiuixTheme.colorScheme.primary
    val highlightBackground = MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            // 每行已经是独立卡片并自带左右边距，这里只补到常规 16dp 的视觉边距。
            start = 8.dp,
            end = 8.dp,
            // 顶部留白来自搜索面板（已含搜索栏高度），这里只加一点呼吸空间。
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 有结果时不再显示错误行：偶发的拦截/超时不应盖住已经拿到的列表。
        if (!loading && error != null && tracks.isEmpty()) {
            item(key = "error") {
                ResultGroup {
                    Text(
                        text = error,
                        modifier = Modifier.padding(16.dp),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        if (!loading && error == null && tracks.isEmpty() && query.isNotBlank()) {
            item(key = "empty") {
                ResultGroup {
                    Text(
                        text = "没有找到与「$query」有关的视频",
                        modifier = Modifier.padding(16.dp),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        if (tracks.isNotEmpty()) {
            // 每条结果自己就是一张卡片（底色由 BiliTrackRow 负责），
            // 所以不再整组套一张 Card，也不用行间分隔线。
            itemsIndexed(tracks, key = { _, track -> track.mediaId }) { index, track ->
                BiliTrackRow(
                    track = track,
                    highlightQuery = query,
                    onUploaderClick = uploaderClickFor(track, onUploaderClick),
                    onClick = { onPlay(tracks, index) },
                )
            }
        }
        if (loading) {
            item(key = "loading") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InfiniteProgressIndicator(color = MiuixTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "正在搜索…",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultGroup(content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) { content() }
    }
}
