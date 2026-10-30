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

import org.apache.commons.configuration2.Configuration;

/**
 * What an {@link MfaProvider} can use to start a verification: the configuration and the application's mail
 * sending.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public interface MfaContext {

    Configuration getConfiguration();

    /** Sends an email with an HTML body, through the mail queue of the application. */
    void sendEmail(String to, String subject, String htmlBody) throws Exception;

}
