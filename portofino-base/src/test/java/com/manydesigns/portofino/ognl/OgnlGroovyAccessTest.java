package com.manydesigns.portofino.ognl;

import com.manydesigns.elements.ElementsThreadLocals;
import com.manydesigns.elements.ognl.OgnlUtils;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.File;

import static org.testng.Assert.*;

/**
 * Groovy is on the classpath of Portofino applications: OGNL expressions must not be able to use it to run code
 * (OGNL's own restrictions only cover Runtime, ProcessBuilder, ClassLoader and reflection).
 */
public class OgnlGroovyAccessTest {

    File marker;

    @BeforeMethod
    public void setUp() {
        ElementsThreadLocals.setupDefaultElementsContext();
        marker = new File(System.getProperty("java.io.tmpdir"), "portofino-ognl-groovy-test-" + System.nanoTime());
        assertFalse(marker.exists());
    }

    @AfterMethod
    public void tearDown() {
        marker.delete();
        ElementsThreadLocals.removeElementsContext();
    }

    @Test
    public void testGroovyCodeExecutionIsDenied() {
        String path = marker.getAbsolutePath();
        String[] expressions = {
                "new groovy.lang.GroovyShell().evaluate('new File(\"" + path + "\").text = \"x\"')",
                "@groovy.util.Eval@me('new File(\"" + path + "\").text = \"x\"')",
                "@org.codehaus.groovy.runtime.ProcessGroovyMethods@execute('touch " + path + "').waitFor()",
                "@org.codehaus.groovy.runtime.ResourceGroovyMethods@setText(new java.io.File('" + path + "'), 'x')",
        };
        for (String expression : expressions) {
            assertNull(OgnlUtils.getValueQuietly(expression, ElementsThreadLocals.getOgnlContext(), new Object()),
                    expression);
            assertFalse(marker.exists(), expression);
        }
    }
}
