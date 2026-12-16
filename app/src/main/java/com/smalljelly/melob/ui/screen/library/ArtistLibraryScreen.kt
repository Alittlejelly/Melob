package com.smalljelly.melob.ui.screen.library

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import com.smalljelly.melob.ui.component.adjustPadding
import com.smalljelly.melob.ui.component.LocalGlassSearchQuery

import com.smalljelly.melob.ui.component.LocalPageAlphabetIndexPadding
import com.smalljelly.melob.ui.component.library.PreserveSortScrollPosition

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import com.smalljelly.melob.ui.component.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.smalljelly.melob.R
import com.smalljelly.melob.data.library.ArtistGroup
import com.smalljelly.melob.data.library.ArtistSortConfig
import com.smalljelly.melob.data.library.ArtistSortField
import com.smalljelly.melob.model.ScanStatus
import com.smalljelly.melob.ui.component.library.AlphabetSections
import com.smalljelly.melob.ui.component.library.AlphabetSideBar
import com.smalljelly.melob.ui.component.library.ArtistListItem
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.smalljelly.melob.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun ArtistLibraryScreen(
    displayedArtists: List<ArtistGroup>,
    sectionIndexMap: Map<String, Int>,
    query: String,
    scanStatus: ScanStatus,
    sortConfig: ArtistSortConfig,
    onArtistClick: (ArtistGroup) -> Unit,
    scrollBehavior: ScrollBehavior,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    showIndex: Boolean = true,
) {
    PreserveSortScrollPosition(
        sortKey = sortConfig,
        query = query,
        itemCount = displayedArtists.size,
        scrollState = listState,
    ) {
        listState.requestScrollToItem(
            listState.firstVisibleItemIndex,
            listState.firstVisibleItemScrollOffset,
        )
    }
    val sections = remember(sortConfig.descending) {
        if (sortConfig.descending) AlphabetSections.asReversed() else AlphabetSections
    }

    Box(modifier = modifier.fillMaxSize()) {
        val showingSearchResults = LocalGlassSearchQuery.current != null
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(scrollBehavior = scrollBehavior)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            state = listState,
            contentPadding = contentPadding.adjustPadding(
                top = { it + 12.dp },
                bottom = { it + 12.dp },
            ),
            overscrollEffect = null,
        ) {
            if (displayedArtists.isEmpty() && !showingSearchResults) {
                item(key = "empty_artist", contentType = "empty") {
                    Box(
                        modifier = Modifier.fillParentMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        MusicLibraryEmptyState(
                            scanStatus = scanStatus,
                            query = query,
                            emptyMessageRes = R.string.artist_empty,
                            noSearchResultsRes = R.string.artist_no_search_results,
                            icon = MiuixIcons.Symbol.AccountsSync.toImageVector(),
                        )
                    }
                }
            } else {
                items(
                    items = displayedArtists,
                    key = ArtistGroup::key,
                    contentType = { "artist" },
                ) { artist ->
                    ArtistListItem(
                        artist = artist,
                        onClick = { onArtistClick(artist) },
                        artworkTextSpacing = 12.dp,
                    )
                }
            }
        }

        if (
            showIndex &&
            displayedArtists.isNotEmpty() &&
            sortConfig.field == ArtistSortField.NAME &&
            query.isBlank()
        ) {
            AlphabetSideBar(
                contentPadding = LocalPageAlphabetIndexPadding.current,
                sectionIndexMap = sectionIndexMap,
                itemCount = displayedArtists.size,
                scrollStateKey = listState,
                isAtTarget = { targetIndex ->
                    listState.firstVisibleItemIndex == targetIndex &&
                        listState.firstVisibleItemScrollOffset == 0
                },
                scrollToItem = listState::scrollToItem,
                sections = sections,
                canScrollBackward = { listState.canScrollBackward },
                scrollBehavior = scrollBehavior,
                modifier = Modifier
                    .align(Alignment.TopEnd),
            )
        }
    }
}
