package io.github.bravesettingslock.xposed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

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
    /** Simulates R8-obfuscated RecyclerView / AppBarLayout / Toolbar class names. */
    private static final class ObfuscatedViewGroup extends FrameLayout {
        ObfuscatedViewGroup(Context context) {
            super(context);
        }
    }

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
    public void resolveRowKey_worksWithObfuscatedContainersAndSkipsCategoryHeaders() {
        Intent intent = new Intent();
        intent.putExtra(
                "show_fragment", "org.chromium.chrome.browser.privacy.settings.BravePrivacySettings");
        Activity activity = Robolectric.buildActivity(Activity.class, intent).create().get();

        ObfuscatedViewGroup obfuscatedRecyclerView = new ObfuscatedViewGroup(activity);

        // Selectable preference row
        LinearLayout row = new LinearLayout(activity);
        TextView title = new TextView(activity);
        title.setId(android.R.id.title);
        title.setText("Block trackers & ads");
        TextView summary = new TextView(activity);
        summary.setId(android.R.id.summary);
        summary.setText("Aggressive");
        row.addView(title);
        row.addView(summary);
        row.setOnClickListener(v -> {});
        obfuscatedRecyclerView.addView(row);

        // Non-selectable PreferenceCategory section header
        LinearLayout categoryHeader = new LinearLayout(activity);
        TextView headerTitle = new TextView(activity);
        headerTitle.setId(android.R.id.title);
        headerTitle.setText("Shields");
        categoryHeader.addView(headerTitle);
        categoryHeader.setOnClickListener(v -> {});
        categoryHeader.setClickable(false);
        obfuscatedRecyclerView.addView(categoryHeader);

        activity.setContentView(obfuscatedRecyclerView);
        SettingsHookInstaller.syncSettingsUi(activity);

        assertTrue(row.isLongClickable());
        assertFalse(categoryHeader.isLongClickable());
        assertNull(RowKeyResolver.findSettingsRow(categoryHeader));

        View resolvedRow = RowKeyResolver.findSettingsRow(title);
        assertEquals(row, resolvedRow);
        assertEquals(
                "org.chromium.chrome.browser.privacy.settings.BravePrivacySettings::Block trackers & ads",
                RowKeyResolver.resolveRowKey(activity, resolvedRow));
    }

    @Test
    public void syncSettingsUi_armsSinglePreferenceRowOnSubpage() {
        Activity activity = Robolectric.buildActivity(Activity.class).create().get();
        activity.setTitle("BraveLeo");

        ObfuscatedViewGroup singleItemList = new ObfuscatedViewGroup(activity);
        LinearLayout onlyRow = new LinearLayout(activity);
        TextView title = new TextView(activity);
        title.setId(android.R.id.title);
        title.setText("Reset Leo data");
        onlyRow.addView(title);
        onlyRow.setOnClickListener(v -> {});
        singleItemList.addView(onlyRow);
        activity.setContentView(singleItemList);

        SettingsHookInstaller.syncSettingsUi(activity);

        assertTrue(onlyRow.isLongClickable());
        assertEquals(
                "BraveLeo::Reset Leo data", RowKeyResolver.resolveRowKey(activity, onlyRow));
    }

    @Test
    public void hideSearchSettingsField_hidesAllSearchControlsUnderR8Obfuscation() {
        Activity activity = Robolectric.buildActivity(Activity.class).create().get();

        FrameLayout root = new FrameLayout(activity);
        ObfuscatedViewGroup appBar = new ObfuscatedViewGroup(activity);
        ObfuscatedViewGroup toolbar = new ObfuscatedViewGroup(activity);

        // Normal toolbar title ("Settings") must remain visible
        TextView toolbarTitle = new TextView(activity);
        toolbarTitle.setText("Settings");
        toolbar.addView(toolbarTitle);

        // 1. settings_search_query.xml: [ImageView, EditText(hint), ImageView]
        LinearLayout queryContainer = new LinearLayout(activity);
        ImageView backIcon = new ImageView(activity);
        EditText queryEdit = new EditText(activity);
        queryEdit.setHint("Search settings");
        ImageView clearIcon = new ImageView(activity);
        queryContainer.addView(backIcon);
        queryContainer.addView(queryEdit);
        queryContainer.addView(clearIcon);
        toolbar.addView(queryContainer);

        // 2. settings_search_lens_button.xml in Toolbar
        ImageView lensButton = new ImageView(activity);
        lensButton.setContentDescription("Search settings");
        toolbar.addView(lensButton);

        // 3. settings_search_box.xml in AppBarLayout
        LinearLayout searchBox = new LinearLayout(activity);
        ImageView boxIcon = new ImageView(activity);
        boxIcon.setContentDescription("Search settings");
        TextView boxLabel = new TextView(activity);
        boxLabel.setText("Search settings");
        searchBox.addView(boxIcon);
        searchBox.addView(boxLabel);

        appBar.addView(toolbar);
        appBar.addView(searchBox);
        root.addView(appBar);

        // 4. settings_search_header_preference.xml inside MainSettings RecyclerView
        ObfuscatedViewGroup list = new ObfuscatedViewGroup(activity);
        FrameLayout searchHeaderWrapper = new FrameLayout(activity);
        LinearLayout searchHeaderPill = new LinearLayout(activity);
        searchHeaderPill.addView(new ImageView(activity));
        TextView headerLabel = new TextView(activity);
        headerLabel.setText("Search settings");
        searchHeaderPill.addView(headerLabel);
        searchHeaderWrapper.addView(searchHeaderPill);
        list.addView(searchHeaderWrapper);

        // Normal preference row + normal form input must remain visible
        LinearLayout normalRow = new LinearLayout(activity);
        ImageView rowIcon = new ImageView(activity);
        rowIcon.setId(android.R.id.icon);
        TextView rowTitle = new TextView(activity);
        rowTitle.setId(android.R.id.title);
        rowTitle.setText("Search settings"); // even if titled identically, @android:id/title protects it
        normalRow.addView(rowIcon);
        normalRow.addView(rowTitle);
        list.addView(normalRow);

        LinearLayout customUrlFieldWrapper = new LinearLayout(activity);
        EditText customUrlInput = new EditText(activity);
        customUrlInput.setHint("Enter custom filter URL");
        customUrlFieldWrapper.addView(customUrlInput);
        list.addView(customUrlFieldWrapper);

        root.addView(list);
        activity.setContentView(root);

        SettingsHookInstaller.hideSearchSettingsField(activity);

        assertEquals(View.VISIBLE, toolbar.getVisibility());
        assertEquals(View.VISIBLE, toolbarTitle.getVisibility());
        assertEquals(View.VISIBLE, normalRow.getVisibility());
        assertEquals(View.VISIBLE, customUrlFieldWrapper.getVisibility());

        assertEquals(View.GONE, queryContainer.getVisibility());
        assertEquals(View.GONE, lensButton.getVisibility());
        assertEquals(View.GONE, searchBox.getVisibility());
        assertEquals(View.GONE, searchHeaderPill.getVisibility());
        assertEquals(View.GONE, searchHeaderWrapper.getVisibility());
        assertEquals(0, searchHeaderWrapper.getLayoutParams().height);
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
