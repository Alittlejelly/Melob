package com.smalljelly.melob.rear

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import com.smalljelly.melob.R
import com.smalljelly.melob.ui.rear.RearScreenActivity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import rikka.shizuku.Shizuku

/**
 * Client for projecting Melox onto Xiaomi's rear display through Shizuku.
 *
 * Mirrors RearCharge's architecture: [RearDisplayUserService] runs in a shell-uid
 * UserService process and exposes [IRearDisplayService]; this object owns the Shizuku
 * permission flow, a single bound connection, and the foreground-facing actions.
 * All blocking IPC happens on [ioExecutor]; state is published on the main thread.
 */
object RearScreenProjection {
    private const val TAG = "MeloxRearProjection"
    private const val SERVICE_TIMEOUT_MS = 5_000L
    private const val PREFS_NAME = "rear_screen"
    private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    private const val PERMISSION_REQUEST_CODE = 0
    private const val REAR_DISPLAY_ID = 1
    private const val REAR_LAUNCHER_PACKAGE = "com.xiaomi.subscreencenter"
    private const val WAKE_CHECK_INTERVAL_MS = 15_000L
    private const val WAKE_RETRY_INTERVAL_MS = 15_000L

    data class State(
        val shizukuRunning: Boolean = false,
        val permissionGranted: Boolean = false,
        val serviceConnected: Boolean = false,
        val busy: Boolean = false,
        val projectedToRear: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** One-shot string resource ids that callers may surface as toasts. */
    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val initialized = AtomicBoolean(false)
    private val wakeLockOwner = Binder()
    private val serviceLock = Object()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var service: IRearDisplayService? = null

    @Volatile
    private var connection: ServiceConnection? = null

    @Volatile
    private var projectedToRear = false

    @Volatile
    private var projectedComponent: String? = null

    /** 熄屏事件后的短暂重聚焦窗口：期间反复唤醒并重新聚焦背屏页，防止系统切回背屏桌面。 */
    @Volatile
    private var wakeKickDeadline = 0L

    private var prefs: android.content.SharedPreferences? = null

    /** Reused for bind and unbind; Shizuku keys connections by this args instance. */
    private var cachedServiceArgs: Shizuku.UserServiceArgs? = null

    @Volatile
    private var wakeLockHeld = false
    private var wakeGuardActive = false
    private var nextLockAttemptAt = 0L
    private var nextWakeAt = 0L
    private var wakeFailures = 0

    /** Keeps display 1 awake when the phone's main screen turns off (mirrors RearCharge). */
    private val rearSleepReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!projectedToRear || !keepScreenOn) return
            // Some firmware flips the power group / subscreen launcher slightly after the broadcast.
            wakeKickDeadline = SystemClock.elapsedRealtime() + 5_000L
            listOf(50L, 300L, 700L, 1_500L, 3_000L, 5_000L).forEach { delayMs ->
                mainHandler.postDelayed(rearWakeKick, delayMs)
            }
        }
    }

    private val rearWakeKick = Runnable {
        if (projectedToRear && keepScreenOn) checkRearPower()
    }

    private val rearWakeTick = object : Runnable {
        override fun run() {
            if (!projectedToRear || !keepScreenOn) return
            checkRearPower()
            mainHandler.postDelayed(this, WAKE_CHECK_INTERVAL_MS)
        }
    }

    private val rearDisplayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            if (displayId == REAR_DISPLAY_ID) rearWakeKick.run()
        }

        override fun onDisplayRemoved(displayId: Int) {
            if (displayId == REAR_DISPLAY_ID) rearWakeKick.run()
        }

        override fun onDisplayChanged(displayId: Int) {
            if (displayId == REAR_DISPLAY_ID) rearWakeKick.run()
        }
    }

    private fun startRearWakeGuard() {
        if (wakeGuardActive) return
        wakeGuardActive = true
        wakeFailures = 0
        nextLockAttemptAt = 0L
        nextWakeAt = 0L
        wakeKickDeadline = 0L
        val context = appContext
        if (context != null) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_DREAMING_STARTED)
            }
            runCatching {
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    context.registerReceiver(rearSleepReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    context.registerReceiver(rearSleepReceiver, filter)
                }
            }.onFailure { Log.w(TAG, "Rear sleep receiver registration failed", it) }
            runCatching {
                context.getSystemService(DisplayManager::class.java)
                    ?.registerDisplayListener(rearDisplayListener, mainHandler)
            }.onFailure { Log.w(TAG, "Rear display listener registration failed", it) }
        }
        mainHandler.removeCallbacks(rearWakeTick)
        mainHandler.postDelayed(rearWakeTick, WAKE_CHECK_INTERVAL_MS)
        checkRearPower()
    }

    private fun stopRearWakeGuard() {
        wakeKickDeadline = 0L
        if (!wakeGuardActive) return
        wakeGuardActive = false
        mainHandler.removeCallbacks(rearWakeTick)
        mainHandler.removeCallbacks(rearWakeKick)
        val context = appContext
        if (context != null) {
            runCatching { context.unregisterReceiver(rearSleepReceiver) }
            runCatching {
                context.getSystemService(DisplayManager::class.java)
                    ?.unregisterDisplayListener(rearDisplayListener)
            }
        }
    }

    /**
     * Re-checks display 1's power state from [ioExecutor]. A bright wake lock alone
     * cannot turn a sleeping panel back on, so we also inject KEYCODE_WAKEUP on the
     * rear display; this is what keeps the rear page alive after the main screen sleeps.
     */
    private fun checkRearPower() {
        if (!projectedToRear || !keepScreenOn) return
        ioExecutor.execute {
            if (!projectedToRear || !keepScreenOn) return@execute
            val bridge = service ?: return@execute
            val now = SystemClock.elapsedRealtime()
            val inSleepKickWindow = wakeKickDeadline > 0L && now <= wakeKickDeadline
            if (inSleepKickWindow) {
                // Re-apply quickly: a lock/wake attempt may have raced the power transition.
                nextLockAttemptAt = 0L
                nextWakeAt = 0L
            }
            if (!wakeLockHeld && now >= nextLockAttemptAt) {
                val held = runCatching {
                    bridge.setRearScreenWakeLock(wakeLockOwner, true)
                }.getOrDefault(false)
                wakeLockHeld = held
                if (held) {
                    runCatching { bridge.wakeDisplay(REAR_DISPLAY_ID) }
                    nextWakeAt = now + 1000L
                } else {
                    Log.w(TAG, "Rear-only screen wake lock unavailable")
                }
                nextLockAttemptAt = now + WAKE_RETRY_INTERVAL_MS
            }
            val interactive = runCatching { bridge.getRearInteractiveState() }.getOrDefault(-1)
            val display = appContext?.getSystemService(DisplayManager::class.java)
                ?.getDisplay(REAR_DISPLAY_ID)
            val rearAsleep = interactive == 0 ||
                (interactive < 0 && (display == null || display.state != Display.STATE_ON))
            // Even when the rear-only wake lock is unavailable, still try KEYCODE_WAKEUP:
            // it is harmless and is the only way to relight a panel the system just slept.
            if (rearAsleep && now >= nextWakeAt) {
                val accepted = runCatching { bridge.wakeDisplay(REAR_DISPLAY_ID) }.getOrDefault(false)
                wakeFailures = if (accepted) 0 else minOf(wakeFailures + 1, 5)
                nextWakeAt = now + minOf(30_000L, 1000L shl wakeFailures)
            }
            // 正面熄屏/锁屏时 HyperOS 会把背屏桌面顶回 display 1 前台（或回收背屏页面）。
            // 参考 RearCharge：占用背屏期间 force-stop 背屏桌面，并在它出现时重新聚焦我们的页面。
            projectedComponent?.let { component ->
                val top = runCatching { bridge.getForegroundComponentOnDisplay(REAR_DISPLAY_ID) }
                    .getOrNull()
                val launcherOnTop = top != null &&
                    top.substringBefore('/') == REAR_LAUNCHER_PACKAGE
                val oursOnTop = top != null && top.equals(component, ignoreCase = true)
                if (launcherOnTop) {
                    runCatching { bridge.disableSubScreenLauncher() }
                    runCatching { bridge.launchActivityOnDisplay(component, REAR_DISPLAY_ID) }
                } else if (!oursOnTop && inSleepKickWindow) {
                    // 背屏页被系统回收或暂时不可见：熄屏窗口内重新拉起/聚焦。
                    runCatching { bridge.launchActivityOnDisplay(component, REAR_DISPLAY_ID) }
                }
            }
        }
    }

    private fun serviceArgs(): Shizuku.UserServiceArgs? {
        cachedServiceArgs?.let { return it }
        val context = appContext ?: return null
        val component = ComponentName(context.packageName, RearDisplayUserService::class.java.name)
        val created = Shizuku.UserServiceArgs(component)
            .tag("melox-rear-display")
            .daemon(false)
            .processNameSuffix("rear_display")
            .debuggable(false)
            .version(1)
        cachedServiceArgs = created
        return created
    }

    /** Whether the rear panel should stay awake while Melox is projected there. */
    var keepScreenOn: Boolean
        get() = prefs?.getBoolean(KEY_KEEP_SCREEN_ON, true) ?: true
        set(value) {
            prefs?.edit()?.putBoolean(KEY_KEEP_SCREEN_ON, value)?.apply()
            if (!value) {
                stopRearWakeGuard()
                wakeLockHeld = false
                nextLockAttemptAt = 0L
                val current = service
                if (current != null) {
                    ioExecutor.execute {
                        runCatching { current.setRearScreenWakeLock(wakeLockOwner, false) }
                    }
                }
            } else if (projectedToRear) {
                mainHandler.post {
                    startRearWakeGuard()
                    val current = service
                    if (current != null) {
                        ioExecutor.execute {
                            if (runCatching { current.setRearScreenWakeLock(wakeLockOwner, true) }.getOrDefault(false)) {
                                wakeLockHeld = true
                                runCatching { current.wakeDisplay(REAR_DISPLAY_ID) }
                            }
                        }
                    }
                }
            }
        }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        mainHandler.post { refreshShizukuState() }
    }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        mainHandler.post { refreshShizukuState() }
    }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        mainHandler.post { refreshShizukuState() }
    }

    private val connectionWrapper = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val connected = IRearDisplayService.Stub.asInterface(binder)
            synchronized(serviceLock) {
                service = connected
                serviceLock.notifyAll()
            }
            _state.update { it.copy(serviceConnected = true) }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            synchronized(serviceLock) {
                service = null
            }
            _state.update { it.copy(serviceConnected = false) }
        }
    }

    /** Idempotently registers Shizuku listeners; call from Application.onCreate. */
    fun initialize(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val application = context.applicationContext
        appContext = application
        prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
        }.onFailure { Log.w(TAG, "Shizuku listener registration failed", it) }
        refreshShizukuState()
    }

    private fun refreshShizukuState() {
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val granted = running && runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        _state.update { it.copy(shizukuRunning = running, permissionGranted = granted) }
        if (granted) ensureBound() else detachService()
    }

    private fun ensureBound() {
        if (connection != null) return
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) return
        val args = serviceArgs() ?: return
        val client = connectionWrapper
        connection = client
        try {
            Shizuku.bindUserService(args, client)
        } catch (error: Throwable) {
            Log.w(TAG, "Shizuku bindUserService failed", error)
            connection = null
        }
    }

    private fun detachService() {
        val client = connection ?: return
        connection = null
        synchronized(serviceLock) {
            service = null
            serviceLock.notifyAll()
        }
        _state.update { it.copy(serviceConnected = false) }
        val args = cachedServiceArgs
        if (args != null) {
            runCatching { Shizuku.unbindUserService(args, client, true) }
                .onFailure { Log.w(TAG, "Shizuku unbind failed", it) }
        }
    }

    /** Requests Shizuku permission; safe to call from settings when not granted yet. */
    fun requestPermission() {
        val current = _state.value
        if (!current.shizukuRunning) {
            emitMessage(R.string.rear_screen_shizuku_not_running)
            return
        }
        if (!current.permissionGranted) {
            runCatching { Shizuku.requestPermission(PERMISSION_REQUEST_CODE) }
                .onFailure { Log.w(TAG, "Shizuku requestPermission failed", it) }
        }
    }

    /**
     * Opens the dedicated rear Activity on display 1.
     *
     * Unlike moving the app's main task, this keeps the main screen untouched:
     * the rear panel only hosts [RearScreenActivity] (rear player + lyrics) while
     * both activities share the same process-level ViewModel.
     */
    fun projectToRear() {
        if (_state.value.busy) return
        val context = appContext ?: return
        val component = ComponentName(
            context.packageName,
            RearScreenActivity::class.java.name,
        ).flattenToString()
        projectedComponent = component
        runCatching {
            context.startForegroundService(Intent(context, RearProjectionService::class.java))
        }.onFailure { Log.w(TAG, "Projection foreground service start failed", it) }
        _state.update { it.copy(busy = true) }
        ioExecutor.execute {
            try {
                val bridge = awaitService()
                if (bridge == null) {
                    stopProjectionForegroundService()
                    emitMessage(R.string.rear_screen_service_unavailable)
                    return@execute
                }
                // 先压制小米背屏桌面，避免它稍后在正面熄屏时重新抢占背屏。
                runCatching { bridge.disableSubScreenLauncher() }
                if (!bridge.launchActivityOnDisplay(component, REAR_DISPLAY_ID)) {
                    stopProjectionForegroundService()
                    emitMessage(R.string.rear_screen_project_failed)
                    return@execute
                }
                // 部分系统版本会立刻重启背屏桌面并盖住刚启动的页面，这里再压制并重新聚焦一次。
                val top = runCatching { bridge.getForegroundComponentOnDisplay(REAR_DISPLAY_ID) }
                    .getOrNull()
                if (top != null && top.substringBefore('/') == REAR_LAUNCHER_PACKAGE) {
                    runCatching { bridge.disableSubScreenLauncher() }
                    runCatching { bridge.launchActivityOnDisplay(component, REAR_DISPLAY_ID) }
                }
                projectedToRear = true
                mainHandler.post {
                    _state.update { it.copy(projectedToRear = true) }
                    if (keepScreenOn) startRearWakeGuard()
                }
                runCatching { bridge.wakeDisplay(REAR_DISPLAY_ID) }
                if (keepScreenOn) {
                    wakeLockHeld = runCatching {
                        bridge.setRearScreenWakeLock(wakeLockOwner, true)
                    }.getOrDefault(false)
                }
                emitMessage(R.string.rear_screen_project_success)
            } catch (error: Throwable) {
                Log.w(TAG, "Projection failed", error)
                stopProjectionForegroundService()
                emitMessage(R.string.rear_screen_project_failed)
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    /** Closes the rear Activity (if running) and restores the rear panel launcher. */
    fun exitRear() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        mainHandler.post {
            if (!RearScreenActivity.finishIfActive()) {
                // Rear Activity is not attached (e.g. process was recreated).
                onRearActivityFinished()
            }
        }
    }

    /**
     * Called from [RearScreenActivity.onDestroy] (or [exitRear] when it is not alive).
     * Releases the rear-only wake lock and brings Xiaomi's rear launcher back.
     */
    fun onRearActivityFinished() {
        projectedToRear = false
        projectedComponent = null
        mainHandler.post {
            stopRearWakeGuard()
            stopProjectionForegroundService()
        }
        wakeLockHeld = false
        nextLockAttemptAt = 0L
        _state.update { it.copy(projectedToRear = false) }
        ioExecutor.execute {
            try {
                val bridge = awaitService() ?: return@execute
                runCatching { bridge.setRearScreenWakeLock(wakeLockOwner, false) }
                runCatching { bridge.restoreRearLauncher() }
            } catch (error: Throwable) {
                Log.w(TAG, "Rear cleanup failed", error)
            } finally {
                mainHandler.post { _state.update { it.copy(busy = false) } }
            }
        }
    }

    /** Backwards-compatible alias: brings playback back to the main screen only. */
    fun returnToMain() = exitRear()

    private fun stopProjectionForegroundService() {
        val context = appContext ?: return
        runCatching { context.stopService(Intent(context, RearProjectionService::class.java)) }
    }

    /** Waits for the UserService connection; runs on [ioExecutor] only. */
    private fun awaitService(): IRearDisplayService? {
        service?.let { return it }
        // Binding must start on the main thread; the worker only waits for the callback.
        mainHandler.post { refreshShizukuState() }
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(SERVICE_TIMEOUT_MS)
        synchronized(serviceLock) {
            while (true) {
                service?.let { return it }
                val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
                if (remainingMs <= 0L) return null
                try {
                    serviceLock.wait(remainingMs.coerceAtMost(500L))
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return null
                }
            }
        }
    }

    private fun emitMessage(resId: Int) {
        mainHandler.post { _messages.tryEmit(resId) }
    }
}
