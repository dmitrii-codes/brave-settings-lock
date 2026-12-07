package io.github.bravesettingslock.crypto;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PasswordStoreTest {
    private SharedPreferences prefs;
    private PasswordStore store;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        prefs = context.getSharedPreferences(PasswordStore.PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        store = new PasswordStore(context);
    }

    @Test
    public void setVerifyAndRemovePassword_worksEndToEnd() {
        String key = "MainSettings::Brave Shields & privacy";
        assertFalse(store.isLocked(key));

        assertTrue(store.setPassword(key, "s3cr3t!"));
        assertTrue(store.isLocked(key));
        assertTrue(store.verify(key, "s3cr3t!"));
        assertFalse(store.verify(key, "wrong"));

        assertFalse(store.removePassword(key, "wrong"));
        assertTrue(store.isLocked(key));

        assertTrue(store.removePassword(key, "s3cr3t!"));
        assertFalse(store.isLocked(key));
        assertFalse(store.verify(key, "s3cr3t!"));
    }

    @Test
    public void samePasswordUsesDistinctRandomSalts() {
        String key1 = "MainSettings::Passwords";
        String key2 = "MainSettings::Downloads";

        assertTrue(store.setPassword(key1, "shared-pass"));
        assertTrue(store.setPassword(key2, "shared-pass"));

        assertNotEquals(prefs.getString(key1, null), prefs.getString(key2, null));
    }

    @Test
    public void emptyInputsAreRejected() {
        assertFalse(store.setPassword("MainSettings::Privacy", ""));
        assertFalse(store.setPassword("", "abc"));
        assertFalse(store.isLocked("MainSettings::Privacy"));
        assertFalse(store.verify("MainSettings::Privacy", ""));
    }
}
