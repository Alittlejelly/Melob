package com.smalljelly.melob.data.bili

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.google.gson.TypeAdapter
import com.google.gson.annotations.JsonAdapter
import com.google.gson.annotations.SerializedName
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import com.smalljelly.melob.model.PlaybackQueueItem
import com.smalljelly.melob.model.PlaybackMode
import com.smalljelly.melob.model.MusicTrack
import com.smalljelly.melob.playback.EXTRA_PART_GROUP_KEY
import com.smalljelly.melob.playback.EXTRA_PART_GROUP_TITLE
import java.net.URLEncoder
import java.security.MessageDigest

const val BILI_ID_PREFIX = "bili_"
/**
 * MediaItem extras 里存 UP 主 mid 的键。
 *
 * 播放队列会被 MediaItem 反投影重建（[com.smalljelly.melob.playback.PlaybackMediaItems.toPlaybackQueueItem]），
 * 那个过程原本只保留 mediaId/标题等元数据，uploaderMid 会丢；把它塞进 extras 才能带回播放页。
 */
const val BILI_EXTRA_UPLOADER_MID = "bili_uploader_mid"
const val BILI_AUDIO_ID_STANDARD = 30216
const val BILI_AUDIO_ID_EXHIGH = 30232
const val BILI_AUDIO_ID_HIRES = 30280
private const val BILI_MUSIC_RID = 3

data class BiliTrack(
    val aid: Long,
    val bvid: String,
    val cid: Long,
    val title: String,
    val uploader: String,
    val cover: String,
    val durationMs: Long,
    val playCount: Long = 0,
    /** UP 主 mid：点击播放页的 UP 主名字时用它打开个人主页。 */
    val uploaderMid: Long = 0,
    /**
     * 视频发布时间（Unix 秒）。
     *
     * 各接口给的字段名不同（收藏 pubtime / 搜索 pubdate / UP 主投稿 created），
     * 归一到这一个字段；接口没返回时为 0，界面上直接省略。
     */
    val publishedAtEpochSeconds: Long = 0,
    /**
     * 分P视频的总标题；仅当该条目是某个多P视频的某个分P时非空。
     * 此时 [title] 只是该分P自己的标题，"总项目"条目标题用这个字段。
     */
    val videoTitle: String? = null,
) {
    val mediaId: String get() = "$BILI_ID_PREFIX${aid}_$cid"
    val partGroupKey: String? get() = videoTitle?.let { "${BILI_ID_PREFIX}parts_$aid" }
    fun asMusicTrack() = MusicTrack(
        id = aid,
        title = title,
        artist = uploader,
        album = "哔哩哔哩",
        durationMs = durationMs,
        dateAddedEpochSeconds = 0,
        dateModifiedEpochSeconds = 0,
        fileName = null,
        fileSizeBytes = 0,
        contentUri = mediaId,
        titleSectionKey = title.firstOrNull()?.uppercaseChar()?.toString() ?: "#",
        titleSortKey = title.lowercase(),
        mimeType = "audio/mp4",
    )
}

data class BiliAudioStream(val url: String, val mimeType: String, val audioId: Int)

