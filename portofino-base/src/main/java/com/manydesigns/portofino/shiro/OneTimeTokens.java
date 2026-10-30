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

import com.manydesigns.elements.util.RandomUtil;
import org.apache.commons.configuration2.Configuration;

import java.time.Duration;
import java.time.Instant;

/**
 * Password reset and sign up confirmation tokens with an expiration. The expiration time is part of the token
 * ({@code <random>-<epoch seconds>}), so it needs no database column: the token is still compared with the value
 * stored for the user, so the expiration cannot be changed.
 *
 * Configuration properties:
 * <ul>
 *     <li>{@value #EXPIRATION_ENABLED}: false to create tokens without expiration, as in earlier versions
 *     (default true);</li>
 *     <li>{@value #PASSWORD_RESET_VALIDITY_MINUTES}: validity of password reset links, default
 *     {@value #DEFAULT_PASSWORD_RESET_VALIDITY_MINUTES} minutes;</li>
 *     <li>{@value #SIGN_UP_VALIDITY_HOURS}: validity of sign up confirmation links, default
 *     {@value #DEFAULT_SIGN_UP_VALIDITY_HOURS} hours.</li>
 * </ul>
 * When expiration is enabled, tokens without an expiration (created by earlier versions) are rejected.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public final class OneTimeTokens {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final String EXPIRATION_ENABLED = "one.time.token.expiration.enabled";
    public static final String PASSWORD_RESET_VALIDITY_MINUTES = "password.reset.token.validity.minutes";
    public static final String SIGN_UP_VALIDITY_HOURS = "signup.token.validity.hours";
    public static final int DEFAULT_PASSWORD_RESET_VALIDITY_MINUTES = 60;
    public static final int DEFAULT_SIGN_UP_VALIDITY_HOURS = 48;
    public static final int RANDOM_LENGTH = 32;

    private static volatile boolean expirationEnabled = true;
    private static volatile Duration passwordResetValidity = Duration.ofMinutes(DEFAULT_PASSWORD_RESET_VALIDITY_MINUTES);
    private static volatile Duration signUpValidity = Duration.ofHours(DEFAULT_SIGN_UP_VALIDITY_HOURS);

    private OneTimeTokens() {}

    public static void configure(Configuration configuration) {
        expirationEnabled = configuration.getBoolean(EXPIRATION_ENABLED, true);
        passwordResetValidity = Duration.ofMinutes(
                configuration.getInt(PASSWORD_RESET_VALIDITY_MINUTES, DEFAULT_PASSWORD_RESET_VALIDITY_MINUTES));
        signUpValidity = Duration.ofHours(configuration.getInt(SIGN_UP_VALIDITY_HOURS, DEFAULT_SIGN_UP_VALIDITY_HOURS));
    }

    public static boolean isExpirationEnabled() {
        return expirationEnabled;
    }

    public static void setExpirationEnabled(boolean enabled) {
        expirationEnabled = enabled;
    }

    public static String newPasswordResetToken() {
        return newToken(passwordResetValidity);
    }

    public static String newSignUpToken() {
        return newToken(signUpValidity);
    }

    public static String newToken(Duration validity) {
        String random = RandomUtil.createRandomId(RANDOM_LENGTH);
        return expirationEnabled ? random + "-" + Instant.now().plus(validity).getEpochSecond() : random;
    }

    /**
     * Returns true if the token has expired or, when expiration is enabled, has no expiration.
     */
    public static boolean isExpired(String token) {
        if (!expirationEnabled) {
            return false;
        }
        if (token == null) {
            return true;
        }
        int separator = token.lastIndexOf('-');
        if (separator < 0) {
            return true;
        }
        try {
            return Instant.now().getEpochSecond() >= Long.parseLong(token.substring(separator + 1));
        } catch (NumberFormatException e) {
            return true;
        }
    }
}
