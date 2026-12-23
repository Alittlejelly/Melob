package com.smalljelly.melob.rear

import android.os.Build

/**
 * 背屏（妙享背屏）机型判断 —— 仅小米 17 Pro / 17 Pro Max / 18 Pro / 18 Pro Max
 * 这四款机型在设置里显示「背屏播放」入口（移植自 MGAide 的 RearScreenDeviceSupport）。
 *
 * 判断顺序：先看 `ro.product.marketname` 是否命中四款营销名（最准），
 * 再看 `Build.MODEL` 是否命中型号码，最后看 `Build.DEVICE` 是否命中代号。
 */
object RearScreenDeviceSupport {

    private val marketNamePrefixes = listOf(
        "Xiaomi 17 Pro",
        "Xiaomi 17 Pro Max",
        "Xiaomi 18 Pro",
        "Xiaomi 18 Pro Max",
    )

    private val modelCodePrefixes = listOf(
        "25098PN5",   // 17 Pro
        "2509FPN0",   // 17 Pro Max
        "M610BB",     // 18 Pro 国行
        "2609BPN6",   // 18 Pro 全球/印度
        "M962FA",     // 18 Pro 全球
        "M154FF",     // 18 Pro Max 国行
        "2611FPNF",   // 18 Pro Max 全球
        "M311AD",     // 18 Pro Max 全球
    )

    private val deviceCodenames = setOf(
        "pudding",    // 17 Pro
        "popsicle",   // 17 Pro Max
        "hongkong",   // 18 Pro
        "madrid",     // 18 Pro Max
    )

    fun isSupported(): Boolean {
        val marketName = readSystemProperty("ro.product.marketname")
        if (!marketName.isNullOrBlank() && marketNamePrefixes.any { marketName.startsWith(it) }) {
            return true
        }
        val model = Build.MODEL?.trim().orEmpty()
        if (model.isNotEmpty() && modelCodePrefixes.any { model.startsWith(it) }) {
            return true
        }
        val device = Build.DEVICE?.trim()?.lowercase().orEmpty()
        if (device.isNotEmpty() && device in deviceCodenames) {
            return true
        }
        return false
    }

    private fun readSystemProperty(key: String): String? {
        return try {
            val cls = Class.forName("android.os.SystemProperties")
            val get = cls.getMethod("get", String::class.java)
            (get.invoke(null, key) as? String)?.takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }
}
