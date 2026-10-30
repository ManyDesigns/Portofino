package com.manydesigns.elements.util;

import net.sourceforge.stripes.action.ActionBeanContext;
import org.testng.annotations.Test;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;

import static org.testng.Assert.*;

/**
 * Return URLs must stay on the application's host (open redirect), and values written in pages must be escaped.
 */
public class SecurityUtilTest {

    static ActionBeanContext context(String serverName) {
        HttpServletRequest request = (HttpServletRequest) Proxy.newProxyInstance(
                HttpServletRequest.class.getClassLoader(), new Class[] { HttpServletRequest.class },
                (p, method, args) -> "getServerName".equals(method.getName()) ? serverName : null);
        ActionBeanContext context = new ActionBeanContext();
        context.setRequest(request);
        return context;
    }

    @Test
    public void testReturnUrls() {
        ActionBeanContext context = context("app.example.com");
        assertTrue(SecurityUtil.isValidUrl(context, "/projects/PRJ1?edit"));
        assertTrue(SecurityUtil.isValidUrl(context, "projects/PRJ1"));
        assertFalse(SecurityUtil.isValidUrl(context, "http://evil.example.org/"));
        assertFalse(SecurityUtil.isValidUrl(context, "https://evil.example.org/login"));
        assertFalse(SecurityUtil.isValidUrl(context, "//evil.example.org/"));
        assertFalse(SecurityUtil.isValidUrl(context, "//evil.example.org"));
        assertFalse(SecurityUtil.isValidUrl(context, "/\\evil.example.org"));
        assertFalse(SecurityUtil.isValidUrl(context, "\\\\evil.example.org"));
        assertFalse(SecurityUtil.isValidUrl(context, "javascript:alert(1)"));
        assertFalse(SecurityUtil.isValidUrl(context, null));
    }

    @Test
    public void testEscape() {
        assertEquals(Util.escapeHtml("<a href=\"x\">'&'</a>"), "&lt;a href=&quot;x&quot;&gt;'&amp;'&lt;/a&gt;");
        assertEquals(Util.escapeJavaScript("/p');alert(1)//</script>"), "\\/p\\');alert(1)\\/\\/<\\/script>");
        //In an HTML attribute, JavaScript strings are escaped twice
        assertEquals(Util.escapeHtml(Util.escapeJavaScript("a\"b")), "a\\&quot;b");
    }
}
