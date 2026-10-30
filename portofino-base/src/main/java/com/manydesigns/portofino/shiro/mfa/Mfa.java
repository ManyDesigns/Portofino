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
package com.manydesigns.portofino.shiro.mfa;

import org.apache.commons.configuration2.Configuration;
import org.apache.shiro.authc.AuthenticationInfo;
import org.apache.shiro.authc.Authenticator;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.mgt.AuthenticatingSecurityManager;
import org.apache.shiro.mgt.SecurityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Configuration of multi-factor authentication, disabled by default. When enabled, after the password the login
 * form asks for a second factor, by default a code sent by email ({@link EmailMfaProvider}).
 *
 * Configuration properties:
 * <ul>
 *     <li>{@value #ENABLED}: true to enable MFA (default false);</li>
 *     <li>{@value #PROVIDER_CLASS}: the {@link MfaProvider}, by default {@link EmailMfaProvider};</li>
 *     <li>{@value #ALLOW_USERS_WITHOUT_FACTOR}: true to let users without a second factor (e.g. without an email
 *     address) log in with the password only (default false: they cannot log in).</li>
 * </ul>
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public final class Mfa {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final String ENABLED = "mfa.enabled";
    public static final String PROVIDER_CLASS = "mfa.provider.class";
    public static final String ALLOW_USERS_WITHOUT_FACTOR = "mfa.allow.users.without.factor";
    /** Maximum number of wrong codes for a login; then the user must enter the password again. */
    public static final int MAX_FAILED_ATTEMPTS = 5;
    /** Maximum number of codes sent for a login. */
    public static final int MAX_CHALLENGES = 3;

    private static final Logger logger = LoggerFactory.getLogger(Mfa.class);
    private static final ThreadLocal<Boolean> firstFactor = new ThreadLocal<>();

    private static volatile MfaProvider provider;
    private static volatile boolean allowUsersWithoutFactor;

    private Mfa() {}

    /**
     * Configures MFA and, if enabled, wraps the authenticator of the security manager with an
     * {@link MfaAuthenticator}. Must be called after the realms of the security manager have been set.
     */
    public static void install(SecurityManager securityManager, Configuration configuration) {
        if (!configuration.getBoolean(ENABLED, false)) {
            setProvider(null);
            return;
        }
        setProvider(createProvider(configuration));
        allowUsersWithoutFactor = configuration.getBoolean(ALLOW_USERS_WITHOUT_FACTOR, false);
        if (securityManager instanceof AuthenticatingSecurityManager) {
            AuthenticatingSecurityManager manager = (AuthenticatingSecurityManager) securityManager;
            if (!(manager.getAuthenticator() instanceof MfaAuthenticator)) {
                manager.setAuthenticator(new MfaAuthenticator(manager.getAuthenticator()));
            }
            logger.info("Multi-factor authentication enabled with {}", provider.getClass().getName());
        } else {
            throw new IllegalStateException("Cannot enable multi-factor authentication with " + securityManager);
        }
    }

    static MfaProvider createProvider(Configuration configuration) {
        String className = configuration.getString(PROVIDER_CLASS);
        if (className == null || className.trim().isEmpty()) {
            return new EmailMfaProvider();
        }
        try {
            Class<?> type = Class.forName(className.trim(), true, Thread.currentThread().getContextClassLoader());
            try {
                return (MfaProvider) type.getConstructor(Configuration.class).newInstance(configuration);
            } catch (NoSuchMethodException e) {
                return (MfaProvider) type.getConstructor().newInstance();
            }
        } catch (Exception e) {
            throw new IllegalStateException("Could not create MFA provider " + className, e);
        }
    }

    public static boolean isEnabled() {
        return provider != null;
    }

    /** The current provider, or null if MFA is disabled. */
    public static MfaProvider getProvider() {
        return provider;
    }

    public static void setProvider(MfaProvider provider) {
        Mfa.provider = provider;
    }

    public static boolean isAllowUsersWithoutFactor() {
        return allowUsersWithoutFactor;
    }

    public static void setAllowUsersWithoutFactor(boolean allow) {
        allowUsersWithoutFactor = allow;
    }

    /**
     * Verifies user name and password (first factor) without logging in. Errors are the same as for a login
     * (IncorrectCredentialsException, ExcessiveAttemptsException, etc.).
     */
    public static AuthenticationInfo authenticateFirstFactor(SecurityManager securityManager,
                                                             UsernamePasswordToken token) {
        firstFactor.set(Boolean.TRUE);
        try {
            return ((Authenticator) securityManager).authenticate(token);
        } finally {
            firstFactor.remove();
        }
    }

    static boolean isFirstFactorInProgress() {
        return Boolean.TRUE.equals(firstFactor.get());
    }
}
