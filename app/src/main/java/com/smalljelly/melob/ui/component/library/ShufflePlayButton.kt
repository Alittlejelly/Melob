package com.smalljelly.melob.ui.component.library

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.smalljelly.melob.R
import com.smalljelly.melob.ui.component.Icon
import com.smalljelly.melob.ui.component.IconButton
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ShufflePlayButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        Icon(
            painter = painterResource(R.drawable.ic_player_shuffle),
            contentDescription = stringResource(R.string.shuffle_play),
            modifier = Modifier.size(24.dp),
            tint = if (enabled) LocalContentColor.current
            else MiuixTheme.colorScheme.disabledOnSurface,
        )
    }
}
