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

import org.apache.shiro.mgt.SecurityManager;
import org.apache.shiro.mgt.SessionsSecurityManager;
import org.apache.shiro.session.Session;
import org.apache.shiro.session.SessionListenerAdapter;
import org.apache.shiro.session.mgt.AbstractNativeSessionManager;
import org.apache.shiro.session.mgt.SessionManager;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.apache.shiro.web.servlet.ShiroHttpServletRequest;
import org.apache.shiro.web.subject.WebSubject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletRequestWrapper;
import jakarta.servlet.http.HttpSession;

import java.lang.reflect.Field;
import java.util.Objects;

/**
 * Since version 2.1, Shiro protects against session fixation: on login, it stops the current session and moves its
 * attributes to a new one. However, with native sessions, the ShiroHttpServletRequest of the request performing the
 * login keeps the HttpSession wrapping the stopped session, so using request.getSession() after login fails with
 * UnknownSessionException. This listener clears that stale HttpSession when its session is stopped, so that the
 * request returns the new session.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class StaleRequestSessionListener extends SessionListenerAdapter {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    private static final Logger logger = LoggerFactory.getLogger(StaleRequestSessionListener.class);

    protected static final Field REQUEST_SESSION_FIELD = getRequestSessionField();

    private static Field getRequestSessionField() {
        try {
            Field field = ShiroHttpServletRequest.class.getDeclaredField("session");
            field.setAccessible(true);
            return field;
        } catch (Exception e) {
            logger.warn("Cannot access ShiroHttpServletRequest.session, sessions won't be refreshed after login", e);
            return null;
        }
    }

    /**
     * Installs the listener on the session manager of the given security manager, if it uses native sessions.
     */
    public static void install(SecurityManager securityManager) {
        if (!(securityManager instanceof SessionsSecurityManager)) {
            return;
        }
        SessionManager sessionManager = ((SessionsSecurityManager) securityManager).getSessionManager();
        if (sessionManager instanceof AbstractNativeSessionManager) {
            AbstractNativeSessionManager nativeSessionManager = (AbstractNativeSessionManager) sessionManager;
            boolean installed = nativeSessionManager.getSessionListeners().stream()
                    .anyMatch(l -> l instanceof StaleRequestSessionListener);
            if (!installed) {
                nativeSessionManager.getSessionListeners().add(new StaleRequestSessionListener());
            }
        }
    }

    @Override
    public void onStop(Session session) {
        Subject subject = ThreadContext.getSubject();
        if (REQUEST_SESSION_FIELD == null || !(subject instanceof WebSubject)) {
            return;
        }
        ServletRequest request = ((WebSubject) subject).getServletRequest();
        while (request != null && !(request instanceof ShiroHttpServletRequest)) {
            request = request instanceof ServletRequestWrapper ? ((ServletRequestWrapper) request).getRequest() : null;
        }
        if (request == null) {
            return;
        }
        try {
            HttpSession httpSession = (HttpSession) REQUEST_SESSION_FIELD.get(request);
            if (httpSession != null && Objects.equals(httpSession.getId(), String.valueOf(session.getId()))) {
                REQUEST_SESSION_FIELD.set(request, null);
            }
        } catch (Exception e) {
            logger.warn("Cannot clear the stopped session from the current request", e);
        }
    }
}
