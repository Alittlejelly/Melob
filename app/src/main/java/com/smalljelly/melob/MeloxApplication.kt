package com.smalljelly.melob

import android.app.Application
import android.content.ComponentCallbacks2
import android.util.Log
import com.smalljelly.melob.data.backup.BackupRepository
import com.smalljelly.melob.data.backup.RESTORE_JOURNAL_DIRECTORY
import com.smalljelly.melob.data.playback.ListeningStatisticsStore
import com.smalljelly.melob.data.repository.PlaylistRepository
import com.smalljelly.melob.data.repository.LyricsRepository
import com.smalljelly.melob.data.repository.SettingsRepository
import com.smalljelly.melob.data.bili.BiliRepository
import com.smalljelly.melob.data.bili.BiliLyricsRepository
import com.smalljelly.melob.memory.FairMemoryManager
import com.smalljelly.melob.ui.component.library.trimArtworkMemoryCache
import com.smalljelly.melob.ui.component.playback.trimBlurredArtworkMemoryCache
import com.smalljelly.melob.ui.locale.setAppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class MeloxApplication : Application() {
    internal val listeningStatistics by lazy { ListeningStatisticsStore(this) }
    internal val playlistRepository by lazy { PlaylistRepository(this) }
    internal val lyricsRepository by lazy { LyricsRepository(this) }
    internal val settingsRepository by lazy { SettingsRepository(this) }
    internal val biliRepository by lazy { BiliRepository(this) }
    internal val biliLyricsRepository by lazy { BiliLyricsRepository(biliRepository) }
    internal val backupRepository by lazy { BackupRepository(this, playlistRepository, settingsRepository) { listeningStatistics } }

    /**
     * 进程级共享 ViewModel：主界面与背屏 [com.smalljelly.melob.ui.rear.RearScreenActivity]
     * 共用同一个实例，背屏只展示播放器界面，不复制播放器与媒体连接。
     */
    internal val sharedViewModel: com.smalljelly.melob.ui.viewmodel.MeloxViewModel by lazy {
        com.smalljelly.melob.ui.viewmodel.MeloxViewModel(this)
    }
    internal var checkpointListening: (() -> Unit)? = null
    internal var backupRecoveryFailed = false
        private set

    internal lateinit var fairMemoryManager: FairMemoryManager
        private set

    /** 设置首值是否已经从磁盘读到（供「等设置加载完」的门控判断）。 */
    @Volatile
    internal var settingsPreloaded = false
        private set

    /** 进程级后台协程作用域：只用于预热缓存，不承载业务。 */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        com.smalljelly.melob.rear.RearScreenProjection.initialize(this)
        if (noBackupFilesDir.resolve(RESTORE_JOURNAL_DIRECTORY).isDirectory) {
            try {
                val language = runBlocking(Dispatchers.IO) { backupRepository.recoverInterruptedRestore() }
                if (language != null) {
                    setAppLanguage(this, language)
                    runBlocking { backupRepository.finishRestoreLanguage() }
                }
            } catch (failure: Exception) {
                backupRecoveryFailed = true
                Log.e("MeloxBackup", "Could not recover interrupted restore", failure)
            }
        }
        fairMemoryManager = FairMemoryManager(::trimImageCaches)
        fairMemoryManager.register(this)
        // 后台预热设置首值：PlaybackService.onCreate 需要同步拿到设置来建播放器，
        // 有了这份缓存就不必在主线程 runBlocking 读 DataStore。
        appScope.launch {
            settingsRepository.settings.collect {
                settingsRepository.loadedSettings.value = it
                settingsPreloaded = true
            }
        }
        appScope.launch {
            settingsRepository.playbackHiddenTrackUris.collect {
                settingsRepository.loadedHiddenTrackUris.value = it
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when (level) {
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                trimArtworkMemoryCache(severe = false)
                trimBlurredArtworkMemoryCache()
            }
            else -> trimImageCaches()
        }
    }

    @Suppress("DEPRECATION")
    override fun onLowMemory() {
        super.onLowMemory()
        trimImageCaches()
    }

    private fun trimImageCaches() {
        trimArtworkMemoryCache()
        trimBlurredArtworkMemoryCache()
    }
}
