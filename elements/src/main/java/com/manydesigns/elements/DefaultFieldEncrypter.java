package com.manydesigns.elements;

import com.manydesigns.crypto.CryptoService;
import com.manydesigns.elements.FieldEncrypter;
import org.apache.commons.lang3.StringUtils;

/**
 * Encrypts values with {@link CryptoService}, with a random IV: equal values produce different ciphertexts, so
 * encrypted properties can't be searched. Use {@link DeterministicFieldEncrypter} for properties that must be
 * searchable.
 *
 * If a value can't be encrypted or decrypted, an exception is thrown, so that the value is neither stored in clear
 * nor shown (and saved again) in its encrypted form.
 */
public class DefaultFieldEncrypter implements FieldEncrypter {

    public String encrypt(String value) {
        if(StringUtils.trimToNull(value) == null){
            return value;
        }
        try {
            return CryptoService.getInstance().encrypt(value);
        } catch (Exception e) {
            throw new IllegalStateException("Could not encrypt value: " + e.getMessage(), e);
        }
    }

    public String decrypt(String value) {
        if(StringUtils.trimToNull(value) == null){
            return value;
        }
        try {
            return CryptoService.getInstance().decrypt(value);
        } catch (Exception e) {
            throw new IllegalStateException("Could not decrypt value: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean isSearchable() {
        //The legacy format (AES/ECB) is deterministic
        return CryptoService.getInstance().isLegacyWrite();
    }
}
