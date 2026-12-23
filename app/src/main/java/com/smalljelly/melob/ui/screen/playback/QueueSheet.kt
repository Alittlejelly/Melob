package com.smalljelly.melob.ui.screen.playback

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.smalljelly.melob.ui.component.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.smalljelly.melob.R
import com.smalljelly.melob.data.bili.BILI_ID_PREFIX
import com.smalljelly.melob.data.library.displayArtistName
import com.smalljelly.melob.model.PlaybackQueueItem
import com.smalljelly.melob.ui.component.library.TrackArtwork
import java.io.Serializable
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.glass.GlassBottomSheetDefaults
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.basic.Icon
import com.smalljelly.melob.ui.component.IconButton
import top.yukonga.miuix.kmp.basic.Text
import com.smalljelly.melob.ui.component.OverlayBottomSheet
import com.smalljelly.melob.ui.component.BottomSheetHeaderButton
import com.smalljelly.melob.ui.component.OverlayDialog
import com.smalljelly.melob.ui.component.OverlayDialogActions
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

private val QueueArtworkSize = 48.dp
private val QueueArtworkCornerRadius = 6.dp
private val QueueRowHeight = QueueArtworkSize + 16.dp
private val QueuePositionRowHeight = 16.dp
private val QueueTitlePositionSpacing = 6.dp
private val QueueCurrentInset = 16.dp
private val QueueRowPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 12.dp, bottom = 8.dp)
private val QueuePlacement = spring<IntOffset>()
private val QueueActionEnter = fadeIn(animationSpec = GlassMotion.navShowHide())
private val QueueActionExit = fadeOut(animationSpec = GlassMotion.navShowHide())

@Composable
private fun QueueSheetPosition(position: String, modifier: Modifier = Modifier) {
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            Text(
                text = position,
                modifier = Modifier.fillMaxWidth(),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
                lineHeight = QueuePositionRowHeight.value.sp,
            )
        },
    ) { measurables, constraints ->
        val positionText = measurables.single().measure(Constraints(maxWidth = constraints.maxWidth))
        // Keep the default header alignment while reserving space for larger text.
        val overlap = QueuePositionRowHeight.roundToPx().coerceAtMost(positionText.height)
        val height = QueueTitlePositionSpacing.roundToPx() + positionText.height - overlap
        layout(constraints.maxWidth, height) {
            positionText.placeRelative(0, -overlap)
        }
    }
}

// Lazy list keys are saveable, and duplicate tracks keep distinct queue positions.
internal data class QueueSheetSlotKey(
    private val mediaId: String,
    private val contentUri: String,
    private val sourceOrderBits: Long,
) : Serializable {
    fun matches(item: PlaybackQueueItem): Boolean =
        mediaId == item.mediaId && contentUri == item.contentUri && sourceOrderBits == item.sourceOrder.toBits()
}

internal fun PlaybackQueueItem.queueSlotKey(): QueueSheetSlotKey =
    QueueSheetSlotKey(mediaId, contentUri, sourceOrder.toBits())

internal fun List<PlaybackQueueItem>.indexOfSlot(key: Any, indexHint: Int = -1): Int {
    if (key !is QueueSheetSlotKey) return -1
    val hintedSlot = getOrNull(indexHint)
    if (hintedSlot != null && key.matches(hintedSlot)) return indexHint
    if (this is QueueMovePreview) {
        if (key.matches(get(destination))) return destination
        // Between drag callbacks, any other slot can shift by at most one row.
        if (hintedSlot != null) {
            if (indexHint > 0 && key.matches(get(indexHint - 1))) return indexHint - 1
            if (indexHint < lastIndex && key.matches(get(indexHint + 1))) return indexHint + 1
        }
    }
    return indexOfFirst(key::matches)
}

private fun queueIndexAfterMove(index: Int, from: Int, to: Int): Int = when {
    index == from -> to
    index > from && index <= to -> index - 1
    index >= to && index < from -> index + 1
    else -> index
}

