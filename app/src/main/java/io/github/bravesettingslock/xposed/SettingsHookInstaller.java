package io.github.bravesettingslock.xposed;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import io.github.bravesettingslock.crypto.PasswordStore;
import io.github.bravesettingslock.ui.PasswordDialogs;
import io.github.libxposed.api.XposedInterface;

/**
 * Installs framework-level View & Activity hooks (BootClassLoader) so the module remains immune
 * to Chromium R8 obfuscation and Play Store feature splits.
 */
public final class SettingsHookInstaller {
    private static final String APP_BAR_LAYOUT_CLASS =
            "com.google.android.material.appbar.AppBarLayout";
    private static final String TOOLBAR_CLASS = "androidx.appcompat.widget.Toolbar";

    private static final ThreadLocal<View> BYPASS_CLICK_VIEW = new ThreadLocal<>();
    private static final Set<View> HIDDEN_SEARCH_VIEWS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static volatile PasswordStore sStore;

    private SettingsHookInstaller() {}

    public static void install(XposedInterface api) throws NoSuchMethodException {
        hookSetOnClickListener(api);
        hookSetClickable(api);
        hookPerformClick(api);
        hookPerformLongClick(api);
        hookPerformLongClickXY(api);
        hookActivityOnResume(api);
        hookViewSetVisibility(api);
    }

    private static PasswordStore getStore(Activity activity) {
        PasswordStore store = sStore;
        if (store == null) {
            synchronized (SettingsHookInstaller.class) {
                store = sStore;
                if (store == null) {
                    store = new PasswordStore(activity.getApplicationContext());
                    sStore = store;
                }
            }
        }
        return store;
    }

    private static void hookSetOnClickListener(XposedInterface api) throws NoSuchMethodException {
        Method m = View.class.getDeclaredMethod("setOnClickListener", View.OnClickListener.class);
        api.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(
                        chain -> {
                            Object result = chain.proceed();
                            View view = (View) chain.getThisObject();
                            if (RowKeyResolver.isSettingsRowCandidate(view)) {
                                boolean hasListener = chain.getArg(0) != null;
                                view.setLongClickable(view.isClickable() && hasListener);
                            }
                            return result;
                        });
    }

    private static void hookSetClickable(XposedInterface api) throws NoSuchMethodException {
        Method m = View.class.getDeclaredMethod("setClickable", boolean.class);
        api.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(
                        chain -> {
                            Object result = chain.proceed();
                            View view = (View) chain.getThisObject();
                            if (RowKeyResolver.isSettingsRowCandidate(view)) {
                                view.setLongClickable(
                                        view.isClickable() && view.hasOnClickListeners());
                            }
                            return result;
                        });
    }

    private static void hookPerformClick(XposedInterface api) throws NoSuchMethodException {
        Method m = View.class.getDeclaredMethod("performClick");
        api.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(
                        chain -> {
                            View view = (View) chain.getThisObject();
                            if (BYPASS_CLICK_VIEW.get() == view) {
                                BYPASS_CLICK_VIEW.remove();
                                return chain.proceed();
                            }

                            Activity activity = RowKeyResolver.findActivity(view);
                            if (!RowKeyResolver.isSettingsActivity(activity)) {
                                return chain.proceed();
                            }

                            View rowView = RowKeyResolver.findSettingsRow(view);
                            if (rowView == null) {
                                return chain.proceed();
                            }

                            String rowKey = RowKeyResolver.resolveRowKey(activity, rowView);
                            if (rowKey == null) {
                                return chain.proceed();
                            }

                            PasswordStore store = getStore(activity);
                            if (!store.isLocked(rowKey)) {
                                return chain.proceed();
                            }

                            String rowTitle = RowKeyResolver.extractTitle(rowView);
                            PasswordDialogs.showUnlockToNavigateDialog(
                                    activity,
                                    rowTitle != null ? rowTitle : "Setting",
                                    rowKey,
                                    store,
                                    () -> {
                                        BYPASS_CLICK_VIEW.set(view);
                                        try {
                                            view.performClick();
                                        } finally {
                                            BYPASS_CLICK_VIEW.remove();
                                        }
                                    });
                            return Boolean.TRUE;
                        });
    }

