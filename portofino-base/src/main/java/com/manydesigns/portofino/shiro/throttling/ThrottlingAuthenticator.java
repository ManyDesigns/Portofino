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

import org.apache.shiro.authc.*;
import org.apache.shiro.authc.pam.ModularRealmAuthenticator;

import java.time.Duration;

/**
 * Authenticator that rejects logins with user name and password while the {@link LoginAttemptLimiter} blocks them,
 * before checking the credentials, with an {@link ExcessiveAttemptsException}, and records failed and successful
 * logins. Other kinds of tokens (JSON Web Tokens, password reset and sign up tokens, etc.) are not limited.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class ThrottlingAuthenticator extends ModularRealmAuthenticator {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    @Override
    protected AuthenticationInfo doAuthenticate(AuthenticationToken token) throws AuthenticationException {
        String user = getUser(token);
        if (user == null) {
            return super.doAuthenticate(token);
        }
        Duration blockedFor = LoginThrottling.getBlockedFor(LoginAttemptLimiter.LOGIN, user);
        if (blockedFor != null) {
            throw new ExcessiveAttemptsException(
                    "Too many failed login attempts; retry in " + Math.max(1, blockedFor.toMinutes()) + " minutes");
        }
        AuthenticationInfo info;
        try {
            info = super.doAuthenticate(token);
        } catch (AuthenticationException e) {
            LoginThrottling.recordFailure(LoginAttemptLimiter.LOGIN, user);
            throw e;
        }
        LoginThrottling.recordSuccess(LoginAttemptLimiter.LOGIN, user);
        return info;
    }

    /**
     * Returns the user name of the tokens to limit, null for the others.
     */
    protected String getUser(AuthenticationToken token) {
        if (token instanceof UsernamePasswordToken) {
            return ((UsernamePasswordToken) token).getUsername();
        }
        return null;
    }
}
