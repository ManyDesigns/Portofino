package com.manydesigns.portofino.shiro;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.realm.SimpleAccountRealm;
import org.apache.shiro.util.ThreadContext;
import org.apache.shiro.web.mgt.DefaultWebSecurityManager;
import org.apache.shiro.web.servlet.ShiroHttpServletRequest;
import org.apache.shiro.web.session.mgt.DefaultWebSessionManager;
import org.apache.shiro.web.subject.WebSubject;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import static org.testng.Assert.*;

/**
 * On login, Shiro replaces the session (session fixation protection); the request performing the login must then
 * return the new session, with the attributes of the old one.
 */
public class StaleRequestSessionListenerTest {

    DefaultWebSecurityManager securityManager;
    ShiroHttpServletRequest request;
    WebSubject subject;

    @BeforeMethod
    public void setUp() {
        SimpleAccountRealm realm = new SimpleAccountRealm();
        realm.addAccount("admin", "secret");
        securityManager = new DefaultWebSecurityManager(realm);
        //Native sessions, like in the shiro.ini of the archetype
        securityManager.setSessionManager(new DefaultWebSessionManager());

        ServletContext servletContext = proxy(ServletContext.class, new HashMap<>());
        HttpServletRequest httpRequest = proxy(HttpServletRequest.class, new HashMap<>());
        HttpServletResponse httpResponse = proxy(HttpServletResponse.class, new HashMap<>());
        request = new ShiroHttpServletRequest(httpRequest, servletContext, false);
        subject = new WebSubject.Builder(securityManager, request, httpResponse).buildWebSubject();
        ThreadContext.bind(securityManager);
        ThreadContext.bind(subject);
    }

    @AfterMethod
    public void tearDown() {
        ThreadContext.remove();
    }

    @Test
    public void testSessionAfterLogin() {
        StaleRequestSessionListener.install(securityManager);
        HttpSession oldSession = request.getSession();
        oldSession.setAttribute("messages", "hello");
        String oldId = oldSession.getId();

        subject.login(new UsernamePasswordToken("admin", "secret"));

        HttpSession newSession = request.getSession();
        assertNotEquals(newSession.getId(), oldId);
        assertEquals(newSession.getAttribute("messages"), "hello");
        newSession.setAttribute("messages", "logged in");
        assertEquals(subject.getSession().getAttribute("messages"), "logged in");
    }

    @Test
    public void testInstallOnce() {
        StaleRequestSessionListener.install(securityManager);
        StaleRequestSessionListener.install(securityManager);
        DefaultWebSessionManager sessionManager = (DefaultWebSessionManager) securityManager.getSessionManager();
        assertEquals(sessionManager.getSessionListeners().size(), 1);
    }

    @Test
    public void testStaleSessionWithoutListener() {
        //Documents the Shiro behavior worked around by the listener
        request.getSession().setAttribute("messages", "hello");
        subject.login(new UsernamePasswordToken("admin", "secret"));
        assertThrows(IllegalStateException.class, () -> request.getSession().getAttribute("messages"));
    }

    @SuppressWarnings("unchecked")
    static <T> T proxy(Class<T> type, Map<String, Object> attributes) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class[] { type }, (p, method, args) -> {
            switch (method.getName()) {
                case "getAttribute": return attributes.get((String) args[0]);
                case "setAttribute": attributes.put((String) args[0], args[1]); return null;
                case "removeAttribute": attributes.remove((String) args[0]); return null;
                case "getContextPath": return "";
                case "getRequestURI": return "/";
                case "hashCode": return System.identityHashCode(p);
                case "equals": return p == args[0];
                case "toString": return type.getSimpleName();
            }
            Class<?> returnType = method.getReturnType();
            if (returnType == boolean.class) {
                return false;
            } else if (returnType == int.class) {
                return 0;
            } else if (returnType == long.class) {
                return 0L;
            }
            return null;
        });
    }
}
