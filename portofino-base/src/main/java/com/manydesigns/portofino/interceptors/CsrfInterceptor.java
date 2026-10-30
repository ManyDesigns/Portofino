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

package com.manydesigns.portofino.interceptors;

import com.manydesigns.portofino.audit.AuditEvent;
import com.manydesigns.portofino.audit.AuditLog;
import com.manydesigns.portofino.buttons.annotations.Button;
import com.manydesigns.portofino.buttons.annotations.Buttons;
import com.manydesigns.portofino.modules.BaseModule;
import net.sourceforge.stripes.action.ErrorResolution;
import net.sourceforge.stripes.action.Resolution;
import net.sourceforge.stripes.controller.ExecutionContext;
import net.sourceforge.stripes.controller.Interceptor;
import net.sourceforge.stripes.controller.Intercepts;
import net.sourceforge.stripes.controller.LifecycleStage;
import org.apache.commons.configuration2.Configuration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.Method;
import java.net.URI;

/**
 * Protects against cross-site request forgery the event handlers that are bound to buttons (annotated with
 * {@link Button} or {@link Buttons}), i.e. the actions that create, modify or delete data.
 *
 * The session cookie is SameSite=Lax, so browsers don't send it with cross-site POST requests; however, Stripes
 * also runs events requested with GET (e.g. /page/1?delete), and Lax cookies are sent with cross-site top-level
 * GET navigations, e.g. when the user follows a link on another site. This interceptor rejects requests to button
 * handlers that come from another site, using the Sec-Fetch-Site header sent by browsers or, when it's missing,
 * the Origin header. Requests without either header (e.g. from non-browser clients) are allowed.
 *
 * It can be disabled with the configuration property {@value #CSRF_PROTECTION_ENABLED}.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
@Intercepts(LifecycleStage.EventHandling)
public class CsrfInterceptor implements Interceptor {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final String CSRF_PROTECTION_ENABLED = "csrf.protection.enabled";

    public final static Logger logger = LoggerFactory.getLogger(CsrfInterceptor.class);

    public Resolution intercept(ExecutionContext context) throws Exception {
        Method handler = context.getHandler();
        HttpServletRequest request = context.getActionBeanContext().getRequest();
        if (handler != null && isButtonHandler(handler) && isEnabled(request) && isCrossSite(request)) {
            logger.warn("Rejected cross-site request to {} (event {}, Sec-Fetch-Site: {}, Origin: {}, Referer: {})",
                    request.getRequestURI(), handler.getName(), request.getHeader("Sec-Fetch-Site"),
                    request.getHeader("Origin"), request.getHeader("Referer"));
            AuditLog.event(AuditEvent.DENIED, "cross-site.request").setOutcome(AuditEvent.Outcome.DENIED)
                    .detail("event", handler.getName())
                    .detail("secFetchSite", request.getHeader("Sec-Fetch-Site"))
                    .detail("origin", request.getHeader("Origin"))
                    .detail("referer", request.getHeader("Referer"))
                    .record();
            return new ErrorResolution(HttpServletResponse.SC_FORBIDDEN, "Cross-site request rejected");
        }
        return context.proceed();
    }

    protected boolean isButtonHandler(Method handler) {
        return handler.isAnnotationPresent(Button.class) || handler.isAnnotationPresent(Buttons.class);
    }

    protected boolean isEnabled(HttpServletRequest request) {
        Configuration configuration =
                (Configuration) request.getServletContext().getAttribute(BaseModule.PORTOFINO_CONFIGURATION);
        return configuration == null || configuration.getBoolean(CSRF_PROTECTION_ENABLED, true);
    }

    /**
     * Returns true if the request was made by a page of another site.
     */
    public static boolean isCrossSite(HttpServletRequest request) {
        String fetchSite = request.getHeader("Sec-Fetch-Site");
        if (fetchSite != null) {
            //same-origin, same-site, none (typed URL, bookmark) or cross-site
            return "cross-site".equalsIgnoreCase(fetchSite);
        }
        //Browsers that don't send Fetch Metadata headers send Origin with POST requests
        String origin = request.getHeader("Origin");
        if (origin == null) {
            return false;
        }
        if ("null".equals(origin)) {
            //Sandboxed iframes, data: URLs, cross-origin redirects
            return true;
        }
        try {
            String host = new URI(origin).getHost();
            return host == null || !host.equalsIgnoreCase(request.getServerName());
        } catch (Exception e) {
            return true;
        }
    }
}
