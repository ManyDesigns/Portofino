package com.manydesigns.portofino.shiro.mfa;

import com.manydesigns.elements.ElementsThreadLocals;
import org.apache.commons.configuration2.BaseConfiguration;
import org.apache.commons.configuration2.Configuration;
import org.apache.shiro.authc.*;
import org.apache.shiro.authc.pam.ModularRealmAuthenticator;
import org.apache.shiro.mgt.DefaultSecurityManager;
import org.apache.shiro.realm.SimpleAccountRealm;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.Serializable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.testng.Assert.*;

public class MfaTest {

    public static class FixedCodeProvider extends EmailMfaProvider {
        @Override
        protected String generateCode() {
            return "123456";
        }
    }

    public static class NoFactorProvider implements MfaProvider {
        public MfaChallenge startChallenge(Serializable principal, MfaContext context) { return null; }
        public boolean verify(MfaChallenge challenge, String code) { return false; }
    }

    final List<String[]> emails = new ArrayList<>();
    BaseConfiguration configuration;
    DefaultSecurityManager securityManager;

    MfaContext context = new MfaContext() {
        public Configuration getConfiguration() { return configuration; }
        public void sendEmail(String to, String subject, String htmlBody) { emails.add(new String[] { to, subject, htmlBody }); }
    };

    @BeforeMethod
    public void setUp() {
        emails.clear();
        ElementsThreadLocals.setupDefaultElementsContext();
        configuration = new BaseConfiguration();
        configuration.setProperty(Mfa.ENABLED, true);
        SimpleAccountRealm realm = new SimpleAccountRealm();
        realm.addAccount("ada", "secret");
        securityManager = new DefaultSecurityManager();
        securityManager.setRealm(realm);
        ThreadContext.bind(securityManager);
    }

    @AfterMethod
    public void tearDown() {
        Mfa.setProvider(null);
        Mfa.setAllowUsersWithoutFactor(false);
        ElementsThreadLocals.removeElementsContext();
        ThreadContext.remove();
    }

    Subject subject() {
        Subject subject = new Subject.Builder(securityManager).buildSubject();
        ThreadContext.bind(subject);
        return subject;
    }

    @Test
    public void testEmailProvider() throws Exception {
        Map<String, Object> user = new HashMap<>();
        user.put("email", "ada.lovelace@example.com");
        FixedCodeProvider provider = new FixedCodeProvider();
        MfaChallenge challenge = provider.startChallenge((Serializable) user, context);
        assertEquals(emails.size(), 1);
        assertEquals(emails.get(0)[0], "ada.lovelace@example.com");
        assertEquals(challenge.getHint(), "a***@example.com");
        assertTrue(challenge.getExpiresAt().isAfter(Instant.now().plusSeconds(9 * 60)));
        assertFalse(challenge.getData().toString().contains("123456"), "the code must not be kept in clear");
        assertTrue(provider.verify(challenge, "123456"));
        assertTrue(provider.verify(challenge, " 123 456 "));
        assertFalse(provider.verify(challenge, "123457"));
        assertFalse(provider.verify(challenge, null));
        //Users without an email address have no second factor
        assertNull(provider.startChallenge((Serializable) new HashMap<String, Object>(), context));
        //Codes are random
        EmailMfaProvider random = new EmailMfaProvider();
        assertNotEquals(random.generateCode() + random.generateCode(), random.generateCode() + random.generateCode());
        assertTrue(random.generateCode().matches("\\d{6}"));
    }

    @Test
    public void testDisabledByDefault() {
        Mfa.install(securityManager, new BaseConfiguration());
        assertFalse(Mfa.isEnabled());
        assertTrue(securityManager.getAuthenticator() instanceof ModularRealmAuthenticator);
        subject().login(new UsernamePasswordToken("ada", "secret"));
    }

    @Test
    public void testLoginFlow() {
        Mfa.install(securityManager, configuration);
        assertTrue(Mfa.isEnabled());
        assertTrue(Mfa.getProvider() instanceof EmailMfaProvider);
        assertTrue(securityManager.getAuthenticator() instanceof MfaAuthenticator);

        //The password alone is not enough (e.g. REST login or HTTP basic authentication)
        Subject subject = subject();
        expectThrows(AuthenticationException.class, () -> subject.login(new UsernamePasswordToken("ada", "secret")));
        assertFalse(subject.isAuthenticated());

        //First factor: the password is verified without logging in
        expectThrows(IncorrectCredentialsException.class, () ->
                Mfa.authenticateFirstFactor(securityManager, new UsernamePasswordToken("ada", "wrong")));
        AuthenticationInfo info = Mfa.authenticateFirstFactor(securityManager, new UsernamePasswordToken("ada", "secret"));
        assertEquals(info.getPrincipals().getPrimaryPrincipal(), "ada");
        assertFalse(subject.isAuthenticated());
        //The first factor check doesn't leak to later logins
        expectThrows(AuthenticationException.class, () -> subject.login(new UsernamePasswordToken("ada", "secret")));

        //Second factor verified: the login is completed
        subject.login(new MfaVerifiedToken(info, false));
        assertTrue(subject.isAuthenticated());
        assertEquals(subject.getPrincipal(), "ada");
    }

    @Test
    public void testCustomProvider() {
        configuration.setProperty(Mfa.PROVIDER_CLASS, NoFactorProvider.class.getName());
        configuration.setProperty(Mfa.ALLOW_USERS_WITHOUT_FACTOR, true);
        Mfa.install(securityManager, configuration);
        assertTrue(Mfa.getProvider() instanceof NoFactorProvider);
        assertTrue(Mfa.isAllowUsersWithoutFactor());
        configuration.setProperty(Mfa.PROVIDER_CLASS, "com.example.Missing");
        expectThrows(IllegalStateException.class, () -> Mfa.install(new DefaultSecurityManager(), configuration));
    }
}
