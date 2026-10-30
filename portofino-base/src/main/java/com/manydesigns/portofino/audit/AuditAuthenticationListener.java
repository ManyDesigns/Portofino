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
package com.manydesigns.portofino.audit;

import com.manydesigns.portofino.shiro.PasswordResetToken;
import com.manydesigns.portofino.shiro.SignUpToken;
import org.apache.shiro.authc.*;
import org.apache.shiro.mgt.AuthenticatingSecurityManager;
import org.apache.shiro.mgt.SecurityManager;
import org.apache.shiro.subject.PrincipalCollection;

/**
 * Records authentication events in the audit log, for all the authentication methods (login form, HTTP basic,
 * JSON Web Tokens, OpenID, Google, etc.):
 * <ul>
 *     <li>login, login with a password reset token (action password.reset) and sign up confirmation
 *     (action signup.confirm), successful or failed;</li>
 *     <li>logout.</li>
 * </ul>
 * Successful authentications with a JSON Web Token are not recorded, because they happen at every API request;
 * failed ones are.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class AuditAuthenticationListener implements AuthenticationListener {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    /**
     * Installs the listener on the authenticator of the given security manager.
     */
    public static void install(SecurityManager securityManager) {
        if (securityManager instanceof AuthenticatingSecurityManager) {
            Authenticator authenticator = ((AuthenticatingSecurityManager) securityManager).getAuthenticator();
            if (authenticator instanceof AbstractAuthenticator) {
                AbstractAuthenticator abstractAuthenticator = (AbstractAuthenticator) authenticator;
                boolean installed = abstractAuthenticator.getAuthenticationListeners().stream()
                        .anyMatch(l -> l instanceof AuditAuthenticationListener);
                if (!installed) {
                    abstractAuthenticator.getAuthenticationListeners().add(new AuditAuthenticationListener());
                }
            }
        }
    }

    public void onSuccess(AuthenticationToken token, AuthenticationInfo info) {
        if (!AuditLog.isEnabled() || isPerRequestToken(token)) {
            return;
        }
        Object principal = info.getPrincipals() != null ? info.getPrincipals().getPrimaryPrincipal() : null;
        AuditLog.event(AuditEvent.SECURITY, getAction(token))
                .setUser(AuditLog.getUserId(principal))
                .detail("authentication", getAuthenticationMethod(token))
                .record();
    }

    public void onFailure(AuthenticationToken token, AuthenticationException ae) {
        if (!AuditLog.isEnabled()) {
            return;
        }
        AuditEvent event = AuditLog.event(AuditEvent.SECURITY, getAction(token))
                .setOutcome(AuditEvent.Outcome.FAILURE)
                .setUser(getAttemptedUser(token))
                .detail("authentication", getAuthenticationMethod(token))
                .detail("reason", getReason(ae));
        if (token instanceof UsernamePasswordToken) {
            event.detail("rememberMe", ((UsernamePasswordToken) token).isRememberMe());
        }
        event.record();
    }

    public void onLogout(PrincipalCollection principals) {
        if (!AuditLog.isEnabled()) {
            return;
        }
        Object principal = principals != null ? principals.getPrimaryPrincipal() : null;
        AuditLog.event(AuditEvent.SECURITY, "logout").setUser(AuditLog.getUserId(principal)).record();
    }

    /**
     * Returns true for tokens used to authenticate every request (JSON Web Tokens) rather than to log in.
     */
    protected boolean isPerRequestToken(AuthenticationToken token) {
        return token != null && "JSONWebToken".equals(token.getClass().getSimpleName());
    }

    protected String getAction(AuthenticationToken token) {
        if (token instanceof PasswordResetToken) {
            return "password.reset";
        } else if (token instanceof SignUpToken) {
            return "signup.confirm";
        } else {
            return "login";
        }
    }

    protected String getAuthenticationMethod(AuthenticationToken token) {
        return token == null ? null : token.getClass().getSimpleName();
    }

    /**
     * The user name of a failed login. Tokens are not recorded.
     */
    protected String getAttemptedUser(AuthenticationToken token) {
        if (token instanceof UsernamePasswordToken) {
            return ((UsernamePasswordToken) token).getUsername();
        }
        return null;
    }

    /**
     * The kind of failure (e.g. IncorrectCredentialsException, UnknownAccountException, DisabledAccountException).
     */
    protected String getReason(AuthenticationException e) {
        Throwable cause = e;
        //Realms often wrap the actual exception
        while (cause.getCause() != null && cause.getClass() == AuthenticationException.class) {
            cause = cause.getCause();
        }
        return cause.getClass().getSimpleName();
    }
}
