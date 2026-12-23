package com.smalljelly.melob.rear;

import android.content.ComponentName;
import android.os.Binder;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputEvent;
import android.view.KeyEvent;
import androidx.annotation.Keep;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Shizuku UserService that performs the privileged rear-display operations for Melox.
 *
 * The task-move / wake / wake-lock approach follows MiRearScreenSwitcher / RearCharge:
 * framework signatures are resolved from the running ROM through reflection instead of
 * relying on Binder transaction ordinals, so it survives HyperOS updates.
 */
@Keep
public class RearDisplayUserService extends IRearDisplayService.Stub {
    private static final String TAG = "MeloxRearDisplay";
    private static final int REAR_DISPLAY_ID = 1;
    private static final String REAR_LAUNCHER = "com.xiaomi.subscreencenter";
    private long lastLauncherStop;

    private final Object lock = new Object();
    private Object activityTaskManager;
    private Class<?> activityTaskManagerClass;
    private RearPowerControl rearPower;
    private boolean destroyed;

    @Keep
    public RearDisplayUserService() {
        try {
            activityTaskManagerClass = Class.forName("android.app.IActivityTaskManager");
            IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                    .getMethod("getService", String.class)
                    .invoke(null, "activity_task");
            if (binder != null) {
                activityTaskManager = Class.forName("android.app.IActivityTaskManager$Stub")
                        .getMethod("asInterface", IBinder.class)
                        .invoke(null, binder);
            }
        } catch (Throwable error) {
            Log.w(TAG, "Activity task manager unavailable", error);
        }
        try {
            rearPower = new RearPowerControl();
        } catch (Throwable error) {
            Log.w(TAG, "Rear-only power control unavailable", error);
        }
    }

    @Override
    public void destroy() {
        synchronized (lock) {
            destroyed = true;
            if (rearPower != null) rearPower.close();
            if (rearPower != null) rearPower = null;
        }
        System.exit(0);
    }

    private static final class TaskEntry {
        final int taskId;
        final int rootId;
        final int displayId;
        final int rootChildCount;
        final String packageName;
        final String topComponent;

        TaskEntry(int taskId, int rootId, int displayId, int rootChildCount, String packageName,
                  String topComponent) {
            this.taskId = taskId;
            this.rootId = rootId;
            this.displayId = displayId;
            this.rootChildCount = rootChildCount;
            this.packageName = packageName;
            this.topComponent = topComponent;
        }
    }

    /** Returns every child task found in the root-task snapshot, or null when unavailable. */
    private List<TaskEntry> snapshot() {
        if (activityTaskManager == null || activityTaskManagerClass == null) return null;
        try {
            List<?> roots = (List<?>) activityTaskManagerClass
                    .getMethod("getAllRootTaskInfos")
                    .invoke(activityTaskManager);
            if (roots == null) return null;
            List<TaskEntry> entries = new ArrayList<>();
            for (Object root : roots) {
                Class<?> type = root.getClass();
                int rootId = type.getField("taskId").getInt(root);
                int displayId = type.getField("displayId").getInt(root);
                int[] childIds = (int[]) type.getField("childTaskIds").get(root);
                String[] childNames = (String[]) type.getField("childTaskNames").get(root);
                ComponentName top = (ComponentName) type.getField("topActivity").get(root);
                if (childIds == null || childNames == null || childIds.length != childNames.length) {
                    continue;
                }
                // RootTaskInfo child arrays are bottom-to-top; roots themselves are top-to-bottom.
                for (int i = childIds.length - 1; i >= 0; --i) {
                    ComponentName component = childNames[i] == null
                            ? null : ComponentName.unflattenFromString(childNames[i]);
                    String pkg = i == childIds.length - 1 && top != null
                            ? top.getPackageName()
                            : component == null ? childNames[i] : component.getPackageName();
                    String topComponent = i == childIds.length - 1 && top != null
                            ? top.flattenToString()
                            : component != null ? component.flattenToString() : childNames[i];
                    entries.add(new TaskEntry(childIds[i], rootId, displayId, childIds.length, pkg,
                            topComponent));
                }
            }
            return entries;
        } catch (Throwable error) {
            Log.w(TAG, "Task snapshot failed", error);
            return null;
        }
    }

    private TaskEntry findTask(int taskId) {
        List<TaskEntry> entries = snapshot();
        if (entries == null) return null;
        for (TaskEntry entry : entries) {
            if (entry.taskId == taskId) return entry;
        }
        return null;
    }

