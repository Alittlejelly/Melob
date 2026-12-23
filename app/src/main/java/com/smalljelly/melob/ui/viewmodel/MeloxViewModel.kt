package com.smalljelly.melob.ui.viewmodel

import com.smalljelly.melob.data.bili.BILI_ID_PREFIX
import android.Manifest
import android.app.Application
import com.smalljelly.melob.R
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smalljelly.melob.model.CoverShape
import com.smalljelly.melob.model.LyricsTranslationLanguage
import com.smalljelly.melob.model.LyricAnimationMode
import com.smalljelly.melob.data.library.AlbumGroup
import com.smalljelly.melob.data.library.AlbumSortConfig
import com.smalljelly.melob.data.library.ArtistGroup
import com.smalljelly.melob.data.library.ArtistSortConfig
import com.smalljelly.melob.data.library.FolderGroup
import com.smalljelly.melob.data.library.InternalStorageHierarchy
import com.smalljelly.melob.data.library.buildInternalStorageHierarchy
import com.smalljelly.melob.data.library.FolderSortConfig
import com.smalljelly.melob.data.library.SongSearchFields
import com.smalljelly.melob.data.library.MusicSortConfig
import com.smalljelly.melob.data.library.hiddenFolderDisplayPaths
import com.smalljelly.melob.data.library.normalizeHiddenFolderPath
import com.smalljelly.melob.data.library.normalizedHiddenFolderPaths
import com.smalljelly.melob.data.library.visibleMusicTracks
import com.smalljelly.melob.data.repository.MusicRepository
import com.smalljelly.melob.data.repository.CustomBackgroundRepository
import com.smalljelly.melob.data.repository.LyricsRequest
import com.smalljelly.melob.MeloxApplication
import com.smalljelly.melob.data.backup.BackupLocation
import com.smalljelly.melob.data.backup.BackupLocationUnavailableException
import com.smalljelly.melob.data.backup.BackupRollbackException
import com.smalljelly.melob.data.backup.BackupScope
import com.smalljelly.melob.data.backup.InvalidBackupException
import com.smalljelly.melob.data.backup.MissingBackupDataException
import com.smalljelly.melob.data.backup.MissingSongs
import com.smalljelly.melob.data.backup.RestorePreview
import com.smalljelly.melob.data.library.MusicLibraryUpdates
import com.smalljelly.melob.data.library.MusicLibrarySaveQueue
import com.smalljelly.melob.data.playlist.addTracksToPlaylist
import com.smalljelly.melob.data.playlist.PlaylistSortConfig
import com.smalljelly.melob.data.playlist.PlaylistSaveQueue
import com.smalljelly.melob.data.playlist.removePlaylistEntries
import com.smalljelly.melob.data.playlist.reorderPlaylistEntries
import com.smalljelly.melob.data.playlist.reorderPlaylists
import com.smalljelly.melob.model.AppSettings
import com.smalljelly.melob.model.TransientAudioFocusBehavior
import com.smalljelly.melob.model.BottomBarStyle
import com.smalljelly.melob.model.DefaultHomePage
import com.smalljelly.melob.model.DynamicColorSource
import com.smalljelly.melob.model.LocalPlaylist
import com.smalljelly.melob.model.LyricsFormatPriority
import com.smalljelly.melob.model.LyricsSourcePriority
import com.smalljelly.melob.model.MusicTrack
import com.smalljelly.melob.model.PlaybackMode
import com.smalljelly.melob.model.QueueInsertion
import com.smalljelly.melob.model.NavigationTransitionStyle
import com.smalljelly.melob.model.LyricsUiState
import com.smalljelly.melob.model.PlaybackUiState
import com.smalljelly.melob.model.PlaybackBackgroundStyle
import com.smalljelly.melob.model.DynamicFlowStyle
import com.smalljelly.melob.model.ScanStatus
import com.smalljelly.melob.model.ThemeMode
import com.smalljelly.melob.model.withTrackMetadata
import com.smalljelly.melob.model.PlaybackMetadataProjection
import com.smalljelly.melob.playback.PlaybackController
import com.smalljelly.melob.ui.locale.currentAppLanguage
import com.smalljelly.melob.ui.locale.setAppLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import java.util.UUID
import java.io.IOException
import com.smalljelly.melob.model.withoutPosition

/** Immutable screen state assembled from persisted settings and the current scan session. */
data class AppUiState(
    val settings: AppSettings,
    val settingsLoaded: Boolean,
    val tracks: List<MusicTrack>,
    val albums: List<AlbumGroup>,
    val artists: List<ArtistGroup>,
    val folders: List<FolderGroup>,
    val scanStatus: ScanStatus,
    val scanGeneration: Long,
)

data class PlaylistUiState(
    val playlists: List<LocalPlaylist> = emptyList(),
    val readableContentUris: Set<String> = emptySet(),
    val loaded: Boolean = false,
)

private data class LoadedSettings(
    val value: AppSettings = AppSettings(),
    val loaded: Boolean = false,
)

internal data class BackupUiState(
    val location: BackupLocation,
    val busy: Boolean = false,
    val locationUnavailable: Boolean = false,
    val restoreUri: Uri? = null,
    val restorePreview: RestorePreview? = null,
    val folderReplacements: Map<String, String> = emptyMap(),
    val missingSongs: MissingSongs? = null,
)

internal data class BackupToast(@StringRes val message: Int, val count: Int? = null)

/** Coordinates appearance persistence, runtime-permission state, and local music scans. */
class MeloxViewModel(application: Application) : AndroidViewModel(application) {
    private val meloxApplication = application as MeloxApplication
    private val settingsRepository = meloxApplication.settingsRepository
    private val startupSettings = viewModelScope.async(Dispatchers.IO) {
        settingsRepository.loadSettings()
    }
    private val musicRepository = MusicRepository(application)
    private val playlistRepository = meloxApplication.playlistRepository
    private val backupRepository = meloxApplication.backupRepository
    private val mutableBackupState = MutableStateFlow(BackupUiState(backupRepository.location()))
    internal val backupState = mutableBackupState.asStateFlow()
    private val mutableBackupToasts = MutableSharedFlow<BackupToast>(extraBufferCapacity = 1)
    internal val backupToasts = mutableBackupToasts.asSharedFlow()
    private var showBackupRecoveryError = meloxApplication.backupRecoveryFailed
    private val lyricsRepository = meloxApplication.lyricsRepository
    private val playbackController = PlaybackController(application)
    private val biliRepository = meloxApplication.biliRepository
    private val biliLyricsRepository = meloxApplication.biliLyricsRepository
    /**
     * 观看历史同步（只写不读）：把本地播放进度写进用户自己�?B 站历史�?
     * 链路本身完全独立，任何异常都只影响同步，不影响播放�?
     */
    // �?lazy：onAuthInvalid 里要回调 logoutBili()，�?logoutBili() 又要 resetAuth()�?
    // 直接初始化会让类型推断绕进循环。显式声明类�?+ 延迟初始化即可�?
    private val biliHistoryReporter: com.smalljelly.melob.data.bili.BiliHistoryReporter by lazy {
        com.smalljelly.melob.data.bili.BiliHistoryReporter(
        gateway = object : com.smalljelly.melob.data.bili.BiliHistoryGateway {
            override suspend fun csrfToken(): String = biliRepository.historyCsrfToken()

            override suspend fun report(
                aid: Long,
                cid: Long,
                progressSeconds: Long,
                csrf: String,
                referer: String,
            ): Int = biliRepository.reportHistoryProgress(
                aid = aid,
                cid = cid,
                progressSeconds = progressSeconds,
                csrf = csrf,
                referer = referer,
            )
        },
        scope = viewModelScope,
        onAuthInvalid = {
            // 登录已失效：清�?+ 提示重新扫码，不等下次手动操作�?
            // �?logoutBili() 而不是只�?Cookie，否则界面仍显示已登录�?
            mutableBiliMessage.tryEmit("B站登录已失效，请重新扫码登录")
            logoutBili()
        },
    )
    }
    val biliHistorySyncState: StateFlow<com.smalljelly.melob.data.bili.BiliHistorySyncState> =
        biliHistoryReporter.state
    private val mutableBiliTracks = MutableStateFlow<List<com.smalljelly.melob.data.bili.BiliTrack>>(emptyList())
    val biliTracks: StateFlow<List<com.smalljelly.melob.data.bili.BiliTrack>> = mutableBiliTracks.asStateFlow()
    private val mutableBiliLoading = MutableStateFlow(false)
    val biliLoading: StateFlow<Boolean> = mutableBiliLoading.asStateFlow()
    private val mutableBiliError = MutableStateFlow<String?>(null)
    val biliError: StateFlow<String?> = mutableBiliError.asStateFlow()
    private val mutableBiliAccount = MutableStateFlow<com.smalljelly.melob.data.bili.BiliAccount?>(null)
    val biliAccount: StateFlow<com.smalljelly.melob.data.bili.BiliAccount?> = mutableBiliAccount.asStateFlow()
    private val mutableBiliFolders = MutableStateFlow<List<com.smalljelly.melob.data.bili.BiliFolder>>(emptyList())
    val biliFolders: StateFlow<List<com.smalljelly.melob.data.bili.BiliFolder>> = mutableBiliFolders.asStateFlow()
    private val mutableBiliCollectedFolders = MutableStateFlow<List<com.smalljelly.melob.data.bili.BiliFolder>>(emptyList())
    val biliCollectedFolders: StateFlow<List<com.smalljelly.melob.data.bili.BiliFolder>> = mutableBiliCollectedFolders.asStateFlow()
    private val mutableBiliFolderContents = MutableStateFlow<com.smalljelly.melob.data.bili.BiliFolderContents?>(null)
    val biliFolderContents: StateFlow<com.smalljelly.melob.data.bili.BiliFolderContents?> = mutableBiliFolderContents.asStateFlow()
    /**
     * B 站操作的忙碌计数（不是布尔锁）�?
     *
     * 之前是一个共�?Boolean：两个操作并发时先结束的那个会把 busy 清成 false�?
     * 界面上的「加载中/禁用」提前消失；而「加载更多」又拿同一�?busy 当门闩，
     * 只要有任何别�?B 站操作在飞就会静默无反应�?
     * 改成计数：只有全部结束才归零；「加载更多」改用自己专门的状态判断�?
     */
    private val biliBusyCount = java.util.concurrent.atomic.AtomicInteger(0)
    private val mutableBiliBusy = MutableStateFlow(false)
    private val mutableBiliFolderLoadingMore = MutableStateFlow(false)
    val biliFolderLoadingMore: StateFlow<Boolean> = mutableBiliFolderLoadingMore.asStateFlow()

    /** 进入一�?B 站忙碌区段，返回�?lambda 必须�?finally 里调用�?*/
    private fun beginBiliBusy(): () -> Unit {
        mutableBiliBusy.value = true
        biliBusyCount.incrementAndGet()
        return {
            if (biliBusyCount.decrementAndGet() <= 0) {
                biliBusyCount.set(0)
                mutableBiliBusy.value = false
            }
        }
    }
    private var biliSearchJob: Job? = null
    private var biliSearchGeneration = 0L
    private companion object {
        const val BILI_SEARCH_DEBOUNCE_MS = 350L
        const val BILI_PARTS_FETCH_TIMEOUT_MS = 1_500L
        const val BILI_PARTS_EXPAND_TIMEOUT_MS = 8_000L
    }

