package com.manydesigns.crypto;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.*;

/**
 * The symmetric keys used by {@link CryptoService}. The first key encrypts new data; all the keys can decrypt, so
 * that keys can be rotated by putting a new key first and keeping the old ones until the data has been re-encrypted.
 * Each key is identified by an id derived from the key itself, that is stored with the encrypted data.
 *
 * The legacy key, if any, decrypts data written by Portofino before 4.3 (AES/ECB with a key derived from the
 * passphrase with SHA-1).
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public final class KeyRing {

    public static final String KEY_ALGORITHM = "AES";
    public static final int KEY_LENGTH = 32;
    public static final int KEY_ID_LENGTH = 16;
    public static final int PBKDF2_ITERATIONS = 600000;

    private final List<SecretKey> keys;
    private final Map<String, SecretKey> keysById = new HashMap<>();
    private final SecretKey legacyKey;
    private final boolean legacyWrite;

    public KeyRing(List<SecretKey> keys, SecretKey legacyKey, boolean legacyWrite) throws GeneralSecurityException {
        this.keys = Collections.unmodifiableList(new ArrayList<>(keys));
        for (SecretKey key : keys) {
            keysById.putIfAbsent(keyId(key), key);
        }
        this.legacyKey = legacyKey;
        this.legacyWrite = legacyWrite;
        if (legacyWrite && legacyKey == null) {
            throw new GeneralSecurityException("Writing in the legacy format requires a passphrase");
        }
    }

    public SecretKey getActiveKey() throws GeneralSecurityException {
        if (keys.isEmpty()) {
            throw new GeneralSecurityException("No encryption key configured");
        }
        return keys.get(0);
    }

    public String getActiveKeyId() throws GeneralSecurityException {
        return keyId(getActiveKey());
    }

    public SecretKey getKey(String keyId) throws GeneralSecurityException {
        SecretKey key = keysById.get(keyId);
        if (key == null) {
            throw new GeneralSecurityException("Unknown encryption key id: " + keyId);
        }
        return key;
    }

    public List<SecretKey> getKeys() {
        return keys;
    }

    public SecretKey getLegacyKey() throws GeneralSecurityException {
        if (legacyKey == null) {
            throw new GeneralSecurityException(
                    "Data encrypted in the legacy format can only be decrypted with a passphrase");
        }
        return legacyKey;
    }

    public boolean isLegacyWrite() {
        return legacyWrite;
    }

    /**
     * Derives from the key an identifier that can be stored with the data, without revealing the key.
     */
    public static String keyId(SecretKey key) throws GeneralSecurityException {
        byte[] mac = hmac(key.getEncoded(), "com.manydesigns.crypto.key-id");
        return HexFormat.of().formatHex(mac, 0, KEY_ID_LENGTH / 2);
    }

    /**
     * Derives a subkey for a different use (e.g. computing deterministic IVs), so the same key is never used with
     * two algorithms.
     */
    static byte[] deriveKey(SecretKey key, String purpose) throws GeneralSecurityException {
        return hmac(key.getEncoded(), purpose);
    }

    static byte[] hmac(byte[] key, String data) throws GeneralSecurityException {
        return hmac(key, data.getBytes(StandardCharsets.UTF_8));
    }

    static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(data);
    }

    public static SecretKey newKey(byte[] key) throws GeneralSecurityException {
        if (key.length != KEY_LENGTH) {
            throw new GeneralSecurityException("Encryption keys must be " + KEY_LENGTH + " bytes long, not " + key.length);
        }
        return new SecretKeySpec(key, KEY_ALGORITHM);
    }

    /**
     * Derives a 256 bit AES key from a passphrase with PBKDF2-HMAC-SHA256.
     */
    public static SecretKey keyFromPassphrase(String passphrase, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH * 8);
        try {
            byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return new SecretKeySpec(key, KEY_ALGORITHM);
        } finally {
            spec.clearPassword();
        }
    }

    /**
     * The key used by Portofino before 4.3: the first 128 bits of the SHA-1 digest of the passphrase.
     */
    public static SecretKey legacyKeyFromPassphrase(String passphrase) throws GeneralSecurityException {
        byte[] key = MessageDigest.getInstance("SHA-1").digest(passphrase.getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(Arrays.copyOf(key, 16), KEY_ALGORITHM);
    }
}