    @Override
    public boolean moveTaskToDisplay(int taskId, int displayId) throws RemoteException {
        if (taskId < 0 || displayId < 0) return false;
        synchronized (lock) {
            if (destroyed || activityTaskManager == null) return false;
            TaskEntry before = findTask(taskId);
            if (before == null) return false;
            return moveEntryToDisplay(before, displayId);
        }
    }

    /** Moves a single-task root to [displayId] and confirms the result; caller holds [lock]. */
    private boolean moveEntryToDisplay(TaskEntry before, int displayId) {
        if (before.displayId == displayId) return true;
        // Moving a split-screen root would drag unrelated apps to the rear panel.
        if (before.rootChildCount != 1) {
            Log.w(TAG, "Refusing to move non-single-task root " + before.rootId);
            return false;
        }
        try {
            activityTaskManagerClass
                    .getMethod("moveRootTaskToDisplay", int.class, int.class)
                    .invoke(activityTaskManager, before.rootId, displayId);
        } catch (Throwable error) {
            Log.w(TAG, "moveRootTaskToDisplay rejected", error);
            return false;
        }
        // The move is asynchronous; confirm on the next frames before reporting success.
        for (int attempt = 0; attempt < 10; attempt++) {
            TaskEntry moved = findTask(before.taskId);
            if (moved != null && moved.displayId == displayId) {
                focusTask(before.taskId);
                return true;
            }
            SystemClock.sleep(100L);
        }
        return false;
    }

    private static boolean sameComponent(String expected, String actual) {
        if (expected == null || actual == null) return false;
        if (expected.equals(actual)) return true;
        ComponentName left = ComponentName.unflattenFromString(expected);
        ComponentName right = ComponentName.unflattenFromString(actual);
        return left != null && right != null
                && left.getPackageName().equals(right.getPackageName())
                && left.getClassName().equals(right.getClassName());
    }

    private TaskEntry findTaskByComponent(String component) {
        List<TaskEntry> entries = snapshot();
        if (entries == null) return null;
        for (TaskEntry entry : entries) {
            if (sameComponent(component, entry.topComponent)) return entry;
        }
        return null;
    }

    private TaskEntry waitForTaskByComponent(String component, int attempts) {
        for (int attempt = 0; attempt < attempts; attempt++) {
            TaskEntry entry = findTaskByComponent(component);
            if (entry != null) return entry;
            SystemClock.sleep(100L);
        }
        return null;
    }

    /**
     * Starts [component] on [displayId] without moving any existing task of the app.
     * Mirrors RearCharge: try the direct rear launch first, then fall back to
     * launching on the default display and moving that task to [displayId].
     */
    @Override
    public boolean launchActivityOnDisplay(String component, int displayId) {
        if (component == null || component.isEmpty() || displayId < 0) return false;
        synchronized (lock) {
            if (destroyed) return false;
            wakeDisplay(displayId);
            TaskEntry existing = findTaskByComponent(component);
            if (existing != null) {
                if (existing.displayId == displayId) {
                    focusTask(existing.taskId);
                    return true;
                }
                if (moveEntryToDisplay(existing, displayId)) return true;
            }
            runShell("am", "start", "-W", "--display", String.valueOf(displayId),
                    "-n", component);
            TaskEntry launched = waitForTaskByComponent(component, 8);
            if (launched != null && launched.displayId == displayId) {
                focusTask(launched.taskId);
                return true;
            }
            if (launched == null) {
                // Some OEM builds reject a direct rear launch; start then move instead.
                runShell("am", "start", "-W", "-n", component);
                launched = waitForTaskByComponent(component, 10);
            }
            if (launched == null) return false;
            if (launched.displayId == displayId) {
                focusTask(launched.taskId);
                return true;
            }
            return moveEntryToDisplay(launched, displayId);
        }
    }

    @Override
    public boolean restoreRearLauncher() {
        synchronized (lock) {
            if (destroyed) return false;
            TaskEntry top = topTaskOnDisplay(REAR_DISPLAY_ID);
            if (top != null && !REAR_LAUNCHER.equals(top.packageName)) {
                // Never cover another app that is already showing on the rear panel.
                return true;
            }
        }
        // Best-effort: restore Xiaomi's rear-screen launcher after our activity exits.
        return runShell("am", "start", "--display", String.valueOf(REAR_DISPLAY_ID),
                "-n", REAR_LAUNCHER + "/.SubScreenLauncher");
    }

