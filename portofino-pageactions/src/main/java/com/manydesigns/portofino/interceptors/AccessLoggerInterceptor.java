package com.manydesigns.portofino.interceptors;

import com.manydesigns.elements.stripes.ElementsActionBeanContext;
import com.manydesigns.portofino.audit.AccessAuditable;
import com.manydesigns.portofino.audit.AuditEvent;
import com.manydesigns.portofino.audit.AuditLog;
import com.manydesigns.portofino.modules.BaseModule;
import com.manydesigns.portofino.pageactions.log.LogAccesses;
import com.manydesigns.portofino.stripes.ForbiddenAccessResolution;
import net.sourceforge.stripes.action.ActionBeanContext;
import net.sourceforge.stripes.action.ErrorResolution;
import net.sourceforge.stripes.action.Resolution;
import net.sourceforge.stripes.controller.ExecutionContext;
import net.sourceforge.stripes.controller.Interceptor;
import net.sourceforge.stripes.controller.Intercepts;
import net.sourceforge.stripes.controller.LifecycleStage;
import org.apache.commons.configuration2.Configuration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.ServletContext;
import java.lang.reflect.Method;

/**
 * Logs the accesses to the actions annotated with {@link LogAccesses} and records them in the audit log as events
 * with category {@value AuditEvent#ACCESS} (read access to data, e.g. to personal data of special categories).
 * Actions implementing {@link AccessAuditable} (e.g. CRUD pages) describe the data that was read. With the
 * configuration property {@value #AUDIT_ACCESS_ALL} set to true, the accesses to all pages are recorded.
 */
@Intercepts(LifecycleStage.EventHandling)
public class AccessLoggerInterceptor implements Interceptor {

    public static final String AUDIT_ACCESS_ALL = "audit.access.all";

    public static final Logger logger = LoggerFactory.getLogger(AccessLoggerInterceptor.class);

    @Override
    public Resolution intercept(ExecutionContext context) throws Exception {
        Object bean = context.getActionBean();
        Method handler = context.getHandler();
        if(isToBeLogged(bean, handler)) {
            logger.info(
                    "ActionBean, method " + handler.getName() +
                    ", event " + context.getActionBeanContext().getEventName() +
                    ", query string " + context.getActionBeanContext().getRequest().getQueryString());
        }
        ActionBeanContext actionBeanContext = context.getActionBeanContext();
        if(!isAccessAudited(bean, handler, actionBeanContext.getServletContext())) {
            return context.proceed();
        }
        AuditEvent.Outcome outcome = AuditEvent.Outcome.SUCCESS;
        try {
            Resolution resolution = context.proceed();
            if(resolution instanceof ForbiddenAccessResolution) {
                outcome = AuditEvent.Outcome.DENIED;
            } else if(resolution instanceof ErrorResolution) {
                outcome = AuditEvent.Outcome.FAILURE;
            }
            return resolution;
        } catch (Exception e) {
            outcome = AuditEvent.Outcome.FAILURE;
            throw e;
        } finally {
            recordAccess(bean, handler, getTarget(actionBeanContext), outcome);
        }
    }

    /**
     * Returns true if the access to the handler must be recorded in the audit log.
     */
    public static boolean isAccessAudited(Object resource, Method handler, ServletContext servletContext) {
        if(!AuditLog.isEnabled() || resource == null || handler == null) {
            return false;
        }
        LogAccesses annotation = handler.getAnnotation(LogAccesses.class);
        if(annotation == null) {
            annotation = resource.getClass().getAnnotation(LogAccesses.class);
        }
        if(annotation != null) {
            return annotation.value();
        }
        Configuration configuration = servletContext == null ? null :
                (Configuration) servletContext.getAttribute(BaseModule.PORTOFINO_CONFIGURATION);
        return configuration != null && configuration.getBoolean(AUDIT_ACCESS_ALL, false);
    }

    /**
     * Records an access event, described by the resource if it implements {@link AccessAuditable}.
     */
    public static void recordAccess(Object resource, Method handler, String target, AuditEvent.Outcome outcome) {
        AuditEvent event = AuditLog.event(AuditEvent.ACCESS, handler.getName())
                .setTarget(target)
                .setOutcome(outcome);
        if(resource instanceof AccessAuditable) {
            try {
                ((AccessAuditable) resource).describeAccess(event, handler);
            } catch (Exception e) {
                logger.warn("Could not describe the access to " + target, e);
            }
        }
        event.record();
    }

    protected String getTarget(ActionBeanContext context) {
        if(context instanceof ElementsActionBeanContext) {
            return ((ElementsActionBeanContext) context).getActionPath();
        }
        return context.getRequest().getRequestURI();
    }

    public static boolean isToBeLogged(Object resource, Method handler) {
        if (resource != null) {
            Boolean log = null;
            Class<?> resourceClass = resource.getClass();

            LogAccesses annotation;
            if(handler != null) {
                annotation = handler.getAnnotation(LogAccesses.class);
                if(annotation != null) {
                    log = annotation.value();
                }
            }
            if(log == null) {
                annotation = resourceClass.getAnnotation(LogAccesses.class);
                log = (annotation != null && annotation.value());
            }
            return log;
        }
        return false;
    }
}
