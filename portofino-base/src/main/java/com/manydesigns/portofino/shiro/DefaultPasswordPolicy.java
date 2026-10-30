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

import com.manydesigns.elements.ElementsThreadLocals;
import org.apache.commons.configuration2.Configuration;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Password rules following NIST SP 800-63B: a minimum length ({@value #MIN_LENGTH}, default
 * {@value #DEFAULT_MIN_LENGTH}) and a maximum of {@value #MAX_LENGTH} characters; not a common password; not the user
 * name or email; not a single repeated character. No composition rules (they make passwords harder to remember, not
 * stronger) and no periodic expiration.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class DefaultPasswordPolicy implements PasswordPolicy {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final String MIN_LENGTH = "password.policy.min.length";
    public static final int DEFAULT_MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 128;

    protected static final Set<String> COMMON_PASSWORDS = loadCommonPasswords();

    protected final int minLength;

    public DefaultPasswordPolicy() {
        this(DEFAULT_MIN_LENGTH);
    }

    public DefaultPasswordPolicy(Configuration configuration) {
        this(configuration.getInt(MIN_LENGTH, DEFAULT_MIN_LENGTH));
    }

    public DefaultPasswordPolicy(int minLength) {
        this.minLength = minLength;
    }

    public boolean check(String password, String user, List<String> errorMessages) {
        if (password == null || password.isEmpty()) {
            errorMessages.add(ElementsThreadLocals.getText("null.password"));
            return false;
        }
        if (password.length() < minLength) {
            errorMessages.add(ElementsThreadLocals.getText("password.too.short", minLength));
            return false;
        }
        if (password.length() > MAX_LENGTH) {
            errorMessages.add(ElementsThreadLocals.getText("password.too.long", MAX_LENGTH));
            return false;
        }
        String lowerCase = password.toLowerCase(Locale.ROOT);
        if (COMMON_PASSWORDS.contains(lowerCase) || password.chars().distinct().count() == 1) {
            errorMessages.add(ElementsThreadLocals.getText("password.too.common"));
            return false;
        }
        if (user != null && !user.trim().isEmpty()) {
            String lowerUser = user.trim().toLowerCase(Locale.ROOT);
            int at = lowerUser.indexOf('@');
            String localPart = at > 0 ? lowerUser.substring(0, at) : lowerUser;
            if (lowerCase.equals(lowerUser) || (localPart.length() >= 4 && lowerCase.contains(localPart))) {
                errorMessages.add(ElementsThreadLocals.getText("password.contains.user.name"));
                return false;
            }
        }
        return true;
    }

    protected static Set<String> loadCommonPasswords() {
        Set<String> passwords = new HashSet<>();
        try (InputStream in = DefaultPasswordPolicy.class.getResourceAsStream("common-passwords.txt")) {
            if (in != null) {
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (!line.isEmpty() && !line.startsWith("#")) {
                        passwords.add(line.toLowerCase(Locale.ROOT));
                    }
                }
            }
        } catch (Exception e) {
            //No list: only the other rules apply
        }
        return Collections.unmodifiableSet(passwords);
    }
}