    // ---------------------------------------------------------------- UP 主主�?
    private val mutableBiliUploaderMid = MutableStateFlow(0L)
    val biliUploaderMid: StateFlow<Long> = mutableBiliUploaderMid.asStateFlow()
    private val mutableBiliUploaderCard =
        MutableStateFlow<com.smalljelly.melob.data.bili.BiliSpaceCardInner?>(null)
    val biliUploaderCard: StateFlow<com.smalljelly.melob.data.bili.BiliSpaceCardInner?> =
        mutableBiliUploaderCard.asStateFlow()
    private val mutableBiliUploaderTracks =
        MutableStateFlow<List<com.smalljelly.melob.data.bili.BiliTrack>>(emptyList())
    val biliUploaderTracks: StateFlow<List<com.smalljelly.melob.data.bili.BiliTrack>> =
        mutableBiliUploaderTracks.asStateFlow()
    private val mutableBiliUploaderTotal = MutableStateFlow(0)
    val biliUploaderTotal: StateFlow<Int> = mutableBiliUploaderTotal.asStateFlow()
    private val mutableBiliUploaderFullList = MutableStateFlow(true)
    val biliUploaderFullList: StateFlow<Boolean> = mutableBiliUploaderFullList.asStateFlow()
    private val mutableBiliUploaderLoading = MutableStateFlow(false)
    val biliUploaderLoading: StateFlow<Boolean> = mutableBiliUploaderLoading.asStateFlow()
    private val mutableBiliUploaderLoadingMore = MutableStateFlow(false)
    val biliUploaderLoadingMore: StateFlow<Boolean> = mutableBiliUploaderLoadingMore.asStateFlow()
    private val mutableBiliUploaderError = MutableStateFlow<String?>(null)
    val biliUploaderError: StateFlow<String?> = mutableBiliUploaderError.asStateFlow()
    /** UP 主合集分组（不含「视频」默认分组，默认分组在界面上补）。 */
    private val mutableBiliUploaderCollections =
        MutableStateFlow<List<com.smalljelly.melob.data.bili.BiliUploaderCollection>>(emptyList())
    val biliUploaderCollections: StateFlow<List<com.smalljelly.melob.data.bili.BiliUploaderCollection>> =
        mutableBiliUploaderCollections.asStateFlow()
    /** 当前选中的合集 id；null 表示「视频」默认投稿列表。 */
    private val mutableSelectedBiliCollectionId = MutableStateFlow<Long?>(null)
    val selectedBiliCollectionId: StateFlow<Long?> = mutableSelectedBiliCollectionId.asStateFlow()
    private var biliUploaderPage = 1
    private var biliUploaderJob: Job? = null
    private var biliUploaderCollectionsJob: Job? = null

    /** 打开 UP 主主页：重置状态并拉首页数据。 */
    fun openBiliUploader(mid: Long) {
        if (mid <= 0L) return
        mutableBiliUploaderMid.value = mid
        mutableBiliUploaderCard.value = null
        mutableBiliUploaderTracks.value = emptyList()
        mutableBiliUploaderTotal.value = 0
        mutableBiliUploaderError.value = null
        mutableBiliUploaderCollections.value = emptyList()
        mutableSelectedBiliCollectionId.value = null
        // 同步置 loading，避免首帧闪出空态。
        mutableBiliUploaderLoading.value = true
        biliUploaderPage = 1
        loadBiliUploaderPage(mid, 1)
        loadBiliUploaderCollections(mid)
    }

    /** 切换 UP 主主页的投稿分组；[collectionId] 为 null 回到「视频」全部投稿。 */
    fun selectBiliUploaderCollection(collectionId: Long?) {
        val mid = mutableBiliUploaderMid.value
        if (mid <= 0L || mutableSelectedBiliCollectionId.value == collectionId) return
        mutableSelectedBiliCollectionId.value = collectionId
        mutableBiliUploaderTracks.value = emptyList()
        mutableBiliUploaderTotal.value = 0
        mutableBiliUploaderError.value = null
        mutableBiliUploaderLoadingMore.value = false
        mutableBiliUploaderLoading.value = true
        biliUploaderPage = 1
        loadBiliUploaderPage(mid, 1)
    }

    private fun loadBiliUploaderCollections(mid: Long) {
        biliUploaderCollectionsJob?.cancel()
        biliUploaderCollectionsJob = viewModelScope.launch(Dispatchers.IO) {
            val collections = runCatching { biliRepository.spaceSeasons(mid) }.getOrDefault(emptyList())
            if (mutableBiliUploaderMid.value == mid) {
                mutableBiliUploaderCollections.value = collections
            }
        }
    }

    fun loadMoreBiliUploader() {
        val mid = mutableBiliUploaderMid.value
        if (mid <= 0L || mutableBiliUploaderLoadingMore.value) return
        loadBiliUploaderPage(mid, biliUploaderPage + 1)
    }

    /**
     * �?aid 回查 UP �?mid�?
     *
     * 播放页点 UP 主名字时，队列条目里�?mid 可能缺失（收�?合集等接口不一定返�?owner.mid�?
     * 队列�?MediaItem 反投影重建后也可能丢），这时用视频详情兜底，别让点击没有任何反应�?
     */
    suspend fun resolveBiliUploaderMid(aid: Long): Long {
        if (aid <= 0L) return 0L
        return runCatching { biliRepository.resolveVideoByAid(aid).uploaderMid }
            .getOrDefault(0L)
            .takeIf { it > 0L } ?: 0L
    }

    /** 顶层 Toast 通道，播放页等非 B 站页面也能提示�?*/
    fun showBiliMessage(message: String) {
        mutableBiliMessage.tryEmit(message)
    }

