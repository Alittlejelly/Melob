package com.smalljelly.melob.data.bili

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

private val Context.biliPreferences by preferencesDataStore("bili_session")
private val COOKIE_NAMES = setOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5", "sid", "b_nut", "buvid3", "buvid4")
/** 风控相关的设备指纹 Cookie：没有它们时 ranking/newlist 很容易被 -352 拦。 */
private val FINGERPRINT_COOKIE_NAMES = setOf("buvid3", "buvid4", "b_nut")

class BiliCookieStore(private val context: Context) {
    private val cookieKey = stringPreferencesKey("cookies")
    private val wbiImgKey = stringPreferencesKey("wbi_img")
    private val wbiSubKey = stringPreferencesKey("wbi_sub")
    private val cookieExpiryKey = stringPreferencesKey("cookies_expiry")
    private val userMidKey = stringPreferencesKey("user_mid")
    private val userNameKey = stringPreferencesKey("user_name")
    private val userAvatarKey = stringPreferencesKey("user_avatar")
    @Volatile private var cookieCache: String? = null
    @Volatile private var wbiCache: Pair<String, String>? = null

    suspend fun cookies(): String {
        val cached = cookieCache
        if (cached != null) return cached
        val persisted = context.biliPreferences.data.first()[cookieKey].orEmpty()
        cookieCache = persisted
        return persisted
    }
    suspend fun saveCookies(cookies: Map<String, String>) {
        val clean = cookies.filterKeys { it in COOKIE_NAMES }.entries.joinToString("; ") { "${it.key}=${it.value}" }
        context.biliPreferences.edit { it[cookieKey] = clean }
        cookieCache = clean
    }
    /**
     * 合并写入设备指纹 Cookie（buvid3/buvid4/b_nut），保留已有的登录态 Cookie。
     *
     * 这些指纹 Cookie 与登录无关，但缺了它们 B 站会把请求当爬虫（-352）。
     */
    suspend fun mergeFingerprintCookies(fingerprint: Map<String, String>) {
        val additions = fingerprint.filterKeys { it in FINGERPRINT_COOKIE_NAMES }.filterValues { it.isNotBlank() }
        if (additions.isEmpty()) return
        val current = cookieHeaderToMapInternal(cookies())
        val merged = current + additions
        val clean = merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
        context.biliPreferences.edit { it[cookieKey] = clean }
        cookieCache = clean
    }
    /** 当前是否已经有设备指纹 Cookie（有就不必再请求 spi 接口）。 */
    suspend fun hasFingerprintCookie(): Boolean = cookieHeaderToMapInternal(cookies()).keys.any { it in FINGERPRINT_COOKIE_NAMES }
    suspend fun logout() { context.biliPreferences.edit { it.remove(cookieKey); it.remove(cookieExpiryKey); it.remove(userMidKey); it.remove(userNameKey); it.remove(userAvatarKey) }; cookieCache = "" }
    suspend fun saveLogin(cookies: Map<String, String>, account: BiliAccount) {
        val clean = cookies.filterKeys { it in COOKIE_NAMES }.entries.joinToString("; ") { "${it.key}=${it.value}" }
        context.biliPreferences.edit {
            it[cookieKey] = clean
            it[cookieExpiryKey] = cookies["SESSDATA_EXPIRES"] ?: ""
            it[userMidKey] = account.mid.toString()
            it[userNameKey] = account.name
            it[userAvatarKey] = account.avatar
        }
        cookieCache = clean
    }
    suspend fun cachedAccount(): BiliAccount? = context.biliPreferences.data.first().let { prefs ->
        val mid = prefs[userMidKey]?.toLongOrNull() ?: return@let null
        if (mid <= 0L || prefs[cookieKey].isNullOrBlank()) null else BiliAccount(mid, prefs[userNameKey].orEmpty(), prefs[userAvatarKey].orEmpty())
    }
    suspend fun saveWbi(img: String, sub: String) {
        if (img.isBlank() || sub.isBlank()) return
        context.biliPreferences.edit { it[wbiImgKey] = img; it[wbiSubKey] = sub }
        wbiCache = img to sub
    }
    suspend fun wbi(): Pair<String, String> = wbiCache ?: context.biliPreferences.data.first().let { (it[wbiImgKey].orEmpty() to it[wbiSubKey].orEmpty()).also { keys -> wbiCache = keys } }
}

/** 把 "k=v; k2=v2" 形式的 Cookie 头解析回 Map（只保留已知名字）。 */
private fun cookieHeaderToMapInternal(header: String): Map<String, String> = header.split(';')
    .mapNotNull { item ->
        val key = item.substringBefore('=').trim()
        val value = item.substringAfter('=', "").trim()
        if (key in COOKIE_NAMES && value.isNotEmpty()) key to value else null
    }.toMap()

