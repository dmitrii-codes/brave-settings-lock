package io.github.bravesettingslock.xposed;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.view.View;
import android.view.ViewParent;
import android.widget.TextView;

/**
 * Resolves Brave Settings activities, preference rows, and stable per-screen keys using only
 * Android framework APIs and IDs so Chromium R8 class/resource obfuscation cannot break matching.
 */
public final class RowKeyResolver {
    private static final String BRAVE_SETTINGS_ACTIVITY =
            "org.chromium.chrome.browser.settings.BraveSettingsActivity";
    private static final String CHROME_SETTINGS_ACTIVITY =
            "org.chromium.chrome.browser.settings.SettingsActivity";
    private static final String EXTRA_SHOW_FRAGMENT = "show_fragment";
    private static final String ROOT_SCREEN_ID = "MainSettings";

    private RowKeyResolver() {}

    public static Activity findActivity(View view) {
        if (view == null) {
            return null;
        }
        Activity activity = findActivityFromContext(view.getContext());
        if (activity != null) {
            return activity;
        }
        View root = view.getRootView();
        if (root != null && root != view) {
            return findActivityFromContext(root.getContext());
        }
        return null;
    }

    private static Activity findActivityFromContext(Context ctx) {
        int depth = 0;
        while (ctx instanceof ContextWrapper && depth++ < 16) {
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
            if (BRAVE_SETTINGS_ACTIVITY.equals(name)
                    || CHROME_SETTINGS_ACTIVITY.equals(name)
                    || name.endsWith(".BraveSettingsActivity")
                    || name.endsWith(".SettingsActivity")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true when {@code view} contains exactly one {@code @android:id/title} TextView,
     * distinguishing an individual preference row from multi-row containers or non-preference UI.
     */
    public static boolean hasSingleTitleView(View view) {
        return countTitleViews(view, 0) == 1;
    }

    private static int countTitleViews(View view, int countSoFar) {
        if (view == null || countSoFar > 1) {
            return countSoFar;
        }
        int count = countSoFar;
        if (view instanceof TextView && view.getId() == android.R.id.title) {
            count++;
            if (count > 1) {
                return count;
            }
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                count = countTitleViews(group.getChildAt(i), count);
                if (count > 1) {
                    return count;
                }
            }
        }
        return count;
    }

    /**
     * Returns true if {@code view} is a selectable preference row (clickable with an active click
     * listener and a single {@code @android:id/title} label). Non-selectable PreferenceCategory
     * headers have {@code isClickable() == false} and are excluded.
     */
    public static boolean isPreferenceRow(View view) {
        return view != null
                && view.isClickable()
                && view.hasOnClickListeners()
                && hasSingleTitleView(view);
    }

    /**
     * Walks up from {@code view} to find the enclosing selectable preference row without relying
     * on obfuscated AndroidX RecyclerView class names.
     */
    public static View findSettingsRow(View view) {
        View current = view;
        View matched = null;
        while (current != null && current.getId() != android.R.id.content) {
            if (isPreferenceRow(current)) {
                matched = current;
            }
            ViewParent parent = current.getParent();
            if (!(parent instanceof View)) {
                break;
            }
            current = (View) parent;
        }
        return matched;
    }

    /**
     * Fast check used when binding click listeners (before title text may be populated).
     */
    public static boolean isSettingsRowCandidate(View view) {
        if (view == null) {
            return false;
        }
        Activity activity = findActivity(view);
        if (!isSettingsActivity(activity)) {
            return false;
        }
        return hasSingleTitleView(view);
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
        CharSequence activityTitle = activity.getTitle();
        if (activityTitle != null && !activityTitle.toString().trim().isEmpty()) {
            return activityTitle.toString().trim();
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
