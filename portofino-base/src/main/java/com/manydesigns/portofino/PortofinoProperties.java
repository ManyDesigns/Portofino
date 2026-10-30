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

package com.manydesigns.portofino;

/**
 * Keys for configuration properties.
 *
 * @author Paolo Predonzani     - paolo.predonzani@manydesigns.com
 * @author Angelo Lupo          - angelo.lupo@manydesigns.com
 * @author Giampiero Granatella - giampiero.granatella@manydesigns.com
 * @author Alessio Stalla       - alessio.stalla@manydesigns.com
 */
public final class PortofinoProperties {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    //**************************************************************************
    // Property names
    //**************************************************************************

    //App properties
    public static final String BLOBS_DIR_PATH = "blobs.dir.path";
    public static final String APP_NAME = "app.name";
    public static final String APP_LOGO = "app.logo";
    public static final String APP_VERSION = "app.version";
    public static final String LANDING_PAGE = "landing.page";
    /**
     * The public URL of the application, including the context path (e.g. https://example.com/app). It is used to
     * build the links sent by email (password reset, sign up confirmation) instead of the Host of the request,
     * which is chosen by the client.
     */
    public static final String APP_URL = "app.url";

    //Server config
    public static final String HOSTNAMES = "portofino.hostnames";
    public static final String URL_ENCODING = "url.encoding";
    public static final String URL_ENCODING_DEFAULT = "UTF-8";
    public static final String TEMP_FILE_SERVICE_CLASS = "temp.file.service.class";

    //Login
    public static final String LOGIN_PAGE = "login.page";

    //The mail address used as the from: field in email messages sent by the application (e.g. password change)
    public static final String MAIL_FROM = "mail.from";

    //Groovy
    public static final String GROOVY_PRELOAD_PAGES = "groovy.preloadPages";
    public static final String GROOVY_PRELOAD_CLASSES = "groovy.preloadClasses";

    private PortofinoProperties() {}
}
