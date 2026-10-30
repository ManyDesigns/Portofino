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

import org.apache.shiro.authc.*;

/**
 * Wraps the authenticator of the security manager when multi-factor authentication is enabled:
 * <ul>
 *     <li>{@link MfaVerifiedToken}s, created after both factors have been verified, are accepted;</li>
 *     <li>logins with user name and password are accepted only as the first step of the login form
 *     ({@link Mfa#authenticateFirstFactor}): elsewhere (REST login, HTTP basic authentication) they are rejected,
 *     otherwise they would bypass the second factor;</li>
 *     <li>other tokens (JSON Web Tokens, password reset and sign up links, etc.) are passed to the wrapped
 *     authenticator.</li>
 * </ul>
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class MfaAuthenticator implements Authenticator {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    protected final Authenticator delegate;

    public MfaAuthenticator(Authenticator delegate) {
        this.delegate = delegate;
    }

    public Authenticator getDelegate() {
        return delegate;
    }

    public AuthenticationInfo authenticate(AuthenticationToken token) throws AuthenticationException {
        if (token instanceof MfaVerifiedToken) {
            return ((MfaVerifiedToken) token).getInfo();
        }
        if (token instanceof UsernamePasswordToken && !Mfa.isFirstFactorInProgress()) {
            throw new AuthenticationException(
                    "Multi-factor authentication is required: log in with the login page");
        }
        return delegate.authenticate(token);
    }
}
