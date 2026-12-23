package com.smalljelly.melob.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.smalljelly.melob.data.library.AlbumGroup
import com.smalljelly.melob.data.library.ArtistGroup
import com.smalljelly.melob.data.library.FolderGroup
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavKey

internal const val HOME_TAB_INDEX = 0
internal const val LIBRARY_TAB_INDEX = 1
internal const val SETTINGS_TAB_INDEX = 2
internal const val ROOT_TAB_COUNT = 3

internal fun rootPagerUserScrollEnabled(
    selectedPage: Int,
    homeRecommendationGestureActive: Boolean,
): Boolean = selectedPage != HOME_TAB_INDEX ||
    !homeRecommendationGestureActive

internal fun shouldTriggerTabSwitchHaptic(
    enabled: Boolean,
    selectedPage: Int,
    targetPage: Int,
): Boolean = enabled && selectedPage != targetPage

@Serializable
internal enum class AppRoute {
    ROOT,
    LISTENING_STATISTICS,
    PLAYBACK_BEHAVIOR,
    REAR_SCREEN,
    AUDIO_OUTPUT,
    EQUALIZER,
    THEME_SETTINGS,
    INTERFACE_STYLE, // Saved routes from older versions redirect to Theme Settings.
    MAIN_BACKGROUND,
    LYRICS_SETTINGS,
    LYRICS_INTERFACE,
    ABOUT,
    BACKUP, // Keep the saved route readable while the backup screen is unavailable.
    BILI_ACCOUNT,
    BILI_LOGIN,
    BILI_FAVORITES,
    BILI_FAVORITE_DETAIL,
    BILI_UPLOADER,
    ALBUM_DETAIL,
    ARTIST_DETAIL,
    FOLDER_DETAIL,
    INTERNAL_STORAGE,
    PLAYLISTS,
    ALBUMS,
    ARTISTS,
    FOLDERS,
    PLAYLIST_DETAIL,
    SPONSOR,
}

@Serializable
internal data class AppNavDestination(
    val route: AppRoute,
    val contentKey: String? = null,
    val depth: Int,
    val biliFolderId: Long? = null,
    val biliFolderTitle: String? = null,
    val biliFolderCount: Int = 0,
) : NavKey

// Keep miuix-nav identity tied to the stack slot so a return can swap the displayed
// detail object without changing a pop into a forward replacement transition.
internal fun AppNavDestination.entryContentKey(): String =
    if (route == AppRoute.INTERNAL_STORAGE) "melox:${route.name}:$depth:$contentKey"
    else "melox:${route.name}:$depth"

internal fun List<AppNavDestination>.missingLibraryDetailCount(
    albums: List<AlbumGroup>,
    artists: List<ArtistGroup>,
    folders: List<FolderGroup>,
): Int = lastIndex - indexOfLast { destination ->
    when (destination.route) {
        AppRoute.ALBUM_DETAIL -> albums.any { it.key == destination.contentKey }
        AppRoute.ARTIST_DETAIL -> artists.any { it.key == destination.contentKey }
        AppRoute.FOLDER_DETAIL -> folders.any { it.key == destination.contentKey }
        else -> true
    }
}

/** Keep drawing the last available detail until NavDisplay removes its entry. */
@Composable
internal fun <T : Any> rememberLibraryDetailForExit(contentKey: String?, detail: T?): T? {
    var lastDetail by remember(contentKey) { mutableStateOf<T?>(null) }
    if (detail != null) {
        SideEffect { lastDetail = detail }
    }
    return detail ?: lastDetail
}

internal fun selectedSidebarShortcut(
    destinations: List<AppNavDestination>,
    sidebarRoutes: List<AppRoute>,
): Int? = destinations.asReversed()
    .firstNotNullOfOrNull { destination -> sidebarRoutes.indexOf(destination.route).takeIf { it >= 0 } }

internal fun sidebarShortcutPrimaryPage(route: AppRoute?): Int? = when (route) {
    AppRoute.PLAYLISTS -> HOME_TAB_INDEX
    AppRoute.ALBUMS, AppRoute.ARTISTS, AppRoute.FOLDERS -> LIBRARY_TAB_INDEX
    else -> null
}

/**
 * 设置分区里的二级页。
 *
 * 这些页面只保留 mini 播放器、收起底部 tab 栏：设置是「进入某个功能」的线性流程，
 * 底栏会让页面显得没有一个明确的出口（液态玻璃样式尤其明显，它默认在所有路由都显示底栏）。
 */
internal fun isSettingsSecondaryRoute(route: AppRoute?): Boolean = when (route) {
    AppRoute.LISTENING_STATISTICS,
    AppRoute.PLAYBACK_BEHAVIOR,
    AppRoute.REAR_SCREEN,
    AppRoute.AUDIO_OUTPUT,
    AppRoute.EQUALIZER,
    AppRoute.THEME_SETTINGS,
    AppRoute.INTERFACE_STYLE,
    AppRoute.MAIN_BACKGROUND,
    AppRoute.LYRICS_SETTINGS,
    AppRoute.LYRICS_INTERFACE,
    AppRoute.ABOUT,
    AppRoute.BACKUP,
    AppRoute.SPONSOR,
    -> true
    else -> false
}

internal fun synchronizeAppNavBackStack(
    backStack: NavBackStack,
    destinations: List<AppNavDestination>,
) {
    var sharedCount = 0
    while (sharedCount < backStack.size && sharedCount < destinations.size) {
        val current = backStack[sharedCount] as? AppNavDestination ?: break
        val target = destinations[sharedCount]
        if (current.entryContentKey() != target.entryContentKey()) break
        if (current != target) backStack[sharedCount] = target
        sharedCount += 1
    }
    while (backStack.size > sharedCount) backStack.removeAt(backStack.lastIndex)
    for (index in sharedCount until destinations.size) backStack.add(destinations[index])
}
