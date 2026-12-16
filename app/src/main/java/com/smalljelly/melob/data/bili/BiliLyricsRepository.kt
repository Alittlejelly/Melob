package com.smalljelly.melob.data.bili

import com.smalljelly.melob.data.lyrics.LyricsParser
import com.smalljelly.melob.data.lyrics.OnlineLyrics
import com.smalljelly.melob.data.repository.LyricsRequest
import com.smalljelly.melob.model.LyricsDocument
import com.smalljelly.melob.model.LyricsSource
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException

/**
 * B 站条目没有本地音频文件，歌词来源和本地曲目完全不同：
 *
 * 1. 视频自带的 CC 字幕（x/player/v2）——UP 主上传的逐句时间轴，最准确；
 * 2. 网易云同名歌曲的 LRC——多数音乐视频没有字幕，用标题匹配兜底。
 *
 * 参考 MeiloB 的做法：本地文件优先，取不到再联网。这里反过来，因为 B 站视频本身就没有文件。
 */
class BiliLyricsRepository(private val biliRepository: BiliRepository) {
    private val cache = ConcurrentHashMap<String, LyricsDocument>()
    /** 确认取不到歌词的 key，避免切歌来回时反复请求接口。 */
    private val emptyKeys = ConcurrentHashMap.newKeySet<String>()

    suspend fun load(request: LyricsRequest): LyricsDocument? {
        val cacheKey = "${request.mediaId}@${request.refreshRevision}"
        cache[cacheKey]?.let { return it }
        if (cacheKey in emptyKeys) return null
        val (aid, _, cid) = parseBiliMediaId(request.mediaId)
            ?: parseBiliMediaId(request.contentUri)
            ?: return null
        val document = loadSubtitles(aid, cid, request.durationMs)
            ?: loadNetease(request)
        if (document != null) cache[cacheKey] = document else emptyKeys += cacheKey
        return document
    }

    /** 优先挑中文人工字幕，其次日文，最后 AI 字幕。 */
    private suspend fun loadSubtitles(aid: Long, cid: Long, durationMs: Long): LyricsDocument? {
        val subtitles = try {
            biliRepository.subtitles(aid, cid)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            return null
        }
        if (subtitles.isEmpty()) return null
        val ordered = subtitles.sortedBy(::subtitlePriority)
        for (subtitle in ordered) {
            val url = subtitle.subtitleUrl ?: continue
            val text = try {
                biliRepository.fetchText(secureBiliUrl(url))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            } ?: continue
            parseSubtitle(text)?.let { lrc ->
                LyricsParser.parse(lrc, LyricsSource.SIDECAR, durationMs = durationMs)?.let { return it }
            }
        }
        return null
    }

    private suspend fun loadNetease(request: LyricsRequest): LyricsDocument? = try {
        OnlineLyrics.searchLrc(
            title = request.title.orEmpty(),
            artist = request.artist,
            durationMs = request.durationMs,
        )?.let { lrc -> LyricsParser.parse(lrc, LyricsSource.SIDECAR, durationMs = request.durationMs) }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        null
    }

    private fun subtitlePriority(subtitle: BiliSubtitle): Int {
        val language = subtitle.lan.orEmpty().lowercase(Locale.ROOT)
        val isAi = subtitle.aiType != 0 || language.startsWith("ai-")
        return when {
            isAi -> 100
            language.startsWith("zh") -> 0
            language.startsWith("ja") -> 1
            language.startsWith("en") -> 2
            else -> 10
        }
    }

    /** B 站字幕 JSON -> LRC 文本，交给统一的 LyricsParser 解析。 */
    private fun parseSubtitle(json: String): String? {
        val file = runCatching {
            com.google.gson.Gson().fromJson(json, BiliSubtitleFile::class.java)
        }.getOrNull() ?: return null
        val lines = file.body.orEmpty().filter { !it.content.isNullOrBlank() }
        if (lines.isEmpty()) return null
        return buildString {
            lines.forEach { line ->
                val text = line.content!!.trim()
                if (text.isEmpty()) return@forEach
                append('[').append(formatTimestamp(line.from)).append(']').append(text).append('\n')
            }
        }.takeIf(String::isNotBlank)
    }

    private fun formatTimestamp(seconds: Double): String {
        val totalMs = (seconds.coerceAtLeast(0.0) * 1000.0).toLong()
        val minutes = totalMs / 60_000L
        val secs = totalMs % 60_000L / 1000L
        val centis = totalMs % 1000L / 10L
        return String.format(Locale.ROOT, "%02d:%02d.%02d", minutes, secs, centis)
    }
}