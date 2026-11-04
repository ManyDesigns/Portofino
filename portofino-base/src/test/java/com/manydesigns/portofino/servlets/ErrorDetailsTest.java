package com.manydesigns.portofino.servlets;

import com.manydesigns.elements.ElementsThreadLocals;
import org.apache.commons.configuration2.BaseConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.sql.SQLException;
import java.util.Map;

import static org.testng.Assert.*;

public class ErrorDetailsTest {

    private static final Logger logger = LoggerFactory.getLogger(ErrorDetailsTest.class);

    private final Exception exception = new RuntimeException("Could not execute statement",
            new SQLException("duplicate key value violates unique constraint \"users_email_key\""));

    @BeforeMethod
    public void setUp() {
        ElementsThreadLocals.setupDefaultElementsContext();
    }

    @AfterMethod
    public void tearDown() {
        ErrorDetails.configure(new BaseConfiguration());
        ElementsThreadLocals.removeElementsContext();
    }

    @Test
    public void detailsHiddenByDefault() {
        ErrorDetails.configure(new BaseConfiguration());
        assertFalse(ErrorDetails.isVisible());
        String message = ErrorDetails.report(logger, "Could not save", exception);
        assertFalse(message.contains("users_email_key"), message);
        assertTrue(message.matches(".*[0-9A-F]{8}.*"), message);

        Map<String, Object> body = ErrorDetails.reportAsMap(logger, "Could not save", exception);
        assertEquals(body.keySet(), java.util.Set.of("message", "errorId"));
        assertTrue(body.get("message").toString().contains(body.get("errorId").toString()));
        assertFalse(body.toString().contains("users_email_key"));

        String errorId = ErrorDetails.newErrorId();
        assertEquals(ErrorDetails.describe(errorId, exception), errorId);
        assertNotEquals(ErrorDetails.newErrorId(), errorId);
    }

    @Test
    public void detailsVisible() {
        BaseConfiguration configuration = new BaseConfiguration();
        configuration.setProperty(ErrorDetails.ERROR_DETAILS_VISIBLE, true);
        ErrorDetails.configure(configuration);
        assertTrue(ErrorDetails.report(logger, "Could not save", exception).contains("users_email_key"));
        assertTrue(ErrorDetails.describe("ID", exception).contains("users_email_key"));
    }

    @Test
    public void withoutElementsContext() {
        ElementsThreadLocals.removeElementsContext();
        String message = ErrorDetails.report(logger, "Could not save", exception);
        assertFalse(message.contains("users_email_key"), message);
    }
}
