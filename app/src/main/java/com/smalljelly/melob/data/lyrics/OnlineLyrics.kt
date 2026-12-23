package com.smalljelly.melob.data.lyrics

import com.google.gson.Gson
import java.util.Base64
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** 在线歌词候选：手动匹配列表与自动匹配共用同一条检索链路。 */
sealed interface LyricCandidate {
    val key: String
    val source: String
    val title: String
    val artist: String
    val durationMs: Long

    data class Netease(
        val id: Long,
        override val title: String,
        override val artist: String,
        override val durationMs: Long,
    ) : LyricCandidate {
        override val key: String get() = "netease:$id"
        override val source: String get() = "网易云"
    }

    data class Kugou(
        val hash: String,
        override val title: String,
        override val artist: String,
        override val durationMs: Long,
    ) : LyricCandidate {
        override val key: String get() = "kugou:$hash"
        override val source: String get() = "酷狗"
    }
}

/**
 * 在线歌词兜底（参考 MeiloB 的多源策略）。B 站音乐视频大多没有官方字幕，
 * 用视频标题去网易云、酷狗按同名歌曲匹配，取回带时间轴的 LRC。
 *
 * 匹配同时看标题与时长：只看标题容易配上同名不同曲，只看时长又会配上伴奏版。
 * 两个来源都失败时宁可显示"无歌词"，也不配错。
 */
internal object OnlineLyrics {
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val gson = Gson()

    /**
     * 自动匹配：按 MeiloB 的策略，酷狗优先（标题搜索 + 时长校验），网易云兜底。
     *
     * 实测酷狗用「纯歌名」搜索就能把原唱排在第一（晴天 -> 周杰伦），
     * 而网易云同一关键词返回的全是翻唱，所以自动匹配先走酷狗。
     */
    suspend fun searchLrc(title: String, artist: String?, durationMs: Long): String? =
        withContext(Dispatchers.IO) {
            // 1) 酷狗：多关键词依次搜，命中时长最接近的一条。
            for (keyword in searchKeywords(title, artist)) {
                val hit = kugouSearchAndFetch(keyword, durationMs)
                if (hit != null) return@withContext hit
            }
            // 2) 网易云兜底：多关键词合并后再用标题+歌手+时长挑。
            val keyword = searchKeyword(title, artist)
            if (keyword.isBlank()) return@withContext null
            val candidates = searchWithFallbacks(title, artist, keyword)
            val best = pickBest(candidates, title, artist, durationMs) ?: return@withContext null
            fetch(best)
        }

    /**
     * 自动匹配用的关键词序列。
     *
     * 关键点：B 站条目的 artist 字段是 **UP 主昵称**，不是歌手名
     * （例如「折原露露」上传了门尼的《看不见的人》）。把 UP 主名拼进搜索词
     * 会把结果带偏甚至搜不到，所以只有看起来像歌手名时才拼。
     */
    private fun searchKeywords(title: String, artist: String?): List<String> {
        val cleanTitle = cleanTitleForSearch(title)
        val singer = artist?.trim()?.takeIf(::looksLikeSingerName)
        return buildList {
            // 纯歌名永远排第一：实测酷狗对纯歌名的原唱命中率最高。
            if (cleanTitle.isNotBlank()) add(cleanTitle)
            add(title.trim())
            if (singer != null) {
                if (cleanTitle.isNotBlank()) add("$cleanTitle $singer")
                add("${title.trim()} $singer")
            }
        }.map(String::trim).filter(String::isNotBlank).distinct()
    }

