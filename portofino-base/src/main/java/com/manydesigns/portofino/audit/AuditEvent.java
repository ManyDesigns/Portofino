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

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * An event of the audit log: who did what, when, from where, on what, and with which outcome.
 *
 * Events are created with {@link AuditLog#event(String, String)}, which fills in the timestamp, the current user and
 * the request data, and recorded with {@link #record()} or {@link AuditLog#record(AuditEvent)}. Producers put in
 * the details whatever describes the event (e.g. the changed fields and their values); it's up to the
 * {@link AuditSink} to decide what to keep, mask or discard. Passwords and tokens must never be put in an event.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class AuditEvent {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    //Categories
    /** Authentication and account events: login, logout, password reset and change, sign up. */
    public static final String SECURITY = "security";
    /** Requests rejected for security reasons: missing permissions, cross-site requests, invalid uploads. */
    public static final String DENIED = "denied";
    /** Actions performed by users through buttons: saving, deleting, changing the application, etc. */
    public static final String ACTION = "action";
    /** Changes to persistent data. */
    public static final String DATA = "data";
    /** Read access to data. */
    public static final String ACCESS = "access";

    public enum Outcome { SUCCESS, FAILURE, DENIED }

    protected Instant timestamp = Instant.now();
    protected String category;
    protected String action;
    protected Outcome outcome = Outcome.SUCCESS;
    protected String user;
    protected String remoteAddress;
    protected String method;
    protected String uri;
    protected String target;
    protected String key;
    protected String message;
    protected final Map<String, Object> details = new LinkedHashMap<>();

    public AuditEvent(String category, String action) {
        this.category = category;
        this.action = action;
    }

    /**
     * Records this event with the current sink.
     */
    public void record() {
        AuditLog.record(this);
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public AuditEvent setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
        return this;
    }

    public String getCategory() {
        return category;
    }

    public AuditEvent setCategory(String category) {
        this.category = category;
        return this;
    }

    public String getAction() {
        return action;
    }

    public AuditEvent setAction(String action) {
        this.action = action;
        return this;
    }

    public Outcome getOutcome() {
        return outcome;
    }

    public AuditEvent setOutcome(Outcome outcome) {
        this.outcome = outcome;
        return this;
    }

    /** The identifier of the user who performed the action, or attempted to (e.g. the user name of a failed login). */
    public String getUser() {
        return user;
    }

    public AuditEvent setUser(String user) {
        this.user = user;
        return this;
    }

    public String getRemoteAddress() {
        return remoteAddress;
    }

    public AuditEvent setRemoteAddress(String remoteAddress) {
        this.remoteAddress = remoteAddress;
        return this;
    }

    /** The HTTP method of the request. */
    public String getMethod() {
        return method;
    }

    public AuditEvent setMethod(String method) {
        this.method = method;
        return this;
    }

    /** The URI of the request, without the query string. */
    public String getUri() {
        return uri;
    }

    public AuditEvent setUri(String uri) {
        this.uri = uri;
        return this;
    }

    /** What the action was performed on, e.g. a page path or an entity name. */
    public String getTarget() {
        return target;
    }

    public AuditEvent setTarget(String target) {
        this.target = target;
        return this;
    }

    /** The identifier of the object the action was performed on, e.g. a primary key. */
    public String getKey() {
        return key;
    }

    public AuditEvent setKey(String key) {
        this.key = key;
        return this;
    }

    public String getMessage() {
        return message;
    }

    public AuditEvent setMessage(String message) {
        this.message = message;
        return this;
    }

    public Map<String, Object> getDetails() {
        return Collections.unmodifiableMap(details);
    }

    public AuditEvent detail(String name, Object value) {
        details.put(name, value);
        return this;
    }

    public AuditEvent removeDetail(String name) {
        details.remove(name);
        return this;
    }

    @Override
    public String toString() {
        return "AuditEvent{" + category + "/" + action + " " + outcome + " user=" + user + " target=" + target +
               " key=" + key + "}";
    }
}