data class BiliEnvelope<T>(val code: Int = 0, val message: String? = null, val data: T? = null)
data class BiliWbiImage(@SerializedName("img_url") val imgUrl: String? = null, @SerializedName("sub_url") val subUrl: String? = null)
data class BiliNavData(@SerializedName("wbi_img") val wbiImg: BiliWbiImage? = null, @SerializedName("isLogin") val isLogin: Boolean = false, val mid: Long = 0, val uname: String? = null, val face: String? = null)
data class BiliNav(val code: Int = 0, val data: BiliNavData? = null)
/** x/frontend/finger/spi：设备指纹，字段是 snake_case。 */
data class BiliFingerprintData(
    @SerializedName("b_3") val buvid3: String? = null,
    @SerializedName("b_4") val buvid4: String? = null,
)
data class BiliFingerprintResponse(
    val code: Int = 0,
    val message: String? = null,
    val data: BiliFingerprintData? = null,
)
data class BiliQrGenerate(val code: Int = 0, val message: String? = null, val data: Qr? = null) { data class Qr(val url: String? = null, @SerializedName("qrcode_key") val qrcodeKey: String? = null) }
data class BiliQrPollResponse(val code: Int = 0, val message: String? = null, val data: Poll? = null) { data class Poll(val code: Int = 0, val message: String? = null, val url: String? = null, @SerializedName("refresh_token") val refreshToken: String? = null) }
data class BiliLoginCaptchaResponse(val code: Int = 0, val message: String? = null, val data: BiliLoginCaptchaBody? = null)
data class BiliLoginCaptchaBody(val token: String? = null, val geetest: BiliGeeTest? = null)
data class BiliGeeTest(val gt: String? = null, val challenge: String? = null)
data class BiliLoginCaptcha(val token: String, val gt: String?, val challenge: String?)
data class BiliSmsSend(val code: Int = 0, val message: String? = null, val data: SmsData? = null) { data class SmsData(@SerializedName("captcha_key") val captchaKey: String? = null) }
data class BiliSmsLogin(val code: Int = 0, val message: String? = null, val data: SmsLoginData? = null) { data class SmsLoginData(val url: String? = null) }
data class BiliFavFolders(val code: Int = 0, val message: String? = null, val data: FolderData? = null) { data class FolderData(val list: List<Folder>? = null) { data class Folder(val id: Long = 0, val fid: Long = 0, val title: String? = null, @SerializedName("media_count") val mediaCount: Int = 0, val attr: Int = 0) } }
/** 收藏的合集 / 收藏夹列表（collected/list）。 */
data class BiliFavCollected(val code: Int = 0, val message: String? = null, val data: FolderData? = null) {
    data class FolderData(
        val count: Int = 0,
        @SerializedName("has_more") val hasMore: Boolean = false,
        val list: List<Folder>? = null,
    ) {
        data class Folder(
            val id: Long = 0,
            val fid: Long = 0,
            val title: String? = null,
            @SerializedName("media_count") val mediaCount: Int = 0,
        )
    }
}
data class BiliFavResources(val code: Int = 0, val message: String? = null, val data: ResourceData? = null) { data class ResourceData(val info: Info? = null, val medias: List<Media>? = null, @SerializedName("has_more") val hasMore: Boolean = false) { data class Info(val title: String? = null, @SerializedName("media_count") val mediaCount: Int = 0); data class Media(val id: Long = 0, val bvid: String? = null, val cid: Long = 0, val title: String? = null, val cover: String? = null, val duration: Int = 0, val upper: BiliOwner? = null, @SerializedName("attr") val attr: Int = 0, @SerializedName("pubtime") val pubtime: Long = 0) } }
data class BiliArchive(
    val aid: Long = 0,
    val bvid: String? = null,
    val cid: Long = 0,
    val title: String? = null,
    val pic: String? = null,
    /** 排行/首页接口是秒数；搜索接口是 "3:41" 字符串，由适配器统一转成秒。 */
    @JsonAdapter(BiliDurationAdapter::class) val duration: Int = 0,
    val owner: BiliOwner? = null,
    val stat: BiliStat? = null,
    /** 搜索接口用 author / mid / play 平铺字段代替 owner / stat 对象。 */
    val author: String? = null,
    val mid: Long = 0,
    val play: Long = 0,
    /** 发布时间（Unix 秒）；分区 / 搜索 / 首页推荐都用这个字段。 */
    val pubdate: Long = 0,
)

/** 容错解析 B 站时长：同时接受秒数（数字）与 "mm:ss" / "hh:mm:ss" 字符串。 */
private class BiliDurationAdapter : TypeAdapter<Int>() {
    override fun write(out: JsonWriter, value: Int) {
        out.value(value)
    }

    override fun read(reader: JsonReader): Int = when (reader.peek()) {
        JsonToken.NULL -> {
            reader.nextNull()
            0
        }
        JsonToken.NUMBER -> reader.nextInt().coerceAtLeast(0)
        JsonToken.STRING -> {
            val text = reader.nextString()?.trim().orEmpty()
            text.toLongOrNull()?.toInt()?.coerceAtLeast(0)
                ?: parseBiliDurationSeconds(text)
        }
        else -> {
            reader.skipValue()
            0
        }
    }
}

