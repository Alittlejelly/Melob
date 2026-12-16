package com.smalljelly.melob.ui.screen.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.smalljelly.melob.ui.component.adjustPadding
import com.smalljelly.melob.ui.component.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.smalljelly.melob.R
import com.smalljelly.melob.model.AppSettings
import com.smalljelly.melob.model.MIN_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT
import com.smalljelly.melob.model.MAX_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT
import com.smalljelly.melob.model.MAX_CUSTOM_BACKGROUND_DIM_PERCENT
import com.smalljelly.melob.model.normalizeCustomBackgroundBlurPercent
import com.smalljelly.melob.model.normalizeCustomBackgroundDimPercent
import com.smalljelly.melob.model.normalizeCustomBackgroundCardBlurPercent
import com.smalljelly.melob.model.normalizeCustomBackgroundCardOpacityPercent
import com.smalljelly.melob.ui.component.TopAppBar
import com.smalljelly.melob.ui.component.TopBarBackdrop
import com.smalljelly.melob.ui.component.PageScaffold
import com.smalljelly.melob.ui.screen.playback.TappableSliderPreference
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import com.smalljelly.melob.ui.component.PageCard as Card
import com.smalljelly.melob.ui.component.Icon
import com.smalljelly.melob.ui.component.IconButton
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import com.smalljelly.melob.ui.component.OverlayDialog
import com.smalljelly.melob.ui.component.OverlayDialogActions
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import com.smalljelly.melob.ui.component.navigationBackIcon
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import com.smalljelly.melob.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

