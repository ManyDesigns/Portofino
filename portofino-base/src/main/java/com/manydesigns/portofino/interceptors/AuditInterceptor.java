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

import com.manydesigns.elements.stripes.ElementsActionBeanContext;
import com.manydesigns.portofino.actions.user.LoginAction;
import com.manydesigns.portofino.audit.AuditEvent;
import com.manydesigns.portofino.audit.AuditLog;
import com.manydesigns.portofino.buttons.annotations.Button;
import com.manydesigns.portofino.buttons.annotations.Buttons;
import com.manydesigns.portofino.stripes.ForbiddenAccessResolution;
import net.sourceforge.stripes.action.ActionBean;
import net.sourceforge.stripes.action.ActionBeanContext;
import net.sourceforge.stripes.action.ErrorResolution;
import net.sourceforge.stripes.action.Resolution;
import net.sourceforge.stripes.controller.ExecutionContext;
import net.sourceforge.stripes.controller.Interceptor;
import net.sourceforge.stripes.controller.Intercepts;
import net.sourceforge.stripes.controller.LifecycleStage;

import java.lang.reflect.Method;

/**
 * Records in the audit log the execution of the event handlers bound to buttons (annotated with {@link Button} or
 * {@link Buttons}): the actions that create, modify or delete data or change the application. The event has
 * category {@value AuditEvent#ACTION}, action equal to the name of the event, and the path of the page as target.
 * Request parameters are not recorded. Login actions are recorded by
 * {@link com.manydesigns.portofino.audit.AuditAuthenticationListener}.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
@Intercepts(LifecycleStage.EventHandling)
public class AuditInterceptor implements Interceptor {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public Resolution intercept(ExecutionContext context) throws Exception {
        Method handler = context.getHandler();
        ActionBean actionBean = context.getActionBean();
        if (!AuditLog.isEnabled() || handler == null || !isAudited(actionBean, handler)) {
            return context.proceed();
        }
        ActionBeanContext actionBeanContext = context.getActionBeanContext();
        AuditEvent event = AuditLog.event(AuditEvent.ACTION, handler.getName())
                .setTarget(getTarget(actionBeanContext))
                .detail("actionBean", actionBean.getClass().getName());
        try {
            Resolution resolution = context.proceed();
            if (resolution instanceof ForbiddenAccessResolution) {
                event.setOutcome(AuditEvent.Outcome.DENIED);
            } else if (resolution instanceof ErrorResolution) {
                event.setOutcome(AuditEvent.Outcome.FAILURE)
                     .detail("status", ((ErrorResolution) resolution).getErrorCode());
            }
            return resolution;
        } catch (Exception e) {
            event.setOutcome(AuditEvent.Outcome.FAILURE).detail("error", e.getClass().getName());
            throw e;
        } finally {
            event.record();
        }
    }

    protected boolean isAudited(ActionBean actionBean, Method handler) {
        return !(actionBean instanceof LoginAction) &&
               (handler.isAnnotationPresent(Button.class) || handler.isAnnotationPresent(Buttons.class));
    }

    protected String getTarget(ActionBeanContext context) {
        if (context instanceof ElementsActionBeanContext) {
            return ((ElementsActionBeanContext) context).getActionPath();
        }
        return context.getRequest().getRequestURI();
    }
}
