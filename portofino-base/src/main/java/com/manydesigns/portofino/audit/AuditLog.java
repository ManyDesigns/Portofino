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

import com.manydesigns.elements.ElementsThreadLocals;
import com.manydesigns.portofino.shiro.PortofinoRealm;
import org.apache.commons.configuration2.Configuration;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.mgt.RealmSecurityManager;
import org.apache.shiro.realm.Realm;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.http.HttpServletRequest;
import java.io.Serializable;
import java.util.Objects;

/**
 * Entry point of the audit log. Events are created with {@link #event(String, String)} and passed to the configured
 * {@link AuditSink}; by default a {@link LoggerAuditSink}, which writes them as JSON to the
 * {@value LoggerAuditSink#LOGGER_NAME} logger.
 *
 * Configuration properties:
 * <ul>
 *     <li>{@value #AUDIT_ENABLED}: true (default) or false;</li>
 *     <li>{@value #AUDIT_SINK_CLASS}: the class of the sink, with a public no-argument constructor.</li>
 * </ul>
 * Applications can also set the sink from their code (e.g. a module or Groovy startup code) with
 * {@link #setSink(AuditSink)}, for example to combine several sinks or to configure one with parameters.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public final class AuditLog {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final String AUDIT_ENABLED = "audit.enabled";
    public static final String AUDIT_SINK_CLASS = "audit.sink.class";

    private static final Logger logger = LoggerFactory.getLogger(AuditLog.class);

    private static volatile AuditSink sink = new LoggerAuditSink();

    private AuditLog() {}

    /**
     * Configures the sink from the application configuration.
     */
    public static void configure(Configuration configuration) {
        if (!configuration.getBoolean(AUDIT_ENABLED, true)) {
            logger.info("Audit log disabled");
            setSink(null);
            return;
        }
        String sinkClass = configuration.getString(AUDIT_SINK_CLASS);
        if (sinkClass == null || sinkClass.trim().isEmpty()) {
            setSink(new LoggerAuditSink());
            return;
        }
        try {
            ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
            Class<?> type = Class.forName(sinkClass.trim(), true, classLoader);
            setSink((AuditSink) type.getConstructor().newInstance());
            logger.info("Audit log sink: {}", sinkClass);
        } catch (Exception e) {
            //Better to fail than to run without the audit log that was asked for
            throw new IllegalStateException("Could not create audit sink " + sinkClass, e);
        }
    }

    public static AuditSink getSink() {
        return sink;
    }

    /**
     * Sets the sink; null disables the audit log.
     */
    public static void setSink(AuditSink sink) {
        AuditLog.sink = sink;
    }

    public static boolean isEnabled() {
        return sink != null;
    }

    /**
     * Creates an event with the current time, user and request data. The event is recorded with
     * {@link AuditEvent#record()}.
     */
    public static AuditEvent event(String category, String action) {
        AuditEvent event = new AuditEvent(category, action);
        event.setUser(getCurrentUser());
        HttpServletRequest request = ElementsThreadLocals.getHttpServletRequest();
        if (request != null) {
            event.setRemoteAddress(request.getRemoteAddr());
            event.setMethod(request.getMethod());
            event.setUri(request.getRequestURI());
        }
        return event;
    }

    /**
     * Passes the event to the sink. Errors are logged and never propagated to the caller.
     */
    public static void record(AuditEvent event) {
        AuditSink current = sink;
        if (current == null || event == null) {
            return;
        }
        try {
            current.record(event);
        } catch (Throwable e) {
            logger.error("Could not record audit event " + event, e);
        }
    }

    /**
     * Returns the identifier of the user of the current thread, or null if nobody is logged in.
     */
    public static String getCurrentUser() {
        Subject subject = ThreadContext.getSubject();
        if (subject == null || subject.getPrincipal() == null) {
            return null;
        }
        return getUserId(subject.getPrincipal());
    }

    /**
     * Returns the identifier of a principal, using the PortofinoRealm if there is one.
     */
    public static String getUserId(Object principal) {
        if (principal == null) {
            return null;
        }
        try {
            if (SecurityUtils.getSecurityManager() instanceof RealmSecurityManager) {
                RealmSecurityManager securityManager = (RealmSecurityManager) SecurityUtils.getSecurityManager();
                if (securityManager.getRealms() != null) {
                    for (Realm realm : securityManager.getRealms()) {
                        if (realm instanceof PortofinoRealm && principal instanceof Serializable) {
                            return Objects.toString(((PortofinoRealm) realm).getUserId((Serializable) principal),
                                                    null);
                        }
                    }
                }
            }
        } catch (Exception e) {
            logger.debug("Could not get the id of user " + principal, e);
        }
        return principal.toString();
    }
}
