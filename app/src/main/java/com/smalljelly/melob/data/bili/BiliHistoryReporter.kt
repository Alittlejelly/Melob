package com.smalljelly.melob.data.bili

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * 一次播放进度采样。
 *
 * 只有「正在播放 + 条目是 B 站视频」时才会递进来；解析不出 aid/cid 的条目调用方直接跳过。
 */
data class BiliHistorySample(
    val aid: Long,
    val cid: Long,
    val durationMs: Long,
    val positionMs: Long,
)

/** 上报链路状态，供界面展示「上次同步」。 */
data class BiliHistorySyncState(
    val lastSyncedAtEpochMs: Long = 0L,
    val lastAid: Long = 0L,
    val lastProgressSeconds: Long = 0L,
    val lastError: String? = null,
)

/**
 * 上报所需的两个能力，抽成接口以便脱离 Android 环境测试节流逻辑。
 */
interface BiliHistoryGateway {
    /** 当前登录态的 csrf（bili_jct）；未登录返回空串。 */
    suspend fun csrfToken(): String

    /** 发一次上报，返回接口 code；网络层失败请抛异常。 */
    suspend fun report(
        aid: Long,
        cid: Long,
        progressSeconds: Long,
        csrf: String,
        referer: String,
    ): Int
}

/**
 * 把本地播放进度写进 B 站观看历史。
 *
 * 几个刻意的设计（别随手改）：
 * - **只写不读**：不拉播放量、不做三连、不碰投稿接口，越界容易被判刷量；
 * - **节流全在这里**：调用方只管把进度样本递进来，什么时候真的发由本类决定；
 * - **先占位再发**：时间戳在发请求之前就写进节流表，断网时不会每个采样点都重试；
 * - **整体可降级**：任何异常只影响上报，绝不影响播放主流程；
 * - **不按天去重**：接口回 0 才算真的记上，按天去重会把一次失败锁死一整天。
 */