    private fun loadBiliUploaderPage(mid: Long, page: Int) {
        biliUploaderJob?.cancel()
        biliUploaderJob = viewModelScope.launch(Dispatchers.IO) {
            if (page <= 1) mutableBiliUploaderLoading.value = true
            else mutableBiliUploaderLoadingMore.value = true
            mutableBiliUploaderError.value = null
            try {
                if (page <= 1 && mutableBiliUploaderCard.value == null) {
                    mutableBiliUploaderCard.value = biliRepository.spaceCard(mid)
                }
                val collectionId = mutableSelectedBiliCollectionId.value
                val result = if (collectionId == null) {
                    biliRepository.spaceUploaderPage(mid, page)
                } else {
                    biliRepository.spaceSeasonArchives(
                        mid = mid,
                        seasonId = collectionId,
                        page = page,
                        uploaderName = mutableBiliUploaderCard.value?.name,
                    )
                }
                // 第一页也要去重：列表�?mediaId �?key，重�?aid 会直接抛
                // "Key was already used" 把列表打崩�?
                val merged = if (page <= 1) {
                    result.tracks.distinctBy { it.mediaId }
                } else {
                    (mutableBiliUploaderTracks.value + result.tracks)
                        .distinctBy { it.mediaId }
                }
                biliUploaderPage = page
                mutableBiliUploaderTracks.value = merged
                mutableBiliUploaderTotal.value = result.totalCount
                mutableBiliUploaderFullList.value = result.fullList
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (page <= 1) {
                    mutableBiliUploaderError.value = failure.message ?: "UP 主内容加载失败"
                }
            } finally {
                // 被新请求取消时不要清标志：新的那一次可能已经把 loading 置 true，
                // 这里清掉会让骨架屏提前消失。
                if (kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.isActive == true) {
                    mutableBiliUploaderLoading.value = false
                    mutableBiliUploaderLoadingMore.value = false
                }
            }
        }
    }
    val biliBusy: StateFlow<Boolean> = mutableBiliBusy.asStateFlow()
    private val mutableBiliMessage = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val biliMessages = mutableBiliMessage.asSharedFlow()
    private val mutableBiliQr = MutableStateFlow<com.smalljelly.melob.data.bili.BiliQrCode?>(null)
    val biliQr: StateFlow<com.smalljelly.melob.data.bili.BiliQrCode?> = mutableBiliQr.asStateFlow()
    private val mutableBiliQrStatus = MutableStateFlow("尚未生成二维码")
    val biliQrStatus: StateFlow<String> = mutableBiliQrStatus.asStateFlow()
    private val mutableBiliPhone = MutableStateFlow("")
    val biliPhone: StateFlow<String> = mutableBiliPhone.asStateFlow()
    private val mutableBiliSmsCaptchaKey = MutableStateFlow<String?>(null)
    val biliSmsCaptchaKey: StateFlow<String?> = mutableBiliSmsCaptchaKey.asStateFlow()
    private val mutableBiliCaptcha = MutableStateFlow<com.smalljelly.melob.data.bili.BiliLoginCaptcha?>(null)
    val biliCaptcha: StateFlow<com.smalljelly.melob.data.bili.BiliLoginCaptcha?> = mutableBiliCaptcha.asStateFlow()
    /**
     * 首帧设置。
     *
     * 以前是 `runBlocking { startupSettings.await() }`：ViewModel 在 Activity.onCreate 的主线程构造，
     * 等于把一次完整 DataStore 磁盘读钉在主线程上，冷启动卡首帧、数据多时 ANR，
     * 且读失败会直接从构造函数抛出导致整页创建失败。
     * 现在直接取 Application 后台预热好的首值（未预热时是默认值），
     * 随后由 [loadedSettings] 的订阅把真实值补齐。
     */
    private val initialSettings = settingsRepository.loadedSettings.value
    val customBackground = CustomBackgroundRepository(application)
        .observeImages(
            settingsRepository.settings.onStart { emit(initialSettings) },
            prepareBlurredImage = !isRuntimeShaderSupported(),
        )
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val mutableSleepTimerSelectionSeconds = MutableStateFlow(initialSettings.sleepTimerSeconds)
    val sleepTimerSelectionSeconds: StateFlow<Int> = mutableSleepTimerSelectionSeconds
    private var scanJob: Job? = null
    private val hasInitialAudioPermission = hasAudioPermission()
    private val loadedSettings = settingsRepository.settings
        .map { settings -> LoadedSettings(value = settings, loaded = true) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            // 首值来自预热缓存：没预热到就标 loaded=false，
            // 让「等设置加载完再决定」的门控（默认首页、排序偏好等）真正生效。
            initialValue = LoadedSettings(
                value = initialSettings,
                loaded = meloxApplication.settingsPreloaded,
            ),
        )
    private val allLibraryTracks = MutableStateFlow<List<MusicTrack>>(emptyList())
    private val mutableHiddenFolderPaths = MutableStateFlow(initialSettings.blockedFolderPaths)
    val hiddenFolderPaths: StateFlow<List<String>> = mutableHiddenFolderPaths.asStateFlow()
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val hiddenFolderAddresses: StateFlow<Map<String, String>> = combine(allLibraryTracks, hiddenFolderPaths) { tracks, paths ->
        tracks to paths
    }.mapLatest { (tracks, paths) ->
        withContext(Dispatchers.Default) { hiddenFolderDisplayPaths(tracks, paths) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    private val hiddenFolderSaveMutex = Mutex()
    private var persistedHiddenFolderPaths = initialSettings.blockedFolderPaths
    private val mutableHiddenFolderSaveFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val hiddenFolderSaveFailures = mutableHiddenFolderSaveFailures.asSharedFlow()
    private val mutableHiddenTrackUris = MutableStateFlow(initialSettings.hiddenTrackUris)
    val hiddenTrackUris: StateFlow<Set<String>> = mutableHiddenTrackUris.asStateFlow()
    val hiddenTracks: StateFlow<List<MusicTrack>> = combine(allLibraryTracks, hiddenTrackUris) { tracks, uris ->
        tracks.filter { it.contentUri in uris }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val hiddenTrackSaveMutex = Mutex()
    private var persistedHiddenTrackUris = initialSettings.hiddenTrackUris
    private val mutableHiddenTrackSaveFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val hiddenTrackSaveFailures = mutableHiddenTrackSaveFailures.asSharedFlow()
    private val mutableLibraryCacheSaveFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val libraryCacheSaveFailures = mutableLibraryCacheSaveFailures.asSharedFlow()
    private val libraryUpdates = MusicLibraryUpdates()
    private val librarySaveQueue = MusicLibrarySaveQueue(
        scope = viewModelScope,
        save = { tracks, invalidate -> musicRepository.cacheMusic(tracks, invalidate) },
        clearCache = musicRepository::clearCachedMusic,
        onFailure = { mutableLibraryCacheSaveFailures.tryEmit(Unit) },
    )
    private val visibleTracks = visibleTrackLists(allLibraryTracks, hiddenFolderPaths, hiddenTrackUris)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val library = groupVisibleTracks(visibleTracks)
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryProjection())
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal val internalStorageHierarchy: StateFlow<InternalStorageHierarchy> = library
        .map { it.tracks }.distinctUntilChanged()
        .mapLatest { tracks -> withContext(Dispatchers.Default) { buildInternalStorageHierarchy(tracks) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, buildInternalStorageHierarchy(emptyList()))
    private val scanStatus = MutableStateFlow<ScanStatus>(
        if (hasInitialAudioPermission) ScanStatus.Scanning else ScanStatus.PermissionRequired,
    )
    private val scanGeneration = MutableStateFlow(0L)
    private val mutableScanCompletionEvents = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val scanCompletionEvents: SharedFlow<Int> = mutableScanCompletionEvents.asSharedFlow()
    private val mutableScanNoChangesEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val scanNoChangesEvents: SharedFlow<Unit> = mutableScanNoChangesEvents.asSharedFlow()
    private val mutableQueueActionMessages = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val queueActionMessages = mutableQueueActionMessages.asSharedFlow()
    private val playlists = MutableStateFlow<List<LocalPlaylist>>(emptyList())
    private val playlistReadableContentUris = MutableStateFlow<Set<String>>(emptySet())
    private val playlistsLoaded = MutableStateFlow(false)
    private val mutablePlaylistSaveFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val playlistSaveFailures = mutablePlaylistSaveFailures.asSharedFlow()
    private val deletedPlaylistCoverIds = mutableSetOf<String>()
    private val playlistCoverEditMutex = Mutex()
    private var restoringPlaylists = false
    private val canEditPlaylists: Boolean get() = playlistsLoaded.value && !restoringPlaylists
    private val playlistSaveQueue = PlaylistSaveQueue(
        scope = viewModelScope,
        save = { snapshot ->
            playlistRepository.save(snapshot)
            if (deletedPlaylistCoverIds.isNotEmpty()) {
                val savedIds = snapshot.mapTo(HashSet(), LocalPlaylist::id)
                for (id in deletedPlaylistCoverIds.filterNot(savedIds::contains)) {
                    playlistRepository.deleteCustomCover(id)
                    deletedPlaylistCoverIds.remove(id)
                }
            }
        },
        onFailure = { mutablePlaylistSaveFailures.tryEmit(Unit) },
    )
    private val lyricsRefreshRevision = MutableStateFlow(0L)
    val playlistState: StateFlow<PlaylistUiState> = combine(
        playlists,
        playlistReadableContentUris,
        playlistsLoaded,
    ) { playlists, readableContentUris, loaded ->
        PlaylistUiState(
            playlists = playlists,
            readableContentUris = readableContentUris,
            loaded = loaded,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = PlaylistUiState(),
    )
    val playbackState: StateFlow<PlaybackUiState> = playbackController.state
    val sleepTimerState = playbackController.sleepTimerState
    val autoExtendSleepTimer = playbackController.autoExtendSleepTimer
    val playbackPauseFade = playbackController.playbackPauseFade
    val currentTrackId: StateFlow<Long?> = playbackState
        .map { state -> state.currentItem?.trackId }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = playbackState.value.currentItem?.trackId,
        )
    val hasCurrentItem: StateFlow<Boolean> = playbackState
        .map { state -> state.currentItem != null }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = playbackState.value.currentItem != null,
        )
    private val compactControllerPlaybackState = playbackState
        .map { it.withoutPosition() }
        .distinctUntilChanged()
    private val playbackMetadataProjection = PlaybackMetadataProjection()
    val compactPlaybackState: StateFlow<PlaybackUiState> = combine(
        compactControllerPlaybackState,
        allLibraryTracks,
    ) { playback, tracks ->
        playbackMetadataProjection.project(playback, tracks)
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = playbackState.value.withoutPosition().withTrackMetadata(allLibraryTracks.value),
        )
    private val lyricPlaybackTarget = playbackState
        .map { it.currentItem to it.durationMs }
        .distinctUntilChanged()
    private val lyricsRequests = combine(
        lyricPlaybackTarget,
        allLibraryTracks,
        lyricsRefreshRevision,
        loadedSettings,
        com.smalljelly.melob.data.lyrics.ManualLyricsOverrides.revision,
    ) { target, tracks, refreshRevision, loadedSettings, manualRevision ->
        val item = target.first ?: return@combine null
        val track = item.trackId?.let { trackId ->
            tracks.firstOrNull { it.id == trackId }
        }
        LyricsRequest(
            mediaId = item.mediaId,
            contentUri = item.contentUri,
            fileName = track?.fileName,
            folderPath = track?.folderPath,
            durationMs = target.second,
            // 手动匹配改变时也�?key，让下游重新解析一次�?
            refreshRevision = refreshRevision + manualRevision,
            sourcePriority = loadedSettings.value.lyricsSourcePriority,
            formatPriority = loadedSettings.value.lyricsFormatPriority,
            title = item.title,
            artist = item.artist,
        )
    }
        .distinctUntilChanged()

    val lyricsState: StateFlow<LyricsUiState> = lyricsRequests
        .resolveLyricsStates { request ->
            // 手动匹配的歌词优先，其次才是自动匹配�?
            com.smalljelly.melob.data.lyrics.ManualLyricsOverrides.documentFor(request.mediaId)
                ?: if (request.contentUri.startsWith(com.smalljelly.melob.data.bili.BILI_ID_PREFIX)) {
                    // B 站条目没有本地文件：歌词取视�?CC 字幕，兜底用标题匹配在线歌词�?
                    biliLyricsRepository.load(request)
                } else {
                    lyricsRepository.load(request)
                }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LyricsUiState.Unavailable,
        )
    private val musicPresentationRequest = MutableStateFlow(MusicPresentationRequest())
    // ---------------------------------------------------------------- 手动匹配歌词
    private val mutableLyricCandidates =
        MutableStateFlow<List<com.smalljelly.melob.data.lyrics.LyricCandidate>>(emptyList())
    val lyricCandidates: StateFlow<List<com.smalljelly.melob.data.lyrics.LyricCandidate>> =
        mutableLyricCandidates.asStateFlow()
    private val mutableLyricMatchLoading = MutableStateFlow(false)
    val lyricMatchLoading: StateFlow<Boolean> = mutableLyricMatchLoading.asStateFlow()
    private var lyricMatchJob: Job? = null

    /**
     * 手动搜索歌词候选（参�?MeiloB）：默认用当前曲目标题，用户也可以自己改关键词�?
     * B 站稿件标题噪声多，自动匹配失败时这是唯一能救回来的入口�?
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun searchLyricCandidates(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            mutableLyricCandidates.value = emptyList()
            return
        }
        lyricMatchJob?.cancel()
        mutableLyricMatchLoading.value = true
        lyricMatchJob = viewModelScope.launch {
            val candidates = kotlinx.coroutines.withContext(Dispatchers.IO) {
                com.smalljelly.melob.data.lyrics.OnlineLyrics.candidates(trimmed)
            }
            mutableLyricCandidates.value = candidates
            mutableLyricMatchLoading.value = false
        }
    }

    /** 应用手动选中的候选歌词；解析失败保持原状并给出提示。 */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun applyLyricCandidate(candidate: com.smalljelly.melob.data.lyrics.LyricCandidate) {
        val mediaId = playbackState.value.currentItem?.mediaId ?: return
        val durationMs = playbackState.value.durationMs
        viewModelScope.launch {
            val document = kotlinx.coroutines.withContext(Dispatchers.IO) {
                com.smalljelly.melob.data.lyrics.OnlineLyrics.fetch(candidate)?.let { lrc ->
                    com.smalljelly.melob.data.lyrics.LyricsParser.parse(
                        raw = lrc,
                        source = com.smalljelly.melob.model.LyricsSource.SIDECAR,
                        preferredFormat = com.smalljelly.melob.model.LyricsFormat.LRC,
                        durationMs = durationMs,
                    )
                }
            }
            if (document == null) {
                mutableBiliMessage.tryEmit("这条歌词解析失败，换一条试试")
            } else {
                com.smalljelly.melob.data.lyrics.ManualLyricsOverrides.put(mediaId, document)
                mutableBiliMessage.tryEmit("已切换为「${candidate.title}」的歌词")
            }
        }
    }

    fun clearLyricOverride() {
        val mediaId = playbackState.value.currentItem?.mediaId ?: return
        com.smalljelly.melob.data.lyrics.ManualLyricsOverrides.clear(mediaId)
    }
    private val albumPresentationRequest = MutableStateFlow(AlbumPresentationRequest())
    private val artistPresentationRequest = MutableStateFlow(ArtistPresentationRequest())
    private val folderPresentationRequest = MutableStateFlow(FolderPresentationRequest())

    val uiState: StateFlow<AppUiState> = combine(
        loadedSettings,
        library,
        scanStatus,
        scanGeneration,
    ) { loadedSettings, library, scanStatus, scanGeneration ->
        AppUiState(
            settings = loadedSettings.value,
            settingsLoaded = loadedSettings.loaded,
            tracks = library.tracks,
            albums = library.albums,
            artists = library.artists,
            folders = library.folders,
            scanStatus = if (scanStatus is ScanStatus.Success) {
                ScanStatus.Success(library.tracks.size)
            } else scanStatus,
            scanGeneration = scanGeneration,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppUiState(
            settings = loadedSettings.value.value,
            settingsLoaded = loadedSettings.value.loaded,
            tracks = emptyList(),
            albums = emptyList(),
            artists = emptyList(),
            folders = emptyList(),
            scanStatus = scanStatus.value,
            scanGeneration = scanGeneration.value,
        ),
    )

    val musicPresentation: StateFlow<MusicPresentationState> = musicPresentations(
        tracks = visibleTracks,
        requests = musicPresentationRequest,
    )
        .stateIn(viewModelScope, SharingStarted.Eagerly, MusicPresentationState())

    val albumPresentation: StateFlow<AlbumPresentationState> = albumPresentations(
        library = library,
        requests = albumPresentationRequest,
    )
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, AlbumPresentationState())

    val artistPresentation: StateFlow<ArtistPresentationState> = artistPresentations(
        library = library,
        requests = artistPresentationRequest,
    )
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, ArtistPresentationState())

    val folderPresentation: StateFlow<FolderPresentationState> = folderPresentations(
        library = library,
        requests = folderPresentationRequest,
    )
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, FolderPresentationState())

    init {
        playbackController.setHighPrecisionOutput(initialSettings.highPrecisionOutput)
        playbackController.setPlaybackSpeed(initialSettings.playbackSpeed)
        playbackController.setAutoExtendSleepTimer(initialSettings.autoExtendSleepTimer)
        playbackController.setPlaybackPauseFade(initialSettings.playbackPauseFade)
        viewModelScope.launch {
            // 观看历史同步：只在「正在播�?+ B 站条目」时把进度样本递进去，
            // 节流、去重、失败处理全部封�?reporter 内部�?
            var lastReportedPositionMs = -1L
            var lastReportedMediaId: String? = null
            playbackState.collect { state ->
                if (!state.isPlaying) return@collect
                val item = state.currentItem ?: return@collect
                val ids = com.smalljelly.melob.data.bili.parseBiliMediaId(item.mediaId)
                    ?: return@collect
                // 切曲后位置可能正好等于上一首的某个采样点，必须按曲目分别去重�?
                if (item.mediaId != lastReportedMediaId) {
                    lastReportedMediaId = item.mediaId
                    lastReportedPositionMs = -1L
                }
                if (state.positionMs == lastReportedPositionMs) return@collect
                lastReportedPositionMs = state.positionMs
                try {
                    biliHistoryReporter.report(
                        com.smalljelly.melob.data.bili.BiliHistorySample(
                            aid = ids.first,
                            cid = ids.third,
                            durationMs = item.durationMs,
                            positionMs = state.positionMs,
                        ),
                    )
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    // 取消要原样抛出，否则收集协程要等到下一个挂起点才真正结束�?
                    throw cancelled
                } catch (_: Exception) {
                    // 上报失败只影响同步，绝不影响播放主流程�?
                }
            }
        }
        viewModelScope.launch {
            // 旧版本快照里没有封面地址：播�?B 站条目时�?aid 补取一次并登记，避免永久占位图�?
            playbackState
                .map { it.currentItem }
                .distinctUntilChanged()
                .collect { item ->
                    val uri = item?.contentUri ?: return@collect
                    if (!uri.startsWith(com.smalljelly.melob.data.bili.BILI_ID_PREFIX)) return@collect
                    if (!item.artworkUri.isNullOrBlank()) return@collect
                    if (com.smalljelly.melob.data.bili.BiliArtworkUrls.urlFor(uri) != null) return@collect
                    val aid = item.trackId ?: return@collect
                    runCatching {
                        val track = biliRepository.resolveVideoByAid(aid)
                        com.smalljelly.melob.data.bili.BiliArtworkUrls.register(uri, track.cover)
                    }
                }
        }
        viewModelScope.launch {
            playlists.value = playlistRepository.load()
            playlistsLoaded.value = true
        }
        viewModelScope.launch {
            val candidateUris = combine(
                playlists,
                allLibraryTracks.map { tracks ->
                    tracks.mapTo(HashSet(), MusicTrack::contentUri)
                }.distinctUntilChanged(),
            ) { playlists, libraryContentUris ->
                playlists.asSequence()
                    .flatMap { playlist -> playlist.entries.asSequence() }
                    .map { entry -> entry.trackSnapshot.contentUri }
                    .filter { contentUri -> contentUri in libraryContentUris }
                    .toSet()
            }.distinctUntilChanged()
            combine(
                candidateUris,
                scanGeneration,
                scanStatus.map { it is ScanStatus.PermissionRequired }.distinctUntilChanged(),
            ) { candidates, _, _ -> candidates }
                .collectLatest { candidates ->
                    playlistReadableContentUris.value = playlistRepository.readableContentUris(candidates)
                }
        }
        // Startup scanning never triggers a permission dialog; the Activity owns that UI flow.
        if (hasInitialAudioPermission) {
            startMusicScan(
                restoreCachedTracks = true,
                refreshAfterRestore = initialSettings.refreshLibraryOnStart,
            )
        }
    }

