package com.manydesigns.portofino.i18n;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;

import static org.testng.Assert.*;

/**
 * Resource bundles are loaded with Commons Configuration from the classpath (jar URLs) and from the
 * application directory (file paths), and reloaded when the application's files change.
 */
public class ResourceBundleManagerTest {

    File dir;
    File appMessages;
    ResourceBundleManager manager;

    @BeforeMethod
    public void setup() throws IOException {
        dir = Files.createTempDirectory("portofino-i18n-test").toFile();
        File jar = new File(dir, "module.jar");
        try (JarOutputStream out = new JarOutputStream(new FileOutputStream(jar))) {
            addEntry(out, "portofino-messages.properties",
                    "greeting = Hello, {0}!\nfrom.module = module\noverridden = module\n");
            addEntry(out, "portofino-messages_it.properties",
                    "greeting = Ciao, {0}!\nfrom.module = modulo\noverridden = modulo\n");
        }
        appMessages = new File(dir, "portofino-messages.properties");
        write(appMessages, "overridden = application", "app.only = app");

        manager = new ResourceBundleManager();
        manager.addSearchPath("jar:" + jar.toURI().toURL() + "!/portofino-messages.properties");
        manager.addSearchPath(appMessages.getAbsolutePath());
    }

    @AfterMethod
    public void teardown() throws IOException {
        try (Stream<java.nio.file.Path> paths = Files.walk(dir.toPath())) {
            paths.sorted(Comparator.reverseOrder()).map(java.nio.file.Path::toFile).forEach(File::delete);
        }
    }

    protected static void addEntry(JarOutputStream out, String name, String content) throws IOException {
        out.putNextEntry(new JarEntry(name));
        out.write(content.getBytes(StandardCharsets.ISO_8859_1));
        out.closeEntry();
    }

    protected static void write(File file, String... lines) throws IOException {
        Files.write(file.toPath(), Arrays.asList(lines), StandardCharsets.ISO_8859_1);
    }

    @Test
    public void testLocalizedBundles() {
        ResourceBundle italian = manager.getBundle(Locale.ITALIAN);
        assertEquals(italian.getString("greeting"), "Ciao, {0}!", "Commas must not split messages");
        assertEquals(italian.getString("from.module"), "modulo");

        //No _de bundle: fall back to the default one
        ResourceBundle german = manager.getBundle(Locale.GERMAN);
        assertEquals(german.getString("greeting"), "Hello, {0}!");
        assertEquals(german.getLocale(), Locale.GERMAN);
    }

    @Test
    public void testApplicationOverridesModules() {
        ResourceBundle bundle = manager.getBundle(Locale.ENGLISH);
        assertEquals(bundle.getString("overridden"), "application");
        assertEquals(bundle.getString("app.only"), "app");
        assertEquals(bundle.getString("from.module"), "module");
        assertTrue(Collections.list(bundle.getKeys()).containsAll(
                Arrays.asList("greeting", "from.module", "overridden", "app.only")));
    }

    @Test
    public void testApplicationMessagesAreReloaded() throws Exception {
        ResourceBundle bundle = manager.getBundle(Locale.ENGLISH);
        assertEquals(bundle.getString("app.only"), "app");

        write(appMessages, "overridden = application", "app.only = changed");
        assertTrue(appMessages.setLastModified(System.currentTimeMillis() + 60000));
        //The reloading check runs at most every 5 seconds
        long deadline = System.currentTimeMillis() + 15000;
        while (!"changed".equals(bundle.getString("app.only")) && System.currentTimeMillis() < deadline) {
            Thread.sleep(200);
        }
        assertEquals(bundle.getString("app.only"), "changed");
    }
}
