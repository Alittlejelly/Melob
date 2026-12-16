package com.smalljelly.melob.ui.screen.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smalljelly.melob.ui.component.overScrollVertical
import com.smalljelly.melob.data.bili.BiliAccount
import com.smalljelly.melob.data.bili.BiliFolder
import com.smalljelly.melob.data.bili.BiliFolderContents
import com.smalljelly.melob.data.bili.BiliTrack
import com.smalljelly.melob.ui.component.LazyColumn
import com.smalljelly.melob.ui.component.adjustPadding
import com.smalljelly.melob.ui.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import kotlinx.coroutines.launch

/**
 * 音乐库（B 站收藏）：顶部「收藏夹 / 收藏合集」两栏；点开条目就地展开内容，
 * 无需额外路由，返回即回到列表。
 */
@Composable
internal fun BiliLibraryScreen(
    account: BiliAccount?,
    createdFolders: List<BiliFolder>,
    collectedFolders: List<BiliFolder>,
    busy: Boolean,
    message: String?,
    contentPadding: PaddingValues,
    onLogin: () -> Unit,
    onLoad: () -> Unit,
    onOpenFolder: (BiliFolder, Int) -> Unit,
    /**
     * 传入后卡片点击走「一镜到底」展开，回传卡片在窗口里的矩形和卡片快照。
     * 快照用于收起末段还原成卡片外观（没有它就只有一片色块，看起来像直接消失）。
     */
    onFolderExpand: ((BiliFolder, Rect, ImageBitmap?) -> Unit)? = null,
    folderContents: BiliFolderContents?,
    selectedFolder: BiliFolder?,
    onBackToList: () -> Unit,
    onLoadMore: () -> Unit,
    onPlay: (List<BiliTrack>, Int) -> Unit,
    onUploaderClick: (Long) -> Unit = {},
    onCloseFolder: () -> Unit,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
    scrollBehavior: top.yukonga.miuix.kmp.basic.ScrollBehavior,
) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = remember { listOf("收藏夹", "收藏合集") }

    LaunchedEffect(account) { if (account != null) onLoad() }
    // 离开本页时收起就地展开的详情，避免下次进入残留。
    // 必须是 DisposableEffect：LaunchedEffect(Unit) 在「进入」时执行，语义正好相反；
    // 而且回调要用 rememberUpdatedState 取最新的，否则闭包里是首帧的旧状态。
    val currentOnCloseFolder by rememberUpdatedState(onCloseFolder)
    DisposableEffect(Unit) {
        onDispose { currentOnCloseFolder() }
    }

    if (selectedFolder != null) {
        // 返回由宿主页的页内返回处理（PredictiveNavDisplay），这里不再重复注册。
        BiliFolderScreen(
            folder = selectedFolder,
            tracks = folderContents?.tracks.orEmpty(),
            hasMore = folderContents?.hasMore == true,
            busy = busy,
            bottomPadding = PaddingValues(bottom = bottomContentPadding),
            onBack = onBackToList,
            onLoadMore = onLoadMore,
            onPlay = onPlay,
            onUploaderClick = onUploaderClick,
            showBackButton = false,
            contentPadding = contentPadding,
            // 详情页也必须接上同一个滚动行为：大标题才会收起、顶栏渐进模糊才会出现。
            scrollBehavior = scrollBehavior,
        )
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            // 接上顶栏滚动行为：大标题才会随滚动收起、顶栏模糊才会出现。
            .scrollEndHaptic()
            .overScrollVertical(scrollBehavior = scrollBehavior)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = contentPadding.adjustPadding(
            start = { it + 12.dp },
            end = { it + 12.dp },
            bottom = { maxOf(it, bottomContentPadding) + 24.dp },
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        overscrollEffect = null,
    ) {
        item(key = "bili-library-tabs") {
            GlassSegmentedTabRow(
                tabs = tabs,
                selectedIndex = tab,
                onSelect = { tab = it },
                backdrop = null,
                surfaceAlpha = 0f,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (account == null) {
            item(key = "bili-library-login") {
                Card(onClick = onLogin, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("登录 B 站后查看收藏内容", style = MiuixTheme.textStyles.body1)
                        Text(
                            "扫码或手机号登录即可同步收藏夹与收藏合集。",
                            modifier = Modifier.padding(top = 6.dp),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            return@LazyColumn
        }

        val folders = if (tab == 0) createdFolders else collectedFolders
        if (folders.isEmpty()) {
            item(key = "bili-library-empty-$tab") {
                Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (busy) InfiniteProgressIndicator()
                        Text(
                            when {
                                busy -> "加载中…"
                                tab == 0 -> "还没有收藏夹内容"
                                else -> "还没有收藏合集"
                            },
                            modifier = Modifier.padding(start = if (busy) 8.dp else 0.dp),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        } else {
            itemsIndexed(folders, key = { _, f -> "${tab}_${f.id}" }) { _, folder ->
                var cardBounds by remember(folder.id) { mutableStateOf<Rect?>(null) }
                val snapshotLayer = rememberGraphicsLayer()
                val scope = rememberCoroutineScope()
                Card(
                    onClick = {
                        val bounds = cardBounds
                        if (onFolderExpand != null && bounds != null) {
                            // 先光栅化卡片再切页：快照必须在卡片还挂着的时候取。
                            scope.launch {
                                val snapshot = runCatching { snapshotLayer.toImageBitmap() }.getOrNull()
                                onFolderExpand(folder, bounds, snapshot)
                            }
                        } else {
                            onOpenFolder(folder, tab)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithContent {
                            snapshotLayer.record { this@drawWithContent.drawContent() }
                            drawLayer(snapshotLayer)
                        }
                        .onGloballyPositioned { cardBounds = it.boundsInWindow() },
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                folder.title.ifBlank { if (tab == 0) "收藏夹" else "收藏合集" },
                                style = MiuixTheme.textStyles.body1,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${folder.mediaCount} 个内容${if (folder.isPrivate) " · 私密" else ""}",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
        }
        if (!message.isNullOrBlank()) {
            item(key = "bili-library-message") {
                Text(
                    message,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
        }
    }
}
