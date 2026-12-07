package io.github.bravesettingslock.xposed;

import android.util.Log;

import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * libxposed API 102 entrypoint for Brave Settings Lock. Runs only in the main Brave browser
 * process, skipping sandboxed renderer and privileged GPU child processes.
 */
public final class SettingsLockModule extends XposedModule {
    private static final String TAG = "BraveSettingsLock";

    private static final AtomicBoolean HOOKS_INSTALLED = new AtomicBoolean(false);
    private volatile String processName;

    public SettingsLockModule() {}

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        if (param.isSystemServer()) {
            return;
        }
        processName = param.getProcessName();
        if (processName != null && processName.contains(":")) {
            return;
        }
        installHooksIfNeeded("onModuleLoaded(" + processName + ")");
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if (!param.isFirstPackage()) {
            return;
        }
        if (processName != null && processName.contains(":")) {
            return;
        }
        installHooksIfNeeded("onPackageReady(" + param.getPackageName() + ")");
    }

    private void installHooksIfNeeded(String trigger) {
        if (!HOOKS_INSTALLED.compareAndSet(false, true)) {
            return;
        }
        try {
            SettingsHookInstaller.install(this);
            String msg = "Installed Brave Settings Lock hooks via " + trigger;
            log(Log.INFO, TAG, msg);
            Log.i(TAG, msg);
        } catch (Throwable t) {
            HOOKS_INSTALLED.set(false);
            log(Log.ERROR, TAG, "Failed to install Brave Settings Lock hooks via " + trigger, t);
            Log.e(TAG, "Failed to install Brave Settings Lock hooks via " + trigger, t);
        }
    }
}