/** 把 "mm:ss" / "hh:mm:ss" 转成秒；无法解析时返回 0。 */
private fun parseBiliDurationSeconds(text: String?): Int {
    val parts = text?.split(':') ?: return 0
    if (parts.isEmpty() || parts.size > 3) return 0
    var seconds = 0L
    for (part in parts) {
        val value = part.trim().toLongOrNull() ?: return 0
        seconds = seconds * 60 + value
    }
    return seconds.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
}

data class BiliOwner(val mid: Long = 0, val name: String? = null)
data class BiliStat(val view: Long = 0)
/** 搜索分块：B 站返回的字段是 snake_case，必须显式映射，否则 resultType 永远为 null。 */
data class BiliSearchBlock(
    @SerializedName("result_type") val resultType: String? = null,
    val data: List<BiliArchive>? = null,
)
data class BiliSearchData(val result: List<BiliSearchBlock>? = null)
data class BiliSearchResponse(val code: Int = 0, val message: String? = null, val data: BiliSearchData? = null)

/**
 * 旧版搜索接口（x/web-interface/search/type）的返回：result 是一个扁平数组，
 * 和 all/v2 的分块结构完全不同。这里是 all/v2 搜不到时的兜底来源。
 */
data class BiliSearchTypeItem(
    val type: String? = null,
    val bvid: String? = null,
    val aid: Long = 0,
    val title: String? = null,
    val pic: String? = null,
    /** 形如 "3:41" 的字符串，不是毫秒。 */
    val duration: String? = null,
    val author: String? = null,
    /** 搜索接口平铺返回的 UP 主 mid；旧版搜索映射此前漏了它，导致搜索结果点名字无法跳转。 */
    val mid: Long = 0,
    val play: Long = 0,
    /** 发布时间（Unix 秒）。 */
    val pubdate: Long = 0,
)
data class BiliSearchTypeData(val result: List<BiliSearchTypeItem>? = null)
data class BiliSearchTypeResponse(
    val code: Int = 0,
    val message: String? = null,
    val data: BiliSearchTypeData? = null,
)
data class BiliRegionData(val archives: List<BiliArchive>? = null)
data class BiliRegionResponse(val code: Int = 0, val message: String? = null, val data: BiliRegionData? = null)
data class BiliViewData(
    val aid: Long = 0,
    val bvid: String? = null,
    val cid: Long = 0,
    val title: String? = null,
    val pic: String? = null,
    val duration: Int = 0,
    val owner: BiliOwner? = null,
    /** 多 P 视频的分 P 列表；单 P 视频为空或只有一项。 */
    val pages: List<BiliPage>? = null,
)
data class BiliPage(
    val cid: Long = 0,
    val page: Int = 0,
    val part: String? = null,
    val duration: Int = 0,
)
data class BiliViewResponse(val code: Int = 0, val message: String? = null, val data: BiliViewData? = null)
data class BiliPlayData(val dash: BiliDash? = null, val durl: List<BiliDurl>? = null)
data class BiliPlayResponse(val code: Int = 0, val message: String? = null, val data: BiliPlayData? = null)
data class BiliDash(val audio: List<BiliAudio>? = null, val flac: BiliAudio? = null)
data class BiliAudio(val id: Int = 0, val baseUrl: String? = null, val baseUrlAlt: String? = null, val mimeType: String? = null, val codecs: String? = null) {
    val url: String? get() = baseUrl ?: baseUrlAlt
}
data class BiliDurl(val url: String? = null)

/** CC 字幕（x/player/v2）：歌词来源之一。 */
data class BiliSubtitle(
    val id: Long = 0,
    val lan: String? = null,
    @SerializedName("lan_doc") val lanDoc: String? = null,
    @SerializedName("subtitle_url") val subtitleUrl: String? = null,
    @SerializedName("ai_type") val aiType: Int = 0,
    @SerializedName("ai_status") val aiStatus: Int = 0,
)

