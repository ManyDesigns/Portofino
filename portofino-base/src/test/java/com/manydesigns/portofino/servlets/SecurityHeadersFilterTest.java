package com.manydesigns.portofino.servlets;

import org.testng.annotations.Test;

import jakarta.servlet.FilterConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import static org.testng.Assert.*;

public class SecurityHeadersFilterTest {

    @SuppressWarnings("unchecked")
    static <T> T proxy(Class<T> type, Map<String, String> values, Map<String, String> headers) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class[] { type }, (p, method, args) -> {
            switch (method.getName()) {
                case "getInitParameter": return values.get((String) args[0]);
                case "isSecure": return "true".equals(values.get("secure"));
                case "setHeader": headers.put((String) args[0], (String) args[1]); return null;
                case "containsHeader": return headers.containsKey((String) args[0]);
                default: return null;
            }
        });
    }

    static Map<String, String> filter(Map<String, String> initParams, boolean secure) throws Exception {
        Map<String, String> headers = new HashMap<>();
        SecurityHeadersFilter filter = new SecurityHeadersFilter();
        filter.init(proxy(FilterConfig.class, initParams, null));
        Map<String, String> requestValues = new HashMap<>();
        requestValues.put("secure", String.valueOf(secure));
        filter.doFilter(proxy(HttpServletRequest.class, requestValues, null),
                proxy(HttpServletResponse.class, new HashMap<>(), headers), (req, res) -> {});
        return headers;
    }

    @Test
    public void testDefaults() throws Exception {
        Map<String, String> headers = filter(new HashMap<>(), false);
        assertEquals(headers.get("X-Content-Type-Options"), "nosniff");
        assertEquals(headers.get("X-Frame-Options"), "SAMEORIGIN");
        assertEquals(headers.get("Referrer-Policy"), "strict-origin-when-cross-origin");
        assertTrue(headers.get("Content-Security-Policy").contains("frame-ancestors 'self'"));
        assertFalse(headers.containsKey("Strict-Transport-Security"));
        assertEquals(filter(new HashMap<>(), true).get("Strict-Transport-Security"), "max-age=31536000");
    }

    @Test
    public void testOverrides() throws Exception {
        Map<String, String> initParams = new HashMap<>();
        initParams.put("X-Frame-Options", "");
        initParams.put("Referrer-Policy", "no-referrer");
        Map<String, String> headers = filter(initParams, false);
        assertFalse(headers.containsKey("X-Frame-Options"));
        assertEquals(headers.get("Referrer-Policy"), "no-referrer");
    }
}
