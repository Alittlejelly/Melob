package com.smalljelly.melob.ui.component.bili

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * B 站封面加载：项目内没有图片加载库，这里用已有的 OkHttp + 内存 LruCache
 * 做一个够用的实现（封面尺寸小、一屏几十张，按目标宽度解码即可）。
 */
internal object BiliCoverLoader {
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val cache by lazy {
        val maxBytes = (Runtime.getRuntime().maxMemory() / 8).toInt().coerceAtLeast(8 * 1024 * 1024)
        object : LruCache<String, Bitmap>(maxBytes) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }
    }

    /**
     * 同一张图并发请求时共享同一个 Deferred。
     *
     * 之前是「已在飞就直接返回 cache.get(key)」——那一刻缓存必然是空的，
     * 调用方拿到 null 后 LaunchedEffect 的 key 不变、不会重试，封面就永久空白。
     */
    private val inflight = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<Bitmap?>>()

    suspend fun load(url: String, decodeWidth: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        val key = "$url@$decodeWidth"
        cache.get(key)?.let { return@withContext it }
        val deferred = inflight.computeIfAbsent(key) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).async(start = CoroutineStart.LAZY) {
                fetch(key, url, decodeWidth)
            }
        }
        try {
            deferred.await()
        } finally {
            // 只有创建者负责清理；await 结束（成功/失败/取消）后允许后续重新请求。
            inflight.remove(key, deferred)
        }
    }

    private suspend fun fetch(key: String, url: String, decodeWidth: Int): Bitmap? = try {
            val request = Request.Builder()
                .url(url)
                // B 站图床（hdslb）同样需要 Referer。
                .header("Referer", "https://www.bilibili.com/")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36")
                .build()
            val bytes = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.bytes()
            } ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSizeFor(bounds.outWidth, decodeWidth)
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.also { cache.put(key, it) }
        } catch (_: Exception) {
            null
        }

    private fun sampleSizeFor(sourceWidth: Int, targetWidth: Int): Int {
        if (sourceWidth <= 0 || targetWidth <= 0) return 1
        var sample = 1
        while (sourceWidth / (sample * 2) >= targetWidth) sample *= 2
        return sample
    }
}

/** 网络封面图：加载完成前显示占位底色，失败保持占位。 */
@Composable
internal fun BiliCoverImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    width: Dp = 130.dp,
) {
    val decodeWidth = with(androidx.compose.ui.platform.LocalDensity.current) { width.toPx() }
        .toInt().coerceIn(64, 720)
    var bitmap by remember(url, decodeWidth) { mutableStateOf<ImageBitmap?>(null) }
    androidx.compose.runtime.LaunchedEffect(url, decodeWidth) {
        bitmap = BiliCoverLoader.load(url, decodeWidth)?.asImageBitmap()
    }
    Box(modifier.background(Color.Black.copy(alpha = 0.06f))) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}
