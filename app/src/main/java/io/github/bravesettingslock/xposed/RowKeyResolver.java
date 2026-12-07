package io.github.bravesettingslock.xposed;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.view.View;
import android.view.ViewParent;
import android.widget.TextView;

/**
 * Resolves Brave Settings activities, RecyclerView preference rows, and stable per-screen keys.
 */
public final class RowKeyResolver {
    private static final String BRAVE_SETTINGS_ACTIVITY =
            "org.chromium.chrome.browser.settings.BraveSettingsActivity";
    private static final String CHROME_SETTINGS_ACTIVITY =
            "org.chromium.chrome.browser.settings.SettingsActivity";
    private static final String RECYCLER_VIEW_CLASS =
            "androidx.recyclerview.widget.RecyclerView";
    private static final String EXTRA_SHOW_FRAGMENT = "show_fragment";
    private static final String ROOT_SCREEN_ID = "MainSettings";

    private RowKeyResolver() {}

    public static Activity findActivity(View view) {
        if (view == null) {
            return null;
        }
        Context ctx = view.getContext();
        while (ctx instanceof ContextWrapper) {
            if (ctx instanceof Activity) {
                return (Activity) ctx;
            }
            ctx = ((ContextWrapper) ctx).getBaseContext();
        }
        return null;
    }

    public static boolean isSettingsActivity(Activity activity) {
        if (activity == null) {
            return false;
        }
        for (Class<?> cls = activity.getClass(); cls != null; cls = cls.getSuperclass()) {
            String name = cls.getName();
            if (BRAVE_SETTINGS_ACTIVITY.equals(name) || CHROME_SETTINGS_ACTIVITY.equals(name)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isRecyclerView(Object obj) {
        if (obj == null) {
            return false;
        }
        for (Class<?> cls = obj.getClass(); cls != null; cls = cls.getSuperclass()) {
            if (RECYCLER_VIEW_CLASS.equals(cls.getName())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Walks up from {@code view} to find the direct child of a {@code RecyclerView} that
     * represents a preference row.
     */
    public static View findSettingsRow(View view) {
        View current = view;
        while (current != null) {
            ViewParent parent = current.getParent();
            if (isRecyclerView(parent)) {
                return current;
            }
            if (!(parent instanceof View)) {
                return null;
            }
            current = (View) parent;
        }
        return null;
    }

    /**
     * Fast check used when binding click listeners to avoid scanning unrelated views.
     */
    public static boolean isSettingsRowCandidate(View view) {
        if (view == null) {
            return false;
        }
        Activity activity = findActivity(view);
        if (!isSettingsActivity(activity)) {
            return false;
        }
        return extractTitle(view) != null;
    }

    public static String extractTitle(View rowView) {
        if (rowView == null) {
            return null;
        }
        View titleView = rowView.findViewById(android.R.id.title);
        if (!(titleView instanceof TextView)) {
            return null;
        }
        CharSequence text = ((TextView) titleView).getText();
        if (text == null) {
            return null;
        }
        String trimmed = text.toString().trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String resolveScreenId(Activity activity) {
        if (activity == null) {
            return ROOT_SCREEN_ID;
        }
        Intent intent = activity.getIntent();
        if (intent != null) {
            String fragment = intent.getStringExtra(EXTRA_SHOW_FRAGMENT);
            if (fragment != null && !fragment.trim().isEmpty()) {
                return fragment.trim();
            }
        }
        return ROOT_SCREEN_ID;
    }

    public static String resolveRowKey(Activity activity, View rowView) {
        String title = extractTitle(rowView);
        if (title == null) {
            return null;
        }
        return resolveScreenId(activity) + "::" + title;
    }
}
