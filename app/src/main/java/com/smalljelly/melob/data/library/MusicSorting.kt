package com.smalljelly.melob.data.library

import com.smalljelly.melob.model.MusicTrack
import java.util.Locale

enum class MusicSortField {
    TITLE,
    DATE_ADDED,
    FILE_NAME,
    FILE_SIZE,
    DURATION,
    // Keep this appended so persisted ordinal values from older versions remain stable.
    ARTIST,
}

data class MusicSortConfig(
    val field: MusicSortField = MusicSortField.TITLE,
    val descending: Boolean = false,
)

internal fun MusicTrack.songListTitle(showFileName: Boolean): String? =
    if (showFileName) fileName?.takeIf { it.isNotBlank() } ?: title else title

data class SongSearchFields(
    val showFileName: Boolean = false,
    val unknownTitle: String? = null,
) {
    internal fun match(track: MusicTrack, query: String): SearchMatch {
        val title = searchMatch(track.songListTitle(showFileName) ?: unknownTitle, query)
        if (title == SearchMatch.EXACT) return title
        val artist = searchMatch(track.artist, query)
        if (artist == SearchMatch.EXACT) return artist
        return maxOf(title, artist, searchMatch(track.album, query))
    }
}

internal fun filterMusicTracks(
    tracks: List<MusicTrack>,
    query: String,
    fields: SongSearchFields = SongSearchFields(),
): List<MusicTrack> = tracks.rankSearchResults(query, fields::match)

internal enum class SearchMatch {
    NONE,
    SUBSTRING,
    WORD_START,
    PREFIX,
    EXACT,
}

internal fun searchMatch(text: String?, query: String): SearchMatch {
    if (text == null) return SearchMatch.NONE
    var index = text.indexOf(query, ignoreCase = true)
    if (index < 0) return SearchMatch.NONE
    if (text.length == query.length) return SearchMatch.EXACT
    if (index == 0) return SearchMatch.PREFIX
    while (index > 0) {
        if (text[index].isUpperCase() || !text[index - 1].isLetterOrDigit()) {
            return SearchMatch.WORD_START
        }
        index = text.indexOf(query, startIndex = index + 1, ignoreCase = true)
    }
    return SearchMatch.SUBSTRING
}

/**
 * 把查询切成关键词：任意空白（含制表符、换行、全角空格）分隔，丢弃空串与重复项。
 *
 * 之前整串查询被当成一个连续子串，输入「周杰伦 夜曲」时连一个字符都命中不了。
 */
internal fun searchTokens(query: String): List<String> {
    if (query.isBlank()) return emptyList()
    val tokens = ArrayList<String>(4)
    val current = StringBuilder()
    for (ch in query) {
        if (ch.isWhitespace()) {
            if (current.isNotEmpty()) {
                tokens += current.toString()
                current.setLength(0)
            }
        } else {
            current.append(ch)
        }
    }
    if (current.isNotEmpty()) tokens += current.toString()
    return if (tokens.size <= 1) tokens else tokens.distinct()
}

/**
 * 按匹配质量分档返回命中的条目。
 *
 * 单个关键词时就是原来的连续子串匹配，行为完全不变；多个关键词时要求**每个**都命中
 * （可以分别落在标题 / 艺术家 / 专辑等不同字段里），整体取其中最差的一档，
 * 而「整串连续出现」仍然算更好的结果。
 */
internal inline fun <T> List<T>.rankSearchResults(
    query: String,
    match: (T, String) -> SearchMatch,
): List<T> {
    val keyword = query.trim()
    if (keyword.isEmpty()) return this
    val tokens = searchTokens(keyword)
    val results = List(SearchMatch.entries.size) { mutableListOf<T>() }
    for (item in this) {
        // 整串连续命中优先；否则逐词匹配，缺任意一个关键词就整条落选。
        var rank = match(item, keyword)
        if (tokens.size > 1) {
            var tokenRank = SearchMatch.EXACT
            var matchesAllTokens = true
            for (token in tokens) {
                val current = match(item, token)
                if (current == SearchMatch.NONE) {
                    matchesAllTokens = false
                    break
                }
                if (current < tokenRank) tokenRank = current
            }
            if (!matchesAllTokens) continue
            if (tokenRank > rank) rank = tokenRank
        }
        if (rank != SearchMatch.NONE) results[rank.ordinal].add(item)
    }
    val count = results.sumOf { it.size }
    if (count == 0) return emptyList()
    results.firstOrNull { it.size == count }?.let { return it }
    return buildList(count) {
        for (rank in SearchMatch.EXACT.ordinal downTo SearchMatch.SUBSTRING.ordinal) {
            addAll(results[rank])
        }
    }
}

internal fun sortMusicTracks(
    tracks: List<MusicTrack>,
    config: MusicSortConfig,
): List<MusicTrack> = tracks.sortedWith(musicTrackComparator(config))

internal fun musicTrackComparator(config: MusicSortConfig): Comparator<MusicTrack> {
    val comparator = when (config.field) {
        MusicSortField.TITLE -> compareBy<MusicTrack>(MusicTrack::titleSortKey)
            .thenBy(MusicTrack::id)

        MusicSortField.ARTIST -> {
            val keys = HashMap<String?, String>()
            compareBy<MusicTrack> { track ->
                keys.getOrPut(track.artist) { createMusicSortKeys(track.artist).value }
            }
                .thenBy(MusicTrack::titleSortKey)
                .thenBy(MusicTrack::id)
        }

        MusicSortField.DATE_ADDED -> compareBy<MusicTrack>(MusicTrack::dateAddedEpochSeconds)
            .thenBy(MusicTrack::titleSortKey)
            .thenBy(MusicTrack::id)

        MusicSortField.FILE_NAME -> compareBy<MusicTrack> {
            it.fileName?.uppercase(Locale.ROOT).orEmpty()
        }
            .thenBy(MusicTrack::titleSortKey)
            .thenBy(MusicTrack::id)

        MusicSortField.FILE_SIZE -> compareBy<MusicTrack>(MusicTrack::fileSizeBytes)
            .thenBy(MusicTrack::titleSortKey)
            .thenBy(MusicTrack::id)

        MusicSortField.DURATION -> compareBy<MusicTrack>(MusicTrack::durationMs)
            .thenBy(MusicTrack::titleSortKey)
            .thenBy(MusicTrack::id)
    }

    return if (config.descending) {
        Comparator<MusicTrack> { first, second -> comparator.compare(second, first) }
    } else {
        comparator
    }
}
