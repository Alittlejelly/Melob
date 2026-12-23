package com.smalljelly.melob.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.smalljelly.melob.data.bili.BILI_ID_PREFIX
import com.smalljelly.melob.data.bili.BILI_EXTRA_UPLOADER_MID
import com.smalljelly.melob.data.bili.BiliArtworkUrls
import com.smalljelly.melob.data.library.AudioPropertiesReader
import com.smalljelly.melob.R
import com.smalljelly.melob.model.MusicTrack
import com.smalljelly.melob.model.PlaybackQueueItem
import com.smalljelly.melob.model.PlaybackMode

private const val EXTRA_TRACK_ID = "com.smalljelly.melob.TRACK_ID"
private const val EXTRA_CONTENT_URI = "com.smalljelly.melob.CONTENT_URI"
private const val EXTRA_DURATION = "com.smalljelly.melob.DURATION"
private const val EXTRA_DATE_MODIFIED = "com.smalljelly.melob.DATE_MODIFIED"
private const val EXTRA_FILE_SIZE = "com.smalljelly.melob.FILE_SIZE"
private const val EXTRA_SOURCE_ORDER = "com.smalljelly.melob.SOURCE_ORDER"
private const val EXTRA_PLAYBACK_MODE = "com.smalljelly.melob.PLAYBACK_MODE"
const val EXTRA_PART_GROUP_KEY = "com.smalljelly.melob.PART_GROUP_KEY"
const val EXTRA_PART_GROUP_TITLE = "com.smalljelly.melob.PART_GROUP_TITLE"

internal fun PlaybackQueueItem.withPlaybackMode(mode: PlaybackMode): PlaybackQueueItem =
    if (mode == playbackMode) this else copy(playbackMode = mode)

internal fun MusicTrack.toPlaybackQueueItem(
    context: Context,
    sourceOrder: Double = 0.0,
    playbackMode: PlaybackMode = PlaybackMode.ORDER,
): PlaybackQueueItem =
    PlaybackQueueItem(
        mediaId = id.toString(),
        trackId = id,
        contentUri = contentUri,
        title = title ?: context.getString(R.string.music_unknown_title),
        artist = artist,
        album = album,
        durationMs = durationMs,
        dateModifiedEpochSeconds = dateModifiedEpochSeconds,
        fileSizeBytes = fileSizeBytes,
        sourceOrder = sourceOrder,
        playbackMode = playbackMode,
    )

internal fun Uri.toExternalPlaybackQueueItem(context: Context): PlaybackQueueItem {
    val mediaStoreMetadata = context.queryExternalAudioMetadata(this)
    val tagMetadata = AudioPropertiesReader(context.contentResolver).read(toString())
    val fallbackName = lastPathSegment
        ?.substringAfterLast('/')
        ?.takeIf(String::isNotBlank)
    return PlaybackQueueItem(
        mediaId = "external:$this",
        trackId = null,
        contentUri = toString(),
        title = tagMetadata?.title
            ?: mediaStoreMetadata?.title
            ?: mediaStoreMetadata?.displayName?.substringBeforeLast('.', mediaStoreMetadata.displayName)
            ?: fallbackName
            ?: context.getString(R.string.music_unknown_title),
        artist = tagMetadata?.artist ?: mediaStoreMetadata?.artist,
        album = tagMetadata?.album ?: mediaStoreMetadata?.album,
        durationMs = tagMetadata?.durationMs ?: mediaStoreMetadata?.durationMs ?: 0L,
        dateModifiedEpochSeconds = mediaStoreMetadata?.dateModifiedEpochSeconds ?: 0L,
        fileSizeBytes = mediaStoreMetadata?.fileSizeBytes ?: 0L,
        sourceOrder = 0.0,
        playbackMode = PlaybackMode.ORDER,
    )
}

private data class ExternalAudioMetadata(
    val displayName: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val dateModifiedEpochSeconds: Long,
    val fileSizeBytes: Long,
)

private fun Context.queryExternalAudioMetadata(uri: Uri): ExternalAudioMetadata? {
    val richProjection = arrayOf(
        OpenableColumns.DISPLAY_NAME,
        OpenableColumns.SIZE,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.DATE_MODIFIED,
    )
    runCatching {
        contentResolver.query(uri, richProjection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            ExternalAudioMetadata(
                displayName = cursor.stringOrNull(OpenableColumns.DISPLAY_NAME),
                title = cursor.stringOrNull(MediaStore.Audio.Media.TITLE),
                artist = cursor.stringOrNull(MediaStore.Audio.Media.ARTIST),
                album = cursor.stringOrNull(MediaStore.Audio.Media.ALBUM),
                durationMs = cursor.longOrZero(MediaStore.Audio.Media.DURATION),
                dateModifiedEpochSeconds = cursor.longOrZero(MediaStore.Audio.Media.DATE_MODIFIED),
                fileSizeBytes = cursor.longOrZero(OpenableColumns.SIZE),
            )
        }
    }.getOrNull()?.let { return it }

    return runCatching {
        contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            ExternalAudioMetadata(
                displayName = cursor.stringOrNull(OpenableColumns.DISPLAY_NAME),
                title = null,
                artist = null,
                album = null,
                durationMs = 0L,
                dateModifiedEpochSeconds = 0L,
                fileSizeBytes = cursor.longOrZero(OpenableColumns.SIZE),
            )
        }
    }.getOrNull()
}