data class BiliAccount(val mid: Long, val name: String, val avatar: String)
data class BiliFolder(val id: Long, val title: String, val mediaCount: Int, val isPrivate: Boolean)
data class BiliFolderContents(val title: String, val tracks: List<BiliTrack>, val hasMore: Boolean)
data class BiliQrCode(val url: String, val key: String)
enum class BiliQrStatus { WAITING, SCANNED, EXPIRED, CONFIRMED }

sealed interface BiliQrResult {
    data object Waiting : BiliQrResult
    data object Scanned : BiliQrResult
    data object Expired : BiliQrResult
    data class Confirmed(val account: BiliAccount) : BiliQrResult
}

private const val PAGE_SIZE = 30

class BiliRepository(context: Context) {
    val cookieStore = BiliCookieStore(context.applicationContext)
    /** aid -> 展开后的分 P 列表（单 P / 无分 P 缓存为空列表），避免同一视频反复请求详情。 */
    private val videoPartsCache = java.util.concurrent.ConcurrentHashMap<Long, List<BiliTrack>>()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .addInterceptor(Interceptor { chain ->
            val request = chain.request()
            val host = request.url.host
            if (!host.endsWith("bilibili.com") && !host.endsWith("bilivideo.com") && !host.endsWith("hdslb.com") && !host.endsWith("biliapi.net") && !host.endsWith("biliapi.com")) {
                return@Interceptor chain.proceed(request)
            }
            val builder = request.newBuilder()
                .header("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 14_0_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148 BiliApp/6.66.0")
                .header("Origin", "https://www.bilibili.com")
            // 允许调用方指定更精确的 Referer（例如观看历史上报要带视频地址），没指定才用通用值。
            if (request.header("Referer") == null) builder.header("Referer", "https://www.bilibili.com/")
            if (host.endsWith("bilibili.com") || host.endsWith("bilivideo.com")) {
                val cookies = kotlinx.coroutines.runBlocking { cookieStore.cookies() }
                if (cookies.isNotBlank()) builder.header("Cookie", cookies)
            }
            val url = request.url
            if (url.encodedPath.contains("/wbi/")) {
                val (img, sub) = kotlinx.coroutines.runBlocking { cookieStore.wbi() }
                if (img.isNotBlank() && sub.isNotBlank()) {
                    val params = url.queryParameterNames.flatMap { key ->
                        url.queryParameterValues(key).mapNotNull { value -> value?.let { key to it } }
                    }
                    builder.url(url.newBuilder().encodedQuery(BiliWbi.signedQuery(params, img, sub)).build())
                }
            }
            chain.proceed(builder.build())
        })
        .build()
    private val api = Retrofit.Builder().baseUrl("https://api.bilibili.com/").client(client)
        .addConverterFactory(GsonConverterFactory.create()).build().create(BiliApi::class.java)

    private companion object {
        const val SEASON_PAGE_SIZE = 30
    }

    suspend fun account(): BiliAccount? {
        val cached = cookieStore.cachedAccount() ?: return null
        val nav = api.nav()
        if (nav.data?.wbiImg != null) cookieStore.saveWbi(BiliWbi.key(nav.data.wbiImg.imgUrl), BiliWbi.key(nav.data.wbiImg.subUrl))
        return if (nav.code == 0 && nav.data?.isLogin == true && nav.data.mid > 0L) {
            BiliAccount(nav.data.mid, nav.data.uname.orEmpty(), nav.data.face.orEmpty()).also { profile ->
                cookieStore.saveLogin(cookieHeaderToMap(cookieStore.cookies()), profile)
            }
        } else {
            if (nav.code == -101) cookieStore.logout()
            null
        }
    }

    suspend fun qrGenerate(): BiliQrCode = withContext(Dispatchers.IO) {
        val response = api.qrGenerate()
        check(response.code == 0) { response.message ?: "二维码生成失败 (${response.code})" }
        val data = response.data ?: error("B站未返回二维码")
        BiliQrCode(data.url?.takeIf(String::isNotBlank) ?: error("二维码链接为空"), data.qrcodeKey?.takeIf(String::isNotBlank) ?: error("二维码key为空"))
    }

