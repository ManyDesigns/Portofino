package com.manydesigns.portofino.shiro;

import com.manydesigns.elements.reflection.ClassAccessor;
import org.apache.shiro.authc.*;
import org.apache.shiro.mgt.DefaultSecurityManager;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static com.manydesigns.portofino.shiro.LegacyPasswordHash.Encoding.*;
import static org.testng.Assert.*;

public class PasswordHashingTest {

    @AfterMethod
    public void tearDown() {
        ThreadContext.remove();
    }

    @Test
    public void testLegacyHashes() {
        assertEquals(new LegacyPasswordHash("SHA-1", HEX).encryptPassword("admin"),
                     "d033e22ae348aeb5660fc2140aec35850c4da997");
        assertEquals(new LegacyPasswordHash("MD5", HEX).encryptPassword("admin"), "21232f297a57a5a743894a0e4a801fc3");
        assertEquals(new LegacyPasswordHash("SHA-256", BASE64).encryptPassword("admin"),
                     "jGl25bVBBBW96Qi9Te4V37Fnqchz/Eu4qB9vKrRIqRg=");
        LegacyPasswordHash sha1 = new LegacyPasswordHash("SHA-1", HEX);
        assertTrue(sha1.passwordsMatch("admin", "D033E22AE348AEB5660FC2140AEC35850C4DA997"));
        assertFalse(sha1.passwordsMatch("Admin", "d033e22ae348aeb5660fc2140aec35850c4da997"));
        assertTrue(sha1.passwordsMatch("admin".toCharArray(), "d033e22ae348aeb5660fc2140aec35850c4da997"));
        assertEquals(new LegacyPasswordHash("SHA-1", HEX, 2).encryptPassword("admin"),
                     new LegacyPasswordHash("SHA-1", HEX).encryptPassword(new byte[] {
                             (byte) 0xd0, 0x33, (byte) 0xe2, 0x2a, (byte) 0xe3, 0x48, (byte) 0xae, (byte) 0xb5, 0x66,
                             0x0f, (byte) 0xc2, 0x14, 0x0a, (byte) 0xec, 0x35, (byte) 0x85, 0x0c, 0x4d, (byte) 0xa9,
                             (byte) 0x97 }));
        assertTrue(LegacyPasswordHash.plaintext().passwordsMatch("secret", "secret"));
        assertFalse(LegacyPasswordHash.plaintext().passwordsMatch("secret", "Secret"));
        expectThrows(IllegalArgumentException.class, () -> new LegacyPasswordHash("NOPE", HEX));
    }

    @Test
    public void testArgon2id() {
        MigratingPasswordService service = new MigratingPasswordService(new LegacyPasswordHash("SHA-1", HEX));
        String hash = service.encryptPassword("s3cret");
        assertTrue(hash.startsWith("$shiro2$argon2id$v=19$t=2,m=19456,p=1$"), hash);
        assertTrue(hash.length() <= 128, hash);
        assertNotEquals(service.encryptPassword("s3cret"), hash, "hashes must be salted");
        assertTrue(service.passwordsMatch("s3cret", hash));
        assertFalse(service.passwordsMatch("s3cre", hash));
        assertFalse(service.needsRehash(hash));

        //Legacy hashes are verified and must be upgraded
        assertTrue(service.passwordsMatch("admin", "d033e22ae348aeb5660fc2140aec35850c4da997"));
        assertFalse(service.passwordsMatch("other", "d033e22ae348aeb5660fc2140aec35850c4da997"));
        assertTrue(service.needsRehash("d033e22ae348aeb5660fc2140aec35850c4da997"));

        //Weaker Argon2id parameters are upgraded, stronger ones are kept
        MigratingPasswordService weak = new MigratingPasswordService((org.apache.shiro.authc.credential.PasswordService) null, 1, 4096, 1);
        String weakHash = weak.encryptPassword("s3cret");
        assertTrue(service.passwordsMatch("s3cret", weakHash));
        assertTrue(service.needsRehash(weakHash));
        String shiroDefault = new org.apache.shiro.authc.credential.DefaultPasswordService().encryptPassword("s3cret");
        assertTrue(service.passwordsMatch("s3cret", shiroDefault));
        assertFalse(service.needsRehash(shiroDefault), shiroDefault);

        //Several legacy schemes, tried in order
        MigratingPasswordService two = new MigratingPasswordService(
                new LegacyPasswordHash("SHA-512", HEX), new LegacyPasswordHash("SHA-1", HEX));
        assertTrue(two.passwordsMatch("admin", "d033e22ae348aeb5660fc2140aec35850c4da997"));
        assertTrue(two.passwordsMatch("admin", new LegacyPasswordHash("SHA-512", HEX).encryptPassword("admin")));

        //Without a legacy scheme, only crypt formats are accepted
        MigratingPasswordService noLegacy = new MigratingPasswordService();
        assertFalse(noLegacy.passwordsMatch("admin", "d033e22ae348aeb5660fc2140aec35850c4da997"));
        assertFalse(noLegacy.passwordsMatch("admin", null));
        assertFalse(noLegacy.passwordsMatch("admin", ""));
    }

    /** A realm storing users in memory, which returns the stored hash as credentials, like the wizard's. */
    public static class TestRealm extends AbstractPortofinoRealm {
        final Map<String, String> passwords = new HashMap<>();
        int updates;