    private static void hookPerformLongClick(XposedInterface api) throws NoSuchMethodException {
        Method m = View.class.getDeclaredMethod("performLongClick");
        api.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(SettingsHookInstaller::handleLongClick);
    }

    private static void hookPerformLongClickXY(XposedInterface api) throws NoSuchMethodException {
        Method m = View.class.getDeclaredMethod("performLongClick", float.class, float.class);
        api.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(SettingsHookInstaller::handleLongClick);
    }

    private static Object handleLongClick(XposedInterface.Chain chain) throws Throwable {
        View view = (View) chain.getThisObject();
        Activity activity = RowKeyResolver.findActivity(view);
        if (!RowKeyResolver.isSettingsActivity(activity)) {
            return chain.proceed();
        }

        View rowView = RowKeyResolver.findSettingsRow(view);
        if (rowView == null || !rowView.isClickable()) {
            return chain.proceed();
        }

        String rowKey = RowKeyResolver.resolveRowKey(activity, rowView);
        String rowTitle = RowKeyResolver.extractTitle(rowView);
        if (rowKey == null || rowTitle == null) {
            return chain.proceed();
        }

        PasswordStore store = getStore(activity);
        if (store.isLocked(rowKey)) {
            PasswordDialogs.showDeletePasswordDialog(activity, rowTitle, rowKey, store);
        } else {
            PasswordDialogs.showCreatePasswordDialog(activity, rowTitle, rowKey, store);
        }
        return Boolean.TRUE;
    }

    private static void hookActivityOnResume(XposedInterface api) throws NoSuchMethodException {
        Method m = Activity.class.getDeclaredMethod("onResume");
        api.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(
                        chain -> {
                            Object result = chain.proceed();
                            Activity activity = (Activity) chain.getThisObject();
                            if (RowKeyResolver.isSettingsActivity(activity)) {
                                hideSearchSettingsField(activity);
                                View decor = activity.getWindow() != null
                                        ? activity.getWindow().getDecorView()
                                        : null;
                                if (decor != null) {
                                    decor.post(() -> hideSearchSettingsField(activity));
                                }
                            }
                            return result;
                        });
    }

    private static void hookViewSetVisibility(XposedInterface api) throws NoSuchMethodException {
        Method m = View.class.getDeclaredMethod("setVisibility", int.class);
        api.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(
                        chain -> {
                            View view = (View) chain.getThisObject();
                            Integer visibility = (Integer) chain.getArg(0);
                            if (visibility != null
                                    && visibility != View.GONE
                                    && HIDDEN_SEARCH_VIEWS.contains(view)) {
                                return chain.proceed(new Object[] {View.GONE});
                            }
                            return chain.proceed();
                        });
    }

    /**
     * Hides Brave's Settings search bar (`search_box` inside AppBarLayout and
     * `search_query_container` inside Toolbar) so locked submenus cannot be bypassed via Settings
     * Search and the app bar collapses cleanly.
     */
    public static void hideSearchSettingsField(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        View decor = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
        if (decor instanceof ViewGroup) {
            scanAndHideSearchViews((ViewGroup) decor);
        }
    }

    private static void scanAndHideSearchViews(ViewGroup root) {
        String className = root.getClass().getName();
        if (APP_BAR_LAYOUT_CLASS.equals(className)) {
            for (int i = 0; i < root.getChildCount(); i++) {
                View child = root.getChildAt(i);
                if (!TOOLBAR_CLASS.equals(child.getClass().getName())) {
                    markAndHide(child);
                }
            }
        } else if (TOOLBAR_CLASS.equals(className)) {
            for (int i = 0; i < root.getChildCount(); i++) {
                View child = root.getChildAt(i);
                if (containsEditText(child)) {
                    markAndHide(child);
                }
            }
        }

        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof ViewGroup) {
                scanAndHideSearchViews((ViewGroup) child);
            }
        }
    }

    private static boolean containsEditText(View view) {
        if (view instanceof EditText) {
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsEditText(group.getChildAt(i))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void markAndHide(View view) {
        HIDDEN_SEARCH_VIEWS.add(view);
        if (view.getVisibility() != View.GONE) {
            view.setVisibility(View.GONE);
        }
    }
}
