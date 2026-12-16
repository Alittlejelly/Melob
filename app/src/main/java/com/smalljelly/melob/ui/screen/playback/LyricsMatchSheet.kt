package com.smalljelly.melob.ui.screen.playback

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.smalljelly.melob.R
import com.smalljelly.melob.data.lyrics.LyricCandidate
import com.smalljelly.melob.model.LyricsUiState
import com.smalljelly.melob.ui.component.OverlayBottomSheet
import com.smalljelly.melob.ui.component.bottomSheetCardColor
import com.smalljelly.melob.ui.component.overScrollVertical
import kotlin.math.abs
import com.smalljelly.melob.ui.component.PageCard as Card
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 手动匹配歌词。结构自上而下：搜索框 → 当前曲目（标题 + 副标题）→ 候选列表 → 恢复自动匹配按钮。
 */
@Composable
internal fun LyricsMatchSheet(
    show: Boolean,
    title: String,
    artist: String,
    durationMs: Long,
    lyrics: LyricsUiState,
    candidates: List<LyricCandidate>,
    loading: Boolean,
    onSearch: (String) -> Unit,
    onSelect: (LyricCandidate) -> Unit,
    onClearOverride: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!show) return
    val scrollState = rememberScrollState()
    val bottomPadding = WindowInsets.navigationBars
        .asPaddingValues()
        .calculateBottomPadding()
    // 卡片颜色与「歌词设置」面板保持一致。
    val cardColor = bottomSheetCardColor()
    var query by remember(title, artist) { mutableStateOf("") }
    var autoSearchedFor by remember(title, artist) { mutableStateOf<String?>(null) }

    // 打开面板时用「标题 + 歌手」预填并自动搜一次。
    LaunchedEffect(show, title, artist) {
        if (!show) return@LaunchedEffect
        val initial = listOfNotNull(
            title.takeIf(String::isNotBlank),
            artist.takeIf(String::isNotBlank),
        ).joinToString(" ")
        if (initial.isBlank() || autoSearchedFor == initial) return@LaunchedEffect
        autoSearchedFor = initial
        query = initial
        onSearch(initial)
    }

    OverlayBottomSheet(
        show = show,
        modifier = modifier,
        title = stringResource(R.string.lyrics_match_title),
        enableWindowDim = true,
        onDismissRequest = onDismiss,
        progressiveBlur = true,
        scrollOffset = { scrollState.value.toFloat() },
    ) { headerPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .overScrollVertical(isEnabled = { scrollState.maxValue > 0 })
                .verticalScroll(scrollState, overscrollEffect = null)
                .padding(headerPadding)
                .padding(bottom = bottomPadding + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 搜索框：大圆角 + 与下面卡片相同的底色。
            TextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                colors = TextFieldDefaults.textFieldColors(
                    backgroundColor = cardColor,
                    labelColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                ),
                label = stringResource(R.string.lyrics_match_search_hint),
                // 有内容时不要再把提示词浮在上方：只在空输入时作为占位符显示。
                useLabelAsPlaceholder = true,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { if (query.isNotBlank()) onSearch(query.trim()) },
                ),
            )

            // 当前曲目：标题 + 第二行（歌手 / 时长）
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(color = cardColor),
                usePageMaterial = false,
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(
                        text = title.ifBlank { stringResource(R.string.music_unknown_title) },
                        style = MiuixTheme.textStyles.body1,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            if (artist.isNotBlank()) append(artist)
                            if (durationMs > 0L) {
                                if (isNotEmpty()) append(" / ")
                                append(formatLyricCandidateDuration(durationMs))
                            }
                        }.ifBlank { stringResource(R.string.lyrics_match_current) },
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 候选列表
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(color = cardColor),
                usePageMaterial = false,
            ) {
                Column(Modifier.fillMaxWidth()) {
                    val status = when {
                        loading -> stringResource(R.string.lyrics_match_searching)
                        candidates.isEmpty() -> stringResource(R.string.lyrics_match_empty)
                        else -> stringResource(R.string.lyrics_match_count, candidates.size)
                    }
                    Text(
                        text = status,
                        modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    if (loading) {
                        Box(
                            Modifier.fillMaxWidth().padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            InfiniteProgressIndicator()
                        }
                    }
                    candidates.forEachIndexed { index, candidate ->
                        if (index > 0) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                            )
                        }
                        LyricCandidateRow(
                            candidate = candidate,
                            targetDurationMs = durationMs,
                            onClick = { onSelect(candidate) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }

            // 底部：恢复自动匹配
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onClearOverride,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColorsPrimary(),
                enabled = lyrics is LyricsUiState.Available,
            ) {
                Text(stringResource(R.string.lyrics_match_clear))
            }
        }
    }
}

@Composable
private fun LyricCandidateRow(
    candidate: LyricCandidate,
    targetDurationMs: Long,
    onClick: () -> Unit,
) {
    val driftSeconds = if (targetDurationMs > 0L && candidate.durationMs > 0L) {
        abs(candidate.durationMs - targetDurationMs) / 1000L
    } else null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = candidate.title,
                style = MiuixTheme.textStyles.body1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOf(candidate.source, candidate.artist)
                    .filter(String::isNotBlank)
                    .joinToString(" / "),
                modifier = Modifier.padding(top = 2.dp),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (candidate.durationMs > 0L) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = formatLyricCandidateDuration(candidate.durationMs) +
                    if (driftSeconds != null && driftSeconds > 0L) " (±${driftSeconds}s)" else "",
                style = MiuixTheme.textStyles.footnote1,
                color = if (driftSeconds != null && driftSeconds <= 3L) {
                    MiuixTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
            )
        }
    }
}

private fun formatLyricCandidateDuration(durationMs: Long): String {
    val total = durationMs.coerceAtLeast(0L) / 1000L
    return "%d:%02d".format(total / 60L, total % 60L)
}
