package com.smalljelly.melob.ui

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.os.Build
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.State
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smalljelly.melob.model.isDuetForMedia
import com.smalljelly.melob.R
import com.smalljelly.melob.ui.component.*
import com.smalljelly.melob.data.library.AlbumGroup
import com.smalljelly.melob.data.library.searchMatch
import com.smalljelly.melob.data.library.SongSearchFields
import com.smalljelly.melob.data.library.MusicSortConfig
import com.smalljelly.melob.data.library.MusicSortField
import com.smalljelly.melob.data.library.AlbumSortConfig
import com.smalljelly.melob.data.library.AlbumSortField
import com.smalljelly.melob.data.library.AlbumGridStyle
import com.smalljelly.melob.data.library.ArtistGroup
import com.smalljelly.melob.data.library.ArtistSortConfig
import com.smalljelly.melob.data.library.ArtistSortField
import com.smalljelly.melob.data.library.FolderSortConfig
import com.smalljelly.melob.data.library.INTERNAL_STORAGE_ROOT
import com.smalljelly.melob.data.library.internalStorageDirectoryTrail
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.basic.BreadcrumbItem
import com.smalljelly.melob.data.library.FolderSortField
import com.smalljelly.melob.ui.viewmodel.withHiddenFolders
import com.smalljelly.melob.model.BottomBarStyle
import com.smalljelly.melob.model.normalizeCustomBackgroundDimPercent
import com.smalljelly.melob.model.DefaultHomePage
import com.smalljelly.melob.model.DynamicColorSource
import com.smalljelly.melob.model.PlaybackBackgroundStyle
import com.smalljelly.melob.model.usesDarkPlaybackBackground
import com.smalljelly.melob.model.ScanStatus
import com.smalljelly.melob.model.MusicTrack
import com.smalljelly.melob.ui.component.animation.InteractiveHighlight
import com.smalljelly.melob.ui.component.playback.playerSheetBarAlpha
import com.smalljelly.melob.ui.component.playback.playerSheetMiniContentAlpha
import com.smalljelly.melob.ui.component.GlassMenuLayer
import com.smalljelly.melob.ui.component.LocalGlassMenus
import com.smalljelly.melob.ui.component.GlassMenuEntry
import com.smalljelly.melob.ui.component.LocalBottomSheetBlurBackdrop
import com.smalljelly.melob.ui.component.LocalRootOverlayBackdropConsumers
import com.smalljelly.melob.ui.component.captureRootOverlayBackdrop
import com.smalljelly.melob.ui.component.LocalTopBarBlurSettings
import com.smalljelly.melob.ui.component.LocalCustomPageBackground
import com.smalljelly.melob.ui.component.LocalCustomBackgroundBlurRadius
import com.smalljelly.melob.ui.component.LocalCustomBackgroundDimAlpha
import com.smalljelly.melob.ui.component.LocalPageCardBlurRadius
import com.smalljelly.melob.ui.component.pageCardBlurRadius
import com.smalljelly.melob.ui.component.LocalPageCardSurfaceAlpha
import com.smalljelly.melob.ui.component.pageCardSurfaceAlpha
import com.smalljelly.melob.ui.component.LocalRootPageWallpaperFixed
import com.smalljelly.melob.ui.component.FixedPageBackgroundHost
import com.smalljelly.melob.ui.component.trackFixedWallpaperMotion
import com.smalljelly.melob.ui.component.rememberCustomPageBackground
import com.smalljelly.melob.ui.component.customWallpaperBlurRadius
import com.smalljelly.melob.ui.component.customPageBackground
import com.smalljelly.melob.ui.component.rootPageContainerColor
import com.smalljelly.melob.ui.component.TopBarBlurSettings
import com.smalljelly.melob.ui.component.rememberBlurBackdrop
import com.smalljelly.melob.ui.component.library.LibrarySearchBar
import com.smalljelly.melob.ui.component.library.rememberLibrarySearch
import com.smalljelly.melob.ui.component.library.LibrarySearchButton
import com.smalljelly.melob.ui.component.library.publishLibraryBottomSearchAction
import com.smalljelly.melob.ui.component.library.LibraryViewButton
import com.smalljelly.melob.ui.component.LocalGlassTopBackdrop
import com.smalljelly.melob.ui.component.LocalAlphabetIndexBottomPadding
import com.smalljelly.melob.ui.component.library.MusicSortButton
import com.smalljelly.melob.ui.component.library.SelectionActionsAnimatedContent
import com.smalljelly.melob.ui.component.library.SelectionNavigationIconAnimatedContent
import com.smalljelly.melob.ui.component.library.ShufflePlayButton
import com.smalljelly.melob.ui.component.library.rememberSearchTopBarScrollBehavior
import com.smalljelly.melob.ui.component.library.shouldClearSearchFocusAfterImeDismissed
import com.smalljelly.melob.ui.component.library.AddSelectedTracksActions
import com.smalljelly.melob.ui.component.library.extractArtworkColor
import com.smalljelly.melob.ui.component.library.rememberArtworkBitmap
import com.smalljelly.melob.ui.component.library.normalizeArtworkTargetSize
import com.smalljelly.melob.model.CoverShape
import com.smalljelly.melob.model.DynamicFlowStyle
import com.smalljelly.melob.model.withTrackMetadata
import com.smalljelly.melob.ui.component.playback.rememberPlaybackArtworkTransitions
import com.smalljelly.melob.ui.component.library.AlbumSortButton
import com.smalljelly.melob.ui.component.library.ArtistSortButton
import com.smalljelly.melob.ui.component.library.FolderSortButton
import com.smalljelly.melob.ui.component.library.handleSongListTrackClick
import com.smalljelly.melob.ui.component.playlist.PlaylistNameDialog
import com.smalljelly.melob.ui.component.playlist.PlaylistPickerOverlay
import com.smalljelly.melob.ui.component.playback.playerNavigationOffset
import com.smalljelly.melob.ui.component.playback.miniPlayerHeight
import com.smalljelly.melob.ui.component.playback.miniPlayerArtworkCornerRadius
import com.smalljelly.melob.ui.component.playback.PLAYER_FULL_ARTWORK_REQUEST_SIZE
import com.smalljelly.melob.ui.component.playback.PlayerSheetArtworkOverlay
import com.smalljelly.melob.ui.component.playback.PlayerSheetContentOverlay
import com.smalljelly.melob.ui.component.playback.PlayerSheetDragInputOverlay
import com.smalljelly.melob.ui.component.playback.PlayerSheetMiniControlsInputOverlay
import com.smalljelly.melob.ui.component.playback.sharedArtworkTargetIsOnscreen
import com.smalljelly.melob.ui.component.playback.playerSheetUsesFullPlayerStatusBar
import com.smalljelly.melob.ui.component.playback.playerSheetResidentHostTranslationY
import com.smalljelly.melob.ui.component.playback.rememberDynamicFlowBackgroundState
import com.smalljelly.melob.ui.component.playback.rememberPlaybackArtworkResource
import com.smalljelly.melob.ui.component.playback.rememberPlayerSheetTransitionState
import com.smalljelly.melob.ui.navigation.PredictiveNavDisplay
import com.smalljelly.melob.ui.navigation.LocalPlayerOverlayMounted
import com.smalljelly.melob.data.library.sortAlbums
import com.smalljelly.melob.data.library.sortArtists
import com.smalljelly.melob.data.library.sortFolders
import com.smalljelly.melob.ui.navigation.ImmediateNavigationTransition
import com.smalljelly.melob.ui.screen.library.LibraryOverviewScreen
import com.smalljelly.melob.ui.screen.library.LibraryTabs
import com.smalljelly.melob.ui.navigation.secondaryPageEnterMotion
import com.smalljelly.melob.ui.screen.library.MusicListScreen
import com.smalljelly.melob.ui.screen.search.BiliSearchResults
import com.smalljelly.melob.ui.screen.search.SearchSourceSwitcher
import com.smalljelly.melob.ui.screen.account.BiliAccountSheet
import com.smalljelly.melob.ui.screen.account.BiliAccountSheetMode
import com.smalljelly.melob.ui.screen.home.BiliHomeFeedScreen
import com.smalljelly.melob.ui.screen.account.BiliLibraryScreen
import com.smalljelly.melob.ui.screen.account.BiliFolderScreen
import com.smalljelly.melob.ui.screen.account.BiliFolderMorphOverlay
import com.smalljelly.melob.ui.screen.account.BiliUploaderScreen
import top.yukonga.miuix.kmp.basic.Text
import com.smalljelly.melob.ui.screen.library.AlbumDetailScreen
import com.smalljelly.melob.ui.screen.library.AlbumLibraryScreen
import com.smalljelly.melob.ui.screen.library.ArtistDetailScreen
import com.smalljelly.melob.ui.screen.library.ArtistLibraryScreen
import com.smalljelly.melob.ui.screen.library.FolderDetailScreen
import com.smalljelly.melob.ui.screen.library.FolderLibraryScreen
import com.smalljelly.melob.ui.screen.playback.FullPlayerHost
import com.smalljelly.melob.ui.screen.playback.MiniPlayerHost
import com.smalljelly.melob.ui.screen.playback.PlaybackArtworkPrefetchEffect
import com.smalljelly.melob.ui.screen.playback.QueueSheetHost
import com.smalljelly.melob.ui.screen.playback.playerLayout
import com.smalljelly.melob.ui.screen.playback.playerHidesSystemNavigation
import com.smalljelly.melob.ui.screen.playback.rememberImmersiveArtworkBackdrops
import com.smalljelly.melob.ui.screen.playlist.PlaylistDetailScreen
import com.smalljelly.melob.ui.screen.playlist.PlaylistLibraryScreen
import com.smalljelly.melob.ui.screen.settings.SettingsScreen
import com.smalljelly.melob.ui.screen.settings.ListeningStatisticsScreen
import com.smalljelly.melob.ui.screen.settings.AboutScreen
import com.smalljelly.melob.ui.screen.settings.PlaybackBehaviorScreen
import com.smalljelly.melob.ui.screen.settings.RearScreenSettingsScreen
import com.smalljelly.melob.ui.screen.settings.AudioOutputScreen
import com.smalljelly.melob.ui.screen.playback.EqualizerScreen
import com.smalljelly.melob.ui.screen.settings.SponsorScreen
import com.smalljelly.melob.ui.screen.settings.ThemeSettingsScreen
import com.smalljelly.melob.ui.screen.settings.MainBackgroundScreen
import com.smalljelly.melob.ui.screen.settings.LyricsSettingsScreen
import com.smalljelly.melob.ui.screen.settings.LyricsInterfaceSettingsScreen
import com.smalljelly.melob.ui.viewmodel.MeloxViewModel
import com.smalljelly.melob.ui.viewmodel.AppUiState
import com.smalljelly.melob.ui.theme.MeloxTheme
import com.smalljelly.melob.ui.theme.rememberPlaybackContentColor
import com.smalljelly.melob.ui.theme.isInDarkTheme
import com.smalljelly.melob.ui.component.library.LocalSongListArtworkVisible
import com.smalljelly.melob.ui.component.library.LocalTrackMutationActions
import com.smalljelly.melob.ui.component.library.TrackMutationActions
import com.smalljelly.melob.ui.component.library.rememberTrackSourceDeletionHandler
import com.smalljelly.melob.ui.component.library.LocalSongListFileNameVisible
import com.smalljelly.melob.ui.component.library.LocalSongListDurationVisible
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import com.smalljelly.melob.ui.component.Icon
import com.smalljelly.melob.ui.component.IconButton
import top.yukonga.miuix.kmp.basic.NavigationRailDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import androidx.compose.runtime.snapshots.Snapshot
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.MiuixPopupHost
import top.yukonga.miuix.kmp.utils.overScrollHorizontal
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val LIBRARY_ALBUMS_TAB_INDEX = 0
private const val LIBRARY_ARTISTS_TAB_INDEX = 1
private const val LIBRARY_FOLDERS_TAB_INDEX = 2
private const val LIBRARY_TAB_COUNT = 3

