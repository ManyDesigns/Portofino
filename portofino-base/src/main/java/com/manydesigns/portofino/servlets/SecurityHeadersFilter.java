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

package com.manydesigns.portofino.servlets;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Adds security headers to every response:
 * <ul>
 *     <li>X-Content-Type-Options: nosniff</li>
 *     <li>X-Frame-Options: SAMEORIGIN and Content-Security-Policy: frame-ancestors 'self' (clickjacking)</li>
 *     <li>Referrer-Policy: strict-origin-when-cross-origin, so that URLs with tokens or personal data (e.g. password
 *     reset links, search criteria) are not sent to other sites</li>
 *     <li>Strict-Transport-Security, on HTTPS requests only</li>
 * </ul>
 * Each header can be changed with a filter init-param named after it, or removed with an empty value; e.g. to allow
 * embedding the application in other sites, redeclare the filter in web.xml with the same name
 * (PortofinoSecurityHeadersFilter) and empty X-Frame-Options and Content-Security-Policy parameters.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class SecurityHeadersFilter implements Filter {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final String STRICT_TRANSPORT_SECURITY = "Strict-Transport-Security";

    public static final Map<String, String> DEFAULT_HEADERS;
    static {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("X-Content-Type-Options", "nosniff");
        headers.put("X-Frame-Options", "SAMEORIGIN");
        headers.put("Content-Security-Policy", "frame-ancestors 'self'; object-src 'none'; base-uri 'self'");
        headers.put("Referrer-Policy", "strict-origin-when-cross-origin");
        headers.put(STRICT_TRANSPORT_SECURITY, "max-age=31536000");
        DEFAULT_HEADERS = Collections.unmodifiableMap(headers);
    }

    protected final Map<String, String> headers = new LinkedHashMap<>(DEFAULT_HEADERS);

    public void init(FilterConfig filterConfig) {
        for (String name : DEFAULT_HEADERS.keySet()) {
            String value = filterConfig.getInitParameter(name);
            if (value != null) {
                headers.put(name, value.trim());
            }
        }
    }

    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (response instanceof HttpServletResponse) {
            HttpServletResponse httpResponse = (HttpServletResponse) response;
            for (Map.Entry<String, String> header : headers.entrySet()) {
                if (header.getValue().isEmpty() || httpResponse.containsHeader(header.getKey())) {
                    continue;
                }
                if (STRICT_TRANSPORT_SECURITY.equals(header.getKey()) &&
                    !(request instanceof HttpServletRequest && request.isSecure())) {
                    //Only meaningful (and allowed by the spec) over HTTPS
                    continue;
                }
                httpResponse.setHeader(header.getKey(), header.getValue());
            }
        }
        chain.doFilter(request, response);
    }

    public void destroy() {}
}