private fun android.database.Cursor.stringOrNull(columnName: String): String? {
    val columnIndex = getColumnIndex(columnName)
    return if (columnIndex >= 0 && !isNull(columnIndex)) {
        getString(columnIndex)
            ?.trim()
            ?.takeUnless { it.isEmpty() || it == MediaStore.UNKNOWN_STRING }
    } else {
        null
    }
}

private fun android.database.Cursor.longOrZero(columnName: String): Long {
    val columnIndex = getColumnIndex(columnName)
    return if (columnIndex >= 0 && !isNull(columnIndex)) {
        getLong(columnIndex).coerceAtLeast(0L)
    } else {
        0L
    }
}

internal fun PlaybackQueueItem.toMediaItem(): MediaItem {
    val extras = Bundle().apply {
        trackId?.let { putLong(EXTRA_TRACK_ID, it) }
        putString(EXTRA_CONTENT_URI, contentUri)
        putLong(EXTRA_DURATION, durationMs)
        putLong(EXTRA_DATE_MODIFIED, dateModifiedEpochSeconds)
        putLong(EXTRA_FILE_SIZE, fileSizeBytes)
        putDouble(EXTRA_SOURCE_ORDER, sourceOrder)
        putInt(EXTRA_PLAYBACK_MODE, playbackMode.ordinal)
        // UP 主 mid 跟着 MediaItem 走，队列反投影时才能还原（播放页点名字要它）。
        uploaderMid?.takeIf { it > 0L }?.let { putLong(BILI_EXTRA_UPLOADER_MID, it) }
        partGroupKey?.let { putString(EXTRA_PART_GROUP_KEY, it) }
        partGroupTitle?.let { putString(EXTRA_PART_GROUP_TITLE, it) }
    }
    // Streamed Bilibili items keep their cover address on the metadata so both the notification
    // artwork download and the restored queue projection can find it.
    if (contentUri.startsWith(BILI_ID_PREFIX)) BiliArtworkUrls.register(contentUri, artworkUri)
    return MediaItem.Builder()
        .setMediaId(mediaId)
        .setUri(contentUri.toUri())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .apply { artworkUri?.takeIf { it.isNotBlank() }?.let { setArtworkUri(it.toUri()) } }
                .setExtras(extras)
                .build(),
        )
        .build()
}

internal fun MediaItem.toPlaybackQueueItem(mode: PlaybackMode? = null): PlaybackQueueItem {
    val extras = mediaMetadata.extras
    val uri = extras?.getString(EXTRA_CONTENT_URI)
        ?: localConfiguration?.uri?.toString()
        .orEmpty()
    val artwork = mediaMetadata.artworkUri?.toString()
    if (uri.startsWith(BILI_ID_PREFIX)) BiliArtworkUrls.register(uri, artwork)
    // 从 extras 还原 UP 主 mid：丢了它，播放页点 UP 主名字就无法打开个人主页。
    val uploaderMid = extras
        ?.takeIf { uri.startsWith(BILI_ID_PREFIX) }
        ?.getLong(BILI_EXTRA_UPLOADER_MID)
        ?.takeIf { it > 0L }
    return PlaybackQueueItem(
        mediaId = mediaId,
        trackId = extras?.takeIf { it.containsKey(EXTRA_TRACK_ID) }?.getLong(EXTRA_TRACK_ID),
        contentUri = uri,
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString(),
        album = mediaMetadata.albumTitle?.toString(),
        durationMs = extras?.getLong(EXTRA_DURATION) ?: 0L,
        dateModifiedEpochSeconds = extras?.getLong(EXTRA_DATE_MODIFIED) ?: 0L,
        fileSizeBytes = extras?.getLong(EXTRA_FILE_SIZE) ?: 0L,
        sourceOrder = extras?.getDouble(EXTRA_SOURCE_ORDER) ?: 0.0,
        playbackMode = mode ?: PlaybackMode.entries.getOrElse(
            extras?.getInt(EXTRA_PLAYBACK_MODE) ?: PlaybackMode.ORDER.ordinal,
        ) {
            PlaybackMode.ORDER
        },
        artworkUri = artwork?.takeIf { it.startsWith("http") },
        uploaderMid = uploaderMid,
        partGroupKey = extras?.getString(EXTRA_PART_GROUP_KEY),
        partGroupTitle = extras?.getString(EXTRA_PART_GROUP_TITLE),
    )
}
