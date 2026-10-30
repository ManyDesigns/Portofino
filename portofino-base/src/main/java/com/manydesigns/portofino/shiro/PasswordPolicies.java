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
import org.apache.commons.lang3.StringUtils;

import java.util.List;

/**
 * Configuration of the password policy, enabled by default.
 * <ul>
 *     <li>{@value #ENABLED}: false to disable it; the rules of earlier versions apply (at least 8 characters, not
 *     only letters);</li>
 *     <li>{@value #CLASS}: the {@link PasswordPolicy}, by default {@link DefaultPasswordPolicy} (with
 *     {@value DefaultPasswordPolicy#MIN_LENGTH}).</li>
 * </ul>
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public final class PasswordPolicies {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final String ENABLED = "password.policy.enabled";
    public static final String CLASS = "password.policy.class";

    private static volatile PasswordPolicy policy = new DefaultPasswordPolicy();

    private PasswordPolicies() {}

    public static void configure(Configuration configuration) {
        if (!configuration.getBoolean(ENABLED, true)) {
            setPolicy(null);
            return;
        }
        String className = configuration.getString(CLASS);
        if (StringUtils.isBlank(className)) {
            setPolicy(new DefaultPasswordPolicy(configuration));
            return;
        }
        try {
            Class<?> type = Class.forName(className.trim(), true, Thread.currentThread().getContextClassLoader());
            try {
                setPolicy((PasswordPolicy) type.getConstructor(Configuration.class).newInstance(configuration));
            } catch (NoSuchMethodException e) {
                setPolicy((PasswordPolicy) type.getConstructor().newInstance());
            }
        } catch (Exception e) {
            throw new IllegalStateException("Could not create password policy " + className, e);
        }
    }

    /** The current policy, or null if disabled. */
    public static PasswordPolicy getPolicy() {
        return policy;
    }

    public static void setPolicy(PasswordPolicy policy) {
        PasswordPolicies.policy = policy;
    }

    /**
     * Checks a new password with the current policy or, if disabled, with the rules of earlier versions.
     */
    public static boolean check(String password, String user, List<String> errorMessages) {
        PasswordPolicy current = policy;
        if (current != null) {
            return current.check(password, user, errorMessages);
        }
        if (password == null) {
            errorMessages.add(ElementsThreadLocals.getText("null.password"));
            return false;
        }
        if (password.length() < 8) {
            errorMessages.add(ElementsThreadLocals.getText("password.too.short", 8));
            return false;
        }
        if (StringUtils.isAlpha(password)) {
            errorMessages.add(ElementsThreadLocals.getText("password.only.letters"));
            return false;
        }
        return true;
    }
}
