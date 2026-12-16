 package com.smalljelly.melob.playback

import android.app.PendingIntent
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.media.AudioAttributes as PlatformAudioAttributes
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import com.smalljelly.melob.data.bili.BiliRepository
import com.smalljelly.melob.data.bili.parseBiliMediaId
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.smalljelly.melob.MainActivity
import com.smalljelly.melob.MeloxApplication
import com.smalljelly.melob.R
import com.smalljelly.melob.data.library.AudioPropertiesReader
import com.smalljelly.melob.data.playback.ListeningRecorder
import com.smalljelly.melob.data.playback.PlaybackSnapshotStore
import com.smalljelly.melob.data.playback.MiniPlaybackSnapshotStore
import com.smalljelly.melob.data.repository.LyricsRequest
import com.smalljelly.melob.data.repository.SettingsRepository
import com.smalljelly.melob.model.AppSettings
import com.smalljelly.melob.model.MusicTrack
import com.smalljelly.melob.model.PlaybackMode
import com.smalljelly.melob.model.PlaybackQueueItem
import com.smalljelly.melob.model.PlaybackSnapshot
import com.smalljelly.melob.model.SleepTimerState
import com.smalljelly.melob.model.ThemeMode
import com.smalljelly.melob.model.effectiveThemeMode
import com.smalljelly.melob.model.PLAYBACK_SPEED_VALUES
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

/** Owns background audio playback and exposes it to Android system media controls. */
internal const val ACTION_CLOSE_APPLICATION_COMMAND =
    "com.smalljelly.melob.action.CLOSE_APPLICATION_COMMAND"
internal const val ACTION_REMOVE_QUEUE_CONTENT_URIS = "com.smalljelly.melob.action.REMOVE_QUEUE_CONTENT_URIS"
internal const val EXTRA_REMOVED_CONTENT_URIS = "removed_content_uris"
internal const val ACTION_REFRESH_PLAYBACK_LYRICS = "com.smalljelly.melob.action.REFRESH_PLAYBACK_LYRICS"
internal const val EXTRA_LYRICS_CONTENT_URI = "lyrics_content_uri"
internal const val ACTION_SET_PAUSE_FADE = "com.smalljelly.melob.action.SET_PAUSE_FADE"
internal const val ACTION_SET_PLAYBACK_INTENT = "com.smalljelly.melob.action.SET_PLAYBACK_INTENT"
internal const val ACTION_APPLY_STARTUP_PLAYBACK = "com.smalljelly.melob.action.APPLY_STARTUP_PLAYBACK"
internal const val EXTRA_ALLOW_STARTUP_AUTO_PLAY = "allow_startup_auto_play"
internal const val ACTION_SET_PLAYBACK_SPEED = "com.smalljelly.melob.action.SET_PLAYBACK_SPEED"
internal const val ACTION_SET_HIGH_PRECISION_OUTPUT = "com.smalljelly.melob.action.SET_HIGH_PRECISION_OUTPUT"
internal const val ACTION_START_SLEEP_TIMER = "com.smalljelly.melob.action.START_SLEEP_TIMER"
internal const val ACTION_CANCEL_SLEEP_TIMER = "com.smalljelly.melob.action.CANCEL_SLEEP_TIMER"
internal const val ACTION_SET_TIMER_EXTENSION = "com.smalljelly.melob.action.SET_TIMER_EXTENSION"
internal const val ACTION_ACKNOWLEDGE_TIMER_INTERRUPTION = "com.smalljelly.melob.action.ACKNOWLEDGE_TIMER_INTERRUPTION"
internal const val EXTRA_SLEEP_TIMER_STATE = "sleep_timer_state"
internal const val EXTRA_TIMER_SECONDS = "timer_seconds"
internal const val EXTRA_TIMER_EXTENSION = "timer_extension"
internal const val EXTRA_TIMER_INTERRUPTED = "timer_interrupted"
internal const val EXTRA_PAUSE_FADE = "pause_fade"
internal const val EXTRA_SMART_TRANSITION = "smart_transition"
internal const val EXTRA_PLAYBACK_INTENT = "playback_intent"
internal const val EXTRA_PLAYBACK_SPEED = "playback_speed"
internal const val EXTRA_HIGH_PRECISION_OUTPUT = "high_precision_output"
internal const val EXTRA_FLOAT_OUTPUT_ACTIVE = "float_output_active"
internal const val EXTRA_AUDIO_FOCUS_PAUSE_REVISION = "audio_focus_pause_revision"
internal const val EXTRA_SNAPSHOT_RESTORE_PENDING = "snapshot_restore_pending"
internal const val EXTRA_CLOSE_AFTER_EXTENSION = "close_after_extension"
internal const val EXTRA_EXTENSION_EXPECTED_INDEX = "extension_expected_index"

