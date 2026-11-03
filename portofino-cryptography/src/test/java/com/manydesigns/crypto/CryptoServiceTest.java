package com.manydesigns.crypto;

import org.apache.commons.configuration2.BaseConfiguration;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;

import javax.crypto.SecretKey;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Random;

import static org.testng.Assert.*;

public class CryptoServiceTest {

    private static final String PASSPHRASE = "correct horse battery staple";

    @AfterMethod
    public void tearDown() {
        KeyManager.reset();
    }

    static SecretKey randomKey() throws GeneralSecurityException {
        byte[] key = new byte[KeyRing.KEY_LENGTH];
        new SecureRandom().nextBytes(key);
        return KeyRing.newKey(key);
    }

    static CryptoService service(SecretKey... keys) throws GeneralSecurityException {
        return new CryptoService(new KeyRing(List.of(keys), KeyRing.legacyKeyFromPassphrase(PASSPHRASE), false));
    }

    //Encrypts like Portofino 4.2
    static String legacyEncrypt(String value) throws GeneralSecurityException {
        byte[] encrypted = CryptoService.encrypt(
                value.getBytes(), "AES", KeyRing.legacyKeyFromPassphrase(PASSPHRASE));
        return Base64.getEncoder().encodeToString(encrypted);
    }

    @Test
    public void strings() throws Exception {
        CryptoService service = service(randomKey());
        String value = "RSSMRA80A01H501U àèìòù €";
        String encrypted = service.encrypt(value);
        assertTrue(encrypted.startsWith(CryptoService.FIELD_PREFIX));
        assertTrue(CryptoService.isCurrentFormat(encrypted));
        assertNotEquals(service.encrypt(value), encrypted, "the IV must be random");
        assertEquals(service.decrypt(encrypted), value);
        assertEquals(service.decrypt(service.encrypt("")), "");

        String deterministic = service.encryptDeterministic(value);
        assertTrue(deterministic.startsWith(CryptoService.DETERMINISTIC_FIELD_PREFIX));
        assertEquals(service.encryptDeterministic(value), deterministic);
        assertNotEquals(service.encryptDeterministic(value + "!"), deterministic);
        assertEquals(service.decrypt(deterministic), value);
    }

    @Test
    public void tamperedStrings() throws Exception {
        CryptoService service = service(randomKey());
        String encrypted = service.encrypt("secret");
        int separator = encrypted.lastIndexOf(':');
        byte[] data = Base64.getDecoder().decode(encrypted.substring(separator + 1));
        data[data.length - 1] ^= 1;
        String tampered = encrypted.substring(0, separator + 1) + Base64.getEncoder().encodeToString(data);
        assertThrows(GeneralSecurityException.class, () -> service.decrypt(tampered));
        //The key id and format are authenticated
        String otherFormat = CryptoService.DETERMINISTIC_FIELD_PREFIX + encrypted.substring(CryptoService.FIELD_PREFIX.length());
        assertThrows(GeneralSecurityException.class, () -> service.decrypt(otherFormat));
        assertThrows(GeneralSecurityException.class, () -> service.decrypt("pf1:nokey"));
        assertThrows(GeneralSecurityException.class, () -> service.decrypt(service(randomKey()).encrypt("secret")));
    }

    @Test
    public void legacyStrings() throws Exception {
        CryptoService service = service(randomKey());
        String legacy = legacyEncrypt("secret");
        assertFalse(CryptoService.isCurrentFormat(legacy));
        assertEquals(service.decrypt(legacy), "secret");

        CryptoService legacyWriter = new CryptoService(new KeyRing(
                List.of(randomKey()), KeyRing.legacyKeyFromPassphrase(PASSPHRASE), true));
        assertEquals(legacyWriter.encrypt("secret"), legacy);
        assertTrue(legacyWriter.isLegacyWrite());

        CryptoService withoutLegacyKey = new CryptoService(new KeyRing(List.of(randomKey()), null, false));
        assertThrows(GeneralSecurityException.class, () -> withoutLegacyKey.decrypt(legacy));
    }

    @Test
    public void keyRotation() throws Exception {
        SecretKey oldKey = randomKey();
        SecretKey newKey = randomKey();
        String oldValue = service(oldKey).encrypt("secret");
        CryptoService rotated = service(newKey, oldKey);
        assertEquals(rotated.decrypt(oldValue), "secret");
        String newValue = rotated.encrypt("secret");
        assertTrue(newValue.startsWith(CryptoService.FIELD_PREFIX + KeyRing.keyId(newKey) + ":"));
        assertThrows(GeneralSecurityException.class, () -> service(oldKey).decrypt(newValue));
    }

    @Test
    public void streams() throws Exception {
        CryptoService service = service(randomKey());
        Random random = new Random(42);
        int segment = SegmentedCipherStreams.SEGMENT_SIZE;
        for (int size : new int[] { 0, 1, 15, 16, segment - 1, segment, segment + 1, 3 * segment, 3 * segment + 17 }) {
            byte[] plaintext = new byte[size];
            random.nextBytes(plaintext);
            byte[] encrypted = service.encrypt(plaintext);
            assertEquals(encrypted.length, service.getFileSize((long) size).longValue(), "size " + size);
            assertFalse(Arrays.equals(service.encrypt(plaintext), encrypted));
            assertEquals(service.decrypt(encrypted), plaintext, "size " + size);
            //Read one byte at a time
            try (InputStream in = service.decrypt(new ByteArrayInputStream(encrypted))) {
                for (int i = 0; i < size; i++) {
                    assertEquals(in.read(), plaintext[i] & 0xff);
                }
                assertEquals(in.read(), -1);
            }
        }
    }

