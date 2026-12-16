package com.smalljelly.melob.ui.screen.account

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.smalljelly.melob.data.bili.BiliAccount
import com.smalljelly.melob.data.bili.BiliFolder
import com.smalljelly.melob.data.bili.BiliLoginCaptcha
import com.smalljelly.melob.data.bili.BiliQrCode
import com.smalljelly.melob.ui.component.overScrollVertical
import com.smalljelly.melob.ui.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowBottomSheet

private const val LOGIN_MODE_QR = 0
private const val LOGIN_MODE_PHONE = 1

/** 账号面板的两种形态：未登录时是登录页，已登录时是账号页。 */
internal enum class BiliAccountSheetMode { HIDDEN, LOGIN, ACCOUNT }

/**
 * 哔哩哔哩账号面板：用 Miuix 的 [WindowBottomSheet] 呈现（窗口级弹层，
 * 不占路由、下方页面保持可见），未登录与已登录共用同一个面板。
 */
@Composable
internal fun BiliAccountSheet(
    mode: BiliAccountSheetMode,
    account: BiliAccount?,
    folders: List<BiliFolder>,
    busy: Boolean,
    qrStatus: String,
    qr: BiliQrCode?,
    phoneText: String,
    smsCaptchaKey: String?,
    captcha: BiliLoginCaptcha?,
    message: String?,
    onGenerateQr: () -> Unit,
    onPrepareSms: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onSendSms: (String, String, String, String) -> Unit,
    onFinishSms: (String, String, String) -> Unit,
    onCancelSmsCaptcha: () -> Unit,
    onLogout: () -> Unit,
    onLoadFolders: () -> Unit,
    onOpenFolder: (BiliFolder) -> Unit,
    onSyncFolder: (BiliFolder) -> Unit,
    onRefreshAccount: () -> Unit,
    onDismiss: () -> Unit,
) {
    val show = mode != BiliAccountSheetMode.HIDDEN
    var loginMode by remember { mutableIntStateOf(LOGIN_MODE_QR) }
    var phone by remember(phoneText) { mutableStateOf(phoneText) }
    var smsCode by remember { mutableStateOf("") }
    val qrBitmap = remember(qr?.url) { qr?.let { runCatching { makeQrBitmap(it.url) }.getOrNull() } }
    val loginModeLabels = remember { listOf("扫码登录", "手机号登录") }

    // 未登录时进面板即生成二维码，避免停留在空白占位。
    LaunchedEffect(mode, loginMode, qr?.url) {
        if (mode == BiliAccountSheetMode.LOGIN && loginMode == LOGIN_MODE_QR && qr == null && !busy) {
            onGenerateQr()
        }
    }
    // 已登录后自动切到账号页，用户不用手动关闭重开。
    LaunchedEffect(mode, account) {
        if (mode == BiliAccountSheetMode.LOGIN && account != null) onRefreshAccount()
    }

    // 需要极验时自动弹出滑块，用户拖动完成即可，无需手填字段。
    val geetestGt = captcha?.gt
    val geetestChallenge = captcha?.challenge
    if (show && geetestGt != null && geetestChallenge != null) {
        BiliGeetestDialog(
            gt = geetestGt,
            challenge = geetestChallenge,
            onCancel = onCancelSmsCaptcha,
            onResult = { challenge, validate, seccode ->
                onSendSms(phone, challenge, validate, seccode)
            },
        )
    }

    WindowBottomSheet(
        show = show,
        title = if (account == null) "登录哔哩哔哩" else "哔哩哔哩账号",
        onDismissRequest = onDismiss,
        enableWindowDim = true,
        // 默认 insideMargin 两侧各 24dp，叠加内容自己的 padding 会显得太宽。
        // 归零后只由内容区控制留白。
        insideMargin = DpSize(0.dp, 0.dp),
    ) {
        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .overScrollVertical(isEnabled = { scrollState.maxValue > 0 })
                .verticalScroll(scrollState, overscrollEffect = null)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (account == null) {
                LoginBody(
                    loginMode = loginMode,
                    loginModeLabels = loginModeLabels,
                    onLoginModeChange = { loginMode = it },
                    qrBitmap = qrBitmap,
                    qrStatus = qrStatus,
                    qrAvailable = qr != null,
                    busy = busy,
                    onGenerateQr = onGenerateQr,
                    phone = phone,
                    onPhoneChange = { value ->
                        phone = value
                        onPhoneChange(value)
                    },
                    smsCode = smsCode,
                    onSmsCodeChange = { smsCode = it },
                    smsCaptchaKey = smsCaptchaKey,
                    onPrepareSms = { onPrepareSms(phone) },
                    onFinishSms = { onFinishSms(phone, smsCode, smsCaptchaKey.orEmpty()) },
                )
            } else {
                AccountBody(
                    account = account,
                    folders = folders,
                    busy = busy,
                    onRefreshAccount = onRefreshAccount,
                    onLogout = onLogout,
                    onLoadFolders = onLoadFolders,
                    onOpenFolder = onOpenFolder,
                    onSyncFolder = onSyncFolder,
                )
            }
            if (!message.isNullOrBlank()) {
                Text(
                    message,
                    modifier = Modifier.padding(horizontal = 4.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun LoginBody(
    loginMode: Int,
    loginModeLabels: List<String>,
    onLoginModeChange: (Int) -> Unit,
    qrBitmap: android.graphics.Bitmap?,
    qrStatus: String,
    qrAvailable: Boolean,
    busy: Boolean,
    onGenerateQr: () -> Unit,
    phone: String,
    onPhoneChange: (String) -> Unit,
    smsCode: String,
    onSmsCodeChange: (String) -> Unit,
    smsCaptchaKey: String?,
    onPrepareSms: () -> Unit,
    onFinishSms: () -> Unit,
) {
    GlassSegmentedTabRow(
        tabs = loginModeLabels,
        selectedIndex = loginMode,
        onSelect = onLoginModeChange,
        backdrop = null,
        surfaceAlpha = 0f,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    )
    if (loginMode == LOGIN_MODE_QR) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(232.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White)
                    .padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "哔哩哔哩扫码登录二维码",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (busy) InfiniteProgressIndicator()
                        Text(
                            if (busy) "正在生成二维码…" else "二维码暂不可用",
                            modifier = Modifier.padding(top = 8.dp),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            Text(
                qrStatus,
                modifier = Modifier.padding(top = 10.dp),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Button(
                onClick = onGenerateQr,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(if (!qrAvailable) "生成扫码二维码" else "刷新二维码")
            }
            Text(
                "请使用官方哔哩哔哩 App 扫码并确认。登录凭据只存储在本机应用私有空间。",
                modifier = Modifier.padding(top = 10.dp),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    } else {
        TextField(
            value = phone,
            onValueChange = { onPhoneChange(it.filter(Char::isDigit).take(11)) },
            label = "手机号",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
        )
        // 手机号 + 验证码两项即可；验证码框右侧内嵌“获取验证码”。
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = smsCode,
                onValueChange = { onSmsCodeChange(it.filter(Char::isDigit).take(8)) },
                label = "短信验证码",
                enabled = !smsCaptchaKey.isNullOrBlank(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = when {
                    !smsCaptchaKey.isNullOrBlank() -> "已发送"
                    busy -> "发送中…"
                    else -> "获取验证码"
                },
                onClick = onPrepareSms,
                enabled = phone.length >= 11 && smsCaptchaKey == null && !busy,
                // 留够「获取验证码」五个字的宽度，避免折行或被省略号截断；
                // 左侧验证码输入框是 weight(1f)，会自动让出这部分空间。
                modifier = Modifier.padding(start = 8.dp).width(140.dp),
            )
        }
        Button(
            onClick = onFinishSms,
            enabled = smsCode.isNotBlank() && !smsCaptchaKey.isNullOrBlank() && !busy,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        ) {
            Text("完成登录")
        }
        Text(
            "验证码通过 B 站官方接口发送，仅用于登录本设备。",
            modifier = Modifier.padding(top = 10.dp),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun AccountBody(
    account: BiliAccount,
    folders: List<BiliFolder>,
    busy: Boolean,
    onRefreshAccount: () -> Unit,
    onLogout: () -> Unit,
    onLoadFolders: () -> Unit,
    onOpenFolder: (BiliFolder) -> Unit,
    onSyncFolder: (BiliFolder) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("${account.name}，你好", style = MiuixTheme.textStyles.headline2)
            Text(
                "UID ${account.mid} · 登录状态已保存于此设备",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = onLoadFolders, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Text("加载我的收藏夹")
                }
                Button(onClick = onLogout, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Text("退出登录")
                }
            }
            Button(
                onClick = onRefreshAccount,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Text("刷新账号信息")
            }
        }
    }
    if (folders.isNotEmpty()) {
        Text(
            "我的收藏夹",
            modifier = Modifier.padding(top = 6.dp, start = 4.dp),
            style = MiuixTheme.textStyles.headline2,
        )
        folders.forEach { folder ->
            Card(onClick = { onOpenFolder(folder) }, modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            folder.title,
                            style = MiuixTheme.textStyles.body1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${folder.mediaCount} 个内容${if (folder.isPrivate) " · 私密" else ""}",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Button(onClick = { onSyncFolder(folder) }, enabled = !busy) { Text("同步") }
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

private fun makeQrBitmap(value: String): android.graphics.Bitmap {
    val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 512, 512)
    return android.graphics.Bitmap.createBitmap(512, 512, android.graphics.Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until 512) for (x in 0 until 512) {
            setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
}
