package com.manydesigns.elements;

public interface FieldEncrypter {

  public String encrypt(String value);

  public String decrypt(String value);

  /**
   * Returns true if equal values are encrypted to the same ciphertext, so that encrypted columns can be searched
   * by encrypting the value to look for. If false, no search field is shown for the property.
   */
  default boolean isSearchable() {
    return true;
  }
}
