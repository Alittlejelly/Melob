package com.smalljelly.melob.data.bili

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.ConcurrentHashMap

/**
 * 播放队列只稳定携带 mediaId（bili_aid_cid），但播放页需要知道 UP 主是谁，
 * 才能让点击名字跳到个人主页。这里维护 mediaId -> mid 的映射，
 * 在队列构造 / 从快照恢复 / MediaItem 反投影时登记。
 *
 * 播放快照会持久化 mid，重开应用恢复队列时也会重新登记，因此跳转不依赖当前内存状态。
 */
object BiliUploaderMids {
    private val mids = ConcurrentHashMap<String, Long>()

    /** 登记变化计数：界面读它可以感知"mid 刚刚到达"，无需重新播放。 */
    var revision by mutableIntStateOf(0)
        private set

    fun register(mediaId: String, mid: Long) {
        if (mediaId.isBlank() || mid <= 0L) return
        val previous = mids.put(mediaId, mid)
        if (previous != mid) revision++
    }

    fun midFor(mediaId: String): Long? = mids[mediaId]?.takeIf { it > 0L }

    fun clear() {
        mids.clear()
        revision++
    }
}
