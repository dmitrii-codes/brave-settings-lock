package io.github.bravesettingslock.xposed;

import android.app.Activity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import io.github.bravesettingslock.crypto.PasswordStore;
import io.github.bravesettingslock.ui.PasswordDialogs;
import io.github.libxposed.api.XposedInterface;

/**
 * Installs framework-level View & Activity hooks (BootClassLoader) using structural Android
 * framework View/ID checks rather than AndroidX/Material class names, so Chromium R8 obfuscation
 * and Play Store feature splits never break row locking or Search bar removal.
 */
public final class SettingsHookInstaller {
    private static final int ANDROID_LIST_CONTAINER_ID = 0x0102003f; // android.R.id.list_container

    private static final ThreadLocal<View> BYPASS_CLICK_VIEW = new ThreadLocal<>();
    private static final Set<View> HIDDEN_SEARCH_VIEWS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<View> OBSERVED_DECOR_VIEWS =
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
        hookActivityDispatchTouchEvent(api);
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
                                syncLongClickable(view, view.isClickable() && hasListener);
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
                                syncLongClickable(
                                        view, view.isClickable() && view.hasOnClickListeners());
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
        rowView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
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
                                attachDecorObserverIfNeeded(activity);
                                syncSettingsUi(activity);
                            }
                            return result;
                        });
    }

    private static void hookActivityDispatchTouchEvent(XposedInterface api)
            throws NoSuchMethodException {
        Method m = Activity.class.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
        api.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(
                        chain -> {
                            Activity activity = (Activity) chain.getThisObject();
                            MotionEvent event = (MotionEvent) chain.getArg(0);
                            if (event != null
                                    && event.getActionMasked() == MotionEvent.ACTION_DOWN
                                    && RowKeyResolver.isSettingsActivity(activity)) {
                                attachDecorObserverIfNeeded(activity);
                                syncSettingsUi(activity);
                            }
                            return chain.proceed();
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

    private static void attachDecorObserverIfNeeded(Activity activity) {
        View decor = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
        if (!(decor instanceof ViewGroup) || !OBSERVED_DECOR_VIEWS.add(decor)) {
            return;
        }
        WeakReference<Activity> activityRef = new WeakReference<>(activity);
        ViewTreeObserver.OnGlobalLayoutListener listener =
                () -> {
                    Activity act = activityRef.get();
                    if (act != null && !act.isFinishing() && !act.isDestroyed()) {
                        syncSettingsUi(act);
                    }
                };
        decor.getViewTreeObserver().addOnGlobalLayoutListener(listener);
    }

    public static void syncSettingsUi(Activity activity) {
        hideSearchSettingsField(activity);
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        View decor = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
        if (decor instanceof ViewGroup) {
            syncPreferenceRowsLongClickable((ViewGroup) decor);
        }
    }

    private static void syncPreferenceRowsLongClickable(ViewGroup root) {
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (RowKeyResolver.isPreferenceRow(child)) {
                syncLongClickable(child, true);
            } else {
                if (RowKeyResolver.hasSingleTitleView(child)
                        && !child.isClickable()
                        && child.isLongClickable()) {
                    syncLongClickable(child, false);
                }
                if (child instanceof ViewGroup) {
                    syncPreferenceRowsLongClickable((ViewGroup) child);
                }
            }
        }
    }

    private static void syncLongClickable(View view, boolean shouldLongClick) {
        if (view.isLongClickable() != shouldLongClick) {
            view.setLongClickable(shouldLongClick);
        }
    }

    /**
     * Hides all Brave/Chromium Settings search entry points without relying on R8-obfuscated
     * AppBarLayout/Toolbar/RecyclerView class names or stripped resource entry names:
     * 1. {@code settings_search_query.xml} ({@code search_query_container} in Toolbar)
     * 2. {@code settings_search_box.xml} ({@code search_box} in AppBarLayout / Toolbar)
     * 3. {@code settings_search_header_preference.xml} (collapsible search pill row in MainSettings)
     * 4. {@code settings_search_lens_button.xml} (Toolbar lens icon button)
     */
    public static void hideSearchSettingsField(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        View decor = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
        if (!(decor instanceof ViewGroup)) {
            return;
        }
        ViewGroup root = (ViewGroup) decor;
        String searchHint = findAndHideQueryContainer(root, false);
        scanAndHideSearchControls(root, searchHint);
    }

    private static String findAndHideQueryContainer(ViewGroup group, boolean insideListContainer) {
        boolean inList = insideListContainer || group.getId() == ANDROID_LIST_CONTAINER_ID;
        if (!inList && isSearchQueryContainer(group)) {
            EditText queryEdit = findDirectEditText(group);
            String hint = null;
            if (queryEdit != null && queryEdit.getHint() != null) {
                String trimmed = queryEdit.getHint().toString().trim();
                if (!trimmed.isEmpty()) {
                    hint = trimmed;
                }
            }
            collapseAndHide(group);
            return hint;
        }

        String foundHint = null;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof ViewGroup) {
                String h = findAndHideQueryContainer((ViewGroup) child, inList);
                if (h != null && foundHint == null) {
                    foundHint = h;
                }
            }
        }
        return foundHint;
    }

    private static boolean isSearchQueryContainer(ViewGroup group) {
        if (!(group instanceof LinearLayout) || group.getChildCount() != 3) {
            return false;
        }
        // Matches Chromium's settings_search_query.xml:
        // [ImageView(back_arrow_icon), EditText(search_query), ImageView(clear_text)]
        return group.getChildAt(0) instanceof ImageView
                && group.getChildAt(1) instanceof EditText
                && group.getChildAt(2) instanceof ImageView;
    }

    private static EditText findDirectEditText(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof EditText) {
                return (EditText) child;
            }
        }
        return null;
    }

    private static void scanAndHideSearchControls(ViewGroup group, String searchHint) {
        if (isSearchPillBox(group, searchHint)) {
            collapseAndHide(group);
            if (group.getParent() instanceof FrameLayout) {
                FrameLayout wrapper = (FrameLayout) group.getParent();
                if (wrapper.getChildCount() == 1 && wrapper.getId() != android.R.id.content) {
                    collapseAndHide(wrapper);
                }
            }
            return;
        }

        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof ImageView && !(child instanceof ViewGroup)) {
                if (searchHint != null && hasMatchingDescription(child, searchHint)) {
                    collapseAndHide(child);
                }
            } else if (child instanceof ViewGroup) {
                scanAndHideSearchControls((ViewGroup) child, searchHint);
            }
        }
    }

    private static boolean isSearchPillBox(ViewGroup group, String searchHint) {
        if (!(group instanceof LinearLayout) || group.getChildCount() != 2) {
            return false;
        }
        View first = group.getChildAt(0);
        View second = group.getChildAt(1);
        if (!(first instanceof ImageView)
                || !(second instanceof TextView)
                || second instanceof EditText) {
            return false;
        }
        if (first.getId() == android.R.id.icon
                || second.getId() == android.R.id.title
                || second.getId() == android.R.id.summary) {
            return false;
        }
        CharSequence labelChars = ((TextView) second).getText();
        if (labelChars == null) {
            return false;
        }
        String label = labelChars.toString().trim();
        if (label.isEmpty()) {
            return false;
        }
        if (searchHint != null && searchHint.equals(label)) {
            return true;
        }
        return hasMatchingDescription(first, label);
    }

    private static boolean hasMatchingDescription(View view, String expected) {
        CharSequence desc = view.getContentDescription();
        return desc != null && expected.equals(desc.toString().trim());
    }

    private static void collapseAndHide(View view) {
        HIDDEN_SEARCH_VIEWS.add(view);
        if (view.isClickable()) {
            view.setClickable(false);
        }
        if (view.isFocusable()) {
            view.setFocusable(false);
        }
        if (view.getPaddingLeft() != 0
                || view.getPaddingTop() != 0
                || view.getPaddingRight() != 0
                || view.getPaddingBottom() != 0) {
            view.setPadding(0, 0, 0, 0);
        }
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp != null && (lp.height != 0 || lp.width != 0)) {
            lp.width = 0;
            lp.height = 0;
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) lp).setMargins(0, 0, 0, 0);
            }
            view.setLayoutParams(lp);
        }
        if (view.getVisibility() != View.GONE) {
            view.setVisibility(View.GONE);
        }
    }
}
