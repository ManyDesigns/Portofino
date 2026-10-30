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

import org.apache.shiro.authc.credential.DefaultPasswordService;
import org.apache.shiro.authc.credential.PasswordService;
import org.apache.shiro.crypto.hash.Hash;
import org.apache.shiro.crypto.hash.HashRequest;
import org.apache.shiro.crypto.hash.format.Shiro2CryptFormat;
import org.apache.shiro.crypto.support.hashes.argon2.Argon2HashProvider;
import org.apache.shiro.lang.util.ByteSource;

import java.security.SecureRandom;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hashes passwords with Argon2id, with the parameters recommended by OWASP (19 MiB of memory, 2 iterations,
 * parallelism 1) and a random salt, in Shiro's self-describing format
 * ({@code $shiro2$argon2id$v=19$t=2,m=19456,p=1$salt$hash}, about 100 characters).
 *
 * Existing hashes in another format are verified with the legacy password services, if any (e.g. a
 * {@link LegacyPasswordHash}; several when the application changed scheme over time), tried in order; {@link #needsRehash(String)} tells which stored hashes should be replaced, i.e.
 * legacy hashes and Argon2id hashes with a lower cost (iterations times memory) than the current one. Hashes in Shiro's crypt
 * formats ($shiro1$, $shiro2$) are always verified with the parameters they contain.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class MigratingPasswordService implements PasswordService {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final String ALGORITHM = "argon2id";
    public static final int DEFAULT_ITERATIONS = 2;
    public static final int DEFAULT_MEMORY_KIB = 19456;
    public static final int DEFAULT_PARALLELISM = 1;

    protected static final String PREFIX = Shiro2CryptFormat.MCF_PREFIX + ALGORITHM + "$";
    protected static final Pattern PARAMETERS = Pattern.compile("\\$t=(\\d+),m=(\\d+),p=(\\d+)\\$");

    protected final List<PasswordService> legacyPasswordServices;
    protected final int iterations;
    protected final int memoryKib;
    protected final int parallelism;
    /**
     * Used directly rather than looked up with Shiro's ServiceLoader-based HashProvider, which can miss it depending
     * on the order of the classpath.
     */
    protected final Argon2HashProvider argon2 = new Argon2HashProvider();
    protected final SecureRandom random = new SecureRandom();
    protected final Shiro2CryptFormat format = new Shiro2CryptFormat();
    /** Verifies the hashes in Shiro's crypt formats, using the parameters stored in them. */
    protected final DefaultPasswordService cryptFormatVerifier = new DefaultPasswordService();

    public MigratingPasswordService(PasswordService... legacyPasswordServices) {
        this(legacyPasswordServices == null ? Collections.emptyList() : Arrays.asList(legacyPasswordServices),
             DEFAULT_ITERATIONS, DEFAULT_MEMORY_KIB, DEFAULT_PARALLELISM);
    }

    public MigratingPasswordService(
            PasswordService legacyPasswordService, int iterations, int memoryKib, int parallelism) {
        this(Collections.singletonList(legacyPasswordService), iterations, memoryKib, parallelism);
    }

    public MigratingPasswordService(
            List<PasswordService> legacyPasswordServices, int iterations, int memoryKib, int parallelism) {
        List<PasswordService> legacy = new ArrayList<>(legacyPasswordServices);
        legacy.removeIf(Objects::isNull);
        this.legacyPasswordServices = Collections.unmodifiableList(legacy);
        this.iterations = iterations;
        this.memoryKib = memoryKib;
        this.parallelism = parallelism;
    }

    public List<PasswordService> getLegacyPasswordServices() {
        return legacyPasswordServices;
    }

    public String encryptPassword(Object plaintextPassword) {
        HashRequest request = new HashRequest.Builder()
                .setSource(plaintextPassword)
                .setAlgorithmName(ALGORITHM)
                .addParameter("Argon2.iterations", String.valueOf(iterations))
                .addParameter("Argon2.memoryKib", String.valueOf(memoryKib))
                .addParameter("Argon2.parallelism", String.valueOf(parallelism))
                .build();
        return format.format(argon2.newHashFactory(random).generate(request));
    }

    public boolean passwordsMatch(Object submittedPlaintext, String saved) {
        if (submittedPlaintext == null || saved == null || saved.isEmpty()) {
            return false;
        }
        if (saved.startsWith(Shiro2CryptFormat.MCF_PREFIX + "argon2")) {
            try {
                //The provider parses the PHC string, without Shiro's prefix
                Hash hash = argon2.fromString(saved.substring(Shiro2CryptFormat.MCF_PREFIX.length() - 1));
                return hash.matchesPassword(ByteSource.Util.bytes(submittedPlaintext));
            } catch (RuntimeException e) {
                return false;
            }
        }
        if (isCryptFormat(saved)) {
            return cryptFormatVerifier.passwordsMatch(submittedPlaintext, saved);
        }
        for (PasswordService legacy : legacyPasswordServices) {
            if (legacy.passwordsMatch(submittedPlaintext, saved)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if the stored hash should be replaced with a new one computed by this service.
     */
    public boolean needsRehash(String saved) {
        if (saved == null || saved.isEmpty()) {
            return false;
        }
        if (!saved.startsWith(PREFIX)) {
            return true;
        }
        Matcher matcher = PARAMETERS.matcher(saved);
        if (!matcher.find()) {
            return true;
        }
        //OWASP considers equivalent configurations with more memory and fewer iterations or vice versa: compare the
        //overall cost (e.g. Shiro's default t=1, m=65536 is not weaker than t=2, m=19456)
        long storedCost = Long.parseLong(matcher.group(1)) * Long.parseLong(matcher.group(2));
        return storedCost < (long) iterations * memoryKib;
    }

    protected boolean isCryptFormat(String saved) {
        return saved.startsWith(Shiro2CryptFormat.MCF_PREFIX) || saved.startsWith("$shiro1$");
    }
}
