package io.github.bravesettingslock.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import io.github.bravesettingslock.crypto.PasswordStore;

/**
 * In-context AlertDialogs for creating, verifying, and deleting Brave Settings row passwords.
 */
public final class PasswordDialogs {
    private static AlertDialog sActiveDialog;

    private PasswordDialogs() {}

    public static void showCreatePasswordDialog(
            Activity activity, String rowTitle, String rowKey, PasswordStore store) {
        showPasswordDialog(
                activity,
                "Create Password",
                "Lock \"" + rowTitle + "\" behind a password.",
                "Password",
                "Lock",
                (dialog, input) -> {
                    String password = input.getText().toString();
                    if (password.isEmpty()) {
                        input.setError("Enter a password");
                        return;
                    }
                    if (store.setPassword(rowKey, password)) {
                        dialog.dismiss();
                        Toast.makeText(
                                        activity,
                                        "Locked \"" + rowTitle + "\"",
                                        Toast.LENGTH_SHORT)
                                .show();
                    }
                });
    }

    public static void showUnlockToNavigateDialog(
            Activity activity,
            String rowTitle,
            String rowKey,
            PasswordStore store,
            Runnable onUnlocked) {
        showPasswordDialog(
                activity,
                "Enter Password",
                "Enter password for \"" + rowTitle + "\".",
                "Password",
                "Unlock",
                (dialog, input) -> {
                    String candidate = input.getText().toString();
                    if (store.verify(rowKey, candidate)) {
                        dialog.dismiss();
                        onUnlocked.run();
                    } else {
                        input.setError("Incorrect password");
                        input.selectAll();
                    }
                });
    }

    public static void showDeletePasswordDialog(
            Activity activity, String rowTitle, String rowKey, PasswordStore store) {
        showPasswordDialog(
                activity,
                "Delete Password",
                "Enter current password to unlock \"" + rowTitle + "\".",
                "Current password",
                "Delete Password",
                (dialog, input) -> {
                    String candidate = input.getText().toString();
                    if (store.removePassword(rowKey, candidate)) {
                        dialog.dismiss();
                        Toast.makeText(
                                        activity,
                                        "Unlocked \"" + rowTitle + "\"",
                                        Toast.LENGTH_SHORT)
                                .show();
                    } else {
                        input.setError("Incorrect password");
                        input.selectAll();
                    }
                });
    }

    private interface SubmitHandler {
        void onSubmit(AlertDialog dialog, EditText input);
    }

    private static void showPasswordDialog(
            Activity activity,
            String title,
            String message,
            String hint,
            String positiveLabel,
            SubmitHandler handler) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (sActiveDialog != null && sActiveDialog.isShowing()) {
            return;
        }

        int horizontalPadding = dpToPx(activity, 20);
        int topPadding = dpToPx(activity, 8);

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(horizontalPadding, topPadding, horizontalPadding, 0);

        EditText input = new EditText(activity);
        input.setHint(hint);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        container.addView(
                input,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog =
                new AlertDialog.Builder(activity)
                        .setTitle(title)
                        .setMessage(message)
                        .setView(container)
                        .setPositiveButton(positiveLabel, null)
                        .setNegativeButton("Cancel", (d, which) -> d.dismiss())
                        .create();

        dialog.setOnShowListener(
                d -> {
                    Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                    positive.setOnClickListener(v -> handler.onSubmit(dialog, input));
                    input.requestFocus();
                });

        input.setOnEditorActionListener(
                (v, actionId, event) -> {
                    if (actionId == EditorInfo.IME_ACTION_DONE) {
                        handler.onSubmit(dialog, input);
                        return true;
                    }
                    return false;
                });

        dialog.setOnDismissListener(
                d -> {
                    if (sActiveDialog == dialog) {
                        sActiveDialog = null;
                    }
                });

        Window window = dialog.getWindow();
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }

        sActiveDialog = dialog;
        dialog.show();
    }

    private static int dpToPx(Activity activity, int dp) {
        return Math.round(
                TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP,
                        dp,
                        activity.getResources().getDisplayMetrics()));
    }
}
