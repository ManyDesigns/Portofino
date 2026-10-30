package com.manydesigns.portofino.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.configuration2.BaseConfiguration;
import org.apache.shiro.authc.IncorrectCredentialsException;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.mgt.DefaultSecurityManager;
import org.apache.shiro.realm.SimpleAccountRealm;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.testng.Assert.*;

public class AuditLogTest {

    public static class CollectingSink implements AuditSink {
        public final List<AuditEvent> events = new ArrayList<>();
        public void record(AuditEvent event) {
            events.add(event);
        }
    }

    public static class FailingSink implements AuditSink {
        public void record(AuditEvent event) {
            throw new RuntimeException("sink failure");
        }
    }

    AuditSink originalSink;
    CollectingSink sink;

    @BeforeMethod
    public void setUp() {
        originalSink = AuditLog.getSink();
        sink = new CollectingSink();
        AuditLog.setSink(sink);
    }

    @AfterMethod
    public void tearDown() {
        AuditLog.setSink(originalSink);
        ThreadContext.remove();
    }

    @Test
    public void testJsonFormat() throws Exception {
        AuditEvent event = new AuditEvent(AuditEvent.DATA, "update")
                .setUser("42").setTarget("/projects").setKey("PRJ1")
                .detail("title", "New title").detail("budget", new BigDecimal("10.50")).detail("closed", null);
        String json = new LoggerAuditSink().format(event);
        assertFalse(json.contains("\n"));
        JsonNode node = new ObjectMapper().readTree(json);
        assertEquals(node.get("category").asText(), "data");
        assertEquals(node.get("action").asText(), "update");
        assertEquals(node.get("outcome").asText(), "SUCCESS");
        assertEquals(node.get("user").asText(), "42");
        assertEquals(node.get("key").asText(), "PRJ1");
        assertEquals(node.get("details").get("title").asText(), "New title");
        assertTrue(json.contains("\"budget\":10.50"), json);
        assertTrue(node.get("details").has("closed"));
        assertFalse(node.has("remoteAddress"));
        assertNotNull(node.get("timestamp").asText());
    }

    @Test
    public void testUnserializableDetail() throws Exception {
        Object weird = new Object() {
            public String getValue() { throw new IllegalStateException("lazy"); }
            public String toString() { return "weird"; }
        };
        String json = new LoggerAuditSink().format(new AuditEvent(AuditEvent.DATA, "x").detail("v", weird));
        assertEquals(new ObjectMapper().readTree(json).get("details").get("v").asText(), "weird");
    }

    @Test
    public void testCustomSinkSelection() throws Exception {
        LoggerAuditSink securityOnly = new LoggerAuditSink() {
            @Override
            protected boolean accept(AuditEvent event) {
                return AuditEvent.SECURITY.equals(event.getCategory());
            }
        };
        assertTrue(securityOnly.accept(new AuditEvent(AuditEvent.SECURITY, "login")));
        assertFalse(securityOnly.accept(new AuditEvent(AuditEvent.DATA, "update")));
    }

    @Test
    public void testSinkErrorsDontPropagate() {
        AuditLog.setSink(new FailingSink());
        AuditLog.event(AuditEvent.SECURITY, "login").record();
        AuditLog.setSink(null);
        assertFalse(AuditLog.isEnabled());
        AuditLog.event(AuditEvent.SECURITY, "login").record();
    }

    @Test
    public void testConfigure() {
        BaseConfiguration configuration = new BaseConfiguration();
        configuration.setProperty(AuditLog.AUDIT_SINK_CLASS, CollectingSink.class.getName());
        AuditLog.configure(configuration);
        assertTrue(AuditLog.getSink() instanceof CollectingSink);

        configuration.setProperty(AuditLog.AUDIT_ENABLED, false);
        AuditLog.configure(configuration);
        assertFalse(AuditLog.isEnabled());

        configuration.setProperty(AuditLog.AUDIT_ENABLED, true);
        configuration.clearProperty(AuditLog.AUDIT_SINK_CLASS);
        AuditLog.configure(configuration);
        assertTrue(AuditLog.getSink() instanceof LoggerAuditSink);

        configuration.setProperty(AuditLog.AUDIT_SINK_CLASS, "com.example.Missing");
        expectThrows(IllegalStateException.class, () -> AuditLog.configure(configuration));
    }

    @Test
    public void testAuthenticationEvents() {
        SimpleAccountRealm realm = new SimpleAccountRealm();
        realm.addAccount("ada", "secret");
        DefaultSecurityManager securityManager = new DefaultSecurityManager(realm);
        AuditAuthenticationListener.install(securityManager);
        AuditAuthenticationListener.install(securityManager);
        ThreadContext.bind(securityManager);
        Subject subject = new Subject.Builder(securityManager).buildSubject();
        ThreadContext.bind(subject);

        expectThrows(IncorrectCredentialsException.class,
                () -> subject.login(new UsernamePasswordToken("ada", "wrong")));
        subject.login(new UsernamePasswordToken("ada", "secret"));
        assertEquals(AuditLog.getCurrentUser(), "ada");
        subject.logout();

        assertEquals(sink.events.size(), 3);
        AuditEvent failure = sink.events.get(0);
        assertEquals(failure.getAction(), "login");
        assertEquals(failure.getOutcome(), AuditEvent.Outcome.FAILURE);
        assertEquals(failure.getUser(), "ada");
        assertEquals(failure.getDetails().get("reason"), "IncorrectCredentialsException");
        assertFalse(failure.getDetails().toString().contains("wrong"), "the password must not be recorded");

        AuditEvent success = sink.events.get(1);
        assertEquals(success.getAction(), "login");
        assertEquals(success.getOutcome(), AuditEvent.Outcome.SUCCESS);
        assertEquals(success.getUser(), "ada");
        assertEquals(success.getDetails().get("authentication"), "UsernamePasswordToken");

        AuditEvent logout = sink.events.get(2);
        assertEquals(logout.getAction(), "logout");
        assertEquals(logout.getUser(), "ada");
    }
}