@Composable
internal fun MainBackgroundScreen(
    settings: AppSettings,
    bottomContentPadding: Dp,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onBack: () -> Unit,
    onImageChange: suspend (Uri) -> Boolean,
    onDeleteImage: suspend () -> Boolean,
    onBackgroundEnabledChange: (Boolean) -> Unit,
    onBlurPercentChange: (Int) -> Unit,
    onDimPercentChange: (Int) -> Unit,
    onCardBlurPercentChange: (Int) -> Unit,
    onCardOpacityPercentChange: (Int) -> Unit,
) {
    val context = LocalContext.current
    val cardBlurEnabled = settings.blurEnabled && isRuntimeShaderSupported()
    val scope = rememberCoroutineScope()
    var importingImage by remember { mutableStateOf(false) }
    var deletingImage by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var blurPercent by remember(settings.customBackgroundId) { mutableIntStateOf(settings.customBackgroundBlurPercent) }
    var dimPercent by remember(settings.customBackgroundId) { mutableIntStateOf(settings.customBackgroundDimPercent) }
    var cardBlurPercent by remember(settings.customBackgroundId) { mutableIntStateOf(settings.customBackgroundCardBlurPercent) }
    var cardOpacityPercent by remember(settings.customBackgroundId) { mutableIntStateOf(normalizeCustomBackgroundCardOpacityPercent(settings.customBackgroundCardOpacityPercent)) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                importingImage = true
                try {
                    if (!onImageChange(uri)) {
                        Toast.makeText(context, R.string.settings_custom_background_failed, Toast.LENGTH_SHORT).show()
                    }
                } finally {
                    importingImage = false
                }
            }
        }
    }
    PageScaffold(
        topBar = {
            TopBarBackdrop {
                TopAppBar(
                    title = stringResource(R.string.settings_custom_background_title),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(navigationBackIcon(), contentDescription = stringResource(R.string.back))
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize()
                    .scrollEndHaptic()
                    .overScrollVertical(scrollBehavior = scrollBehavior)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                state = listState,
                contentPadding = padding.adjustPadding(
                    top = { it + 12.dp },
                    bottom = { maxOf(it, bottomContentPadding) + 16.dp },
                ),
                overscrollEffect = null,
            ) {
                item(key = "main_background") {
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        ArrowPreference(
                            title = stringResource(R.string.settings_background_choose_image),
                            enabled = !importingImage && !deletingImage,
                            onClick = {
                                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                        )
                        if (settings.customBackgroundId != null) {
                            SwitchPreference(
                                title = stringResource(R.string.settings_background_show_image),
                                checked = settings.customBackgroundEnabled,
                                enabled = !importingImage && !deletingImage,
                                onCheckedChange = onBackgroundEnabledChange,
                            )
                            BasicComponent(
                                title = stringResource(R.string.settings_background_delete),
                                titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.primary),
                                enabled = !importingImage && !deletingImage,
                                onClick = { showDeleteDialog = true },
                            )
                        }
                    }
                }
                if (settings.customBackgroundId != null) {
                    item(key = "wallpaper_adjustments") {
                        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 12.dp)) {
                            TappableSliderPreference(
                                title = stringResource(R.string.settings_custom_background_blur_title),
                                enabled = settings.customBackgroundEnabled,
                                value = blurPercent.toFloat(),
                                valueText = stringResource(R.string.settings_percent_value, blurPercent),
                                valueRange = 0f..100f,
                                steps = 99,
                                onValueChange = { value ->
                                    val percent = normalizeCustomBackgroundBlurPercent(value.roundToInt())
                                    if (percent != blurPercent) {
                                        blurPercent = percent
                                        onBlurPercentChange(percent)
                                    }
                                },
                            )
                            TappableSliderPreference(
                                title = stringResource(R.string.settings_background_dim),
                                enabled = settings.customBackgroundEnabled,
                                value = dimPercent.toFloat(),
                                valueText = stringResource(R.string.settings_percent_value, dimPercent),
                                valueRange = 0f..MAX_CUSTOM_BACKGROUND_DIM_PERCENT.toFloat(),
                                steps = MAX_CUSTOM_BACKGROUND_DIM_PERCENT - 1,
                                onValueChange = { value ->
                                    val percent = normalizeCustomBackgroundDimPercent(value.roundToInt())
                                    if (percent != dimPercent) {
                                        dimPercent = percent
                                        onDimPercentChange(percent)
                                    }
                                },
                            )
                        }
                    }
                    item(key = "card_blur") {
                        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 12.dp)) {
                            TappableSliderPreference(
                                title = stringResource(R.string.settings_background_card_blur),
                                enabled = settings.customBackgroundEnabled && cardBlurEnabled,
                                summary = if (cardBlurEnabled) null else stringResource(R.string.settings_background_card_blur_disabled_summary),
                                value = cardBlurPercent.toFloat(),
                                valueText = stringResource(R.string.settings_percent_value, cardBlurPercent),
                                valueRange = 0f..100f,
                                steps = 99,
                                onValueChange = { value ->
                                    val percent = normalizeCustomBackgroundCardBlurPercent(value.roundToInt())
                                    if (percent != cardBlurPercent) {
                                        cardBlurPercent = percent
                                        onCardBlurPercentChange(percent)
                                    }
                                },
                            )
                            TappableSliderPreference(
                                title = stringResource(R.string.settings_background_card_opacity),
                                enabled = settings.customBackgroundEnabled,
                                value = cardOpacityPercent.toFloat(),
                                valueText = stringResource(R.string.settings_percent_value, cardOpacityPercent),
                                valueRange = MIN_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT.toFloat()..MAX_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT.toFloat(),
                                steps = MAX_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT - MIN_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT - 1,
                                onValueChange = { value ->
                                    val percent = normalizeCustomBackgroundCardOpacityPercent(value.roundToInt())
                                    if (percent != cardOpacityPercent) {
                                        cardOpacityPercent = percent
                                        onCardOpacityPercentChange(percent)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        OverlayDialog(
            show = showDeleteDialog,
            title = stringResource(R.string.settings_background_delete_title),
            enableWindowDim = true,
            onDismissRequest = { if (!deletingImage) showDeleteDialog = false },
        ) {
            OverlayDialogActions(
                dismissText = stringResource(R.string.clear_queue_confirm_cancel),
                confirmText = stringResource(R.string.clear_queue_confirm_confirm),
                onDismiss = { showDeleteDialog = false },
                onConfirm = {
                    scope.launch {
                        deletingImage = true
                        try {
                            if (onDeleteImage()) {
                                showDeleteDialog = false
                            } else {
                                Toast.makeText(context, R.string.settings_background_delete_failed, Toast.LENGTH_SHORT).show()
                            }
                        } finally {
                            deletingImage = false
                        }
                    }
                },
                confirmRole = GlassDialogButtonRole.Destructive,
                dismissEnabled = !deletingImage,
                confirmEnabled = !deletingImage,
            )
        }
    }
}
