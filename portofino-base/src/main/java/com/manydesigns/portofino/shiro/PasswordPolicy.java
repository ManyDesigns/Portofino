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

import java.util.List;

/**
 * Rules for new passwords (sign up, password reset, password change). The default implementation is
 * {@link DefaultPasswordPolicy}; projects can provide their own with {@value PasswordPolicies#CLASS} or
 * {@link PasswordPolicies#setPolicy(PasswordPolicy)}.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public interface PasswordPolicy {

    /**
     * Checks a new password, adding the reasons it's not acceptable to errorMessages (localized).
     *
     * @param password the new password.
     * @param user the user name or email it belongs to, if known (can be null).
     * @return true if the password is acceptable.
     */
    boolean check(String password, String user, List<String> errorMessages);

}