        TestRealm(boolean migrate) {
            if (migrate) {
                setupPasswordHashing(new LegacyPasswordHash("SHA-1", HEX));
            } else {
                setupLegacyPasswordHashing(new LegacyPasswordHash("SHA-1", HEX));
            }
        }

        @Override
        protected AuthenticationInfo doGetAuthenticationInfo(AuthenticationToken token) {
            UsernamePasswordToken t = (UsernamePasswordToken) token;
            String stored = passwords.get(t.getUsername());
            if (stored == null) {
                throw new UnknownAccountException();
            }
            return new SimpleAuthenticationInfo(t.getUsername(), stored, getName());
        }

        @Override
        public void updatePasswordHash(Serializable principal, String passwordHash) {
            passwords.put((String) principal, passwordHash);
            updates++;
        }

        public void verifyUser(Serializable user) {}
        public ClassAccessor getSelfRegisteredUserClassAccessor() { return null; }
        public Map<Serializable, String> getUsers() { return null; }
        public Serializable getUserById(String encodedUserId) { return null; }
        public Serializable getUserByEmail(String email) { return null; }
        public String getUserPrettyName(Serializable user) { return null; }
        public Serializable getUserId(Serializable user) { return user; }
        public Set<String> getGroups() { return null; }
    }

    static Subject login(TestRealm realm, String user, String password) {
        DefaultSecurityManager securityManager = new DefaultSecurityManager(realm);
        ThreadContext.bind(securityManager);
        Subject subject = new Subject.Builder(securityManager).buildSubject();
        subject.login(new UsernamePasswordToken(user, password));
        return subject;
    }

    @Test
    public void testMigrationAtLogin() {
        TestRealm realm = new TestRealm(true);
        realm.passwords.put("ada", "d033e22ae348aeb5660fc2140aec35850c4da997");
        expectThrows(IncorrectCredentialsException.class, () -> login(realm, "ada", "wrong"));
        assertEquals(realm.updates, 0);

        assertTrue(login(realm, "ada", "admin").isAuthenticated());
        assertEquals(realm.updates, 1);
        String upgraded = realm.passwords.get("ada");
        assertTrue(upgraded.startsWith("$shiro2$argon2id$"), upgraded);

        //Next logins use the new hash and don't rehash it
        assertTrue(login(realm, "ada", "admin").isAuthenticated());
        assertEquals(realm.updates, 1);
        expectThrows(IncorrectCredentialsException.class, () -> login(realm, "ada", "wrong"));

        //New passwords are hashed with Argon2id
        assertTrue(realm.encryptPassword("new").startsWith("$shiro2$argon2id$"));
    }

    @Test
    public void testKnowingTheHashIsNotEnough() {
        TestRealm realm = new TestRealm(true);
        realm.passwords.put("ada", "d033e22ae348aeb5660fc2140aec35850c4da997");
        expectThrows(IncorrectCredentialsException.class,
                () -> login(realm, "ada", "d033e22ae348aeb5660fc2140aec35850c4da997"));
    }

    @Test
    public void testRehashFailureDoesntPreventLogin() {
        TestRealm realm = new TestRealm(true) {
            @Override
            public void updatePasswordHash(Serializable principal, String passwordHash) {
                throw new IllegalStateException("value too long for type character varying(40)");
            }
        };
        realm.passwords.put("ada", "d033e22ae348aeb5660fc2140aec35850c4da997");
        assertTrue(login(realm, "ada", "admin").isAuthenticated());
        assertEquals(realm.passwords.get("ada"), "d033e22ae348aeb5660fc2140aec35850c4da997");
    }

    @Test
    public void testLegacyOnly() {
        TestRealm realm = new TestRealm(false);
        realm.passwords.put("ada", "d033e22ae348aeb5660fc2140aec35850c4da997");
        assertTrue(login(realm, "ada", "admin").isAuthenticated());
        assertEquals(realm.updates, 0);
        assertEquals(realm.encryptPassword("admin"), "d033e22ae348aeb5660fc2140aec35850c4da997");
    }

    @Test
    public void testRealmVerifyingPasswordsItself() {
        //Like demo-tt: the realm verifies the password and returns the submitted one as a char array
        TestRealm realm = new TestRealm(true) {
            @Override
            protected AuthenticationInfo doGetAuthenticationInfo(AuthenticationToken token) {
                UsernamePasswordToken t = (UsernamePasswordToken) token;
                String stored = passwords.get(t.getUsername());
                if (!getPasswordService().passwordsMatch(t.getPassword(), stored)) {
                    throw new IncorrectCredentialsException();
                }
                String upgraded = getUpgradedPasswordHash(t.getPassword(), stored);
                if (upgraded != null) {
                    passwords.put(t.getUsername(), upgraded);
                }
                return new SimpleAuthenticationInfo(t.getUsername(), t.getPassword(), getName());
            }
        };
        realm.passwords.put("ada", "d033e22ae348aeb5660fc2140aec35850c4da997");
        assertTrue(login(realm, "ada", "admin").isAuthenticated());
        assertTrue(realm.passwords.get("ada").startsWith("$shiro2$argon2id$"));
        assertTrue(login(realm, "ada", "admin").isAuthenticated());
        expectThrows(IncorrectCredentialsException.class, () -> login(realm, "ada", "wrong"));
    }
}
