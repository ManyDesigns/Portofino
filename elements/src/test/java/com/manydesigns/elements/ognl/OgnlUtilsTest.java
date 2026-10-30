/*
 * Copyright (C) 2005-2025 ManyDesigns srl.  All rights reserved.
 * http://www.manydesigns.com/
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 3 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */

package com.manydesigns.elements.ognl;

import com.manydesigns.elements.ElementsThreadLocals;
import com.manydesigns.elements.reflection.OGNLPropertyAccessor;
import com.manydesigns.elements.text.OgnlTextFormat;
import ognl.Ognl;
import ognl.OgnlContext;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.Map;

import static org.testng.Assert.*;

/**
 * Regression tests for the OGNL integration (expression evaluation, member access, type conversion),
 * covering the usage patterns of guards, text/HQL formats and property accessors.
 */
public class OgnlUtilsTest {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public enum State { OPEN, CLOSED }

    public static class Bean {
        public Integer id = 7;
        private String title = "hello";
        private String secret = "s3";

        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public boolean isEditEnabled() { return true; }
        public boolean isManager() { return false; }
        public Object getObject() { return this; }
        protected boolean canEditTicket() { return true; }
    }

    OgnlContext ognlContext;
    Bean bean;

    @BeforeMethod
    public void setup() {
        ElementsThreadLocals.setupDefaultElementsContext();
        ognlContext = ElementsThreadLocals.getOgnlContext();
        bean = new Bean();
        Map<String, Object> project = new HashMap<>();
        project.put("id", "PRJ");
        ognlContext.put("project", project);
        Map<String, Object> user = new HashMap<>();
        user.put("first_name", "Ada");
        Map<String, Object> member = new HashMap<>();
        member.put("fk_member_user", user);
        ognlContext.put("member", member);
    }

    @AfterMethod
    public void teardown() {
        ElementsThreadLocals.removeElementsContext();
    }

    @Test
    public void testGuards() {
        assertEquals(OgnlUtils.getValueQuietly("isEditEnabled() && (getObject() != null)", ognlContext, bean), true);
        assertEquals(OgnlUtils.getValueQuietly("object != null && isManager()", ognlContext, bean), false);
    }

    @Test
    public void testNonPublicMemberAccess() {
        assertEquals(OgnlUtils.getValueQuietly("canEditTicket()", ognlContext, bean), true);
        assertEquals(OgnlUtils.getValueQuietly("secret", ognlContext, bean), "s3");
    }

    @Test
    public void testContextVariables() {
        assertEquals(OgnlUtils.getValueQuietly("#project.id", ognlContext, bean), "PRJ");
        assertEquals(OgnlUtils.getValueQuietly("#member.fk_member_user.first_name", ognlContext, bean), "Ada");
    }

    @Test
    public void testPlainMapAndNullContext() {
        Map<String, Object> context = new HashMap<>();
        context.put("x", 1);
        assertEquals(OgnlUtils.getValueQuietly("#x + id", context, bean), 8);
        assertEquals(OgnlUtils.getValueQuietly("title", null, bean), "hello");
    }

    @Test
    public void testTextFormat() {
        assertEquals(OgnlTextFormat.create("%{id} - %{title}").format(bean), "7 - hello");
        assertEquals(OgnlTextFormat.create("from tickets where project = %{#project.id}").format(bean),
                "from tickets where project = PRJ");
    }

    @Test
    public void testTypeConversion() {
        assertEquals(OgnlUtils.convertValue("true", Boolean.class), Boolean.TRUE);
        assertEquals(OgnlUtils.convertValue("12", Integer.class), Integer.valueOf(12));
        assertEquals(OgnlUtils.convertValue("1.5", BigDecimal.class), new BigDecimal("1.5"));
        assertEquals(OgnlUtils.convertValue("2024-01-02", java.sql.Date.class), java.sql.Date.valueOf("2024-01-02"));
        assertEquals(OgnlUtils.convertValue("2024-01-02 10:00:00", Timestamp.class),
                Timestamp.valueOf("2024-01-02 10:00:00"));
        assertEquals(OgnlUtils.convertValue("OPEN", State.class), State.OPEN);
        assertEquals(OgnlUtils.convertValueToString(42), "42");
    }