private data class PlaylistCreateRequest(
    val tracks: List<MusicTrack>,
    val openAfterCreate: Boolean,
    val detailParentRoute: AppRoute = AppRoute.ROOT,
)

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun MeloxApp(
    viewModel: MeloxViewModel = viewModel(),
    appState: State<AppUiState> = viewModel.uiState.collectAsStateWithLifecycle(),
) {
    val uiState by appState
    val loadedCustomBackground by viewModel.customBackground.collectAsStateWithLifecycle()
    val compactPlaybackState = viewModel.compactPlaybackState.collectAsStateWithLifecycle()
    val compactPlayback by compactPlaybackState
    val currentTrackId by viewModel.currentTrackId.collectAsStateWithLifecycle()
    val hasCurrentItem by viewModel.hasCurrentItem.collectAsStateWithLifecycle()
    val musicPresentation by viewModel.musicPresentation.collectAsStateWithLifecycle()
    val albumPresentation by viewModel.albumPresentation.collectAsStateWithLifecycle()
    val artistPresentation by viewModel.artistPresentation.collectAsStateWithLifecycle()
    val preparedFolderPresentation by viewModel.folderPresentation.collectAsStateWithLifecycle()
    val internalStorageHierarchy by viewModel.internalStorageHierarchy.collectAsStateWithLifecycle()
    val hiddenFolderPaths by viewModel.hiddenFolderPaths.collectAsStateWithLifecycle()
    val hiddenFolderAddresses by viewModel.hiddenFolderAddresses.collectAsStateWithLifecycle()
    val hiddenTracks by viewModel.hiddenTracks.collectAsStateWithLifecycle()
    val hiddenTrackUris by viewModel.hiddenTrackUris.collectAsStateWithLifecycle()
    val folderPresentation = remember(preparedFolderPresentation, hiddenFolderPaths) {
        preparedFolderPresentation.withHiddenFolders(hiddenFolderPaths)
    }
    val playlistState by viewModel.playlistState.collectAsStateWithLifecycle()
    val biliTracks by viewModel.biliTracks.collectAsStateWithLifecycle()
    val biliLoading by viewModel.biliLoading.collectAsStateWithLifecycle()
    val biliError by viewModel.biliError.collectAsStateWithLifecycle()
    val biliAccount by viewModel.biliAccount.collectAsStateWithLifecycle()
    val biliFolders by viewModel.biliFolders.collectAsStateWithLifecycle()
    val biliCollectedFolders by viewModel.biliCollectedFolders.collectAsStateWithLifecycle()
    val biliHomeFeed by viewModel.biliHomeFeed.collectAsStateWithLifecycle()
    val biliHomeLoading by viewModel.biliHomeLoading.collectAsStateWithLifecycle()
    val biliHomeError by viewModel.biliHomeError.collectAsStateWithLifecycle()
    val biliFolderContents by viewModel.biliFolderContents.collectAsStateWithLifecycle()
    val biliUploaderMid by viewModel.biliUploaderMid.collectAsStateWithLifecycle()
    val biliUploaderCard by viewModel.biliUploaderCard.collectAsStateWithLifecycle()
    val biliUploaderTracks by viewModel.biliUploaderTracks.collectAsStateWithLifecycle()
    val biliUploaderTotal by viewModel.biliUploaderTotal.collectAsStateWithLifecycle()
    val biliUploaderFullList by viewModel.biliUploaderFullList.collectAsStateWithLifecycle()
    val biliUploaderLoading by viewModel.biliUploaderLoading.collectAsStateWithLifecycle()
    val biliUploaderLoadingMore by viewModel.biliUploaderLoadingMore.collectAsStateWithLifecycle()
    val biliUploaderError by viewModel.biliUploaderError.collectAsStateWithLifecycle()
    val biliUploaderCollections by viewModel.biliUploaderCollections.collectAsStateWithLifecycle()
    val selectedBiliCollectionId by viewModel.selectedBiliCollectionId.collectAsStateWithLifecycle()
    val biliBusy by viewModel.biliBusy.collectAsStateWithLifecycle()
    val biliQr by viewModel.biliQr.collectAsStateWithLifecycle()
    val biliQrStatus by viewModel.biliQrStatus.collectAsStateWithLifecycle()
    val biliPhone by viewModel.biliPhone.collectAsStateWithLifecycle()
    val biliSmsCaptchaKey by viewModel.biliSmsCaptchaKey.collectAsStateWithLifecycle()
    val biliCaptcha by viewModel.biliCaptcha.collectAsStateWithLifecycle()
    val settings = uiState.settings
    val context = LocalContext.current
    var biliLibraryMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(viewModel, context) {
        viewModel.biliMessages.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            biliLibraryMessage = message
        }
    }
    LaunchedEffect(viewModel, context) {
        viewModel.queueActionMessages.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    val resources = LocalResources.current
    LaunchedEffect(viewModel, context, resources) {
        viewModel.backupToasts.collect { toast ->
            val message = toast.count?.let { resources.getString(toast.message, it) }
                ?: resources.getString(toast.message)
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    val windowSize = adaptiveWindowSize()
    val playbackErrorText = stringResource(R.string.playback_error)
    val scanNoChangesText = stringResource(R.string.scan_no_changes)
    val hiddenFolderSaveErrorText = stringResource(R.string.hidden_folder_save_error)
    val hiddenTrackSaveErrorText = stringResource(R.string.hidden_song_save_error)
    val libraryCacheSaveErrorText = stringResource(R.string.music_cache_save_error)
    val deleteTrackSource = rememberTrackSourceDeletionHandler(viewModel::onTrackSourceDeleted)
    val playlistSaveErrorText = stringResource(R.string.playlist_save_error)
    LaunchedEffect(viewModel, playlistSaveErrorText) {
        viewModel.playlistSaveFailures.collectLatest {
            Toast.makeText(context, playlistSaveErrorText, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(viewModel, hiddenFolderSaveErrorText) {
        viewModel.hiddenFolderSaveFailures.collectLatest {
            Toast.makeText(context, hiddenFolderSaveErrorText, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(viewModel, hiddenTrackSaveErrorText) {
        viewModel.hiddenTrackSaveFailures.collectLatest {
            Toast.makeText(context, hiddenTrackSaveErrorText, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(viewModel, libraryCacheSaveErrorText) {
        viewModel.libraryCacheSaveFailures.collectLatest {
            Toast.makeText(context, libraryCacheSaveErrorText, Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(compactPlayback.errorMessage) {
        if (compactPlayback.errorMessage != null) {
            Toast.makeText(
                context,
                playbackErrorText,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
    LaunchedEffect(viewModel, scanNoChangesText) {
        viewModel.scanNoChangesEvents.collectLatest {
            Toast.makeText(
                context,
                scanNoChangesText,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
    LaunchedEffect(viewModel, context) {
        viewModel.scanCompletionEvents.collectLatest { songCount ->
            Toast.makeText(
                context,
                context.resources.getQuantityString(
                    R.plurals.scan_complete,
                    songCount,
                    songCount,
                ),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
    val activity = remember(context) { context.findActivity() }
    val systemDark = isSystemInDarkTheme()
    val isDark = isInDarkTheme(settings.themeMode)
    val immersiveArtwork = settings.coverShape == CoverShape.IMMERSIVE
    val adaptiveFlow = !immersiveArtwork && settings.playbackBackgroundStyle == PlaybackBackgroundStyle.DYNAMIC_FLOW &&
        settings.dynamicFlowStyle == DynamicFlowStyle.ADAPTIVE
    // 播放页与底部 mini 播放器的封面统一按 1:1 裁切；沉浸式背景是另一套渲染，保持原样。
    val squarePlayerArtwork = !immersiveArtwork
    val dynamicFlowBackgroundState = rememberDynamicFlowBackgroundState()
    // API level alone is insufficient: liquid glass also needs RuntimeShader support at runtime.
    val liquidGlassSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        isRuntimeShaderSupported()
    val density = LocalDensity.current
    val windowWidth = with(density) { windowSize.width.toDp() }
    val windowHeight = with(density) { windowSize.height.toDp() }
    val landscape = isMiuixWideLayout(windowWidth, windowHeight)
    val requestedBottomBarStyle = resolveBottomBarStyle(
        settings.bottomBarStyle,
        liquidGlassSupported,
    )
    // 设置是异步加载的：首帧的 settings 还是默认值，所以这里要跟着 settingsLoaded 重算，
    // 否则把「默认首页」设成音乐库后冷启动仍然落在首页。
    val initialRootPage = remember(uiState.settingsLoaded, settings.defaultHomePage) {
        when (settings.defaultHomePage) {
            DefaultHomePage.HOME -> HOME_TAB_INDEX
            // 歌曲页已移除，历史设置回落到首页。
            DefaultHomePage.SONGS -> HOME_TAB_INDEX
            DefaultHomePage.LIBRARY -> LIBRARY_TAB_INDEX
        }
    }
    val pagerState = rememberPagerState(
        initialPage = initialRootPage,
        pageCount = { ROOT_TAB_COUNT },
    )
    // 设置加载完成后补跳一次：rememberPagerState 的 initialPage 只在首次组合生效。
    LaunchedEffect(uiState.settingsLoaded) {
        if (uiState.settingsLoaded && pagerState.currentPage != initialRootPage) {
            pagerState.scrollToPage(initialRootPage)
        }
    }
    var homeRecommendationGestureActive by remember { mutableStateOf(false) }
    val playerPagerState = rememberPlayerPagerState(pagerState)
    var firstVisitedPage by remember(pagerState) { mutableIntStateOf(pagerState.currentPage) }
    var lastVisitedPage by remember(pagerState) { mutableIntStateOf(pagerState.currentPage) }
    val libraryPagerState = rememberPagerState(pageCount = { LIBRARY_TAB_COUNT })
    val libraryPagerSelection = rememberPlayerPagerState(libraryPagerState)
    // A tab tap owns presentation until its scroll settles; swipes follow the visible page.
    val navigationPresentationPage = if (playerPagerState.isNavigating) playerPagerState.selectedPage else pagerState.currentPage
    var musicSortFieldOrdinal by rememberSaveable {
        mutableIntStateOf(MusicSortField.TITLE.ordinal)
    }
    var musicSortDescending by rememberSaveable { mutableStateOf(false) }
    val songSearchQuery = rememberTextFieldState()
    var songSearchVisible by rememberSaveable { mutableStateOf(false) }
    var songSearchFocused by remember { mutableStateOf(false) }
    // 从搜索页打开全屏播放器时记下搜索状态，退出播放器后恢复原搜索页。
    var searchBeforePlayer by remember { mutableStateOf(false) }
    var searchTextBeforePlayer by remember { mutableStateOf("") }
    // 从搜索页进 UP 主主页时，根页面会被卸载重建；返回首帧先禁用搜索覆盖层的清空逻辑，
    // 保住原来的查询词与结果，下一帧再恢复返回处理。
    var holdSearchQueryOnReturn by remember { mutableStateOf(false) }
    var biliAccountSheet by remember { mutableStateOf(BiliAccountSheetMode.HIDDEN) }
    var biliSearchMode by rememberSaveable { mutableStateOf(true) }
    var selectedSongUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var songsSelectionMode by remember { mutableStateOf(false) }
    val secondarySearchQuery = List(LIBRARY_TAB_COUNT) { rememberTextFieldState() }
    val secondarySearchVisible = List(LIBRARY_TAB_COUNT) { rememberSaveable { mutableStateOf(false) } }
    val secondarySearchFocused = List(LIBRARY_TAB_COUNT) { remember { mutableStateOf(false) } }
    var albumSortFieldOrdinal by rememberSaveable {
        mutableIntStateOf(AlbumSortField.ALBUM.ordinal)
    }
    var albumSortDescending by rememberSaveable { mutableStateOf(false) }
    var albumGridStyleOrdinal by rememberSaveable {
        mutableIntStateOf(AlbumGridStyle.THREE.ordinal)
    }
    var artistSortFieldOrdinal by rememberSaveable {
        mutableIntStateOf(ArtistSortField.NAME.ordinal)
    }
    var artistSortDescending by rememberSaveable { mutableStateOf(false) }
    var folderSortFieldOrdinal by rememberSaveable {
        mutableIntStateOf(FolderSortField.NAME.ordinal)
    }
    var folderSortDescending by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    val playerTransition = rememberPlayerSheetTransitionState()
    val playerMounted by remember(playerTransition) {
        derivedStateOf(structuralEqualityPolicy()) { playerTransition.isMounted }
    }
    val animateMiniArtwork = if (immersiveArtwork) {
        remember(playerTransition) {
            derivedStateOf(structuralEqualityPolicy()) {
                !playerTransition.isFullyExpanded || !playerTransition.targetOpen
            }
        }.value
    } else true
    val miniPlayerTop by remember(playerTransition) {
        derivedStateOf(structuralEqualityPolicy()) {
            val bounds = playerTransition.miniPlayerBounds
            bounds.top.takeUnless { bounds.isEmpty }
        }
    }
    var artworkDisplaySizePx by remember(density) {
        mutableIntStateOf(normalizeArtworkTargetSize(
            with(density) { PLAYER_FULL_ARTWORK_REQUEST_SIZE.roundToPx() },
        ))
    }
    val artworkItem = remember(compactPlayback.currentItem, uiState.tracks) {
        compactPlayback.currentItem?.let { item ->
            uiState.tracks.firstOrNull { it.id == item.trackId }?.let(item::withTrackMetadata) ?: item
        }
    }
    val keepFullPlayerPrepared = playerTransition.fullPlayerHostMounted
    var playerContentBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val sharedPlayerArtworkEnabled = compactPlayback.currentItem != null && playerTransition.sharedArtworkEnabled
    val miniPlayerContentLayer = rememberGraphicsLayer()
    val miniPlayerHighlightScope = rememberCoroutineScope()
    val miniPlayerInteractiveHighlight = remember(miniPlayerHighlightScope) {
        InteractiveHighlight(
            miniPlayerHighlightScope,
            highlightAlpha = { playerSheetBarAlpha(playerTransition.progress) },
            spotRadius = miniPlayerHeight(BottomBarStyle.LIQUID_GLASS, smallPlayerBar = false) * 1.2f,
        )
    }
    val fullPlayerBackgroundLayer = rememberGraphicsLayer()
    val fullPlayerContentLayer = rememberGraphicsLayer()
    SideEffect {
        playerTransition.updateWindowSize(windowSize)
        playerTransition.updateSharedArtworkAvailable(!immersiveArtwork)
    }
    val frameRecordingGeneration = playerTransition.currentFrameRecordingGeneration
    var miniPlayerChrome by remember { mutableStateOf<MiniPlayerChrome?>(null) }
    var currentRoute by rememberSaveable { mutableStateOf(AppRoute.ROOT) }
    var showEqualizer by rememberSaveable(currentRoute) { mutableStateOf(false) }
    var returnToPlayerFromEqualizer by rememberSaveable(currentRoute) { mutableStateOf(false) }
    LaunchedEffect(currentRoute) {
        if (currentRoute == AppRoute.INTERFACE_STYLE) currentRoute = AppRoute.THEME_SETTINGS
        if (currentRoute == AppRoute.BACKUP) currentRoute = AppRoute.ROOT
        if (currentRoute == AppRoute.ROOT && holdSearchQueryOnReturn) {
            // 等返回搜索页的首帧完成组合（跳过 GlassSearchOverlay 的清空查询词）后再恢复返回处理。
            withFrameNanos { }
            holdSearchQueryOnReturn = false
        } else if (currentRoute != AppRoute.BILI_UPLOADER && currentRoute != AppRoute.ROOT) {
            holdSearchQueryOnReturn = false
        }
    }
    var standaloneLibraryParent by rememberSaveable { mutableStateOf(AppRoute.ROOT) }
    var sidebarEntryRoute by rememberSaveable { mutableStateOf<AppRoute?>(null) }
    val bottomSearchActions = remember { mutableStateMapOf<Any, BottomSearchAction>() }
    var detailSelectionActive by remember { mutableStateOf(false) }
    var detailSelectionExitRequest by remember { mutableIntStateOf(0) }
    var selectedAlbumKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedArtistKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedFolderKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedBiliFolder by remember { mutableStateOf<com.smalljelly.melob.data.bili.BiliFolder?>(null) }
    /** 音乐库内就地展开的收藏详情（true 时覆盖列表）。*/
    var biliLibraryFolderOpen by remember { mutableStateOf(false) }
    /** 收藏夹卡片「一镜到底」展开：目标收藏夹与源卡片矩形（窗口坐标）。*/
    var biliFolderMorphFolder by remember { mutableStateOf<com.smalljelly.melob.data.bili.BiliFolder?>(null) }
    var biliFolderMorphBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var biliFolderMorphSnapshot by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    /**
     * 形变层正在播放退场动画。tab 栏据此提前开始滑入，
     * 与卡片缩回列表的动画同时进行，而不是等动画结束才「啪」地出现。
     */
    var biliFolderMorphClosing by remember { mutableStateOf(false) }
    var internalStoragePath by rememberSaveable { mutableStateOf(INTERNAL_STORAGE_ROOT) }
    LaunchedEffect(internalStorageHierarchy, internalStoragePath, currentRoute) {
        if (currentRoute == AppRoute.INTERNAL_STORAGE) {
            internalStoragePath = internalStorageHierarchy.closestDirectoryKey(internalStoragePath)
        }
    }
    var selectedPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var playlistParentRoute by rememberSaveable { mutableStateOf(AppRoute.ROOT) }
    var playlistPickerTracks by remember { mutableStateOf<List<MusicTrack>?>(null) }
    var playlistPickerOnAdded by remember { mutableStateOf<(() -> Unit)?>(null) }
    var playlistCreateRequest by remember { mutableStateOf<PlaylistCreateRequest?>(null) }
    var albumParentRoute by rememberSaveable { mutableStateOf(AppRoute.ROOT) }
    var albumParentArtistKey by rememberSaveable { mutableStateOf<String?>(null) }
    var artistParentRoute by rememberSaveable { mutableStateOf(AppRoute.ROOT) }
    var artistParentAlbumKey by rememberSaveable { mutableStateOf<String?>(null) }
    var libraryPreferencesHydrated by remember { mutableStateOf(false) }
    val musicSortConfig = MusicSortConfig(
        field = MusicSortField.entries.getOrElse(musicSortFieldOrdinal) {
            MusicSortField.TITLE
        },
        descending = musicSortDescending,
    )
    val albumSortConfig = AlbumSortConfig(
        field = AlbumSortField.entries.getOrElse(albumSortFieldOrdinal) {
            AlbumSortField.ALBUM
        },
        descending = albumSortDescending,
        gridStyle = AlbumGridStyle.entries.getOrElse(albumGridStyleOrdinal) {
            AlbumGridStyle.THREE
        },
    )
    val artistSortConfig = ArtistSortConfig(
        field = ArtistSortField.entries.getOrElse(artistSortFieldOrdinal) {
            ArtistSortField.NAME
        },
        descending = artistSortDescending,
    )
    val folderSortConfig = FolderSortConfig(
        field = FolderSortField.entries.getOrElse(folderSortFieldOrdinal) {
            FolderSortField.NAME
        },
        descending = folderSortDescending,
    )
    val homeTitle = stringResource(R.string.navigation_home)
    val musicTitle = stringResource(R.string.navigation_music)
    val libraryTitle = stringResource(R.string.navigation_library)
    val albumsTitle = stringResource(R.string.navigation_albums)
    val artistsTitle = stringResource(R.string.navigation_artists)
    val foldersTitle = stringResource(R.string.navigation_folders)
    val settingsTitle = stringResource(R.string.navigation_settings)
    val libraryTabs = remember(albumsTitle, artistsTitle, foldersTitle) {
        listOf(albumsTitle, artistsTitle, foldersTitle)
    }
    val closePlayer = { playerTransition.close() }
    val playerUsesFullPlayerStatusBar by remember(playerTransition) {
        derivedStateOf(structuralEqualityPolicy()) {
            playerSheetUsesFullPlayerStatusBar(playerTransition.progress)
        }
    }
    val playerLayoutDirection = LocalLayoutDirection.current
    val stablePlayerInsets = WindowInsets.systemBarsIgnoringVisibility
        .union(WindowInsets.displayCutout).asPaddingValues()
    val systemChromePlayerLayout = playerLayout(
        windowWidth = (windowWidth - stablePlayerInsets.calculateStartPadding(playerLayoutDirection) -
            stablePlayerInsets.calculateEndPadding(playerLayoutDirection)).coerceAtLeast(0.dp),
        windowHeight = (windowHeight - stablePlayerInsets.calculateTopPadding() -
            stablePlayerInsets.calculateBottomPadding()).coerceAtLeast(0.dp),
    )
    StatusBarVisibilityEffect(
        activity = activity,
        hidden = settings.statusBarHidden,
        navigationBarHidden = playerHidesSystemNavigation(
            layout = systemChromePlayerLayout,
            fullPlayerVisible = playerMounted && playerUsesFullPlayerStatusBar,
        ),
    )
    LaunchedEffect(uiState.settingsLoaded) {
        if (uiState.settingsLoaded && !libraryPreferencesHydrated) {
            musicSortFieldOrdinal = settings.musicSortFieldOrdinal
            musicSortDescending = settings.musicSortDescending
            albumSortFieldOrdinal = settings.albumSortFieldOrdinal
            albumSortDescending = settings.albumSortDescending
            albumGridStyleOrdinal = settings.albumGridStyleOrdinal
                .coerceIn(AlbumGridStyle.entries.indices)
            artistSortFieldOrdinal = settings.artistSortFieldOrdinal
            artistSortDescending = settings.artistSortDescending
            folderSortFieldOrdinal = settings.folderSortFieldOrdinal
            folderSortDescending = settings.folderSortDescending
            libraryPreferencesHydrated = true
        }
    }
    val songSearchFields = SongSearchFields(
        showFileName = settings.showSongListFileName,
        unknownTitle = stringResource(R.string.music_unknown_title),
    )
    LaunchedEffect(musicSortConfig, songSearchFields) {
        viewModel.updateMusicPresentation("", musicSortConfig, songSearchFields)
    }
    val unknownAlbumName = stringResource(R.string.album_unknown)
    LaunchedEffect(albumSortConfig, unknownAlbumName) {
        viewModel.updateAlbumPresentation("", albumSortConfig, unknownAlbumName)
    }
    val unknownArtistName = stringResource(R.string.artist_unknown)
    LaunchedEffect(artistSortConfig, unknownArtistName) {
        viewModel.updateArtistPresentation("", artistSortConfig, unknownArtistName)
    }
    LaunchedEffect(folderSortConfig) {
        viewModel.updateFolderPresentation(folderSortConfig)
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collectLatest { page ->
            firstVisitedPage = minOf(firstVisitedPage, page)
            lastVisitedPage = maxOf(lastVisitedPage, page)
            playerPagerState.syncPage(page)
        }
    }
    // 歌曲页已移除，清空历史遗留的歌曲选择态。
    LaunchedEffect(currentRoute) {
        selectedSongUris = emptySet()
        songsSelectionMode = false
    }
    LaunchedEffect(
        currentRoute,
        selectedAlbumKey,
        selectedArtistKey,
        selectedFolderKey,
        internalStoragePath,
        selectedPlaylistId,
    ) {
        detailSelectionActive = false
    }
    val glassMenus = remember { mutableStateMapOf<Any, GlassMenuEntry>() }
    val menuOwnsBack by remember {
        derivedStateOf(structuralEqualityPolicy()) { glassMenus.values.any { it.ownsBack() } }
    }
    LaunchedEffect(
        playerTransition.animationRequest,
        playerTransition.canSettle,
    ) {
        if (!playerTransition.canSettle || playerTransition.isDragging) {
            return@LaunchedEffect
        }
        withFrameNanos { }
        if (!playerTransition.canSettle || playerTransition.isDragging) {
            return@LaunchedEffect
        }
        playerTransition.animateToTarget()
    }
    LaunchedEffect(hasCurrentItem) {
        if (!hasCurrentItem && playerTransition.targetOpen) {
            closePlayer()
        }
    }
    val focusManager = LocalFocusManager.current
    val softwareKeyboardController = LocalSoftwareKeyboardController.current
    val dismissLibrarySearchFocus = {
        secondarySearchFocused.forEach { it.value = false }
        focusManager.clearFocus(force = true)
        softwareKeyboardController?.hide()
    }
    LaunchedEffect(playerMounted) {
        if (playerMounted) {
            searchBeforePlayer = songSearchVisible
            searchTextBeforePlayer = songSearchQuery.text.toString()
            songSearchFocused = false
            secondarySearchFocused.forEach { it.value = false }
            focusManager.clearFocus(force = true)
            softwareKeyboardController?.hide()
        } else if (searchBeforePlayer) {
            // 退出播放器后回到原来的搜索页：保留查询词和结果，不再回到首页。
            searchBeforePlayer = false
            songSearchVisible = true
            songSearchFocused = false
            if (searchTextBeforePlayer.isNotBlank() &&
                songSearchQuery.text.toString() != searchTextBeforePlayer
            ) {
                songSearchQuery.setTextAndPlaceCursorAtEnd(searchTextBeforePlayer)
            }
            if (searchTextBeforePlayer.isNotBlank()) {
                viewModel.searchBiliMusic(searchTextBeforePlayer)
            }
        }
    }
    var previousRootPage by remember { mutableIntStateOf(playerPagerState.selectedPage) }
    LaunchedEffect(playerPagerState) {
        // A tab tap changes selection once; intermediate pages must not repeat IME work.
        snapshotFlow { playerPagerState.selectedPage }
            .distinctUntilChanged()
            .collectLatest { currentPage ->
                if (currentPage == previousRootPage) return@collectLatest
                songSearchFocused = false
                secondarySearchFocused.forEach { it.value = false }
                previousRootPage = currentPage
                focusManager.clearFocus(force = true)
                softwareKeyboardController?.hide()
            }
    }

    val playbackArtworkColor = if (
        settings.dynamicColorEnabled &&
            settings.dynamicColorSource == DynamicColorSource.PLAYBACK_ARTWORK
    ) {
        compactPlayback.currentItem?.let { item ->
            val artwork = rememberArtworkBitmap(
                contentUri = item.contentUri,
                dateModifiedEpochSeconds = item.dateModifiedEpochSeconds,
                fileSizeBytes = item.fileSizeBytes,
                size = 48.dp,
                foreground = true,
            )
            remember(artwork) { artwork?.extractArtworkColor() }
        }
    } else {
        null
    }

    MeloxTheme(
        settings = settings,
        playbackArtworkColor = playbackArtworkColor,
    ) {
        val immersiveBackdrops = if (immersiveArtwork) rememberImmersiveArtworkBackdrops(isDark) else null
        val playbackArtworkResource = if (!immersiveArtwork && playerTransition.fullPlayerHostMounted) {
            val blurred = settings.playbackBackgroundStyle == PlaybackBackgroundStyle.BLURRED_ARTWORK
            rememberPlaybackArtworkResource(
                contentUri = artworkItem?.contentUri.orEmpty(),
                dateModifiedEpochSeconds = artworkItem?.dateModifiedEpochSeconds ?: 0L,
                fileSizeBytes = artworkItem?.fileSizeBytes ?: 0L,
                requestSize = PLAYER_FULL_ARTWORK_REQUEST_SIZE,
                prioritizeBlurredBackground = blurred,
                classifyArtwork = adaptiveFlow,
                retryKey = if (artworkItem?.contentUri?.startsWith("bili_") == true) {
                    com.smalljelly.melob.data.bili.BiliArtworkUrls.registrationRevision
                } else 0,
            )
        } else null
        val prepareImmersiveArtwork = remember(immersiveBackdrops) {
            immersiveBackdrops?.let { it::prepare }
        }
        val (miniArtworkState, artworkState) = rememberPlaybackArtworkTransitions(
            item = artworkItem,
            direction = compactPlayback.trackChangeDirection,
            flipAnimationEnabled = settings.artworkFlipAnimation && !immersiveArtwork,
            fullPlayerTargetSizePx = artworkDisplaySizePx,
            fullPlayerMounted = keepFullPlayerPrepared,
            fullPlayerActive = playerMounted,
            animateMiniArtwork = animateMiniArtwork,
            prepareArtwork = prepareImmersiveArtwork,
        )
        val immersivePalette = if (immersiveBackdrops != null && playerMounted) {
            val hasTrack = compactPlayback.currentItem != null
            remember(artworkState, immersiveBackdrops, hasTrack) {
                derivedStateOf {
                    val visible = if (hasTrack) artworkState.frames.maxByOrNull { it.alpha } else null
                    visible?.takeUnless { it.isPlaceholder }?.let { immersiveBackdrops[it.value]?.palette }
                        ?: immersiveBackdrops.fallback
                }
            }.value
        } else immersiveBackdrops?.fallback
        val playerBackgroundDark = immersivePalette?.dark ?: usesDarkPlaybackBackground(
            backgroundStyle = settings.playbackBackgroundStyle,
            dynamicFlowDark = settings.dynamicFlowStyle.isDark(
                systemDark = systemDark,
                appDark = isDark,
                artworkDark = playbackArtworkResource?.artworkDark.takeIf { artworkItem != null },
            ),
            appDark = isDark,
            hasItem = artworkItem != null,
        )
        val statusBarUsesDarkMode = if (playerUsesFullPlayerStatusBar) playerBackgroundDark else isDark
        val navigationBarUsesDarkMode = if (
            playerUsesFullPlayerStatusBar &&
                (immersiveArtwork || settings.playbackBackgroundStyle == PlaybackBackgroundStyle.DYNAMIC_FLOW ||
                    compactPlayback.currentItem == null)
        ) playerBackgroundDark else isDark
        PlaybackArtworkPrefetchEffect(
            playback = compactPlaybackState,
            includeBlurredArtwork = !immersiveArtwork &&
                settings.playbackBackgroundStyle == PlaybackBackgroundStyle.BLURRED_ARTWORK,
        )

        DisposableEffect(activity, navigationBarUsesDarkMode, statusBarUsesDarkMode) {
            val componentActivity = activity as? ComponentActivity
            val statusBarStyle = SystemBarStyle.auto(
                Color.TRANSPARENT,
                Color.TRANSPARENT,
            ) { statusBarUsesDarkMode }
            val navigationBarStyle = SystemBarStyle.auto(
                Color.TRANSPARENT,
                Color.TRANSPARENT,
            ) { navigationBarUsesDarkMode }
            componentActivity?.enableEdgeToEdge(
                statusBarStyle = statusBarStyle,
                navigationBarStyle = navigationBarStyle,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                activity?.window?.isNavigationBarContrastEnforced = false
            }
            onDispose {}
        }
        val rootScope = rememberCoroutineScope()
        val homeListState = rememberLazyListState()
        val songsListState = rememberLazyListState()
        val songsSearchListState = rememberLazyListState()
        val themeSettingsListState = rememberLazyListState()
        var renderedBottomBarStyle by remember {
            mutableStateOf(settings.bottomBarStyle)
        }
        LaunchedEffect(settings.bottomBarStyle, currentRoute) {
            if (
                renderedBottomBarStyle != settings.bottomBarStyle &&
                (
                    currentRoute == AppRoute.THEME_SETTINGS ||
                        resolveBottomBarStyle(
                            renderedBottomBarStyle,
                            liquidGlassSupported,
                        ) == BottomBarStyle.NORMAL &&
                        requestedBottomBarStyle != BottomBarStyle.NORMAL ||
                        landscape &&
                            requestedBottomBarStyle == BottomBarStyle.NORMAL
                    )
            ) {
                delay(280)
            }
            renderedBottomBarStyle = settings.bottomBarStyle
        }
        val renderedSmallPlayerBar = settings.smallPlayerBar && !landscape &&
            resolveBottomBarStyle(renderedBottomBarStyle, liquidGlassSupported).supportsSmallPlayerBar
        val miniPlayerUsesNormalChrome = usesNormalMiniPlayerChrome(
            renderedBottomBarStyle = renderedBottomBarStyle,
            liquidGlassSupported = liquidGlassSupported,
        )
        val useSmallTopAppBar = landscape
        val homeScrollBehavior = MiuixScrollBehavior()
        val songsScrollBehavior = rememberSearchTopBarScrollBehavior(songSearchVisible)
        val settingsScrollBehavior = MiuixScrollBehavior()
        val themeSettingsScrollBehavior = MiuixScrollBehavior()
        val openPlaylistPicker: (List<MusicTrack>) -> Unit = { tracks ->
            if (playlistState.loaded && tracks.isNotEmpty()) {
                playlistPickerOnAdded = null
                playlistPickerTracks = tracks
            }
        }
        val openPlaylistPickerForSelection: (List<MusicTrack>, () -> Unit) -> Unit =
            { tracks, onAdded ->
                if (playlistState.loaded && tracks.isNotEmpty()) {
                    playlistPickerOnAdded = onAdded
                    playlistPickerTracks = tracks
                }
            }
        val openPlaylist: (String, AppRoute) -> Unit = { playlistId, parentRoute ->
            selectedPlaylistId = playlistId
            playlistParentRoute = parentRoute
            currentRoute = AppRoute.PLAYLIST_DETAIL
        }
        val returnToArtistParentAlbum: (String?) -> Unit = { targetAlbumKey ->
            artistParentAlbumKey?.let { parentAlbumKey ->
                selectedAlbumKey = targetAlbumKey ?: parentAlbumKey
                artistParentRoute = AppRoute.ROOT
                artistParentAlbumKey = null
                currentRoute = AppRoute.ALBUM_DETAIL
            }
        }
        val returnToAlbumParentArtist: (String?) -> Unit = { targetArtistKey ->
            albumParentArtistKey?.let { parentArtistKey ->
                selectedArtistKey = targetArtistKey ?: parentArtistKey
                albumParentRoute = AppRoute.ROOT
                albumParentArtistKey = null
                currentRoute = AppRoute.ARTIST_DETAIL
            }
        }
        val openAlbumFromArtist: (AlbumGroup) -> Unit = { album ->
            if (
                artistParentRoute == AppRoute.ALBUM_DETAIL &&
                    artistParentAlbumKey != null
            ) {
                returnToArtistParentAlbum(album.key)
            } else {
                selectedAlbumKey = album.key
                albumParentRoute = AppRoute.ARTIST_DETAIL
                albumParentArtistKey = selectedArtistKey
                currentRoute = AppRoute.ALBUM_DETAIL
            }
        }
        val openTrackAlbum: (MusicTrack) -> Unit = { track ->
            if (currentRoute !in listOf(
                    AppRoute.ALBUMS, AppRoute.ARTISTS, AppRoute.FOLDERS,
                    AppRoute.ALBUM_DETAIL, AppRoute.ARTIST_DETAIL,
                    AppRoute.FOLDER_DETAIL, AppRoute.INTERNAL_STORAGE,
                )
            ) {
                standaloneLibraryParent = currentRoute.takeIf { it == AppRoute.PLAYLIST_DETAIL } ?: AppRoute.ROOT
            }
            uiState.albums.firstOrNull { album ->
                album.tracks.any { it.id == track.id }
            }?.let { album ->
                when {
                    currentRoute == AppRoute.ARTIST_DETAIL -> openAlbumFromArtist(album)
                    currentRoute == AppRoute.ALBUM_DETAIL && selectedAlbumKey == album.key -> Unit
                    else -> {
                        selectedAlbumKey = album.key
                        albumParentRoute = AppRoute.ROOT
                        albumParentArtistKey = null
                        currentRoute = AppRoute.ALBUM_DETAIL
                    }
                }
                if (playerTransition.targetOpen) closePlayer()
            }
        }
        val openBiliUploader: (Long) -> Unit = { mid ->
            if (mid > 0L) {
                // 播放页上的 UP 主名字点击后打开个人主页；关闭播放器再进入。
                if (playerTransition.targetOpen) closePlayer()
                // 收藏夹/合集二级页是挂在页面壳之内的形变浮层。这里不关掉它：
                // UP 主页期间把它降为 embedded（静态、不拦返回）并压到路由内容之下，
                // 二级页因此保持挂载、滚动位置和展开进度都不丢，
                // 返回时直接露出来，不会再重播一遍展开动画。
                // 从搜索结果点名字进入时保留搜索面板与查询词，只收起焦点/键盘；
                // 返回时回到原来的搜索页（结果列表原样保留），而不是退回首页。
                if (songSearchVisible) {
                    holdSearchQueryOnReturn = true
                    songSearchFocused = false
                    dismissLibrarySearchFocus()
                }
                viewModel.openBiliUploader(mid)
                currentRoute = AppRoute.BILI_UPLOADER
            }
        }
        // 播放页兜底：队列条目里没有 mid（接口没给 owner.mid，或队列是快照恢复的）时，
        // 按 mediaId 里的 aid 回查一次详情拿到 mid 再跳转，避免点了完全没反应。
        val openBiliVideoUploader: (String) -> Unit = { mediaId ->
            val aid = com.smalljelly.melob.data.bili.parseBiliMediaId(mediaId)?.first ?: 0L
            if (aid > 0L) {
                rootScope.launch {
                    val mid = viewModel.resolveBiliUploaderMid(aid)
                    if (mid > 0L) {
                        com.smalljelly.melob.data.bili.BiliUploaderMids.register(mediaId, mid)
                        openBiliUploader(mid)
                    } else {
                        viewModel.showBiliMessage("没找到这条视频的 UP 主信息，请稍后再试")
                    }
                }
            } else {
                viewModel.showBiliMessage("这条条目的 ID 解析失败，无法打开 UP 主主页")
            }
        }
        // 收藏夹卡片「一镜到底」展开：记下卡片矩形，由根级 Morph 层从卡片长到全屏。
        val openBiliFolderMorph:
            (com.smalljelly.melob.data.bili.BiliFolder, androidx.compose.ui.geometry.Rect, androidx.compose.ui.graphics.ImageBitmap?) -> Unit =
            { folder, bounds, snapshot ->
                biliFolderMorphClosing = false
                biliFolderMorphFolder = folder
                biliFolderMorphBounds = bounds
                biliFolderMorphSnapshot = snapshot
                // 命中缓存就直接展示，不再重复请求（来回切换不该每次都转圈）。
                viewModel.openBiliFolder(folder)
            }
        val openTrackArtist: (ArtistGroup) -> Unit = { artist ->
            if (currentRoute !in listOf(
                    AppRoute.ALBUMS, AppRoute.ARTISTS, AppRoute.FOLDERS,
                    AppRoute.ALBUM_DETAIL, AppRoute.ARTIST_DETAIL,
                    AppRoute.FOLDER_DETAIL, AppRoute.INTERNAL_STORAGE,
                )
            ) {
                standaloneLibraryParent = currentRoute.takeIf { it == AppRoute.PLAYLIST_DETAIL } ?: AppRoute.ROOT
            }
            if (
                currentRoute == AppRoute.ALBUM_DETAIL &&
                    albumParentRoute == AppRoute.ARTIST_DETAIL &&
                    albumParentArtistKey != null
            ) {
                returnToAlbumParentArtist(artist.key)
            } else {
                if (currentRoute != AppRoute.ARTIST_DETAIL || selectedArtistKey != artist.key) {
                    if (currentRoute == AppRoute.ALBUM_DETAIL) {
                        artistParentRoute = AppRoute.ALBUM_DETAIL
                        artistParentAlbumKey = selectedAlbumKey
                    } else {
                        artistParentRoute = AppRoute.ROOT
                        artistParentAlbumKey = null
                        albumParentRoute = AppRoute.ROOT
                        albumParentArtistKey = null
                    }
                }
                selectedArtistKey = artist.key
                currentRoute = AppRoute.ARTIST_DETAIL
            }
            if (playerTransition.targetOpen) closePlayer()
        }
        val openCurrentPlayer: () -> Unit = {
            playerTransition.open(
                requireFreshMiniFrame = miniPlayerChrome?.let { chrome ->
                    chrome.liquidGlassActive && chrome.backdrop != null
                } == true,
            )
        }
        val onSongListTrackClick: (List<MusicTrack>, Int) -> Unit = { tracks, index ->
            tracks.getOrNull(index)?.let { track ->
                handleSongListTrackClick(
                    selectedTrack = track,
                    currentTrackContentUri = viewModel.playbackState.value.currentItem?.contentUri,
                    onOpenPlayer = openCurrentPlayer,
                    onPlayTrack = { viewModel.playTracks(tracks, index) },
                )
            }
        }
        val libraryRoutes = listOf(AppRoute.ALBUMS, AppRoute.ARTISTS, AppRoute.FOLDERS)
        val sidebarRoutes = listOf(AppRoute.PLAYLISTS) + libraryRoutes
        val libraryContent: @Composable (PaddingValues, Int?, () -> Unit) -> Unit =
            { outerPadding, standaloneSection, onBack ->
                val split = standaloneSection == null && settings.librarySplitView
                val section = standaloneSection ?: libraryPagerSelection.selectedPage.takeIf { split }
                val overview = section == null
                val libraryPageActive = if (standaloneSection == null) {
                    currentRoute == AppRoute.ROOT && !showEqualizer && navigationPresentationPage == LIBRARY_TAB_INDEX
                } else currentRoute == libraryRoutes[standaloneSection]
                val canSearch = section == LIBRARY_ALBUMS_TAB_INDEX || section == LIBRARY_ARTISTS_TAB_INDEX
                val librarySearchQuery = secondarySearchQuery[section ?: LIBRARY_ALBUMS_TAB_INDEX]
                var librarySearchVisible by secondarySearchVisible[section ?: LIBRARY_ALBUMS_TAB_INDEX]
                var librarySearchFocused by secondarySearchFocused[section ?: LIBRARY_ALBUMS_TAB_INDEX]
                val pageLibraryScrollBehavior = key(split) {
                    rememberSearchTopBarScrollBehavior(canSearch && librarySearchVisible)
                }
                // Keep state across category changes. Switching view modes disposes the outgoing lists.
                val previewListState = if (overview) rememberLazyListState() else null
                val hasAlbums = split || section == LIBRARY_ALBUMS_TAB_INDEX
                val hasArtists = split || section == LIBRARY_ARTISTS_TAB_INDEX
                val pageAlbumsGridState = if (hasAlbums) rememberLazyGridState() else null
                val pageAlbumsSearchGridState = if (hasAlbums) rememberLazyGridState() else null
                val pageArtistsListState = if (hasArtists) rememberLazyListState() else null
                val pageArtistsSearchListState = if (hasArtists) rememberLazyListState() else null
                val pageFoldersListState = if (split || section == LIBRARY_FOLDERS_TAB_INDEX) {
                    rememberLazyListState()
                } else null
                var pendingAlbumGridReset by remember(split) { mutableStateOf<AlbumGridStyle?>(null) }
                LaunchedEffect(pageAlbumsGridState, pendingAlbumGridReset, albumSortConfig.gridStyle, libraryPageActive) {
                    val pendingGridStyle = pendingAlbumGridReset ?: return@LaunchedEffect
                    if (pageAlbumsGridState == null || !libraryPageActive ||
                        albumSortConfig.gridStyle != pendingGridStyle
                    ) {
                        return@LaunchedEffect
                    }
                    withFrameNanos { }
                    pageAlbumsGridState.scrollToItem(0)
                    pageLibraryScrollBehavior.state.heightOffset = 0f
                    pageLibraryScrollBehavior.state.contentOffset = 0f
                    pendingAlbumGridReset = null
                }
                PlayerPage(
                    title = standaloneSection?.let { libraryTabs[it] } ?: libraryTitle,
                    navigationIcon = {
                        if (standaloneSection != null) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    com.smalljelly.melob.ui.component.navigationBackIcon(),
                                    stringResource(R.string.back),
                                )
                            }
                        }
                    },
                    outerPadding = outerPadding,
                    scrollBehavior = pageLibraryScrollBehavior,
                    useSmallTopAppBar = useSmallTopAppBar,
                    isRootPage = standaloneSection == null,
                    hasAlphabetIndex = !overview,
                    actions = {
                        if (!overview) {
                            val sortIcon = if (split) MiuixIcons.Symbol.Sort1.toImageVector()
                            else MiuixIcons.Symbol.Tune.toImageVector()
                            if (canSearch) {
                                val searchLabel = when (section) {
                                    LIBRARY_ARTISTS_TAB_INDEX -> stringResource(R.string.artist_search_hint)
                                    else -> stringResource(R.string.album_search_hint)
                                }
                                val toggleSearch = {
                                    librarySearchVisible = !librarySearchVisible
                                    librarySearchFocused = librarySearchVisible
                                }
                                val searchInBottomBar = publishLibraryBottomSearchAction(
                                    visible = librarySearchVisible,
                                    contentDescription = searchLabel,
                                    bottomActionActive = libraryPageActive,
                                    onClick = toggleSearch,
                                )
                                if (!searchInBottomBar) {
                                    LibrarySearchButton(librarySearchVisible, searchLabel, toggleSearch)
                                }
                            }
                            when (section) {
                                LIBRARY_ARTISTS_TAB_INDEX -> ArtistSortButton(
                                    config = artistSortConfig,
                                    icon = sortIcon,
                                    onConfigChange = { config ->
                                        artistSortFieldOrdinal = config.field.ordinal
                                        artistSortDescending = config.descending
                                        viewModel.setArtistSortConfig(config)
                                    },
                                )

                                LIBRARY_FOLDERS_TAB_INDEX -> FolderSortButton(
                                    config = folderSortConfig,
                                    icon = sortIcon,
                                    onConfigChange = { config ->
                                        folderSortFieldOrdinal = config.field.ordinal
                                        folderSortDescending = config.descending
                                        viewModel.setFolderSortConfig(config)
                                    },
                                )

                                else -> AlbumSortButton(
                                    config = albumSortConfig,
                                    icon = sortIcon,
                                    onConfigChange = { config ->
                                        val gridStyleChanged =
                                            config.gridStyle != albumSortConfig.gridStyle
                                        albumSortFieldOrdinal = config.field.ordinal
                                        albumSortDescending = config.descending
                                        albumGridStyleOrdinal = config.gridStyle.ordinal
                                        viewModel.setAlbumSortConfig(config)
                                        if (gridStyleChanged) {
                                            pendingAlbumGridReset = config.gridStyle
                                        }
                                    },
                                )
                            }
                        }
                        if (standaloneSection == null) {
                            LibraryViewButton(
                                splitView = split,
                                onSplitViewChange = { enabled ->
                                    if (enabled != split) {
                                        if (canSearch && librarySearchVisible) {
                                            dismissLibrarySearchFocus()
                                            librarySearchVisible = false
                                            librarySearchFocused = false
                                        }
                                        viewModel.setLibrarySplitView(enabled)
                                    }
                                },
                            )
                        }
                    },
                    bottomContent = {
                        if (split || canSearch) {
                            Column {
                                if (split) {
                                    val canScrollBackward = when (libraryPagerState.currentPage) {
                                        LIBRARY_ALBUMS_TAB_INDEX -> checkNotNull(pageAlbumsGridState).canScrollBackward
                                        LIBRARY_ARTISTS_TAB_INDEX -> checkNotNull(pageArtistsListState).canScrollBackward
                                        else -> checkNotNull(pageFoldersListState).canScrollBackward
                                    }
                                    val contentUnderTopBar = canScrollBackward ||
                                        pageLibraryScrollBehavior.state.overscrollOffset < -1f
                                    LibraryTabs(
                                        tabs = libraryTabs,
                                        selectedIndex = libraryPagerSelection.selectedPage,
                                        onSelect = { target ->
                                            if (section != target) dismissLibrarySearchFocus()
                                            libraryPagerSelection.animateToPage(target)
                                        },
                                        backdrop = LocalGlassTopBackdrop.current,
                                        surfaceAlpha = if (contentUnderTopBar) 1f else 0f,
                                        modifier = Modifier.padding(bottom = 12.dp),
                                    )
                                }
                                if (canSearch) LibrarySearchBar(
                                    visible = librarySearchVisible,
                                    focused = librarySearchFocused,
                                    backEnabled = libraryPageActive,
                                    queryState = librarySearchQuery,
                                    label = stringResource(R.string.search_hint),
                                    onFocusedChange = { librarySearchFocused = it },
                                    onVisibleChange = { visible ->
                                        librarySearchVisible = visible
                                        if (!visible) {
                                            librarySearchFocused = false
                                        }
                                    },
                                )
                            }
                        }
                    },
                ) { contentPadding, _ ->
                    // The library and its prepared lists arrive through independent flows.
                    // Preserve the current library and sort order if preparation is still catching up.
                    val sortedAlbums = @Composable {
                        if (
                            albumPresentation.sourceItems === uiState.albums &&
                            albumPresentation.sortConfig == albumSortConfig &&
                            albumPresentation.query.isBlank()
                        ) {
                            albumPresentation.items
                        } else {
                            remember(uiState.albums, albumSortConfig) { sortAlbums(uiState.albums, albumSortConfig) }
                        }
                    }
                    val sortedArtists = @Composable {
                        if (
                            artistPresentation.sourceItems === uiState.artists &&
                            artistPresentation.sortConfig == artistSortConfig &&
                            artistPresentation.query.isBlank()
                        ) {
                            artistPresentation.items
                        } else {
                            remember(uiState.artists, artistSortConfig) { sortArtists(uiState.artists, artistSortConfig) }
                        }
                    }
                    val searchQuery = LocalGlassSearchQuery.current
                    if (searchQuery != null && !canSearch) return@PlayerPage
                    if (overview) {
                        LibraryOverviewScreen(
                            albums = sortedAlbums(),
                            artists = sortedArtists(),
                            folders = if (
                                preparedFolderPresentation.sourceItems === uiState.folders &&
                                preparedFolderPresentation.sortConfig == folderSortConfig
                            ) {
                                preparedFolderPresentation.items
                            } else {
                                remember(uiState.folders, folderSortConfig) { sortFolders(uiState.folders, folderSortConfig) }
                            },
                            gridStyle = albumSortConfig.gridStyle,
                            listState = checkNotNull(previewListState),
                            scrollBehavior = pageLibraryScrollBehavior,
                            contentPadding = contentPadding,
                            onOpenSection = { index ->
                                currentRoute = libraryRoutes[index]
                            },
                            onAlbumClick = { album ->
                                standaloneLibraryParent = AppRoute.ROOT
                                selectedAlbumKey = album.key
                                albumParentRoute = AppRoute.ROOT
                                albumParentArtistKey = null
                                currentRoute = AppRoute.ALBUM_DETAIL
                            },
                            onArtistClick = openTrackArtist,
                            onFolderClick = { folder ->
                                standaloneLibraryParent = AppRoute.ROOT
                                selectedFolderKey = folder.key
                                currentRoute = AppRoute.FOLDER_DETAIL
                            },
                        )
                    } else {
                        val detailParent = standaloneSection?.let { libraryRoutes[it] } ?: AppRoute.ROOT
                        Box(modifier = Modifier.fillMaxSize()) {
                            val renderLibrarySection: @Composable (Int) -> Unit = { libraryPage ->
                                val showIndex = searchQuery == null &&
                                    (!split || libraryPagerState.currentPage == libraryPage)
                                when (libraryPage) {
                                    LIBRARY_ALBUMS_TAB_INDEX -> {
                                        val albums = rememberLibrarySearch(
                                            if (searchQuery == null) albumPresentation.items else sortedAlbums(),
                                            librarySearchQuery, searchQuery, unknownAlbumName,
                                        ) { album, keyword -> searchMatch(album.name ?: unknownAlbumName, keyword) }
                                        AlbumLibraryScreen(
                                            displayedAlbums = albums.displayed,
                                            sectionIndexMap = albumPresentation.sectionIndexMap,
                                            query = albums.query,
                                            scanStatus = uiState.scanStatus,
                                            sortConfig = albumPresentation.sortConfig.copy(
                                                gridStyle = albumSortConfig.gridStyle,
                                            ),
                                            onAlbumClick = { album ->
                                                dismissLibrarySearchFocus()
                                                standaloneLibraryParent = detailParent
                                                selectedAlbumKey = album.key
                                                albumParentRoute = AppRoute.ROOT
                                                albumParentArtistKey = null
                                                currentRoute = AppRoute.ALBUM_DETAIL
                                            },
                                            scrollBehavior = pageLibraryScrollBehavior,
                                            gridState = checkNotNull(if (searchQuery != null) pageAlbumsSearchGridState else pageAlbumsGridState),
                                            contentPadding = contentPadding,
                                            showIndex = showIndex,
                                        )
                                    }

                                    LIBRARY_ARTISTS_TAB_INDEX -> {
                                        val artists = rememberLibrarySearch(
                                            if (searchQuery == null) artistPresentation.items else sortedArtists(),
                                            librarySearchQuery, searchQuery, unknownArtistName,
                                        ) { artist, keyword -> searchMatch(artist.name ?: unknownArtistName, keyword) }
                                        ArtistLibraryScreen(
                                            displayedArtists = artists.displayed,
                                            sectionIndexMap = artistPresentation.sectionIndexMap,
                                            query = artists.query,
                                            scanStatus = uiState.scanStatus,
                                            sortConfig = artistPresentation.sortConfig,
                                            onArtistClick = { artist ->
                                                dismissLibrarySearchFocus()
                                                standaloneLibraryParent = detailParent
                                                openTrackArtist(artist)
                                            },
                                            scrollBehavior = pageLibraryScrollBehavior,
                                            listState = checkNotNull(if (searchQuery != null) pageArtistsSearchListState else pageArtistsListState),
                                            contentPadding = contentPadding,
                                            showIndex = showIndex,
                                        )
                                    }

                                    LIBRARY_FOLDERS_TAB_INDEX -> FolderLibraryScreen(
                                        displayedFolders = folderPresentation.items,
                                        sectionIndexMap = folderPresentation.sectionIndexMap,
                                        scanStatus = uiState.scanStatus,
                                        sortConfig = folderPresentation.sortConfig,
                                        onFolderClick = { folder ->
                                            dismissLibrarySearchFocus()
                                            standaloneLibraryParent = detailParent
                                            selectedFolderKey = folder.key
                                            currentRoute = AppRoute.FOLDER_DETAIL
                                        },
                                        onOpenInternalStorage = {
                                            dismissLibrarySearchFocus()
                                            standaloneLibraryParent = detailParent
                                            internalStoragePath = INTERNAL_STORAGE_ROOT
                                            currentRoute = AppRoute.INTERNAL_STORAGE
                                        },
                                        onBlockFolder = { path ->
                                            viewModel.addBlockedFolderPath(path)
                                        },
                                        scrollBehavior = pageLibraryScrollBehavior,
                                        listState = checkNotNull(pageFoldersListState),
                                        contentPadding = contentPadding,
                                        showIndex = showIndex,
                                    )
                                }
                            }
                            if (split && searchQuery == null) {
                                HorizontalPager(
                                    state = libraryPagerState,
                                    modifier = Modifier.fillMaxSize(),
                                    userScrollEnabled = false,
                                    overscrollEffect = null,
                                    verticalAlignment = Alignment.Top,
                                ) { libraryPage ->
                                    renderLibrarySection(libraryPage)
                                }
                            } else {
                                renderLibrarySection(checkNotNull(section))
                            }
                        }
                    }
                }
            }
        val content: @Composable (PaddingValues) -> Unit =
            { outerPadding ->
            // 根标签页的搜索按钮与搜索栏必须定义在这里：
            // 外层既没有 LocalBottomSearchOwner（底部按钮注册不到），
            // 也不在 PageScaffold 内（拿不到 LocalGlassSearchPage），点了不会有任何反应。
            val toggleRootSearch: () -> Unit = {
                songSearchVisible = !songSearchVisible
                songSearchFocused = songSearchVisible
            }
            // 只有当前标签页注册搜索按钮与搜索栏。三个根页面共用同一个按钮 owner 和
            // 同一份展开状态，若都注册，点一次搜索会同时展开三份 GlassSearchOverlay，
            // 叠在最上面的（设置页）会把当前页盖住，看起来就像"跳到了设置页"。
            fun rootSearchActionsFor(active: Boolean): @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
                if (active) {
                    val inBottomBar = publishLibraryBottomSearchAction(
                        visible = songSearchVisible,
                        onClick = toggleRootSearch,
                    )
                    if (!inBottomBar) {
                        LibrarySearchButton(visible = songSearchVisible, onClick = toggleRootSearch)
                    }
                }
            }
            fun rootSearchBottomContentFor(active: Boolean): @Composable () -> Unit = {
                if (active) {
                    LibrarySearchBar(
                        visible = songSearchVisible,
                        focused = songSearchFocused,
                        queryState = songSearchQuery,
                        label = "搜索哔哩哔哩全站",
                        onFocusedChange = { songSearchFocused = it },
                        // 全屏播放器盖在上面时搜索覆盖层必须让出系统返回，否则返回会先收起搜索页；
                        // holdSearchQueryOnReturn 用于从 UP 主页返回时跳过首帧清空查询词。
                        backEnabled = !playerMounted && !holdSearchQueryOnReturn,
                        onVisibleChange = { visible ->
                            songSearchVisible = visible
                            if (!visible) songSearchFocused = false
                        },
                    )
                }
            }
            FixedPageBackgroundHost(
                modifier = Modifier.fillMaxSize(),
                refreshSignal = {
                    pagerState.currentPage + pagerState.currentPageOffsetFraction +
                        if (settings.librarySplitView) libraryPagerState.currentPageOffsetFraction else 0f
                },
            ) {
            // Each page owns its top bar so the title moves with the Pager, like the Miuix demo.
            val rootPageNestedScroll = if (requestedBottomBarStyle == BottomBarStyle.GLASS && !landscape) {
                // Let the root scrollable settle edge drags handed off by its preview rows.
                remember { object : NestedScrollConnection { } }
            } else {
                PagerDefaults.pageNestedScrollConnection(pagerState, Orientation.Horizontal)
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .overScrollHorizontal()
                    .trackFixedWallpaperMotion(),
                // 搜索面板打开时锁定左右翻页：此时横向手势应该留给别的控件，
                // 而不是把结果页滑走（滑走会丢掉搜索上下文）。
                userScrollEnabled = !songSearchVisible &&
                    !(landscape && requestedBottomBarStyle == BottomBarStyle.GLASS) && rootPagerUserScrollEnabled(
                    selectedPage = playerPagerState.selectedPage,
                    homeRecommendationGestureActive = homeRecommendationGestureActive,
                ),
                verticalAlignment = Alignment.Top,
                beyondViewportPageCount = maxOf(
                    1, pagerState.currentPage - firstVisitedPage, lastVisitedPage - pagerState.currentPage,
                    kotlin.math.abs(playerPagerState.selectedPage - pagerState.currentPage),
                ),
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    snapAnimationSpec = PlayerPagerNavigationSpringSpec,
                ),
                pageNestedScrollConnection = rootPageNestedScroll,
                overscrollEffect = null,
                key = { it },
            ) { page ->
                Box(rememberRootPageConstraints(pagerState, page), propagateMinConstraints = true) {
                CompositionLocalProvider(LocalRootPageWallpaperFixed provides true) {
                when (page) {
                    HOME_TAB_INDEX -> PlayerPage(
                        title = homeTitle,
                        outerPadding = PaddingValues(0.dp),
                        scrollBehavior = homeScrollBehavior,
                        useSmallTopAppBar = useSmallTopAppBar,
                        actions = rootSearchActionsFor(
                            pagerState.currentPage == HOME_TAB_INDEX,
                        ),
                        bottomContent = rootSearchBottomContentFor(
                            pagerState.currentPage == HOME_TAB_INDEX,
                        ),
                    ) { contentPadding, scrollBehavior ->
                        val searchQuery = LocalGlassSearchQuery.current
                        // 首次进入首页时自动拉一次 B 站音乐区流；失败会写进 biliHomeError 显示出来。
                        LaunchedEffect(Unit) { viewModel.loadBiliHomeFeed() }
                        LaunchedEffect(searchQuery) {
                            if (searchQuery != null) {
                                viewModel.searchBiliMusic(searchQuery)
                            }
                        }
                        Crossfade(
                            targetState = searchQuery,
                            animationSpec = tween(220),
                            label = "homeSearchCrossfade",
                        ) { activeQuery ->
                            if (activeQuery != null) {
                                BiliSearchResults(
                                    tracks = biliTracks,
                                    loading = biliLoading,
                                    error = biliError,
                                    query = activeQuery,
                                    onPlay = viewModel::playBiliTracks,
                                    onUploaderClick = openBiliUploader,
                                    contentPadding = contentPadding,
                                )
                            } else {
                                BiliHomeFeedScreen(
                                    tracks = biliHomeFeed,
                                    loading = biliHomeLoading,
                                    error = biliHomeError,
                                    landscape = windowWidth > windowHeight,
                                    scrollBehavior = scrollBehavior,
                                    contentPadding = contentPadding,
                                    onPlay = viewModel::playBiliTracks,
                                    onUploaderClick = openBiliUploader,
                                    onRefresh = { viewModel.loadBiliHomeFeed() },
                                )
                            }
                        }
                    }

                    // 音乐库改为 B 站收藏：收藏夹 / 收藏合集两栏。
                    // 打开收藏夹/合集时就地展开，顶栏标题随之变成对应名称，
// 大标题↔小标题的切换和渐进模糊都靠同一个 scrollBehavior 驱动。
                    LIBRARY_TAB_INDEX -> PlayerPage(
                        title = selectedBiliFolder
                            ?.takeIf { biliLibraryFolderOpen }
                            ?.title
                            ?.takeIf { it.isNotBlank() }
                            ?: libraryTitle,
                        outerPadding = outerPadding,
                        scrollBehavior = settingsScrollBehavior,
                        useSmallTopAppBar = useSmallTopAppBar,
                        actions = rootSearchActionsFor(
                            pagerState.currentPage == LIBRARY_TAB_INDEX,
                        ),
                        bottomContent = rootSearchBottomContentFor(
                            pagerState.currentPage == LIBRARY_TAB_INDEX,
                        ),
                    ) { contentPadding, _ ->
                        val libraryScrollBehavior = settingsScrollBehavior
                        val librarySearchQuery = LocalGlassSearchQuery.current
                        LaunchedEffect(librarySearchQuery) {
                            if (librarySearchQuery != null) {
                                viewModel.searchBiliMusic(librarySearchQuery)
                            }
                        }
                        Crossfade(
                            targetState = librarySearchQuery,
                            animationSpec = tween(220),
                            label = "librarySearchCrossfade",
                        ) { activeQuery ->
                        if (activeQuery != null) {
                            BiliSearchResults(
                                tracks = biliTracks,
                                loading = biliLoading,
                                error = biliError,
                                query = activeQuery,
                                onPlay = viewModel::playBiliTracks,
                                onUploaderClick = openBiliUploader,
                                contentPadding = contentPadding,
                            )
                        } else {
                        BiliLibraryScreen(
                            account = biliAccount,
                            createdFolders = biliFolders,
                            collectedFolders = biliCollectedFolders,
                            busy = biliBusy,
                            message = biliLibraryMessage,
                            contentPadding = contentPadding,
                            onLogin = { biliAccountSheet = BiliAccountSheetMode.LOGIN },
                            onLoad = viewModel::loadBiliLibrary,
                            onOpenFolder = { folder, _ ->
                                selectedBiliFolder = folder
                                biliLibraryFolderOpen = true
                                viewModel.openBiliFolder(folder)
                            },
                            onFolderExpand = openBiliFolderMorph,
                            folderContents = biliFolderContents,
                            selectedFolder = selectedBiliFolder.takeIf { biliLibraryFolderOpen && biliFolderMorphFolder == null },
                            onBackToList = { biliLibraryFolderOpen = false },
                            onLoadMore = {
                                val folder = biliFolderMorphFolder ?: selectedBiliFolder
                                folder?.let(viewModel::loadMoreBiliFolder)
                            },
                            onPlay = viewModel::playBiliFavorites,
                            onUploaderClick = openBiliUploader,
                            onCloseFolder = {
                                if (!biliLibraryFolderOpen) selectedBiliFolder = null
                            },
                            bottomContentPadding = outerPadding.calculateBottomPadding(),
                            scrollBehavior = libraryScrollBehavior,
                        )
                        }
                        }
                    }

                    SETTINGS_TAB_INDEX -> PlayerPage(
                        title = settingsTitle,
                        outerPadding = outerPadding,
                        scrollBehavior = settingsScrollBehavior,
                        useSmallTopAppBar = useSmallTopAppBar,
                        actions = rootSearchActionsFor(
                            pagerState.currentPage == SETTINGS_TAB_INDEX,
                        ),
                        bottomContent = rootSearchBottomContentFor(
                            pagerState.currentPage == SETTINGS_TAB_INDEX,
                        ),
                    ) { contentPadding, scrollBehavior ->
                        val settingsSearchQuery = LocalGlassSearchQuery.current
                        LaunchedEffect(settingsSearchQuery) {
                            if (settingsSearchQuery != null) {
                                viewModel.searchBiliMusic(settingsSearchQuery)
                            }
                        }
                        if (settingsSearchQuery != null) {
                            BiliSearchResults(
                                tracks = biliTracks,
                                loading = biliLoading,
                                error = biliError,
                                query = settingsSearchQuery,
                                onPlay = viewModel::playBiliTracks,
                                onUploaderClick = openBiliUploader,
                                contentPadding = contentPadding,
                            )
                            return@PlayerPage
                        }
                        SettingsScreen(
                            defaultHomePage = settings.defaultHomePage,
                            onDefaultHomePageChange = viewModel::setDefaultHomePage,
                            onOpenThemeSettings = {
                                themeSettingsListState.requestScrollToItem(0)
                                themeSettingsScrollBehavior.state.heightOffset = 0f
                                themeSettingsScrollBehavior.state.contentOffset = 0f
                                currentRoute = AppRoute.THEME_SETTINGS
                            },
                            onOpenLyricsSettings = {
                                currentRoute = AppRoute.LYRICS_SETTINGS
                            },
                            onOpenAbout = { currentRoute = AppRoute.ABOUT },
                            onOpenPlaybackBehavior = { currentRoute = AppRoute.PLAYBACK_BEHAVIOR },
                            onOpenRearScreen = { currentRoute = AppRoute.REAR_SCREEN },
                            onOpenAudioOutput = { currentRoute = AppRoute.AUDIO_OUTPUT },
                            onOpenListeningStatistics = {
                                currentRoute = AppRoute.LISTENING_STATISTICS
                            },
                            onOpenBiliAccount = {
                                // 账号面板改用 Miuix WindowBottomSheet：不再跳页面。
                                biliAccountSheet = if (biliAccount == null) {
                                    BiliAccountSheetMode.LOGIN
                                } else {
                                    BiliAccountSheetMode.ACCOUNT
                                }
                                viewModel.refreshBiliAccount()
                            },
                            scrollBehavior = scrollBehavior,
                            contentPadding = contentPadding,
                        )
                    }

                    else -> Unit
                }
                }
                }
            }
            }
        }

        val currentRouteContentKey = when (currentRoute) {
            AppRoute.ALBUM_DETAIL -> selectedAlbumKey
            AppRoute.ARTIST_DETAIL -> selectedArtistKey
            AppRoute.FOLDER_DETAIL -> selectedFolderKey
            AppRoute.BILI_FAVORITE_DETAIL -> selectedBiliFolder?.id?.toString()
            AppRoute.BILI_UPLOADER -> biliUploaderMid.takeIf { it > 0L }?.toString()
            AppRoute.INTERNAL_STORAGE -> INTERNAL_STORAGE_ROOT
            AppRoute.PLAYLIST_DETAIL -> selectedPlaylistId
            else -> null
        }
        val baseNavBackStack = remember(
            currentRoute,
            currentRouteContentKey,
            albumParentRoute,
            albumParentArtistKey,
            artistParentRoute,
            artistParentAlbumKey,
            playlistParentRoute,
            selectedPlaylistId,
            standaloneLibraryParent,
        ) {
            val root = AppNavDestination(AppRoute.ROOT, depth = 0)
            val playlistStack = buildList {
                add(root)
                if (playlistParentRoute == AppRoute.PLAYLISTS) {
                    add(AppNavDestination(AppRoute.PLAYLISTS, depth = size))
                }
                add(AppNavDestination(AppRoute.PLAYLIST_DETAIL, selectedPlaylistId, depth = size))
            }
            val libraryParentStack = when (standaloneLibraryParent) {
                AppRoute.ROOT -> listOf(root)
                AppRoute.PLAYLIST_DETAIL -> playlistStack
                else -> listOf(root, AppNavDestination(standaloneLibraryParent, depth = 1))
            }
            when {
                currentRoute == AppRoute.ROOT || currentRoute == AppRoute.BACKUP -> listOf(root)
                // 账号 / 登录已改为WindowBottomSheet，不再入栈。
                currentRoute == AppRoute.BILI_FAVORITES -> listOf(root, AppNavDestination(AppRoute.BILI_FAVORITES, depth = 1))
                // UP 主主页：从播放页进入，返回直接回到原页面。
                currentRoute == AppRoute.BILI_UPLOADER -> listOf(
                    root,
                    AppNavDestination(
                        AppRoute.BILI_UPLOADER,
                        contentKey = biliUploaderMid.takeIf { it > 0L }?.toString(),
                        depth = 1,
                    ),
                )
                currentRoute == AppRoute.BILI_FAVORITE_DETAIL -> buildList {
                    add(root)
                    add(AppNavDestination(AppRoute.BILI_FAVORITES, depth = size))
                    add(AppNavDestination(AppRoute.BILI_FAVORITE_DETAIL, contentKey = selectedBiliFolder?.id?.toString(), depth = size, biliFolderId = selectedBiliFolder?.id, biliFolderTitle = selectedBiliFolder?.title, biliFolderCount = selectedBiliFolder?.mediaCount ?: 0))
                }
                currentRoute == AppRoute.INTERNAL_STORAGE -> buildList {
                    addAll(libraryParentStack)
                    add(AppNavDestination(AppRoute.INTERNAL_STORAGE, contentKey = INTERNAL_STORAGE_ROOT, depth = size))
                }
                currentRoute == AppRoute.ALBUM_DETAIL &&
                    albumParentRoute == AppRoute.ARTIST_DETAIL &&
                    albumParentArtistKey != null -> buildList {
                    addAll(libraryParentStack)
                    add(
                        AppNavDestination(
                            route = AppRoute.ARTIST_DETAIL,
                            contentKey = albumParentArtistKey,
                            depth = size,
                        ),
                    )
                    add(
                        AppNavDestination(
                            route = AppRoute.ALBUM_DETAIL,
                            contentKey = selectedAlbumKey,
                            depth = size,
                        ),
                    )
                }
                currentRoute == AppRoute.ARTIST_DETAIL &&
                    artistParentRoute == AppRoute.ALBUM_DETAIL &&
                    artistParentAlbumKey != null -> buildList {
                    addAll(libraryParentStack)
                    if (
                        albumParentRoute == AppRoute.ARTIST_DETAIL &&
                            albumParentArtistKey != null
                    ) {
                        add(
                            AppNavDestination(
                                route = AppRoute.ARTIST_DETAIL,
                                contentKey = albumParentArtistKey,
                                depth = size,
                            ),
                        )
                    }
                    add(
                        AppNavDestination(
                            route = AppRoute.ALBUM_DETAIL,
                            contentKey = artistParentAlbumKey,
                            depth = size,
                        ),
                    )
                    add(
                        AppNavDestination(
                            route = AppRoute.ARTIST_DETAIL,
                            contentKey = selectedArtistKey,
                            depth = size,
                        ),
                    )
                }
                currentRoute == AppRoute.MAIN_BACKGROUND -> listOf(
                    root,
                    AppNavDestination(AppRoute.THEME_SETTINGS, depth = 1),
                    AppNavDestination(currentRoute, depth = 2),
                )
                currentRoute == AppRoute.LYRICS_INTERFACE -> listOf(
                    root,
                    AppNavDestination(AppRoute.LYRICS_SETTINGS, depth = 1),
                    AppNavDestination(AppRoute.LYRICS_INTERFACE, depth = 2),
                )
                currentRoute == AppRoute.SPONSOR -> listOf(
                    root,
                    AppNavDestination(AppRoute.ABOUT, depth = 1),
                    AppNavDestination(AppRoute.SPONSOR, depth = 2),
                )
                currentRoute == AppRoute.PLAYLIST_DETAIL -> playlistStack
                currentRoute in listOf(AppRoute.ALBUM_DETAIL, AppRoute.ARTIST_DETAIL, AppRoute.FOLDER_DETAIL) &&
                    standaloneLibraryParent != AppRoute.ROOT -> libraryParentStack + AppNavDestination(
                    route = currentRoute,
                    contentKey = currentRouteContentKey,
                    depth = libraryParentStack.size,
                )
                else -> listOf(
                    root,
                    AppNavDestination(
                        route = currentRoute,
                        contentKey = currentRouteContentKey,
                        depth = 1,
                    ),
                )
            }
        }
        val desiredNavBackStack = if (showEqualizer) {
            baseNavBackStack + AppNavDestination(AppRoute.EQUALIZER, depth = baseNavBackStack.size)
        } else baseNavBackStack
        val navBackStack = rememberNavBackStack<AppNavDestination>(
            *desiredNavBackStack.toTypedArray(),
        )
        // Reconcile before composing entries so no frame renders the new route with the old stack.
        Snapshot.withMutableSnapshot {
            synchronizeAppNavBackStack(navBackStack, desiredNavBackStack)
        }
        fun popRoute() {
            if (showEqualizer) {
                showEqualizer = false
                if (navBackStack.lastOrNull()?.let { (it as? AppNavDestination)?.route } == AppRoute.EQUALIZER) {
                    navBackStack.removeAt(navBackStack.lastIndex)
                }
                if (returnToPlayerFromEqualizer) openCurrentPlayer()
                returnToPlayerFromEqualizer = false
                return
            }
            val previousRoute = currentRoute
            if (currentRoute == AppRoute.INTERNAL_STORAGE) {
                val trail = internalStorageDirectoryTrail(internalStoragePath)
                val parent = trail.getOrNull(trail.lastIndex - 1)
                if (parent == null) currentRoute = standaloneLibraryParent else internalStoragePath = parent
            } else if (
                currentRoute == AppRoute.ALBUM_DETAIL &&
                albumParentRoute == AppRoute.ARTIST_DETAIL &&
                albumParentArtistKey != null
            ) {
                returnToAlbumParentArtist(null)
            } else if (
                currentRoute == AppRoute.ARTIST_DETAIL &&
                artistParentRoute == AppRoute.ALBUM_DETAIL &&
                artistParentAlbumKey != null
            ) {
                returnToArtistParentAlbum(null)
            } else if (currentRoute == AppRoute.LYRICS_INTERFACE) {
                currentRoute = AppRoute.LYRICS_SETTINGS
            } else if (currentRoute == AppRoute.MAIN_BACKGROUND) {
                currentRoute = AppRoute.THEME_SETTINGS
            } else if (currentRoute == AppRoute.SPONSOR) {
                currentRoute = AppRoute.ABOUT
            } else if (currentRoute == AppRoute.BILI_LOGIN || currentRoute == AppRoute.BILI_ACCOUNT) {
                currentRoute = AppRoute.ROOT
            } else if (currentRoute == AppRoute.BILI_FAVORITES) {
                currentRoute = AppRoute.ROOT
            } else if (currentRoute == AppRoute.BILI_FAVORITE_DETAIL) {
                currentRoute = AppRoute.BILI_FAVORITES
            } else if (currentRoute == AppRoute.BILI_UPLOADER) {
                // 收藏/合集二级页一直挂在下面（embedded 静态态），这里只要切回首页，
                // 二级页就原样露出来；从播放页 / 搜索结果进来的则回到首页。
                currentRoute = AppRoute.ROOT
            } else if (
                currentRoute == AppRoute.PLAYLIST_DETAIL &&
                playlistParentRoute == AppRoute.PLAYLISTS
            ) {
                currentRoute = AppRoute.PLAYLISTS
            } else {
                currentRoute = when (currentRoute) {
                    AppRoute.ALBUM_DETAIL, AppRoute.ARTIST_DETAIL, AppRoute.FOLDER_DETAIL -> standaloneLibraryParent
                    else -> AppRoute.ROOT
                }
            }
            // Miuix consumes the pop synchronously before releasing predictive gesture ownership.
            if (currentRoute != previousRoute && navBackStack.size > 1) {
                navBackStack.removeAt(navBackStack.lastIndex)
            }
        }
        val navigateBack = {
            Snapshot.withMutableSnapshot {
                when {
                    showEqualizer -> popRoute()
                    detailSelectionActive -> detailSelectionExitRequest += 1
                    showQueue -> showQueue = false
                    else -> popRoute()
                }
            }
        }
        val missingLibraryDetails = if (uiState.settingsLoaded && uiState.scanStatus !is ScanStatus.Scanning) {
            remember(desiredNavBackStack, uiState.albums, uiState.artists, uiState.folders) {
                desiredNavBackStack.missingLibraryDetailCount(uiState.albums, uiState.artists, uiState.folders)
            }
        } else 0
        val hapticFeedback = LocalHapticFeedback.current
        val onNavigationTabSelected: (Int) -> Unit = { selectedTab ->
            val shouldHaptic = shouldTriggerTabSwitchHaptic(
                enabled = settings.hapticFeedbackEnabled,
                selectedPage = playerPagerState.selectedPage,
                targetPage = selectedTab,
            )
            if (shouldHaptic) hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            val wideSidebar = landscape && requestedBottomBarStyle == BottomBarStyle.GLASS
            Snapshot.withMutableSnapshot {
                if (wideSidebar && (showEqualizer || currentRoute != AppRoute.ROOT)) {
                    sidebarEntryRoute = AppRoute.ROOT
                }
                showEqualizer = false
                returnToPlayerFromEqualizer = false
                if (navBackStack.size > 1) navBackStack.subList(1, navBackStack.size).clear()
                currentRoute = AppRoute.ROOT
            }
            if (wideSidebar) playerPagerState.snapToPage(selectedTab)
            else playerPagerState.animateToPage(selectedTab)
        }
        var customBackgroundBlurPreview by remember(settings.customBackgroundId) {
            mutableStateOf<Int?>(null)
        }
        LaunchedEffect(settings.customBackgroundBlurPercent, customBackgroundBlurPreview) {
            if (customBackgroundBlurPreview == settings.customBackgroundBlurPercent) {
                customBackgroundBlurPreview = null
            }
        }
        val customPageBackground = rememberCustomPageBackground(
            settings, loadedCustomBackground, customBackgroundBlurPreview,
        )
        var customBackgroundDimPreview by remember(settings.customBackgroundId) { mutableStateOf<Int?>(null) }
        LaunchedEffect(settings.customBackgroundDimPercent, customBackgroundDimPreview) {
            if (customBackgroundDimPreview == settings.customBackgroundDimPercent) customBackgroundDimPreview = null
        }
        var customBackgroundCardBlurPreview by remember(settings.customBackgroundId) { mutableStateOf<Int?>(null) }
        LaunchedEffect(settings.customBackgroundCardBlurPercent, customBackgroundCardBlurPreview) {
            if (customBackgroundCardBlurPreview == settings.customBackgroundCardBlurPercent) customBackgroundCardBlurPreview = null
        }
        var customBackgroundCardOpacityPreview by remember(settings.customBackgroundId) { mutableStateOf<Int?>(null) }
        LaunchedEffect(settings.customBackgroundCardOpacityPercent, customBackgroundCardOpacityPreview) {
            if (customBackgroundCardOpacityPreview == settings.customBackgroundCardOpacityPercent) customBackgroundCardOpacityPreview = null
        }
        CompositionLocalProvider(
            LocalTrackMutationActions provides TrackMutationActions(
                hiddenContentUris = hiddenTrackUris,
                onHide = viewModel::hideTrack,
                onRestore = viewModel::restoreTracks,
                onDelete = deleteTrackSource,
            ),
            LocalCustomPageBackground provides customPageBackground,
            LocalCustomBackgroundBlurRadius provides customWallpaperBlurRadius(
                customBackgroundBlurPreview ?: settings.customBackgroundBlurPercent,
            ),
            LocalSongListArtworkVisible provides settings.showSongListArtwork,
            LocalSongListFileNameVisible provides settings.showSongListFileName,
            LocalSongListDurationVisible provides settings.showSongListDuration,
            LocalCustomBackgroundDimAlpha provides
                (normalizeCustomBackgroundDimPercent(customBackgroundDimPreview ?: settings.customBackgroundDimPercent) / 100f),
            LocalPageCardBlurRadius provides pageCardBlurRadius(
                customBackgroundCardBlurPreview ?: settings.customBackgroundCardBlurPercent,
            ),
            LocalPageCardSurfaceAlpha provides pageCardSurfaceAlpha(
                customBackgroundCardOpacityPreview ?: settings.customBackgroundCardOpacityPercent,
            ),
            LocalTopBarBlurSettings provides TopBarBlurSettings(
                blurEnabled = settings.blurEnabled,
            ),
        ) {
            val rootContainerColor = rootPageContainerColor()
            val opaqueRoot = rootContainerColor.isUnspecified
            FixedPageBackgroundHost(
                modifier = Modifier.fillMaxSize(),
                refreshSignal = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
                opaqueContent = opaqueRoot,
            ) {
            val bottomSheetBackdrop = rememberBlurBackdrop(opaqueContent = opaqueRoot)
            val overlayBackdropConsumers = remember { mutableStateMapOf<Any, Unit>() }
            val useBottomSearch = requestedBottomBarStyle == BottomBarStyle.GLASS && !landscape
            // Overlay content is composed by the root popup host.
            CompositionLocalProvider(
                LocalGlassMenus provides glassMenus,
                LocalBottomSheetBlurBackdrop provides bottomSheetBackdrop,
                LocalRootOverlayBackdropConsumers provides overlayBackdropConsumers,
                LocalBottomSearchActions provides bottomSearchActions.takeIf { useBottomSearch },
            ) {
                Scaffold(
                    modifier = Modifier.customPageBackground(),
                    containerColor = rootContainerColor,
                    popupHost = {
                        GlassMenuLayer(glassMenus)
                        MiuixPopupHost()
                    },
                ) { _ ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .captureRootOverlayBackdrop(bottomSheetBackdrop) { menuOwnsBack }
                        .then(if (opaqueRoot) Modifier.background(MiuixTheme.colorScheme.surface) else Modifier),
                ) {
                    val searchDestination = desiredNavBackStack.lastOrNull()?.entryContentKey()
                    val currentSearchAction = bottomSearchActions.values.firstOrNull {
                        useBottomSearch && it.owner == searchDestination && it.active.value
                    }
                    val searchDestinationKey = searchDestination to navigationPresentationPage.takeIf { currentRoute == AppRoute.ROOT }
                    var preparedSearchDestination by remember { mutableStateOf<Pair<String?, Int?>?>(null) }
                    val destinationHasSearch = !showEqualizer && useBottomSearch && when (currentRoute) {
                        // 搜索按钮常驻：根页面任何标签页都可直接搜 B 站全站。
                        AppRoute.ROOT -> true
                        AppRoute.ALBUMS, AppRoute.ARTISTS, AppRoute.PLAYLIST_DETAIL -> true
                        AppRoute.FOLDER_DETAIL -> uiState.folders.any {
                            it.key == selectedFolderKey && it.tracks.isNotEmpty()
                        }
                        AppRoute.INTERNAL_STORAGE -> internalStorageHierarchy.directories[
                            internalStorageHierarchy.closestDirectoryKey(internalStoragePath)
                        ]?.tracks?.isNotEmpty() == true
                        else -> false
                    }
                    if (currentSearchAction != null || !destinationHasSearch) {
                        SideEffect { preparedSearchDestination = searchDestinationKey }
                    }
                    val pageNavigationHideMotion = if (!showEqualizer && currentRoute == AppRoute.ROOT) null
                        else secondaryPageEnterMotion(settings.navigationTransitionStyle)
                    val sidebarSelection = selectedSidebarShortcut(desiredNavBackStack, sidebarRoutes)
                    val pageScaffoldContent: @Composable () -> Unit = {
                    PlayerScaffold(
                            playerNavigationOffset = {
                                playerNavigationOffset(
                                    source = playerTransition.overlayMiniPlayerBounds,
                                    target = playerTransition.fullPlayerBounds,
                                    progress = playerTransition.progress,
                                )
                            },
                            bottomSearchAction = currentSearchAction,
                            showBottomSearch = currentSearchAction != null ||
                                (destinationHasSearch && preparedSearchDestination != searchDestinationKey),
                            searchExpanded = currentSearchAction?.expanded?.value == true,
                            searchOpen = currentSearchAction?.searchOpen?.value == true,
                            selectedTab = playerPagerState.selectedPage,
                            onTabSelected = onNavigationTabSelected,
                            navigationHideMotion = pageNavigationHideMotion,
                            showNavigation = shouldShowNavigation(
                                currentRouteIsRoot = !showEqualizer && currentRoute == AppRoute.ROOT,
                                landscape = landscape,
                                requestedBottomBarStyle = requestedBottomBarStyle,
                                renderedBottomBarStyle = resolveBottomBarStyle(
                                    renderedBottomBarStyle,
                                    liquidGlassSupported,
                                ),
                            ) &&
                                // 收藏夹/合集二级页（含形变展开）期间收起 tab 栏，只留 mini 播放器。
                                // 两个 scaffold 都用各自既有的滑出/淡出动画，mini 播放器位置不动。
                                // 退场动画一开始就放行（biliFolderMorphClosing），
                                // tab 栏的滑入与卡片缩回列表同步，不会慢半拍。
                                (biliFolderMorphFolder == null || biliFolderMorphClosing) &&
                                !(currentRoute == AppRoute.ROOT && biliLibraryFolderOpen) &&
                                currentRoute != AppRoute.BILI_FAVORITE_DETAIL &&
                                // UP 主个人页也收起 tab 栏（返回靠顶栏的返回按钮）。
                                currentRoute != AppRoute.BILI_UPLOADER &&
                                // 设置分区所有二级页都收起 tab 栏，只留 mini 播放器。
                                !isSettingsSecondaryRoute(currentRoute) &&
                                // 搜索展开期间也收起 tab 栏：搜索结果页底部只留 mini 播放器，
                                // 否则一排 tab 会挤在结果列表下面，还会和底部搜索按钮重复。
                                !(currentSearchAction?.searchOpen?.value == true) &&
                                !(currentSearchAction?.expanded?.value == true),
                            showNavigationRailOnSecondary =
                                landscape &&
                                    (requestedBottomBarStyle == BottomBarStyle.NORMAL || requestedBottomBarStyle == BottomBarStyle.LIQUID_GLASS),
                            persistedNavigationRailExpanded = settings.navigationRailExpanded,
                            onNavigationRailExpandedChange = viewModel::setNavigationRailExpanded,
                            bottomBarStyle = renderedBottomBarStyle,
                            smallPlayerBar = renderedSmallPlayerBar,
                            liquidGlassSupported = liquidGlassSupported,
                            isDark = isDark,
                            blurEnabled = settings.blurEnabled,
                            backdropRefreshKey = currentRoute,
                            backdropPagingSignal = {
                                pagerState.currentPage + pagerState.currentPageOffsetFraction +
                                    if (settings.librarySplitView) libraryPagerState.currentPageOffsetFraction else 0f
                            },
                            miniPlayer = { chrome ->
                                // 设置二级页只保留内容本身，不显示底部迷你播放器。
                                if (!isSettingsSecondaryRoute(currentRoute)) {
                                MiniPlayerHost(
                                    viewModel = viewModel,
                                    compactPlayback = compactPlaybackState,
                                    artworkState = miniArtworkState,
                                    circularArtwork = settings.circularArtwork,
                                    squareArtwork = squarePlayerArtwork,
                                    showMiniPlayerLyrics = settings.showMiniPlayerLyrics,
                                    lyricAnimationMode = settings.lyricAnimationMode,
                                    lyricAdvanceEnabled = settings.lyricAdvanceEnabled,
                                    chrome = chrome,
                                    onChromeChanged = { miniPlayerChrome = it },
                                    interactiveHighlight = miniPlayerInteractiveHighlight,
                                    onOpen = { scale, offsetX ->
                                        playerTransition.open(
                                            miniPlayerScale = scale,
                                            miniPlayerOffsetX = offsetX,
                                            requireFreshMiniFrame =
                                                chrome.liquidGlassActive && chrome.backdrop != null,
                                        )
                                    },
                                    onOpenQueue = { showQueue = true },
                                    onPlayerDragStart = { scale, offsetX ->
                                        playerTransition.beginMiniPlayerDrag(
                                            miniPlayerScale = scale,
                                            miniPlayerOffsetX = offsetX,
                                            requireFreshMiniFrame =
                                                chrome.liquidGlassActive && chrome.backdrop != null,
                                        )
                                    },
                                    onPlayerDrag = playerTransition::dragMiniPlayerBy,
                                    onPlayerDragEnd = playerTransition::endMiniPlayerDrag,
                                    onPlayerDragCancel = playerTransition::cancelDrag,
                                    capturedPressScale = playerTransition.capturedMiniPlayerPressScale,
                                    capturedSwipeTranslationX = playerTransition.capturedMiniPlayerOffsetX,
                                    playerContentLayer = miniPlayerContentLayer,
                                    frameRecordingGeneration = frameRecordingGeneration,
                                    recordForTransition = playerTransition.isMounted,
                                    drawInPlace =
                                        !playerTransition.isMounted || !playerTransition.sharedLayersReady,
                                    inPlaceContentAlpha = if (immersiveArtwork) {
                                        { playerSheetMiniContentAlpha(playerTransition.progress) }
                                    } else null,
                                    surfaceVisible =
                                        !playerTransition.isMounted ||
                                            !playerTransition.sharedLayersReady,
                                    sharedArtworkVisible =
                                        !playerTransition.separateArtworkOverlayReady ||
                                            !playerTransition.isTransitionActive ||
                                            !sharedPlayerArtworkEnabled ||
                                            playerSheetArtworkIsOffscreen(playerTransition),
                                    playerSheetProgress = { playerTransition.progress },
                                    onLayerRecorded = { generation, size ->
                                        playerTransition.markMiniContentFrameRecorded(
                                            windowSize,
                                            generation,
                                            size,
                                        )
                                    },
                                    onPlayerBoundsChanged = { playerTransition.updateMiniPlayerBounds(it, windowSize) },
                                    onPlayerContentBoundsChanged =
                                        { playerTransition.updateMiniPlayerContentBounds(it, windowSize) },
                                    onPlayerControlsBoundsChanged =
                                        { playerTransition.updateMiniPlayerControlsBounds(it, windowSize) },
                                    onArtworkBoundsChanged = { playerTransition.updateMiniArtworkBounds(it, windowSize) },
                                )
                                }
                            },
                    ) { outerPadding, _ ->
                            val layoutDirection = LocalLayoutDirection.current
                            val currentOuterPadding by rememberUpdatedState(outerPadding)
                            var retainedRootBottomPadding by remember(
                                miniPlayerUsesNormalChrome,
                            ) {
                                mutableStateOf(outerPadding.calculateBottomPadding())
                            }
                            if (currentRoute == AppRoute.ROOT) {
                                SideEffect {
                                    retainedRootBottomPadding = maxOf(
                                        retainedRootBottomPadding,
                                        outerPadding.calculateBottomPadding(),
                                    )
                                }
                            }
                            val rootPadding = PaddingValues(
                                start = outerPadding.calculateStartPadding(layoutDirection),
                                top = outerPadding.calculateTopPadding(),
                                end = outerPadding.calculateEndPadding(layoutDirection),
                                bottom = retainedRootBottomPadding,
                            )
                            val currentRootPadding by rememberUpdatedState(rootPadding)
                            Box(
                                modifier = Modifier.fillMaxSize().onGloballyPositioned {
                                    playerContentBounds = it.boundsInRoot()
                                },
                            ) {
                                val indexBottomPadding = miniPlayerTop?.takeIf {
                                    hasCurrentItem && playerContentBounds.height > 0f
                                }?.let { top ->
                                    with(density) {
                                        (playerContentBounds.bottom - top).coerceIn(0f, playerContentBounds.height).toDp()
                                    }
                                } ?: outerPadding.calculateBottomPadding()
                                CompositionLocalProvider(
                                    LocalAlphabetIndexBottomPadding provides indexBottomPadding,
                                ) {
                                PredictiveNavDisplay(
                                    backStack = navBackStack,
                                    predictiveBackEnabled =
                                        settings.predictiveBackEnabled && !showQueue,
                                    backEnabled = !playerTransition.isMounted,
                                    menuOwnsBack = { menuOwnsBack },
                                    withinPageBackEnabled = currentSearchAction?.searchOpen?.value == true ||
                                        (currentRoute == AppRoute.ROOT && biliLibraryFolderOpen) ||
                                        (!showEqualizer && currentRoute == AppRoute.INTERNAL_STORAGE &&
                                        internalStoragePath != INTERNAL_STORAGE_ROOT && !showQueue),
                                    transitionStyle = settings.navigationTransitionStyle,
                                    isDark = isDark,
                                    onBack = {
                                        when {
                                            // 收藏夹合集详情是页内状态：返回先回到收藏列表，而不是退出应用。
                                            currentSearchAction?.searchOpen?.value == true ->
                                                currentSearchAction.onClick.value()
                                            currentRoute == AppRoute.ROOT && biliLibraryFolderOpen ->
                                                biliLibraryFolderOpen = false
                                            else -> navigateBack()
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    entry<AppNavDestination>(
                                        contentKey = AppNavDestination::entryContentKey,
                                        transition = if (currentRoute == AppRoute.BILI_LOGIN || currentRoute == AppRoute.BILI_ACCOUNT || currentRoute == AppRoute.BILI_FAVORITES || currentRoute == AppRoute.BILI_FAVORITE_DETAIL) ImmediateNavigationTransition else if (
                                            landscape && shouldUseImmediateSidebarNavigation(windowWidth, windowHeight, requestedBottomBarStyle) &&
                                            sidebarEntryRoute != null
                                        ) ImmediateNavigationTransition else null,
                                        swipeDismiss = when {
                                            menuOwnsBack -> NavSwipeDirection.None
                                            !showEqualizer && currentRoute == AppRoute.INTERNAL_STORAGE &&
                                                internalStoragePath != INTERNAL_STORAGE_ROOT -> NavSwipeDirection.None
                                            else -> null
                                        },
                                    ) { route ->
                                        val transitionScope = LocalNavTransitionScope.current
                                        if (missingLibraryDetails > 0 && route == desiredNavBackStack.last()) {
                                            LaunchedEffect(route, missingLibraryDetails, transitionScope) {
                                                // Let an active back gesture commit or cancel before popping.
                                                snapshotFlow {
                                                    !transitionScope.isRunning && transitionScope.relativeDepth == 0f
                                                }.first { it }
                                                Snapshot.withMutableSnapshot {
                                                    if (currentRoute == route.route && navBackStack.lastOrNull() == route) {
                                                        detailSelectionActive = false
                                                        repeat(missingLibraryDetails) { popRoute() }
                                                    }
                                                }
                                            }
                                        }
                                        LaunchedEffect(route.route, sidebarEntryRoute, transitionScope) {
                                            if (route.route != sidebarEntryRoute) return@LaunchedEffect
                                            snapshotFlow {
                                                !transitionScope.isRunning && transitionScope.relativeDepth == 0f
                                            }.first { it }
                                            // End the immediate sidebar switch; subsequent pushes and pops use the normal transition.
                                            if (sidebarEntryRoute == route.route) sidebarEntryRoute = null
                                        }
                                        CompositionLocalProvider(
                                            LocalBottomSearchOwner provides route.entryContentKey(),
                                            LocalSecondaryTopBar provides (route.route != AppRoute.ROOT),
                                        ) {
                                            if (route.route == AppRoute.ROOT) {
                                                content(
                                                    currentRootPadding,
                                                )
                                            } else {
                                                val routeBottomPadding =
                                                    currentOuterPadding
                                                        .calculateBottomPadding()
                                                Box(
                                                    modifier = Modifier.fillMaxSize(),
                                                ) {
                                                    when (route.route) {
                                                    // 账号 / 登录已改为 WindowBottomSheet，不再是路由。
                                                    AppRoute.BILI_ACCOUNT,
                                                    AppRoute.BILI_LOGIN,
                                                    AppRoute.BILI_FAVORITES -> Unit
                                                    AppRoute.INTERFACE_STYLE, AppRoute.THEME_SETTINGS ->
                                                        ThemeSettingsScreen(
                                                            settings = settings,
                                                            bottomContentPadding =
                                                                routeBottomPadding,
                                                            listState = themeSettingsListState,
                                                            scrollBehavior =
                                                                themeSettingsScrollBehavior,
                                                            onBack = navigateBack,
                                                            onThemeModeChange =
                                                                viewModel::setThemeMode,
                                                            onImmersiveModeChange =
                                                                viewModel::setImmersiveMode,
                                                            onHideStatusBarChange =
                                                                viewModel::setHideStatusBar,
                                                            onDynamicColorChange =
                                                                viewModel::setDynamicColorEnabled,
                                                            onDynamicColorSourceChange =
                                                                viewModel::setDynamicColorSource,
                                                            onPlaybackBackgroundStyleChange =
                                                                viewModel::setPlaybackBackgroundStyle,
                                                            onDynamicFlowStyleChange =
                                                                viewModel::setDynamicFlowStyle,
                                                            onCoverShapeChange =
                                                                viewModel::setCoverShape,
                                                            onArtworkFlipAnimationChange =
                                                                viewModel::setArtworkFlipAnimation,
                                                            onShowSongListArtworkChange =
                                                                viewModel::setShowSongListArtwork,
                                                            onShowSongListFileNameChange =
                                                                viewModel::setShowSongListFileName,
                                                            onShowSongListDurationChange =
                                                                viewModel::setShowSongListDuration,
                                                            onPredictiveBackChange =
                                                                viewModel::setPredictiveBackEnabled,
                                                            onNavigationTransitionStyleChange =
                                                                viewModel::setNavigationTransitionStyle,
                                                            onHapticFeedbackEnabledChange =
                                                                viewModel::setHapticFeedbackEnabled,
                                                            liquidGlassSupported = liquidGlassSupported,
                                                            onBlurChange = viewModel::setBlurEnabled,
                                                            onSmallPlayerBarChange = viewModel::setSmallPlayerBar,
                                                            onOpenMainBackground = {
                                                                currentRoute = AppRoute.MAIN_BACKGROUND
                                                            },
                                                        )

                                                    AppRoute.MAIN_BACKGROUND ->
                                                        MainBackgroundScreen(
                                                            settings = settings,
                                                            bottomContentPadding = routeBottomPadding,
                                                            listState = rememberLazyListState(),
                                                            scrollBehavior = MiuixScrollBehavior(),
                                                            onBack = navigateBack,
                                                            onImageChange = viewModel::setCustomBackground,
                                                            onDeleteImage = viewModel::deleteCustomBackground,
                                                            onBackgroundEnabledChange = viewModel::setCustomBackgroundEnabled,
                                                            onDimPercentChange = {
                                                                customBackgroundDimPreview = it
                                                                viewModel.setCustomBackgroundDimPercent(it)
                                                            },
                                                            onBlurPercentChange = {
                                                                customBackgroundBlurPreview = it
                                                                viewModel.setCustomBackgroundBlurPercent(it)
                                                            },
                                                            onCardBlurPercentChange = {
                                                                customBackgroundCardBlurPreview = it
                                                                viewModel.setCustomBackgroundCardBlurPercent(it)
                                                            },
                                                            onCardOpacityPercentChange = {
                                                                customBackgroundCardOpacityPreview = it
                                                                viewModel.setCustomBackgroundCardOpacityPercent(it)
                                                            },
                                                        )

                                                    AppRoute.LYRICS_SETTINGS ->
                                                        LyricsSettingsScreen(
                                                            settings = settings,
                                                            bottomContentPadding =
                                                                routeBottomPadding,
                                                            listState = rememberLazyListState(),
                                                            scrollBehavior = MiuixScrollBehavior(),
                                                            onBack = navigateBack,
                                                            onLyricsSourcePriorityChange =
                                                                viewModel::setLyricsSourcePriority,
                                                            onLyricsFormatPriorityChange =
                                                                viewModel::setLyricsFormatPriority,
                                                            onShowMiniPlayerLyricsChange =
                                                                viewModel::setShowMiniPlayerLyrics,
                                                            onShowArtworkLyricsChange =
                                                                viewModel::setShowArtworkLyrics,
                                                            onShowDesktopLyricsChange =
                                                                viewModel::setShowDesktopLyrics,
                                                            onDesktopLyricsLockedChange =
                                                                viewModel::setDesktopLyricsLocked,
                                                            onShowMusicTagEditorChange =
                                                                viewModel::setShowMusicTagEditor,
                                                            onShowLyricoEditorChange =
                                                                viewModel::setShowLyricoEditor,
                                                            onShowLunaBeatEditorChange =
                                                                viewModel::setShowLunaBeatEditor,
                                                            onShowSaltAudioEditorChange =
                                                                viewModel::setShowSaltAudioEditor,
                                                            onShowSaltAudioAnalyzerChange =
                                                                viewModel::setShowSaltAudioAnalyzer,
                                                            onOpenLyricsInterface = {
                                                                currentRoute = AppRoute.LYRICS_INTERFACE
                                                            },
                                                        )

                                                    AppRoute.REAR_SCREEN ->
                                                        RearScreenSettingsScreen(
                                                            bottomContentPadding = routeBottomPadding,
                                                            listState = rememberLazyListState(),
                                                            scrollBehavior = MiuixScrollBehavior(),
                                                            onBack = navigateBack,
                                                        )

                                                    AppRoute.LYRICS_INTERFACE -> {
                                                        val currentLyrics by viewModel.lyricsState.collectAsStateWithLifecycle()
                                                        LyricsInterfaceSettingsScreen(
                                                            settings = settings,
                                                            centerLyricsEnabled = !currentLyrics.isDuetForMedia(compactPlayback.currentItem?.mediaId),
                                                            bottomContentPadding =
                                                                routeBottomPadding,
                                                            listState = rememberLazyListState(),
                                                            scrollBehavior = MiuixScrollBehavior(),
                                                            onBack = navigateBack,
                                                            onLeftAlignPlayerTitleChange =
                                                                viewModel::setLeftAlignPlayerTitle,
                                                            onCenterLyricsChange =
                                                                viewModel::setCenterLyrics,
                                                            onShowLyricsTranslationChange =
                                                                viewModel::setShowLyricsTranslation,
                                                            onShowLyricsRomanizationChange =
                                                                viewModel::setShowLyricsRomanization,
                                                            onLyricsTranslationLanguageChange =
                                                                viewModel::setLyricsTranslationLanguage,
                                                            onLyricFontScaleChange =
                                                                viewModel::setLyricFontScale,
                                                            onLyricFontWeightChange =
                                                                viewModel::setLyricFontWeight,
                                                            onLyricBlurEnabledChange =
                                                                viewModel::setLyricBlurEnabled,
                                                            onLyricAdvanceEnabledChange =
                                                                viewModel::setLyricAdvanceEnabled,
                                                            onLyricAnimationModeChange =
                                                                viewModel::setLyricAnimationMode,
                                                            onHideControlsOnLyricsChange =
                                                                viewModel::setHideControlsOnLyrics,
                                                        )

                                                    }

                                                    AppRoute.LISTENING_STATISTICS -> {
                                                        ListeningStatisticsScreen(
                                                            tracks = uiState.tracks,
                                                            currentUri = compactPlayback.currentItem?.contentUri,
                                                            hiddenUris = hiddenTrackUris,
                                                            showDuration = settings.showListeningDuration,
                                                            onShowDurationChange = viewModel::setShowListeningDuration,
                                                            bottomContentPadding = routeBottomPadding,
                                                            onBack = navigateBack,
                                                            onPlay = onSongListTrackClick,
                                                        )
                                                    }

                                                    AppRoute.EQUALIZER -> EqualizerScreen(
                                                        gains = settings.equalizerGains,
                                                        onGainChange = viewModel::setEqualizerGain,
                                                        onReset = viewModel::resetEqualizer,
                                                        onBack = navigateBack,
                                                        bottomContentPadding = routeBottomPadding,
                                                    )

                                                    AppRoute.AUDIO_OUTPUT -> {
                                                        val highPrecision by viewModel.highPrecisionOutput.collectAsStateWithLifecycle()
                                                        val pauseFade by viewModel.playbackPauseFade.collectAsStateWithLifecycle()
                                                        AudioOutputScreen(
                                                            settings = settings,
                                                            bottomContentPadding = routeBottomPadding,
                                                            listState = rememberLazyListState(),
                                                            scrollBehavior = MiuixScrollBehavior(),
                                                            onBack = navigateBack,
                                                            playbackSpeed = compactPlayback.playbackSpeed,
                                                            audioSessionId = compactPlayback.audioSessionId,
                                                            onOpenEqualizer = {
                                                                returnToPlayerFromEqualizer = false
                                                                showEqualizer = true
                                                            },
                                                            highPrecisionOutput = highPrecision,
                                                            playbackPauseFade = pauseFade,
                                                            onAudioFocusEnabledChange = viewModel::setAudioFocusEnabled,
                                                            onTransientAudioFocusBehaviorChange = viewModel::setTransientAudioFocusBehavior,
                                                            onReplayGainEnabledChange = viewModel::setReplayGainEnabled,
                                                            onPlaybackSpeedChange = viewModel::setPlaybackSpeed,
                                                            onHighPrecisionOutputChange = viewModel::setHighPrecisionOutput,
                                                            onPlaybackPauseFadeChange = viewModel::setPlaybackPauseFade,
                                                            trackTransitionPreferences = {
                                                                com.smalljelly.melob.ui.screen.playback.TrackTransitionPreferences(
                                                                    settings.trackTransition,
                                                                    viewModel::setTrackTransitionMode,
                                                                    viewModel::setCrossfadeSeconds,
                                                                )
                                                            },
                                                        )
                                                    }

                                                    AppRoute.PLAYBACK_BEHAVIOR -> PlaybackBehaviorScreen(
                                                        settings = settings,
                                                        bottomContentPadding = routeBottomPadding,
                                                        listState = rememberLazyListState(),
                                                        scrollBehavior = MiuixScrollBehavior(),
                                                        onBack = navigateBack,
                                                        onAutoPlayOnStartChange = viewModel::setAutoPlayOnStart,
                                                        onTerminateOnTaskRemovedChange = viewModel::setTerminateOnTaskRemoved,
                                                        onShowNotificationPlaybackModeButtonChange =
                                                            viewModel::setShowNotificationPlaybackModeButton,
                                                        onShowNotificationCloseButtonChange =
                                                            viewModel::setShowNotificationCloseButton,
                                                    )

                                                    AppRoute.ABOUT -> AboutScreen(
                                                        bottomContentPadding = routeBottomPadding,
                                                        customBackgroundSelected = settings.customBackgroundEnabled && settings.customBackgroundId != null,
                                                        onBack = navigateBack,
                                                        onOpenSponsor = {
                                                            currentRoute = AppRoute.SPONSOR
                                                        },
                                                    )

                                                      // UP 主主页改成压在最上层的浮层（BiliUploaderOverlay），
                                                      // 路由这里保持空页，避免导航转场再插一层画面。
                                                      AppRoute.BILI_UPLOADER -> Unit

                                                      AppRoute.BILI_FAVORITE_DETAIL -> BiliFolderScreen(
                                                         folder = selectedBiliFolder,
                                                         tracks = biliFolderContents?.tracks.orEmpty(),
                                                         hasMore = biliFolderContents?.hasMore == true,
                                                         busy = biliBusy,
                                                         bottomPadding = PaddingValues(bottom = routeBottomPadding),
                                                         onBack = navigateBack,
                                                         onUploaderClick = openBiliUploader,
                                                         onLoadMore = {
                                                             selectedBiliFolder?.let(viewModel::loadMoreBiliFolder)
                                                         },
                                                         onPlay = viewModel::playBiliFavorites,
                                                     )

                                                     AppRoute.BACKUP -> Unit

                                                    AppRoute.SPONSOR -> SponsorScreen(
                                                        bottomContentPadding = routeBottomPadding,
                                                        onBack = navigateBack,
                                                    )

                                                    AppRoute.ALBUM_DETAIL -> {
                                                        val album = remember(
                                                            uiState.albums,
                                                            route.contentKey,
                                                        ) {
                                                            uiState.albums.firstOrNull {
                                                                it.key == route.contentKey
                                                            }
                                                        }
                                                        rememberLibraryDetailForExit(route.contentKey, album)?.let {
                                                            AlbumDetailScreen(
                                                                album = it,
                                                                artistGroups = uiState.artists,
                                                                currentTrackId = currentTrackId,
                                                                bottomContentPadding =
                                                                    routeBottomPadding,
                                                                onBack = navigateBack,
                                                                selectionExitRequest =
                                                                    detailSelectionExitRequest,
                                                                onSelectionModeChange = { active ->
                                                                    if (
                                                                        currentRoute ==
                                                                        AppRoute.ALBUM_DETAIL &&
                                                                        selectedAlbumKey ==
                                                                        route.contentKey
                                                                    ) {
                                                                        detailSelectionActive = active
                                                                    }
                                                                },
                                                                onTrackClick =
                                                                    onSongListTrackClick,
                                                                onAddToQueue = viewModel::insertIntoQueue,
                                                                onAddToPlaylist = { track ->
                                                                    openPlaylistPicker(listOf(track))
                                                                },
                                                                onAddAllToPlaylist =
                                                                    openPlaylistPickerForSelection,
                                                                onGoToAlbum = openTrackAlbum,
                                                                onGoToArtist = openTrackArtist,
                                                                onExternalEditReturned =
                                                                    viewModel::refreshTrackAfterExternalEdit,
                                                                showMusicTagEditor = settings.showMusicTagEditor,
                                                                showLyricoEditor = settings.showLyricoEditor,
                                                                showLunaBeatEditor = settings.showLunaBeatEditor,
                                                                showSaltAudioEditor = settings.showSaltAudioEditor,
                                                                showSaltAudioAnalyzer = settings.showSaltAudioAnalyzer,
                                                            )
                                                        }
                                                    }

                                                    AppRoute.ARTIST_DETAIL -> {
                                                        val artist = remember(
                                                            uiState.artists,
                                                            route.contentKey,
                                                        ) {
                                                            uiState.artists.firstOrNull {
                                                                it.key == route.contentKey
                                                            }
                                                        }
                                                        rememberLibraryDetailForExit(route.contentKey, artist)?.let {
                                                            ArtistDetailScreen(
                                                                artist = it,
                                                                artistGroups = uiState.artists,
                                                                currentTrackId = currentTrackId,
                                                                bottomContentPadding =
                                                                    routeBottomPadding,
                                                                albumGridStyle =
                                                                    albumSortConfig.gridStyle,
                                                                onBack = navigateBack,
                                                                selectionExitRequest =
                                                                    detailSelectionExitRequest,
                                                                onSelectionModeChange = { active ->
                                                                    if (
                                                                        currentRoute ==
                                                                        AppRoute.ARTIST_DETAIL &&
                                                                        selectedArtistKey ==
                                                                        route.contentKey
                                                                    ) {
                                                                        detailSelectionActive = active
                                                                    }
                                                                },
                                                                onAlbumClick = openAlbumFromArtist,
                                                                onTrackClick =
                                                                    onSongListTrackClick,
                                                                onAddToQueue = viewModel::insertIntoQueue,
                                                                onAddToPlaylist = { track ->
                                                                    openPlaylistPicker(listOf(track))
                                                                },
                                                                onAddAllToPlaylist =
                                                                    openPlaylistPickerForSelection,
                                                                onGoToAlbum = openTrackAlbum,
                                                                onGoToArtist = openTrackArtist,
                                                                onExternalEditReturned =
                                                                    viewModel::refreshTrackAfterExternalEdit,
                                                                showMusicTagEditor = settings.showMusicTagEditor,
                                                                showLyricoEditor = settings.showLyricoEditor,
                                                                showLunaBeatEditor = settings.showLunaBeatEditor,
                                                                showSaltAudioEditor = settings.showSaltAudioEditor,
                                                                showSaltAudioAnalyzer = settings.showSaltAudioAnalyzer,
                                                            )
                                                        }
                                                    }

                                                    AppRoute.FOLDER_DETAIL -> {
                                                        val folder = remember(
                                                            uiState.folders,
                                                            route.contentKey,
                                                        ) {
                                                            uiState.folders.firstOrNull {
                                                                it.key == route.contentKey
                                                            }
                                                        }
                                                        rememberLibraryDetailForExit(route.contentKey, folder)?.let {
                                                            FolderDetailScreen(
                                                                currentTrackContentUri = compactPlayback.currentItem?.contentUri,
                                                                miniPlayerTop = miniPlayerTop,
                                                                playerContentBounds = playerContentBounds,
                                                                onShufflePlay = viewModel::shuffleTracks,
                                                                folder = it,
                                                                sortConfig = settings.folderTrackSortConfigs[it.key]
                                                                    ?: MusicSortConfig(),
                                                                onSortConfigChange = { config ->
                                                                    viewModel.setFolderTrackSortConfig(it.key, config)
                                                                },
                                                                artistGroups = uiState.artists,
                                                                currentTrackId = currentTrackId,
                                                                bottomContentPadding =
                                                                    routeBottomPadding,
                                                                onBack = navigateBack,
                                                                selectionExitRequest =
                                                                    detailSelectionExitRequest,
                                                                onSelectionModeChange = { active ->
                                                                    if (
                                                                        currentRoute ==
                                                                        AppRoute.FOLDER_DETAIL &&
                                                                        selectedFolderKey ==
                                                                        route.contentKey
                                                                    ) {
                                                                        detailSelectionActive = active
                                                                    }
                                                                },
                                                                onTrackClick =
                                                                    onSongListTrackClick,
                                                                onAddToQueue = viewModel::insertIntoQueue,
                                                                onAddToPlaylist = { track ->
                                                                    openPlaylistPicker(listOf(track))
                                                                },
                                                                onAddTracksToPlaylist =
                                                                    openPlaylistPickerForSelection,
                                                                onGoToAlbum = openTrackAlbum,
                                                                onGoToArtist = openTrackArtist,
                                                                onExternalEditReturned =
                                                                    viewModel::refreshTrackAfterExternalEdit,
                                                                showMusicTagEditor = settings.showMusicTagEditor,
                                                                showLyricoEditor = settings.showLyricoEditor,
                                                                showLunaBeatEditor = settings.showLunaBeatEditor,
                                                                showSaltAudioEditor = settings.showSaltAudioEditor,
                                                                showSaltAudioAnalyzer = settings.showSaltAudioAnalyzer,
                                                            )
                                                        }
                                                    }

                                                    AppRoute.INTERNAL_STORAGE -> {
                                                        val key = internalStoragePath
                                                        val directory = internalStorageHierarchy.directories[key]
                                                            ?: internalStorageHierarchy.directories.getValue(
                                                                internalStorageHierarchy.closestDirectoryKey(key),
                                                            )
                                                        val songSortConfig = settings.folderTrackSortConfigs[directory.key]
                                                            ?: MusicSortConfig()
                                                        val children = remember(internalStorageHierarchy, directory.key) {
                                                            internalStorageHierarchy.childDirectories(directory.key)
                                                        }
                                                        val trail = internalStorageDirectoryTrail(directory.key)
                                                        val storageTitle = stringResource(R.string.folder_internal_storage)
                                                        val breadcrumbs = remember(trail, internalStorageHierarchy, storageTitle) {
                                                            trail.map { ancestor ->
                                                                val node = internalStorageHierarchy.directories.getValue(ancestor)
                                                                BreadcrumbItem(
                                                                    path = if (ancestor == INTERNAL_STORAGE_ROOT) INTERNAL_STORAGE_ROOT else node.path.substringAfterLast('/'),
                                                                    text = if (ancestor == INTERNAL_STORAGE_ROOT) storageTitle else node.name,
                                                                )
                                                            }
                                                        }
                                                        val folder = remember(directory, storageTitle) {
                                                            directory.asFolderGroup(
                                                                if (directory.key == INTERNAL_STORAGE_ROOT) storageTitle else directory.name,
                                                            )
                                                        }
                                                        folder.let {
                                                            FolderDetailScreen(
                                                                currentTrackContentUri = compactPlayback.currentItem?.contentUri,
                                                                miniPlayerTop = miniPlayerTop,
                                                                playerContentBounds = playerContentBounds,
                                                                onShufflePlay = viewModel::shuffleTracks,
                                                                folder = it,
                                                                sortConfig = songSortConfig,
                                                                onSortConfigChange = { config ->
                                                                    viewModel.setFolderTrackSortConfig(it.key, config)
                                                                },
                                                                artistGroups = uiState.artists,
                                                                currentTrackId = currentTrackId,
                                                                bottomContentPadding =
                                                                    routeBottomPadding,
                                                                childFolders = remember(children) { children.map { it.asFolderGroup() } },
                                                                scanStatus = uiState.scanStatus,
                                                                childSongCounts = remember(children) { children.associate { it.key to it.songCount } },
                                                                breadcrumbItems = breadcrumbs,
                                                                titleOverride = storageTitle,
                                                                onDirectoryClick = { internalStoragePath = it },
                                                                onBreadcrumbClick = { index ->
                                                                    trail.getOrNull(index)?.let { internalStoragePath = it }
                                                                },
                                                                onBlockFolder = viewModel::addBlockedFolderPath,
                                                                onBack = navigateBack,
                                                                selectionExitRequest =
                                                                    detailSelectionExitRequest,
                                                                onSelectionModeChange = { active ->
                                                                    if (
                                                                        currentRoute ==
                                                                        AppRoute.INTERNAL_STORAGE
                                                                    ) {
                                                                        detailSelectionActive = active
                                                                    }
                                                                },
                                                                onTrackClick =
                                                                    onSongListTrackClick,
                                                                onAddToQueue = viewModel::insertIntoQueue,
                                                                onAddToPlaylist = { track ->
                                                                    openPlaylistPicker(listOf(track))
                                                                },
                                                                onAddTracksToPlaylist =
                                                                    openPlaylistPickerForSelection,
                                                                onGoToAlbum = openTrackAlbum,
                                                                onGoToArtist = openTrackArtist,
                                                                onExternalEditReturned =
                                                                    viewModel::refreshTrackAfterExternalEdit,
                                                                showMusicTagEditor = settings.showMusicTagEditor,
                                                                showLyricoEditor = settings.showLyricoEditor,
                                                                showLunaBeatEditor = settings.showLunaBeatEditor,
                                                                showSaltAudioEditor = settings.showSaltAudioEditor,
                                                                showSaltAudioAnalyzer = settings.showSaltAudioAnalyzer,
                                                            )
                                                        }
                                                    }

                                                    AppRoute.ALBUMS, AppRoute.ARTISTS, AppRoute.FOLDERS ->
                                                        libraryContent(outerPadding, libraryRoutes.indexOf(route.route), navigateBack)
                                                    AppRoute.PLAYLISTS ->
                                                        PlaylistLibraryScreen(
                                                            playlists = playlistState.playlists,
                                                            loaded = playlistState.loaded,
                                                            onMovePlaylists = viewModel::movePlaylists,
                                                            landscape = windowWidth > windowHeight,
                                                            bottomContentPadding =
                                                                routeBottomPadding,
                                                            onBack = navigateBack,
                                                            onCreatePlaylist = {
                                                                if (playlistState.loaded) {
                                                                    playlistCreateRequest =
                                                                        PlaylistCreateRequest(
                                                                            tracks = emptyList(),
                                                                            openAfterCreate = true,
                                                                            detailParentRoute =
                                                                                AppRoute.PLAYLISTS,
                                                                        )
                                                                }
                                                            },
                                                            onPlaylistClick = { playlist ->
                                                                openPlaylist(
                                                                    playlist.id,
                                                                    AppRoute.PLAYLISTS,
                                                                )
                                                            },
                                                        )

                                                    AppRoute.PLAYLIST_DETAIL -> {
                                                        val playlist = remember(
                                                            playlistState.playlists,
                                                            route.contentKey,
                                                        ) {
                                                            playlistState.playlists.firstOrNull {
                                                                it.id == route.contentKey
                                                            }
                                                        }
                                                        playlist?.let {
                                                            PlaylistDetailScreen(
                                                                currentTrackContentUri = compactPlayback.currentItem?.contentUri,
                                                                miniPlayerTop = miniPlayerTop,
                                                                playerContentBounds = playerContentBounds,
                                                                onShufflePlay = viewModel::shuffleTracks,
                                                                playlist = it,
                                                                sortConfig = settings.playlistSortConfigs[it.id]
                                                                    ?: com.smalljelly.melob.data.playlist.PlaylistSortConfig(),
                                                                onSortConfigChange = { config ->
                                                                    viewModel.setPlaylistSortConfig(it.id, config)
                                                                },
                                                                libraryTracks = uiState.tracks,
                                                                readableContentUris =
                                                                    playlistState.readableContentUris,
                                                                currentTrackId = currentTrackId,
                                                                artistGroups = uiState.artists,
                                                                bottomContentPadding =
                                                                    routeBottomPadding,
                                                                onBack = navigateBack,
                                                                selectionExitRequest =
                                                                    detailSelectionExitRequest,
                                                                onSelectionModeChange = { active ->
                                                                    if (
                                                                        currentRoute ==
                                                                        AppRoute.PLAYLIST_DETAIL &&
                                                                        selectedPlaylistId ==
                                                                        route.contentKey
                                                                    ) {
                                                                        detailSelectionActive = active
                                                                    }
                                                                },
                                                                onTrackClick = onSongListTrackClick,
                                                                onAddToQueue = viewModel::insertIntoQueue,
                                                                onAddToPlaylist = { track ->
                                                                    openPlaylistPicker(listOf(track))
                                                                },
                                                                onGoToAlbum = openTrackAlbum,
                                                                onGoToArtist = openTrackArtist,
                                                                onExternalEditReturned =
                                                                    viewModel::refreshTrackAfterExternalEdit,
                                                                showMusicTagEditor = settings.showMusicTagEditor,
                                                                showLyricoEditor = settings.showLyricoEditor,
                                                                showLunaBeatEditor = settings.showLunaBeatEditor,
                                                                showSaltAudioEditor = settings.showSaltAudioEditor,
                                                                showSaltAudioAnalyzer = settings.showSaltAudioAnalyzer,
                                                                onRename = { name ->
                                                                    viewModel.renamePlaylist(
                                                                        it.id,
                                                                        name,
                                                                    )
                                                                },
                                                                onSetCustomCover = { uri ->
                                                                    viewModel.setPlaylistCustomCover(it.id, uri)
                                                                },
                                                                onDelete = {
                                                                    currentRoute =
                                                                        playlistParentRoute
                                                                    selectedPlaylistId = null
                                                                    viewModel.deletePlaylist(it.id)
                                                                },
                                                                onRemoveEntries = { entryIds ->
                                                                    viewModel.removePlaylistEntries(
                                                                        it.id,
                                                                        entryIds,
                                                                    )
                                                                },
                                                                onMoveEntry = { orderedEntryIds ->
                                                                    viewModel.movePlaylistEntry(
                                                                        it.id,
                                                                        orderedEntryIds,
                                                                    )
                                                                },
                                                            )
                                                        }
                                                    }

                                                            AppRoute.ROOT -> Unit
                                                        }
                                                }
                                            }
                                        }
                                        }
                                    }
                                }
                                // 收藏夹形变层挂在 Scaffold 的内容区之内：bottomBar（mini 播放器）
                                // 和 content 是同级节点且绘制在上层，二级页底部因此保持可见、可点。
                                // 层级压在页面内容之上、播放器拖拽层（2f）之下。
                                BiliFolderMorphOverlay(
                                    folder = biliFolderMorphFolder,
                                    cardBounds = biliFolderMorphBounds,
                                    cardSnapshot = biliFolderMorphSnapshot,
                                    tracks = biliFolderContents?.tracks.orEmpty(),
                                    hasMore = biliFolderContents?.hasMore == true,
                                    busy = biliBusy,
                                    title = biliFolderMorphFolder?.title
                                        ?.takeIf { it.isNotBlank() }
                                        ?: "收藏夹",
                                    // 之前固定传 0dp，列表最后一项会被 mini 播放器挡住；
                                    // 这里用 Scaffold 的内容内边距，滚动范围正好让开底栏。
                                    outerPadding = PaddingValues(
                                        bottom = outerPadding.calculateBottomPadding(),
                                    ),
                                    predictiveBackEnabled = settings.predictiveBackEnabled,
                                    // 进 UP 主主页时转为静态态：返回键归上层，
                                    // 二级页保持挂载，返回时无需重新展开。
                                    embedded = currentRoute == AppRoute.BILI_UPLOADER,
                                    modifier = Modifier.zIndex(1.5f),
                                    onLoadMore = {
                                        biliFolderMorphFolder?.let(viewModel::loadMoreBiliFolder)
                                    },
                                    onPlay = viewModel::playBiliFavorites,
                                    onUploaderClick = openBiliUploader,
                                    // 退场动画一开始就把 tab 栏放出来，两者同帧起步。
                                    onCloseStart = { biliFolderMorphClosing = true },
                                    onClose = {
                                        biliFolderMorphClosing = false
                                        biliFolderMorphFolder = null
                                        biliFolderMorphBounds = null
                                        biliFolderMorphSnapshot = null
                                    },
                                )
                                // UP 主主页压在最上层（2f > 二级页的 1.5f）：
                                // 进入时背后是原样不动的二级页，退出时滑出去露出的也是它。
                                com.smalljelly.melob.ui.screen.account.BiliUploaderOverlay(
                                    visible = currentRoute == AppRoute.BILI_UPLOADER,
                                    card = biliUploaderCard,
                                    tracks = biliUploaderTracks,
                                    totalCount = biliUploaderTotal,
                                    fullList = biliUploaderFullList,
                                    loading = biliUploaderLoading,
                                    loadingMore = biliUploaderLoadingMore,
                                    error = biliUploaderError,
                                    collections = biliUploaderCollections,
                                    selectedCollectionId = selectedBiliCollectionId,
                                    onSelectCollection = viewModel::selectBiliUploaderCollection,
                                    outerPadding = PaddingValues(
                                        bottom = outerPadding.calculateBottomPadding(),
                                    ),
                                    useSmallTopAppBar = useSmallTopAppBar,
                                    onBack = navigateBack,
                                    onPlay = viewModel::playBiliTracks,
                                    onLoadMore = viewModel::loadMoreBiliUploader,
                                    modifier = Modifier.zIndex(2f),
                                )
                                }
                        }
                    }
                    val retainedScaffoldContent = com.smalljelly.melob.ui.navigation.rememberNavigationHostContent(pageScaffoldContent)
                    // 播放器盖在页面上时，页面内的搜索覆盖层等返回处理器必须让出系统返回，
                    // 否则第一次返回会关掉播放器底下的搜索页（看起来没反应），第二次才关播放器。
                    CompositionLocalProvider(
                        LocalPlayerOverlayMounted provides playerTransition.isMounted,
                    ) {
                        retainedScaffoldContent()
                    }
                    // 哔哩哔哩账号 / 登录面板：Miuix 的窗口级 WindowBottomSheet，
                    // 不占路由，盖在页面与 mini 播放器之上，关闭后回到原页面。
                    BiliAccountSheet(
                        mode = biliAccountSheet,
                        account = biliAccount,
                        folders = biliFolders,
                        busy = biliBusy,
                        qrStatus = biliQrStatus,
                        qr = biliQr,
                        phoneText = biliPhone,
                        smsCaptchaKey = biliSmsCaptchaKey,
                        captcha = biliCaptcha,
                        message = null,
                        onGenerateQr = viewModel::beginBiliQrLogin,
                        onPrepareSms = viewModel::beginBiliSmsLogin,
                        onPhoneChange = viewModel::setBiliPhone,
                        onSendSms = viewModel::sendBiliSms,
                        onFinishSms = viewModel::finishBiliSmsLogin,
                        onCancelSmsCaptcha = viewModel::cancelBiliSmsCaptcha,
                        onLogout = {
                            viewModel.logoutBili()
                            biliAccountSheet = BiliAccountSheetMode.HIDDEN
                        },
                        onLoadFolders = viewModel::loadBiliFolders,
                        onOpenFolder = { folder ->
                            biliAccountSheet = BiliAccountSheetMode.HIDDEN
                            selectedBiliFolder = folder
                            viewModel.openBiliFolder(folder)
                            currentRoute = AppRoute.BILI_FAVORITE_DETAIL
                        },
                        onSyncFolder = viewModel::syncBiliFolder,
                        onRefreshAccount = viewModel::refreshBiliAccount,
                        onDismiss = { biliAccountSheet = BiliAccountSheetMode.HIDDEN },
                    )
                    BackHandler(
                        // 全屏播放器打开时，返回必须先收起播放器。
                        // 这里不能再排除「收藏夹形变层已展开」的情况：那样播放器打开时
                        // 本处理器根本不注册，返回会被形变层的 NavigationBackHandler 接走，
                        // 表现为侧滑先退回收藏/合集主页、再滑一次才收起播放器。
                        // 处理器按后注册优先（LIFO）调用，播放器打开得比形变层晚，
                        // 所以只要在这里注册就能拿到优先权。
                        enabled = playerTransition.isMounted && !menuOwnsBack,
                    ) {
                        if (!menuOwnsBack) closePlayer()
                    }
                    if (keepFullPlayerPrepared) {
                        val fullPlayerRecordingActive =
                            playerTransition.sharedLayersReady &&
                            playerTransition.isTransitionActive
                        val fullPlayerHostTranslationY = playerSheetResidentHostTranslationY(
                            miniPlayerAcceptsInput = playerTransition.miniPlayerAcceptsInput,
                            windowHeight = windowSize.height,
                        ).takeUnless { fullPlayerRecordingActive } ?: 0f
                        val contentArtworkColor = if (adaptiveFlow && !playerBackgroundDark &&
                            settings.dynamicColorEnabled && settings.dynamicColorSource == DynamicColorSource.PLAYBACK_ARTWORK
                        ) {
                            val source = playbackArtworkResource?.takeIf { it.artworkDark != null }?.artwork
                            remember(source) { source?.extractArtworkColor() }
                        } else playbackArtworkColor
                        FullPlayerHost(
                            viewModel = viewModel,
                            compactPlayback = compactPlaybackState,
                            artworkState = artworkState,
                            onArtworkDisplaySizeChanged = { artworkDisplaySizePx = it },
                            coverShape = settings.coverShape,
                            tracks = uiState.tracks,
                            artistGroups = uiState.artists,
                            playbackBackgroundStyle =
                                settings.playbackBackgroundStyle,
                            artworkResource = playbackArtworkResource,
                            dynamicFlowBackgroundState = dynamicFlowBackgroundState,
                            playbackBackgroundDark = playerBackgroundDark,
                            adaptiveFlow = adaptiveFlow,
                            immersiveBackdrops = immersiveBackdrops,
                            dynamicColorEnabled = settings.dynamicColorEnabled,
                            playbackContentColor = immersivePalette?.foreground ?: rememberPlaybackContentColor(
                                settings = settings,
                                playbackArtworkColor = contentArtworkColor,
                                backgroundDark = playerBackgroundDark,
                                hasItem = compactPlayback.currentItem != null,
                                animateArtworkChanges = !adaptiveFlow,
                            ),
                            immersiveLightAccent = if (immersiveArtwork && settings.dynamicColorEnabled &&
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && compactPlayback.currentItem != null
                            ) {
                                rememberPlaybackContentColor(
                                    settings = settings,
                                    playbackArtworkColor = playbackArtworkColor,
                                    backgroundDark = false,
                                    hasItem = true,
                                )
                            } else null,
                            lyricFontScale = settings.lyricFontScale,
                            lyricFontWeight = settings.lyricFontWeight,
                            lyricAnimationMode = settings.lyricAnimationMode,
                            lyricBlurEnabled = settings.lyricBlurEnabled,
                            lyricAdvanceEnabled = settings.lyricAdvanceEnabled,
                            centerLyrics = settings.centerLyrics,
                            leftAlignPlayerTitle = settings.leftAlignPlayerTitle,
                            hideControlsOnLyrics = settings.hideControlsOnLyrics,
                            immersiveMode = settings.immersiveMode,
                            showLyricsTranslation = settings.showLyricsTranslation,
                            showLyricsRomanization = settings.showLyricsRomanization,
                            lyricsTranslationLanguage = settings.lyricsTranslationLanguage,
                            showArtworkLyrics = settings.showArtworkLyrics,
                            showMusicTagEditor = settings.showMusicTagEditor,
                            showLyricoEditor = settings.showLyricoEditor,
                            showLunaBeatEditor = settings.showLunaBeatEditor,
                            showSaltAudioEditor = settings.showSaltAudioEditor,
                            showSaltAudioAnalyzer = settings.showSaltAudioAnalyzer,
                            onDismiss = closePlayer,
                            onOpenEqualizer = {
                                returnToPlayerFromEqualizer = true
                                closePlayer()
                                showEqualizer = true
                            },
                            onOpenQueue = { showQueue = true },
                            onAddToPlaylist = { track ->
                                openPlaylistPicker(listOf(track))
                            },
                            onGoToAlbum = openTrackAlbum,
                            onGoToArtist = openTrackArtist,
                            onGoToBiliUploader = openBiliUploader,
                            onGoToBiliVideoUploader = openBiliVideoUploader,
                            backgroundLayer = fullPlayerBackgroundLayer,
                            contentLayer = fullPlayerContentLayer,
                            frameRecordingGeneration = frameRecordingGeneration,
                            interactionEnabled = playerTransition.fullPlayerAcceptsInput &&
                                playerTransition.progress > 0f,
                            playerActive = playerTransition.isMounted,
                            blockUnderlyingInput = playerTransition.blocksUnderlyingInput,
                            lyricsPagingEnabled = playerTransition.isFullyExpanded,
                            drawInPlace = playerTransition.fullPlayerDrawsInPlace,
                            recordInPlace = playerTransition.fullPlayerFramesNeedRecording,
                            sharedArtworkVisible =
                                !playerTransition.separateArtworkOverlayReady ||
                                    !playerTransition.isTransitionActive ||
                                    !sharedPlayerArtworkEnabled ||
                                    playerSheetArtworkIsOffscreen(playerTransition),
                            initialArtworkPageSelected =
                                playerTransition.fullPlayerArtworkPageSelected,
                            onPlayerDragStart = playerTransition::beginFullPlayerDrag,
                            onPlayerDrag = playerTransition::dragBy,
                            onPlayerDragEnd = playerTransition::endDrag,
                            onPlayerDragCancel = playerTransition::cancelDrag,
                            onBackgroundLayerRecorded = { generation, size ->
                                playerTransition.markFullBackgroundFrameRecorded(
                                    windowSize,
                                    generation,
                                    size,
                                )
                            },
                            onContentLayerRecorded = { generation, size ->
                                playerTransition.markFullContentFrameRecorded(
                                    windowSize,
                                    generation,
                                    size,
                                )
                            },
                            onPlayerBoundsChanged = { bounds ->
                                playerTransition.updateFullPlayerBounds(
                                    androidx.compose.ui.geometry.Rect(
                                        left = bounds.left,
                                        top = bounds.top - fullPlayerHostTranslationY,
                                        right = bounds.right,
                                        bottom = bounds.bottom - fullPlayerHostTranslationY,
                                    ),
                                    windowSize,
                                )
                            },
                            onArtworkBoundsChanged = { bounds ->
                                playerTransition.updateFullArtworkBounds(
                                    androidx.compose.ui.geometry.Rect(
                                        left = bounds.left,
                                        top = bounds.top - fullPlayerHostTranslationY,
                                        right = bounds.right,
                                        bottom = bounds.bottom - fullPlayerHostTranslationY,
                                    ),
                                    windowSize,
                                )
                            },
                            onArtworkPageSelectedChanged =
                                playerTransition::updateFullPlayerArtworkPageSelected,
                            onLyricsArtworkBoundsChanged = { bounds ->
                                playerTransition.updateFullLyricsArtworkBounds(bounds, windowSize)
                            },
                            modifier = Modifier
                                .zIndex(
                                    if (playerTransition.fullPlayerDrawsInPlace) 1f else -1f,
                                )
                                .graphicsLayer {
                                    // Hidden recording sources must not inherit the animated input clip.
                                    translationY = fullPlayerHostTranslationY
                                },
                        )
                    }
                    PlayerSheetDragInputOverlay(
                        transition = playerTransition,
                        hasItem = true,
                        modifier = Modifier.zIndex(2f),
                        collapsedCornerRadius =
                            miniPlayerChrome?.cornerRadius ?: if (miniPlayerUsesNormalChrome) 18.dp else 32.dp,
                        liquidGlassActive =
                            miniPlayerChrome?.let { it.liquidGlassActive && it.backdrop != null } == true,
                    )
                    PlayerSheetMiniControlsInputOverlay(
                        transition = playerTransition,
                        hasItem = compactPlayback.currentItem != null,
                        normalChrome = miniPlayerUsesNormalChrome,
                        smallPlayerBar = renderedSmallPlayerBar,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onOpenQueue = { showQueue = true },
                        modifier = Modifier.zIndex(3f),
                    )
                    PlayerSheetContentOverlay(
                        transition = playerTransition,
                        miniPlayerContentLayer = miniPlayerContentLayer,
                        fullPlayerBackgroundLayer = fullPlayerBackgroundLayer,
                        fullPlayerContentLayer = fullPlayerContentLayer,
                        miniPlayerChrome = miniPlayerChrome,
                        miniPlayerInteractiveHighlight = miniPlayerInteractiveHighlight,
                        collapsedCornerRadius =
                            miniPlayerChrome?.cornerRadius ?: if (miniPlayerUsesNormalChrome) 18.dp else 32.dp,
                        floatingMiniPlayer = !miniPlayerUsesNormalChrome,
                        isDark = isDark,
                        immersiveArtwork = immersiveArtwork,
                    )
                    PlayerSheetArtworkOverlay(
                        playback = compactPlayback,
                        artworkState = artworkState,
                        transition = playerTransition,
                        collapsedCornerRadius = if (miniPlayerChrome?.style == BottomBarStyle.GLASS) {
                            if (settings.circularArtwork) miniPlayerChrome!!.artworkSize / 2
                            else miniPlayerChrome!!.glassArtworkCornerRadius
                        } else miniPlayerArtworkCornerRadius(
                            normalChrome = miniPlayerUsesNormalChrome,
                            smallPlayerBar = renderedSmallPlayerBar,
                            circular = settings.circularArtwork,
                        ),
                        enabled = sharedPlayerArtworkEnabled,
                        circularArtwork = settings.circularArtwork,
                        squareArtwork = squarePlayerArtwork,
                    )
                QueueSheetHost(
                    viewModel = viewModel,
                    playback = compactPlaybackState,
                    show = showQueue,
                    onDismiss = { showQueue = false },
                )
                PlaylistPickerOverlay(
                    tracks = playlistPickerTracks,
                    playlists = playlistState.playlists,
                    onDismiss = {
                        playlistPickerTracks = null
                        playlistPickerOnAdded = null
                    },
                    onCreateRequestDismiss = {
                        playlistPickerTracks = null
                    },
                    onCreatePlaylist = { tracks ->
                        playlistCreateRequest = PlaylistCreateRequest(
                            tracks = tracks,
                            openAfterCreate = false,
                        )
                    },
                    onPlaylistSelected = { playlistId, tracks ->
                        val playlist = playlistState.playlists.firstOrNull { candidate ->
                            candidate.id == playlistId
                        }
                        if (
                            playlist != null &&
                            viewModel.addTracksToPlaylist(playlistId, tracks)
                        ) {
                            Toast.makeText(
                                context,
                                resources.getString(R.string.playlist_added_to, playlist.name),
                                Toast.LENGTH_SHORT,
                            ).show()
                            playlistPickerTracks = null
                            val onAdded = playlistPickerOnAdded
                            playlistPickerOnAdded = null
                            onAdded?.invoke()
                        }
                    },
                )
                val createRequest = playlistCreateRequest
                PlaylistNameDialog(
                    show = createRequest != null,
                    title = stringResource(R.string.playlist_create_title),
                    requestFocusOnShow = true,
                    onDismiss = {
                        val request = playlistCreateRequest
                        playlistCreateRequest = null
                        if (request != null && !request.openAfterCreate) {
                            playlistPickerTracks = request.tracks
                        }
                    },
                    onConfirm = createPlaylist@{ name ->
                        val request = playlistCreateRequest ?: return@createPlaylist
                        val playlistId = viewModel.createPlaylist(
                            name = name,
                            initialTracks = if (request.openAfterCreate) {
                                request.tracks
                            } else {
                                emptyList()
                            },
                        )
                        if (playlistId != null) {
                            playlistCreateRequest = null
                            if (request.openAfterCreate) {
                                openPlaylist(playlistId, request.detailParentRoute)
                            } else {
                                playlistPickerTracks = request.tracks
                            }
                        }
                    },
                )
            }
            }
        }
    }
        }
}
}

private fun playerSheetArtworkIsOffscreen(
    transition: com.smalljelly.melob.ui.component.playback.PlayerSheetTransitionState,
): Boolean = transition.separateArtworkOverlayReady &&
    !sharedArtworkTargetIsOnscreen(
        artworkBounds = transition.overlayFullArtworkBounds,
        viewportBounds = transition.fullPlayerBounds,
    )
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
