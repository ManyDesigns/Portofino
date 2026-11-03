package com.manydesigns.elements.blobs;

import com.manydesigns.crypto.CryptoService;
import com.manydesigns.crypto.KeyManager;
import com.manydesigns.elements.DefaultFieldEncrypter;
import com.manydesigns.elements.DeterministicFieldEncrypter;
import org.apache.commons.configuration2.BaseConfiguration;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

import static org.testng.Assert.*;

public class EncryptedBlobsTest {

    @BeforeClass
    public void initKeys() throws Exception {
        if (KeyManager.isActive()) {
            return;
        }
        Path dir = Files.createTempDirectory("crypto");
        Files.writeString(dir.resolve("passphrase"), "correct horse battery staple");
        BaseConfiguration configuration = new BaseConfiguration();
        configuration.setProperty("com.manydesigns.crypto.algorithm", "SIM");
        configuration.setProperty("com.manydesigns.crypto.location", dir.toString());
        configuration.setProperty("com.manydesigns.crypto.passphrase", "passphrase");
        KeyManager.init(configuration);
    }

    @Test
    public void blobs() throws Exception {
        File dir = Files.createTempDirectory("blobs").toFile();
        HierarchicalBlobManager manager =
                new HierarchicalBlobManager(dir, "blob-{0}.properties", "blob-{0}.data");
        byte[] contents = new byte[200000];
        new Random(7).nextBytes(contents);

        Blob blob = new Blob("abcdef123456");
        blob.setFilename("document.pdf");
        blob.setSize(contents.length);
        blob.setEncryptionType("AES");
        blob.setInputStream(new ByteArrayInputStream(contents));
        manager.save(blob);

        File dataFile = manager.getDataFile(blob.getCode());
        assertEquals(dataFile.length(), CryptoService.getInstance().getFileSize((long) contents.length).longValue());

        Blob loaded = new Blob("abcdef123456");
        manager.loadMetadata(loaded);
        assertTrue(loaded.isEncrypted());
        assertEquals(loaded.getSize(), contents.length);
        try (InputStream in = manager.openStream(loaded)) {
            assertEquals(in.readAllBytes(), contents);
        }

        //The old flat layout decrypts too
        SimpleBlobManager simple = new SimpleBlobManager(dir, "blob-{0}.properties", "blob-{0}.data");
        Blob flat = new Blob("123456abcdef");
        flat.setFilename("flat.txt");
        flat.setEncryptionType("AES");
        flat.setInputStream(new ByteArrayInputStream(contents));
        simple.save(flat);
        Blob flatLoaded = new Blob("123456abcdef");
        simple.loadMetadata(flatLoaded);
        try (InputStream in = simple.openStream(flatLoaded)) {
            assertEquals(in.readAllBytes(), contents);
        }
    }

    @Test
    public void fields() {
        DefaultFieldEncrypter encrypter = new DefaultFieldEncrypter();
        String encrypted = encrypter.encrypt("secret");
        assertNotEquals(encrypter.encrypt("secret"), encrypted);
        assertEquals(encrypter.decrypt(encrypted), "secret");
        assertFalse(encrypter.isSearchable());
        assertNull(encrypter.encrypt(null));
        assertThrows(IllegalStateException.class, () -> encrypter.decrypt("pf1:0000000000000000:AAAA"));

        DeterministicFieldEncrypter deterministic = new DeterministicFieldEncrypter();
        assertEquals(deterministic.encrypt("secret"), deterministic.encrypt("secret"));
        assertEquals(deterministic.decrypt(deterministic.encrypt("secret")), "secret");
        assertEquals(encrypter.decrypt(deterministic.encrypt("secret")), "secret");
        assertTrue(deterministic.isSearchable());
    }
}
