package io.github.bravesettingslock.xposed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.google.android.material.appbar.AppBarLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.atomic.AtomicBoolean;

import io.github.bravesettingslock.crypto.PasswordStore;
import io.github.bravesettingslock.ui.PasswordDialogs;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SettingsLockFlowTest {
    private PasswordStore store;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences(PasswordStore.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit();
        store = new PasswordStore(context);
    }

    @Test
    public void resolveRowKey_usesFragmentExtraAndIgnoresSummary() {
        Intent intent = new Intent();
        intent.putExtra(
                "show_fragment", "org.chromium.chrome.browser.privacy.settings.BravePrivacySettings");
        Activity activity = Robolectric.buildActivity(Activity.class, intent).create().get();

        RecyclerView recyclerView = new RecyclerView(activity);
        LinearLayout row = new LinearLayout(activity);
        TextView title = new TextView(activity);
        title.setId(android.R.id.title);
        title.setText("Block trackers & ads");
        TextView summary = new TextView(activity);
        summary.setId(android.R.id.summary);
        summary.setText("Aggressive");
        row.addView(title);
        row.addView(summary);
        recyclerView.addView(row);

        View resolvedRow = RowKeyResolver.findSettingsRow(title);
        assertEquals(row, resolvedRow);
        assertEquals(
                "org.chromium.chrome.browser.privacy.settings.BravePrivacySettings::Block trackers & ads",
                RowKeyResolver.resolveRowKey(activity, resolvedRow));
    }

    @Test
    public void hideSearchSettingsField_hidesSearchBoxAndQueryContainerOnly() {
        Activity activity = Robolectric.buildActivity(Activity.class).create().get();

        FrameLayout root = new FrameLayout(activity);
        AppBarLayout appBar = new AppBarLayout(activity);
        Toolbar toolbar = new Toolbar(activity);
        LinearLayout queryContainer = new LinearLayout(activity);
        queryContainer.addView(new EditText(activity));
        toolbar.addView(queryContainer);

        LinearLayout searchBox = new LinearLayout(activity);
        appBar.addView(toolbar);
        appBar.addView(searchBox);
        root.addView(appBar);
        activity.setContentView(root);

        SettingsHookInstaller.hideSearchSettingsField(activity);

        assertEquals(View.VISIBLE, toolbar.getVisibility());
        assertEquals(View.GONE, searchBox.getVisibility());
        assertEquals(View.GONE, queryContainer.getVisibility());
    }

    @Test
    public void passwordDialogs_createUnlockAndDeleteFlows() {
        Activity activity = Robolectric.buildActivity(Activity.class).create().start().resume().get();
        String rowTitle = "Downloads";
        String rowKey = "MainSettings::Downloads";

        // 1. Create password
        PasswordDialogs.showCreatePasswordDialog(activity, rowTitle, rowKey, store);
        ShadowLooper.idleMainLooper();
        AlertDialog createDialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(createDialog);
        assertTrue(createDialog.isShowing());
        EditText createInput = findFirstEditText(createDialog);
        assertNotNull(createInput);
        createInput.setText("pass123");
        createDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(createDialog.isShowing());
        assertTrue(store.isLocked(rowKey));

        // 2. Unlock to navigate (wrong password keeps dialog open, right password runs callback)
        AtomicBoolean navigated = new AtomicBoolean(false);
        PasswordDialogs.showUnlockToNavigateDialog(
                activity, rowTitle, rowKey, store, () -> navigated.set(true));
        ShadowLooper.idleMainLooper();
        AlertDialog unlockDialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(unlockDialog);
        EditText unlockInput = findFirstEditText(unlockDialog);
        assertNotNull(unlockInput);
        unlockInput.setText("bad");
        unlockDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(unlockDialog.isShowing());
        assertFalse(navigated.get());

        unlockInput.setText("pass123");
        unlockDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(unlockDialog.isShowing());
        assertTrue(navigated.get());
        assertTrue(store.isLocked(rowKey));

        // 3. Delete password (unlock forever)
        PasswordDialogs.showDeletePasswordDialog(activity, rowTitle, rowKey, store);
        ShadowLooper.idleMainLooper();
        AlertDialog deleteDialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(deleteDialog);
        EditText deleteInput = findFirstEditText(deleteDialog);
        assertNotNull(deleteInput);
        deleteInput.setText("bad");
        deleteDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(deleteDialog.isShowing());
        assertTrue(store.isLocked(rowKey));

        deleteInput.setText("pass123");
        deleteDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(deleteDialog.isShowing());
        assertFalse(store.isLocked(rowKey));
    }

    private static EditText findFirstEditText(AlertDialog dialog) {
        View decor = dialog.getWindow() != null ? dialog.getWindow().getDecorView() : null;
        return findEditTextRecursive(decor);
    }

    private static EditText findEditTextRecursive(View view) {
        if (view instanceof EditText) {
            return (EditText) view;
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                EditText found = findEditTextRecursive(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