    fun setThemeMode(themeMode: ThemeMode) {
        viewModelScope.launch {
            settingsRepository.setThemeMode(themeMode)
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDynamicColorEnabled(enabled)
        }
    }

    fun setDynamicColorSource(source: DynamicColorSource) {
        viewModelScope.launch {
            settingsRepository.setDynamicColorSource(source)
        }
    }

    fun setPlaybackBackgroundStyle(style: PlaybackBackgroundStyle) {
        viewModelScope.launch {
            settingsRepository.setPlaybackBackgroundStyle(style)
        }
    }

    fun setDynamicFlowStyle(style: DynamicFlowStyle) {
        viewModelScope.launch {
            settingsRepository.setDynamicFlowStyle(style)
        }
    }

    fun setShowSongListDuration(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowSongListDuration(enabled)
        }
    }

    fun setShowListeningDuration(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowListeningDuration(enabled)
        }
    }

    fun setShowSongListArtwork(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowSongListArtwork(enabled)
        }
    }

    fun setCircularArtwork(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setCircularArtwork(enabled)
        }
    }

    fun setCoverShape(shape: CoverShape) {
        viewModelScope.launch {
            settingsRepository.setCoverShape(shape)
        }
    }

    fun setArtworkFlipAnimation(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setArtworkFlipAnimation(enabled)
        }
    }

    fun setShowSongListFileName(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowSongListFileName(enabled)
        }
    }
    fun setLyricFontScale(scale: Float) {
        viewModelScope.launch {
            settingsRepository.setLyricFontScale(scale)
        }
    }

    fun setLyricFontWeight(weight: Int) {
        viewModelScope.launch {
            settingsRepository.setLyricFontWeight(weight)
        }
    }

    fun setLyricAnimationMode(mode: LyricAnimationMode) {
        viewModelScope.launch {
            settingsRepository.setLyricAnimationMode(mode)
        }
    }

    fun setLyricBlurEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setLyricBlurEnabled(enabled)
        }
    }

    fun setLyricAdvanceEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setLyricAdvanceEnabled(enabled) }
    }

    fun setCenterLyrics(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setCenterLyrics(enabled)
        }
    }

    fun setLeftAlignPlayerTitle(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setLeftAlignPlayerTitle(enabled)
        }
    }

    fun setHideControlsOnLyrics(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setHideControlsOnLyrics(enabled)
        }
    }

    fun setShowMiniPlayerLyrics(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowMiniPlayerLyrics(enabled) }
    }

    fun setShowArtworkLyrics(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowArtworkLyrics(enabled) }
    }

    fun setShowDesktopLyrics(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowDesktopLyrics(enabled) }
    }

    fun setDesktopLyricsLocked(locked: Boolean) {
        viewModelScope.launch { settingsRepository.setDesktopLyricsLocked(locked) }
    }

    fun setShowLyricsTranslation(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowLyricsTranslation(enabled)
        }
    }

    fun setLyricsTranslationLanguage(language: LyricsTranslationLanguage) {
        viewModelScope.launch { settingsRepository.setLyricsTranslationLanguage(language) }
    }

    fun setShowLyricsRomanization(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowLyricsRomanization(enabled)
        }
    }

    fun setLyricsSourcePriority(priority: LyricsSourcePriority) {
        viewModelScope.launch {
            settingsRepository.setLyricsSourcePriority(priority)
        }
    }

    suspend fun setCustomBackground(uri: Uri): Boolean = settingsRepository.setCustomBackground(uri)

    suspend fun deleteCustomBackground(): Boolean = settingsRepository.deleteCustomBackground()

    fun setCustomBackgroundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setCustomBackgroundEnabled(enabled)
        }
    }

    fun setCustomBackgroundDimPercent(percent: Int) {
        viewModelScope.launch {
            settingsRepository.setCustomBackgroundDimPercent(percent)
        }
    }

    fun setCustomBackgroundBlurPercent(percent: Int) {
        viewModelScope.launch {
            settingsRepository.setCustomBackgroundBlurPercent(percent)
        }
    }

    fun setCustomBackgroundCardBlurPercent(percent: Int) {
        viewModelScope.launch {
            settingsRepository.setCustomBackgroundCardBlurPercent(percent)
        }
    }

    fun setCustomBackgroundCardOpacityPercent(percent: Int) {
        viewModelScope.launch {
            settingsRepository.setCustomBackgroundCardOpacityPercent(percent)
        }
    }

    fun setShowMusicTagEditor(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowMusicTagEditor(enabled)
        }
    }

    fun setShowLyricoEditor(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowLyricoEditor(enabled)
        }
    }

    fun setShowLunaBeatEditor(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowLunaBeatEditor(enabled)
        }
    }

    fun setShowSaltAudioEditor(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowSaltAudioEditor(enabled)
        }
    }

    fun setShowSaltAudioAnalyzer(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowSaltAudioAnalyzer(enabled)
        }
    }

    fun setLyricsFormatPriority(priority: LyricsFormatPriority) {
        viewModelScope.launch {
            settingsRepository.setLyricsFormatPriority(priority)
        }
    }

    fun setBottomBarStyle(bottomBarStyle: BottomBarStyle) {
        viewModelScope.launch {
            settingsRepository.setBottomBarStyle(bottomBarStyle)
        }
    }

    fun setBlurEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setBlurEnabled(enabled)
        }
    }

    fun setSmallPlayerBar(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setSmallPlayerBar(enabled)
        }
    }

    fun setImmersiveMode(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setImmersiveMode(enabled)
        }
    }

    fun setHideStatusBar(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setHideStatusBar(enabled)
        }
    }

    fun setNavigationRailExpanded(expanded: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNavigationRailExpanded(expanded)
        }
    }

    fun setPredictiveBackEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPredictiveBackEnabled(enabled)
        }
    }

    fun setNavigationTransitionStyle(style: NavigationTransitionStyle) {
        viewModelScope.launch {
            settingsRepository.setNavigationTransitionStyle(style)
        }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setHapticFeedbackEnabled(enabled)
        }
    }

    fun setSongListPullToRefresh(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setSongListPullToRefresh(enabled)
        }
    }

    fun setRefreshLibraryOnStart(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setRefreshLibraryOnStart(enabled)
        }
    }

    fun setSkipShortAudio(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setSkipShortAudio(enabled)
        }
    }

    fun addCustomFolderUri(uri: Uri) {
        val uriString = uri.toString()
        viewModelScope.launch {
            settingsRepository.addCustomFolderUri(uriString)
            librarySaveQueue.clear()
        }
    }

    fun removeCustomFolderUri(uriString: String) {
        viewModelScope.launch {
            settingsRepository.removeCustomFolderUri(uriString)
            librarySaveQueue.clear()
        }
    }

    fun addBlockedFolderPath(path: String) {
        updateHiddenFolderPaths(normalizedHiddenFolderPaths(hiddenFolderPaths.value + path))
    }

    fun removeBlockedFolderPath(path: String) {
        val normalized = normalizeHiddenFolderPath(path)
        updateHiddenFolderPaths(hiddenFolderPaths.value.filterNot {
            normalizeHiddenFolderPath(it).equals(normalized, ignoreCase = true)
        })
    }

    private fun updateHiddenFolderPaths(paths: List<String>) {
        if (paths == hiddenFolderPaths.value) return
        mutableHiddenFolderPaths.value = paths
        viewModelScope.launch {
            hiddenFolderSaveMutex.withLock {
                val requestedPaths = hiddenFolderPaths.value
                try {
                    settingsRepository.setBlockedFolderPaths(requestedPaths)
                    persistedHiddenFolderPaths = requestedPaths
                } catch (exception: IOException) {
                    if (hiddenFolderPaths.value === requestedPaths) {
                        mutableHiddenFolderPaths.value = persistedHiddenFolderPaths
                    }
                    mutableHiddenFolderSaveFailures.emit(Unit)
                }
            }
        }
    }

    fun hideTrack(track: MusicTrack) {
        updateHiddenTrackUris(hiddenTrackUris.value + track.contentUri)
    }

    fun restoreTracks(contentUris: Set<String>) {
        updateHiddenTrackUris(hiddenTrackUris.value - contentUris)
    }

    private fun updateHiddenTrackUris(contentUris: Set<String>) {
        if (contentUris == hiddenTrackUris.value) return
        mutableHiddenTrackUris.value = contentUris
        viewModelScope.launch {
            hiddenTrackSaveMutex.withLock {
                val requestedUris = hiddenTrackUris.value
                try {
                    settingsRepository.setHiddenTrackUris(requestedUris)
                    persistedHiddenTrackUris = requestedUris
                } catch (exception: IOException) {
                    if (hiddenTrackUris.value === requestedUris) {
                        mutableHiddenTrackUris.value = persistedHiddenTrackUris
                    }
                    mutableHiddenTrackSaveFailures.emit(Unit)
                }
            }
        }
    }

    /** Called only after the source provider confirms successful deletion. */
    fun onTrackSourceDeleted(contentUri: String) {
        libraryUpdates.delete(contentUri)
        allLibraryTracks.value = allLibraryTracks.value.filterNot { it.contentUri == contentUri }
        playlistReadableContentUris.value = playlistReadableContentUris.value - contentUri
        playbackController.removeContentUris(setOf(contentUri))
        restoreTracks(setOf(contentUri))
        librarySaveQueue.enqueue(allLibraryTracks.value, invalidate = true)
    }

    fun setDefaultHomePage(defaultHomePage: DefaultHomePage) {
        viewModelScope.launch {
            settingsRepository.setDefaultHomePage(defaultHomePage)
        }
    }

    fun setMusicSortConfig(config: MusicSortConfig) {
        viewModelScope.launch {
            settingsRepository.setMusicSortConfig(config)
        }
    }

    fun setLibrarySplitView(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setLibrarySplitView(enabled)
        }
    }

    fun setAlbumSortConfig(config: AlbumSortConfig) {
        viewModelScope.launch {
            settingsRepository.setAlbumSortConfig(config)
        }
    }

    fun setArtistSortConfig(config: ArtistSortConfig) {
        viewModelScope.launch {
            settingsRepository.setArtistSortConfig(config)
        }
    }

    fun setFolderSortConfig(config: FolderSortConfig) {
        viewModelScope.launch {
            settingsRepository.setFolderSortConfig(config)
        }
    }

    fun updateMusicPresentation(
        query: String,
        sortConfig: MusicSortConfig,
        searchFields: SongSearchFields,
    ) {
        musicPresentationRequest.value = MusicPresentationRequest(query, sortConfig, searchFields)
    }

    fun updateAlbumPresentation(
        query: String,
        sortConfig: AlbumSortConfig,
        unknownName: String,
    ) {
        albumPresentationRequest.value = AlbumPresentationRequest(
            query = query,
            sortConfig = sortConfig,
            unknownName = unknownName,
        )
    }

    fun updateArtistPresentation(
        query: String,
        sortConfig: ArtistSortConfig,
        unknownName: String,
    ) {
        artistPresentationRequest.value = ArtistPresentationRequest(query, sortConfig, unknownName)
    }

    fun updateFolderPresentation(sortConfig: FolderSortConfig) {
        folderPresentationRequest.value = FolderPresentationRequest(sortConfig)
    }

    fun createPlaylist(
        name: String,
        initialTracks: List<MusicTrack> = emptyList(),
    ): String? {
        if (!canEditPlaylists) return null
        val normalizedName = name.trim()
        if (normalizedName.isEmpty()) return null
        val now = System.currentTimeMillis().coerceAtLeast(0L)
        val existing = playlists.value.firstOrNull { it.name == normalizedName }
        val playlistId = existing?.id ?: UUID.randomUUID().toString()
        val basePlaylist = existing ?: LocalPlaylist(
            id = playlistId,
            name = normalizedName,
            createdAtEpochMillis = now,
            updatedAtEpochMillis = now,
        )
        val playlist = addTracksToPlaylist(
            playlist = basePlaylist,
            tracks = initialTracks,
            nowEpochMillis = now,
            newEntryId = { UUID.randomUUID().toString() },
        )
        playlists.value = if (existing == null) listOf(playlist) + playlists.value
            else playlists.value.map { if (it.id == playlistId) playlist else it }
        persistPlaylists()
        return playlistId
    }

    fun renamePlaylist(playlistId: String, name: String): Boolean {
        if (!canEditPlaylists) return false
        val normalizedName = name.trim()
        if (normalizedName.isEmpty()) return false
        val currentPlaylists = playlists.value
        val index = currentPlaylists.indexOfFirst { it.id == playlistId }
        if (index < 0) return false
        val current = currentPlaylists[index]
        if (current.name == normalizedName) return true
        val updated = current.copy(
            name = normalizedName,
            updatedAtEpochMillis = System.currentTimeMillis().coerceAtLeast(0L),
        )
        playlists.value = currentPlaylists.toMutableList().apply { set(index, updated) }
        persistPlaylists()
        return true
    }

    suspend fun setPlaylistCustomCover(playlistId: String, uri: Uri): Boolean = viewModelScope.async {
        playlistCoverEditMutex.withLock {
            if (!canEditPlaylists || playlists.value.none { it.id == playlistId }) return@withLock false
            if (!playlistRepository.setCustomCover(playlistId, uri)) return@withLock false
            playlists.value = playlists.value.map { playlist ->
                if (playlist.id == playlistId) {
                    playlist.copy(customCoverRevision = playlist.customCoverRevision + 1)
                } else {
                    playlist
                }
            }
            true
        }
    }.await()

    fun setFolderTrackSortConfig(folderKey: String, config: MusicSortConfig) {
        viewModelScope.launch {
            settingsRepository.setFolderTrackSortConfig(folderKey, config)
        }
    }

    fun setPlaylistSortConfig(playlistId: String, config: PlaylistSortConfig) {
        viewModelScope.launch {
            settingsRepository.setPlaylistSortConfig(playlistId, config)
        }
    }

    fun deletePlaylist(playlistId: String): Boolean {
        if (!canEditPlaylists) return false
        val currentPlaylists = playlists.value
        val updated = currentPlaylists.filterNot { it.id == playlistId }
        if (updated.size == currentPlaylists.size) return false
        playlists.value = updated
        deletedPlaylistCoverIds.add(playlistId)
        persistPlaylists()
        setPlaylistSortConfig(playlistId, PlaylistSortConfig())
        return true
    }

    fun addTracksToPlaylist(
        playlistId: String,
        tracks: List<MusicTrack>,
    ): Boolean {
        if (!canEditPlaylists || tracks.isEmpty()) return false
        val currentPlaylists = playlists.value
        val index = currentPlaylists.indexOfFirst { it.id == playlistId }
        if (index < 0) return false
        val current = currentPlaylists[index]
        val updated = addTracksToPlaylist(
            playlist = current,
            tracks = tracks,
            nowEpochMillis = System.currentTimeMillis().coerceAtLeast(0L),
            newEntryId = { UUID.randomUUID().toString() },
        )
        if (updated === current) return true
        playlists.value = currentPlaylists.toMutableList().apply { set(index, updated) }
        persistPlaylists()
        return true
    }

    fun removePlaylistEntries(
        playlistId: String,
        entryIds: Set<String>,
    ): Boolean {
        if (!canEditPlaylists) return false
        val currentPlaylists = playlists.value
        val index = currentPlaylists.indexOfFirst { it.id == playlistId }
        if (index < 0) return false
        val current = currentPlaylists[index]
        val updated = removePlaylistEntries(
            playlist = current,
            entryIds = entryIds,
            nowEpochMillis = System.currentTimeMillis().coerceAtLeast(0L),
        )
        if (updated === current) return false
        playlists.value = currentPlaylists.toMutableList().apply { set(index, updated) }
        persistPlaylists()
        return true
    }

    fun movePlaylistEntry(
        playlistId: String,
        orderedEntryIds: List<String>,
    ): Boolean {
        if (!canEditPlaylists) return false
        val currentPlaylists = playlists.value
        val index = currentPlaylists.indexOfFirst { it.id == playlistId }
        if (index < 0) return false
        val current = currentPlaylists[index]
        val updated = reorderPlaylistEntries(
            playlist = current,
            orderedEntryIds = orderedEntryIds,
            nowEpochMillis = System.currentTimeMillis().coerceAtLeast(0L),
        ) ?: return false
        if (updated === current) return true
        playlists.value = currentPlaylists.toMutableList().apply { set(index, updated) }
        persistPlaylists()
        return true
    }

    fun movePlaylists(orderedPlaylistIds: List<String>): Boolean {
        if (!canEditPlaylists) return false
        val current = playlists.value
        val updated = reorderPlaylists(current, orderedPlaylistIds) ?: return false
        if (updated === current) return true
        playlists.value = updated
        persistPlaylists()
        return true
    }

    private fun persistPlaylists() {
        playlistSaveQueue.enqueue(playlists.value)
    }

    internal fun setBackupLocation(tree: Uri?) = runBackupOperation(R.string.backup_location_error) { state ->
        state.copy(location = backupRepository.setLocation(tree), locationUnavailable = false)
    }

    internal fun refreshBackupLocation() {
        if (showBackupRecoveryError) {
            showBackupRecoveryError = false
            showBackupToast(R.string.backup_rollback_error)
        }
        val location = mutableBackupState.value.location
        if (location.tree == null) return
        viewModelScope.launch {
            val available = backupRepository.isLocationAvailable(location)
            val state = mutableBackupState.value
            if (!state.busy && state.location == location) {
                mutableBackupState.value = state.copy(locationUnavailable = !available)
            }
        }
    }

    internal fun backup() = runBackupOperation(R.string.backup_save_error) { state ->
        backupRepository.checkLocation(state.location)
        playlistsLoaded.first { it }
        val tracks = backupMatchingTracks()
        meloxApplication.checkpointListening?.invoke()
        backupRepository.save(playlists.value, tracks, currentAppLanguage(meloxApplication), state.location)
        showBackupToast(R.string.backup_saved)
        state
    }

    internal fun previewRestore(uri: Uri) = runBackupOperation(R.string.backup_restore_error) { state ->
        state.copy(
            restoreUri = uri,
            restorePreview = backupRepository.preview(uri),
            folderReplacements = emptyMap(),
        )
    }

    internal fun dismissBackupDialog() {
        val state = mutableBackupState.value
        if (!state.busy) mutableBackupState.value = state.copy(
            restoreUri = null, restorePreview = null, folderReplacements = emptyMap(), missingSongs = null,
        )
    }

    internal fun grantBackupScanFolder(original: String, replacement: Uri) {
        val state = mutableBackupState.value
        if (state.busy || state.restorePreview?.folders?.contains(original) != true) return
        try {
            backupRepository.grantFolder(replacement)
            mutableBackupState.value = state.copy(
                folderReplacements = state.folderReplacements + (original to replacement.toString()),
            )
        } catch (failure: Exception) {
            Log.w("MeloxBackup", "Could not grant restored scan folder", failure)
            showBackupToast(R.string.backup_scan_folder_error)
        }
    }

    internal fun restoreBackup(scope: BackupScope) {
        val choice = mutableBackupState.value
        val uri = choice.restoreUri ?: return
        if (choice.busy || choice.restorePreview?.scopes?.contains(scope) != true) return
        dismissBackupDialog()
        runBackupOperation(R.string.backup_restore_error) { state ->
            val reauthorized = choice.folderReplacements
            val tracks = backupMatchingTracks(if (scope.includes(BackupScope.SETTINGS)) reauthorized.values else emptyList())
            val previous = settingsRepository.loadSettings()
            val restore = suspend {
                if (scope.includes(BackupScope.PLAYLISTS)) {
                    withExclusivePlaylists {
                        val result = backupRepository.restore(scope, uri, playlists.value, tracks, reauthorized)
                        result.playlists?.let(::publishRestoredPlaylists)
                        result
                    }
                } else {
                    backupRepository.restore(scope, uri, emptyList(), tracks, reauthorized)
                }
            }
            val result = if (scope.includes(BackupScope.SETTINGS)) {
                hiddenFolderSaveMutex.withLock {
                    hiddenTrackSaveMutex.withLock {
                        try {
                            restore().also { restored -> restored.settings?.let { applyRestoredSettings(it, previous) } }
                        } catch (failure: BackupRollbackException) {
                            applyRestoredSettings(settingsRepository.loadSettings(), previous)
                            throw failure
                        }
                    }
                }
            } else restore()
            result.language?.let { language ->
                setAppLanguage(meloxApplication, language)
                backupRepository.finishRestoreLanguage()
            }
            if (result.unmatchedSongs > 0) {
                showBackupToast(R.string.backup_restored_unmatched, result.unmatchedSongs)
            } else {
                showBackupToast(R.string.backup_restored)
            }
            state
        }
    }

    internal fun previewMissingSongs() = runBackupOperation(R.string.backup_cleanup_error) { state ->
        if (!hasAudioPermission()) {
            showBackupToast(R.string.backup_cleanup_permission)
            return@runBackupOperation state
        }
        playlistsLoaded.first { it }
        val tracks = backupMatchingTracks(requireComplete = true)
        val missing = backupRepository.findMissingSongs(playlists.value, tracks, completeScan = hasAudioPermission())
        if (missing.isEmpty) {
            showBackupToast(R.string.backup_cleanup_empty)
            state
        } else state.copy(missingSongs = missing)
    }

    internal fun clearMissingSongs() {
        val choice = mutableBackupState.value
        val confirmed = choice.missingSongs ?: return
        if (choice.busy) return
        dismissBackupDialog()
        runBackupOperation(R.string.backup_cleanup_error) { state ->
            if (!hasAudioPermission()) {
                showBackupToast(R.string.backup_cleanup_permission)
                return@runBackupOperation state
            }
            val tracks = backupMatchingTracks(requireComplete = true)
            withExclusivePlaylists {
                val verified = backupRepository.findMissingSongs(playlists.value, tracks, completeScan = hasAudioPermission())
                val missing = MissingSongs(
                    confirmed.playlistEntries intersect verified.playlistEntries,
                    confirmed.history intersect verified.history,
                )
                if (missing.isEmpty) {
                    showBackupToast(R.string.backup_cleanup_empty)
                    return@withExclusivePlaylists state
                }
                val updated = backupRepository.clearMissingSongs(playlists.value, missing)
                if (updated != playlists.value) publishRestoredPlaylists(updated)
                showBackupToast(R.string.backup_cleanup_done)
                state
            }
        }
    }

    private suspend fun <T> withExclusivePlaylists(action: suspend () -> T): T {
        restoringPlaylists = true
        try {
            playlistsLoaded.first { it }
            return playlistCoverEditMutex.withLock {
                playlistSaveQueue.discardPendingWrites()
                try {
                    action().also { persistPlaylists() }
                } catch (failure: Exception) {
                    if (failure is BackupRollbackException) publishRestoredPlaylists(playlistRepository.load())
                    else persistPlaylists()
                    throw failure
                }
            }
        } finally {
            restoringPlaylists = false
        }
    }

    private suspend fun backupMatchingTracks(
        additionalFolders: Collection<String> = emptyList(),
        requireComplete: Boolean = false,
    ): List<MusicTrack> {
        if (!hasAudioPermission()) return emptyList()
        return try {
            val folders = (settingsRepository.loadSettings().customFolderUris + additionalFolders).toSet()
            val availableFolders = settingsRepository.availableBackupFolders(folders)
            musicRepository.backupSongCandidates(allLibraryTracks.value, availableFolders.toList())
        } catch (failure: Exception) {
            if (requireComplete || (failure !is IOException && failure !is SecurityException)) throw failure
            Log.w("MeloxBackup", "Could not verify song identities against the current music library", failure)
            emptyList()
        }
    }

    private fun publishRestoredPlaylists(restored: List<LocalPlaylist>) {
        val revision = System.nanoTime()
        playlists.value = restored.map { it.copy(customCoverRevision = revision) }
    }

    private fun applyRestoredSettings(restored: AppSettings, previous: AppSettings) {
        persistedHiddenFolderPaths = restored.blockedFolderPaths
        mutableHiddenFolderPaths.value = persistedHiddenFolderPaths
        persistedHiddenTrackUris = restored.hiddenTrackUris
        mutableHiddenTrackUris.value = persistedHiddenTrackUris
        mutableSleepTimerSelectionSeconds.value = restored.sleepTimerSeconds
        if (restored.highPrecisionOutput != previous.highPrecisionOutput) {
            playbackController.setHighPrecisionOutput(restored.highPrecisionOutput)
        }
        if (restored.playbackSpeed != previous.playbackSpeed) playbackController.setPlaybackSpeed(restored.playbackSpeed)
        if (restored.autoExtendSleepTimer != previous.autoExtendSleepTimer) {
            playbackController.setAutoExtendSleepTimer(restored.autoExtendSleepTimer)
        }
        if (restored.playbackPauseFade != previous.playbackPauseFade) {
            playbackController.setPlaybackPauseFade(restored.playbackPauseFade)
        }
        if (restored.customFolderUris != previous.customFolderUris || restored.skipShortAudio != previous.skipShortAudio) {
            viewModelScope.launch {
                val previousScan = scanJob
                if (previousScan != null) {
                    previousScan.cancelAndJoin()
                }
                librarySaveQueue.clear()
                if (hasAudioPermission()) {
                    startMusicScan(restoreCachedTracks = false, refreshAfterRestore = true, settingsOverride = restored)
                }
            }
        }
    }

    private fun showBackupToast(@StringRes message: Int, count: Int? = null) {
        mutableBackupToasts.tryEmit(BackupToast(message, count))
    }

    private fun runBackupOperation(@StringRes error: Int, action: suspend (BackupUiState) -> BackupUiState) {
        if (mutableBackupState.value.busy) return
        val state = mutableBackupState.value.copy(busy = true)
        mutableBackupState.value = state
        viewModelScope.launch {
            mutableBackupState.value = try {
                action(state).copy(busy = false)
            } catch (cancellation: CancellationException) {
                mutableBackupState.value = state.copy(busy = false)
                throw cancellation
            } catch (failure: Exception) {
                Log.w("MeloxBackup", "Backup operation failed", failure)
                val message = when (failure) {
                    is InvalidBackupException -> if (error == R.string.backup_restore_error) R.string.backup_invalid else error
                    is MissingBackupDataException -> R.string.backup_missing_selection
                    is BackupRollbackException -> R.string.backup_rollback_error
                    is BackupLocationUnavailableException -> R.string.backup_location_unavailable
                    else -> error
                }
                showBackupToast(message)
                state.copy(
                    busy = false,
                    locationUnavailable = state.locationUnavailable || failure is BackupLocationUnavailableException,
                )
            }
        }
    }

    private var biliLoginJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            mutableBiliAccount.value = runCatching { biliRepository.account() }.getOrNull()
        }
    }

    fun refreshBiliAccount() = viewModelScope.launch(Dispatchers.IO) {
        val endBiliBusy = beginBiliBusy()
        try {
            mutableBiliAccount.value = biliRepository.account()
        } catch (failure: Exception) {
            mutableBiliMessage.tryEmit(failure.message ?: "B站账号状态读取失败")
        } finally { endBiliBusy() }
    }

    fun beginBiliQrLogin() {
        biliLoginJob?.cancel()
        biliLoginJob = viewModelScope.launch(Dispatchers.IO) {
            mutableBiliQr.value = null
            mutableBiliQrStatus.value = "正在获取二维码…"
            // busy 只覆盖「生成二维码」这一次请求。二维码生成后要轮询 150 秒等待扫码，
            // 旧实现在整个轮询期间都占着 busy，导致打开面板后切到手机号登录时，
            // 「获取验证码」按钮会一直显示「发送中…」且不可点击。
            val endBiliBusy = beginBiliBusy()
            val qr = try {
                biliRepository.qrGenerate()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("MeloxBiliLogin", "二维码生成失败", failure)
                mutableBiliQrStatus.value = "二维码获取失败：${failure.message.orEmpty()}"
                return@launch
            } finally {
                endBiliBusy()
            }
            // 关键修复：二维码拿到后必须立刻写进状态，否则界面上的 qrBitmap 永远是 null，
            // 表现为「二维码加载不出来」。旧实现只把 qr 用在轮询里，从未回填 mutableBiliQr。
            mutableBiliQr.value = qr
            mutableBiliQrStatus.value = "等待使用哔哩哔哩 App 扫码"
            try {
                val expiresAt = System.currentTimeMillis() + 150_000L
                while (System.currentTimeMillis() < expiresAt) {
                    when (val status = biliRepository.qrPoll(qr.key)) {
                        com.smalljelly.melob.data.bili.BiliQrResult.Waiting -> mutableBiliQrStatus.value = "等待使用哔哩哔哩 App 扫码"
                        com.smalljelly.melob.data.bili.BiliQrResult.Scanned -> mutableBiliQrStatus.value = "已扫码，请在手机上确认登录"
                        com.smalljelly.melob.data.bili.BiliQrResult.Expired -> { mutableBiliQrStatus.value = "二维码已过期，请重新生成"; return@launch }
                        is com.smalljelly.melob.data.bili.BiliQrResult.Confirmed -> {
                            mutableBiliAccount.value = status.account
                            biliHistoryReporter.resetAuth()
                            mutableBiliQrStatus.value = "登录成功：${status.account.name}"
                            mutableBiliMessage.tryEmit("哔哩哔哩登录成功")
                            return@launch
                        }
                    }
                }
                mutableBiliQrStatus.value = "二维码已过期，请重新生成"
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                Log.w("MeloxBiliLogin", "二维码登录轮询失败", failure)
                mutableBiliQrStatus.value = "登录失败：${failure.message.orEmpty()}"
            }
        }
    }

    fun setBiliPhone(phone: String) { mutableBiliPhone.value = phone }

    fun beginBiliSmsLogin(phone: String) = viewModelScope.launch(Dispatchers.IO) {
        mutableBiliPhone.value = phone
        val endBiliBusy = beginBiliBusy()
        try {
            val captcha = biliRepository.loginCaptcha()
            mutableBiliSmsCaptchaKey.value = null
            if (captcha.gt.isNullOrBlank() || captcha.challenge.isNullOrBlank()) {
                // 未触发极验：直接发送短信，用户只需填手机号和验证码。
                mutableBiliCaptcha.value = null
                val key = biliRepository.sendSms(phone, captcha.token, "", "", "")
                mutableBiliMessage.tryEmit("短信验证码已发送")
                mutableBiliSmsCaptchaKey.value = key
            } else {
                // 需要滑块验证：交给界面弹出极验，完成后回传 challenge/validate/seccode。
                mutableBiliCaptcha.value = captcha
            }
        } catch (failure: Exception) {
            mutableBiliMessage.tryEmit(failure.message ?: "获取登录验证码失败")
        } finally { endBiliBusy() }
    }

    /** 取消极验滑块，回到手机号输入。 */
    fun cancelBiliSmsCaptcha() { mutableBiliCaptcha.value = null }

    fun sendBiliSms(phone: String, challenge: String, validate: String, seccode: String) = viewModelScope.launch(Dispatchers.IO) {
        val endBiliBusy = beginBiliBusy()
        try {
            val priorKey = mutableBiliSmsCaptchaKey.value
            if (!priorKey.isNullOrBlank()) {
                mutableBiliMessage.tryEmit("验证码已发送，请直接填写短信验证码")
                return@launch
            }
            val captcha = mutableBiliCaptcha.value ?: error("请先初始化短信登录")
            val key = biliRepository.sendSms(phone, captcha.token, challenge, validate, seccode)
            mutableBiliMessage.tryEmit("短信验证码已发送")
            mutableBiliSmsCaptchaKey.value = key
            mutableBiliCaptcha.value = null
        } catch (failure: Exception) {
            mutableBiliMessage.tryEmit(failure.message ?: "发送验证码失败")
        } finally { endBiliBusy() }
    }

    fun finishBiliSmsLogin(phone: String, smsCode: String, captchaKey: String) = viewModelScope.launch(Dispatchers.IO) {
        val endBiliBusy = beginBiliBusy()
        try {
            mutableBiliAccount.value = biliRepository.loginSms(phone, smsCode, captchaKey)
            mutableBiliSmsCaptchaKey.value = null
            biliHistoryReporter.resetAuth()
            mutableBiliMessage.tryEmit("哔哩哔哩登录成功")
        } catch (failure: Exception) {
            mutableBiliMessage.tryEmit(failure.message ?: "短信登录失败")
        } finally { endBiliBusy() }
    }

    fun logoutBili() = viewModelScope.launch(Dispatchers.IO) {
        biliLoginJob?.cancel()
        biliRepository.logout()
        // 观看历史同步也跟着清掉凭据缓存，重新登录后才会再发请求。
        biliHistoryReporter.resetAuth()
        mutableBiliAccount.value = null
        mutableBiliSmsCaptchaKey.value = null
        mutableBiliFolders.value = emptyList()
        mutableBiliCollectedFolders.value = emptyList()
        mutableBiliFolderContents.value = null
        biliFolderCache.clear()
        mutableBiliQr.value = null
        mutableBiliQrStatus.value = "已退出登录"
    }

    fun loadBiliFolders() = viewModelScope.launch(Dispatchers.IO) {
        val endBiliBusy = beginBiliBusy()
        try {
            mutableBiliAccount.value = biliRepository.account()
            mutableBiliFolders.value = biliRepository.favFolders()
            // 加载数量不再用 toast 提示：列表本身就是结果。
        } catch (failure: Exception) {
            mutableBiliMessage.tryEmit(failure.message ?: "收藏夹加载失败")
        } finally { endBiliBusy() }
    }

    /** 音乐库「收藏合集」栏。 */
    fun loadBiliCollectedFolders() = viewModelScope.launch(Dispatchers.IO) {
        val endBiliBusy = beginBiliBusy()
        try {
            mutableBiliAccount.value = biliRepository.account()
            mutableBiliCollectedFolders.value = biliRepository.favCollectedFolders()
        } catch (failure: Exception) {
            mutableBiliMessage.tryEmit(failure.message ?: "收藏合集加载失败")
        } finally { endBiliBusy() }
    }

    /** 音乐库首次进入时同时拉取两个栏目的列表。 */
    fun loadBiliLibrary() = viewModelScope.launch(Dispatchers.IO) {
        val endBiliBusy = beginBiliBusy()
        try {
            val account = biliRepository.account()
            mutableBiliAccount.value = account
            if (account != null) {
                mutableBiliFolders.value = runCatching { biliRepository.favFolders() }.getOrDefault(emptyList())
                mutableBiliCollectedFolders.value = runCatching { biliRepository.favCollectedFolders() }.getOrDefault(emptyList())
            }
        } finally { endBiliBusy() }
    }

    /** 打开收藏详情前先清空，避免上一份内容在形变过程中闪现。 */
    fun clearBiliFolderContents() {
        mutableBiliFolderContents.value = null
    }

    // 收藏夹内容缓存：同一个收藏夹再次打开直接用缓存，不再重复请求。
    // 参考 MeiloB：来回切换收藏夹不应该每次都转圈。
    private class CachedBiliFolder(
        val contents: com.smalljelly.melob.data.bili.BiliFolderContents,
        val page: Int,
    )

    private val biliFolderCache = LinkedHashMap<Long, CachedBiliFolder>()
    /** 收藏夹加载代际号：切收藏夹时自增，旧请求的结果据此丢弃。 */
    private var biliFolderGeneration = 0L
    private var biliFolderJob: Job? = null

    private fun putBiliFolderCache(folderId: Long, value: CachedBiliFolder) {
        biliFolderCache.remove(folderId)
        biliFolderCache[folderId] = value
        while (biliFolderCache.size > BILI_FOLDER_CACHE_LIMIT) {
            val oldest = biliFolderCache.keys.firstOrNull() ?: break
            biliFolderCache.remove(oldest)
        }
    }

    /**
     * 打开收藏详情：命中缓存则直接展示，不再请求；
     * 未命中才清空并拉第一页。
     */
    fun openBiliFolder(folder: com.smalljelly.melob.data.bili.BiliFolder, forceRefresh: Boolean = false) {
        // 每次打开都开新代：快速从 A 切到 B 时，A 的慢响应回来会被代际号挡掉，
        // 否则会把 A 的内容写进当前页、还覆盖掉 B 的缓存条目。
        biliFolderGeneration += 1
        biliFolderJob?.cancel()
        val cached = biliFolderCache[folder.id]
        if (!forceRefresh && cached != null) {
            mutableBiliFolderContents.value = cached.contents
            return
        }
        mutableBiliFolderContents.value = null
        loadBiliFolder(folder, 1)
    }

    /** 继续加载缓存里记录的下一页。 */
    fun loadMoreBiliFolder(folder: com.smalljelly.melob.data.bili.BiliFolder) {
        // 只看「本收藏夹是否正在加载更多」，不再被其他 B 站操作（登录、同步）挡住。
        if (mutableBiliFolderLoadingMore.value) return
        val page = biliFolderCache[folder.id]?.page ?: 0
        loadBiliFolder(folder, page + 1)
    }

    fun loadBiliFolder(folder: com.smalljelly.melob.data.bili.BiliFolder, page: Int = 1) {
        val generation = biliFolderGeneration
        biliFolderJob = viewModelScope.launch(Dispatchers.IO) {
        val endBiliBusy = beginBiliBusy()
        if (page > 1) mutableBiliFolderLoadingMore.value = true
        try {
            val next = biliRepository.favEntryPage(folder.id, page)
            // 期间用户已经切到别的收藏夹：这份结果直接丢弃，不写状态也不污染缓存。
            if (generation != biliFolderGeneration) return@launch
            val old = if (page == 1) {
                emptyList()
            } else {
                biliFolderCache[folder.id]?.contents?.tracks.orEmpty()
            }
            val contents = next.copy(tracks = (old + next.tracks).distinctBy { it.mediaId })
            mutableBiliFolderContents.value = contents
            putBiliFolderCache(folder.id, CachedBiliFolder(contents, page))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (generation != biliFolderGeneration) return@launch
            mutableBiliMessage.tryEmit(failure.message ?: "收藏夹内容加载失败")
        } finally {
            if (generation == biliFolderGeneration) {
                if (page > 1) mutableBiliFolderLoadingMore.value = false
            }
            endBiliBusy()
        }
        }
    }

    fun syncBiliFolder(folder: com.smalljelly.melob.data.bili.BiliFolder) = viewModelScope.launch(Dispatchers.IO) {
        val endBiliBusy = beginBiliBusy()
        try {
            val (title, tracks) = biliRepository.syncFavFolder(folder.id)
            val localTracks = tracks.map(com.smalljelly.melob.data.bili.BiliTrack::asMusicTrack)
            val playlistName = "B站收藏 · ${folder.id} · ${title.ifBlank { folder.title }}"
            val playlistId = withContext(Dispatchers.Main.immediate) {
                createPlaylist(playlistName, localTracks)
            }
            if (playlistId == null) {
                mutableBiliMessage.tryEmit("已读取 ${tracks.size} 首，但本地歌单尚未就绪，请稍后重试")
            } else {
                mutableBiliMessage.tryEmit("已同步 ${tracks.size} 首到本地歌单「$playlistName」")
            }
        } catch (failure: Exception) {
            mutableBiliMessage.tryEmit(failure.message ?: "收藏夹同步失败")
        } finally { endBiliBusy() }
    }

    fun playBiliFavorites(tracks: List<com.smalljelly.melob.data.bili.BiliTrack>, startIndex: Int) = playBiliTracks(tracks, startIndex)

    private val mutableBiliHomeFeed = MutableStateFlow<List<com.smalljelly.melob.data.bili.BiliTrack>>(emptyList())
    val biliHomeFeed: StateFlow<List<com.smalljelly.melob.data.bili.BiliTrack>> = mutableBiliHomeFeed.asStateFlow()
    private val mutableBiliHomeLoading = MutableStateFlow(false)
    val biliHomeLoading: StateFlow<Boolean> = mutableBiliHomeLoading.asStateFlow()
    /** 首页加载失败原因；null 表示没有错误（可能是真的没内容）。 */
    private val mutableBiliHomeError = MutableStateFlow<String?>(null)
    val biliHomeError: StateFlow<String?> = mutableBiliHomeError.asStateFlow()
    /** 首页：B 站音乐区投稿流（排行 + 最新）。 */
    fun loadBiliHomeFeed(force: Boolean = false) {
        if (mutableBiliHomeLoading.value) return
        if (!force && mutableBiliHomeFeed.value.isNotEmpty()) return
        mutableBiliHomeLoading.value = true
        mutableBiliHomeError.value = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val feed = biliRepository.musicZone()
                if (feed.isNotEmpty()) {
                    mutableBiliHomeFeed.value = feed
                    mutableBiliHomeError.value = null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // 首页流失败不打断页面，保留上一次成功的内容，但把原因记下来给界面显示。
                // 无网络时这是常态，用 info 级别记录，避免刷屏成 error 日志。
                Log.i("MeloxBiliHome", "B站首页加载失败：${failure.message.orEmpty()}")
                mutableBiliHomeError.value = failure.message ?: "B站首页加载失败"
            } finally {
                mutableBiliHomeLoading.value = false
            }
        }
    }

    /** 最近一次发起的搜索词；返回搜索页重建页面时同词不重复请求、不闪加载态。 */
    private var biliSearchQuery: String? = null

    fun searchBiliMusic(keyword: String) {
        val query = keyword.trim()
        if (query.isEmpty()) {
            biliSearchQuery = null
            mutableBiliError.value = null
            mutableBiliLoading.value = false
            return
        }
        // 同一搜索词已有结果或正在请求时直接复用，避免从 UP 主页返回搜索页时重新拉取。
        if (query == biliSearchQuery &&
            (mutableBiliLoading.value || mutableBiliTracks.value.isNotEmpty())
        ) {
            return
        }
        biliSearchQuery = query
        // 新搜索必须取消上一次：否则慢请求后完成，会把旧结果或旧错误盖在新结果上，
        // 表现就是「有结果的同时还显示搜索失败」。
        biliSearchJob?.cancel()
        val generation = ++biliSearchGeneration
        // 立即进入加载态：请求返回前不应闪现上一次的结果或「没有找到」空态。
        mutableBiliLoading.value = true
        mutableBiliError.value = null
        mutableBiliTracks.value = emptyList()
        biliSearchJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                // 输入防抖放在这里，调用方不必各自 delay；加载态从输入那一刻就已生效。
                delay(BILI_SEARCH_DEBOUNCE_MS)
                val tracks = biliRepository.search(query)
                if (generation != biliSearchGeneration) return@launch
                mutableBiliTracks.value = tracks
                mutableBiliError.value = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (generation != biliSearchGeneration) return@launch
                mutableBiliError.value = failure.message ?: "B站搜索失败"
                mutableBiliTracks.value = emptyList()
            } finally {
                if (generation == biliSearchGeneration) mutableBiliLoading.value = false
            }
        }
    }

    private var biliQueueExpandJob: Job? = null
    /** aid -> 已知分P数量（1 表示单P）；未探测过的视频不在表里。 */
    private val mutableBiliPartCounts = MutableStateFlow<Map<Long, Int>>(emptyMap())
    val biliPartCounts: StateFlow<Map<Long, Int>> = mutableBiliPartCounts.asStateFlow()

    private fun rememberBiliPartCount(aid: Long, count: Int) {
        if (aid <= 0L) return
        val normalized = count.coerceAtLeast(1)
        if (mutableBiliPartCounts.value[aid] == normalized) return
        mutableBiliPartCounts.value = mutableBiliPartCounts.value + (aid to normalized)
    }

    private fun biliAidFromQueueItem(item: com.smalljelly.melob.model.PlaybackQueueItem): Long? {
        if (!item.contentUri.startsWith(BILI_ID_PREFIX)) return null
        return item.trackId?.takeIf { it > 0L }
            ?: item.contentUri.removePrefix(BILI_ID_PREFIX).substringBefore('_').toLongOrNull()
    }

    /**
     * 播放列表里点击某个 B 站视频条目时探测它是否有分P：
     * 多P则记录分P数（列表随即显示展开按钮），单P记为 1（不显示按钮）。
     */
    fun probeBiliQueueItem(item: com.smalljelly.melob.model.PlaybackQueueItem) {
        val aid = biliAidFromQueueItem(item) ?: return
        if (mutableBiliPartCounts.value.containsKey(aid)) return
        viewModelScope.launch {
            val fetched = try {
                withTimeoutOrNull(BILI_PARTS_EXPAND_TIMEOUT_MS) {
                    biliRepository.videoParts(aid, "")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            } ?: return@launch
            rememberBiliPartCount(aid, fetched.size.coerceAtLeast(1))
        }
    }

    /**
     * 播放列表里点某个 B 站视频的「展开分P」：按需拉取该视频的分P并原地替换队列条目。
     * 单P视频记录为 1 后隐藏展开按钮；拉取失败保持原样。
     */
    fun expandBiliQueueItem(index: Int, item: com.smalljelly.melob.model.PlaybackQueueItem) {
        val aid = biliAidFromQueueItem(item) ?: return
        viewModelScope.launch {
            val fetched = try {
                withTimeoutOrNull(BILI_PARTS_EXPAND_TIMEOUT_MS) {
                    biliRepository.videoParts(aid, "")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            } ?: return@launch
            rememberBiliPartCount(aid, fetched.size.coerceAtLeast(1))
            if (fetched.size <= 1) return@launch
            val latestIndex = playbackState.value.queue.indexOfFirst { it.mediaId == item.mediaId }
            if (latestIndex < 0) return@launch
            playbackController.replaceBiliQueueItemWithParts(latestIndex, item.mediaId, fetched)
        }
    }

    fun playBiliTracks(tracks: List<com.smalljelly.melob.data.bili.BiliTrack>, startIndex: Int) {
        if (startIndex !in tracks.indices) return
        val selected = tracks[startIndex]
        biliQueueExpandJob?.cancel()
        biliQueueExpandJob = viewModelScope.launch {
            // 分 P 视频：把所选视频展开成多个分 P 放进队列，用户可在播放列表里直接切换。
            val fetched = try {
                withTimeoutOrNull(BILI_PARTS_FETCH_TIMEOUT_MS) {
                    biliRepository.videoParts(selected.aid, selected.bvid)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
            if (fetched != null) rememberBiliPartCount(selected.aid, fetched.size.coerceAtLeast(1))
            val parts = fetched.orEmpty()
            if (parts.size <= 1) {
                playbackController.playBiliQueue(tracks, startIndex)
                return@launch
            }
            val selectedPart = parts.indexOfFirst { selected.cid > 0L && it.cid == selected.cid }
                .takeIf { it >= 0 } ?: 0
            val expanded = buildList(tracks.size - 1 + parts.size) {
                addAll(tracks.subList(0, startIndex))
                addAll(parts)
                addAll(tracks.subList(startIndex + 1, tracks.size))
            }
            playbackController.playBiliQueue(expanded, startIndex + selectedPart)
        }
    }

    fun playTracks(
        tracks: List<MusicTrack>,
        startIndex: Int,
    ) {
        val visible = visibleMusicTracks(tracks, hiddenFolderPaths.value, hiddenTrackUris.value)
        if (visible.isEmpty()) return
        val retainedUris = visible.mapTo(HashSet(), MusicTrack::contentUri)
        val sourceIndices = tracks.indices.filter { tracks[it].contentUri in retainedUris }
        val nextSourceIndex = sourceIndices.firstOrNull { it >= startIndex } ?: sourceIndices.first()
        playbackController.playQueue(visible, sourceIndices.indexOf(nextSourceIndex))
    }

    fun shuffleTracks(tracks: List<MusicTrack>) {
        val visible = visibleMusicTracks(tracks, hiddenFolderPaths.value, hiddenTrackUris.value)
        if (visible.isEmpty()) return
        playbackController.playQueue(
            tracks = visible,
            startIndex = visible.indices.random(),
            requestedMode = PlaybackMode.RANDOM,
        )
    }

    fun refreshTrackAfterExternalEdit(trackId: Long) {
        val track = allLibraryTracks.value.firstOrNull { it.id == trackId } ?: return
        val request = libraryUpdates.beginTagRefresh(track.contentUri)
        viewModelScope.launch {
            try {
                val refreshedTrack = musicRepository.refreshTrackTags(track)
                val beforeUpdate = libraryUpdates.revision
                if (refreshedTrack != null && libraryUpdates.acceptTagRefresh(refreshedTrack, request)) {
                    val currentTracks = allLibraryTracks.value
                    if (currentTracks.any { it.contentUri == track.contentUri }) {
                        allLibraryTracks.value = libraryUpdates.reconcile(currentTracks, beforeUpdate)
                        librarySaveQueue.enqueue(allLibraryTracks.value)
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Keep the last valid library metadata when the edited file cannot be read.
            } finally {
                if (playbackState.value.currentItem?.trackId == trackId) {
                    lyricsRefreshRevision.value += 1L
                }
                playbackController.refreshPlaybackLyrics(track.contentUri)
            }
        }
    }

    fun playHomeRecommendation(
        selectedTrack: MusicTrack,
        loadedRecommendations: List<MusicTrack>,
    ) {
        if (visibleMusicTracks(listOf(selectedTrack), hiddenFolderPaths.value, hiddenTrackUris.value).isEmpty()) return
        playbackController.playHomeRecommendation(
            selectedTrack = selectedTrack,
            loadedRecommendations = loadedRecommendations,
            allTracks = library.value.tracks,
        )
    }

    fun applyStartupPlayback(allowAutoPlay: Boolean) {
        playbackController.applyStartupPlayback(allowAutoPlay)
    }

    fun playExternalAudio(uri: Uri) {
        playbackController.playExternal(uri)
    }

    fun togglePlayPause() = playbackController.togglePlayPause()

    fun seekTo(positionMs: Long) = playbackController.seekTo(positionMs)

    fun previous() = playbackController.previous()

    fun next() = playbackController.next()

    fun cyclePlaybackMode() = playbackController.cyclePlaybackMode()

    fun setPlaybackSpeed(speed: Float) {
        playbackController.setPlaybackSpeed(speed)
        viewModelScope.launch { settingsRepository.setPlaybackSpeed(speed) }
    }

    val highPrecisionOutput = playbackController.highPrecisionOutput

    fun setHighPrecisionOutput(enabled: Boolean) {
        playbackController.setHighPrecisionOutput(enabled)
        viewModelScope.launch { settingsRepository.setHighPrecisionOutput(enabled) }
    }

    fun setSleepTimerSelectionSeconds(seconds: Int) {
        val value = seconds.coerceIn(0, 86_399)
        mutableSleepTimerSelectionSeconds.value = value
        viewModelScope.launch { settingsRepository.setSleepTimerSeconds(value) }
    }

    fun startSleepTimer(seconds: Int) = playbackController.startSleepTimer(seconds)

    fun cancelSleepTimer() = playbackController.cancelSleepTimer()

    fun acknowledgeSleepTimerInterruption() = playbackController.acknowledgeSleepTimerInterruption()

    fun setAutoExtendSleepTimer(enabled: Boolean) {
        playbackController.setAutoExtendSleepTimer(enabled)
        viewModelScope.launch { settingsRepository.setAutoExtendSleepTimer(enabled) }
    }

    fun setPlaybackPauseFade(enabled: Boolean) {
        playbackController.setPlaybackPauseFade(enabled)
        viewModelScope.launch { settingsRepository.setPlaybackPauseFade(enabled) }
    }

    fun setTrackTransitionMode(mode: com.smalljelly.melob.model.TrackTransitionMode) {
        viewModelScope.launch { settingsRepository.setTrackTransitionMode(mode) }
    }

    fun setCrossfadeSeconds(seconds: Int) {
        viewModelScope.launch { settingsRepository.setCrossfadeSeconds(seconds) }
    }

    fun setEqualizerGain(band: Int, gain: Float) {
        viewModelScope.launch { settingsRepository.setEqualizerGain(band, gain) }
    }

    fun resetEqualizer() {
        viewModelScope.launch { settingsRepository.resetEqualizer() }
    }

    fun setReplayGainEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setReplayGainEnabled(enabled) }
    }

    fun setAudioFocusEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAudioFocusEnabled(enabled) }
    }

    fun setTransientAudioFocusBehavior(behavior: TransientAudioFocusBehavior) {
        viewModelScope.launch { settingsRepository.setTransientAudioFocusBehavior(behavior) }
    }

    fun setAutoPlayOnStart(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoPlayOnStart(enabled) }
    }

    fun setTerminateOnTaskRemoved(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setTerminateOnTaskRemoved(enabled) }
    }

    fun setShowNotificationPlaybackModeButton(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowNotificationPlaybackModeButton(enabled) }
    }

    fun setShowNotificationCloseButton(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowNotificationCloseButton(enabled) }
    }

    fun insertIntoQueue(
        tracks: List<MusicTrack>,
        position: QueueInsertion,
        onAdded: () -> Unit,
    ) {
        val visibleTracks = visibleMusicTracks(tracks, hiddenFolderPaths.value, hiddenTrackUris.value)
        playbackController.insertTracks(visibleTracks, position) {
            mutableQueueActionMessages.tryEmit(
                if (tracks.size == 1 && position == QueueInsertion.AFTER_CURRENT) {
                    R.string.music_play_next_confirmation
                } else {
                    R.string.music_add_to_queue_confirmation
                },
            )
            onAdded()
        }
    }

    fun jumpToQueueItem(index: Int) = playbackController.jumpTo(index)

    fun moveQueueItem(fromIndex: Int, toIndex: Int) =
        playbackController.move(fromIndex, toIndex)

    fun removeQueueItem(index: Int) = playbackController.remove(index)

    /** 播放列表页的「倒序播放」：把后续队列反向排列�?*/
    fun reverseQueue() = playbackController.reverseUpcomingQueue()

    fun clearQueue() = playbackController.clear()

    fun clearMusicLibrary() {
        if (scanJob?.isActive == true) return
        libraryUpdates.clear()
        playbackController.clear()
        allLibraryTracks.value = emptyList()
        scanStatus.value = ScanStatus.Idle
        scanGeneration.value += 1L
        librarySaveQueue.clear()
    }

    fun scanMusic() {
        if (!hasAudioPermission()) {
            markPermissionRequired()
            return
        }
        startMusicScan(
            restoreCachedTracks = false,
            refreshAfterRestore = true,
            notifyUser = true,
        )
    }

    private fun startMusicScan(
        restoreCachedTracks: Boolean,
        refreshAfterRestore: Boolean,
        notifyUser: Boolean = false,
        settingsOverride: AppSettings? = null,
    ) {
        // The UI invokes commands on the main thread, so this debounces repeated scan taps.
        if (scanJob?.isActive == true) return

        // Publish loading before launch so an empty initial list can never render as confirmed empty.
        scanStatus.value = ScanStatus.Scanning
        scanJob = viewModelScope.launch {
            val scanRevision = libraryUpdates.revision
            val settings = settingsOverride ?: loadedSettings.value.value
            val cachedTracks = if (restoreCachedTracks) {
                try {
                    musicRepository.loadCachedMusic()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
            if (cachedTracks != null) {
                allLibraryTracks.value = libraryUpdates.reconcile(cachedTracks, scanRevision)
                if (!refreshAfterRestore) {
                    scanStatus.value = ScanStatus.Success(allLibraryTracks.value.size)
                    scanGeneration.value += 1L
                    return@launch
                }
            }
            if (restoreCachedTracks && !refreshAfterRestore) {
                scanStatus.value = ScanStatus.Idle
                return@launch
            }

            val previousTracks = allLibraryTracks.value
            try {
                val scannedTracks = musicRepository.scanMusic(
                    previousTracks = previousTracks,
                    refreshAudioProperties = false,
                    customFolderUris = settings.customFolderUris,
                    skipShortAudio = settings.skipShortAudio,
                    onInitialTracks = { initialTracks ->
                        withContext(Dispatchers.Main.immediate) {
                            allLibraryTracks.value = libraryUpdates.reconcile(initialTracks, scanRevision)
                        }
                    },
                )
                val retainedTracks = libraryUpdates.reconcile(scannedTracks, scanRevision)
                val libraryChanged = retainedTracks != previousTracks
                allLibraryTracks.value = retainedTracks
                if (libraryChanged) {
                    librarySaveQueue.enqueue(retainedTracks)
                }
                scanStatus.value = ScanStatus.Success(retainedTracks.size)
                scanGeneration.value += 1L
                if (shouldEmitScanCompletion(libraryChanged, notifyUser)) {
                    val visibleCount = withContext(Dispatchers.Default) {
                        visibleMusicTracks(retainedTracks, hiddenFolderPaths.value, hiddenTrackUris.value).size
                    }
                    mutableScanCompletionEvents.emit(visibleCount)
                }
                if (shouldEmitScanNoChanges(libraryChanged, notifyUser)) {
                    mutableScanNoChangesEvents.emit(Unit)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                // A failed refresh keeps the last successful list visible.
                allLibraryTracks.value = libraryUpdates.reconcile(previousTracks, scanRevision)
                if (libraryUpdates.revision > scanRevision) {
                    librarySaveQueue.enqueue(allLibraryTracks.value)
                }
                scanStatus.value = ScanStatus.Error(
                    exception.message.orEmpty(),
                )
            }
        }
    }

    fun markPermissionRequired() {
        scanStatus.value = ScanStatus.PermissionRequired
    }

    private fun hasAudioPermission(): Boolean {
        // Android 13 split audio access from the legacy shared-storage permission.
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(
            getApplication(),
            permission,
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun onCleared() {
        playbackController.release()
        super.onCleared()
    }
}

internal fun shouldEmitScanNoChanges(
    libraryChanged: Boolean,
    notifyIfUnchanged: Boolean,
): Boolean = !libraryChanged && notifyIfUnchanged

/** 收藏夹内容缓存容量：按最近使用淘汰，避免无限增长。 */
private const val BILI_FOLDER_CACHE_LIMIT = 12

internal fun shouldEmitScanCompletion(
    libraryChanged: Boolean,
    notifyUser: Boolean,
): Boolean = libraryChanged && notifyUser