class BiliHistoryReporter(
    private val gateway: BiliHistoryGateway,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
    /** -101 / -111 时回调：清登录态并提示重新扫码。 */
    private val onAuthInvalid: () -> Unit = {},
) {
    private val mutableState = MutableStateFlow(BiliHistorySyncState())
    val state: StateFlow<BiliHistorySyncState> = mutableState.asStateFlow()

    /** csrf（bili_jct）只在内存里留一份，登录态变化时清空重取。 */
    @Volatile
    private var csrfToken: String = ""

    /** aid → 上次发请求的时间戳 / 上次成功上报的进度（秒）。 */
    private val sentAt = ConcurrentHashMap<Long, Long>()
    private val reportedProgress = ConcurrentHashMap<Long, Long>()

    private val inFlight = AtomicBoolean(false)

    /**
     * 凭据被服务端判定失效（-101 / -111）。
     * 置位后彻底停发，直到重新登录调用 [resetAuth] —— 否则在登录态被清掉之前
     * 每个采样点都会再撞一次 -101。
     */
    private val authInvalid = AtomicBoolean(false)

    /**
     * 只清凭据缓存，不动「凭据已判定失效」这个闸门。
     *
     * 退出登录（包括 -101 触发的自动退出）走这里：清掉 csrf，但保持停发，
     * 免得退出流程里被清掉的闸门又放行一批注定失败的请求。
     */
    fun clearCredentials() {
        csrfToken = ""
    }

    /** 登录成功后调用：重新读 Cookie，并解除 -101 / -111 的停发闸门。 */
    fun resetAuth() {
        csrfToken = ""
        authInvalid.set(false)
    }

    /**
     * 递一个进度样本。内部做完全部节流，调用方可以按播放器进度回调的节奏无脑调用。
     *
     * @return 真正发出了请求时返回该请求的 Job（便于测试等待），被节流吞掉时返回 null。
     */
    suspend fun report(sample: BiliHistorySample): Job? {
        if (authInvalid.get()) return null
        if (sample.aid <= 0L || sample.cid <= 0L) return null
        // 判据和上报都用 clamp 后的值：否则本地时长小于稿件时长时，
        // 上报值恒等于时长，而「进度差」随播放继续增大，退化成每 15s 发一次相同进度。
        val progress = clampProgress((sample.positionMs / 1000L).coerceAtLeast(0L), sample.durationMs)
        // 「点开又切走」不留脏记录。
        if (progress < MIN_PROGRESS_SECONDS) return null

        val csrf = if (csrfToken.isBlank()) {
            // 读 Cookie 可能落到 DataStore 的磁盘读，必须离开调用方线程（播放进度回调在 Main）。
            withContext(ioDispatcher) {
                runCatching { gateway.csrfToken() }.getOrDefault("")
            }.also { csrfToken = it }
        } else {
            csrfToken
        }
        // 未登录：一个请求都不发。
        if (csrf.isBlank()) return null

        val aid = sample.aid
        val now = clock()
        val previousSentAt = sentAt[aid]
        if (previousSentAt != null && now - previousSentAt < MIN_INTERVAL_MILLIS) return null
        val previousProgress = reportedProgress[aid]
        if (previousProgress != null && abs(progress - previousProgress) < MIN_DELTA_SECONDS) return null
        // 已有请求在飞：新采样直接丢，不排队。
        if (!inFlight.compareAndSet(false, true)) return null

        // 先剪枝再占位：否则刚写进去的条目会被剪枝一起清掉，等于这次节流失效。
        pruneIfNeeded(now)
        // 先占位再发：失败也不在下个采样点立刻重试。
        sentAt[aid] = now

        val cid = sample.cid
        val job = scope.launch(ioDispatcher) {
            try {
                val code = gateway.report(
                    aid = aid,
                    cid = cid,
                    progressSeconds = progress,
                    csrf = csrf,
                    referer = "https://www.bilibili.com/video/av$aid",
                )
                when (code) {
                    0 -> {
                        reportedProgress[aid] = progress
                        mutableState.value = BiliHistorySyncState(
                            lastSyncedAtEpochMs = clock(),
                            lastAid = aid,
                            lastProgressSeconds = progress,
                            lastError = null,
                        )
                    }
                    CODE_NOT_LOGGED_IN, CODE_CSRF_INVALID -> {
                        csrfToken = ""
                        authInvalid.set(true)
                        mutableState.value = mutableState.value.copy(
                            lastError = "登录已失效（$code）",
                        )
                        // 回调本身出错不能影响上报协程的收尾（inFlight 必须被复位）。
                        try {
                            onAuthInvalid()
                        } catch (_: Throwable) {
                        }
                    }
                    else -> {
                        mutableState.value = mutableState.value.copy(
                            lastError = "上报失败($code)",
                        )
                    }
                }
            } catch (throwable: Throwable) {
                if (throwable is kotlinx.coroutines.CancellationException) throw throwable
                // 断网、超时等：只记文案，不打扰用户，也不再重试。
                mutableState.value = mutableState.value.copy(
                    lastError = "上报失败(${throwable.javaClass.simpleName})",
                )
            }
        }
        // 协程被取消时（ViewModel 已 clear）函数体不会执行，finally 也就不会跑：
        // 用 invokeOnCompletion 保证 in-flight 标志一定复位，否则此后所有上报静默失效。
        job.invokeOnCompletion { inFlight.set(false) }
        return job
    }

    /** 进度不能超过稿件时长，避免本地时长与稿件不一致时报出越界值。 */
    private fun clampProgress(progressSeconds: Long, durationMs: Long): Long {
        if (durationMs <= 0L) return progressSeconds
        return progressSeconds.coerceAtMost(durationMs / 1000L)
    }

    /** 节流表只按播过的视频条数增长，做个上限免得长会话里无限膨胀。 */
    private fun pruneIfNeeded(now: Long) {
        if (sentAt.size <= MAX_TRACKED_VIDEOS) return
        sentAt.entries.removeAll { now - it.value > TRACKED_RETENTION_MILLIS }
        reportedProgress.keys.retainAll(sentAt.keys)
        if (sentAt.size > MAX_TRACKED_VIDEOS) {
            // 还是超量就整表清掉：节流表是纯优化数据，丢了最多多发一次。
            sentAt.clear()
            reportedProgress.clear()
        }
    }

    private companion object {
        const val CODE_NOT_LOGGED_IN = -101
        const val CODE_CSRF_INVALID = -111

        /** 进度小于该值不上报。 */
        const val MIN_PROGRESS_SECONDS = 5L

        /** 同一视频最小上报间隔。 */
        const val MIN_INTERVAL_MILLIS = 15_000L

        /** 与上次成功上报的进度差小于该值不上报（含往回拖）。 */
        const val MIN_DELTA_SECONDS = 10L

        const val MAX_TRACKED_VIDEOS = 64
        const val TRACKED_RETENTION_MILLIS = 30 * 60 * 1000L
    }
}
