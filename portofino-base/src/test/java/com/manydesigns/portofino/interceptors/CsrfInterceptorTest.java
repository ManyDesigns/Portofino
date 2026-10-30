package com.manydesigns.portofino.interceptors;

import org.testng.annotations.Test;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import static org.testng.Assert.*;

public class CsrfInterceptorTest {

    static HttpServletRequest request(String... headers) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < headers.length; i += 2) {
            map.put(headers[i], headers[i + 1]);
        }
        return (HttpServletRequest) Proxy.newProxyInstance(
                HttpServletRequest.class.getClassLoader(), new Class[] { HttpServletRequest.class },
                (p, method, args) -> {
                    switch (method.getName()) {
                        case "getHeader": return map.get((String) args[0]);
                        case "getServerName": return "app.example.com";
                        default: return null;
                    }
                });
    }

    @Test
    public void testFetchMetadata() {
        assertTrue(CsrfInterceptor.isCrossSite(request("Sec-Fetch-Site", "cross-site")));
        assertFalse(CsrfInterceptor.isCrossSite(request("Sec-Fetch-Site", "same-origin")));
        assertFalse(CsrfInterceptor.isCrossSite(request("Sec-Fetch-Site", "same-site")));
        assertFalse(CsrfInterceptor.isCrossSite(request("Sec-Fetch-Site", "none")));
        //Fetch Metadata takes precedence over Origin (e.g. a reverse proxy changing the host)
        assertFalse(CsrfInterceptor.isCrossSite(
                request("Sec-Fetch-Site", "same-origin", "Origin", "https://internal:8443")));
    }

    @Test
    public void testOriginFallback() {
        assertFalse(CsrfInterceptor.isCrossSite(request()));
        assertFalse(CsrfInterceptor.isCrossSite(request("Origin", "https://app.example.com")));
        assertFalse(CsrfInterceptor.isCrossSite(request("Origin", "http://APP.example.com:8080")));
        assertTrue(CsrfInterceptor.isCrossSite(request("Origin", "https://evil.example.org")));
        assertTrue(CsrfInterceptor.isCrossSite(request("Origin", "null")));
        assertTrue(CsrfInterceptor.isCrossSite(request("Origin", "not a uri")));
    }
}
