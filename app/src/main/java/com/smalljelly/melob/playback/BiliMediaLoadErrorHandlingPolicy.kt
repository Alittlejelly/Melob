package com.smalljelly.melob.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import android.util.Log

/**
 * 直播源（B 站）的媒体地址带时效签名，重试会重新走一遍 [androidx.media3.datasource.ResolvingDataSource]，
 * 拿到新地址。参考 MeiloB 的 MusicLoadErrorHandlingPolicy：默认策略对解析失败不重试，
 * 一次网络抖动或签名过期就会让整首歌直接报错。
 */
@OptIn(UnstableApi::class)
internal class BiliMediaLoadErrorHandlingPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val exception = loadErrorInfo.exception
        if (exception is HttpDataSource.InvalidResponseCodeException) {
            Log.w(
                "MeloxBiliMedia",
                "HTTP ${exception.responseCode} for ${exception.dataSpec.uri}",
                exception,
            )
            // 404 说明稿件确实不在了，重试没有意义。
            if (exception.responseCode == 404) return C.TIME_UNSET
        }
        return super.getRetryDelayMsFor(loadErrorInfo)
    }

    override fun getMinimumLoadableRetryCount(dataType: Int): Int =
        maxOf(super.getMinimumLoadableRetryCount(dataType), MEDIA_RETRY_COUNT)

    private companion object {
        /** 地址重新解析后通常能成功，给 3 次机会足以跨过一次抖动。 */
        const val MEDIA_RETRY_COUNT = 3
    }
}