package io.github.bravesettingslock.crypto;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Stores per-item salted PBKDF2-HMAC-SHA256 password hashes inside Brave's app-private
 * SharedPreferences so locking works identically under Vector, LSPatch Manager, and LSPatch
 * Integrated mode.
 */
public final class PasswordStore {
    public static final String PREFS_NAME = "brave_settings_lock_prefs";

    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int ITERATIONS = 16_384;
    private static final int KEY_LENGTH_BITS = 256;
    private static final int SALT_BYTES = 16;
    private static final String SEPARATOR = ":";

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final SharedPreferences prefs;

    public PasswordStore(Context context) {
        this(context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE));
    }

    public PasswordStore(SharedPreferences prefs) {
        this.prefs = Objects.requireNonNull(prefs, "prefs");
    }

    public boolean isLocked(String key) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        String stored = prefs.getString(key, null);
        return stored != null && stored.indexOf(':') > 0;
    }

    public boolean setPassword(String key, String password) {
        if (key == null || key.isEmpty() || password == null || password.isEmpty()) {
            return false;
        }
        byte[] salt = new byte[SALT_BYTES];
        SECURE_RANDOM.nextBytes(salt);
        byte[] hash = deriveKey(password.toCharArray(), salt);
        String encoded =
                Base64.getEncoder().encodeToString(salt)
                        + SEPARATOR
                        + Base64.getEncoder().encodeToString(hash);
        prefs.edit().putString(key, encoded).commit();
        return true;
    }

    public boolean verify(String key, String candidate) {
        if (key == null || key.isEmpty() || candidate == null || candidate.isEmpty()) {
            return false;
        }
        String stored = prefs.getString(key, null);
        if (stored == null) {
            return false;
        }
        int sep = stored.indexOf(':');
        if (sep <= 0 || sep >= stored.length() - 1) {
            return false;
        }
        try {
            byte[] salt = Base64.getDecoder().decode(stored.substring(0, sep));
            byte[] expectedHash = Base64.getDecoder().decode(stored.substring(sep + 1));
            byte[] actualHash = deriveKey(candidate.toCharArray(), salt);
            return MessageDigest.isEqual(expectedHash, actualHash);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public boolean removePassword(String key, String candidate) {
        if (!verify(key, candidate)) {
            return false;
        }
        prefs.edit().remove(key).commit();
        return true;
    }

    private static byte[] deriveKey(char[] password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, KEY_LENGTH_BITS);
        try {
            SecretKeyFactory factory;
            try {
                factory = SecretKeyFactory.getInstance(ALGORITHM);
            } catch (GeneralSecurityException fallback) {
                factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
            }
            return factory.generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 unavailable", e);
        } finally {
            spec.clearPassword();
        }
    }
}