private class QueueMovePreview(
    val source: List<PlaybackQueueItem>,
    val origin: Int,
    val destination: Int,
) : AbstractList<PlaybackQueueItem>(), RandomAccess {
    override val size get() = source.size
    override fun get(index: Int) = source[queueIndexAfterMove(index, destination, origin)]
}

internal fun List<PlaybackQueueItem>.previewQueueMove(from: Int, to: Int): List<PlaybackQueueItem> {
    if (from !in indices || to !in indices || from == to) return this
    if (this !is QueueMovePreview) return QueueMovePreview(this, from, to)
    if (from == destination) return if (to == origin) source else QueueMovePreview(source, origin, to)
    return toMutableStateList().apply { moveQueueListItem(from, to) }.toList()
}

internal fun List<PlaybackQueueItem>.displayedQueueIndex(queue: List<PlaybackQueueItem>, current: Int): Int {
    val item = queue.getOrNull(current) ?: return -1
    if (this === queue) return current
    if (this is QueueMovePreview && source === queue) return queueIndexAfterMove(current, origin, destination)
    return indexOfSlot(item.queueSlotKey(), current)
}

internal fun <T> SnapshotStateList<T>.moveQueueListItem(
    fromIndex: Int,
    toIndex: Int,
) {
    if (fromIndex !in indices || toIndex !in indices || fromIndex == toIndex) return
    Snapshot.withMutableSnapshot {
        add(toIndex, removeAt(fromIndex))
    }
}

internal fun queueMoveTargetAfterCurrent(
    itemIndex: Int,
    currentIndex: Int,
    itemCount: Int,
): Int? {
    if (
        itemIndex == currentIndex ||
        itemIndex !in 0 until itemCount ||
        currentIndex !in 0 until itemCount
    ) {
        return null
    }
    return if (itemIndex < currentIndex) currentIndex else currentIndex + 1
}

internal fun queueShowsPlayNextAction(
    itemIndex: Int,
    currentIndex: Int,
    itemCount: Int,
): Boolean =
    itemIndex in 0 until itemCount &&
        currentIndex in 0 until itemCount &&
        itemIndex != currentIndex &&
        itemIndex != currentIndex + 1

internal fun queueOffscreenExitTranslation(
    itemIndex: Int,
    currentIndex: Int,
    itemOffsetPx: Int,
    itemSizePx: Int,
    viewportStartPx: Int,
    viewportEndPx: Int,
): Float = if (itemIndex > currentIndex) {
    (viewportStartPx - itemOffsetPx - itemSizePx).toFloat()
} else {
    (viewportEndPx - itemOffsetPx).toFloat()
}

internal fun queueOffscreenExitAlpha(
    itemIndex: Int,
    currentIndex: Int,
    itemOffsetPx: Int,
    itemSizePx: Int,
    translationY: Float,
    viewportStartPx: Int,
    viewportEndPx: Int,
): Float {
    if (itemSizePx <= 0) return 0f
    val translatedTop = itemOffsetPx + translationY
    return if (itemIndex > currentIndex) {
        ((translatedTop + itemSizePx - viewportStartPx) / itemSizePx).coerceIn(0f, 1f)
    } else {
        ((viewportEndPx - translatedTop) / itemSizePx).coerceIn(0f, 1f)
    }
}

internal fun queuePlayNextPeerTranslation(
    itemIndex: Int,
    movingIndex: Int,
    currentIndex: Int,
    rowHeightPx: Float,
    progress: Float,
): Float = when {
    movingIndex > currentIndex && itemIndex in (currentIndex + 1) until movingIndex ->
        rowHeightPx * progress
    movingIndex < currentIndex && itemIndex in (movingIndex + 1)..currentIndex ->
        -rowHeightPx * progress
    else -> 0f
}