    suspend fun qrPoll(key: String): BiliQrResult = withContext(Dispatchers.IO) {
        val response = api.qrPoll(key)
        val body = response.body() ?: error("二维码登录状态读取失败")
        val data = body.data ?: error(body.message ?: "二维码状态无数据")
        when (data.code) {
            86101 -> BiliQrResult.Waiting
            86090 -> BiliQrResult.Scanned
            86038 -> BiliQrResult.Expired
            0 -> {
                val rawCookies = response.headers().values("Set-Cookie").mapNotNull { line ->
                    val cookie = okhttp3.Cookie.parse("https://passport.bilibili.com/".toHttpUrl(), line) ?: return@mapNotNull null
                    if (cookie.name in COOKIE_NAMES) cookie.name to cookie.value else null
                }.toMap()
                val cookies = rawCookies + parseRawCookieQuery(data.url)
                check(cookies["SESSDATA"].orEmpty().isNotBlank()) { "登录成功但没有收到 SESSDATA Cookie" }
                cookieStore.saveLogin(cookies, BiliAccount(cookies["DedeUserID"]?.toLongOrNull() ?: 0L, "正在获取账号…", ""))
                val nav = api.nav()
                check(nav.code == 0 && nav.data?.isLogin == true && nav.data.mid > 0L) { "登录状态确认失败" }
                val profile = BiliAccount(nav.data.mid, nav.data.uname.orEmpty(), nav.data.face.orEmpty())
                cookieStore.saveLogin(cookies, profile)
                BiliQrResult.Confirmed(profile)
            }
            else -> error(data.message ?: body.message ?: "二维码登录失败 (${data.code})")
        }
    }

    suspend fun loginCaptcha(): BiliLoginCaptcha = withContext(Dispatchers.IO) {
        val response = api.loginCaptcha(timestamp = System.currentTimeMillis())
        check(response.code == 0) { response.message ?: "验证码初始化失败" }
        val data = response.data ?: error("验证码初始化无数据")
        com.smalljelly.melob.data.bili.BiliLoginCaptcha(data.token?.takeIf(String::isNotBlank) ?: error("缺少登录 token"), data.geetest?.gt, data.geetest?.challenge)
    }

    suspend fun sendSms(phone: String, token: String, challenge: String, validate: String, seccode: String): String = withContext(Dispatchers.IO) {
        val response = api.smsSend(phone = phone, token = token, challenge = challenge, validate = validate, seccode = seccode)
        check(response.code == 0) { response.message ?: "短信发送失败 (${response.code})" }
        response.data?.captchaKey?.takeIf(String::isNotBlank) ?: error("短信发送响应缺少验证码key")
    }

    suspend fun loginSms(phone: String, code: String, captchaKey: String): BiliAccount = withContext(Dispatchers.IO) {
        val response = api.smsLogin(phone = phone, smsCode = code, captchaKey = captchaKey)
        val body = response.body() ?: error("短信登录失败（HTTP ${response.code()}）")
        check(body.code == 0) { body.message ?: "短信登录失败 (${body.code})" }
        val cookies = response.headers().values("Set-Cookie").mapNotNull { line ->
            val cookie = okhttp3.Cookie.parse("https://passport.bilibili.com/".toHttpUrl(), line) ?: return@mapNotNull null
            if (cookie.name in COOKIE_NAMES) cookie.name to cookie.value else null
        }.toMap()
        check(cookies["SESSDATA"].orEmpty().isNotBlank()) { "登录成功但没有收到 SESSDATA Cookie" }
        cookieStore.saveLogin(cookies, BiliAccount(0L, "正在获取账号…", ""))
        val nav = api.nav()
        check(nav.code == 0 && nav.data?.isLogin == true && nav.data.mid > 0L) { "登录状态确认失败" }
        val profile = BiliAccount(nav.data.mid, nav.data.uname.orEmpty(), nav.data.face.orEmpty())
        cookieStore.saveLogin(cookies, profile)
        profile
    }

    suspend fun logout() = cookieStore.logout()

    /** 观看历史上报用：登录态里的 csrf（bili_jct），未登录返回空串。 */
    suspend fun historyCsrfToken(): String = cookieHeaderToMap(cookieStore.cookies())["bili_jct"].orEmpty()

    /** 观看历史上报用：只写不读，返回接口 code（0 成功 / -101 未登录 / -111 csrf 失效）。 */
    suspend fun reportHistoryProgress(
        aid: Long,
        cid: Long,
        progressSeconds: Long,
        csrf: String,
        referer: String,
    ): Int = api.reportHistory(
        aid = aid,
        cid = cid,
        progress = progressSeconds,
        csrf = csrf,
        referer = referer,
    ).code

    private fun cookieHeaderToMap(header: String): Map<String, String> = header.split(';')
        .mapNotNull { item ->
            val key = item.substringBefore('=').trim()
            val value = item.substringAfter('=', "").trim()
            if (key in COOKIE_NAMES && value.isNotEmpty()) key to value else null
        }.toMap()