data class BiliSubtitleWrap(val subtitles: List<BiliSubtitle>? = null)
data class BiliPlayerV2Data(val subtitle: BiliSubtitleWrap? = null)
data class BiliPlayerV2Response(val code: Int = 0, val message: String? = null, val data: BiliPlayerV2Data? = null)
data class BiliSubtitleFile(val body: List<Line>? = null) {
    data class Line(val from: Double = 0.0, val to: Double = 0.0, val content: String? = null)
}

// ---------------------------------------------------------------- UP 主空间

/** UP 主空间名片：昵称、头像、签名、粉丝数。 */
data class BiliSpaceCardInner(
    val mid: Long = 0,
    val name: String? = null,
    val face: String? = null,
    val sign: String? = null,
    val fans: Long = 0,
    val attention: Long = 0,
    val archiveCount: Int = 0,
    val likeNum: Long = 0,
)
data class BiliSpaceCardData(
    val card: BiliSpaceCardInner? = null,
    val follower: Long = 0,
    val archiveCount: Int = 0,
    val likeNum: Long = 0,
)
data class BiliSpaceCardResponse(
    val code: Int = 0,
    val message: String? = null,
    val data: BiliSpaceCardData? = null,
)

/** x/space/wbi/arc/search 的投稿条目。 */
data class BiliSpaceVlistItem(
    val aid: Long = 0,
    val bvid: String? = null,
    val title: String? = null,
    val pic: String? = null,
    /** 形如 "3:41" 的字符串。 */
    val length: String? = null,
    val play: Long = 0,
    val video_review: Long = 0,
    val author: String? = null,
    val mid: Long = 0,
    val created: Long = 0,
)
/** arc/search 的 data.list：vlist 是投稿条目，page 里才有总数。 */
data class BiliSpaceArcList(
    val vlist: List<BiliSpaceVlistItem>? = null,
    val page: BiliSpaceArcPage? = null,
)
data class BiliSpaceArcPage(
    /** data.list.page.count 是投稿总数。 */
    @SerializedName("count") val count: Int = 0,
    val pn: Int = 0,
    val ps: Int = 0,
)
data class BiliSpaceArcData(val list: BiliSpaceArcList? = null)
data class BiliSpaceArcResponse(
    val code: Int = 0,
    val message: String? = null,
    val data: BiliSpaceArcData? = null,
)

/** 兜底：x/v2/medialist/resource/list 只返回近期投稿，无翻页。 */
data class BiliMediaListItem(
    val id: Long = 0,
    @SerializedName("bv_id") val bvId: String? = null,
    val title: String? = null,
    val cover: String? = null,
    val duration: Int = 0,
    val upper: BiliOwner? = null,
    val cnt_info: CountInfo? = null,
    val attr: Int = 0,
    val type: Int = 0,
    /** 发布时间（Unix 秒）。 */
    @SerializedName("pubtime") val pubtime: Long = 0,
) {
    data class CountInfo(val play: Long = 0, val danmaku: Long = 0)
}
data class BiliMediaListData(
    @SerializedName("media_list") val mediaList: List<BiliMediaListItem>? = null,
    @SerializedName("total_count") val totalCount: Int = 0,
    @SerializedName("has_more") val hasMore: Boolean = false,
)
data class BiliMediaListResponse(
    val code: Int = 0,
    val message: String? = null,
    val data: BiliMediaListData? = null,
)

/** 一次取回的 UP 主投稿分页结果。 */
data class BiliUploaderPage(
    val tracks: List<BiliTrack>,
    /** 投稿总数。 */
    val totalCount: Int,
    val hasMore: Boolean,
    /** true = 可翻页读全（arc/search），false = 只有近期投稿（medialist 兜底）。 */
    val fullList: Boolean,
)

/** UP 主主页投稿分组：合集（season）。 */
data class BiliUploaderCollection(
    val seasonId: Long,
    val title: String,
    val total: Int = 0,
)

/** x/polymer/web-space/seasons_series_list：UP 主合集列表。 */
data class BiliSeasonMeta(
    @SerializedName("season_id") val seasonId: Long = 0,
    val name: String? = null,
    val title: String? = null,
    val total: Int = 0,
)
data class BiliSeasonEntry(val meta: BiliSeasonMeta? = null)
data class BiliSeasonLists(
    @SerializedName("seasons_list") val seasonsList: List<BiliSeasonEntry>? = null,
)
data class BiliSeasonsData(
    @SerializedName("items_lists") val itemsLists: BiliSeasonLists? = null,
)
data class BiliSeasonsResponse(
    val code: Int = 0,
    val message: String? = null,
    val data: BiliSeasonsData? = null,
)

