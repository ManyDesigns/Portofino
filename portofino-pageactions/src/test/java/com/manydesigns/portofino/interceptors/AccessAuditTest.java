package com.manydesigns.portofino.interceptors;

import com.manydesigns.portofino.audit.AccessAuditable;
import com.manydesigns.portofino.audit.AuditEvent;
import com.manydesigns.portofino.audit.AuditLog;
import com.manydesigns.portofino.audit.AuditSink;
import com.manydesigns.portofino.modules.BaseModule;
import com.manydesigns.portofino.pageactions.log.LogAccesses;
import org.apache.commons.configuration2.BaseConfiguration;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import jakarta.servlet.ServletContext;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.testng.Assert.*;

public class AccessAuditTest {

    @LogAccesses
    public static class AuditedPage implements AccessAuditable {
        public void read() {}
        @LogAccesses(false)
        public void image() {}
        public void describeAccess(AuditEvent event, Method handler) {
            event.setKey("42").detail("entity", "patients");
        }
    }

    public static class PlainPage {
        public void read() {}
        @LogAccesses
        public void sensitive() {}
    }

    public static class BrokenPage implements AccessAuditable {
        public void read() {}
        public void describeAccess(AuditEvent event, Method handler) {
            throw new IllegalStateException("broken");
        }
    }

    final List<AuditEvent> events = new ArrayList<>();
    AuditSink originalSink;

    @BeforeMethod
    public void setUp() {
        originalSink = AuditLog.getSink();
        AuditLog.setSink(events::add);
    }

    @AfterMethod
    public void tearDown() {
        AuditLog.setSink(originalSink);
    }

    static ServletContext servletContext(boolean auditAll) {
        BaseConfiguration configuration = new BaseConfiguration();
        configuration.setProperty(AccessLoggerInterceptor.AUDIT_ACCESS_ALL, auditAll);
        return (ServletContext) Proxy.newProxyInstance(
                ServletContext.class.getClassLoader(), new Class[] { ServletContext.class },
                (p, method, args) -> "getAttribute".equals(method.getName()) &&
                        BaseModule.PORTOFINO_CONFIGURATION.equals(args[0]) ? configuration : null);
    }

    @Test
    public void testOptIn() throws Exception {
        ServletContext context = servletContext(false);
        assertTrue(AccessLoggerInterceptor.isAccessAudited(
                new AuditedPage(), AuditedPage.class.getMethod("read"), context));
        assertFalse(AccessLoggerInterceptor.isAccessAudited(
                new AuditedPage(), AuditedPage.class.getMethod("image"), context));
        assertFalse(AccessLoggerInterceptor.isAccessAudited(
                new PlainPage(), PlainPage.class.getMethod("read"), context));
        assertTrue(AccessLoggerInterceptor.isAccessAudited(
                new PlainPage(), PlainPage.class.getMethod("sensitive"), context));
        //All pages, except the explicitly excluded handlers
        ServletContext all = servletContext(true);
        assertTrue(AccessLoggerInterceptor.isAccessAudited(new PlainPage(), PlainPage.class.getMethod("read"), all));
        assertFalse(AccessLoggerInterceptor.isAccessAudited(
                new AuditedPage(), AuditedPage.class.getMethod("image"), all));
        //Audit log disabled
        AuditLog.setSink(null);
        assertFalse(AccessLoggerInterceptor.isAccessAudited(
                new AuditedPage(), AuditedPage.class.getMethod("read"), context));
    }

    @Test
    public void testRecordAccess() throws Exception {
        AccessLoggerInterceptor.recordAccess(
                new AuditedPage(), AuditedPage.class.getMethod("read"), "/patients/42", AuditEvent.Outcome.SUCCESS);
        AccessLoggerInterceptor.recordAccess(
                new BrokenPage(), BrokenPage.class.getMethod("read"), "/broken", AuditEvent.Outcome.FAILURE);
        assertEquals(events.size(), 2);
        AuditEvent event = events.get(0);
        assertEquals(event.getCategory(), AuditEvent.ACCESS);
        assertEquals(event.getAction(), "read");
        assertEquals(event.getTarget(), "/patients/42");
        assertEquals(event.getKey(), "42");
        assertEquals(event.getDetails().get("entity"), "patients");
        //A failure describing the access doesn't prevent recording it
        assertEquals(events.get(1).getTarget(), "/broken");
        assertEquals(events.get(1).getOutcome(), AuditEvent.Outcome.FAILURE);
    }
}
