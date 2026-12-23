package com.smalljelly.melob.ui.screen.account

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import com.smalljelly.melob.data.bili.BiliSpaceCardInner
import com.smalljelly.melob.data.bili.BiliTrack
import com.smalljelly.melob.ui.PlayerPage
import com.smalljelly.melob.ui.component.Icon
import com.smalljelly.melob.ui.component.IconButton
import com.smalljelly.melob.ui.component.navigationBackIcon
import com.smalljelly.melob.ui.component.topBarIconSize
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * UP 主个人主页，作为一层浮层渲染（不再走路由页）。
 *
 * 之前它是路由页：进/出都要靠导航转场，而收藏夹 / 合集二级页是盖在页面壳之上的形变浮层，
 * 两者层级交不出「二级页在最下、UP 主页在最上」这个关系，于是
 * - 进入时能透过转场看到背后的收藏/合集首页；
 * - 返回时无论硬切还是淡入，都会和正在退场的路由页叠出残影。
 *
 * 现在这一层压在最上面（zIndex 2f），自己带滑入 / 滑出：
 * 进入时背后就是原样不动的二级页，退出时滑出去露出来的也正是二级页，
 * 中间不存在第三层内容，也就没有背后穿帮和残影。
 */
@Composable
internal fun BiliUploaderOverlay(
    visible: Boolean,
    card: BiliSpaceCardInner?,
    tracks: List<BiliTrack>,
    totalCount: Int,
    fullList: Boolean,
    loading: Boolean,
    loadingMore: Boolean,
    error: String?,
    collections: List<com.smalljelly.melob.data.bili.BiliUploaderCollection> = emptyList(),
    selectedCollectionId: Long? = null,
    onSelectCollection: (Long?) -> Unit = {},
    outerPadding: PaddingValues,
    useSmallTopAppBar: Boolean,
    onBack: () -> Unit,
    onPlay: (List<BiliTrack>, Int) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier.fillMaxSize(),
        // 滑入比淡入更有「进入下一层」的方向感，距离只取屏宽的 1/8，动作收敛。
        enter = fadeIn(tween(220, easing = LinearOutSlowInEasing)) +
            slideInHorizontally(tween(320, easing = LinearOutSlowInEasing)) { it / 8 },
        exit = fadeOut(tween(160, easing = FastOutLinearInEasing)) +
            slideOutHorizontally(tween(220, easing = FastOutLinearInEasing)) { it / 10 },
    ) {
        // 按 mid 分组：从 A 的页面直接切到 B 时（浮层一直 visible），
        // 没有这个 key 就会沿用 A 的滚动位置和大标题收起状态。
        key(card?.mid ?: 0L) {
            val scrollBehavior = MiuixScrollBehavior()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 自身不透明：滑入/滑出过程中露出的边缘必须是本页的面板色，
                    // 而不是让下面那层透上来形成重影。
                    .background(MiuixTheme.colorScheme.surface),
            ) {
            PlayerPage(
                title = card?.name?.takeIf { it.isNotBlank() } ?: "UP 主",
                outerPadding = outerPadding,
                scrollBehavior = scrollBehavior,
                useSmallTopAppBar = useSmallTopAppBar,
                isRootPage = false,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = navigationBackIcon(),
                            contentDescription = "返回",
                            modifier = Modifier.topBarIconSize(),
                        )
                    }
                },
            ) { contentPadding, behavior ->
                BiliUploaderScreen(
                    card = card,
                    tracks = tracks,
                    totalCount = totalCount,
                    fullList = fullList,
                    loading = loading,
                    loadingMore = loadingMore,
                    error = error,
                    collections = collections,
                    selectedCollectionId = selectedCollectionId,
                    onSelectCollection = onSelectCollection,
                    contentPadding = contentPadding,
                    scrollBehavior = behavior,
                    onPlay = onPlay,
                    onLoadMore = onLoadMore,
                )
            }
            }
        }
    }
}