    @Test
    public void tamperedStreams() throws Exception {
        CryptoService service = service(randomKey());
        int segment = SegmentedCipherStreams.SEGMENT_SIZE;
        byte[] plaintext = new byte[2 * segment + 100];
        new Random(1).nextBytes(plaintext);
        byte[] encrypted = service.encrypt(plaintext);
        int header = SegmentedCipherStreams.headerLength(KeyRing.KEY_ID_LENGTH);

        byte[] flipped = encrypted.clone();
        flipped[header + segment + 5] ^= 1;
        assertThrows(IOException.class, () -> service.decrypt(flipped));

        //Truncated at a segment boundary: the last segment is missing
        byte[] truncated = Arrays.copyOf(encrypted, header + 2 * (segment + SegmentedCipherStreams.TAG_LENGTH));
        assertThrows(IOException.class, () -> service.decrypt(truncated));
        assertThrows(IOException.class, () -> service.decrypt(Arrays.copyOf(encrypted, header)));

        //Segments swapped
        byte[] swapped = encrypted.clone();
        int length = segment + SegmentedCipherStreams.TAG_LENGTH;
        System.arraycopy(encrypted, header, swapped, header + length, length);
        System.arraycopy(encrypted, header + length, swapped, header, length);
        assertThrows(IOException.class, () -> service.decrypt(swapped));

        //Header (nonce prefix) changed
        byte[] badHeader = encrypted.clone();
        badHeader[header - 1] ^= 1;
        assertThrows(IOException.class, () -> service.decrypt(badHeader));
    }

    @Test
    public void legacyStreams() throws Exception {
        byte[] plaintext = "legacy blob contents".getBytes(StandardCharsets.UTF_8);
        byte[] legacy = CryptoService.encrypt(new ByteArrayInputStream(plaintext), "AES",
                KeyRing.legacyKeyFromPassphrase(PASSPHRASE)).readAllBytes();
        assertEquals(service(randomKey()).decrypt(legacy), plaintext);
    }

    @Test
    public void keyManager() throws Exception {
        Path dir = Files.createTempDirectory("crypto");
        Files.writeString(dir.resolve("passphrase"), PASSPHRASE);
        BaseConfiguration configuration = new BaseConfiguration();
        configuration.setProperty("com.manydesigns.crypto.algorithm", "SIM");
        configuration.setProperty("com.manydesigns.crypto.location", dir.toString());
        configuration.setProperty("com.manydesigns.crypto.passphrase", "passphrase");

        //Check file written by Portofino 4.2
        String path = dir.resolve("passphrase").toString();
        java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
        digest.update(path.getBytes(StandardCharsets.UTF_8));
        Files.writeString(dir.resolve("passphrase.sum"), CryptoUtils.getStringChecksum(digest, PASSPHRASE));

        KeyManager.init(configuration);
        CryptoService service = CryptoService.getInstance();
        String legacy = legacyEncrypt("secret");
        assertEquals(service.decrypt(legacy), "secret");
        String fromPassphrase = service.encrypt("secret");
        assertEquals(service.decrypt(fromPassphrase), "secret");
        assertTrue(Files.readString(dir.resolve("passphrase.sum")).startsWith("v2:"));

        //Upgraded check file
        KeyManager.reset();
        KeyManager.init(configuration);

        //Wrong passphrase
        KeyManager.reset();
        Files.writeString(dir.resolve("passphrase"), PASSPHRASE + "!");
        assertThrows(InvalidPassphraseException.class, () -> KeyManager.init(configuration));
        Files.writeString(dir.resolve("passphrase"), PASSPHRASE);

        //Key file: the first key encrypts, the passphrase still decrypts existing data
        KeyManager.reset();
        SecretKey key = randomKey();
        Files.writeString(dir.resolve("keys"), "# active key\n" +
                Base64.getEncoder().encodeToString(key.getEncoded()) + "\n");
        configuration.setProperty("com.manydesigns.crypto.key", "keys");
        KeyManager.init(configuration);
        assertEquals(KeyManager.getInstance().getKeyRing().getActiveKeyId(), KeyRing.keyId(key));
        assertEquals(service.decrypt(fromPassphrase), "secret");
        assertEquals(service.decrypt(legacy), "secret");
        assertTrue(service.encrypt("secret").startsWith(CryptoService.FIELD_PREFIX + KeyRing.keyId(key)));

        //Key file only
        KeyManager.reset();
        configuration.clearProperty("com.manydesigns.crypto.passphrase");
        KeyManager.init(configuration);
        assertEquals(service.decrypt(service.encrypt("secret")), "secret");
        assertThrows(GeneralSecurityException.class, () -> service.decrypt(legacy));

        //Not configured: no silent fallback to clear text
        KeyManager.reset();
        KeyManager.init(new BaseConfiguration());
        assertThrows(GeneralSecurityException.class, () -> service.encrypt("secret"));
        assertThrows(GeneralSecurityException.class, () -> service.encrypt(new ByteArrayInputStream(new byte[1])));
    }
}