    /** Topmost task on [displayId], or null when unknown. */
    private TaskEntry topTaskOnDisplay(int displayId) {
        List<TaskEntry> entries = snapshot();
        if (entries == null) return null;
        for (TaskEntry entry : entries) {
            if (entry.displayId == displayId) return entry;
        }
        return null;
    }

    @Override
    public String getForegroundComponentOnDisplay(int displayId) {
        synchronized (lock) {
            if (destroyed) return null;
            TaskEntry top = topTaskOnDisplay(displayId);
            return top == null ? null : top.topComponent;
        }
    }

    @Override
    public boolean disableSubScreenLauncher() {
        synchronized (lock) {
            if (destroyed) return false;
            TaskEntry top = topTaskOnDisplay(REAR_DISPLAY_ID);
            if (top == null || !REAR_LAUNCHER.equals(top.packageName)) return true;
            long now = SystemClock.elapsedRealtime();
            if (lastLauncherStop != 0 && now - lastLauncherStop < 2000) return false;
            lastLauncherStop = now;
        }
        return runShell("am", "force-stop", REAR_LAUNCHER);
    }

    private void focusTask(int taskId) {
        if (activityTaskManager == null || activityTaskManagerClass == null) return;
        try {
            activityTaskManagerClass.getMethod("setFocusedTask", int.class)
                    .invoke(activityTaskManager, taskId);
        } catch (Throwable error) {
            Log.w(TAG, "setFocusedTask unavailable", error);
        }
    }

    @Override
    public int getTaskDisplayId(int taskId) {
        synchronized (lock) {
            if (destroyed) return -1;
            TaskEntry entry = findTask(taskId);
            return entry == null ? -1 : entry.displayId;
        }
    }

    @Override
    public int getTaskIdByPackage(String packageName) {
        if (packageName == null || packageName.isEmpty()) return -1;
        synchronized (lock) {
            if (destroyed) return -1;
            List<TaskEntry> entries = snapshot();
            if (entries == null) return -1;
            int fallback = -1;
            for (TaskEntry entry : entries) {
                if (!packageName.equals(entry.packageName)) continue;
                if (entry.displayId == 0) return entry.taskId;
                if (fallback < 0) fallback = entry.taskId;
            }
            return fallback;
        }
    }

