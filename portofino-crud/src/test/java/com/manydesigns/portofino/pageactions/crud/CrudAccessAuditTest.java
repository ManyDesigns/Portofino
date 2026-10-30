package com.manydesigns.portofino.pageactions.crud;

import com.manydesigns.elements.ElementsThreadLocals;
import com.manydesigns.elements.annotations.Key;
import com.manydesigns.elements.reflection.ClassAccessor;
import com.manydesigns.elements.reflection.JavaClassAccessor;
import com.manydesigns.portofino.audit.AuditEvent;
import com.manydesigns.portofino.dispatcher.PageInstance;
import com.manydesigns.portofino.util.PkHelper;
import net.sourceforge.stripes.action.Resolution;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.testng.Assert.*;

/**
 * CRUD pages describe the data read by a request for the access events of the audit log.
 */
public class CrudAccessAuditTest {

    public static class Patient implements Serializable {
        public Long id;
        public String name;

        public Patient() {}

        public Patient(Long id, String name) {
            this.id = id;
            this.name = name;
        }

        @Key
        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
    }

    public static class TestCrudAction extends AbstractCrudAction<Patient> {
        public void loadObjects() {}
        protected Patient loadObjectByPrimaryKey(Serializable pkObject) { return null; }
        protected void doSave(Patient object) {}
        protected void doUpdate(Patient object) {}
        protected void doDelete(Patient object) {}
        public long getTotalSearchRecords() { return 0; }
        protected ClassAccessor prepare(PageInstance pageInstance) { return null; }
        protected Resolution getConfigurationView() { return null; }
    }

    TestCrudAction action;

    @BeforeMethod
    public void setUp() {
        ElementsThreadLocals.setupDefaultElementsContext();
        action = new TestCrudAction();
        action.pkHelper = new PkHelper(JavaClassAccessor.getClassAccessor(Patient.class));
    }

    @AfterMethod
    public void tearDown() {
        ElementsThreadLocals.removeElementsContext();
    }

    @Test
    public void testRead() throws Exception {
        action.object = new Patient(42L, "Ada");
        action.pk = new String[] { "42" };
        AuditEvent event = new AuditEvent(AuditEvent.ACCESS, "execute");
        action.describeAccess(event, TestCrudAction.class.getMethod("execute"));
        assertEquals(event.getAction(), "read");
        assertEquals(event.getKey(), "42");
        assertFalse(event.getDetails().containsKey("keys"));
    }

    @SuppressWarnings("unchecked")
    @Test
    public void testSearch() throws Exception {
        List<Patient> found = new ArrayList<>();
        for (long i = 1; i <= AbstractCrudAction.MAX_AUDITED_SEARCH_KEYS + 5; i++) {
            found.add(new Patient(i, "P" + i));
        }
        action.objects = found;
        action.searchString = "search_name=P";
        action.firstResult = 0;
        AuditEvent event = new AuditEvent(AuditEvent.ACCESS, "jsonSearchData");
        action.describeAccess(event, TestCrudAction.class.getMethod("jsonSearchData"));
        assertEquals(event.getAction(), "search");
        assertNull(event.getKey());
        assertEquals(event.getDetails().get("searchString"), "search_name=P");
        assertEquals(event.getDetails().get("resultCount"), found.size());
        List<String> keys = (List<String>) event.getDetails().get("keys");
        assertEquals(keys.size(), AbstractCrudAction.MAX_AUDITED_SEARCH_KEYS);
        assertEquals(keys.subList(0, 3), Arrays.asList("1", "2", "3"));
        //The values of the objects are not recorded
        assertFalse(event.getDetails().toString().contains("P1"));
    }

    @Test
    public void testOtherEventsKeepTheirName() throws Exception {
        action.object = new Patient(7L, "Bob");
        action.pk = new String[] { "7" };
        AuditEvent event = new AuditEvent(AuditEvent.ACCESS, "downloadBlob");
        action.describeAccess(event, TestCrudAction.class.getMethod("execute"));
        assertEquals(event.getAction(), "downloadBlob");
        assertEquals(event.getKey(), "7");
    }
}
