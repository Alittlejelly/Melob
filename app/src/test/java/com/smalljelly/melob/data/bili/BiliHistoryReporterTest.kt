package com.smalljelly.melob.data.bili

import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 观看历史上报的节流规则。
 *
 * 这些规则是「不把账号打成刷量」的关键，改动任何阈值都要同步改这里。
 */
class BiliHistoryReporterTest {
    private class FakeGateway(
        private val csrf: String = "csrf-token",
        private val code: Int = 0,
    ) : BiliHistoryGateway {
        val reported = CopyOnWriteArrayList<Triple<Long, Long, Long>>()
        var attempts = 0
        var throwOnReport: Throwable? = null

        override suspend fun csrfToken(): String = csrf

        override suspend fun report(
            aid: Long,
            cid: Long,
            progressSeconds: Long,
            csrf: String,
            referer: String,
        ): Int {
            attempts++
            throwOnReport?.let { throw it }
            reported += Triple(aid, cid, progressSeconds)
            return code
        }
    }

    private var now = 1_000_000L

    private fun reporter(
        gateway: FakeGateway,
        onAuthInvalid: () -> Unit = {},
    ): BiliHistoryReporter = BiliHistoryReporter(
        gateway = gateway,
        scope = CoroutineScope(Dispatchers.Unconfined),
        ioDispatcher = Dispatchers.Unconfined,
        clock = { now },
        onAuthInvalid = onAuthInvalid,
    )

    private fun sample(
        aid: Long = 7L,
        cid: Long = 70L,
        durationMs: Long = 300_000L,
        positionMs: Long = 30_000L,
    ) = BiliHistorySample(aid = aid, cid = cid, durationMs = durationMs, positionMs = positionMs)

    /** Unconfined 调度器下任务会跑到结束，join 是幂等的。 */
    private suspend fun await(job: Job?) {
        job?.join()
    }

    @Test
    fun skipsSamplesBeforeFiveSeconds() = runBlocking {
        val gateway = FakeGateway()
        val reporter = reporter(gateway)
        assertNull(reporter.report(sample(positionMs = 4_999L)))
        assertTrue(gateway.reported.isEmpty())
    }

    @Test
    fun skipsEntriesWithoutAidOrCid() = runBlocking {
        val gateway = FakeGateway()
        val reporter = reporter(gateway)
        assertNull(reporter.report(sample(aid = 0L)))
        assertNull(reporter.report(sample(cid = 0L)))
        assertTrue(gateway.reported.isEmpty())
    }

    @Test
    fun doesNotReportWithoutLogin() = runBlocking {
        val gateway = FakeGateway(csrf = "")
        val reporter = reporter(gateway)
        assertNull(reporter.report(sample()))
        assertTrue(gateway.reported.isEmpty())
    }

    @Test
    fun reportsOnceThenThrottlesWithinFifteenSeconds() = runBlocking {
        val gateway = FakeGateway()
        val reporter = reporter(gateway)

        await(reporter.report(sample(positionMs = 30_000L)))
        assertEquals(1, gateway.reported.size)

        // 进度涨了，但距上次请求不足 15s：仍然不发。
        now += 10_000L
        assertNull(reporter.report(sample(positionMs = 60_000L)))

        now += 6_000L
        await(reporter.report(sample(positionMs = 76_000L)))
        assertEquals(2, gateway.reported.size)
    }

    @Test
    fun skipsWhenProgressDidNotAdvanceEnough() = runBlocking {
        val gateway = FakeGateway()
        val reporter = reporter(gateway)

        await(reporter.report(sample(positionMs = 30_000L)))
        assertEquals(1, gateway.reported.size)

        // 时间够了，但进度只走了 5s：不发。
        now += 60_000L
        assertNull(reporter.report(sample(positionMs = 35_000L)))
        // 往回拖 5s 同样不发。
        now += 60_000L
        assertNull(reporter.report(sample(positionMs = 25_000L)))
        assertEquals(1, gateway.reported.size)

        // 差值到 10s 及以上才放行。
        now += 60_000L
        await(reporter.report(sample(positionMs = 45_000L)))
        assertEquals(2, gateway.reported.size)
    }

    @Test
    fun clampsProgressToVideoDuration() = runBlocking {
        val gateway = FakeGateway()
        val reporter = reporter(gateway)
        await(reporter.report(sample(durationMs = 60_000L, positionMs = 120_000L)))
        assertEquals(60L, gateway.reported.single().third)
    }

    @Test
    fun keepsThrottleAfterFailureSoItDoesNotRetryEveryTick() = runBlocking {
        val gateway = FakeGateway()
        gateway.throwOnReport = IllegalStateException("offline")
        val reporter = reporter(gateway)

        await(reporter.report(sample(positionMs = 30_000L)))
        assertEquals(1, gateway.attempts)
        assertEquals("上报失败(IllegalStateException)", reporter.state.value.lastError)

        // 下个采样点（1s 后）不再重试。
        now += 1_000L
        assertNull(reporter.report(sample(positionMs = 31_000L)))
        assertEquals(1, gateway.attempts)
    }

    @Test
    fun clearsLoginStateOnUnauthorizedResponse() = runBlocking {
        var authInvalidCalls = 0
        val gateway = FakeGateway(code = -101)
        val reporter = reporter(gateway, onAuthInvalid = { authInvalidCalls++ })

        await(reporter.report(sample()))
        assertEquals(1, gateway.attempts)
        assertEquals(1, authInvalidCalls)
        assertEquals("登录已失效（-101）", reporter.state.value.lastError)

        // 清掉 csrf 之后不再发请求，也不会每 tick 重复回调。
        now += 60_000L
        assertNull(reporter.report(sample(positionMs = 60_000L)))
        assertEquals(1, gateway.attempts)
        assertEquals(1, authInvalidCalls)

        // 重新登录后重新开始（cookie 里又有 csrf 了）。
        reporter.resetAuth()
        await(reporter.report(sample(aid = 8L, cid = 80L)))
        assertEquals(2, gateway.attempts)
    }

    @Test
    fun tracksSeparateVideosIndependently() = runBlocking {
        val gateway = FakeGateway()
        val reporter = reporter(gateway)

        await(reporter.report(sample(aid = 1L, cid = 10L)))
        await(reporter.report(sample(aid = 2L, cid = 20L)))
        assertEquals(2, gateway.reported.size)

        // 回到第一条视频：仍在 15s 内，按该视频自己的节流表被拦下。
        assertNull(reporter.report(sample(aid = 1L, cid = 10L, positionMs = 90_000L)))
        assertEquals(2, gateway.reported.size)
    }
}
