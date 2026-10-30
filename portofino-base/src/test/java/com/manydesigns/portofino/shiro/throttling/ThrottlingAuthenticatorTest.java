package com.manydesigns.portofino.shiro.throttling;

import com.manydesigns.elements.ElementsThreadLocals;
import com.manydesigns.portofino.audit.AuditAuthenticationListener;
import com.manydesigns.portofino.audit.AuditEvent;
import com.manydesigns.portofino.audit.AuditLog;
import com.manydesigns.portofino.audit.AuditSink;
import org.apache.commons.configuration2.BaseConfiguration;
import org.apache.shiro.authc.ExcessiveAttemptsException;
import org.apache.shiro.authc.IncorrectCredentialsException;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.authc.pam.ModularRealmAuthenticator;
import org.apache.shiro.mgt.DefaultSecurityManager;
import org.apache.shiro.realm.SimpleAccountRealm;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.testng.Assert.*;

public class ThrottlingAuthenticatorTest {

    public static class NeverBlock implements LoginAttemptLimiter {
        public Duration getBlockedFor(String operation, String user, String remoteAddress) { return null; }
        public void recordFailure(String operation, String user, String remoteAddress) {}
        public void recordSuccess(String operation, String user, String remoteAddress) {}
    }

    DefaultSecurityManager securityManager;
    SimpleAccountRealm realm;
    BaseConfiguration configuration;
    final List<AuditEvent> events = new ArrayList<>();
    AuditSink originalSink;

    @BeforeMethod
    public void setUp() {
        realm = new SimpleAccountRealm();
        realm.addAccount("ada", "secret");
        securityManager = new DefaultSecurityManager();
        configuration = new BaseConfiguration();
        configuration.setProperty(LoginThrottling.ENABLED, true);
        ElementsThreadLocals.setupDefaultElementsContext();
        ElementsThreadLocals.setHttpServletRequest((HttpServletRequest) Proxy.newProxyInstance(
                HttpServletRequest.class.getClassLoader(), new Class[] { HttpServletRequest.class },
                (p, method, args) -> "getRemoteAddr".equals(method.getName()) ? "10.0.0.1" : null));
        events.clear();
        originalSink = AuditLog.getSink();
        AuditLog.setSink(events::add);
    }

    @AfterMethod
    public void tearDown() {
        LoginThrottling.setLimiter(null);
        AuditLog.setSink(originalSink);
        ElementsThreadLocals.removeElementsContext();
        ThreadContext.remove();
    }

    Subject subject() {
        ThreadContext.bind(securityManager);
        Subject subject = new Subject.Builder(securityManager).buildSubject();
        ThreadContext.bind(subject);
        return subject;
    }

    @Test
    public void testDisabledByDefault() {
        LoginThrottling.install(securityManager, new BaseConfiguration());
        assertNull(LoginThrottling.getLimiter());
        assertEquals(securityManager.getAuthenticator().getClass(), ModularRealmAuthenticator.class);
    }

    @Test
    public void testBlocksAfterFailures() {
        //As in PageactionsModule: throttling, then listeners, then the realm
        LoginThrottling.install(securityManager, configuration);
        AuditAuthenticationListener.install(securityManager);
        securityManager.setRealm(realm);
        assertTrue(securityManager.getAuthenticator() instanceof ThrottlingAuthenticator);
        assertTrue(LoginThrottling.getLimiter() instanceof InMemoryLoginAttemptLimiter);

        Subject subject = subject();
        for (int i = 0; i < 5; i++) {
            expectThrows(IncorrectCredentialsException.class,
                    () -> subject.login(new UsernamePasswordToken("ada", "wrong")));
        }
        //Blocked even with the right password
        expectThrows(ExcessiveAttemptsException.class,
                () -> subject.login(new UsernamePasswordToken("ada", "secret")));
        assertFalse(subject.isAuthenticated());

        AuditEvent last = events.get(events.size() - 1);
        assertEquals(last.getAction(), "login");
        assertEquals(last.getOutcome(), AuditEvent.Outcome.FAILURE);
        assertEquals(last.getDetails().get("reason"), "ExcessiveAttemptsException");
        assertEquals(events.size(), 6);
    }

    @Test
    public void testSuccessResetsCounter() {
        LoginThrottling.install(securityManager, configuration);
        securityManager.setRealm(realm);
        Subject subject = subject();
        for (int i = 0; i < 4; i++) {
            expectThrows(IncorrectCredentialsException.class,
                    () -> subject.login(new UsernamePasswordToken("ada", "wrong")));
        }
        subject.login(new UsernamePasswordToken("ada", "secret"));
        subject.logout();
        Subject other = subject();
        for (int i = 0; i < 4; i++) {
            expectThrows(IncorrectCredentialsException.class,
                    () -> other.login(new UsernamePasswordToken("ada", "wrong")));
        }
        other.login(new UsernamePasswordToken("ada", "secret"));
        assertTrue(other.isAuthenticated());
    }

    @Test
    public void testListenersInstalledBeforeArePreserved() {
        AuditAuthenticationListener.install(securityManager);
        LoginThrottling.install(securityManager, configuration);
        securityManager.setRealm(realm);
        expectThrows(IncorrectCredentialsException.class,
                () -> subject().login(new UsernamePasswordToken("ada", "wrong")));
        assertEquals(events.size(), 1);
    }

    @Test
    public void testCustomLimiter() {
        configuration.setProperty(LoginThrottling.LIMITER_CLASS, NeverBlock.class.getName());
        LoginThrottling.install(securityManager, configuration);
        securityManager.setRealm(realm);
        assertTrue(LoginThrottling.getLimiter() instanceof NeverBlock);
        Subject subject = subject();
        for (int i = 0; i < 10; i++) {
            expectThrows(IncorrectCredentialsException.class,
                    () -> subject.login(new UsernamePasswordToken("ada", "wrong")));
        }
        subject.login(new UsernamePasswordToken("ada", "secret"));

        configuration.setProperty(LoginThrottling.LIMITER_CLASS, "com.example.Missing");
        expectThrows(IllegalStateException.class, () -> LoginThrottling.install(new DefaultSecurityManager(), configuration));
    }
}
