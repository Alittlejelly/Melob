package com.smalljelly.melob.ui.screen.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.smalljelly.melob.ui.component.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.smalljelly.melob.R
import com.smalljelly.melob.model.DefaultHomePage
import com.smalljelly.melob.ui.locale.AppLanguage
import com.smalljelly.melob.ui.locale.currentAppLanguage
import com.smalljelly.melob.ui.locale.setAppLanguage
import com.smalljelly.melob.ui.component.PageCard as Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import com.smalljelly.melob.ui.component.OverlayDropdownPreference
import com.smalljelly.melob.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun SettingsScreen(
    defaultHomePage: DefaultHomePage,
    onDefaultHomePageChange: (DefaultHomePage) -> Unit,
    onOpenThemeSettings: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
    onOpenPlaybackBehavior: () -> Unit,
    onOpenAudioOutput: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenListeningStatistics: () -> Unit,
    onOpenBiliAccount: () -> Unit = {},
    onOpenRearScreen: () -> Unit = {},
    scrollBehavior: ScrollBehavior,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .scrollEndHaptic()
            .overScrollVertical(scrollBehavior = scrollBehavior)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = contentPadding,
        overscrollEffect = null,
    ) {
        item(key = "personalization_title") {
            SmallTitle(text = stringResource(R.string.settings_section_personalization))
        }
        item(key = "personalization") {
            SettingsCard {
                LanguagePreference()
                DefaultHomePagePreference(
                    selectedPage = defaultHomePage,
                    onSelectedPageChange = onDefaultHomePageChange,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_theme_settings_title),
                    summary = stringResource(R.string.settings_theme_settings_summary),
                    onClick = onOpenThemeSettings,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_lyrics_entry_title),
                    onClick = onOpenLyricsSettings,
                )

            }
        }
        item(key = "bilibili_title") {
            SmallTitle(text = "哔哩哔哩音乐")
        }
        item(key = "bilibili") {
            SettingsCard {
                ArrowPreference(
                    title = "哔哩哔哩账号与收藏夹",
                    summary = "扫码/短信登录、浏览收藏夹并同步曲目",
                    onClick = onOpenBiliAccount,
                )
            }
        }
        item(key = "music_library_title") {
            SmallTitle(text = stringResource(R.string.settings_section_music_library))
        }
        item(key = "music_library") {
            SettingsCard {
                ArrowPreference(
                    title = stringResource(R.string.listening_statistics_title),
                    onClick = onOpenListeningStatistics,
                )
            }
        }
        item(key = "playback_title") {
            SmallTitle(text = stringResource(R.string.settings_section_playback))
        }
        item(key = "playback") {
            SettingsCard {
                ArrowPreference(
                    title = stringResource(R.string.settings_audio_output_title),
                    onClick = onOpenAudioOutput,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_playback_behavior_title),
                    onClick = onOpenPlaybackBehavior,
                )
                if (remember { com.smalljelly.melob.rear.RearScreenDeviceSupport.isSupported() }) {
                    ArrowPreference(
                        title = stringResource(R.string.settings_rear_screen_title),
                        summary = stringResource(R.string.settings_rear_screen_summary),
                        onClick = onOpenRearScreen,
                    )
                }
            }
        }
        item(key = "other_title") {
            SmallTitle(text = stringResource(R.string.settings_section_other))
        }
        item(key = "other") {
            SettingsCard {
                ArrowPreference(
                    title = stringResource(R.string.settings_about_title),
                    onClick = onOpenAbout,
                )
            }
        }
    }
}

@Composable
private fun DefaultHomePagePreference(
    selectedPage: DefaultHomePage,
    onSelectedPageChange: (DefaultHomePage) -> Unit,
) {
    val pages = listOf(
        DefaultHomePage.HOME to stringResource(R.string.navigation_home),
        DefaultHomePage.LIBRARY to stringResource(R.string.navigation_library),
    )
    OverlayDropdownPreference(
        items = pages.map { it.second },
        selectedIndex = pages.indexOfFirst { it.first == selectedPage }.coerceAtLeast(0),
        title = stringResource(R.string.settings_default_home_title),
        onSelectedIndexChange = { index ->
            pages.getOrNull(index)?.first?.let(onSelectedPageChange)
        },
    )
}

@Composable
private fun LanguagePreference() {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val languages = listOf(
        AppLanguage.FOLLOW_SYSTEM to stringResource(R.string.language_follow_system),
        AppLanguage.SIMPLIFIED_CHINESE to stringResource(R.string.language_simplified_chinese),
        AppLanguage.TRADITIONAL_CHINESE to stringResource(R.string.language_traditional_chinese),
        AppLanguage.ENGLISH to stringResource(R.string.language_english),
        AppLanguage.JAPANESE to stringResource(R.string.language_japanese),
        AppLanguage.VIETNAMESE to stringResource(R.string.language_vietnamese),
    )
    var selectedLanguage by remember {
        mutableStateOf(currentAppLanguage(context))
    }
    LaunchedEffect(context, configuration) {
        selectedLanguage = currentAppLanguage(context)
    }
    OverlayDropdownPreference(
        items = languages.map { it.second },
        selectedIndex = languages.indexOfFirst {
            it.first == selectedLanguage
        }.coerceAtLeast(0),
        title = stringResource(R.string.language_title),
        onSelectedIndexChange = { index ->
            languages.getOrNull(index)?.first?.let { language ->
                if (language != selectedLanguage) {
                    selectedLanguage = language
                    setAppLanguage(context, language)
                }
            }
        },
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        content = { content() },
    )
}
