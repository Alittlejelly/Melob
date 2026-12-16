package com.smalljelly.melob.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 音频条目卡片的圆角。 */
internal val AudioItemCardCornerRadius: Dp = 12.dp

/**
 * 音频条目卡片左右距列表边缘的边距。
 *
 * 只留一点点缝隙让相邻卡片看得出是独立个体；真正的留白交给行内 padding 和列表自身的
 * contentPadding，否则「外边距 + 内边距」叠起来会把内容推得太靠里。
 */
internal val AudioItemCardHorizontalGap: Dp = 4.dp

/**
 * 相邻音频条目卡片之间的一半间距。
 *
 * 卡片自己上下各留这么多，相邻两张加起来就是 [AudioItemCardVerticalGap] * 2，
 * 这样列表本身不用再为「逐条成卡」单独调配 `verticalArrangement`。
 */
internal val AudioItemCardVerticalGap: Dp = 3.dp

/**
 * 音频条目卡片底色：浅色模式纯白，深色模式 `#FF242424`。
 *
 * 曲目列表铺在可自定义的页面背景上，逐条给一个不透明底能保证封面与文字的对比度。
 * 深色模式用 `#242424` 而不是纯黑，卡片才不会从页面上「挖」出一个洞。
 */
@Composable
internal fun audioItemCardColor(): Color =
    if (MiuixTheme.colorScheme.surface.luminance() < 0.5f) {
        Color(0xFF242424)
    } else {
        Color.White
    }
