package com.manydesigns.crypto;

import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * Encrypts strings (e.g. database columns) and streams (e.g. blobs) with AES-256-GCM, which provides
 * confidentiality and integrity.
 *
 * Strings are encrypted as <code>pf1:&lt;key id&gt;:&lt;base64(IV | ciphertext | tag)&gt;</code> with a random IV,
 * so equal values produce different ciphertexts. {@link #encryptDeterministic(String)} produces
 * <code>pf1d:...</code> values with an IV derived from the value, so that equal values produce equal ciphertexts
 * and can be searched, at the cost of revealing which values are equal. Streams use the format described in
 * {@link SegmentedCipherStreams}.
 *
 * Values and streams written by Portofino before 4.3 (AES/ECB) are recognized and decrypted with the legacy key,
 * and are re-encrypted in the new format when they are saved again. Encryption in the legacy format can be enabled
 * with the property com.manydesigns.crypto.legacy.write, but it's not recommended.
 *
 * Unless a {@link KeyRing} is passed to the constructor, the keys are the ones configured in {@link KeyManager}.
 */
public class CryptoService {

  public static final String FIELD_PREFIX = "pf1:";
  public static final String DETERMINISTIC_FIELD_PREFIX = "pf1d:";
  public static final String LEGACY_TRANSFORMATION = "AES/ECB/PKCS5Padding";
  public static final String TRANSFORMATION = "AES/GCM/NoPadding";
  public static final int IV_LENGTH = 12;
  public static final int TAG_LENGTH = 16;

  private static final String DETERMINISTIC_IV_PURPOSE = "com.manydesigns.crypto.deterministic-iv";
  private static final SecureRandom random = new SecureRandom();
  private static final CryptoService single = new CryptoService();

  private final String typeAlgo = "AES";
  private final KeyRing keyRing;

  public CryptoService() {
    this(null);
  }

  public CryptoService(KeyRing keyRing) {
    this.keyRing = keyRing;
  }

  public String getTypeAlgo(){
    return typeAlgo;
  }

  public static CryptoService getInstance() {
    return single;
  }

  protected KeyRing getKeyRing() throws GeneralSecurityException {
    if (keyRing != null) {
      return keyRing;
    }
    KeyRing configured = KeyManager.getInstance().getKeyRing();
    if (configured == null) {
      throw new GeneralSecurityException("Symmetric encryption is not configured: set the properties " +
              "com.manydesigns.crypto.algorithm = SIM and com.manydesigns.crypto.key or " +
              "com.manydesigns.crypto.passphrase");
    }
    return configured;
  }

  public boolean isLegacyWrite() {
    try {
      return getKeyRing().isLegacyWrite();
    } catch (GeneralSecurityException e) {
      return false;
    }
  }

  //**************************************************************************
  // Strings
  //**************************************************************************

  public String encrypt(String decrypted)
    throws GeneralSecurityException, IOException {
    KeyRing keys = getKeyRing();
    if (keys.isLegacyWrite()) {
      return legacyEncrypt(decrypted, keys);
    }
    byte[] iv = new byte[IV_LENGTH];
    random.nextBytes(iv);
    return seal(FIELD_PREFIX, keys, iv, decrypted.getBytes(StandardCharsets.UTF_8));
  }

  /**
   * Encrypts the value so that equal values produce the same ciphertext with the same key, e.g. to look up encrypted
   * columns. The IV is derived from the value with HMAC-SHA256 (as in SIV), so the ciphertext only reveals whether
   * two values are equal.
   */
  public String encryptDeterministic(String decrypted)
    throws GeneralSecurityException, IOException {
    KeyRing keys = getKeyRing();
    if (keys.isLegacyWrite()) {
      return legacyEncrypt(decrypted, keys);
    }
    byte[] plaintext = decrypted.getBytes(StandardCharsets.UTF_8);
    byte[] macKey = KeyRing.deriveKey(keys.getActiveKey(), DETERMINISTIC_IV_PURPOSE);
    byte[] iv = Arrays.copyOf(KeyRing.hmac(macKey, plaintext), IV_LENGTH);
    return seal(DETERMINISTIC_FIELD_PREFIX, keys, iv, plaintext);
  }

  public String decrypt(String encrypted)
    throws GeneralSecurityException, IOException {
    KeyRing keys = getKeyRing();
    String prefix;
    if (encrypted.startsWith(FIELD_PREFIX)) {
      prefix = FIELD_PREFIX;
    } else if (encrypted.startsWith(DETERMINISTIC_FIELD_PREFIX)) {
      prefix = DETERMINISTIC_FIELD_PREFIX;
    } else {
      return legacyDecrypt(encrypted, keys);
    }
    int separator = encrypted.indexOf(':', prefix.length());
    if (separator < 0) {
      throw new GeneralSecurityException("Malformed encrypted value");
    }
    String header = encrypted.substring(0, separator + 1);
    SecretKey key = keys.getKey(encrypted.substring(prefix.length(), separator));
    byte[] data;
    try {
      data = Base64.getDecoder().decode(encrypted.substring(separator + 1));
    } catch (IllegalArgumentException e) {
      throw new GeneralSecurityException("Malformed encrypted value", e);
    }
    if (data.length < IV_LENGTH + TAG_LENGTH) {
      throw new GeneralSecurityException("Malformed encrypted value");
    }
    Cipher cipher = Cipher.getInstance(TRANSFORMATION);
    cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH * 8, data, 0, IV_LENGTH));
    cipher.updateAAD(header.getBytes(StandardCharsets.US_ASCII));
    byte[] plaintext = cipher.doFinal(data, IV_LENGTH, data.length - IV_LENGTH);
    return new String(plaintext, StandardCharsets.UTF_8);
  }

  /**
   * Returns true if the value is encrypted in the current format, i.e. it doesn't need to be re-encrypted.
   */
  public static boolean isCurrentFormat(String encrypted) {
    return encrypted != null &&
            (encrypted.startsWith(FIELD_PREFIX) || encrypted.startsWith(DETERMINISTIC_FIELD_PREFIX));
  }

  protected String seal(String prefix, KeyRing keys, byte[] iv, byte[] plaintext) throws GeneralSecurityException {
    String header = prefix + keys.getActiveKeyId() + ":";
    Cipher cipher = Cipher.getInstance(TRANSFORMATION);
    cipher.init(Cipher.ENCRYPT_MODE, keys.getActiveKey(), new GCMParameterSpec(TAG_LENGTH * 8, iv));
    cipher.updateAAD(header.getBytes(StandardCharsets.US_ASCII));
    byte[] ciphertext = cipher.doFinal(plaintext);
    byte[] data = ByteBuffer.allocate(iv.length + ciphertext.length).put(iv).put(ciphertext).array();
    return header + Base64.getEncoder().encodeToString(data);
  }

  //Before 4.3, strings were converted to bytes with the platform's default charset
  protected String legacyEncrypt(String decrypted, KeyRing keys) throws GeneralSecurityException {
    byte[] encrypted = encrypt(decrypted.getBytes(Charset.defaultCharset()), LEGACY_TRANSFORMATION, keys.getLegacyKey());
    return Base64.getEncoder().encodeToString(encrypted);
  }

  protected String legacyDecrypt(String encrypted, KeyRing keys) throws GeneralSecurityException {
    byte[] data;
    try {
      data = Base64.getDecoder().decode(encrypted);
    } catch (IllegalArgumentException e) {
      throw new GeneralSecurityException("Malformed encrypted value", e);
    }
    byte[] decrypted = decrypt(data, LEGACY_TRANSFORMATION, keys.getLegacyKey());
    return new String(decrypted, Charset.defaultCharset());
  }

  //**************************************************************************
  // Bytes and streams
  //**************************************************************************

  public byte[] encrypt(byte[] decrypted)
    throws GeneralSecurityException, IOException {
    try (InputStream in = encrypt(new ByteArrayInputStream(decrypted))) {
      return in.readAllBytes();
    }
  }

  public byte[] decrypt(byte[] encrypted)
    throws GeneralSecurityException, IOException {
    try (InputStream in = decrypt(new ByteArrayInputStream(encrypted))) {
      return in.readAllBytes();
    }
  }

  public InputStream encrypt(InputStream decrypted)
    throws GeneralSecurityException, IOException {
    KeyRing keys = getKeyRing();
    if (keys.isLegacyWrite()) {
      return encrypt(decrypted, LEGACY_TRANSFORMATION, keys.getLegacyKey());
    }
    return SegmentedCipherStreams.encrypt(decrypted, keys.getActiveKey(), keys.getActiveKeyId());
  }

  /**
   * Decrypts a stream. Reading the returned stream throws IOException if the data was tampered with or truncated.
   */
  public InputStream decrypt(InputStream encrypted)
    throws GeneralSecurityException, IOException {
    KeyRing keys = getKeyRing();
    InputStream in = encrypted.markSupported() ? encrypted : new BufferedInputStream(encrypted);
    in.mark(SegmentedCipherStreams.MAGIC.length);
    byte[] start = in.readNBytes(SegmentedCipherStreams.MAGIC.length);
    if (SegmentedCipherStreams.isSegmented(start)) {
      return SegmentedCipherStreams.decrypt(in, keys);
    }
    in.reset();
    return decrypt(in, LEGACY_TRANSFORMATION, keys.getLegacyKey());
  }

  public static byte[] encrypt(byte[] decrypted, String algorithm, SecretKey key)
    throws BadPaddingException, IllegalBlockSizeException, InvalidKeyException, NoSuchPaddingException, NoSuchAlgorithmException {
    Cipher cipher = Cipher.getInstance(algorithm);
    cipher.init(Cipher.ENCRYPT_MODE, key);
    return cipher.doFinal(decrypted);
  }

  public static byte[] decrypt(byte[] encrypted, String algorithm, SecretKey key)
    throws BadPaddingException, IllegalBlockSizeException, InvalidKeyException, NoSuchPaddingException, NoSuchAlgorithmException {
    Cipher cipher = Cipher.getInstance(algorithm);
    cipher.init(Cipher.DECRYPT_MODE, key);
    return cipher.doFinal(encrypted);
  }

  public static InputStream decrypt(InputStream encryptedInputStream, String algorithm, SecretKey key) throws NoSuchPaddingException, NoSuchAlgorithmException, InvalidKeyException {
    Cipher cipher = Cipher.getInstance(algorithm);
    cipher.init(Cipher.DECRYPT_MODE, key);
    return new CipherInputStream(encryptedInputStream, cipher);
  }

  public static InputStream encrypt(InputStream decryptedInputStream, String algorithm, SecretKey key) throws NoSuchPaddingException, NoSuchAlgorithmException, InvalidKeyException {
    Cipher cipher = Cipher.getInstance(algorithm);
    cipher.init(Cipher.ENCRYPT_MODE, key);
    return new CipherInputStream(decryptedInputStream, cipher);
  }

  /**
   * Returns the size of the encrypted stream of a plaintext of the given size.
   */
  public Long getFileSize( Long originalSize ){
    if (isLegacyWrite()) {
      //PKCS#5 padding always adds 1 to 16 bytes
      return (originalSize / 16 + 1) * 16;
    }
    return SegmentedCipherStreams.ciphertextLength(originalSize, KeyRing.KEY_ID_LENGTH);
  }
}
