package com.smalljelly.melob.ui.screen.account

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.TextButton

/**
 * 极验滑块验证弹窗：WebView 加载 gt.js，完成后通过 JS 桥回传 validate/seccode。
 * 用户只需要拖动滑块，不再手动填写极验字段。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun BiliGeetestDialog(
    gt: String,
    challenge: String,
    onCancel: () -> Unit,
    onResult: (challenge: String, validate: String, seccode: String) -> Unit,
) {
    var pendingResult by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    LaunchedEffect(pendingResult) {
        pendingResult?.let { (c, v, s) -> onResult(c, v, s) }
    }
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.4f))
                .clickable(onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        // 极验校验来源域名，必须以 bilibili.com 为基准源，否则滑块加载不出来。
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) " +
                                "Chrome/131.0.0.0 Mobile Safari/537.36"
                        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        isVerticalScrollBarEnabled = false
                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onCaptcha(json: String) {
                                    runCatching {
                                        val obj = JSONObject(json)
                                        pendingResult = Triple(
                                            obj.optString("challenge"),
                                            obj.optString("validate"),
                                            obj.optString("seccode"),
                                        )
                                    }
                                }
                            },
                            "BiliBridge",
                        )
                        loadDataWithBaseURL(
                            "https://www.bilibili.com/",
                            buildGeetestHtml(gt, challenge),
                            "text/html",
                            "utf-8",
                            null,
                        )
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            // 全屏 WebView 会吞掉空白处点击，给一个明确的取消入口（放底部避开状态栏手势区）。
            TextButton(
                text = "取消验证",
                onClick = onCancel,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp)
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                    .padding(horizontal = 28.dp, vertical = 6.dp),
            )
        }
    }
}

private fun buildGeetestHtml(gt: String, challenge: String): String {
    val gtJson = JSONObject.quote(gt)
    val challengeJson = JSONObject.quote(challenge)
    return """<!DOCTYPE html>
<html>
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no">
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body { display:flex; flex-direction:column; align-items:center; justify-content:center;
      min-height:100vh; background:transparent; font-family:-apple-system,sans-serif; }
    #captcha { width: 100%; max-width: 320px; }
    .err { color:#d32f2f; text-align:center; margin-top:10px; font-size:14px; }
  </style>
</head>
<body>
  <div id="captcha"></div>
  <div class="err" id="err-msg"></div>
  <script src="https://static.geetest.com/static/js/gt.0.4.9.js"></script>
  <script>
    function start() {
      initGeetest({
        gt: $gtJson,
        challenge: $challengeJson,
        offline: false,
        new_captcha: true,
        product: 'bind',
        width: '100%',
        https: true
      }, function(captchaObj) {
        captchaObj.appendTo('#captcha');
        captchaObj.onReady(function() { captchaObj.verify(); });
        captchaObj.onSuccess(function() {
          var r = captchaObj.getValidate();
          window.BiliBridge.onCaptcha(JSON.stringify({
            challenge: r.geetest_challenge,
            validate: r.geetest_validate,
            seccode: r.geetest_seccode
          }));
        });
        captchaObj.onError(function() {
          document.getElementById('err-msg').textContent = '验证出错，请取消后重试';
        });
      });
    }
    function waitForBridge() {
      if (window.BiliBridge) { start(); } else { setTimeout(waitForBridge, 100); }
    }
    waitForBridge();
  </script>
</body>
</html>"""
}
