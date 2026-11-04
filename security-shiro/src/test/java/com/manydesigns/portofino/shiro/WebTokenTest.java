package com.manydesigns.portofino.shiro;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Encoders;
import org.apache.commons.configuration2.BaseConfiguration;
import org.apache.shiro.authc.AuthenticationException;
import org.apache.shiro.authc.AuthenticationInfo;
import org.apache.shiro.authc.AuthenticationToken;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.testng.Assert.*;

public class WebTokenTest {

    static boolean deserialized;

    BaseConfiguration configuration;

    @BeforeMethod
    public void setup() {
        deserialized = false;
        configuration = new BaseConfiguration();
        configuration.setProperty(AbstractPortofinoRealm.JWT_SECRET_PROPERTY,
                Encoders.BASE64.encode(new byte[64]));
    }

    static class TestRealm extends AbstractPortofinoRealm {
        final Map<String, Serializable> users = new HashMap<>();
        boolean supportsGetUserById = true;

        @Override
        protected AuthenticationInfo doGetAuthenticationInfo(AuthenticationToken token) {
            return loadAuthenticationInfo((JSONWebToken) token);
        }

        @Override
        public Serializable getUserById(String encodedUserId) {
            if (!supportsGetUserById) {
                return super.getUserById(encodedUserId);
            }
            return users.get(encodedUserId);
        }

        @Override
        public Serializable getUserId(Serializable user) {
            return user instanceof Map ? (Serializable) ((Map<?, ?>) user).get("id") : user;
        }

        @Override
        public Map<Serializable, String> getUsers() {
            return Collections.emptyMap();
        }

        @Override
        public String getUsername(Serializable user) {
            return user.toString();
        }

        @Override
        public String getEmail(Serializable user) {
            return null;
        }

        @Override
        public String encryptPassword(String password) {
            return password;
        }
    }

    static class Exploit implements Serializable {
        private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
            in.defaultReadObject();
            deserialized = true;
        }
    }

    TestRealm newRealm() {
        TestRealm realm = new TestRealm();
        realm.portofinoConfiguration = configuration;
        return realm;
    }

    Object authenticate(AbstractPortofinoRealm realm, String token) {
        return realm.loadAuthenticationInfo(new JSONWebToken(token)).getPrincipals().getPrimaryPrincipal();
    }

    static HashMap<String, Object> user(long id, String name) {
        HashMap<String, Object> user = new HashMap<>();
        user.put("id", id);
        user.put("name", name);
        return user;
    }

    @Test
    public void tokenDoesNotContainSerializedObjects() {
        TestRealm realm = newRealm();
        String token = realm.generateWebToken("admin");
        Claims claims = Jwts.parser().setSigningKey(realm.getJWTKey()).parseClaimsJws(token).getBody();
        assertFalse(claims.containsKey("serialized-principal"));
        assertEquals(claims.get(AbstractPortofinoRealm.JWT_PRINCIPAL_ID_CLAIM), "admin");
    }

    @Test
    public void principalIsReloadedById() {
        TestRealm realm = newRealm();
        realm.users.put("1", user(1L, "alice"));
        String token = realm.generateWebToken(user(1L, "alice"));
        Object principal = authenticate(realm, token);
        assertEquals(principal, user(1L, "alice"));
        //Same types as after login, not the ones resulting from JSON (Integer)
        assertEquals(((Map<?, ?>) principal).get("id"), 1L);
    }

    @Test(expectedExceptions = AuthenticationException.class)
    public void deletedUserIsRejected() {
        TestRealm realm = newRealm();
        realm.users.put("1", user(1L, "alice"));
        String token = realm.generateWebToken(user(1L, "alice"));
        realm.users.clear();
        authenticate(realm, token);
    }

    @Test
    public void principalFromJsonWhenGetUserByIdIsNotSupported() {
        TestRealm realm = newRealm();
        realm.supportsGetUserById = false;
        String token = realm.generateWebToken(user(1L, "alice"));
        Map<?, ?> principal = (Map<?, ?>) authenticate(realm, token);
        assertEquals(principal.get("name"), "alice");
    }

    @Test
    public void legacyTokenIsReloadedFromJsonPrincipal() {
        TestRealm realm = newRealm();
        realm.users.put("1", user(1L, "alice"));
        Map<String, Object> claims = new HashMap<>();
        claims.put("principal", user(1L, "alice"));
        claims.put("serialized-principal", serialize(new Exploit()));
        String token = Jwts.builder().setClaims(claims).signWith(realm.getJWTKey(), SignatureAlgorithm.HS512).compact();
        assertEquals(authenticate(realm, token), user(1L, "alice"));
        assertFalse(deserialized);
    }

    @Test
    public void serializedPrincipalIsNeverDeserialized() {
        TestRealm realm = newRealm();
        Map<String, Object> claims = new HashMap<>();
        claims.put("serialized-principal", serialize(new Exploit()));
        String token = Jwts.builder().setClaims(claims).signWith(realm.getJWTKey(), SignatureAlgorithm.HS512).compact();
        try {
            authenticate(realm, token);
            fail("A token without principal must be rejected");
        } catch (AuthenticationException e) {
            //Expected
        }
        assertFalse(deserialized);
    }

    @Test
    public void modelBasedRealmDoesNotPutPasswordInToken() {
        ModelBasedRealm realm = new ModelBasedRealm() {
            @Override
            protected AuthenticationInfo doGetAuthenticationInfo(AuthenticationToken token) {
                throw new UnsupportedOperationException();
            }
        };
        realm.portofinoConfiguration = configuration;
        realm.userIdProperty = "id";
        realm.userPasswordProperty = "password";
        realm.userTokenProperty = "token";
        HashMap<String, Object> user = user(1L, "alice");
        user.put("password", "hash");
        user.put("token", "secret-token");
        String token = realm.generateWebToken(user);
        Claims claims = Jwts.parser().setSigningKey(realm.getJWTKey()).parseClaimsJws(token).getBody();
        Map<?, ?> principal = claims.get(AbstractPortofinoRealm.JWT_PRINCIPAL_CLAIM, Map.class);
        assertEquals(principal.get("name"), "alice");
        assertFalse(principal.containsKey("password"));
        assertFalse(principal.containsKey("token"));
        assertEquals(claims.get(AbstractPortofinoRealm.JWT_PRINCIPAL_ID_CLAIM), "1");
        //The principal itself is not modified
        assertEquals(user.get("password"), "hash");
    }

    static byte[] serialize(Object object) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ObjectOutputStream out = new ObjectOutputStream(bytes);
            out.writeObject(object);
            out.close();
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
