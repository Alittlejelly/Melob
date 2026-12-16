package com.smalljelly.melob.ui.screen.library

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import com.smalljelly.melob.ui.component.adjustPadding
import com.smalljelly.melob.ui.adaptiveWindowSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import com.smalljelly.melob.ui.component.library.gridViewportWidth
import com.smalljelly.melob.ui.component.PreferenceArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.smalljelly.melob.R
import com.smalljelly.melob.ui.component.library.responsiveGridColumnCount
import com.smalljelly.melob.data.library.AlbumGroup
import com.smalljelly.melob.data.library.AlbumGridStyle
import com.smalljelly.melob.data.library.ArtistGroup
import com.smalljelly.melob.data.library.FolderGroup
import com.smalljelly.melob.ui.component.expandHorizontalScrollViewport
import com.smalljelly.melob.ui.component.LazyColumn
import com.smalljelly.melob.ui.component.rememberHorizontalEdgeScroll
import com.smalljelly.melob.ui.component.PageCard
import com.smalljelly.melob.ui.component.library.ArtistArtwork
import com.smalljelly.melob.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.basic.BasicComponent
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import androidx.compose.foundation.clickable
import top.yukonga.miuix.kmp.basic.Icon

@Composable
internal fun LibraryOverviewScreen(
    albums: List<AlbumGroup>,
    artists: List<ArtistGroup>,
    folders: List<FolderGroup>,
    gridStyle: AlbumGridStyle,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onOpenSection: (Int) -> Unit,
    onAlbumClick: (AlbumGroup) -> Unit,
    onArtistClick: (ArtistGroup) -> Unit,
    onFolderClick: (FolderGroup) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val window = adaptiveWindowSize()
    val landscape = window.width > window.height
    BoxWithConstraints(modifier.fillMaxSize()) {
        val viewportWidth = maxWidth
        val columns = albumGridColumns(gridStyle, maxWidth, contentPadding)
        val albumRows = if (gridStyle == AlbumGridStyle.TWO_SMALL) 3 else 2
        LazyColumn(
            state = listState,
            contentPadding = contentPadding.adjustPadding(
                top = { it + 12.dp },
                bottom = { it + 12.dp },
            ),
            modifier = Modifier.fillMaxSize().scrollEndHaptic().overScrollVertical(scrollBehavior = scrollBehavior)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            overscrollEffect = null,
        ) {
            item(key = "albums_title", contentType = "section_title") {
                SectionTitle(R.string.navigation_albums, onClick = { onOpenSection(0) }, endPadding = 28.dp)
            }
            if (albums.isEmpty()) {
                item(key = "albums_empty", contentType = "empty") { LibraryPreviewEmptyCard(0) }
            } else {
                items(
                    items = albums.take(columns * albumRows).chunked(columns),
                    key = { it.first().key },
                    contentType = { gridStyle },
                ) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = AlbumGridHorizontalPadding).padding(bottom = LibraryPreviewBottomPadding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { album ->
                            AlbumGridItem(album, gridStyle, { onAlbumClick(album) }, Modifier.weight(1f))
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            item(key = "artists_title", contentType = "section_title") {
                SectionTitle(R.string.navigation_artists, onClick = { onOpenSection(1) }, topPadding = SectionSpacing - LibraryPreviewBottomPadding, endPadding = 28.dp)
            }
            item(key = "artists", contentType = if (artists.isEmpty()) "empty" else "preview") {
                if (artists.isEmpty()) LibraryPreviewEmptyCard(1) else LibraryPreviewCards(artists.size, landscape, viewportWidth, contentPadding = contentPadding) { index ->
                    val artist = artists[index]
                    LibraryPreviewRow(
                        artist.name ?: stringResource(R.string.artist_unknown), artist.tracks.size,
                        { onArtistClick(artist) },
                    ) {
                        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                            ArtistArtwork(artist, Modifier.requiredSize(28.dp), size = 28.dp)
                        }
                    }
                }
            }
            item(key = "folders_title", contentType = "section_title") {
                SectionTitle(R.string.navigation_folders, onClick = { onOpenSection(2) }, topPadding = SectionSpacing - LibraryPreviewBottomPadding, endPadding = 28.dp)
            }
            item(key = "folders", contentType = if (folders.isEmpty()) "empty" else "preview") {
                if (folders.isEmpty()) LibraryPreviewEmptyCard(2) else LibraryPreviewCards(
                    folders.size, landscape, viewportWidth, contentPadding = contentPadding, packColumns = landscape,
                ) { index ->
                    val folder = folders[index]
                    LibraryPreviewRow(
                        folder.name ?: stringResource(R.string.folder_unknown), folder.tracks.size,
                        { onFolderClick(folder) },
                    ) {
                        Image(painterResource(R.drawable.ic_file), null, Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryPreviewEmptyCard(section: Int, modifier: Modifier = Modifier) {
    val title = listOf(R.string.album_empty, R.string.artist_empty, R.string.folder_empty)[section]
    val icon = listOf(MiuixIcons.Symbol.Album2.toImageVector(), MiuixIcons.Symbol.AccountsSync.toImageVector(), MiuixIcons.Symbol.FolderFill.toImageVector())[section]
    PageCard(modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = LibraryPreviewBottomPadding), cornerRadius = 20.dp) {
        LibraryPreviewEmptyContent(icon, stringResource(title), stringResource(R.string.library_preview_empty_description))
    }
}

/** 库预览的空态卡片：图标 + 标题 + 说明，居中排布。 */
@Composable
private fun LibraryPreviewEmptyContent(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(40.dp), tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        Text(
            text = title,
            modifier = Modifier.padding(top = 10.dp),
            style = MiuixTheme.textStyles.body1,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Text(
            text = description,
            modifier = Modifier.padding(top = 4.dp),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun LibraryPreviewCards(
    count: Int,
    landscape: Boolean,
    viewportWidth: Dp,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    packColumns: Boolean = false,
    endPadding: Dp = 0.dp,
    content: @Composable (Int) -> Unit,
) {
    val direction = LocalLayoutDirection.current
    val availableWidth = contentPadding.gridViewportWidth(viewportWidth, direction)
    val groups = libraryPreviewColumns(count, landscape, availableWidth, packColumns)
    val columns = libraryPreviewColumnCount(landscape, availableWidth)
    val columnWidth = if (columns > 0) (availableWidth - 12.dp * (columns - 1)) / columns else availableWidth
    val state = rememberLazyListState()
    val snapLayout = remember(columns) {
        object : SnapLayoutInfoProvider {
            override fun calculateSnapOffset(velocity: Float): Float = 0f
            override fun calculateApproachOffset(velocity: Float, decayDistance: Float): Float = 0f
        }
    }
    val flingBehavior = rememberSnapFlingBehavior(snapLayout)
    val edgeScroll = rememberHorizontalEdgeScroll(state, flingBehavior, canHandoff = !landscape)
    LazyRow(
        state = state,
        modifier = modifier.expandHorizontalScrollViewport(contentPadding).fillMaxWidth().padding(bottom = LibraryPreviewBottomPadding).then(edgeScroll.modifier),
        overscrollEffect = null,
        contentPadding = contentPadding.adjustPadding(
            start = { it + 16.dp },
            top = { 0.dp },
            end = { it + endPadding },
            bottom = { 0.dp },
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        flingBehavior = edgeScroll.flingBehavior,
    ) {
        items(columns) { column ->
            val indices = groups.getOrNull(column)
            if (indices == null) {
                Spacer(Modifier.width(columnWidth))
            } else {
                PageCard(Modifier.width(columnWidth), insideMargin = PaddingValues(0.dp)) {
                    indices.forEach { content(it) }
                }
            }
        }
    }
}

@Composable
private fun LibraryPreviewRow(
    title: String,
    songCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit = {},
) {
    BasicComponent(
        title = title,
        summary = songCount.toString(),
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        startAction = { leading() },
    )
}

internal fun libraryPreviewColumnCount(landscape: Boolean, availableWidth: Dp): Int =
    if (landscape) responsiveGridColumnCount(
        availableWidth = availableWidth,
        horizontalPadding = 32.dp,
        minimumCellWidth = 360.dp,
        minimumColumns = 5,
        maximumColumns = 7,
    ) else 3

internal fun libraryPreviewColumns(
    count: Int,
    landscape: Boolean,
    availableWidth: Dp,
    packColumns: Boolean = false,
): List<List<Int>> {
    val columns = libraryPreviewColumnCount(landscape, availableWidth)
    val rows = if (landscape) 5 else 4
    val visibleCount = minOf(count, rows * columns)
    if (!packColumns) return (0 until visibleCount).groupBy { it % columns }.values.toList()

    // packColumns：列优先分栏，可见数不足时最后一列自然变短。
    if (visibleCount == 0) return emptyList()
    val columnCount = minOf(columns, visibleCount)
    val fullRows = visibleCount / columnCount
    val remainder = visibleCount - fullRows * columnCount
    return List(columnCount) { column ->
        val extra = if (column < remainder) 1 else 0
        List(fullRows + extra) { row -> row * columnCount + column }
    }
}

/** 分组标题：标题 + 「查看全部」箭头，点击进入对应分区。 */
@Composable
private fun SectionTitle(
    titleRes: Int,
    onClick: () -> Unit,
    topPadding: Dp = 0.dp,
    endPadding: Dp = 0.dp,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(titleRes),
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.title3,
        )
        Icon(
            MiuixIcons.Symbol.Album2.toImageVector(),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

private val SectionSpacing = 20.dp

private val LibraryPreviewBottomPadding = 12.dp