/** 播放列表里的展示行：普通条目单独一行；分P视频折叠成一个父条目 + 可展开/收起的子条目。 */
internal sealed interface QueueDisplayRow {
    data class Single(val index: Int, val item: PlaybackQueueItem) : QueueDisplayRow
    data class GroupHeader(
        val groupKey: String,
        val title: String,
        val artist: String?,
        val firstIndex: Int,
        val indexes: List<Int>,
        val artwork: PlaybackQueueItem,
        val expanded: Boolean,
    ) : QueueDisplayRow
    data class GroupChild(val index: Int, val item: PlaybackQueueItem) : QueueDisplayRow
}

/**
 * 播放列表展示行：同一分P项目（相同 partGroupKey）的所有分P始终归到一个父条目下，
 * 父条目只出现一次；[expandedGroups] 里的分组展开显示子条目，其余默认收起。
 */
internal fun buildQueueDisplayRows(
    queue: List<PlaybackQueueItem>,
    expandedGroups: Set<String>,
): List<QueueDisplayRow> {
    if (queue.isEmpty()) return emptyList()
    val groupedIndexes = LinkedHashMap<String, MutableList<Int>>()
    queue.forEachIndexed { index, item ->
        val key = item.partGroupKey
        if (key != null && item.partGroupTitle != null) {
            groupedIndexes.getOrPut(key) { ArrayList() }.add(index)
        }
    }
    val rows = ArrayList<QueueDisplayRow>(queue.size)
    val emittedIndexes = HashSet<Int>()
    queue.forEachIndexed { index, item ->
        if (index in emittedIndexes) return@forEachIndexed
        val key = item.partGroupKey
        val title = item.partGroupTitle
        val indexes = key?.let { groupedIndexes[it] }
        if (key == null || title == null || indexes.isNullOrEmpty()) {
            rows += QueueDisplayRow.Single(index, item)
            return@forEachIndexed
        }
        emittedIndexes.addAll(indexes)
        val firstIndex = indexes.first()
        val firstItem = queue[firstIndex]
        val expanded = key in expandedGroups
        rows += QueueDisplayRow.GroupHeader(
            groupKey = key,
            title = title,
            artist = firstItem.artist,
            firstIndex = firstIndex,
            indexes = indexes.toList(),
            artwork = firstItem,
            expanded = expanded,
        )
        if (expanded) {
            indexes.forEach { childIndex -> rows += QueueDisplayRow.GroupChild(childIndex, queue[childIndex]) }
        }
    }
    return rows
}

/** B 站视频条目对应的 aid；本地曲目返回 null。 */
private fun biliQueueAid(item: PlaybackQueueItem): Long? {
    if (!item.contentUri.startsWith(BILI_ID_PREFIX)) return null
    return item.trackId?.takeIf { it > 0L }
        ?: item.contentUri.removePrefix(BILI_ID_PREFIX).substringBefore('_').toLongOrNull()
}

private fun biliQueuePartGroupKey(item: PlaybackQueueItem): String? =
    biliQueueAid(item)?.let { "${BILI_ID_PREFIX}parts_$it" }

private fun List<QueueDisplayRow>.indexOfQueueIndex(queueIndex: Int): Int =
    indexOfFirst { row ->
        when (row) {
            is QueueDisplayRow.Single -> row.index == queueIndex
            is QueueDisplayRow.GroupChild -> row.index == queueIndex
            is QueueDisplayRow.GroupHeader -> queueIndex in row.indexes
        }
    }