/** x/polymer/web-space/seasons_archives_list：合集内视频分页。 */
data class BiliSeasonPage(
    @SerializedName("page_num") val pageNum: Int = 0,
    val total: Int = 0,
)
data class BiliSeasonArchivesData(
    val archives: List<BiliArchive>? = null,
    val page: BiliSeasonPage? = null,
)
data class BiliSeasonArchivesResponse(
    val code: Int = 0,
    val message: String? = null,
    val data: BiliSeasonArchivesData? = null,
)

interface BiliApi {
    @retrofit2.http.GET("https://passport.bilibili.com/x/passport-login/web/qrcode/generate") suspend fun qrGenerate(): BiliQrGenerate
    @retrofit2.http.GET("https://passport.bilibili.com/x/passport-login/web/qrcode/poll") suspend fun qrPoll(@retrofit2.http.Query("qrcode_key") qrcodeKey: String): retrofit2.Response<BiliQrPollResponse>
    @retrofit2.http.GET("https://passport.bilibili.com/x/passport-login/captcha") suspend fun loginCaptcha(@retrofit2.http.Query("source") source: String = "main_web", @retrofit2.http.Query("t") timestamp: Long): BiliLoginCaptchaResponse
    @retrofit2.http.FormUrlEncoded
    @retrofit2.http.POST("https://passport.bilibili.com/x/passport-login/web/sms/send") suspend fun smsSend(@retrofit2.http.Field("cid") cid: String = "86", @retrofit2.http.Field("tel") phone: String, @retrofit2.http.Field("source") source: String = "main_mini_login", @retrofit2.http.Field("token") token: String, @retrofit2.http.Field("challenge") challenge: String, @retrofit2.http.Field("validate") validate: String, @retrofit2.http.Field("seccode") seccode: String): BiliSmsSend
    @retrofit2.http.FormUrlEncoded
    @retrofit2.http.POST("https://passport.bilibili.com/x/passport-login/web/login/sms") suspend fun smsLogin(@retrofit2.http.Field("cid") cid: String = "86", @retrofit2.http.Field("tel") phone: String, @retrofit2.http.Field("code") smsCode: String, @retrofit2.http.Field("source") source: String = "main_mini_login", @retrofit2.http.Field("captcha_key") captchaKey: String, @retrofit2.http.Field("keep") keep: String = "1"): retrofit2.Response<BiliSmsLogin>
    @retrofit2.http.GET("x/web-interface/nav") suspend fun nav(): BiliNav
    /** 免登录的设备指纹（buvid3/buvid4），缺了它容易被 -352 风控。 */
    @retrofit2.http.GET("x/frontend/finger/spi") suspend fun fingerprint(): BiliFingerprintResponse
    @retrofit2.http.GET("x/web-interface/ranking/v2") suspend fun ranking(@retrofit2.http.Query("rid") rid: Int = BILI_MUSIC_RID): BiliRegionResponse
    @retrofit2.http.GET("x/web-interface/newlist") suspend fun newList(@retrofit2.http.Query("rid") rid: Int = BILI_MUSIC_RID, @retrofit2.http.Query("pn") page: Int = 1, @retrofit2.http.Query("ps") pageSize: Int = 30): BiliRegionResponse
    @retrofit2.http.GET("x/web-interface/wbi/search/all/v2") suspend fun search(@retrofit2.http.Query("keyword") keyword: String, @retrofit2.http.Query("page") page: Int = 1, @retrofit2.http.Query("page_size") pageSize: Int = 20): BiliSearchResponse
    /** 旧版搜索：扁平结果数组，作为 all/v2 的兜底。 */
    @retrofit2.http.GET("x/web-interface/search/type") suspend fun searchType(@retrofit2.http.Query("search_type") searchType: String = "video", @retrofit2.http.Query("keyword") keyword: String, @retrofit2.http.Query("page") page: Int = 1): BiliSearchTypeResponse
    @retrofit2.http.GET("x/v3/fav/folder/created/list-all") suspend fun favFolders(@retrofit2.http.Query("up_mid") mid: Long): BiliFavFolders
    @retrofit2.http.GET("x/v3/fav/folder/collected/list") suspend fun favCollected(@retrofit2.http.Query("up_mid") mid: Long, @retrofit2.http.Query("pn") page: Int = 1, @retrofit2.http.Query("ps") pageSize: Int = 20, @retrofit2.http.Query("platform") platform: String = "web"): BiliFavCollected
    @retrofit2.http.GET("x/v3/fav/resource/list") suspend fun favResources(@retrofit2.http.Query("media_id") folderId: Long, @retrofit2.http.Query("pn") page: Int, @retrofit2.http.Query("ps") pageSize: Int = 20): BiliFavResources
    /** 合集（season）内容，medias 形状与收藏夹一致。 */
    @retrofit2.http.GET("x/space/fav/season/list") suspend fun favSeasonList(@retrofit2.http.Query("season_id") seasonId: Long, @retrofit2.http.Query("pn") page: Int, @retrofit2.http.Query("ps") pageSize: Int = 20): BiliFavResources
    @retrofit2.http.GET("x/web-interface/view") suspend fun view(@retrofit2.http.Query("bvid") bvid: String): BiliViewResponse
    @retrofit2.http.GET("x/web-interface/view") suspend fun viewByAid(@retrofit2.http.Query("aid") aid: Long): BiliViewResponse
    @retrofit2.http.GET("x/player/wbi/playurl") suspend fun playUrl(@retrofit2.http.Query("bvid") bvid: String, @retrofit2.http.Query("cid") cid: Long, @retrofit2.http.Query("qn") qn: Int = 0, @retrofit2.http.Query("fnval") fnval: Int = 16, @retrofit2.http.Query("fourk") fourk: Int = 1): BiliPlayResponse
    /** 播放器信息（含 CC 字幕列表），用于取视频自带的精校字幕当歌词。 */
    @retrofit2.http.GET("x/player/wbi/v2") suspend fun playerV2(@retrofit2.http.Query("aid") aid: Long, @retrofit2.http.Query("cid") cid: Long): BiliPlayerV2Response
    /** UP 主空间名片（昵称/头像/签名/粉丝数）。 */
    @retrofit2.http.GET("x/web-interface/card") suspend fun spaceCard(@retrofit2.http.Query("mid") mid: Long, @retrofit2.http.Query("photo") photo: Boolean = true): BiliSpaceCardResponse
    /** UP 主投稿，支持 pn 翻页；被风控时回退 medialist。 */
    @retrofit2.http.GET("x/space/wbi/arc/search") suspend fun spaceArcSearch(@retrofit2.http.Query("mid") mid: Long, @retrofit2.http.Query("pn") pn: Int = 1, @retrofit2.http.Query("ps") ps: Int = 30, @retrofit2.http.Query("keyword") keyword: String = ""): BiliSpaceArcResponse
    /** 免登录免 wbi 的近期投稿（固定约 20 条，翻页参数被忽略）。 */
    @retrofit2.http.GET("x/v2/medialist/resource/list") suspend fun spaceMedialist(@retrofit2.http.Query("type") type: Int = 1, @retrofit2.http.Query("biz_id") bizId: Long, @retrofit2.http.Query("mobi_app") mobiApp: String = "web", @retrofit2.http.Query("ps") ps: Int = 20, @retrofit2.http.Query("direction") direction: Boolean = false, @retrofit2.http.Query("sort_field") sortField: Int = 1, @retrofit2.http.Query("tid") tid: Int = 0, @retrofit2.http.Query("with_current") withCurrent: Boolean = false): BiliMediaListResponse
    /** UP 主合集（season）列表。 */
    @retrofit2.http.GET("x/polymer/web-space/seasons_series_list") suspend fun spaceSeasons(@retrofit2.http.Query("mid") mid: Long, @retrofit2.http.Query("page_num") pageNum: Int = 1, @retrofit2.http.Query("page_size") pageSize: Int = 20): BiliSeasonsResponse
    /** UP 主某个合集内的视频分页。 */
    @retrofit2.http.GET("x/polymer/web-space/seasons_archives_list") suspend fun spaceSeasonArchives(@retrofit2.http.Query("mid") mid: Long, @retrofit2.http.Query("season_id") seasonId: Long, @retrofit2.http.Query("sort_reverse") sortReverse: Boolean = false, @retrofit2.http.Query("page_num") pageNum: Int = 1, @retrofit2.http.Query("page_size") pageSize: Int = 30): BiliSeasonArchivesResponse

