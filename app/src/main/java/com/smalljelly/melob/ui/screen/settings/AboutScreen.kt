package com.smalljelly.melob.ui.screen.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import com.smalljelly.melob.ui.component.adjustPadding
import com.smalljelly.melob.ui.component.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smalljelly.melob.BuildConfig
import com.smalljelly.melob.R
import com.smalljelly.melob.ui.component.AppNameTitle
import com.smalljelly.melob.ui.component.TopBarBackdrop
import com.smalljelly.melob.ui.component.effect.AboutEffectBackground
import com.smalljelly.melob.ui.component.rememberBlurBackdrop
import com.smalljelly.melob.ui.component.PageCard as Card
import com.smalljelly.melob.ui.component.LocalCustomPageBackground
import top.yukonga.miuix.kmp.basic.CardDefaults
import com.smalljelly.melob.ui.component.Icon
import com.smalljelly.melob.ui.component.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.smalljelly.melob.ui.component.PageScaffold
import com.smalljelly.melob.ui.component.TopAppBar
import com.smalljelly.melob.ui.component.LocalPageSurfaceBackdrop
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import com.smalljelly.melob.ui.component.navigationBackIcon
import com.smalljelly.melob.ui.component.topBarIconSize
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.smalljelly.melob.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun AboutScreen(
    bottomContentPadding: Dp,
    customBackgroundSelected: Boolean,
    onBack: () -> Unit,
    onOpenSponsor: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val scrollProgress by remember {
        derivedStateOf {
            when {
                listState.firstVisibleItemIndex > 0 -> 1f
                else -> {
                    val spacer = listState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.key == "aboutHeaderSpacer" }
                    if (spacer != null && spacer.size > 0) {
                        (listState.firstVisibleItemScrollOffset.toFloat() / spacer.size)
                            .coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                }
            }
        }
    }

    PageScaffold(
        topBar = {
            TopBarBackdrop {
                TopAppBar(
                    title = stringResource(R.string.settings_about_title),
                    expandable = false,
                    modifier = Modifier,
                    scrollBehavior = scrollBehavior,
                    titleColor = MiuixTheme.colorScheme.onSurface,
                    glassTitleAlpha = { ((scrollProgress - 0.35f) / 0.65f).coerceIn(0f, 1f) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = navigationBackIcon(),
                                contentDescription = stringResource(R.string.back),
                                modifier = Modifier.topBarIconSize(),
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            AboutContent(
                padding = padding,
                listState = listState,
                scrollBehavior = scrollBehavior,
                scrollProgress = { scrollProgress },
                bottomContentPadding = bottomContentPadding,
                customBackgroundSelected = customBackgroundSelected,
                onOpenSponsor = onOpenSponsor,
            )
        }
    }
}

@Composable
private fun AboutContent(
    padding: PaddingValues,
    listState: androidx.compose.foundation.lazy.LazyListState,
    scrollBehavior: top.yukonga.miuix.kmp.basic.ScrollBehavior,
    scrollProgress: () -> Float,
    bottomContentPadding: Dp,
    customBackgroundSelected: Boolean,
    onOpenSponsor: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val density = LocalDensity.current
    val versionName = BuildConfig.VERSION_NAME.ifBlank { "1.0.0" }
    var headerHeight by remember { mutableStateOf(190.dp) }
    var contentBackdropCaptureCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val customBackgroundVisible = LocalCustomPageBackground.current != null
    val effectBackdrop = if (customBackgroundVisible || customBackgroundSelected) null else {
        rememberBlurBackdrop(includeCustomBackground = false,
            captureCoordinates = { contentBackdropCaptureCoordinates })
    }
    val contentBackdrop = if (customBackgroundVisible) LocalPageSurfaceBackdrop.current else effectBackdrop
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val logoBlend = remember(isDark) {
        if (isDark) {
            listOf(
                BlendColorEntry(Color(0xE6A1A1A1), BlurBlendMode.ColorDodge),
                BlendColorEntry(Color(0x4DE6E6E6), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xFF1AF500), BlurBlendMode.Lab),
            )
        } else {
            listOf(
                BlendColorEntry(Color(0xCC4A4A4A), BlurBlendMode.ColorBurn),
                BlendColorEntry(Color(0xFF4F4F4F), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xFF1AF200), BlurBlendMode.Lab),
            )
        }
    }
    val cardBlend = remember(isDark) {
        if (isDark) {
            listOf(
                BlendColorEntry(Color(0x4DA9A9A9), BlurBlendMode.Luminosity),
                BlendColorEntry(Color(0x1A9C9C9C), BlurBlendMode.PlusDarker),
            )
        } else {
            listOf(
                BlendColorEntry(Color(0x340034F9), BlurBlendMode.Overlay),
                BlendColorEntry(Color(0xB3FFFFFF), BlurBlendMode.HardLight),
            )
        }
    }

    AboutEffectBackground(
        modifier = Modifier.fillMaxSize(),
        useCustomBackground = customBackgroundSelected,
        backgroundModifier =
            effectBackdrop?.let { Modifier.onGloballyPositioned { coordinates -> contentBackdropCaptureCoordinates = coordinates }.layerBackdrop(it) } ?: Modifier,
        alpha = { 1f - scrollProgress() },
    ) {
        AboutHeader(
            versionName = versionName,
            contentPadding = padding,
            scrollProgress = scrollProgress,
            logoBlend = logoBlend,
            backdrop = contentBackdrop,
            onHeightChanged = { height ->
                headerHeight = with(density) { height.toDp() }
            },
        )
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(scrollBehavior = scrollBehavior)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = padding.adjustPadding(
                top = { it + if (customBackgroundSelected || customBackgroundVisible) 12.dp else 0.dp },
                bottom = { maxOf(it, bottomContentPadding) },
            ),
            overscrollEffect = null,
        ) {
            item(key = "aboutHeaderSpacer") {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(headerHeight + 218.dp),
                )
            }
            item(key = "aboutOptions") {
                Box {
                    Spacer(Modifier.fillParentMaxHeight())
                    val cardModifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp)
                        .then(
                            contentBackdrop?.takeUnless { customBackgroundVisible }?.let {
                                Modifier.textureBlur(
                                    backdrop = it,
                                    shape = RoundedCornerShape(16.dp),
                                    blurRadius = 60f,
                                    noiseCoefficient = BlurDefaults.NoiseCoefficient,
                                    colors = BlurDefaults.blurColors(blendColors = cardBlend),
                                )
                            } ?: Modifier,
                        )
                    val cardColors = CardDefaults.defaultColors(
                        color = if (contentBackdrop != null && !customBackgroundVisible) {
                            Color.Transparent
                        } else {
                            MiuixTheme.colorScheme.surfaceContainer
                        },
                        contentColor = MiuixTheme.colorScheme.onSurfaceContainer,
                    )
                    Column {
                        Card(modifier = cardModifier, colors = cardColors) {
                            ArrowPreference(
                                title = stringResource(R.string.about_project_title),
                                endActions = {
                                    Text(
                                        text = stringResource(R.string.about_github_label),
                                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    )
                                },
                                onClick = {
                                    uriHandler.openUri(PROJECT_URL)
                                },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.about_sponsor_title),
                                onClick = onOpenSponsor,
                            )
                        }
                        // 致谢：界面的不少实现思路来自 Melox 和 NexioUI，各给一个仓库入口。
                        Card(modifier = cardModifier, colors = cardColors) {
                            ArrowPreference(
                                title = stringResource(R.string.about_thanks_melox),
                                summary = MELOX_REPO_LABEL,
                                endActions = {
                                    Text(
                                        text = stringResource(R.string.about_github_label),
                                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    )
                                },
                                onClick = {
                                    uriHandler.openUri(MELOX_REPO_URL)
                                },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.about_thanks_nexio),
                                summary = NEXIO_REPO_LABEL,
                                endActions = {
                                    Text(
                                        text = stringResource(R.string.about_github_label),
                                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    )
                                },
                                onClick = {
                                    uriHandler.openUri(NEXIO_REPO_URL)
                                },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.about_thanks_sennagi),
                                summary = SENNAGI_LABEL,
                                endActions = {
                                    Text(
                                        text = stringResource(R.string.about_coolapk_label),
                                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    )
                                },
                                onClick = {
                                    uriHandler.openUri(SENNAGI_URL)
                                },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.about_thanks_rearcharge),
                                summary = REARCHARGE_REPO_LABEL,
                                endActions = {
                                    Text(
                                        text = stringResource(R.string.about_github_label),
                                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    )
                                },
                                onClick = {
                                    uriHandler.openUri(REARCHARGE_REPO_URL)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val PROJECT_URL = "https://github.com/Alittlejelly/Melob"
private const val MELOX_REPO_URL = "https://github.com/Alittlejelly/Melob"
private const val NEXIO_REPO_URL = "https://github.com/HaoZai000/NexioUI"
private const val MELOX_REPO_LABEL = "github.com/Alittlejelly/Melob"
private const val NEXIO_REPO_LABEL = "github.com/HaoZai000/NexioUI"
private const val SENNAGI_URL = "https://www.coolapk.com/u/2384534"
private const val SENNAGI_LABEL = "coolapk.com/u/2384534"
private const val REARCHARGE_REPO_URL = "https://github.com/NiToot/RearCharge"
private const val REARCHARGE_REPO_LABEL = "github.com/NiToot/RearCharge"

@Composable
private fun AboutHeader(
    versionName: String,
    contentPadding: PaddingValues,
    scrollProgress: () -> Float,
    logoBlend: List<BlendColorEntry>,
    backdrop: LayerBackdrop?,
    onHeightChanged: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = contentPadding.calculateStartPadding(LocalLayoutDirection.current),
                top = contentPadding.calculateTopPadding() + 92.dp,
                end = contentPadding.calculateEndPadding(LocalLayoutDirection.current),
            )
            .onSizeChanged { onHeightChanged(it.height) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .requiredSize(112.dp)
                .graphicsLayer {
                    val iconProgress = ((scrollProgress() - 0.35f) / 0.15f).coerceIn(0f, 1f)
                    alpha = 1f - iconProgress
                    scaleX = 1f - iconProgress * 0.05f
                    scaleY = 1f - iconProgress * 0.05f
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_monochrome),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier.requiredSize(200.dp)
                    .aboutHeaderBlur(
                        backdrop = backdrop,
                        cornerRadius = 24.dp,
                        blurRadius = 200f,
                        logoBlend = logoBlend,
                    ),
            )
        }

        AppNameTitle(
            modifier = Modifier
                .padding(top = 12.dp, bottom = 5.dp)
                .graphicsLayer {
                    val nameProgress = ((scrollProgress() - 0.20f) / 0.15f).coerceIn(0f, 1f)
                    alpha = 1f - nameProgress
                    scaleX = 1f - nameProgress * 0.05f
                    scaleY = 1f - nameProgress * 0.05f
                }
                .aboutHeaderBlur(
                    backdrop = backdrop,
                    cornerRadius = 16.dp,
                    blurRadius = 150f,
                    logoBlend = logoBlend,
                ),
        )

        Text(
            text = stringResource(R.string.about_version, versionName),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val versionProgress = ((scrollProgress() - 0.05f) / 0.15f).coerceIn(0f, 1f)
                    alpha = 1f - versionProgress
                    scaleX = 1f - versionProgress * 0.05f
                    scaleY = 1f - versionProgress * 0.05f
                },
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

private fun Modifier.aboutHeaderBlur(
    backdrop: LayerBackdrop?,
    cornerRadius: androidx.compose.ui.unit.Dp,
    blurRadius: Float,
    logoBlend: List<BlendColorEntry>,
): Modifier = if (backdrop == null) {
    this
} else {
    textureBlur(
        backdrop = backdrop,
        shape = RoundedCornerShape(cornerRadius),
        blurRadius = blurRadius,
        noiseCoefficient = BlurDefaults.NoiseCoefficient,
        colors = BlurColors(blendColors = logoBlend),
        contentBlendMode = BlendMode.DstIn,
    )
}