    @Test
    public void testSetValueAndAccessor() throws Exception {
        Ognl.setValue("title", ognlContext, bean, "changed");
        assertEquals(bean.getTitle(), "changed");
        OGNLPropertyAccessor accessor = new OGNLPropertyAccessor("t", String.class, "title");
        assertEquals(accessor.get(bean), "changed");
        OgnlUtils.clearCache();
        assertEquals(OgnlUtils.getValueQuietly("title", ognlContext, bean), "changed");
    }

    //Expressions built from untrusted input must not be able to run code or access the system

    @Test
    public void testDeniedMembers() {
        String[] denied = {
                "@java.lang.System@getenv('PATH')",
                "@java.lang.System@getProperty('user.home')",
                "@java.lang.System@exit(1)",
                "@java.lang.Runtime@getRuntime()",
                "new java.lang.ProcessBuilder({'true'}).start()",
                "@java.lang.Class@forName('java.lang.Runtime')",
                "getClass().forName('java.lang.Runtime')",
                "getClass().getClassLoader()",
                "@java.lang.Thread@currentThread()",
                "new java.io.File('/').exists()",
                "@java.nio.file.Files@exists(@java.nio.file.Paths@get('/', new java.lang.String[0]))",
                "new java.net.URL('http://localhost/').openStream()",
                "new javax.script.ScriptEngineManager()",
                "@javax.naming.InitialContext@doLookup('ldap://localhost/x')",
                "@java.lang.invoke.MethodHandles@lookup()",
        };
        for (String expression : denied) {
            assertNull(OgnlUtils.getValueQuietly(expression, ognlContext, bean), expression);
            assertNull(OgnlUtils.getValueQuietly(expression, null, bean), expression);
            assertNull(OgnlUtils.getValueQuietly(expression, new HashMap<>(), bean), expression);
            if (!expression.contains("}")) {
                assertEquals(OgnlTextFormat.create("[%{" + expression + "}]").format(bean), "[null]", expression);
            }
        }
    }

    @Test
    public void testAllowedExpressions() {
        assertEquals(OgnlUtils.getValueQuietly("@java.lang.System@currentTimeMillis() > 0", ognlContext, bean), true);
        assertEquals(OgnlUtils.getValueQuietly("@java.lang.Math@max(1, 2)", ognlContext, bean), 2);
        assertEquals(OgnlUtils.getValueQuietly("@java.net.URLEncoder@encode('a b', 'UTF-8')", ognlContext, bean),
                "a+b");
        assertEquals(OgnlUtils.getValueQuietly("new java.util.Date().getTime() > 0", ognlContext, bean), true);
        assertEquals(OgnlUtils.getValueQuietly("@java.util.Calendar@getInstance().get(1) > 2000", ognlContext, bean),
                true);
        assertEquals(OgnlUtils.getValueQuietly("title.toUpperCase()", ognlContext, bean), "HELLO");
        assertEquals(OgnlUtils.getValueQuietly("getClass().getSimpleName()", ognlContext, bean), "Bean");
        assertEquals(OgnlUtils.getValueQuietly("@com.manydesigns.elements.ognl.OgnlUtilsTest$State@OPEN",
                ognlContext, bean), State.OPEN);
    }

    @Test
    public void testEscapeUrl() {
        //A request path containing an OGNL expression is kept as literal text
        String path = "/projects/%{@java.lang.Math@max(1,2)}/tickets";
        String format = OgnlTextFormat.escapeUrl(path) + "/%{id}";
        assertEquals(OgnlTextFormat.create(format).format(bean),
                "/projects/%%7B@java.lang.Math@max(1,2)%7D/tickets/7");
        assertEquals(OgnlTextFormat.escapeUrl("/a/b?c=d"), "/a/b?c=d");
        assertNull(OgnlTextFormat.escapeUrl(null));
    }
}