    /**
     * 上报观看进度（B 站 Web 端历史记录接口）。
     *
     * 只写不读：不拉播放量、不做三连、不碰投稿接口。
     * 返回 code：0 成功 / -101 未登录 / -111 csrf 校验失败。
     */
    @retrofit2.http.FormUrlEncoded
    @retrofit2.http.POST("x/v2/history/report")
    suspend fun reportHistory(
        @retrofit2.http.Field("aid") aid: Long,
        @retrofit2.http.Field("cid") cid: Long,
        @retrofit2.http.Field("progress") progress: Long,
        @retrofit2.http.Field("platform") platform: String = "pc",
        @retrofit2.http.Field("csrf") csrf: String,
        @retrofit2.http.Header("Referer") referer: String,
    ): BiliCodeResponse
}

/** 只关心 code / message 的接口响应。 */
data class BiliCodeResponse(
    val code: Int = 0,
    val message: String? = null,
)

/** WBI query signer; parameter encoding is shared between signature and request URL. */
object BiliWbi {
    private val mixinOrder = intArrayOf(46,47,18,2,53,8,23,32,15,50,10,31,58,3,45,35,27,43,5,49,33,9,42,19,29,28,14,39,12,38,41,13,37,48,7,16,24,55,40,61,26,17,0,1,60,51,30,4,22,25,54,21,56,59,6,63,57,62,11,36,20,34,44,52)
    fun key(url: String?): String = url?.substringBefore('?')?.substringAfterLast('/')?.substringBefore('.') ?: ""
    private fun encode(value: String) = URLEncoder.encode(value.filterNot { it in "!'()*" }, "UTF-8").replace("+", "%20")
    fun signedQuery(params: List<Pair<String, String>>, img: String, sub: String): String {
        val raw = img + sub
        val mix = buildString {
            mixinOrder.forEach { index ->
                raw.getOrNull(index)?.let(::append)
            }
        }.take(32)
        val sorted = params.filterNot { it.first == "wts" || it.first == "w_rid" }.sortedBy { it.first }
        val wts = System.currentTimeMillis() / 1000
        val payload = (sorted + ("wts" to wts.toString())).joinToString("&") { "${encode(it.first)}=${encode(it.second)}" }
        val digest = MessageDigest.getInstance("MD5").digest((payload + mix).toByteArray()).joinToString("") { "%02x".format(it) }
        return "$payload&w_rid=$digest"
    }
}

