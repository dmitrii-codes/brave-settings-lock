package io.github.bravesettingslock.xposed;

import android.util.Log;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * libxposed API 102 entrypoint for Brave Settings Lock. Runs only in the main Brave browser
 * process, skipping sandboxed renderer and privileged GPU child processes.
 */
public final class SettingsLockModule extends XposedModule {
    private static final String TAG = "BraveSettingsLock";

    private static final Set<String> SUPPORTED_PACKAGES =
            new HashSet<>(
                    Arrays.asList(
                            "com.brave.browser",
                            "com.brave.browser_beta",
                            "com.brave.browser_nightly",
                            "com.brave.browser_dev",
                            "com.brave.browser_default"));

    private static final AtomicBoolean HOOKS_INSTALLED = new AtomicBoolean(false);
    private volatile String processName;

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        processName = param.getProcessName();
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if (!param.isFirstPackage()) {
            return;
        }
        String pkg = param.getPackageName();
        if (!SUPPORTED_PACKAGES.contains(pkg)) {
            return;
        }
        if (processName != null && processName.contains(":")) {
            return;
        }
        if (!HOOKS_INSTALLED.compareAndSet(false, true)) {
            return;
        }
        try {
            SettingsHookInstaller.install(this);
            Log.i(TAG, "Installed Settings lock hooks for " + pkg + " (process=" + processName + ")");
        } catch (Throwable t) {
            HOOKS_INSTALLED.set(false);
            Log.e(TAG, "Failed to install Settings lock hooks for " + pkg, t);
        }
    }
}
