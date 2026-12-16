package com.smalljelly.melob.data.bili

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * B 站条目的封面是网络地址，而播放队列只稳定携带 mediaId（bili_aid_cid）。
 * 这里维护 mediaId -> 封面地址 的映射：播放队列构造或从快照恢复时登记，
 * 封面加载器再按 mediaId 取回地址并下载，UI 层不需要知道封面来自网络。
 */
object BiliArtworkUrls {
    private val urls = ConcurrentHashMap<String, String>()

    /**
     * 已登记的封面地址数量。封面标签页可能在地址登记之前就请求了解码（此刻只能失败），
     * Compose 读这个值即可在地址到达后自动重试一次，而不是一直停在占位图。
     */
    var registrationRevision by mutableIntStateOf(0)
        private set

    fun register(mediaId: String, url: String?) {
        val normalized = url?.trim().orEmpty()
        if (mediaId.isBlank() || normalized.isEmpty()) return
        val resolved = secureBiliUrl(normalized)
        val previous = urls.put(mediaId, resolved)
        if (previous != resolved) registrationRevision++
    }

    fun urlFor(mediaId: String): String? = urls[mediaId]

    fun clear() {
        urls.clear()
        registrationRevision++
    }
}

private val biliArtworkClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
}

private const val BILI_ARTWORK_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

private const val BILI_ARTWORK_MAX_BYTES = 8L * 1024L * 1024L

/**
 * 按目标尺寸采样解码 B 站封面。B 站图床（hdslb）要求 Referer，
 * 与播放服务里下载通知栏封面的方式保持一致。
 */
internal fun downloadBiliArtwork(url: String, targetSizePx: Int): Bitmap? {
    if (url.isBlank()) return null
    val bytes = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("Referer", "https://www.bilibili.com/")
            .header("User-Agent", BILI_ARTWORK_USER_AGENT)
            .build()
        biliArtworkClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            if (body.contentLength() > BILI_ARTWORK_MAX_BYTES) return null
            body.bytes()
        }
    }.getOrNull() ?: return null
    if (bytes.isEmpty()) return null

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val boundedTarget = targetSizePx.coerceAtLeast(1)
    var sampleSize = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= boundedTarget) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inScaled = false
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}