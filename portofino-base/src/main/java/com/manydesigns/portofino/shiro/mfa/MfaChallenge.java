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

import java.io.Serializable;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * The state of the verification of a second factor during a login, kept in the HTTP session: when it expires, the
 * failed attempts, and provider-specific data (e.g. the hash of a code sent by email). It must never contain the
 * code itself in clear.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class MfaChallenge implements Serializable {

    protected final Instant expiresAt;
    protected final Map<String, Serializable> data = new HashMap<>();
    /** Text shown to the user, e.g. where the code was sent ("a***@example.com"). */
    protected String hint;
    protected int failedAttempts;

    public MfaChallenge(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public boolean isExpired() {
        return expiresAt != null && !Instant.now().isBefore(expiresAt);
    }

    public Map<String, Serializable> getData() {
        return data;
    }

    public String getHint() {
        return hint;
    }

    public MfaChallenge setHint(String hint) {
        this.hint = hint;
        return this;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public void recordFailedAttempt() {
        failedAttempts++;
    }
}
