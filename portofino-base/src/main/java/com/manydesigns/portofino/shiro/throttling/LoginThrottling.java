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
package com.manydesigns.portofino.shiro.throttling;

import com.manydesigns.elements.ElementsThreadLocals;
import org.apache.commons.configuration2.Configuration;
import org.apache.shiro.authc.Authenticator;
import org.apache.shiro.authc.pam.ModularRealmAuthenticator;
import org.apache.shiro.mgt.AuthenticatingSecurityManager;
import org.apache.shiro.mgt.SecurityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;

/**
 * Configuration of the limits on login attempts, password reset requests and password changes (protection against
 * brute force attacks). Disabled by default.
 *
 * Configuration properties:
 * <ul>
 *     <li>{@value #ENABLED}: true to enable the limits (default false);</li>
 *     <li>{@value #LIMITER_CLASS}: the {@link LoginAttemptLimiter} implementation, by default
 *     {@link InMemoryLoginAttemptLimiter}.</li>
 * </ul>
 * Behind a reverse proxy, configure Tomcat's RemoteIpValve, otherwise all requests come from the proxy's address
 * and the limits per address apply to all users together.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public final class LoginThrottling {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final String ENABLED = "login.throttling.enabled";
    public static final String LIMITER_CLASS = "login.throttling.limiter.class";

    private static final Logger logger = LoggerFactory.getLogger(LoginThrottling.class);

    private static volatile LoginAttemptLimiter limiter;

    private LoginThrottling() {}

    /**
     * Creates the limiter according to the configuration and, if enabled, installs a {@link ThrottlingAuthenticator}
     * in the security manager. Must be called before setting the realms of the security manager.
     */
    public static void install(SecurityManager securityManager, Configuration configuration) {
        if (!configuration.getBoolean(ENABLED, false)) {
            setLimiter(null);
            return;
        }
        setLimiter(createLimiter(configuration));
        if (!(securityManager instanceof AuthenticatingSecurityManager)) {
            logger.warn("Cannot limit login attempts with security manager {}", securityManager);
            return;
        }
        AuthenticatingSecurityManager authenticatingSecurityManager = (AuthenticatingSecurityManager) securityManager;
        Authenticator authenticator = authenticatingSecurityManager.getAuthenticator();
        if (authenticator instanceof ThrottlingAuthenticator) {
            return;
        }
        if (authenticator == null || authenticator.getClass() != ModularRealmAuthenticator.class) {
            logger.warn("Cannot limit login attempts with the custom authenticator {}; extend ThrottlingAuthenticator",
                        authenticator);
            return;
        }
        ModularRealmAuthenticator original = (ModularRealmAuthenticator) authenticator;
        ThrottlingAuthenticator throttlingAuthenticator = new ThrottlingAuthenticator();
        throttlingAuthenticator.setAuthenticationStrategy(original.getAuthenticationStrategy());
        throttlingAuthenticator.setAuthenticationListeners(original.getAuthenticationListeners());
        if (authenticatingSecurityManager.getRealms() != null) {
            throttlingAuthenticator.setRealms(authenticatingSecurityManager.getRealms());
        }
        authenticatingSecurityManager.setAuthenticator(throttlingAuthenticator);
        logger.info("Login attempts limited by {}", limiter.getClass().getName());
    }

    static LoginAttemptLimiter createLimiter(Configuration configuration) {
        String className = configuration.getString(LIMITER_CLASS);
        if (className == null || className.trim().isEmpty()) {
            return new InMemoryLoginAttemptLimiter();
        }
        try {
            Class<?> type = Class.forName(className.trim(), true, Thread.currentThread().getContextClassLoader());
            try {
                return (LoginAttemptLimiter) type.getConstructor(Configuration.class).newInstance(configuration);
            } catch (NoSuchMethodException e) {
                return (LoginAttemptLimiter) type.getConstructor().newInstance();
            }
        } catch (Exception e) {
            //Better to fail than to run without the protection that was asked for
            throw new IllegalStateException("Could not create login attempt limiter " + className, e);
        }
    }

    /**
     * The current limiter, or null if the limits are disabled.
     */
    public static LoginAttemptLimiter getLimiter() {
        return limiter;
    }

    public static void setLimiter(LoginAttemptLimiter limiter) {
        LoginThrottling.limiter = limiter;
    }

    /**
     * Returns how long the operation is blocked for the user and the address of the current request, or null.
     */
    public static Duration getBlockedFor(String operation, String user) {
        LoginAttemptLimiter current = limiter;
        return current == null ? null : current.getBlockedFor(operation, user, getRemoteAddress());
    }

    public static void recordFailure(String operation, String user) {
        LoginAttemptLimiter current = limiter;
        if (current != null) {
            current.recordFailure(operation, user, getRemoteAddress());
        }
    }

    public static void recordSuccess(String operation, String user) {
        LoginAttemptLimiter current = limiter;
        if (current != null) {
            current.recordSuccess(operation, user, getRemoteAddress());
        }
    }

    /**
     * The address of the client of the current request, or null outside of a request.
     */
    public static String getRemoteAddress() {
        HttpServletRequest request = ElementsThreadLocals.getHttpServletRequest();
        return request == null ? null : request.getRemoteAddr();
    }
}