private val COLOR_OS_BRANDS = setOf("oppo", "oneplus", "realme")

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private val listeningStore get() = (application as MeloxApplication).listeningStatistics
    private var listeningRecordingGeneration = -1L
    private val listeningRecorder by lazy {
        ListeningRecorder { deltas -> listeningStore.record(deltas, listeningRecordingGeneration) }
    }
    private var listeningTransition = false
    private var listeningCheckpoint: Job? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val desktopLyrics by lazy {
        DesktopLyrics(
            this,
            serviceScope,
            settingsRepository,
            lyricsRepository,
            biliLyricsRepository,
            playbackRequested = { activePlayer?.playWhenReady == true && playbackVolumeFade?.hasPendingPause != true },
            requestPlayback = { play -> activePlayer?.let { requestPlaybackIntent(it, play) } },
        )
    }
    private val lyricsRepository get() = (application as MeloxApplication).lyricsRepository
    private val biliLyricsRepository get() = (application as MeloxApplication).biliLyricsRepository
    private var colorOsLyricsPlayer: ColorOsLyricsPlayer? = null
    private var lockscreenLyricsSettings: AppSettings? = null
    private var lockscreenLyricsRequest: LyricsRequest? = null
    private var lockscreenLyricsJob: Job? = null
    private val deckReplayGains = mutableMapOf<Player, PlaybackReplayGain>()
    private val deckFloatOutputs = mutableMapOf<Player, Boolean>()
    private var replayGainEnabled = false
    private val startupReplayGain by lazy { createReplayGain() }
    private val replayGain get() = activePlayer?.let { deckReplayGains[it] } ?: startupReplayGain

    private fun createReplayGain(): PlaybackReplayGain {
        val reader = AudioPropertiesReader(contentResolver)
        return PlaybackReplayGain(serviceScope) { uri -> reader.readTags(uri)?.replayGainDb }
            .apply { enabled = replayGainEnabled }
    }
    private lateinit var snapshotStore: PlaybackSnapshotStore
    private lateinit var miniSnapshotStore: MiniPlaybackSnapshotStore
    @Volatile private var equalizerGains = List(10) { 0f }
    private lateinit var settingsRepository: SettingsRepository
    /**
     * 复用 Application 里那一份，不要再 new 一个。
     *
     * BiliRepository 内部持有 BiliCookieStore（Cookie / WBI 都是实例级内存缓存）。
     * 之前这里自建一份，退出登录只清了 ViewModel 那份，服务里这份仍带着旧账号 Cookie，
     * 换账号后 playurl / 字幕请求会串凭据。
     */
    private val biliRepository by lazy {
        (application as com.smalljelly.melob.MeloxApplication).biliRepository
    }
    private val biliCoverClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }
    private val biliAudioUrlCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()
    private val biliBvidCache = java.util.concurrent.ConcurrentHashMap<Long, String>()

    private val biliSourceResolver = ResolvingDataSource.Resolver { dataSpec ->
        val parts = parseBiliMediaId(dataSpec.uri.toString()) ?: return@Resolver dataSpec
        val aid = parts.first
        val cid = parts.third
        val cacheKey = "bili_${aid}_$cid"
        val cached = biliAudioUrlCache[cacheKey]
        if (cached != null && cached.second > System.currentTimeMillis()) {
            return@Resolver dataSpec.withUri(android.net.Uri.parse(cached.first))
        }
        // 解析失败必须抛 IOException：非 IOException 的运行时异常不会被 Loader 重试，
        // 一次网络抖动就会让整首歌直接报错。
        val resolved = try {
            kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                // 旧快照可能没有 cid：先取一次视频详情补齐，否则 playurl 会返回空 dash。
                val video = if (cid > 0L && biliBvidCache.containsKey(aid)) null
                else biliRepository.resolveVideoByAid(aid)
                video?.bvid?.let { biliBvidCache[aid] = it }
                val bvid = biliBvidCache[aid].orEmpty()
                if (bvid.isBlank()) throw IllegalStateException("无法获取视频信息(bvid)")
                val playCid = cid.takeIf { it > 0L } ?: video?.cid?.takeIf { it > 0L }
                    ?: throw IllegalStateException("无法获取视频分P(cid)")
                val stream = biliRepository.resolveAudio(aid, bvid, playCid)
                // 地址带 deadline 签名，提前失效，避免边界上过期。
                cacheKey to stream
            }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw java.io.IOException("B站音频解析被中断", cancellation)
        } catch (exception: Exception) {
            throw java.io.IOException("B站音频解析失败: ${exception.message}", exception)
        }
        val expiresAt = System.currentTimeMillis() + BILI_AUDIO_URL_TTL_MS
        biliAudioUrlCache[resolved.first] = resolved.second.url to expiresAt
        dataSpec.withUri(android.net.Uri.parse(resolved.second.url))
    }

    /**
     * 播放 B 站音频流必须带上与站点一致的 Referer/Origin：upos / bilivideo / hdslb 等 CDN
     * 缺了这两个头会直接返回 4xx，播放器侧只表现为 IO 错误。媒体请求独立于
     * [biliRepository] 的 OkHttp 客户端，因此在播放数据源这里补上。
     */
    private fun biliHttpDataSourceFactory(): DefaultHttpDataSource.Factory =
        DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(
                mapOf(
                    // B 站 CDN（upos / bilivideo / hdslb）对 UA 也做校验：只带 Referer
                    // 时仍可能 403，播放器侧只看到 ERROR_CODE_IO_BAD_HTTP_STATUS。
                    "Referer" to "https://www.bilibili.com/",
                    "Origin" to "https://www.bilibili.com",
                    "User-Agent" to BILI_MEDIA_USER_AGENT,
                ),
            )
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)

    /**
     * 封面字节：本地文件读内嵌封面，B 站条目（contentUri 是 bili_aid_cid）从 artworkUri
     * 指向的图床下载。否则 B 站曲目永远拿不到封面，播放器与通知都只显示占位图。
     */
    private fun loadMediaItemArtwork(item: MediaItem): ByteArray? {
        val contentUri = item.mediaId.ifBlank { item.localConfiguration?.uri?.toString().orEmpty() }
        if (!contentUri.startsWith("bili_")) {
            return loadPlaybackArtworkData(contentUri)
        }
        val artworkUrl = item.mediaMetadata.artworkUri?.toString()?.takeIf { it.startsWith("http") }
            ?: return null
        return runCatching {
            val request = okhttp3.Request.Builder()
                .url(artworkUrl)
                .header("Referer", "https://www.bilibili.com/")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36")
                .build()
            biliCoverClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.bytes()
            }
        }.getOrNull()
    }
    private var snapshotDebounceJob: Job? = null
    private var snapshotRestorePending = false
    private var snapshotRestoreCancelledByQueueCommand = false
    private var snapshotRestoreModeChanged = false
    private var snapshotRestoreSeed: PlaybackSnapshot? = null
    private val snapshotWriteMutex = Mutex()
    private val snapshotWriteSequence = AtomicLong()
    private val lastSnapshotWriteSequence = AtomicLong()
    private var lastSnapshotWriteSucceeded = false
    private val queueProjection = PlaybackQueueProjection()
    private var hiddenQueueContentUris: Set<String> = emptySet()
    private val deferredRemovedContentUris = mutableSetOf<String>()
    private var artworkLoadJob: Job? = null
    private var requestedArtwork: Pair<PlaybackArtworkKey, Boolean>? = null
    private var notificationThemeMode = ThemeMode.SYSTEM
    private var notificationArtworkDark = false
    private var isClosing = false
    private var startupPlaybackApplied = false
    private var autoPlayOnStart = false
    private var showNotificationPlaybackModeButton = true
    private var showNotificationCloseButton = true
    private val cyclePlaybackModeCommand = SessionCommand(ACTION_CYCLE_PLAYBACK_MODE, Bundle.EMPTY)
    private val closeApplicationCommand = SessionCommand(ACTION_CLOSE_APPLICATION_COMMAND, Bundle.EMPTY)
    private val pauseFadeCommand = SessionCommand(ACTION_SET_PAUSE_FADE, Bundle.EMPTY)
    private val playbackIntentCommand = SessionCommand(ACTION_SET_PLAYBACK_INTENT, Bundle.EMPTY)
    private val playbackSpeedCommand = SessionCommand(ACTION_SET_PLAYBACK_SPEED, Bundle.EMPTY)
    private val highPrecisionOutputCommand = SessionCommand(ACTION_SET_HIGH_PRECISION_OUTPUT, Bundle.EMPTY)
    private var playbackVolumeFade: PlaybackVolumeFade? = null
    private var activePlayer: ExoPlayer? = null
    private var platformFocusRequest: AudioFocusRequest? = null
    private var audioFocusPauseRevision = 0L
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private val playbackAudioFocus by lazy {
        PlaybackAudioFocus(
            requestFocus = { onChange ->
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(PlatformAudioAttributes.Builder()
                        .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
                        .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAcceptsDelayedFocusGain(true)
                    .setWillPauseWhenDucked(true)
                    .setOnAudioFocusChangeListener({ onChange(it) }, Handler(mainLooper))
                    .build()
                platformFocusRequest = request
                audioManager.requestAudioFocus(request)
            },
            abandonFocus = {
                platformFocusRequest?.let(audioManager::abandonAudioFocusRequest)
                platformFocusRequest = null
            },
            isPlaybackRequested = { activePlayer?.playWhenReady == true },
            pause = {
                audioFocusPauseRevision++
                playbackVolumeFade?.pauseImmediately() ?: activePlayer?.pause()
                updateSessionExtras()
            },
            resume = {
                activePlayer?.let { player ->
                    if (!snapshotRestorePending && player.playbackState == Player.STATE_IDLE) player.prepare()
                    player.play()
                }
            },
            setVolumeMultiplier = { playbackVolumeFade?.setFocusVolumeMultiplier(it) },
        )
    }
    private var highPrecisionOutput = false
    private var floatOutputActive = false
    private var audioEffectSessionId = C.AUDIO_SESSION_ID_UNSET
    private lateinit var trackTransitions: TrackTransitionController
    private var smartTransitionId = 0L
    private var pauseFadeEnabled = false
    private var deferredPlaybackSpeed: Float? = null
    private var deferredHighPrecisionOutput: Boolean? = null
    private val sleepTimer = PlaybackSleepTimer(
        scope = serviceScope,
        player = { activePlayer },
        publish = { updateSessionExtras() },
        close = { extended, expectedIndex ->
            if (extended) closeAfterExtendedTimer(expectedIndex ?: -1) else closeApplication()
        },
    )
    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (player !== activePlayer) return
            desktopLyrics.updatePlayer(player)
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) ||
                events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
                events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)
            ) {
                updateListening(player, newPlay = listeningTransition)
                listeningTransition = false
            }
            if (player.isPlaying && listeningCheckpoint == null) {
                listeningCheckpoint = serviceScope.launch {
                    while (isActive) {
                        delay(5_000L)
                        activePlayer?.let { updateListening(it) }
                    }
                }
            } else if (!player.isPlaying) {
                listeningCheckpoint?.cancel()
                listeningCheckpoint = null
            }
            if (events.contains(Player.EVENT_AUDIO_SESSION_ID)) {
                updateAudioEffectSession(player.audioSessionId)
            }
            if (player.playbackState == Player.STATE_ENDED ||
                (!snapshotRestorePending && player.mediaItemCount == 0)
            ) playbackAudioFocus.onUserPause()
            sleepTimer.onPlayerEvents(player)
            if (events.contains(Player.EVENT_REPEAT_MODE_CHANGED)) {
                refreshMediaButtonPreferences(player.currentPlaybackMode())
            }
            if (events.contains(Player.EVENT_TIMELINE_CHANGED) ||
                events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)
            ) {
                if (player.mediaItemCount == 0) setFloatOutputActive(false)
                updateLockscreenLyrics()
                scheduleArtworkUpdate(player)
            }
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) prefetchReplayGain(player)
            scheduleSnapshotWrite(
                player = player,
                immediate = events.contains(Player.EVENT_TIMELINE_CHANGED) ||
                    events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
                    events.contains(Player.EVENT_REPEAT_MODE_CHANGED),
            )
        }
    }
    private val mediaSessionCallback = object : MediaSession.Callback {
        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        override fun onPlayerCommandRequest(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            playerCommand: Int,
        ): Int {
            if (playerCommand == Player.COMMAND_PLAY_PAUSE || playerCommand == Player.COMMAND_STOP) {
                playbackAudioFocus.onUserPause()
            }
            return SessionResult.RESULT_SUCCESS
        }

        override fun onPlayerInteractionFinished(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            playerCommands: Player.Commands,
        ) {
            val player = activePlayer ?: return
            if (isClosing) return
            if (playerCommands.contains(Player.COMMAND_PLAY_PAUSE) && player.playWhenReady) {
                replayGain.select(player.currentMediaItem?.toPlaybackQueueItem(), restart = true)
                playbackAudioFocus.onPlaybackIntentChanged(true)
            }
            if (snapshotRestorePending && (
                    playerCommands.contains(Player.COMMAND_SET_REPEAT_MODE) ||
                        playerCommands.contains(Player.COMMAND_SET_SHUFFLE_MODE)
                )
            ) {
                snapshotRestoreModeChanged = true
            }
            if (snapshotRestorePending && playerCommands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS)) {
                snapshotRestoreCancelledByQueueCommand = true
            }
            player.resumeAfterSystemTrackSkip(playerCommands)
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): com.google.common.util.concurrent.ListenableFuture<List<MediaItem>> =
            resolveVisibleMediaItems(mediaItems)

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): com.google.common.util.concurrent.ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            val job = serviceScope.launch {
                try {
                    val visible = visibleMediaItems(mediaItems)
                    val retainedUris = visible.mapTo(HashSet()) { it.toPlaybackQueueItem().contentUri }
                    val sourceIndices = mediaItems.indices.filter {
                        mediaItems[it].toPlaybackQueueItem().contentUri in retainedUris
                    }
                    val selection = visibleQueueStart(sourceIndices, startIndex, startPositionMs)
                    result.set(MediaSession.MediaItemsWithStartPosition(visible, selection.first, selection.second))
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (exception: Exception) {
                    result.setException(exception)
                }
            }
            job.invokeOnCompletion { if (!result.isDone) result.cancel(false) }
            return result
        }

        override fun onConnectAsync(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ) = Futures.immediateFuture(
            MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(
                    (if (controller.isTrusted) {
                        MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    } else {
                        MediaSession.ConnectionResult.DEFAULT_UNTRUSTED_SESSION_COMMANDS
                    }).buildUpon().apply {
                        if (controller.isTrusted) {
                            add(cyclePlaybackModeCommand)
                            add(closeApplicationCommand)
                            add(SessionCommand(ACTION_REMOVE_QUEUE_CONTENT_URIS, Bundle.EMPTY))
                            add(pauseFadeCommand)
                            add(playbackIntentCommand)
                            add(SessionCommand(ACTION_APPLY_STARTUP_PLAYBACK, Bundle.EMPTY))
                            add(playbackSpeedCommand)
                            add(highPrecisionOutputCommand)
                            add(SessionCommand(ACTION_START_SLEEP_TIMER, Bundle.EMPTY))
                            add(SessionCommand(ACTION_CANCEL_SLEEP_TIMER, Bundle.EMPTY))
                            add(SessionCommand(ACTION_SET_TIMER_EXTENSION, Bundle.EMPTY))
                            add(SessionCommand(ACTION_ACKNOWLEDGE_TIMER_INTERRUPTION, Bundle.EMPTY))
                        }
                        if (controller.packageName == packageName) {
                            add(SessionCommand(ACTION_REFRESH_PLAYBACK_LYRICS, Bundle.EMPTY))
                        }
                    }.build(),
                )
                .build(),
        )

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ) = when (customCommand.customAction) {
            ACTION_APPLY_STARTUP_PLAYBACK -> {
                if (!startupPlaybackApplied && !isClosing) {
                    startupPlaybackApplied = true
                    val player = session.player
                    if (autoPlayOnStart && args.getBoolean(EXTRA_ALLOW_STARTUP_AUTO_PLAY) &&
                        (snapshotRestorePending || player.mediaItemCount > 0)
                    ) {
                        // Restoration carries this intent forward; later pause/queue commands win.
                        if (!snapshotRestorePending && player.playbackState == Player.STATE_IDLE) {
                            player.prepare()
                        }
                        player.play()
                    }
                }
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            ACTION_CYCLE_PLAYBACK_MODE -> {
                cyclePlaybackMode(session.player)
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            ACTION_CLOSE_APPLICATION_COMMAND -> {
                if (args.getBoolean(EXTRA_CLOSE_AFTER_EXTENSION)) {
                    closeAfterExtendedTimer(args.getInt(EXTRA_EXTENSION_EXPECTED_INDEX, -1))
                } else {
                    closeApplication()
                }
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            ACTION_REMOVE_QUEUE_CONTENT_URIS -> {
                val uris = args.getStringArrayList(EXTRA_REMOVED_CONTENT_URIS).orEmpty().toSet()
                if (snapshotRestorePending) deferredRemovedContentUris += uris
                else session.player.removePlaybackContentUris(uris)
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            ACTION_REFRESH_PLAYBACK_LYRICS -> {
                args.getString(EXTRA_LYRICS_CONTENT_URI)?.let { contentUri ->
                    desktopLyrics.refresh(contentUri)
                    updateLockscreenLyrics(refreshContentUri = contentUri)
                }
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            ACTION_SET_PAUSE_FADE -> {
                pauseFadeEnabled = args.getBoolean(EXTRA_PAUSE_FADE)
                playbackVolumeFade?.setEnabled(pauseFadeEnabled)
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            ACTION_SET_PLAYBACK_INTENT -> {
                requestPlaybackIntent(session.player, args.getBoolean(EXTRA_PLAYBACK_INTENT))
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            ACTION_SET_PLAYBACK_SPEED -> {
                val speed = args.getFloat(EXTRA_PLAYBACK_SPEED, 1f)
                if (speed in PLAYBACK_SPEED_VALUES) {
                    if (snapshotRestorePending) deferredPlaybackSpeed = speed
                    else {
                        trackTransitions.reset()
                        activePlayer?.setPlaybackSpeed(speed)
                    }
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                } else {
                    Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                }
            }

            ACTION_SET_HIGH_PRECISION_OUTPUT -> {
                val enabled = args.getBoolean(EXTRA_HIGH_PRECISION_OUTPUT, false)
                if (snapshotRestorePending) deferredHighPrecisionOutput = enabled
                else setHighPrecisionOutput(enabled)
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            ACTION_START_SLEEP_TIMER -> {
                val seconds = args.getInt(EXTRA_TIMER_SECONDS)
                if (seconds in 1..86_399) {
                    sleepTimer.autoExtend = args.getBoolean(EXTRA_TIMER_EXTENSION)
                    sleepTimer.start(seconds)
                    timerCommandResult()
                } else Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
            }

            ACTION_CANCEL_SLEEP_TIMER -> {
                sleepTimer.cancel(interrupted = args.getBoolean(EXTRA_TIMER_INTERRUPTED))
                timerCommandResult()
            }

            ACTION_SET_TIMER_EXTENSION -> {
                sleepTimer.autoExtend = args.getBoolean(EXTRA_TIMER_EXTENSION)
                timerCommandResult()
            }

            ACTION_ACKNOWLEDGE_TIMER_INTERRUPTION -> {
                sleepTimer.acknowledgeInterruption()
                timerCommandResult()
            }

            else -> Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        }
    }

    override fun onCreate() {
        super.onCreate()
        (application as MeloxApplication).checkpointListening = { activePlayer?.let { updateListening(it) } }
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .build()
            .apply { setSmallIcon(R.drawable.ic_notification_melox) }
        setMediaNotificationProvider(notificationProvider)
        snapshotStore = PlaybackSnapshotStore(this)
        miniSnapshotStore = MiniPlaybackSnapshotStore(this)
        settingsRepository = (application as MeloxApplication).settingsRepository
        // 启动设置同步读一次：onCreate 之后的建播放器 / 建会话都依赖它。
        // 但绝不能在主线程 runBlocking 等 DataStore —— 冷启动会卡首帧，数据多时直接 ANR。
        // 这里直接取 Application 启动时已在后台预热好的首值。
        val startupSettings = settingsRepository.loadedSettings.value
        val startupHiddenTrackUris = settingsRepository.loadedHiddenTrackUris.value
        replayGainEnabled = startupSettings.replayGainEnabled
        equalizerGains = startupSettings.equalizerGains
        serviceScope.launch {
            settingsRepository.settings.map { it.equalizerGains }.distinctUntilChanged()
                .collect { equalizerGains = it }
        }
        notificationThemeMode = startupSettings.themeMode
        updateNotificationArtworkTheme(resources.configuration)
        highPrecisionOutput = startupSettings.highPrecisionOutput
        pauseFadeEnabled = startupSettings.playbackPauseFade
        autoPlayOnStart = startupSettings.autoPlayOnStart
        showNotificationPlaybackModeButton = startupSettings.showNotificationPlaybackModeButton
        showNotificationCloseButton = startupSettings.showNotificationCloseButton
        sleepTimer.autoExtend = startupSettings.autoExtendSleepTimer
        val startupSnapshot = miniSnapshotStore.load()
            ?.withoutContentUris(startupHiddenTrackUris)
            ?.takeIf { it.queue.isNotEmpty() }
        hiddenQueueContentUris = startupHiddenTrackUris
        snapshotRestoreSeed = startupSnapshot
        snapshotRestorePending = true
        PlaybackModeMemory.set(startupSnapshot?.playbackMode ?: PlaybackMode.ORDER)
        val player = createPlayer(highPrecisionOutput)
        activePlayer = player
        trackTransitions = TrackTransitionController(
            context = this,
            scope = serviceScope,
            activePlayer = { activePlayer },
            canTransition = { !isClosing && !snapshotRestorePending && !sleepTimer.state.extending },
            pausePending = { playbackVolumeFade?.hasPendingPause == true },
            createStandby = { item ->
                createPlayer(highPrecisionOutput).also { standby ->
                    deckReplayGains.getValue(standby).select(item.toPlaybackQueueItem())
                }
            },
            releasePlayer = ::releaseDeck,
            promote = ::promoteTransitionDeck,
            setActiveGain = { playbackVolumeFade?.setTransitionGain(it) },
            playbackVolume = { playbackVolumeFade?.playbackVolume ?: 1f },
            publishSmartTransition = { id ->
                if (smartTransitionId != id) {
                    smartTransitionId = id
                    updateSessionExtras()
                }
            },
        )
        desktopLyrics.updatePlayer(player)
        if (Build.VERSION.SDK_INT >= 36 &&
            (Build.BRAND.lowercase() in COLOR_OS_BRANDS || Build.MANUFACTURER.lowercase() in COLOR_OS_BRANDS)
        ) {
            colorOsLyricsPlayer = ColorOsLyricsPlayer(player, packageName)
            lockscreenLyricsSettings = startupSettings
        }
        serviceScope.launch {
            settingsRepository.settings.collect { settings ->
                desktopLyrics.updateSettings(settings)
                val previous = lockscreenLyricsSettings ?: return@collect
                if (settings.lyricsSourcePriority != previous.lyricsSourcePriority ||
                    settings.lyricsFormatPriority != previous.lyricsFormatPriority
                ) {
                    lockscreenLyricsSettings = settings
                    updateLockscreenLyrics()
                }
            }
        }
        player.setPlaybackSpeed(startupSettings.playbackSpeed)
        playbackVolumeFade = PlaybackVolumeFade(player, serviceScope).apply {
            setEnabled(pauseFadeEnabled)
        }
        playbackAudioFocus.updateSettings(
            startupSettings.audioFocusEnabled, startupSettings.transientAudioFocusBehavior,
        )
        serviceScope.launch {
            settingsRepository.settings
                .map { it.audioFocusEnabled to it.transientAudioFocusBehavior }
                .distinctUntilChanged()
                .collect { (enabled, behavior) -> playbackAudioFocus.updateSettings(enabled, behavior) }
        }
        startupSnapshot?.let { snapshot ->
            player.setMediaItems(
                snapshot.queue.map(PlaybackQueueItem::toMediaItem),
                snapshot.currentIndex,
                snapshot.positionMs,
            )
            player.shuffleModeEnabled = false
            player.repeatMode = snapshot.playbackMode.toPlayerRepeatMode()
        }
        restoreSnapshot(player, startupSnapshot)
        serviceScope.launch {
            settingsRepository.playbackHiddenTrackUris
                .collectLatest { uris ->
                    hiddenQueueContentUris = uris
                    if (!snapshotRestorePending) {
                        activePlayer?.removePlaybackContentUris(hiddenQueueContentUris)
                    }
                }
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        mediaSession = MediaSession.Builder(this, colorOsLyricsPlayer ?: player)
            .setSessionActivity(sessionActivity)
            .setSessionExtras(sessionExtras())
            .setCallback(mediaSessionCallback)
            .setMediaButtonPreferences(mediaButtonPreferences(player.currentPlaybackMode()))
            .build()
        trackTransitions.configure(startupSettings.trackTransition)
        serviceScope.launch {
            settingsRepository.settings.map { it.trackTransition }.distinctUntilChanged()
                .collect(trackTransitions::configure)
        }
        serviceScope.launch {
            settingsRepository.settings
                .map { it.showNotificationPlaybackModeButton to it.showNotificationCloseButton }
                .distinctUntilChanged()
                .collect { (showModeButton, showCloseButton) ->
                    showNotificationPlaybackModeButton = showModeButton
                    showNotificationCloseButton = showCloseButton
                    mediaSession?.player?.let { currentPlayer ->
                        refreshMediaButtonPreferences(currentPlayer.currentPlaybackMode())
                    }
                }
        }
        serviceScope.launch {
            settingsRepository.settings
                .map { it.themeMode }
                .distinctUntilChanged()
                .collect { mode ->
                    notificationThemeMode = mode
                    updateNotificationArtworkTheme(resources.configuration)
                }
        }
        serviceScope.launch {
            settingsRepository.settings
                .map { it.replayGainEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    replayGainEnabled = enabled
                    deckReplayGains.values.forEach { it.enabled = enabled }
                    activePlayer?.let(::prefetchReplayGain)
                }
        }
        replayGain.select(player.currentMediaItem?.toPlaybackQueueItem())
        prefetchReplayGain(player)
        scheduleArtworkUpdate(player)
        (application as MeloxApplication).fairMemoryManager.savePlayback = ::saveMemoryCheckpoint
        serviceScope.launch {
            while (isActive) {
                delay(SNAPSHOT_INTERVAL_MS)
                activePlayer?.takeIf(Player::isPlaying)?.let(::scheduleSnapshotWrite)
            }
        }
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo,
    ): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // 用预热缓存，别在主线程 runBlocking 读 DataStore（划掉任务卡片时最忌讳卡顿）。
        val terminate = settingsRepository.loadedSettings.value.terminateOnTaskRemoved
        mediaSession?.player?.let { player ->
            if (player.shouldPersistCurrentSnapshot()) {
                persistSnapshotBlocking(player)
            }
        }
        if (terminate) closeApplication() else super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        (application as MeloxApplication).checkpointListening = null
        trackTransitions.release()
        lockscreenLyricsJob?.cancel()
        desktopLyrics.release()
        flushListening()
        updateAudioEffectSession(C.AUDIO_SESSION_ID_UNSET)
        playbackAudioFocus.release()
        playbackVolumeFade?.release()
        playbackVolumeFade = null
        mediaSession?.run {
            if (player.shouldPersistCurrentSnapshot()) {
                persistSnapshotBlocking(player)
            }
            activePlayer?.let(::releaseDeck)
            release()
        }
        activePlayer = null
        serviceScope.cancel()
        mediaSession = null
        colorOsLyricsPlayer = null
        (application as MeloxApplication).fairMemoryManager.savePlayback = null
        super.onDestroy()
    }

    private fun resolveVisibleMediaItems(
        mediaItems: List<MediaItem>,
    ): com.google.common.util.concurrent.ListenableFuture<List<MediaItem>> {
        val result = SettableFuture.create<List<MediaItem>>()
        val job = serviceScope.launch {
            try {
                result.set(visibleMediaItems(mediaItems))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                result.setException(exception)
            }
        }
        job.invokeOnCompletion { if (!result.isDone) result.cancel(false) }
        return result
    }

    private suspend fun visibleMediaItems(mediaItems: List<MediaItem>): List<MediaItem> {
        if (mediaItems.any { it.localConfiguration == null }) throw UnsupportedOperationException()
        val hiddenTrackUris = settingsRepository.loadPlaybackHiddenTrackUris()
        if (hiddenTrackUris.isEmpty()) return mediaItems
        return mediaItems.filterNot { it.toPlaybackQueueItem().contentUri in hiddenTrackUris }
    }

    private fun createPlayer(highPrecision: Boolean): ExoPlayer {
        val gain = createReplayGain()
        lateinit var deck: ExoPlayer
        val renderersFactory = PrecisionRenderersFactory(this, highPrecision, { gain.multiplier }, { equalizerGains }) { active ->
            serviceScope.launch {
                if (::trackTransitions.isInitialized && deck in deckReplayGains) {
                    deckFloatOutputs[deck] = active
                    if (deck === activePlayer) setFloatOutputActive(active)
                }
            }
        }
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        deck = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    ResolvingDataSource.Factory(
                        DefaultDataSource.Factory(this, biliHttpDataSourceFactory()),
                        biliSourceResolver,
                    ),
                    PlaybackExtractorsFactory(),
                ).setLoadErrorHandlingPolicy(BiliMediaLoadErrorHandlingPolicy()),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                deckReplayGains[this] = gain
                setWakeMode(C.WAKE_MODE_LOCAL)
                addListener(playerListener)
                val owner = this
                addListener(object : Player.Listener {
                    override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                        if (owner === activePlayer && reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                            trackTransitions.reset()
                        }
                    }

                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        if (owner === activePlayer) {
                            if (!playWhenReady) sleepTimer.onPlayerEvents(owner)
                            playbackVolumeFade?.onPlayWhenReadyChanged(playWhenReady, reason)
                            playbackAudioFocus.onPlaybackIntentChanged(playWhenReady)
                            if (owner === activePlayer) {
                                trackTransitions.onPlaybackIntentChanged(owner.playWhenReady)
                            }
                        }
                    }

                    override fun onMediaItemTransition(
                        mediaItem: androidx.media3.common.MediaItem?,
                        reason: Int,
                    ) {
                        if (owner === activePlayer) {
                            val restart = reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
                            listeningTransition = !snapshotRestorePending && restart
                            replayGain.select(mediaItem?.toPlaybackQueueItem(), restart = restart)
                            sleepTimer.onMediaItemTransition(reason)
                        }
                    }

                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo,
                        newPosition: Player.PositionInfo,
                        reason: Int,
                    ) {
                        if (owner === activePlayer && reason in listOf(
                                Player.DISCONTINUITY_REASON_SEEK, Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT,
                            )
                        ) trackTransitions.reset()
                        if (owner === activePlayer && reason == Player.DISCONTINUITY_REASON_SEEK &&
                            oldPosition.mediaItemIndex == newPosition.mediaItemIndex &&
                            newPosition.positionMs == 0L
                        ) {
                            replayGain.select(newPosition.mediaItem?.toPlaybackQueueItem(), restart = true)
                        }
                    }
                })
            }
        return deck
    }

    private fun releaseDeck(deck: ExoPlayer) {
        deck.removeListener(playerListener)
        deckReplayGains.remove(deck)?.select(null)
        deckFloatOutputs.remove(deck)
        deck.release()
    }

    private fun updateLockscreenLyrics(refreshContentUri: String? = null) {
        val sessionPlayer = colorOsLyricsPlayer ?: return
        val settings = lockscreenLyricsSettings ?: return
        val player = activePlayer ?: return
        val item = player.currentMediaItem
        val track = item?.toPlaybackQueueItem()?.takeIf { it.contentUri.isNotEmpty() }
        if (refreshContentUri != null && refreshContentUri != track?.contentUri) return
        val request = track?.let {
            LyricsRequest(
                mediaId = it.mediaId,
                contentUri = it.contentUri,
                fileName = null,
                folderPath = null,
                durationMs = it.durationMs.takeIf { duration -> duration > 0 }
                    ?: player.duration.coerceAtLeast(0L),
                sourcePriority = settings.lyricsSourcePriority,
                formatPriority = settings.lyricsFormatPriority,
                title = it.title,
                artist = it.artist,
            )
        }
        val previous = lockscreenLyricsRequest
        if (refreshContentUri == null && request == previous) return
        lockscreenLyricsRequest = request
        lockscreenLyricsJob?.cancel()
        if (request?.mediaId != previous?.mediaId || request?.contentUri != previous?.contentUri) {
            sessionPlayer.publishLyrics(null, null)
        }
        lockscreenLyricsJob = if (request == null) null else serviceScope.launch {
            val lineLrc = try {
                withContext(Dispatchers.IO) {
                    if (request.contentUri.startsWith(com.smalljelly.melob.data.bili.BILI_ID_PREFIX)) {
                        biliLyricsRepository.load(request)?.lines?.let(::colorOsLineLrc)
                    } else {
                        lyricsRepository.loadForPlayback(request, refreshContentUri != null)
                            ?.lines?.let(::colorOsLineLrc)
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                Log.w("PlaybackService", "Unable to load lock screen lyrics", exception)
                return@launch
            }
            sessionPlayer.publishLyrics(item, lineLrc)
        }
    }

    private fun setSessionPlaybackPlayer(player: Player) {
        val lyricsPlayer = colorOsLyricsPlayer
        if (lyricsPlayer == null) mediaSession?.setPlayer(player)
        else lyricsPlayer.setPlaybackPlayer(player)
        updateLockscreenLyrics()
    }

    private fun promoteTransitionDeck(outgoing: ExoPlayer, incoming: ExoPlayer, incomingGain: Float) {
        checkNotNull(mediaSession)
        val newPlay = outgoing.currentMediaItemIndex != incoming.currentMediaItemIndex
        updateListening(outgoing, playing = false)
        playbackVolumeFade?.release(preserveVolume = true)
        playbackVolumeFade = PlaybackVolumeFade(
            incoming,
            serviceScope,
            initialFocusVolumeMultiplier = playbackAudioFocus.volumeMultiplier,
            initialTransitionGain = incomingGain,
        ).apply {
            setEnabled(pauseFadeEnabled)
            setTransitionGain(incomingGain)
        }
        activePlayer = incoming
        setSessionPlaybackPlayer(incoming)
        setFloatOutputActive(deckFloatOutputs[incoming] == true)
        updateAudioEffectSession(incoming.audioSessionId)
        desktopLyrics.updatePlayer(incoming)
        updateListening(incoming, newPlay = newPlay)
        prefetchReplayGain(incoming)
        scheduleArtworkUpdate(incoming)
        scheduleSnapshotWrite(incoming, immediate = true)
    }

    private fun prefetchReplayGain(player: Player) {
        val next = player.nextMediaItemIndex
        replayGain.prefetch(next.takeIf { it in 0 until player.mediaItemCount }
            ?.let(player::getMediaItemAt)?.toPlaybackQueueItem())
    }

    private fun setHighPrecisionOutput(enabled: Boolean) {
        val oldPlayer = activePlayer ?: return
        if (enabled == highPrecisionOutput) return
        if (mediaSession == null) return
        trackTransitions.reset()
        val nextPlayer = createPlayer(enabled)
        val items = (0 until oldPlayer.mediaItemCount).map(oldPlayer::getMediaItemAt)
        val currentIndex = oldPlayer.currentMediaItemIndex
        if (currentIndex in items.indices) {
            nextPlayer.setMediaItems(items, currentIndex, oldPlayer.currentPosition.coerceAtLeast(0L))
        } else if (items.isNotEmpty()) {
            nextPlayer.setMediaItems(items)
        }
        nextPlayer.shuffleModeEnabled = oldPlayer.shuffleModeEnabled
        nextPlayer.repeatMode = oldPlayer.repeatMode
        nextPlayer.setPlaybackSpeed(oldPlayer.playbackParameters.speed)
        val oldFade = playbackVolumeFade
        val keepPlaying = oldPlayer.playWhenReady && oldFade?.hasPendingPause != true
        val shouldPrepare = oldPlayer.playbackState != Player.STATE_IDLE && items.isNotEmpty()
        nextPlayer.playWhenReady = keepPlaying
        updateAudioEffectSession(C.AUDIO_SESSION_ID_UNSET)
        updateListening(oldPlayer, playing = false)
        listeningTransition = false
        activePlayer = nextPlayer
        setSessionPlaybackPlayer(nextPlayer)
        desktopLyrics.updatePlayer(nextPlayer)
        highPrecisionOutput = enabled
        setFloatOutputActive(false)
        oldPlayer.pause()
        oldFade?.release()
        playbackVolumeFade = PlaybackVolumeFade(nextPlayer, serviceScope).apply {
            setEnabled(pauseFadeEnabled)
            setFocusVolumeMultiplier(playbackAudioFocus.volumeMultiplier)
        }
        releaseDeck(oldPlayer)
        replayGain.select(nextPlayer.currentMediaItem?.toPlaybackQueueItem())
        prefetchReplayGain(nextPlayer)
        artworkLoadJob?.cancel()
        artworkLoadJob = null
        requestedArtwork = null
        if (shouldPrepare) {
            nextPlayer.prepare()
        }
        scheduleArtworkUpdate(nextPlayer)
        scheduleSnapshotWrite(nextPlayer, immediate = true)
    }

    private fun updateAudioEffectSession(sessionId: Int) {
        if (audioEffectSessionId == sessionId) return
        fun notifyEffect(action: String, id: Int) {
            if (id <= 0) return
            try {
                sendBroadcast(Intent(action)
                    .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, id)
                    .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                    .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC))
            } catch (_: SecurityException) {
                // Some vendor effect receivers are restricted to system applications.
            }
        }
        notifyEffect(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, audioEffectSessionId)
        audioEffectSessionId = sessionId
        notifyEffect(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, sessionId)
    }

    private fun setFloatOutputActive(active: Boolean) {
        if (floatOutputActive == active) return
        floatOutputActive = active
        updateSessionExtras()
    }

    private fun sessionExtras(): Bundle = Bundle().apply {
        putLong(EXTRA_SMART_TRANSITION, smartTransitionId)
        putBoolean(EXTRA_FLOAT_OUTPUT_ACTIVE, floatOutputActive)
        putLong(EXTRA_AUDIO_FOCUS_PAUSE_REVISION, audioFocusPauseRevision)
        putBoolean(EXTRA_SNAPSHOT_RESTORE_PENDING, snapshotRestorePending)
        putBundle(EXTRA_SLEEP_TIMER_STATE, sleepTimer.state.toBundle())
    }

    private fun timerCommandResult() = Futures.immediateFuture(
        SessionResult(SessionResult.RESULT_SUCCESS, Bundle().apply {
            putBundle(EXTRA_SLEEP_TIMER_STATE, sleepTimer.state.toBundle())
        }),
    )

    private fun updateSessionExtras() {
        mediaSession?.setSessionExtras(sessionExtras())
    }

    private fun restoreSnapshot(
        player: Player,
        startupSnapshot: PlaybackSnapshot?,
    ) {
        snapshotRestorePending = true
        serviceScope.launch {
            // A controller command issued while the disk read was running wins over restoration.
            val savedSnapshot = withContext(Dispatchers.IO) { snapshotStore.loadUnvalidated() }
            val hiddenTrackUris = settingsRepository.loadPlaybackHiddenTrackUris()
            val snapshot = savedSnapshot?.withoutContentUris(
                hiddenTrackUris + hiddenQueueContentUris + deferredRemovedContentUris,
            )
            if (isClosing) return@launch
            if (snapshotRestoreCancelledByQueueCommand || !player.isAwaitingSnapshotRestore(startupSnapshot)) {
                completeSnapshotRestore(player)
                return@launch
            }
            val currentMode = player.currentPlaybackMode()
            val requestedMode = currentMode.takeIf {
                snapshotRestoreModeChanged || it != (startupSnapshot?.playbackMode ?: PlaybackMode.ORDER)
            }
            if (snapshot == null || snapshot.queue.isEmpty()) {
                PlaybackModeMemory.set(requestedMode ?: snapshot?.playbackMode ?: PlaybackMode.ORDER)
                player.pause()
                player.clearMediaItems()
                completeSnapshotRestore(player)
                return@launch
            }
            val previewCurrentItem = player.currentPlaybackQueue()
                .getOrNull(player.currentMediaItemIndex)
            val previewIndex = previewCurrentItem?.let { currentItem ->
                snapshot.queue.indexOfFirst { item -> item.isSameQueueSlot(currentItem) }
            }?.takeIf { it >= 0 }
            val restoredCurrentIndex = previewIndex ?: snapshot.currentIndex
            val shouldPlay = player.playWhenReady
            val restorePositionMs = if (previewIndex != null) {
                player.currentPosition
            } else {
                snapshot.positionMs
            }.coerceAtLeast(0L)
            val activeSnapshot = snapshot.copy(
                currentIndex = restoredCurrentIndex,
                positionMs = restorePositionMs,
            ).withRestoredPlaybackMode(requestedMode)
            PlaybackModeMemory.set(activeSnapshot.playbackMode)
            player.setMediaItems(
                activeSnapshot.queue.map { it.toMediaItem() },
                activeSnapshot.currentIndex,
                restorePositionMs,
            )
            player.shuffleModeEnabled = false
            player.repeatMode = activeSnapshot.playbackMode.toPlayerRepeatMode()
            player.prepare()
            if (shouldPlay) player.play() else player.pause()
            withContext(Dispatchers.IO) {
                miniSnapshotStore.save(activeSnapshot)
            }
            if (isClosing) return@launch

            val validatedSnapshot = withContext(Dispatchers.IO) {
                snapshotStore.validate(activeSnapshot)
            }
            if (isClosing) return@launch
            if (snapshotRestoreCancelledByQueueCommand) {
                completeSnapshotRestore(player)
                return@launch
            }
            val reconciledSnapshot = reconcileValidatedPlaybackSnapshot(
                restoredSnapshot = activeSnapshot,
                validatedSnapshot = validatedSnapshot,
                currentQueue = player.currentPlaybackQueue(),
                currentIndex = player.currentMediaItemIndex,
                positionMs = player.currentPosition,
                playbackMode = player.currentPlaybackMode(),
            )
            if (reconciledSnapshot == null) {
                completeSnapshotRestore(player)
                return@launch
            }
            if (!hasSameQueueSlots(reconciledSnapshot.queue, activeSnapshot.queue)) {
                val keepPlaying = player.playWhenReady
                if (reconciledSnapshot.queue.isEmpty()) {
                    player.clearMediaItems()
                } else {
                    player.setMediaItems(
                        reconciledSnapshot.queue.map { it.toMediaItem() },
                        reconciledSnapshot.currentIndex,
                        reconciledSnapshot.positionMs,
                    )
                    player.shuffleModeEnabled = false
                    player.repeatMode = reconciledSnapshot.playbackMode.toPlayerRepeatMode()
                    player.prepare()
                    if (keepPlaying) player.play() else player.pause()
                }
            }
            completeSnapshotRestore(player)
        }
    }

    private fun completeSnapshotRestore(player: Player) {
        snapshotRestorePending = false
        snapshotRestoreModeChanged = false
        snapshotRestoreSeed = null
        player.removePlaybackContentUris(hiddenQueueContentUris + deferredRemovedContentUris)
        deferredRemovedContentUris.clear()
        scheduleSnapshotWrite(player, immediate = true)
        deferredHighPrecisionOutput?.let { enabled ->
            deferredHighPrecisionOutput = null
            setHighPrecisionOutput(enabled)
        }
        deferredPlaybackSpeed?.let { speed ->
            deferredPlaybackSpeed = null
            activePlayer?.setPlaybackSpeed(speed)
        }
        updateSessionExtras()
    }

    private fun scheduleSnapshotWrite(
        player: Player,
        immediate: Boolean = false,
    ) {
        if (isClosing || snapshotRestorePending) return
        val snapshot = player.toSnapshot()
        val sequence = snapshotWriteSequence.incrementAndGet()
        if (immediate) {
            snapshotDebounceJob?.cancel()
            snapshotDebounceJob = null
            serviceScope.launch { persistSnapshot(snapshot, sequence) }
        } else {
            snapshotDebounceJob?.cancel()
            snapshotDebounceJob = serviceScope.launch {
                delay(SNAPSHOT_DEBOUNCE_MS)
                persistSnapshot(snapshot, sequence)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        desktopLyrics.onConfigurationChanged()
        updateNotificationArtworkTheme(newConfig)
    }

    private fun updateNotificationArtworkTheme(configuration: Configuration) {
        val systemDark = configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val dark = effectiveThemeMode(notificationThemeMode, systemDark) == ThemeMode.DARK
        if (notificationArtworkDark == dark) return
        notificationArtworkDark = dark
        activePlayer?.let(::scheduleArtworkUpdate)
    }

    private fun scheduleArtworkUpdate(player: Player) {
        if (isClosing) return
        val currentIndex = player.currentMediaItemIndex
        val currentItem = currentIndex
            .takeIf { it in 0 until player.mediaItemCount }
            ?.let(player::getMediaItemAt)
        val request = currentItem?.toPlaybackQueueItem()?.toPlaybackArtworkKey()
            ?.let { it to notificationArtworkDark }
        if (requestedArtwork != request) {
            artworkLoadJob?.cancel()
            artworkLoadJob = null
            requestedArtwork = null
        }
        if (currentItem == null || request == null || requestedArtwork == request) return
        val (artworkKey, dark) = request
        val metadata = currentItem.mediaMetadata
        val placeholderDark = metadata.playbackPlaceholderDark
        // B 站条目的 artworkUri 是网络地址，播放器不会自己取回，必须由我们下载成 artworkData。
        // 因此对 B 站条目只把 artworkData 视为"已有封面"，否则会因为 artworkUri 非空而永远跳过加载。
        val isBiliItem = artworkKey.contentUri.startsWith("bili_")
        val hasCover = if (isBiliItem) {
            metadata.artworkData != null
        } else {
            metadata.hasCoverArtwork() || player.mediaMetadata.hasCoverArtwork()
        }
        if (!needsPlaybackArtwork(
                placeholderDark,
                dark,
                hasCover,
            )
        ) return

        requestedArtwork = request
        artworkLoadJob = serviceScope.launch {
            try {
                for (attempt in 0..2) {
                    if (attempt > 0) delay(if (attempt == 1) 500L else 2_000L)
                    val (data, loadedPlaceholderDark) = withContext(Dispatchers.IO) {
                        val cover = if (placeholderDark == null) {
                            runCatching { loadMediaItemArtwork(currentItem) }.getOrNull()
                        } else null
                        if (cover != null) return@withContext cover to null
                        runCatching { loadPlaybackPlaceholderData(dark) }.getOrNull()?.let { it to dark }
                    } ?: continue
                    val activeIndex = player.currentMediaItemIndex
                    val activeItem = activeIndex
                        .takeIf { it in 0 until player.mediaItemCount }
                        ?.let(player::getMediaItemAt)
                        ?: return@launch
                    if (
                        activePlayer !== player ||
                        requestedArtwork != request ||
                        activeItem.toPlaybackQueueItem().toPlaybackArtworkKey() != artworkKey ||
                        !needsPlaybackArtwork(
                            activeItem.mediaMetadata.playbackPlaceholderDark,
                            dark,
                            if (isBiliItem) {
                                activeItem.mediaMetadata.artworkData != null
                            } else {
                                activeItem.mediaMetadata.hasCoverArtwork() ||
                                    player.mediaMetadata.hasCoverArtwork()
                            },
                        )
                    ) return@launch

                    player.replaceMediaItem(
                        activeIndex,
                        activeItem.withArtworkData(data, placeholderDark = loadedPlaceholderDark),
                    )
                    break
                }
            } finally {
                if (artworkLoadJob === kotlin.coroutines.coroutineContext[Job]) {
                    requestedArtwork = null
                    artworkLoadJob = null
                }
            }
        }
    }

    private suspend fun persistSnapshot(
        snapshot: PlaybackSnapshot,
        sequence: Long,
    ) = withContext(Dispatchers.IO) {
        snapshotWriteMutex.withLock {
            if (sequence <= lastSnapshotWriteSequence.get()) {
                return@withLock lastSnapshotWriteSucceeded
            }
            val fullSaved = runCatching { snapshotStore.save(snapshot) }.isSuccess
            val miniSaved = runCatching { miniSnapshotStore.save(snapshot) }.isSuccess
            (fullSaved && miniSaved).also { saved ->
                // Even a partial write must not let an older queued snapshot replace it.
                lastSnapshotWriteSequence.set(sequence)
                lastSnapshotWriteSucceeded = saved
            }
        }
    }

    private suspend fun saveMemoryCheckpoint(): Boolean = withContext(Dispatchers.Main.immediate) {
        // Never replace the full disk queue with the bounded startup preview, or
        // race the restore path's mini-snapshot write. The receiver owns the timeout.
        while (snapshotRestorePending && !isClosing && mediaSession != null) delay(25L)
        val player = mediaSession?.player ?: return@withContext false
        if (isClosing) return@withContext false
        val snapshot = player.toSnapshot()
        val sequence = snapshotWriteSequence.incrementAndGet()
        snapshotDebounceJob?.cancel()
        snapshotDebounceJob = null
        persistSnapshot(snapshot, sequence)
    }

    private fun persistSnapshotBlocking(player: Player) {
        val snapshot = player.toSnapshot()
        val sequence = snapshotWriteSequence.incrementAndGet()
        snapshotDebounceJob?.cancel()
        snapshotDebounceJob = null
        runBlocking(Dispatchers.IO) {
            persistSnapshot(snapshot, sequence)
        }
    }

    private fun Player.toSnapshot(): PlaybackSnapshot {
        val playbackMode = currentPlaybackMode()
        val queue = queueProjection.queue(this, playbackMode)
        return PlaybackSnapshot(
            queue = queue,
            currentIndex = currentMediaItemIndex.takeIf { queue.isNotEmpty() } ?: -1,
            positionMs = currentPosition.coerceAtLeast(0L),
            playbackMode = playbackMode,
        )
    }

    private fun Player.isAwaitingSnapshotRestore(
        startupSnapshot: PlaybackSnapshot?,
    ): Boolean = if (startupSnapshot == null) {
        mediaItemCount == 0
    } else {
        hasSameQueueSlots(currentPlaybackQueue(), startupSnapshot.queue)
    }

    private fun Player.shouldPersistCurrentSnapshot(): Boolean =
        !snapshotRestorePending || !isAwaitingSnapshotRestore(snapshotRestoreSeed)

    private fun cyclePlaybackMode(player: Player) {
        if (isClosing) return
        if (snapshotRestorePending) snapshotRestoreModeChanged = true
        val targetMode = nextPlaybackMode(player.currentPlaybackMode())
        val reordered = reorderQueueForPlaybackMode(
            queue = player.currentPlaybackQueue(),
            currentIndex = player.currentMediaItemIndex,
            targetMode = targetMode,
        )
        player.applyPlaybackMode(targetMode, reordered)
        refreshMediaButtonPreferences(targetMode)
    }

    private fun updateListening(player: Player, playing: Boolean = player.isPlaying, newPlay: Boolean = false) {
        val item = player.currentMediaItem
            ?.takeUnless { player.playbackState == Player.STATE_ENDED }
            ?.toPlaybackQueueItem()
            ?.takeIf { it.contentUri.isNotEmpty() }
            ?.let { if (it.durationMs <= 0L && player.duration > 0L) it.copy(durationMs = player.duration) else it }
        val boundary = listeningStore.recordingBoundary
        if (listeningRecordingGeneration != boundary.generation) {
            listeningRecorder.restartAt(boundary.elapsedMs, boundary.wallMs)
            listeningRecordingGeneration = boundary.generation
        }
        listeningRecorder.update(item, playing, SystemClock.elapsedRealtime(), System.currentTimeMillis(), newPlay)
    }

    private fun flushListening() {
        activePlayer?.let { updateListening(it, playing = false) }
        // 不能在主线程 runBlocking 等落盘：onDestroy 走的就是主线程，
        // 一旦统计存储的消费协程已经终止，这里会永久阻塞 → ANR。
        // 改为后台执行 + 超时兜底，最坏情况只是这一次落盘没赶上。
        runCatching {
            runBlocking(Dispatchers.IO) {
                withTimeoutOrNull(FLUSH_LISTENING_TIMEOUT_MS) { listeningStore.flush() }
            }
        }
    }

    private fun closeApplication() {
        if (isClosing) return
        isClosing = true
        flushListening()
        Process.killProcess(Process.myPid())
    }

    private fun requestPlaybackIntent(player: Player, play: Boolean) {
        if (play && (!player.playWhenReady || playbackVolumeFade?.hasPendingPause == true)) {
            replayGain.select(player.currentMediaItem?.toPlaybackQueueItem(), restart = true)
        } else if (!play) {
            playbackAudioFocus.onUserPause()
        }
        playbackVolumeFade?.requestPlaybackIntent(play)
    }

    private fun closeAfterExtendedTimer(expectedIndex: Int) {
        if (isClosing) return
        isClosing = true
        mediaSession?.player?.let { player ->
            playbackVolumeFade?.setEnabled(false)
            player.pause()
            val currentIndex = player.currentMediaItemIndex
            if (currentIndex in 0 until player.mediaItemCount) {
                val targetIndex = nextItemIndexAfterExtendedTimer(
                    currentIndex = currentIndex,
                    expectedIndex = expectedIndex,
                    itemCount = player.mediaItemCount,
                )
                player.seekToDefaultPosition(targetIndex)
            }
            if (player.shouldPersistCurrentSnapshot()) persistSnapshotBlocking(player)
        }
        flushListening()
        Process.killProcess(Process.myPid())
    }

    private fun refreshMediaButtonPreferences(mode: PlaybackMode) {
        mediaSession?.setMediaButtonPreferences(mediaButtonPreferences(mode))
    }

    private fun mediaButtonPreferences(mode: PlaybackMode): List<CommandButton> = buildList {
        if (showNotificationPlaybackModeButton) {
            add(
                CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                    .setSessionCommand(cyclePlaybackModeCommand)
                    .setCustomIconResId(mode.notificationIconResId())
                    .setDisplayName(getString(mode.notificationLabelResId()))
                    .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
                    .build(),
            )
        }
        if (showNotificationCloseButton) {
            add(
                CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                    .setSessionCommand(closeApplicationCommand)
                    .setCustomIconResId(R.drawable.ic_notification_close)
                    .setDisplayName(getString(R.string.notification_close))
                    .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
                    .build(),
            )
        }
    }

    private companion object {
        const val ACTION_CYCLE_PLAYBACK_MODE =
            "com.smalljelly.melob.action.CYCLE_PLAYBACK_MODE"
        const val SNAPSHOT_DEBOUNCE_MS = 350L
        const val SNAPSHOT_INTERVAL_MS = 5_000L

        /** 收尾落盘的最长等待：超时就放弃这次落盘，绝不让主线程卡住。 */
        const val FLUSH_LISTENING_TIMEOUT_MS = 2_000L

        /** B 站 CDN 会校验 UA；与网页端一致的桌面 UA 命中率最高。 */
        const val BILI_MEDIA_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/120.0.0.0 Safari/537.36"

        /** playurl 返回的地址带 deadline 签名，这里提前一分钟失效重新解析。 */
        const val BILI_AUDIO_URL_TTL_MS = 60_000L * 3
    }
}

internal fun nextItemIndexAfterExtendedTimer(
    currentIndex: Int,
    expectedIndex: Int,
    itemCount: Int,
): Int = if (itemCount > 0 && currentIndex == expectedIndex) {
    (currentIndex + 1) % itemCount
} else {
    currentIndex
}

private fun PlaybackMode.notificationIconResId(): Int = when (this) {
    PlaybackMode.ORDER -> R.drawable.ic_notification_list_loop
    PlaybackMode.REPEAT_ONE -> R.drawable.ic_notification_repeat_one
    PlaybackMode.RANDOM -> R.drawable.ic_notification_shuffle
}

private fun PlaybackMode.notificationLabelResId(): Int = when (this) {
    PlaybackMode.ORDER -> R.string.notification_playback_mode_list_loop
    PlaybackMode.REPEAT_ONE -> R.string.notification_playback_mode_repeat_one
    PlaybackMode.RANDOM -> R.string.notification_playback_mode_shuffle
}

internal fun PlaybackSnapshot.withRestoredPlaybackMode(requestedMode: PlaybackMode?): PlaybackSnapshot {
    if (requestedMode == null || requestedMode == playbackMode) return this
    val reordered = reorderQueueForPlaybackMode(queue, currentIndex, requestedMode)
    return copy(
        queue = reordered.queue,
        currentIndex = reordered.currentIndex,
        playbackMode = requestedMode,
    )
}

internal fun reconcileValidatedPlaybackSnapshot(
    restoredSnapshot: PlaybackSnapshot,
    validatedSnapshot: PlaybackSnapshot?,
    currentQueue: List<PlaybackQueueItem>,
    currentIndex: Int,
    positionMs: Long,
    playbackMode: PlaybackMode,
): PlaybackSnapshot? {
    if (!hasSameQueueSlots(currentQueue, restoredSnapshot.queue)) return null
    val validatedQueue = validatedSnapshot?.queue.orEmpty().map { item ->
        item.copy(playbackMode = playbackMode)
    }
    if (validatedQueue.isEmpty()) {
        return PlaybackSnapshot(
            queue = emptyList(),
            currentIndex = -1,
            positionMs = 0L,
            playbackMode = playbackMode,
        )
    }
    val currentItem = currentQueue.getOrNull(currentIndex)
    val retainedCurrentIndex = currentItem?.let { item ->
        validatedQueue.indexOfFirst { candidate -> candidate.isSameQueueSlot(item) }
    } ?: -1
    return PlaybackSnapshot(
        queue = validatedQueue,
        currentIndex = retainedCurrentIndex.takeIf { it >= 0 } ?: 0,
        positionMs = if (retainedCurrentIndex >= 0) positionMs.coerceAtLeast(0L) else 0L,
        playbackMode = playbackMode,
    )
}

internal fun hasSameQueueSlots(
    first: List<PlaybackQueueItem>,
    second: List<PlaybackQueueItem>,
): Boolean = first.size == second.size && first.indices.all { index ->
    first[index].isSameQueueSlot(second[index])
}

private fun PlaybackQueueItem.isSameQueueSlot(other: PlaybackQueueItem): Boolean =
    mediaId == other.mediaId &&
        contentUri == other.contentUri &&
        sourceOrder == other.sourceOrder

internal fun SleepTimerState.toBundle(): Bundle = Bundle().apply {
    putBoolean("active", active)
    putInt("remaining_seconds", remainingSeconds)
    putInt("extension_seconds", extensionSeconds)
    putBoolean("extending", extending)
    putInt("interruption_notice", interruptionNotice)
}

internal fun Bundle.toSleepTimerState(): SleepTimerState = SleepTimerState(
    active = getBoolean("active"),
    remainingSeconds = getInt("remaining_seconds"),
    extensionSeconds = getInt("extension_seconds"),
    extending = getBoolean("extending"),
    interruptionNotice = getInt("interruption_notice"),
)

internal fun PlaybackSnapshot.withoutContentUris(contentUris: Set<String>): PlaybackSnapshot {
    val retainedIndices = queue.indices.filter { queue[it].contentUri !in contentUris }
    if (retainedIndices.size == queue.size) return this
    if (retainedIndices.isEmpty()) return copy(queue = emptyList(), currentIndex = -1, positionMs = 0L)
    val nextSourceIndex = retainedIndices.firstOrNull { it >= currentIndex } ?: retainedIndices.first()
    return copy(
        queue = retainedIndices.map(queue::get),
        currentIndex = retainedIndices.indexOf(nextSourceIndex),
        positionMs = positionMs.takeIf { nextSourceIndex == currentIndex } ?: 0L,
    )
}

internal fun visibleQueueStart(
    retainedIndices: List<Int>,
    startIndex: Int,
    startPositionMs: Long,
): Pair<Int, Long> {
    if (retainedIndices.isEmpty() || startIndex == C.INDEX_UNSET) return C.INDEX_UNSET to C.TIME_UNSET
    val sourceIndex = retainedIndices.firstOrNull { it >= startIndex } ?: retainedIndices.first()
    return retainedIndices.indexOf(sourceIndex) to
        (startPositionMs.takeIf { sourceIndex == startIndex } ?: C.TIME_UNSET)
}
