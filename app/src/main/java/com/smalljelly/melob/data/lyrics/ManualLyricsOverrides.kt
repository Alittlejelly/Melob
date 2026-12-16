package com.smalljelly.melob.data.lyrics

import com.smalljelly.melob.model.LyricsDocument
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 手动匹配的歌词（参考 MeiloB 的 LyricManager 手动选源）：用户在歌词调整页选中一条候选后，
 * 该文档直接覆盖自动匹配结果，直到切歌或手动清除。
 *
 * [revision] 参与歌词请求的 key，覆盖改变时订阅方能重新解析一次，不用等切歌。
 */
internal object ManualLyricsOverrides {
    private val documents = ConcurrentHashMap<String, LyricsDocument>()
    private val mutableRevision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = mutableRevision.asStateFlow()

    fun documentFor(mediaId: String): LyricsDocument? = documents[mediaId]

    fun put(mediaId: String, document: LyricsDocument) {
        if (mediaId.isBlank()) return
        documents[mediaId] = document
        mutableRevision.value += 1
    }

    fun clear(mediaId: String) {
        if (documents.remove(mediaId) != null) mutableRevision.value += 1
    }
}