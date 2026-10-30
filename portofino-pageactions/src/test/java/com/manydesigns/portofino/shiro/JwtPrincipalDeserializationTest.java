package com.manydesigns.portofino.shiro;

import org.testng.annotations.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InvalidClassException;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.math.BigDecimal;
import java.net.URL;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import static com.manydesigns.portofino.shiro.AbstractPortofinoRealm.DEFAULT_JWT_PRINCIPAL_SERIALIZATION_FILTER;
import static org.testng.Assert.*;

/**
 * The principal of a JSON Web Token is a serialized object: only "data" classes can be deserialized.
 */
public class JwtPrincipalDeserializationTest {

    static byte[] serialize(Object o) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(o);
        }
        return bytes.toByteArray();
    }

    public static class Unknown implements Serializable {}

    @Test
    public void testUserPrincipal() throws Exception {
        Map<String, Object> user = new HashMap<>();
        user.put("id", 1L);
        user.put("email", "ada@example.com");
        user.put("created", new Timestamp(0));
        user.put("credit", new BigDecimal("1.5"));
        user.put("groups", new ArrayList<>(java.util.Arrays.asList("admin", "users")));
        assertEquals(AbstractPortofinoRealm.deserialize(serialize(user), DEFAULT_JWT_PRINCIPAL_SERIALIZATION_FILTER),
                user);
        assertEquals(AbstractPortofinoRealm.deserialize(serialize("admin"), DEFAULT_JWT_PRINCIPAL_SERIALIZATION_FILTER),
                "admin");
    }

    @Test
    public void testOtherClassesRejected() throws Exception {
        Map<String, Object> user = new HashMap<>();
        user.put("x", new URL("http://localhost/"));
        expectThrows(InvalidClassException.class,
                () -> AbstractPortofinoRealm.deserialize(serialize(user), DEFAULT_JWT_PRINCIPAL_SERIALIZATION_FILTER));
        expectThrows(InvalidClassException.class,
                () -> AbstractPortofinoRealm.deserialize(serialize(new Unknown()), "java.util.*;!*"));
    }
}
