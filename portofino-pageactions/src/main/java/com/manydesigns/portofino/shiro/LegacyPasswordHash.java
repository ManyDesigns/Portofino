/*
 * Copyright (C) 2005-2025 ManyDesigns srl.  All rights reserved.
 * http://www.manydesigns.com/
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 3 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
package com.manydesigns.portofino.shiro;

import org.apache.shiro.authc.credential.PasswordService;
import org.apache.shiro.lang.codec.Base64;
import org.apache.shiro.lang.codec.Hex;
import org.apache.shiro.lang.util.ByteSource;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * Password hashes of applications created with earlier versions of Portofino: an unsalted digest (MD5, SHA-1,
 * SHA-256, SHA-512, etc.), optionally iterated, encoded as hexadecimal or Base64, or plain text. Used by
 * {@link MigratingPasswordService} to verify existing passwords, which are then replaced with Argon2id hashes.
 * Comparisons take constant time; hexadecimal hashes are compared ignoring case.
 *
 * These hashes are weak: they can be computed very quickly, so stolen hashes can be reversed by brute force, and
 * equal passwords have equal hashes. Use them only to verify existing passwords.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class LegacyPasswordHash implements PasswordService {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public enum Encoding { HEX, BASE64, PLAINTEXT }

    protected final String algorithm;
    protected final Encoding encoding;
    protected final int iterations;

    public LegacyPasswordHash(String algorithm, Encoding encoding) {
        this(algorithm, encoding, 1);
    }

    /**
     * @param algorithm a MessageDigest algorithm, e.g. MD5, SHA-1, SHA-256, SHA-512; ignored for plain text.
     * @param encoding how the hash is stored.
     * @param iterations the number of times the digest is applied (as in Shiro 1's SimpleHash).
     */
    public LegacyPasswordHash(String algorithm, Encoding encoding, int iterations) {
        this.algorithm = algorithm;
        this.encoding = encoding;
        this.iterations = Math.max(1, iterations);
        if (encoding != Encoding.PLAINTEXT) {
            try {
                MessageDigest.getInstance(algorithm);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalArgumentException("Unknown hash algorithm: " + algorithm, e);
            }
        }
    }

    /** Passwords stored as plain text. */
    public static LegacyPasswordHash plaintext() {
        return new LegacyPasswordHash(null, Encoding.PLAINTEXT);
    }

    public String getAlgorithm() {
        return algorithm;
    }

    public Encoding getEncoding() {
        return encoding;
    }

    public int getIterations() {
        return iterations;
    }

    public String encryptPassword(Object plaintextPassword) {
        byte[] bytes = ByteSource.Util.bytes(plaintextPassword).getBytes();
        if (encoding == Encoding.PLAINTEXT) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        try {
            MessageDigest digest = MessageDigest.getInstance(algorithm);
            byte[] hash = digest.digest(bytes);
            for (int i = 1; i < iterations; i++) {
                digest.reset();
                hash = digest.digest(hash);
            }
            return encoding == Encoding.HEX ? Hex.encodeToString(hash) : Base64.encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public boolean passwordsMatch(Object submittedPlaintext, String encrypted) {
        if (submittedPlaintext == null || encrypted == null) {
            return false;
        }
        String computed = encryptPassword(submittedPlaintext);
        if (encoding == Encoding.HEX) {
            computed = computed.toLowerCase(Locale.ROOT);
            encrypted = encrypted.toLowerCase(Locale.ROOT);
        }
        return MessageDigest.isEqual(
                computed.getBytes(StandardCharsets.UTF_8), encrypted.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String toString() {
        return encoding == Encoding.PLAINTEXT ? "plaintext" :
               algorithm + " " + encoding + (iterations > 1 ? " x" + iterations : "");
    }
}
