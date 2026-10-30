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

import java.time.Duration;

/**
 * Limits the attempts of security-sensitive operations (login, password reset requests, password changes) to
 * protect against brute force, credential stuffing and password spraying attacks, and against email flooding.
 *
 * The default implementation, {@link InMemoryLoginAttemptLimiter}, keeps the counters in memory. Projects can
 * replace it with their own (e.g. shared among the nodes of a cluster through a database or Redis, or with
 * different rules) by setting the {@value LoginThrottling#LIMITER_CLASS} property to a class with a public
 * constructor taking an {@code org.apache.commons.configuration2.Configuration} or without arguments, or by calling
 * {@link LoginThrottling#setLimiter(LoginAttemptLimiter)}. Implementations must be thread safe.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public interface LoginAttemptLimiter {

    /** Login with user name and password (form, REST login, HTTP basic authentication). */
    String LOGIN = "login";
    /** Request of a password reset email; every request counts as an attempt. */
    String PASSWORD_RESET_REQUEST = "password.reset.request";
    /** Password change by a logged in user (verification of the current password). */
    String PASSWORD_CHANGE = "password.change";

    /**
     * Returns how long the operation is still blocked for the given user and remote address, or null if it is
     * allowed.
     *
     * @param operation one of the constants of this interface, or an operation defined by the application.
     * @param user the user name, email or other identifier the operation refers to; can be null.
     * @param remoteAddress the address of the client; can be null.
     */
    Duration getBlockedFor(String operation, String user, String remoteAddress);

    /** Records a failed attempt (or, for operations limited by number of requests, a request). */
    void recordFailure(String operation, String user, String remoteAddress);

    /** Records a successful attempt. */
    void recordSuccess(String operation, String user, String remoteAddress);

}
