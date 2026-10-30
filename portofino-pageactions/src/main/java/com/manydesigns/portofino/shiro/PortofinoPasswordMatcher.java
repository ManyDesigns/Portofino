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

import org.apache.shiro.authc.AuthenticationInfo;
import org.apache.shiro.authc.AuthenticationToken;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.authc.credential.PasswordMatcher;
import org.apache.shiro.authc.credential.PasswordService;
import org.apache.shiro.authc.credential.SimpleCredentialsMatcher;

/**
 * Credentials matcher of {@link AbstractPortofinoRealm}, supporting the ways Portofino realms return credentials:
 * <ul>
 *     <li>login with user name and password, with the stored hash as credentials: the password is verified with the
 *     password service and, if needed, the hash is upgraded (see
 *     {@link AbstractPortofinoRealm#rehashPasswordIfNeeded(Object, Object, String)});</li>
 *     <li>credentials as a char array: the realm has verified the password itself and returns the submitted one;</li>
 *     <li>other tokens (password reset, sign up, etc.): the credentials are compared with those of the token or, if
 *     they don't match, verified as a hash of them.</li>
 * </ul>
 * The stored hash is never compared directly with a submitted password, so that knowing a hash is not enough to
 * log in.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class PortofinoPasswordMatcher extends PasswordMatcher {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    protected final AbstractPortofinoRealm realm;
    protected final SimpleCredentialsMatcher simpleMatcher = new SimpleCredentialsMatcher();

    public PortofinoPasswordMatcher(AbstractPortofinoRealm realm, PasswordService passwordService) {
        this.realm = realm;
        setPasswordService(passwordService);
    }

    @Override
    public boolean doCredentialsMatch(AuthenticationToken token, AuthenticationInfo info) {
        Object stored = info.getCredentials();
        if (stored == null) {
            return false;
        }
        if (stored instanceof char[]) {
            return simpleMatcher.doCredentialsMatch(token, info);
        }
        if (token instanceof UsernamePasswordToken) {
            if (!super.doCredentialsMatch(token, info)) {
                return false;
            }
            if (stored instanceof String) {
                Object principal = info.getPrincipals() == null ? null : info.getPrincipals().getPrimaryPrincipal();
                realm.rehashPasswordIfNeeded(principal, token.getCredentials(), (String) stored);
            }
            return true;
        }
        return simpleMatcher.doCredentialsMatch(token, info) ||
               (stored instanceof String && super.doCredentialsMatch(token, info));
    }
}
