package com.smalljelly.melob.rear;

/**
 * Shell-side privileged bridge for projecting the app to Xiaomi's rear display (display 1).
 * Runs inside a Shizuku UserService process; see [RearDisplayUserService].
 */
interface IRearDisplayService {
    void destroy() = 16777114;

    /** Moves the root task that owns [taskId] to [displayId] (0 = main, 1 = rear). */
    boolean moveTaskToDisplay(int taskId, int displayId) = 1;

    /** Returns the display id currently hosting [taskId], or -1 when unknown. */
    int getTaskDisplayId(int taskId) = 2;

    /** Injects KEYCODE_WAKEUP on [displayId] so the rear panel turns on. */
    boolean wakeDisplay(int displayId) = 3;

    /** Holds (or releases) a rear-display-group bright wake lock owned by [owner]. */
    boolean setRearScreenWakeLock(IBinder owner, boolean enabled) = 4;

    /** 1 = rear display interactive, 0 = off, -1 = unavailable. */
    int getRearInteractiveState() = 5;

    /** Finds the task id of [packageName] from the root-task snapshot, or -1 when absent. */
    int getTaskIdByPackage(String packageName) = 6;

    /**
     * Launches [component] (pkg/class) on [displayId], reusing and focusing an existing
     * task when present. Falls back to launch-then-move when direct rear launch is rejected.
     */
    boolean launchActivityOnDisplay(String component, int displayId) = 7;

    /** Best-effort: brings Xiaomi's rear launcher back to display 1 after our page exits. */
    boolean restoreRearLauncher() = 8;

    /**
     * 占用背屏期间临时禁用小米背屏桌面（仅当它位于 display 1 顶层时 force-stop），
     * 避免正面熄屏后系统把背屏桌面顶回前台盖住我们的页面。
     */
    boolean disableSubScreenLauncher() = 9;

    /** 返回 [displayId] 顶层任务的分量名（pkg/class），无任务时返回 null。 */
    String getForegroundComponentOnDisplay(int displayId) = 10;
}