    /**
     * 判断 artist 是否像「歌手名」而不是「UP 主昵称」。
     *
     * UP 主昵称常见特征：带「频道/官方/工作室/音乐站/酱/君」、含数字或表情、
     * 过长（> 12 字符）。这类名字拼进搜索词只会污染结果，宁可不拼。
     */
    private fun looksLikeSingerName(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isBlank() || trimmed.length > 12) return false
        val upHostMarkers = listOf(
            "频道", "官方", "工作室", "音乐站", "音乐台", "音乐馆", "搬运", "字幕组",
            "酱", "君", "up", "UP", "投稿", "原创", "翻唱", "电台", "歌单", "合集",
        )
        if (upHostMarkers.any { trimmed.contains(it) }) return false
        // 含数字/符号的昵称基本是 UP 主（如「星光音乐419」「折原露露_」）。
        if (trimmed.any { it.isDigit() || it in "_·-—|丨" }) return false
        return true
    }

    /**
     * 酷狗一步到位：搜索 -> 时长匹配（≤3 秒优先，否则取第一条）-> 下载 LRC。
     *
     * 与 MeiloB 的 pickBestMatch 一致：先在前 5 条里找时长误差 ≤3 秒的，
     * 找不到就退回第一条，避免因为时长元数据不准而整首放弃。
     */
    private suspend fun kugouSearchAndFetch(keyword: String, durationMs: Long): String? {
        val songs = runCatching { kugouCandidates(keyword) }.getOrDefault(emptyList())
        if (songs.isEmpty()) return null
        val targetSec = (durationMs / 1000L).toInt()
        val head = songs.take(5)
        val best = if (targetSec > 0) {
            head.firstOrNull { kotlin.math.abs(it.durationMs / 1000L - targetSec) <= 3 } ?: head.first()
        } else {
            head.first()
        }
        return runCatching { kugouLyric((best as LyricCandidate.Kugou).hash) }.getOrNull()
    }

    /**
     * 多关键词回退搜索：组合词 -> 标题+歌手 -> 歌手+标题 -> 纯标题。
     *
     * 实测网易云对「晴天 周杰伦」只返回翻唱版，而「晴天 周杰伦 叶惠美」能直接命中原唱；
     * 所以这里把几种写法都试一遍，合并结果交给 [pickBest] 用歌手+时长筛选。
     */
    private suspend fun searchWithFallbacks(
        title: String,
        artist: String?,
        primaryKeyword: String,
    ): List<LyricCandidate> {
        val queries = buildList {
            val cleanTitle = cleanTitleForSearch(title)
            // 纯歌名优先（与酷狗链路一致），再考虑拼歌手。
            if (cleanTitle.isNotBlank()) add(cleanTitle)
            add(primaryKeyword)
            val singer = artist?.trim()?.takeIf(::looksLikeSingerName)
            if (cleanTitle.isNotBlank() && singer != null) {
                add("$cleanTitle $singer")
                add("$singer $cleanTitle")
            }
        }.map(String::trim).filter(String::isNotBlank).distinct()

        val merged = LinkedHashMap<String, LyricCandidate>()
        for (query in queries) {
            val found = candidates(query)
            for (candidate in found) merged.putIfAbsent(candidate.key, candidate)
            // 已经拿到足够多的候选就不必再退到更宽的搜索词。
            if (merged.size >= 20) break
        }
        return merged.values.toList()
    }

    /**
     * 从 B 站标题里提取「歌名」用于搜索。
     *
     * B 站标题的常见形态：
     * - `《看不见的人》丨心不死是假的，我爱你是真的。`  → 取书名号内 → 看不见的人
     * - `【MV】晴天 - 周杰伦`                          → 去【】 → 晴天 - 周杰伦 → 截断 - → 晴天
     * - `晴天 | 官方MV`                                → 截断 | → 晴天
     * 书名号里的内容通常就是歌名，优先取它。
     */
    private fun cleanTitleForSearch(title: String): String {
        // 1) 书名号/引号里的内容优先当作歌名（B 站音乐投稿最常见的写法）。
        bracketTitle.firstOrNull { it.containsMatchIn(title) }
            ?.find(title)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.let { return it.take(40).trim() }

        // 2) 去掉装饰性括号内容与噪声词。
        var text = title
        for (pattern in noisePatterns) text = text.replace(pattern, " ")
        // 3) 截断分隔符后的副标题（丨 | ｜ / ／ - – —）。
        text = text.substringBefore('|').substringBefore('丨').substringBefore('｜')
        text = text.substringBefore(" - ").substringBefore(" – ").substringBefore(" — ")
        // 4) 去掉残留的成对符号与首尾标点。
        text = text.replace(Regex("""[《》〈〉「」『』【】\[\]（）()]"""), " ")
        return text.trim().trim('-', '_', '、', '·', ' ', '，', ',', '。', '.', '!', '！', '?', '？').take(40).trim()
    }

    /** 书名号/引号包裹的片段，用于优先提取歌名。 */
    private val bracketTitle = listOf(
        Regex("""《([^》]{1,40})》"""),
        Regex("""〈([^〉]{1,40})〉"""),
        Regex("""「([^」]{1,40})」"""),
        Regex("""『([^』]{1,40})』"""),
    )

    /** 手动匹配列表：两个来源都搜一遍，先去重再排序。 */
    suspend fun candidates(keyword: String): List<LyricCandidate> = withContext(Dispatchers.IO) {
        if (keyword.isBlank()) return@withContext emptyList()
        // 酷狗排在前面：实测酷狗对纯歌名的原唱命中率明显高于网易云。
        val kugou = runCatching { kugouCandidates(keyword) }.getOrDefault(emptyList())
        val netease = runCatching { neteaseCandidates(keyword) }.getOrDefault(emptyList())
        (kugou + netease).distinctBy { it.key }
    }

    suspend fun fetch(candidate: LyricCandidate): String? = withContext(Dispatchers.IO) {
        when (candidate) {
            is LyricCandidate.Netease -> neteaseLyric(candidate.id)
            is LyricCandidate.Kugou -> kugouLyric(candidate.hash)
        }
    }

    // ------------------------------------------------------------------ 网易云

    private data class NeteaseSearch(val code: Int = 0, val result: Songs? = null) {
        data class Songs(val songs: List<Song>? = null)
    }

    /** cloudsearch/pc：字段是 ar（歌手数组）/ dt（毫秒时长）。 */
    private data class NeteaseCloudSearch(val code: Int = 0, val result: CloudSongs? = null) {
        data class CloudSongs(val songs: List<CloudSong>? = null)
    }

    private data class CloudSong(
        val id: Long = 0,
        val name: String? = null,
        val dt: Long = 0,
        val ar: List<Artist>? = null,
    ) {
        data class Artist(val name: String? = null)
    }

    private data class Song(
        val id: Long = 0,
        val name: String? = null,
        val duration: Long = 0,
        val artists: List<Artist>? = null,
    ) {
        data class Artist(val name: String? = null)
    }

    private data class NeteaseLyricResponse(val code: Int = 0, val lrc: Lrc? = null) {
        data class Lrc(val lyric: String? = null)
    }

    private fun neteaseCandidates(keyword: String): List<LyricCandidate> {
        // 用 cloudsearch/pc：返回结构稳定，且比老的 search/get 更不容易被限流。
        val url = "https://music.163.com/api/cloudsearch/pc?s=${encodeQuery(keyword)}&type=1&limit=20&offset=0"
        val songs = request(url)
            ?.let { runCatching { gson.fromJson(it, NeteaseCloudSearch::class.java) }.getOrNull() }
            ?.result?.songs.orEmpty()
        return songs.mapNotNull { song ->
            val name = song.name?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            if (song.id <= 0L) return@mapNotNull null
            LyricCandidate.Netease(
                id = song.id,
                title = name,
                artist = song.ar.orEmpty().mapNotNull { it.name }.joinToString("/"),
                durationMs = song.dt,
            )
        }
    }

    private fun neteaseLyric(id: Long): String? {
        val body = request("https://music.163.com/api/song/lyric?os=pc&id=$id&lv=-1&kv=-1&tv=-1")
            ?: return null
        return runCatching { gson.fromJson(body, NeteaseLyricResponse::class.java) }
            .getOrNull()?.lrc?.lyric?.takeIf(::looksLikeTimedLyrics)
    }

    // ------------------------------------------------------------------ 酷狗

    // 酷狗三个接口的返回都用 JsonParser 手动取值（字段类型不稳定），不再定义强类型 data class。

    private fun kugouCandidates(keyword: String): List<LyricCandidate> {
        // 酷狗接口是 http 明文，Android 9+ 默认禁止 cleartext，必须显式允许（见 AndroidManifest）。
        val searchUrl = "http://mobilecdn.kugou.com/api/v3/search/song?api_ver=1&area_code=1&correct=1" +
            "&pagesize=20&plat=2&tag=1&sver=5&showtype=10&page=1&keyword=${encodeQuery(keyword)}&version=8990"
        val raw = request(searchUrl, KUGOU_UA, KUGOU_UNI_UA)
        if (raw == null) return emptyList()
        // 用 JsonObject 手动取值：酷狗返回的字段类型不稳定（duration 可能是数字或字符串、
        // singername 可能为 null），强类型 data class 一旦类型不匹配就整包解析失败。
        val root = runCatching { com.google.gson.JsonParser.parseString(raw).asJsonObject }.getOrNull()
            ?: return emptyList()
        val status = root.get("status")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
        if (status != 1) return emptyList()
        val info = root.getAsJsonObject("data")?.getAsJsonArray("info")
        if (info == null || info.size() == 0) return emptyList()
        val result = ArrayList<LyricCandidate>(info.size())
        for (element in info) {
            val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val hash = obj.stringOrNull("hash")?.takeIf(String::isNotBlank) ?: continue
            result += LyricCandidate.Kugou(
                hash = hash,
                title = obj.stringOrNull("songname").orEmpty(),
                artist = obj.stringOrNull("singername").orEmpty(),
                durationMs = obj.longOrNull("duration") * 1000L,
            )
        }
        return result
    }

    /** 宽松取字符串：数字/字符串都能转成字符串，null 或缺失返回 null。 */
    private fun com.google.gson.JsonObject.stringOrNull(key: String): String? {
        val value = get(key) ?: return null
        if (value.isJsonNull || !value.isJsonPrimitive) return null
        return runCatching { value.asString }.getOrNull()
    }

    /** 宽松取长整数：兼容 "236" 与 236 两种写法，失败返回 0。 */
    private fun com.google.gson.JsonObject.longOrNull(key: String): Long {
        val value = get(key) ?: return 0L
        if (value.isJsonNull || !value.isJsonPrimitive) return 0L
        return runCatching { value.asLong }.getOrElse {
            runCatching { value.asString.trim().toLongOrNull() ?: 0L }.getOrDefault(0L)
        }
    }

    private fun kugouLyric(hash: String): String? {
        // 与 MeiloB/BBPlayer 一致：krcs 搜索要带 keyword=" - "，否则部分 hash 拿不到候选。
        val krcsRaw = request(
            "http://krcs.kugou.com/search?keyword=%20-%20&ver=1&hash=$hash&client=mob&man=yes",
            KUGOU_UA,
            KUGOU_UNI_UA,
        )
        if (krcsRaw == null) return null
        val krcsRoot = runCatching { com.google.gson.JsonParser.parseString(krcsRaw).asJsonObject }.getOrNull()
            ?: return null
        val candidateArray = krcsRoot.getAsJsonArray("candidates")
        val candidate = candidateArray?.asSequence()
            ?.mapNotNull { it.takeIf { e -> e.isJsonObject }?.asJsonObject }
            ?.firstOrNull { obj ->
                !obj.stringOrNull("id").isNullOrBlank() && !obj.stringOrNull("accesskey").isNullOrBlank()
            }
            ?: return null
        val candidateId = candidate.stringOrNull("id").orEmpty()
        val candidateKey = candidate.stringOrNull("accesskey").orEmpty()
        val body = request(
            "http://lyrics.kugou.com/download?charset=utf8&accesskey=$candidateKey" +
                "&id=$candidateId&client=mob&fmt=lrc&ver=1",
            KUGOU_UA,
            KUGOU_UNI_UA,
        )
            ?: return null
        val content = runCatching {
            com.google.gson.JsonParser.parseString(body).asJsonObject.stringOrNull("content")
        }.getOrNull()
            ?: return null
        if (content.isBlank()) return null
        // 酷狗返回的 LRC 相当一部分带 UTF-8 BOM（EF BB BF），解码后是开头的 \uFEFF；
        // 另外 base64 里偶尔夹换行，用 MIME 解码器容忍空白。BOM 不去掉的话下面的
        // startsWith("[") 判断会误判成「没有时间轴」，表现为酷狗歌词源解析失败。
        val decoded = runCatching {
            String(Base64.getMimeDecoder().decode(content), Charsets.UTF_8)
                .trim()
                .removePrefix("\uFEFF")
                .trim()
        }.getOrNull() ?: return null
        return decoded.takeIf(::looksLikeTimedLyrics)
    }

    // ------------------------------------------------------------------ 匹配

    /**
     * 标题完全一致优先，其次包含关系；歌手命中、时长吻合作为次级排序，
     * 超过 [MAX_DURATION_DRIFT_MS] 直接放弃。
     *
     * 只按标题挑很容易选中同名翻唱（实测「晴天」的前几条全是翻唱），
     * 所以把歌手命中当成一个重要加分项，让原唱排在翻唱前面。
     */
    private fun pickBest(
        candidates: List<LyricCandidate>,
        targetTitle: String,
        targetArtist: String?,
        targetDurationMs: Long,
    ): LyricCandidate? {
        val target = normalizeForMatch(targetTitle)
        if (target.isBlank()) return null
        val artistKey = targetArtist?.let(::normalizeForMatch)?.takeIf { it.isNotBlank() }
        var best: LyricCandidate? = null
        var bestScore = Long.MAX_VALUE
        for (candidate in candidates) {
            val name = normalizeForMatch(candidate.title)
            if (name.isBlank()) continue
            val titleScore = when {
                name == target -> 0L
                name.contains(target) || target.contains(name) -> 1L
                else -> continue
            }
            val drift = durationDrift(candidate.durationMs, targetDurationMs)
            if (drift != null && drift > MAX_DURATION_DRIFT_MS) continue
            // 歌手命中（候选歌手串包含目标歌手，或反之）降一级，排在标题完全一致之后。
            val artistScore = when {
                artistKey == null -> 1L
                normalizeForMatch(candidate.artist).let { it.isNotBlank() && (it.contains(artistKey) || artistKey.contains(it)) } -> 0L
                else -> 1L
            }
            val score = titleScore * 10_000_000L +
                artistScore * 1_000_000L +
                (drift ?: Long.MAX_VALUE / 4)
            if (score < bestScore) {
                bestScore = score
                best = candidate
            }
        }
        return best
    }

    /** 时长未知时返回 null：允许匹配，但排序上排在时长吻合的条目之后。 */
    private fun durationDrift(candidateMs: Long, targetMs: Long): Long? {
        if (candidateMs <= 0L || targetMs <= 0L) return null
        return kotlin.math.abs(candidateMs - targetMs)
    }

    private const val MAX_DURATION_DRIFT_MS = 12_000L

    /** 只接受带时间轴的歌词，"纯音乐，请欣赏"之类的占位文本直接丢弃。 */
    private fun looksLikeTimedLyrics(text: String): Boolean {
        // U+FEFF（BOM）不算 Kotlin 的空白字符，trim 不会去掉，必须显式剥离。
        val trimmed = text.trim().removePrefix("\uFEFF").trim()
        return trimmed.startsWith("[") && trimmed.count { it == '\n' } >= 2
    }

    // ------------------------------------------------------------------ 工具

    /**
     * 发起一次 GET 请求。酷狗接口必须带它自己的移动端 UA（IPhone-8990-searchSong），
     * 用桌面 Chrome UA 会被返回空结果——这是 MeiloB/BBPlayer 踩过的坑。
     */
    private fun request(url: String, userAgent: String = USER_AGENT, uniUserAgent: String? = null): String? =
        try {
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Referer", if (url.contains("kugou.com")) "https://www.kugou.com/" else "https://music.163.com/")
            if (uniUserAgent != null) builder.header("UNI-User-Agent", uniUserAgent)
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()?.takeIf(String::isNotBlank)
            }
        } catch (_: Exception) {
            null
        }

    private fun encodeQuery(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** 去掉 B 站标题里的装饰性内容，只留下歌名与演唱者。 */
    internal fun searchKeyword(title: String, artist: String?): String {
        var text = title
        for (pattern in noisePatterns) text = text.replace(pattern, " ")
        text = text.substringBefore('|').substringBefore('丨')
        text = text.trim().trim('-', '_', '、', '·', ' ', '，', ',')
        val singer = artist.orEmpty().trim()
            .takeIf { it.isNotBlank() && !it.contains("官方") && it.length <= 24 }
        return (if (singer != null) "${text.take(40)} $singer" else text.take(40)).trim()
    }

    private val noisePatterns = listOf(
        Regex("""[【\[（(][^】\]）)]*[】\]）)]"""),
        Regex(
            """(?i)\b(mv|pv|amv|4k|8k|1080p|720p|hdr|hires|hi-?res|flac|mp3|""" +
                """官方|高清|完整版|无损|动态歌词|中日双语|中文字幕|双语字幕|单曲循环|""" +
                """翻唱|cover|remix|instrumental|off\s*vocal|纯音乐|现场|live|音频|投稿)\b""",
        ),
    )

    private fun normalizeForMatch(value: String): String = buildString {
        for (ch in value.lowercase(Locale.ROOT)) {
            if (ch.isLetterOrDigit()) append(ch)
        }
    }

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/120.0.0.0 Safari/537.36"

    /** 酷狗移动端 UA（与 MeiloB/BBPlayer 一致），桌面 UA 会被返回空结果。 */
    private const val KUGOU_UA = "IPhone-8990-searchSong"
    private const val KUGOU_UNI_UA = "iOS11.4-Phone8990-1009-0-WiFi"
}