    private fun parseRawCookieQuery(rawUrl: String?): Map<String, String> {
        val query = rawUrl?.substringAfter('?', "").orEmpty()
        return query.split('&').mapNotNull { pair ->
            val separator = pair.indexOf('=')
            if (separator <= 0) null else pair.substring(0, separator) to pair.substring(separator + 1)
        }.filter { it.first in COOKIE_NAMES }.toMap()
    }

    suspend fun favFolders(): List<BiliFolder> = withContext(Dispatchers.IO) {
        val account = account() ?: error("请先登录哔哩哔哩")
        val response = api.favFolders(account.mid)
        check(response.code == 0) { response.message ?: "收藏夹加载失败 (${response.code})" }
        response.data?.list.orEmpty().mapNotNull { row ->
            val folderId = row.id.takeIf { it > 0L } ?: row.fid.takeIf { it > 0L } ?: return@mapNotNull null
            BiliFolder(folderId, row.title.orEmpty(), row.mediaCount, row.attr and 1 != 0)
        }
    }

    suspend fun favFolderPage(folderId: Long, page: Int): BiliFolderContents = withContext(Dispatchers.IO) {
        // ps 上限是 20，传 50 会被服务端判成非法参数（code != 0），表现为「收藏内容加载失败」。
        val response = api.favResources(folderId = folderId, page = page, pageSize = 20)
        check(response.code == 0) { response.message ?: "收藏夹内容加载失败 (${response.code})" }
        val data = response.data
        BiliFolderContents(data?.info?.title.orEmpty(), data?.medias.orEmpty().filter { it.attr and 1 == 0 && it.bvid?.isNotBlank() == true }.map { item ->
            BiliTrack(item.id, item.bvid.orEmpty(), item.cid, item.title.orEmpty().decodeBiliText(), item.upper?.name.orEmpty(), item.cover?.let { secureBiliUrl(it) }.orEmpty(), item.duration * 1000L, uploaderMid = item.upper?.mid ?: 0L, publishedAtEpochSeconds = item.pubtime)
        }, data?.hasMore == true)
    }

    /** 收藏的合集 / 收藏夹列表。 */
    suspend fun favCollectedFolders(): List<BiliFolder> = withContext(Dispatchers.IO) {
        val account = account() ?: error("请先登录哔哩哔哩")
        val response = api.favCollected(account.mid)
        check(response.code == 0) { response.message ?: "收藏合集加载失败 (${response.code})" }
        response.data?.list.orEmpty().mapNotNull { row ->
            val folderId = row.id.takeIf { it > 0L } ?: row.fid.takeIf { it > 0L } ?: return@mapNotNull null
            BiliFolder(folderId, row.title.orEmpty(), row.mediaCount, false)
        }
    }

    /**
     * 打开收藏条目：普通收藏夹走 resource/list；合集（season）不支持 media_id，
     * 需要回退到 season/list。以"有内容"为唯一采纳标准。
     */
    suspend fun favEntryPage(folderId: Long, page: Int): BiliFolderContents = withContext(Dispatchers.IO) {
        // 先按普通收藏夹试；有内容就用。
        val mediaResult = runCatching { favFolderPage(folderId, page) }
        val media = mediaResult.getOrNull()
        if (media != null && media.tracks.isNotEmpty()) return@withContext media
        // 空结果可能是「合集」：合集用 media_id 查 resource/list 会成功但返回空表，
        // 必须再用 season/list 试一次，否则合集页会一片空白。
        val season = runCatching { favSeasonPage(folderId, page) }.getOrNull()
        if (season != null && season.tracks.isNotEmpty()) return@withContext season
        // 两边都空：真·空收藏夹/空合集，返回任一成功结果；都失败才报错。
        if (media != null) return@withContext media
        season ?: error(mediaResult.exceptionOrNull()?.message ?: "收藏内容加载失败")
    }

    private suspend fun favSeasonPage(folderId: Long, page: Int): BiliFolderContents = withContext(Dispatchers.IO) {
        val response = api.favSeasonList(seasonId = folderId, page = page, pageSize = 20)
        check(response.code == 0) { response.message ?: "收藏内容加载失败 (${response.code})" }
        val data = response.data
        BiliFolderContents(data?.info?.title.orEmpty(), data?.medias.orEmpty().filter { it.attr and 1 == 0 && it.bvid?.isNotBlank() == true }.map { item ->
            BiliTrack(item.id, item.bvid.orEmpty(), item.cid, item.title.orEmpty().decodeBiliText(), item.upper?.name.orEmpty(), item.cover?.let { secureBiliUrl(it) }.orEmpty(), item.duration * 1000L, uploaderMid = item.upper?.mid ?: 0L, publishedAtEpochSeconds = item.pubtime)
        }, data?.hasMore == true)
    }

