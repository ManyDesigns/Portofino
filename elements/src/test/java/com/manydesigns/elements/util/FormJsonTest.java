package com.manydesigns.elements.util;

import com.manydesigns.elements.ElementsThreadLocals;
import com.manydesigns.elements.Mode;
import com.manydesigns.elements.forms.Form;
import com.manydesigns.elements.forms.FormBuilder;
import org.json.JSONException;
import org.json.JSONObject;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.Date;
import java.util.Locale;

import static org.testng.Assert.*;

/**
 * Reading forms from the JSON of REST requests (FormUtil.readFromJson), as the CRUD does, and parsing of hostile
 * numeric literals (CVE-2026-59171).
 */
public class FormJsonTest {

    public static class Bean {
        public String name;
        public Integer count;
        public Long big;
        public BigDecimal amount;
        public Boolean active;
        public Date when;
    }

    @BeforeMethod
    public void setUp() {
        ElementsThreadLocals.setupDefaultElementsContext();
        ElementsThreadLocals.setHttpServletRequest((HttpServletRequest) Proxy.newProxyInstance(
                HttpServletRequest.class.getClassLoader(), new Class[] { HttpServletRequest.class },
                (p, method, args) -> "getLocale".equals(method.getName()) ? Locale.ITALY : null));
    }

    @AfterMethod
    public void tearDown() {
        ElementsThreadLocals.removeElementsContext();
    }

    static Form newForm() {
        return new FormBuilder(Bean.class).configMode(Mode.EDIT).build();
    }

    static Bean read(String json) {
        Form form = newForm();
        FormUtil.readFromJson(form, new JSONObject(json));
        assertTrue(form.validate());
        Bean bean = new Bean();
        form.writeToObject(bean);
        return bean;
    }

    @Test
    public void testReadPlainValues() {
        Bean bean = read("{\"name\": \"Ada\", \"count\": 42, \"big\": 9007199254740993, \"amount\": 1234.56, " +
                "\"active\": true, \"when\": 1700000000000}");
        assertEquals(bean.name, "Ada");
        assertEquals(bean.count, Integer.valueOf(42));
        assertEquals(bean.big, Long.valueOf(9007199254740993L));
        assertEquals(bean.amount.compareTo(new BigDecimal("1234.56")), 0, String.valueOf(bean.amount));
        assertEquals(bean.active, Boolean.TRUE);
        assertEquals(bean.when, new Date(1700000000000L));
    }

    @Test
    public void testReadNulls() {
        Bean bean = read("{\"name\": null, \"count\": null, \"amount\": null, \"when\": null}");
        assertNull(bean.name);
        assertNull(bean.count);
        assertNull(bean.amount);
        assertNull(bean.when);
    }

    @Test
    public void testReadValuesWrittenByWriteToJson() {
        Bean original = new Bean();
        original.name = "Ada \"Lovelace\"";
        original.count = -7;
        original.big = Long.MAX_VALUE;
        original.amount = new BigDecimal("0.10");
        original.active = false;
        original.when = new Date(1700000000000L);
        Form form = newForm();
        form.readFromObject(original);
        String json = FormUtil.writeToJson(form);

        Bean bean = read(json);
        assertEquals(bean.name, original.name);
        assertEquals(bean.count, original.count);
        assertEquals(bean.big, original.big);
        assertEquals(bean.amount.compareTo(original.amount), 0, String.valueOf(bean.amount));
        assertEquals(bean.active, original.active);
        assertEquals(bean.when, original.when);
    }

    @Test(timeOut = 2000)
    public void testHugeNumberIsNotSlowToParse() {
        StringBuilder json = new StringBuilder("{\"amount\": 1");
        for (int i = 0; i < 500000; i++) {
            json.append('7');
        }
        json.append('}');
        try {
            new JSONObject(json.toString());
        } catch (JSONException e) {
            //Rejecting the number is fine too
        }
    }
}
