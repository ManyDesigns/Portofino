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

/**
 * A second authentication factor (multi-factor authentication). The default implementation,
 * {@link EmailMfaProvider}, sends a one-time code by email; other providers (TOTP apps, SMS, push notifications,
 * external identity providers, etc.) implement this interface and are configured with {@value Mfa#PROVIDER_CLASS}
 * or {@link Mfa#setProvider(MfaProvider)}. Implementations must be thread safe; per-login state goes in the
 * {@link MfaChallenge}, which is kept in the HTTP session until the login is completed.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public interface MfaProvider {

    /**
     * Starts the verification of the second factor of a user who has entered the right password, e.g. by sending a
     * code. Returns the state of the verification, or null if the user has no second factor of this kind (e.g. no
     * email address).
     */
    MfaChallenge startChallenge(Serializable principal, MfaContext context) throws Exception;

    /**
     * Verifies the code entered by the user. Expiration and the number of attempts are checked by the caller.
     */
    boolean verify(MfaChallenge challenge, String code);

}