@Composable
internal fun QueueSheet(
    show: Boolean,
    queue: List<PlaybackQueueItem>,
    currentIndex: Int,
    onDismiss: () -> Unit,
    onJumpTo: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClear: () -> Unit,
    onReverseQueue: () -> Unit = {},
    biliPartCounts: Map<Long, Int> = emptyMap(),
    onExpandPartGroup: (Int, PlaybackQueueItem) -> Unit = { _, _ -> },
    onProbePartGroup: (PlaybackQueueItem) -> Unit = {},
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    val queueListState = rememberLazyListState()
    var draftSlots by remember {
        mutableStateOf<List<PlaybackQueueItem>?>(null, referentialEqualityPolicy())
    }
    // 每次调出播放列表都默认收起所有分P分组，只有用户手动展开的分组才在集合里。
    var expandedGroups by remember { mutableStateOf(setOf<String>()) }
    val draftQueue = draftSlots ?: queue
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var draggedKey by remember { mutableStateOf<QueueSheetSlotKey?>(null) }
    var playNextExitKey by remember { mutableStateOf<QueueSheetSlotKey?>(null) }
    var playNextExitTranslationY by remember { mutableFloatStateOf(0f) }
    var playNextExitOrigin by remember { mutableIntStateOf(-1) }
    var playNextExitItemOffsetPx by remember { mutableIntStateOf(0) }
    var playNextExitItemSizePx by remember { mutableIntStateOf(0) }
    var playNextExitViewportStartPx by remember { mutableIntStateOf(0) }
    var playNextExitViewportEndPx by remember { mutableIntStateOf(0) }
    val playNextExitProgress = remember { Animatable(0f) }
    val queueCoroutineScope = rememberCoroutineScope()
    val currentOnMove by rememberUpdatedState(onMove)
    val density = LocalDensity.current
    val rowHeightPx = with(density) { QueueRowHeight.toPx() }
    val currentOffset = -with(density) { QueueCurrentInset.roundToPx() }
    val hapticFeedback = LocalHapticFeedback.current

    fun activeSlots() = draftSlots ?: queue

    fun moveDraftItem(from: Int, to: Int) {
        val slots = activeSlots()
        if (from !in slots.indices || to !in slots.indices || from == to) return
        draftSlots = slots.previewQueueMove(from, to)
    }

    fun finishDraggedItem(activeKey: QueueSheetSlotKey) {
        if (draggedKey != activeKey) return
        val fromIndex = dragStartIndex
        val slots = activeSlots()
        val toIndex = slots.indexOfSlot(activeKey, fromIndex)
        if (fromIndex in slots.indices && toIndex in slots.indices && fromIndex != toIndex) {
            currentOnMove(fromIndex, toIndex)
            hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
        }
        draggedKey = null
        dragStartIndex = -1
    }

    LaunchedEffect(show) {
        if (!show) {
            showClearConfirm = false
            if (draftSlots != null) draftSlots = queue
            playNextExitKey = null
            playNextExitProgress.snapTo(0f)
            draggedKey = null
            dragStartIndex = -1
            expandedGroups = emptySet()
        } else {
            expandedGroups = emptySet()
            draftSlots = null
            withFrameNanos { }
            val rows = buildQueueDisplayRows(queue, expandedGroups)
            val currentRow = rows.indexOfQueueIndex(currentIndex)
            if (currentRow >= 0) queueListState.scrollToItem(currentRow, currentOffset)
        }
    }
    val queueListBottomPadding = WindowInsets.navigationBars
        .asPaddingValues()
        .calculateBottomPadding() + 12.dp
    val currentSlot = queue.getOrNull(currentIndex)
    // 只有当前播放的 B 站条目才显示分P展开按钮；打开列表时顺便探测当前条目的分P数量。
    LaunchedEffect(show, currentSlot?.mediaId) {
        if (show) currentSlot?.let(onProbePartGroup)
    }
    val displayedCurrentIndex = draftQueue.displayedQueueIndex(queue, currentIndex)
    val playNextExitIndex = playNextExitKey?.let { key ->
        draftQueue.indexOfSlot(key, playNextExitOrigin)
    }
    fun moveAfterCurrent(index: Int, slotKey: QueueSheetSlotKey) {
        if (playNextExitKey != null) return
        val targetIndex = queueMoveTargetAfterCurrent(
            itemIndex = index,
            currentIndex = displayedCurrentIndex,
            itemCount = draftQueue.size,
        ) ?: return
        val layoutInfo = queueListState.layoutInfo
        val viewportStart = layoutInfo.viewportStartOffset + layoutInfo.beforeContentPadding
        val currentKey = currentSlot?.queueSlotKey()
        val currentVisible = layoutInfo.visibleItemsInfo.any { itemInfo ->
            itemInfo.key == currentKey && itemInfo.offset + itemInfo.size > viewportStart
        }
        val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { visibleItem ->
            visibleItem.key == slotKey
        }

        if (currentVisible || itemInfo == null) {
            moveDraftItem(index, targetIndex)
            currentOnMove(index, targetIndex)
            return
        }

        val exitTranslationY = queueOffscreenExitTranslation(
            itemIndex = index,
            currentIndex = displayedCurrentIndex,
            itemOffsetPx = itemInfo.offset,
            itemSizePx = itemInfo.size,
            viewportStartPx = viewportStart,
            viewportEndPx = layoutInfo.viewportEndOffset,
        )
        queueCoroutineScope.launch {
            playNextExitOrigin = index
            playNextExitKey = slotKey
            playNextExitTranslationY = exitTranslationY
            playNextExitItemOffsetPx = itemInfo.offset
            playNextExitItemSizePx = itemInfo.size
            playNextExitViewportStartPx = viewportStart
            playNextExitViewportEndPx = layoutInfo.viewportEndOffset
            playNextExitProgress.snapTo(0f)
            playNextExitProgress.animateTo(
                targetValue = 1f,
                animationSpec = folmeSpring(damping = 0.9f, response = 0.38f),
            )
            moveDraftItem(index, targetIndex)
            currentOnMove(index, targetIndex)
            playNextExitProgress.snapTo(0f)
            withFrameNanos { }
            playNextExitKey = null
        }
    }

    val moveNext = rememberUpdatedState { index: Int, key: QueueSheetSlotKey ->
        moveAfterCurrent(index, key)
    }
    val itemCount = draftQueue.size
    OverlayBottomSheet(
        show = show,
        title = stringResource(R.string.playback_queue),
        insideMargin = DpSize(0.dp, 0.dp),
        startAction = {
            val queueNotEmpty = queue.isNotEmpty()
            Row(
                modifier = Modifier.padding(start = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BottomSheetHeaderButton(
                    onClick = onDismiss,
                    progressiveHeader = true,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Close1.toImageVector(),
                        modifier = Modifier.size(28.dp),
                        contentDescription = stringResource(R.string.close),
                        tint = MiuixTheme.colorScheme.onSurface,
                    )
                }
                // 清空队列移到左侧，紧挨关闭按钮；右侧只留「定位当前」与「倒序」。
                BottomSheetHeaderButton(
                    onClick = { showClearConfirm = true },
                    enabled = queueNotEmpty,
                    progressiveHeader = true,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                        modifier = Modifier.size(28.dp),
                        contentDescription = stringResource(R.string.clear_queue),
                        tint = if (queueNotEmpty) LocalContentColor.current
                        else MiuixTheme.colorScheme.disabledOnSurface,
                    )
                }
            }
        },
        endAction = {
            val currentTrackAvailable = displayedCurrentIndex in draftQueue.indices
            Row(
                modifier = Modifier.padding(end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BottomSheetHeaderButton(
                    onClick = {
                        if (displayedCurrentIndex in draftQueue.indices) {
                            val currentGroup = draftQueue.getOrNull(displayedCurrentIndex)?.partGroupKey
                            val nextExpanded = if (currentGroup != null) {
                                expandedGroups + currentGroup
                            } else {
                                expandedGroups
                            }
                            expandedGroups = nextExpanded
                            val rows = buildQueueDisplayRows(draftQueue, nextExpanded)
                            val rowIndex = rows.indexOfQueueIndex(displayedCurrentIndex)
                            if (rowIndex >= 0) {
                                queueCoroutineScope.launch {
                                    queueListState.animateScrollToItem(rowIndex, currentOffset)
                                }
                            }
                        }
                    },
                    enabled = currentTrackAvailable,
                    progressiveHeader = true,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_locate_current_track),
                        modifier = Modifier.size(28.dp),
                        contentDescription = stringResource(R.string.locate_current_track),
                        tint = if (currentTrackAvailable) LocalContentColor.current
                        else MiuixTheme.colorScheme.disabledOnSurface,
                    )
                }
                // 倒序播放：把后续队列反向排列。
                BottomSheetHeaderButton(
                    onClick = {
                        onReverseQueue()
                        draftSlots = null
                    },
                    enabled = queue.size > 1,
                    progressiveHeader = true,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Sort2.toImageVector(),
                        modifier = Modifier.size(28.dp),
                        contentDescription = stringResource(R.string.queue_reverse_order),
                        tint = if (queue.size > 1) LocalContentColor.current
                        else MiuixTheme.colorScheme.disabledOnSurface,
                    )
                }
            }
        },
        headerBottomContent = {
            QueueSheetPosition("${(displayedCurrentIndex + 1).coerceAtLeast(0)} / $itemCount")
        },
        enableWindowDim = true,
        onDismissRequest = onDismiss,
        onDismissFinished = { draftSlots = null },
        progressiveBlur = true,
        scrollOffset = {
            when {
                itemCount == 0 -> 0f
                queueListState.firstVisibleItemIndex > 0 -> Float.MAX_VALUE
                else -> queueListState.firstVisibleItemScrollOffset.toFloat()
            }
        },
    ) { headerPadding ->
        val queueReorderState = rememberReorderableLazyListState(
            lazyListState = queueListState,
            scrollThresholdPadding = headerPadding,
        ) { from, to ->
            val slots = activeSlots()
            // A drag callback can arrive before the layout reflects the last move.
            val fromIndex = slots.indexOfSlot(from.key, from.index)
            val toIndex = slots.indexOfSlot(to.key, to.index)
            moveDraftItem(fromIndex, toIndex)
        }
        LaunchedEffect(show, queue) {
            if (show && !queueReorderState.isAnyItemDragging && playNextExitKey == null) {
                draftSlots = null
            }
        }
        val listPadding = remember(headerPadding, queueListBottomPadding) {
            object : PaddingValues by headerPadding {
                override fun calculateBottomPadding() = queueListBottomPadding
            }
        }
        if (draftQueue.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(listPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.queue_empty),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        } else {
            val displayRows = buildQueueDisplayRows(draftQueue, expandedGroups)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(),
                state = queueListState,
                userScrollEnabled = !queueReorderState.isAnyItemDragging,
                contentPadding = listPadding,
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                items(
                    items = displayRows,
                    key = { row ->
                        when (row) {
                            is QueueDisplayRow.Single -> row.item.queueSlotKey()
                            is QueueDisplayRow.GroupChild -> row.item.queueSlotKey()
                            is QueueDisplayRow.GroupHeader ->
                                "queue-group:${row.groupKey}"
                        }
                    },
                ) { row ->
                    when (row) {
                        is QueueDisplayRow.GroupHeader -> {
                            val containsCurrent = displayedCurrentIndex in row.indexes
                            QueueGroupHeaderRow(
                                title = row.title,
                                artist = row.artist,
                                partCount = row.indexes.size,
                                artwork = row.artwork,
                                expanded = row.expanded,
                                highlighted = containsCurrent,
                                showExpand = containsCurrent,
                                onToggle = {
                                    expandedGroups = if (row.groupKey in expandedGroups) {
                                        expandedGroups - row.groupKey
                                    } else {
                                        expandedGroups + row.groupKey
                                    }
                                },
                            )
                        }
                        is QueueDisplayRow.Single, is QueueDisplayRow.GroupChild -> {
                            val index = if (row is QueueDisplayRow.Single) row.index else (row as QueueDisplayRow.GroupChild).index
                            val item = if (row is QueueDisplayRow.Single) row.item else (row as QueueDisplayRow.GroupChild).item
                            val isGroupChild = row is QueueDisplayRow.GroupChild
                            val slotKey = remember(item.mediaId, item.contentUri, item.sourceOrder) { item.queueSlotKey() }
                            val isCurrent = index == displayedCurrentIndex
                            val isPlayNextExiting = slotKey == playNextExitKey
                            val peerExitOffsetY = playNextExitIndex?.let { movingIndex ->
                                queuePlayNextPeerTranslation(
                                    itemIndex = index,
                                    movingIndex = movingIndex,
                                    currentIndex = displayedCurrentIndex,
                                    rowHeightPx = rowHeightPx,
                                    progress = 1f,
                                )
                            } ?: 0f
                            ReorderableItem(
                                state = queueReorderState,
                                key = slotKey,
                                animateItemModifier = if (playNextExitKey == null) {
                                    Modifier.animateItem(
                                        fadeInSpec = null,
                                        placementSpec = QueuePlacement,
                                        fadeOutSpec = null,
                                    )
                                } else {
                                    Modifier
                                },
                            ) { isDragging ->
                                val itemAid = if (isGroupChild) null else biliQueueAid(item)
                                // 只有当前播放的条目才显示展开按钮；其余条目不显示，
                                // 点击切换到该条目成为当前项后再按需探测并显示。
                                val showExpand = isCurrent && itemAid != null &&
                                    (biliPartCounts[itemAid] ?: 0) > 1
                                QueueSheetRow(
                                    item = item,
                                    highlighted = isCurrent || isDragging,
                                    showPlayNext = queueShowsPlayNextAction(index, displayedCurrentIndex, itemCount),
                                    beforeCurrent = index < displayedCurrentIndex,
                                    movingNext = playNextExitKey != null,
                                    indent = if (isGroupChild) 28.dp else 0.dp,
                                    showExpand = showExpand,
                                    onExpand = {
                                        biliQueuePartGroupKey(item)?.let { groupKey ->
                                            expandedGroups = expandedGroups + groupKey
                                        }
                                        onExpandPartGroup(index, item)
                                    },
                                    onPlayNext = { moveNext.value(index, slotKey) },
                                    onRemove = { onRemove(index) },
                                    onSelect = {
                                        if (!isGroupChild) onProbePartGroup(item)
                                        onJumpTo(index)
                                        // 点击后保持播放列表打开，方便继续切换/展开分P。
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .longPressDraggableHandle(
                                            enabled = !isGroupChild && playNextExitKey == null,
                                            onDragStarted = {
                                                hapticFeedback.performHapticFeedback(
                                                    HapticFeedbackType.LongPress,
                                                )
                                                draggedKey = slotKey
                                                dragStartIndex = activeSlots().indexOfSlot(slotKey, index)
                                            },
                                            onDragStopped = { finishDraggedItem(slotKey) },
                                        )
                                        .then(
                                            when {
                                                isPlayNextExiting -> Modifier
                                                    .zIndex(1f)
                                                    .graphicsLayer {
                                                        val progress = playNextExitProgress.value
                                                        translationY = playNextExitTranslationY * progress
                                                        alpha = queueOffscreenExitAlpha(
                                                            itemIndex = index,
                                                            currentIndex = displayedCurrentIndex,
                                                            itemOffsetPx = playNextExitItemOffsetPx,
                                                            itemSizePx = playNextExitItemSizePx,
                                                            translationY = translationY,
                                                            viewportStartPx = playNextExitViewportStartPx,
                                                            viewportEndPx = playNextExitViewportEndPx,
                                                        )
                                                    }
                                                peerExitOffsetY != 0f -> Modifier.graphicsLayer {
                                                    translationY = peerExitOffsetY * playNextExitProgress.value
                                                }
                                                else -> Modifier
                                            }
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    OverlayDialog(
        show = show && showClearConfirm,
        title = stringResource(R.string.clear_queue_confirm_title),
        summary = stringResource(R.string.clear_queue_confirm_message),
        enableWindowDim = true,
        onDismissRequest = { showClearConfirm = false },
    ) {
        OverlayDialogActions(
            dismissText = stringResource(R.string.clear_queue_confirm_cancel),
            confirmText = stringResource(R.string.clear_queue_confirm_confirm),
            onDismiss = { showClearConfirm = false },
            onConfirm = {
                showClearConfirm = false
                onClear()
                onDismiss()
            },
            confirmRole = GlassDialogButtonRole.Destructive,
        )
    }
}

@Composable
private fun QueueGroupHeaderRow(
    title: String,
    artist: String?,
    partCount: Int,
    artwork: PlaybackQueueItem,
    expanded: Boolean,
    highlighted: Boolean,
    showExpand: Boolean,
    onToggle: () -> Unit,
) {
    BasicComponent(
        modifier = Modifier.fillMaxWidth(),
        holdDownState = highlighted,
        insideMargin = QueueRowPadding,
        onClick = onToggle,
        startAction = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrackArtwork(
                    contentUri = artwork.contentUri,
                    dateModifiedEpochSeconds = artwork.dateModifiedEpochSeconds,
                    fileSizeBytes = artwork.fileSizeBytes,
                    size = QueueArtworkSize,
                    cornerRadius = QueueArtworkCornerRadius,
                )
                Spacer(Modifier.width(4.dp))
            }
        },
        endActions = {
            // 与普通条目一致：只有当前正在播放的分组才显示展开/收起按钮。
            if (showExpand) {
                Icon(
                    imageVector = if (expanded) {
                        MiuixIcons.Symbol.ExpandLess.toImageVector()
                    } else {
                        MiuixIcons.Symbol.ExpandMore1.toImageVector()
                    },
                    contentDescription = if (expanded) "收起分P" else "展开分P",
                    modifier = Modifier.size(24.dp).padding(end = 4.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.headline2,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = buildString {
                append("$partCount 个分P")
                val name = displayArtistName(artist)
                if (!name.isNullOrBlank()) append(" · $name")
            }
            Text(
                text = subtitle,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QueueSheetRow(
    item: PlaybackQueueItem,
    highlighted: Boolean,
    showPlayNext: Boolean,
    beforeCurrent: Boolean,
    movingNext: Boolean,
    indent: Dp = 0.dp,
    showExpand: Boolean = false,
    onExpand: () -> Unit = {},
    onPlayNext: () -> Unit,
    onRemove: () -> Unit,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BasicComponent(
        modifier = modifier,
        holdDownState = highlighted,
        insideMargin = QueueRowPadding,
        onClick = onSelect,
        startAction = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (indent > 0.dp) Spacer(Modifier.width(indent))
                TrackArtwork(
                    contentUri = item.contentUri,
                    dateModifiedEpochSeconds = item.dateModifiedEpochSeconds,
                    fileSizeBytes = item.fileSizeBytes,
                    size = QueueArtworkSize,
                    cornerRadius = QueueArtworkCornerRadius,
                )
                Spacer(Modifier.width(4.dp))
            }
        },
        endActions = {
            if (showExpand) {
                IconButton(
                    onClick = onExpand,
                    minWidth = 36.dp,
                    minHeight = 36.dp,
                    glassEnabled = false,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.ExpandMore1.toImageVector(),
                        contentDescription = "展开分P",
                        modifier = Modifier.size(22.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            AnimatedVisibility(visible = showPlayNext, enter = QueueActionEnter, exit = QueueActionExit) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onPlayNext,
                        minWidth = GlassBottomSheetDefaults.ButtonSize,
                        glassEnabled = false,
                        enabled = showPlayNext && !movingNext,
                    ) {
                        Icon(
                            painter = painterResource(
                                if (beforeCurrent) R.drawable.ic_queue_play_next_end
                                else R.drawable.ic_queue_play_next_start,
                            ),
                            contentDescription = stringResource(R.string.move_after_current),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
            }
            IconButton(
                onClick = onRemove,
                minWidth = GlassBottomSheetDefaults.ButtonSize,
                glassEnabled = false,
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Remove2.toImageVector(),
                    contentDescription = stringResource(R.string.remove_from_queue),
                    modifier = Modifier.size(24.dp),
                )
            }
        },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                style = MiuixTheme.textStyles.headline2,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = remember(item.artist) { displayArtistName(item.artist) }
                    ?: stringResource(R.string.music_unknown_artist),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
