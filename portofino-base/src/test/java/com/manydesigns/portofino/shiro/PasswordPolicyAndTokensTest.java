package com.manydesigns.portofino.shiro;

import com.manydesigns.elements.ElementsThreadLocals;
import org.apache.commons.configuration2.BaseConfiguration;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.testng.Assert.*;

public class PasswordPolicyAndTokensTest {

    @BeforeMethod
    public void setUp() {
        ElementsThreadLocals.setupDefaultElementsContext();
    }

    @AfterMethod
    public void tearDown() {
        PasswordPolicies.configure(new BaseConfiguration());
        OneTimeTokens.configure(new BaseConfiguration());
        ElementsThreadLocals.removeElementsContext();
    }

    static boolean check(String password, String user) {
        return PasswordPolicies.check(password, user, new ArrayList<>());
    }

    @Test
    public void testDefaultPolicy() {
        PasswordPolicies.configure(new BaseConfiguration());
        assertTrue(PasswordPolicies.getPolicy() instanceof DefaultPasswordPolicy);
        assertTrue(check("correct horse battery", null));
        assertTrue(check("onlylettersbutlong", null), "no composition rules");
        assertFalse(check("Short1!", null));
        assertFalse(check("", null));
        assertFalse(check(null, null));
        assertFalse(check("Password123", null), "common password");
        assertFalse(check("aaaaaaaaaaaaaa", null), "repeated character");
        assertFalse(check("ada.lovelace2026", "ada.lovelace@example.com"), "contains the user name");
        assertTrue(check("ada.lovelace2026", "bob@example.com"));
        StringBuilder tooLong = new StringBuilder();
        for (int i = 0; i < 130; i++) {
            tooLong.append((char) ('a' + i % 26));
        }
        assertFalse(check(tooLong.toString(), null));
        List<String> errors = new ArrayList<>();
        PasswordPolicies.check("short", null, errors);
        assertEquals(errors.size(), 1);
    }

    @Test
    public void testConfigurationAndDisabled() {
        BaseConfiguration configuration = new BaseConfiguration();
        configuration.setProperty(DefaultPasswordPolicy.MIN_LENGTH, 16);
        PasswordPolicies.configure(configuration);
        assertFalse(check("fifteen chars ok", null) && "fifteen chars ok".length() < 16);
        assertFalse(check("abcdefghijklmno", null));
        //Disabled: the rules of earlier versions (8 characters, not only letters)
        configuration.setProperty(PasswordPolicies.ENABLED, false);
        PasswordPolicies.configure(configuration);
        assertNull(PasswordPolicies.getPolicy());
        assertTrue(check("abc12345", null));
        assertFalse(check("abcdefghijkl", null));
        assertFalse(check("abc1234", null));
    }

    @Test
    public void testTokens() {
        OneTimeTokens.configure(new BaseConfiguration());
        String token = OneTimeTokens.newPasswordResetToken();
        assertTrue(token.matches("[a-z0-9]{32}-\\d+"), token);
        assertFalse(OneTimeTokens.isExpired(token));
        long expiry = Long.parseLong(token.substring(token.indexOf('-') + 1));
        long expected = Instant.now().plus(Duration.ofMinutes(60)).getEpochSecond();
        assertTrue(Math.abs(expiry - expected) < 5);
        assertFalse(OneTimeTokens.isExpired(OneTimeTokens.newSignUpToken()));
        assertTrue(OneTimeTokens.isExpired(OneTimeTokens.newToken(Duration.ofSeconds(-1))));
        //Tokens of earlier versions, without expiration, and invalid ones are rejected
        assertTrue(OneTimeTokens.isExpired("abcdefghijklmnopqrst"));
        assertTrue(OneTimeTokens.isExpired("abc-notanumber"));
        assertTrue(OneTimeTokens.isExpired(null));
    }

    @Test
    public void testTokensWithoutExpiration() {
        BaseConfiguration configuration = new BaseConfiguration();
        configuration.setProperty(OneTimeTokens.EXPIRATION_ENABLED, false);
        OneTimeTokens.configure(configuration);
        String token = OneTimeTokens.newPasswordResetToken();
        assertFalse(token.contains("-"));
        assertFalse(OneTimeTokens.isExpired(token));
        assertFalse(OneTimeTokens.isExpired("abcdefghijklmnopqrst"));
    }
}