fun BiliArchive.asTrack(): BiliTrack? {
    val bv = bvid?.takeIf(String::isNotBlank) ?: return null
    val safeTitle = title?.replace(Regex("</?em[^>]*>"), "")?.let { android.text.Html.fromHtml(it, android.text.Html.FROM_HTML_MODE_LEGACY).toString() }.orEmpty()
    return BiliTrack(
        aid = aid,
        bvid = bv,
        cid = cid,
        title = safeTitle,
        uploader = owner?.name?.takeIf { it.isNotBlank() } ?: author.orEmpty(),
        cover = pic?.toHttps().orEmpty(),
        durationMs = duration * 1000L,
        playCount = stat?.view ?: play,
        uploaderMid = owner?.mid?.takeIf { it > 0L } ?: mid,
        publishedAtEpochSeconds = pubdate,
    )
}
fun BiliViewData.asTrack(): BiliTrack = BiliTrack(aid, bvid.orEmpty(), cid, title.orEmpty(), owner?.name.orEmpty(), pic?.toHttps().orEmpty(), duration * 1000L, uploaderMid = owner?.mid ?: 0L)
private fun String?.toHttps(): String = when { this == null -> ""; startsWith("//") -> "https:$this"; startsWith("http://") -> "https://${substringAfter("http://")}"; else -> this }

/**
 * B 站返回的标题带 HTML 实体，搜索时还会用 `<em class="keyword">` 标出命中词。
 * 两种都要还原成纯文本：只看 `&` 会漏掉标签（标签里没有 `&`），
 * 高亮由客户端按关键词自己画，不需要保留这对标签。
 */
fun String.decodeBiliText(): String = if ('&' !in this && '<' !in this) this else runCatching {
    android.text.Html.fromHtml(this, android.text.Html.FROM_HTML_MODE_LEGACY).toString()
}.getOrDefault(this)

fun secureBiliUrl(raw: String): String = when {
    raw.startsWith("//") -> "https:$raw"
    raw.startsWith("http://") -> "https://${raw.substringAfter("http://")}" 
    else -> raw
}

fun BiliTrack.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(mediaId)
    .setUri(mediaId)
    .setMimeType("audio/mp4")
    .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(uploader).setAlbumTitle("哔哩哔哩").setArtworkUri(Uri.parse(cover)).setExtras(Bundle().apply { putString("bili_bvid", bvid); putLong("bili_cid", cid); putLong("bili_aid", aid); putLong("bili_duration", durationMs); uploaderMid.takeIf { it > 0L }?.let { putLong(BILI_EXTRA_UPLOADER_MID, it) } }).build())
    .build()