    @Override
    public boolean wakeDisplay(int displayId) {
        if (displayId < 0) return false;
        try {
            Class<?> managerClass = Class.forName("android.hardware.input.InputManager");
            Object manager = managerClass.getMethod("getInstance").invoke(null);
            Method inject = managerClass.getMethod("injectInputEvent", InputEvent.class, int.class);
            Method setDisplay = InputEvent.class.getMethod("setDisplayId", int.class);
            long now = SystemClock.uptimeMillis();
            KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_WAKEUP, 0);
            KeyEvent up = new KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_WAKEUP, 0);
            setDisplay.invoke(down, displayId);
            setDisplay.invoke(up, displayId);
            boolean accepted = (Boolean) inject.invoke(manager, down, 2);
            accepted &= (Boolean) inject.invoke(manager, up, 2);
            if (accepted) return true;
        } catch (Throwable error) {
            Log.w(TAG, "InputManager wake failed, falling back to shell", error);
        }
        return runShell("input", "-d", String.valueOf(displayId), "keyevent", "KEYCODE_WAKEUP");
    }

    @Override
    public boolean setRearScreenWakeLock(IBinder owner, boolean enabled) {
        RearPowerControl power = rearPower;
        return power != null && power.setHeld(owner, enabled);
    }

    @Override
    public int getRearInteractiveState() {
        RearPowerControl power = rearPower;
        return power == null ? -1 : power.rearInteractiveState();
    }

    private static boolean runShell(String... args) {
        try {
            Process process = new ProcessBuilder(args).redirectErrorStream(true).start();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                while (reader.readLine() != null) {
                    // Drain output so the child never blocks on a full pipe.
                }
            }
            return process.waitFor(10, TimeUnit.SECONDS) && process.exitValue() == 0;
        } catch (Throwable error) {
            Log.w(TAG, "Shell command failed", error);
            return false;
        }
    }

    /**
     * Display-group scoped screen wake lock. Adapted from RearCharge's RearPowerControl:
     * only acquires a bright lock after verifying that display 1 has its own power group.
     */
    private static final class RearPowerControl {
        private final Object power;
        private final Method acquire;
        private final Method release;
        private final Method interactive;
        private final Object displays;
        private final Method getDisplayInfo;
        private final Field displayGroupId;
        private IBinder owner;
        private IBinder token;
        private IBinder.DeathRecipient ownerDeath;

        RearPowerControl() throws Exception {
            Class<?> serviceManager = Class.forName("android.os.ServiceManager");
            Method getService = serviceManager.getMethod("getService", String.class);
            IBinder powerBinder = (IBinder) getService.invoke(null, "power");
            IBinder displayBinder = (IBinder) getService.invoke(null, "display");
            if (powerBinder == null || displayBinder == null) {
                throw new IllegalStateException("Power or display service unavailable");
            }

            Class<?> powerApi = Class.forName("android.os.IPowerManager");
            Class<?> powerStub = Class.forName("android.os.IPowerManager$Stub");
            power = powerStub.getMethod("asInterface", IBinder.class).invoke(null, powerBinder);
            Class<?> callback = Class.forName("android.os.IWakeLockCallback");
            acquire = powerApi.getMethod("acquireWakeLock", IBinder.class, int.class, String.class,
                    String.class, android.os.WorkSource.class, String.class, int.class, callback);
            release = powerApi.getMethod("releaseWakeLock", IBinder.class, int.class);
            Method query;
            try {
                query = powerApi.getMethod("isDisplayInteractive", int.class);
            } catch (NoSuchMethodException missing) {
                query = null;
            }
            interactive = query;

            Class<?> displayApi = Class.forName("android.hardware.display.IDisplayManager");
            Class<?> displayStub = Class.forName("android.hardware.display.IDisplayManager$Stub");
            displays = displayStub.getMethod("asInterface", IBinder.class).invoke(null, displayBinder);
            getDisplayInfo = displayApi.getMethod("getDisplayInfo", int.class);
            displayGroupId = Class.forName("android.view.DisplayInfo").getField("displayGroupId");
        }

        private boolean hasIndependentRearGroup() throws Exception {
            Object primary = getDisplayInfo.invoke(displays, 0);
            Object rear = getDisplayInfo.invoke(displays, REAR_DISPLAY_ID);
            if (primary == null || rear == null) return false;
            int primaryGroup = displayGroupId.getInt(primary);
            int rearGroup = displayGroupId.getInt(rear);
            return primaryGroup >= 0 && rearGroup >= 0 && primaryGroup != rearGroup;
        }

        synchronized boolean setHeld(IBinder newOwner, boolean hold) {
            if (newOwner == null) return false;
            if (!hold) {
                if (owner != null && !owner.equals(newOwner)) return false;
                return releaseLocked();
            }
            if (token != null && newOwner.equals(owner)) return true;
            if (!releaseLocked()) return false;
            try {
                if (!hasIndependentRearGroup()) {
                    Log.w(TAG, "Rear display has no verified independent power group");
                    return false;
                }
                IBinder newToken = new Binder();
                IBinder.DeathRecipient death = () -> {
                    synchronized (RearPowerControl.this) {
                        if (newOwner.equals(owner)) releaseLocked();
                    }
                };
                newOwner.linkToDeath(death, 0);
                try {
                    acquire.invoke(power, newToken, PowerManager.SCREEN_BRIGHT_WAKE_LOCK,
                            "Melox::rear-screen-on", "com.android.shell", null, null, 1, null);
                } catch (Throwable error) {
                    try {
                        release.invoke(power, newToken, 0);
                    } catch (Throwable ignored) {
                    }
                    newOwner.unlinkToDeath(death, 0);
                    throw error;
                }
                owner = newOwner;
                token = newToken;
                ownerDeath = death;
                Log.i(TAG, "Rear-only screen wake lock acquired");
                return true;
            } catch (Throwable error) {
                Log.w(TAG, "Cannot acquire rear-only screen wake lock", error);
                return false;
            }
        }

        private boolean releaseLocked() {
            if (token == null) return true;
            try {
                release.invoke(power, token, 0);
                if (owner != null && ownerDeath != null) owner.unlinkToDeath(ownerDeath, 0);
                owner = null;
                token = null;
                ownerDeath = null;
                Log.i(TAG, "Rear-only screen wake lock released");
                return true;
            } catch (Throwable error) {
                Log.w(TAG, "Cannot release rear-only screen wake lock", error);
                return false;
            }
        }

        synchronized void close() {
            releaseLocked();
        }

        int rearInteractiveState() {
            if (interactive == null) return -1;
            try {
                return Boolean.TRUE.equals(interactive.invoke(power, REAR_DISPLAY_ID)) ? 1 : 0;
            } catch (Throwable error) {
                Log.w(TAG, "Rear power state unavailable", error);
                return -1;
            }
        }
    }
}