    suspend fun syncFavFolder(folderId: Long): Pair<String, List<BiliTrack>> = withContext(Dispatchers.IO) {
        val tracks = mutableListOf<BiliTrack>()
        var page = 1
        var title = ""
        while (page <= 100) {
            val result = favFolderPage(folderId, page)
            if (title.isBlank()) title = result.title
            tracks += result.tracks
            if (!result.hasMore || result.tracks.isEmpty()) break
            page++
        }
        title to tracks.distinctBy(BiliTrack::mediaId)
    }

    suspend fun search(keyword: String, page: Int = 1): List<BiliTrack> = withContext(Dispatchers.IO) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        // 先用 wbi 的 all/v2；结果为空就退到旧版 search/type。
        // 两个接口返回结构完全不同，任一失效都不该让搜索整体没结果。
        val primary = runCatching {
            ensureWbi()
            val response = api.search(trimmed, page)
            if (response.code != 0) return@runCatching emptyList()
            val blocks = response.data?.result.orEmpty()
            val videoBlock = blocks.firstOrNull { it.resultType == "video" }
            val archives = videoBlock?.data
                ?: blocks.flatMap { it.data.orEmpty() }
            archives.mapNotNull(BiliArchive::asTrack)
        }.getOrDefault(emptyList())
        if (primary.isNotEmpty()) return@withContext primary

        val fallback = runCatching {
            val response = api.searchType(keyword = trimmed, page = page)
            if (response.code != 0) return@runCatching emptyList()
            response.data?.result.orEmpty()
                .filter { it.bvid?.isNotBlank() == true }
                .map { item ->
                    BiliTrack(
                        aid = item.aid,
                        bvid = item.bvid.orEmpty(),
                        // 旧版搜索不返回 cid，播放时由 view 接口补齐。
                        cid = 0L,
                        title = item.title.orEmpty().decodeBiliText(),
                        uploader = item.author.orEmpty(),
                        cover = item.pic?.let { secureBiliUrl(it) }.orEmpty(),
                        durationMs = parseBiliDurationText(item.duration),
                        playCount = item.play,
                        uploaderMid = item.mid,
                        publishedAtEpochSeconds = item.pubdate,
                    )
                }
        }.getOrDefault(emptyList())

        val tracks = fallback.distinctBy { it.mediaId }
        // 搜不到内容不是错误：交给上层显示"没有找到相关视频"。
        tracks
    }

