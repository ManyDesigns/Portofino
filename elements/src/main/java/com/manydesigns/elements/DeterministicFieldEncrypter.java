package com.manydesigns.elements;

import com.manydesigns.crypto.CryptoService;
import org.apache.commons.lang3.StringUtils;

/**
 * Encrypts values so that equal values produce the same ciphertext, which makes the property searchable (by exact
 * match) at the cost of revealing which records have the same value. Use it with
 * <code>@Encrypted("com.manydesigns.elements.DeterministicFieldEncrypter")</code> only on properties that need to be
 * searched.
 */
public class DeterministicFieldEncrypter extends DefaultFieldEncrypter {

    @Override
    public String encrypt(String value) {
        if(StringUtils.trimToNull(value) == null){
            return value;
        }
        try {
            return CryptoService.getInstance().encryptDeterministic(value);
        } catch (Exception e) {
            throw new IllegalStateException("Could not encrypt value: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean isSearchable() {
        return true;
    }
}
