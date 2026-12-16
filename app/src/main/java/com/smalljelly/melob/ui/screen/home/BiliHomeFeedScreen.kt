package com.smalljelly.melob.ui.screen.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import com.smalljelly.melob.data.bili.BiliTrack
import com.smalljelly.melob.ui.component.LazyColumn
import com.smalljelly.melob.ui.component.overScrollVertical
import com.smalljelly.melob.ui.screen.account.BiliTrackRow
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 首页：B 站音乐区投稿流（排行 + 最新）。
 *
 * 每行是独立卡片，列表本身只留 8dp 左右边距（卡片自带内边距）。
 */
@Composable
internal fun BiliHomeFeedScreen(
    tracks: List<BiliTrack>,
    loading: Boolean,
    error: String?,
    landscape: Boolean,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    onPlay: (List<BiliTrack>, Int) -> Unit,
    onUploaderClick: (Long) -> Unit,
    onRefresh: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .scrollEndHaptic()
            .overScrollVertical(scrollBehavior = scrollBehavior)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            start = contentPadding.calculateLeftPadding(LayoutDirection.Ltr) + 8.dp,
            end = contentPadding.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr) + 8.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        overscrollEffect = null,
    ) {
        if (tracks.isEmpty()) {
            item(key = "home-feed-loading") {
                if (loading) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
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
                } else {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp)) {
                        Text(
                            // 区分「请求失败」和「真的没内容」：失败时把原因显示出来，方便定位。
                            text = error ?: "下拉或点击右上角刷新试试",
                            modifier = Modifier.fillMaxWidth(),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = tracks,
                key = { _, track -> track.mediaId },
            ) { index, track ->
                BiliTrackRow(
                    track = track,
                    cardHorizontalGap = 0.dp,
                    onClick = { onPlay(tracks, index) },
                    onUploaderClick = { onUploaderClick(track.uploaderMid) },
                )
            }
            if (loading) {
                item(key = "home-feed-loading-more") {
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
        }
    }
}