/** 旧版搜索的时长是 "3:41" / "1:02:03" 这种文本，转成毫秒。 */
private fun parseBiliDurationText(text: String?): Long {
    val parts = text?.trim()?.split(':') ?: return 0L
    if (parts.isEmpty() || parts.size > 3) return 0L
    var seconds = 0L
    for (part in parts) {
        val value = part.toLongOrNull() ?: return 0L
        seconds = seconds * 60 + value
    }
    return seconds * 1000L
}

    /**
     * 首页音乐区投稿流（排行 + 最新）。
     *
     * ranking/v2 与 newlist 现在都会走 B 站风控（未签名时返回 -352），
     * 所以这里先 ensureWbi() 再请求；两者都失败时抛出带 code 的异常，
     * 由上层把「请求失败」和「真的没内容」区分开。
     */
    suspend fun musicZone(): List<BiliTrack> = withContext(Dispatchers.IO) {
        // 指纹/wbi 只是提升成功率，失败不应阻断首页加载（无网络时这里也会失败）。
        runCatching { ensureFingerprint() }
        runCatching { ensureWbi() }
        val rankingResult = runCatching { api.ranking() }
        val latestResult = runCatching { api.newList() }
        val ranking = rankingResult.getOrNull()?.takeIf { it.code == 0 }?.data?.archives.orEmpty()
        val latest = latestResult.getOrNull()?.takeIf { it.code == 0 }?.data?.archives.orEmpty()
        val tracks = (ranking + latest).distinctBy { it.aid }.mapNotNull(BiliArchive::asTrack)
        if (tracks.isEmpty()) {
            val rankingCode = rankingResult.getOrNull()?.code
            val latestCode = latestResult.getOrNull()?.code
            val rankingFailure = rankingResult.exceptionOrNull()
            val latestFailure = latestResult.exceptionOrNull()
            // 两个接口都没拿到任何东西时，把真实原因抛给上层，避免界面只显示「下拉刷新试试」。
            if (rankingFailure != null && latestFailure != null) {
                throw IllegalStateException(describeNetworkFailure(rankingFailure), rankingFailure)
            }
            if (rankingCode != null && rankingCode != 0 && latestCode != null && latestCode != 0) {
                throw IllegalStateException(
                    when {
                        rankingCode == -352 || latestCode == -352 -> "B站接口被风控拦截 (-352)，请稍后重试或登录后重试"
                        else -> "B站首页加载失败 (排行 $rankingCode / 最新 $latestCode)"
                    },
                )
            }
        }
        tracks
    }

    /** 把网络异常翻译成用户能看懂的提示，避免首页直接显示 `Unable to resolve host` 这类原始信息。 */
    private fun describeNetworkFailure(failure: Throwable): String {
        val chain = generateSequence(failure) { it.cause }.toList()
        return when {
            chain.any { it is java.net.UnknownHostException } -> "网络不可用，请检查网络连接后重试"
            chain.any { it is java.net.ConnectException } -> "无法连接服务器，请检查网络后重试"
            chain.any { it is java.net.SocketTimeoutException } -> "网络超时，请稍后重试"
            chain.any { it is java.io.InterruptedIOException } -> "网络超时，请稍后重试"
            chain.any { it is javax.net.ssl.SSLException } -> "安全连接失败，请稍后重试"
            chain.any { it is java.io.IOException } -> "网络异常，请检查网络后重试"
            else -> failure.message ?: "B站首页加载失败"
        }
    }

    suspend fun resolveVideo(bvid: String): BiliTrack = withContext(Dispatchers.IO) {
        val response = api.view(bvid)
        check(response.code == 0 && response.data != null) { response.message ?: "B站视频信息读取失败 (${response.code})" }
        response.data.asTrack()
    }

    suspend fun resolveVideoByAid(aid: Long): BiliTrack = withContext(Dispatchers.IO) {
        val response = api.viewByAid(aid)
        check(response.code == 0 && response.data != null) { response.message ?: "B站视频信息读取失败 (${response.code})" }
        response.data.asTrack()
    }

    /**
     * 返回多 P 视频的全部分 P（每个分 P 都是一条独立可播放的 [BiliTrack]，标题带 P 序号）；
     * 单 P 视频、无分 P 或接口异常时返回空列表。结果按 aid 缓存。
     */
    suspend fun videoParts(aid: Long, bvid: String): List<BiliTrack> = withContext(Dispatchers.IO) {
        if (aid <= 0L && bvid.isBlank()) return@withContext emptyList()
        if (aid > 0L) videoPartsCache[aid]?.let { return@withContext it }
        val response = if (bvid.isNotBlank()) api.view(bvid) else api.viewByAid(aid)
        check(response.code == 0 && response.data != null) { response.message ?: "B站视频信息读取失败 (${response.code})" }
        val data = response.data!!
        val pages = data.pages.orEmpty().filter { it.cid > 0L }.sortedBy { it.page }
        val parts = if (pages.size <= 1) {
            emptyList()
        } else {
            val base = data.asTrack()
            pages.mapIndexed { index, page ->
                val pageNo = page.page.takeIf { it > 0 } ?: (index + 1)
                val partName = page.part?.trim().orEmpty()
                val label = when {
                    partName.isEmpty() || partName == pageNo.toString() -> "P$pageNo"
                    else -> "P$pageNo · $partName"
                }
                base.copy(
                    cid = page.cid,
                    title = label,
                    videoTitle = base.title,
                    durationMs = if (page.duration > 0) page.duration * 1000L else base.durationMs,
                )
            }
        }
        if (aid > 0L) videoPartsCache[aid] = parts
        parts
    }

    suspend fun resolveAudio(aid: Long, bvid: String, cid: Long): BiliAudioStream = withContext(Dispatchers.IO) {
        ensureWbi()
        val response = api.playUrl(bvid = bvid, cid = cid)
        check(response.code == 0) { "B站音频地址获取失败 (${response.code}): ${response.message.orEmpty()}" }
        val dash = response.data?.dash
        if (dash == null) {
            val progressive = response.data?.durl?.firstOrNull { !it.url.isNullOrBlank() }?.url
                ?: error("该视频没有可播放的音频流")
            return@withContext BiliAudioStream(progressive, "video/mp4", BILI_AUDIO_ID_STANDARD)
        }
        val streams = (dash.audio.orEmpty() + listOfNotNull(dash.flac)).filter { !it.url.isNullOrBlank() }
        val best = streams.filterNot { it.id == 30250 || it.id == 30251 }.maxByOrNull { it.id }
            ?: streams.maxByOrNull { it.id } ?: error("B站未返回可播放音频")
        BiliAudioStream(best.url!!, best.mimeType?.takeIf { it.startsWith("audio/") } ?: "audio/mp4", when { best.id == BILI_AUDIO_ID_HIRES -> BILI_AUDIO_ID_HIRES; best.id >= BILI_AUDIO_ID_EXHIGH -> BILI_AUDIO_ID_EXHIGH; else -> BILI_AUDIO_ID_STANDARD })
    }

    suspend fun ensureWbi() {
        val current = cookieStore.wbi()
        if (current.first.isNotBlank() && current.second.isNotBlank()) return
        val nav = api.nav().data?.wbiImg ?: return
        cookieStore.saveWbi(BiliWbi.key(nav.imgUrl), BiliWbi.key(nav.subUrl))
    }

    /**
     * 确保设备指纹 Cookie（buvid3/buvid4/b_nut）已经就绪。
     *
     * B 站对未带设备指纹的请求会直接返回 -352（风控），ranking/newlist 尤其明显。
     * 这里用免登录的 x/frontend/finger/spi 拿一次，之后随 Cookie 头带上即可。
     */
    suspend fun ensureFingerprint() {
        if (cookieStore.hasFingerprintCookie()) return
        runCatching {
            val response = api.fingerprint()
            val data = response.data ?: return@runCatching
            cookieStore.mergeFingerprintCookies(
                mapOf(
                    "buvid3" to data.buvid3.orEmpty(),
                    "buvid4" to data.buvid4.orEmpty(),
                ),
            )
        }
    }

    // ------------------------------------------------------------ UP 主空间

    /** UP 主空间名片。失败返回 null，由界面显示占位名。 */
    suspend fun spaceCard(mid: Long): BiliSpaceCardInner? = withContext(Dispatchers.IO) {
        if (mid <= 0L) return@withContext null
        runCatching {
            val response = api.spaceCard(mid)
            if (response.code != 0) return@runCatching null
            val data = response.data ?: return@runCatching null
            val card = data.card
            BiliSpaceCardInner(
                mid = card?.mid?.takeIf { it > 0L } ?: mid,
                name = card?.name.orEmpty().decodeBiliText(),
                face = card?.face?.let(::secureBiliUrl).orEmpty(),
                sign = card?.sign.orEmpty().decodeBiliText(),
                fans = data.follower.takeIf { it > 0L } ?: card?.fans ?: 0L,
                archiveCount = data.archiveCount.takeIf { it > 0 } ?: card?.archiveCount ?: 0,
                likeNum = data.likeNum.takeIf { it > 0L } ?: card?.likeNum ?: 0L,
            )
        }.getOrNull()
    }

    /**
     * UP 主投稿分页。优先 wbi 的 arc/search（可翻页读全），
     * 被风控时（返回码非 0）退到免签名的 medialist（只有近期投稿）。
     */
    suspend fun spaceUploaderPage(mid: Long, page: Int = 1): BiliUploaderPage = withContext(Dispatchers.IO) {
        if (mid <= 0L) error("无效的 UP 主")
        val primary = runCatching {
            ensureWbi()
            val response = api.spaceArcSearch(mid = mid, pn = page)
            if (response.code != 0) return@runCatching null
            val body = response.data?.list ?: return@runCatching null
            val total = body.page?.count ?: 0
            val pushed = body.vlist.orEmpty().mapNotNull { item ->
                val bv = item.bvid?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                BiliTrack(
                    aid = item.aid,
                    bvid = bv,
                    // vlist 不返回 cid，播放时由 view 接口补齐。
                    cid = 0L,
                    title = item.title.orEmpty().decodeBiliText(),
                    uploader = item.author.orEmpty(),
                    cover = item.pic?.let(::secureBiliUrl).orEmpty(),
                    durationMs = parseBiliDurationText(item.length),
                    playCount = item.play,
                    uploaderMid = item.mid.takeIf { it > 0L } ?: mid,
                    publishedAtEpochSeconds = item.created,
                )
            }
            BiliUploaderPage(
                tracks = pushed,
                totalCount = total,
                hasMore = total > 0 && page * PAGE_SIZE < total,
                fullList = true,
            )
        }.getOrNull()
        if (primary != null && primary.tracks.isNotEmpty()) return@withContext primary

        // 兜底：medialist 免登录、免 wbi，只给近期投稿（没有真实翻页）。
        val card = spaceCard(mid)
        val response = api.spaceMedialist(bizId = mid)
        if (response.code != 0) {
            error(response.message ?: "投稿列表加载失败 (${response.code})")
        }
        val data = response.data
        val tracks = data?.mediaList.orEmpty()
            .filter { it.attr == 0 && (it.type == 0 || it.type == 2) }
            .mapNotNull { media ->
                val bv = media.bvId?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                BiliTrack(
                    aid = media.id,
                    bvid = bv,
                    cid = 0L,
                    title = media.title.orEmpty().decodeBiliText(),
                    uploader = media.upper?.name ?: card?.name.orEmpty(),
                    cover = media.cover?.let(::secureBiliUrl).orEmpty(),
                    durationMs = media.duration * 1000L,
                    playCount = media.cnt_info?.play ?: 0L,
                    uploaderMid = media.upper?.mid?.takeIf { it > 0L } ?: mid,
                    publishedAtEpochSeconds = media.pubtime,
                )
            }
        BiliUploaderPage(
            tracks = tracks,
            totalCount = data?.totalCount ?: tracks.size,
            // medialist 不给翻页，一次给完。
            hasMore = false,
            fullList = false,
        )
    }

    /** UP 主合集（season）分组；接口异常时返回空列表（主页仍显示「视频」）。 */
    suspend fun spaceSeasons(mid: Long): List<BiliUploaderCollection> = withContext(Dispatchers.IO) {
        if (mid <= 0L) return@withContext emptyList()
        runCatching {
            val response = api.spaceSeasons(mid)
            if (response.code != 0) return@runCatching emptyList()
            response.data?.itemsLists?.seasonsList.orEmpty().mapNotNull { entry ->
                val meta = entry.meta ?: return@mapNotNull null
                // B 站 meta.name 形如「合集·xxx」，meta.title 才是 UP 主设定的合集名。
                val name = meta.title?.takeIf { it.isNotBlank() }
                    ?: meta.name?.removePrefix("合集·")?.removePrefix("合集：")?.trim()?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                if (meta.seasonId <= 0L) null else BiliUploaderCollection(meta.seasonId, name.decodeBiliText(), meta.total)
            }
        }.getOrDefault(emptyList())
    }

    /** 某个合集内的视频分页（page_size = 30），字段与投稿列表一致。 */
    suspend fun spaceSeasonArchives(
        mid: Long,
        seasonId: Long,
        page: Int,
        uploaderName: String? = null,
    ): BiliUploaderPage = withContext(Dispatchers.IO) {
        if (mid <= 0L || seasonId <= 0L) error("无效的合集")
        val response = api.spaceSeasonArchives(mid = mid, seasonId = seasonId, pageNum = page)
        check(response.code == 0 && response.data != null) {
            response.message ?: "合集加载失败 (${response.code})"
        }
        val data = response.data!!
        val tracks = data.archives.orEmpty().mapNotNull { archive ->
            val track = archive.asTrack() ?: return@mapNotNull null
            track.copy(
                uploader = track.uploader.ifBlank { uploaderName.orEmpty() },
                uploaderMid = track.uploaderMid.takeIf { it > 0L } ?: mid,
            )
        }
        val total = data.page?.total?.takeIf { it > 0 } ?: tracks.size
        BiliUploaderPage(
            tracks = tracks,
            totalCount = total,
            hasMore = page * SEASON_PAGE_SIZE < total,
            fullList = true,
        )
    }

    /** 视频自带的 CC 字幕列表；未登录或视频没有字幕时为空。 */
    suspend fun subtitles(aid: Long, cid: Long): List<BiliSubtitle> = withContext(Dispatchers.IO) {
        ensureWbi()
        val response = api.playerV2(aid = aid, cid = cid)
        if (response.code != 0) return@withContext emptyList()
        response.data?.subtitle?.subtitles.orEmpty().filter { !it.subtitleUrl.isNullOrBlank() }
    }

    /** 用带 Cookie/Referer 的客户端下载字幕 JSON 等纯文本资源。 */
    suspend fun fetchText(url: String): String? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        runCatching {
            val request = okhttp3.Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                if (body.contentLength() > 4L * 1024L * 1024L) return@use null
                body.string()
            }
        }.getOrNull()
    }
}

fun parseBiliMediaId(id: String): Triple<Long, String, Long>? {
    if (!id.startsWith(BILI_ID_PREFIX)) return null
    val parts = id.removePrefix(BILI_ID_PREFIX).split('_', limit = 3)
    if (parts.size < 2) return null
    val aid = parts[0].toLongOrNull() ?: return null
    val cid = parts[1].toLongOrNull() ?: return null
    // Persist only stable aid/cid in the MediaItem; bvid is resolved via view when absent.
    return Triple(aid, "", cid)
}
