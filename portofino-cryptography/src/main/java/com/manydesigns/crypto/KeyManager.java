package com.manydesigns.crypto;

import org.apache.commons.configuration2.Configuration;
import javax.crypto.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class KeyManager {

    public static final Logger logger = LoggerFactory.getLogger(KeyManager.class);

    private static final String PROPERTY_ALG = "com.manydesigns.crypto.algorithm";
    private static final String PROPERTY_PRIVATE_KEY = "com.manydesigns.crypto.private.key";
    private static final String PROPERTY_PUBLIC_KEY = "com.manydesigns.crypto.public.key";
    private static final String PROPERTY_PRIVATE_KEY_DELETE = "com.manydesigns.crypto.delete.key";
    private static final String PROPERTY_PASSPHRASE = "com.manydesigns.crypto.passphrase";
    private static final String PROPERTY_SECURITY_LOCATION = "com.manydesigns.crypto.location";
    private static final String PROPERTY_KEY = "com.manydesigns.crypto.key";
    private static final String PROPERTY_SALT = "com.manydesigns.crypto.salt";
    private static final String PROPERTY_LEGACY_WRITE = "com.manydesigns.crypto.legacy.write";

    private static final String ASYMMETRIC_ALG = "ASIM";
    private static final String SYMMETRIC_ALG = "SIM";

    private static final String DEFAULT_SALT = "com.manydesigns.crypto";
    private static final String KEY_ID_CHECKSUM_PREFIX = "v2:";

    private SecretKey simmK;
    private PublicKey pbK;
    private PrivateKey prK;
    private KeyRing keyRing;
    private String algo;
    private static KeyManager single;

    private KeyManager(Configuration configuration) throws GeneralSecurityException, IOException, InvalidPassphraseException, InvalidSettingsException {
        algo = configuration.getString(PROPERTY_ALG);

        if (algo == null) {
            logger.warn("No " + PROPERTY_ALG + " defined, KeyManager will not be initialized ");
            return;
        }

        boolean autoDelete = configuration.getBoolean(PROPERTY_PRIVATE_KEY_DELETE, false);
        String securityLocation = configuration.getString(PROPERTY_SECURITY_LOCATION);

        if( StringUtils.trimToNull(securityLocation)==null )
            throw new InvalidSettingsException("Required property "+PROPERTY_SECURITY_LOCATION+" is invalid or empty");

        if (algo.equals(ASYMMETRIC_ALG)) {
            String publicKeyPath = securityLocation + "/" + configuration.getString(PROPERTY_PUBLIC_KEY);
            String privateKeyPath = securityLocation + "/" + configuration.getString(PROPERTY_PRIVATE_KEY);
            this.prK = getPrivateKey(privateKeyPath);
            this.pbK = getPublicKey(publicKeyPath);
            this.simmK = null;
            checkOrSaveHash(privateKeyPath, this.prK.toString());
            if (autoDelete)
                CryptoUtils.secureDeleteFile(privateKeyPath);
        } else {
            if (algo.equals(SYMMETRIC_ALG)) {
                List<SecretKey> keys = new ArrayList<>();
                String keyFile = StringUtils.trimToNull(configuration.getString(PROPERTY_KEY));
                if (keyFile != null) {
                    String keyPath = securityLocation + "/" + keyFile;
                    keys.addAll(getKeys(keyPath));
                    if (autoDelete)
                        CryptoUtils.secureDeleteFile(keyPath);
                }

                String passphraseFile = StringUtils.trimToNull(configuration.getString(PROPERTY_PASSPHRASE));
                if (passphraseFile != null) {
                    String passphrasePath = securityLocation + "/" + passphraseFile;
                    String strK = getPassPhrase(passphrasePath);
                    CryptoUtils.checkPassphrase(strK);

                    String salt = configuration.getString(PROPERTY_SALT, DEFAULT_SALT);
                    SecretKey derivedKey = KeyRing.keyFromPassphrase(strK, salt.getBytes(StandardCharsets.UTF_8));
                    checkOrSaveKeyId(passphrasePath, strK, derivedKey);
                    //With a key file, the key derived from the passphrase only decrypts existing data
                    keys.add(derivedKey);
                    this.simmK = KeyRing.legacyKeyFromPassphrase(strK);

                    if (autoDelete)
                        CryptoUtils.secureDeleteFile(passphrasePath);
                }

                if (keys.isEmpty()) {
                    throw new InvalidSettingsException(
                            SYMMETRIC_ALG + " requires the property " + PROPERTY_KEY + " or " + PROPERTY_PASSPHRASE);
                }
                boolean legacyWrite = configuration.getBoolean(PROPERTY_LEGACY_WRITE, false);
                if (legacyWrite) {
                    logger.warn(PROPERTY_LEGACY_WRITE + " is enabled: data is encrypted with AES/ECB, " +
                            "which doesn't protect its integrity and reveals repeated values");
                }
                this.keyRing = new KeyRing(keys, this.simmK, legacyWrite);
                logger.info("Encryption key id: " + keyRing.getActiveKeyId());
            } else {
                throw new InvalidSettingsException(algo + " not supported, possible values are: " + SYMMETRIC_ALG + " | " + ASYMMETRIC_ALG);
            }
        }
    }

    /**
     * Checks that the passphrase is the same used the last time, so that data is not encrypted with different keys.
     * The check file contains the id of the derived key, which is costly to compute from a guessed passphrase;
     * check files written by previous versions (an unsalted hash of the passphrase) are upgraded.
     */
    private void checkOrSaveKeyId(String path, String passphrase, SecretKey derivedKey) throws IOException, GeneralSecurityException, InvalidPassphraseException {
        File checksumFile = new File(path + ".sum");
        String keyId = KEY_ID_CHECKSUM_PREFIX + KeyRing.keyId(derivedKey);

        if (checksumFile.exists()) {
            String current = StringUtils.trimToEmpty(CryptoUtils.getKey(checksumFile.getAbsolutePath()));
            if (keyId.equals(current)) {
                return;
            }
            if (!current.startsWith(KEY_ID_CHECKSUM_PREFIX) && current.equals(legacyChecksum(path, passphrase))) {
                logger.info("Upgrading passphrase check file " + checksumFile.getAbsolutePath());
            } else {
                throw new InvalidPassphraseException("Checksum test failed, passphrase differs from last one used file: " + checksumFile.getAbsolutePath());
            }
        }
        try (PrintWriter pw = new PrintWriter(checksumFile)) {
            pw.print(keyId);
        }
    }

    private static String legacyChecksum(String path, String key) throws IOException, GeneralSecurityException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(path.getBytes(StandardCharsets.UTF_8));
        return CryptoUtils.getStringChecksum(digest, key);
    }

    private void checkOrSaveHash(String path, String key) throws IOException, GeneralSecurityException, InvalidPassphraseException {
        File checksumFile = new File(path + ".sum");

        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(path.getBytes(StandardCharsets.UTF_8));
        String checksum = CryptoUtils.getStringChecksum(digest, key);

        if (checksumFile.exists()) {
            String current = StringUtils.trimToEmpty(CryptoUtils.getKey(checksumFile.getAbsolutePath()));

            if (!checksum.equals(current))
                throw new InvalidPassphraseException("Checksum test failed, passphrase differs from last one used file: " + checksumFile.getAbsolutePath());
        } else {
            try (PrintWriter pw = new PrintWriter(checksumFile);) {
                pw.print(checksum);
            }
        }
    }

    public static KeyManager init(Configuration configuration) throws IOException, GeneralSecurityException, InvalidPassphraseException, InvalidSettingsException {
        if (isActive())
            throw new GeneralSecurityException("Key manager already initialized");
        single = new KeyManager(configuration);
        return getInstance();
    }

    public static KeyManager getInstance() throws GeneralSecurityException {
        if (single == null)
            throw new GeneralSecurityException("Key manager not initialized");
        return single;
    }

    public static boolean isActive() {
        return single != null;
    }

    static void reset() {
        single = null;
    }

    /**
     * @return the key used before Portofino 4.3, which only decrypts existing data. See {@link #getKeyRing()}.
     */
    public SecretKey getSimmK() {
        return this.simmK;
    }

    /**
     * @return the symmetric keys, or null if symmetric encryption is not configured.
     */
    public KeyRing getKeyRing() {
        return this.keyRing;
    }

    public PublicKey getPbKey() {
        return this.pbK;
    }

    public PrivateKey getPrKey() {
        return this.prK;
    }

    public String getAlgo() {
        return this.algo;
    }

    private static PrivateKey getPrivateKey(String filename) throws IOException, GeneralSecurityException {
        String privateKeyPEM = CryptoUtils.getKey(filename);
        return getPrivateKeyFromString(privateKeyPEM);
    }

    private static PrivateKey getPrivateKeyFromString(String key) throws IOException, GeneralSecurityException {
        String privateKeyPEM = key;
        privateKeyPEM = privateKeyPEM.replace("-----BEGIN PRIVATE KEY-----\n", "");
        privateKeyPEM = privateKeyPEM.replace("-----END PRIVATE KEY-----", "");
        byte[] encoded = Base64.getDecoder().decode(privateKeyPEM.getBytes());
        KeyFactory kf = KeyFactory.getInstance("RSA");
        PKCS8EncodedKeySpec keySpec = new PKCS8EncodedKeySpec(encoded);
        return kf.generatePrivate(keySpec);
    }

    private static PublicKey getPublicKey(String filename) throws IOException, GeneralSecurityException {
        String publicKeyPEM = CryptoUtils.getKey(filename);
        return getPublicKeyFromString(publicKeyPEM);
    }

    private static PublicKey getPublicKeyFromString(String key) throws IOException, GeneralSecurityException {
        String publicKeyPEM = key;
        publicKeyPEM = publicKeyPEM.replace("-----BEGIN PUBLIC KEY-----\n", "");
        publicKeyPEM = publicKeyPEM.replace("-----END PUBLIC KEY-----", "");
        byte[] encoded = Base64.getDecoder().decode(publicKeyPEM.getBytes());
        KeyFactory kf = KeyFactory.getInstance("RSA");
        return kf.generatePublic(new X509EncodedKeySpec(encoded));
    }

    /**
     * Reads the AES-256 keys from a file, one per line in base64 (e.g. generated with openssl rand -base64 32).
     * The first key encrypts, the others only decrypt. Empty lines and lines starting with # are ignored.
     */
    private static List<SecretKey> getKeys(String keyPath) throws IOException, GeneralSecurityException {
        List<SecretKey> keys = new ArrayList<>();
        for (String line : Files.readAllLines(Paths.get(keyPath), StandardCharsets.UTF_8)) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            try {
                keys.add(KeyRing.newKey(Base64.getDecoder().decode(line)));
            } catch (IllegalArgumentException e) {
                throw new GeneralSecurityException("Invalid key in " + keyPath + ": keys must be encoded in base64");
            }
        }
        if (keys.isEmpty()) {
            throw new GeneralSecurityException("No keys in " + keyPath);
        }
        return keys;
    }

    private String getPassPhrase(String passphrasePath) throws IOException, InvalidPassphraseException {
        logger.info("Retrieving passphrase");
        StringBuilder passPhrase = new StringBuilder();

        try (BufferedReader br = new BufferedReader(new FileReader(passphrasePath))) {
            String line;
            while ((line = br.readLine()) != null) {
                passPhrase.append(line);
            }
        } catch (IOException e) {
            logger.error("getPassPhrase: " + e.getMessage(), e);
            throw e;
        }
        return passPhrase.toString();
    }
}