fun BiliTrack.toMeloxQueueItem(playbackMode: PlaybackMode = PlaybackMode.ORDER, sourceOrder: Double = 0.0): PlaybackQueueItem {
    // 登记 UP 主，供播放页点击名字跳转。
    BiliUploaderMids.register(mediaId, uploaderMid)
    return PlaybackQueueItem(
        mediaId = mediaId,
        trackId = aid,
        contentUri = mediaId,
        title = title,
        artist = uploader,
        album = "哔哩哔哩",
        durationMs = durationMs,
        dateModifiedEpochSeconds = 0L,
        fileSizeBytes = 0L,
        sourceOrder = sourceOrder,
        playbackMode = playbackMode,
        artworkUri = cover.takeIf { it.isNotBlank() },
        uploaderMid = uploaderMid.takeIf { it > 0L },
        partGroupKey = partGroupKey,
        partGroupTitle = videoTitle,
    )
}

fun PlaybackQueueItem.toBiliMediaItem(artworkUri: String? = null): MediaItem {
    val cover = artworkUri?.takeIf { it.isNotBlank() } ?: this.artworkUri?.takeIf { it.isNotBlank() }
    // 登记封面地址，供 UI 层按 mediaId 找回网络封面。
    BiliArtworkUrls.register(contentUri, cover)
    // 从快照恢复时也把 UP 主 mid 补登记，播放页点名字仍能进主页。
    uploaderMid?.let { BiliUploaderMids.register(contentUri, it) }
    return MediaItem.Builder()
        .setMediaId(mediaId)
        .setUri(contentUri)
        // 不写死 mimeType：B 站可能下发 audio/mp4，也可能是 FLAC 或混流 video/mp4。
        // 写死会让提取器直接选错，表现为「无法播放」。交给提取器按内容嗅探。
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                // 与 MeiloB 一致：把封面地址交给播放器元数据，由播放服务下载成 artworkData。
                .apply {
                    cover?.let { setArtworkUri(Uri.parse(it)) }
                }
                .setExtras(Bundle().apply {
                    putString("bili_bvid", "")
                    putLong("bili_aid", trackId ?: 0L)
                    putLong("bili_duration", durationMs)
                    // 带上 UP 主 mid：队列反投影回 PlaybackQueueItem 时才能还原。
                    uploaderMid?.takeIf { it > 0L }?.let { putLong(BILI_EXTRA_UPLOADER_MID, it) }
                    partGroupKey?.let { putString(EXTRA_PART_GROUP_KEY, it) }
                    partGroupTitle?.let { putString(EXTRA_PART_GROUP_TITLE, it) }
                })
                .build(),
        )
        .build()
}
