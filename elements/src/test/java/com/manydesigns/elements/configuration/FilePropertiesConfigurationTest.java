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


package com.manydesigns.elements.configuration;

import org.apache.commons.configuration2.CompositeConfiguration;
import org.apache.commons.configuration2.interpol.ConfigurationInterpolator;
import org.apache.commons.configuration2.interpol.Lookup;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.testng.Assert.*;

/**
 * Verifies that the Commons Configuration 2 based configuration keeps the behaviour of
 * Commons Configuration 1.x that Portofino applications rely on.
 */
public class FilePropertiesConfigurationTest {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    File dir;

    @BeforeMethod
    public void setup() throws IOException {
        dir = Files.createTempDirectory("portofino-configuration-test").toFile();
    }

    @AfterMethod
    public void teardown() throws IOException {
        try (Stream<java.nio.file.Path> paths = Files.walk(dir.toPath())) {
            paths.sorted(Comparator.reverseOrder()).map(java.nio.file.Path::toFile).forEach(File::delete);
        }
    }

    protected File write(String name, String... lines) throws IOException {
        File file = new File(dir, name);
        Files.write(file.toPath(), Arrays.asList(lines), StandardCharsets.ISO_8859_1);
        return file;
    }

    @Test
    public void testValuesListsAndEscapes() throws Exception {
        File file = write("portofino.properties",
                "list = a, b, c",
                "escaped = x\\, y",
                "winpath = C:\\\\temp\\\\dir",
                "unicode = caf\\u00e9",
                "latin1 = caf\u00e9",
                "empty =",
                "number = 42");
        FilePropertiesConfiguration configuration = new FilePropertiesConfiguration(file);
        assertEquals(configuration.getString("list"), "a");
        assertEquals(configuration.getStringArray("list"), new String[] {"a", "b", "c"});
        assertEquals(configuration.getString("escaped"), "x, y");
        assertEquals(configuration.getStringArray("escaped"), new String[] {"x, y"});
        assertEquals(configuration.getString("winpath"), "C:\\temp\\dir");
        assertEquals(configuration.getString("unicode"), "caf\u00e9");
        assertEquals(configuration.getString("latin1"), "caf\u00e9");
        assertEquals(configuration.getString("empty"), "");
        assertEquals(configuration.getInt("number"), 42);
        assertNull(configuration.getString("missing"));
        assertEquals(configuration.getFile(), file);
    }

    @Test
    public void testInterpolation() throws Exception {
        File file = write("portofino.properties",
                "base = /root",
                "interp = ${base}/sub",
                "sys = ${sys:java.specification.version}",
                "srv = ${serverInfo:realPath}/WEB-INF");
        FilePropertiesConfiguration configuration = new FilePropertiesConfiguration(file);
        Lookup serverInfo = key -> "realPath".equals(key) ? "/srv/app" : null;
        CommonsConfigurationUtils.registerLookup(configuration, "serverInfo", serverInfo);
        assertEquals(configuration.getString("interp"), "/root/sub");
        assertEquals(configuration.getString("sys"), System.getProperty("java.specification.version"));
        assertEquals(configuration.getString("srv"), "/srv/app/WEB-INF");
    }

    @Test
    public void testMissingFileIsCreatedOnSave() throws Exception {
        File file = new File(dir, "new.properties");
        FilePropertiesConfiguration configuration = new FilePropertiesConfiguration(file);
        assertTrue(configuration.isEmpty());
        configuration.setProperty("key", "value");
        CommonsConfigurationUtils.save(configuration);
        assertTrue(file.exists());
        assertEquals(new FilePropertiesConfiguration(file).getString("key"), "value");
    }

    @Test
    public void testSaveRoundTrip() throws Exception {
        File file = write("portofino.properties", "# header comment", "kept = yes");
        FilePropertiesConfiguration configuration = new FilePropertiesConfiguration(file);
        configuration.setProperty("list", "x, y");
        configuration.setProperty("backslash", "a\\b=c:d");
        configuration.setProperty("path", "C:\\temp\\dir");
        configuration.setProperty("unicode", "caf\u00e9 \u20ac");
        configuration.save();

        String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1);
        assertTrue(text.contains("# header comment"), text);

        FilePropertiesConfiguration reloaded = new FilePropertiesConfiguration(file);
        assertEquals(reloaded.getString("kept"), "yes");
        assertEquals(reloaded.getStringArray("list"), new String[] {"x", "y"});
        assertEquals(reloaded.getString("backslash"), "a\\b=c:d");
        assertEquals(reloaded.getString("path"), "C:\\temp\\dir");
        assertEquals(reloaded.getString("unicode"), "caf\u00e9 \u20ac");
    }

    @Test
    public void testCompositeWithLocalConfiguration() throws Exception {
        File baseFile = write("portofino.properties",
                "app.name = My App",
                "only.base = base",
                "srv = ${serverInfo:realPath}");
        File localFile = write("portofino-local.properties", "app.name = Local App");
        FilePropertiesConfiguration base = new FilePropertiesConfiguration(baseFile);
        FilePropertiesConfiguration local = new FilePropertiesConfiguration(localFile);
        CompositeConfiguration configuration = CommonsConfigurationUtils.newCompositeConfiguration();
        configuration.addConfiguration(local, true);
        configuration.addConfiguration(base);
        CommonsConfigurationUtils.registerLookup(configuration, "serverInfo", key -> "/srv/app");

        assertEquals(configuration.getString("app.name"), "Local App");
        assertEquals(configuration.getString("only.base"), "base");
        assertEquals(configuration.getString("srv"), "/srv/app");
        assertSame(CommonsConfigurationUtils.getWritableFileConfiguration(configuration), local);

        configuration.setProperty("new.key", "v1,v2");
        CommonsConfigurationUtils.save(configuration);

        FilePropertiesConfiguration savedLocal = new FilePropertiesConfiguration(localFile);
        assertEquals(savedLocal.getStringArray("new.key"), new String[] {"v1", "v2"});
        FilePropertiesConfiguration savedBase = new FilePropertiesConfiguration(baseFile);
        assertNull(savedBase.getString("new.key"), "Changes must be saved to the local configuration only");
        assertEquals(savedBase.getString("app.name"), "My App");
    }

    @Test
    public void testAutoReload() throws Exception {
        File file = write("messages.properties", "msg = first");
        FilePropertiesConfiguration configuration = new FilePropertiesConfiguration(file);
        configuration.setAutoReload(0);
        assertEquals(configuration.getString("msg"), "first");

        write("messages.properties", "msg = second", "other = new");
        assertTrue(file.setLastModified(file.lastModified() + 10000));
        assertEquals(configuration.getString("msg"), "second");
        assertEquals(configuration.getString("other"), "new");

        //Own changes are not reloaded over
        configuration.setProperty("msg", "third");
        configuration.save();
        assertEquals(configuration.getString("msg"), "third");
    }

    @Test
    public void testConcurrentReadsDuringReload() throws Exception {
        File file = write("messages.properties", "stable = yes", "version = 0");
        FilePropertiesConfiguration configuration = new FilePropertiesConfiguration(file);
        configuration.setAutoReload(0);
        AtomicReference<String> failure = new AtomicReference<>();
        AtomicBoolean done = new AtomicBoolean();
        Thread[] readers = new Thread[4];
        for (int i = 0; i < readers.length; i++) {
            readers[i] = new Thread(() -> {
                while (!done.get() && failure.get() == null) {
                    try {
                        if (!"yes".equals(configuration.getString("stable"))) {
                            failure.set("Missing key while reloading");
                        }
                        configuration.getKeys().forEachRemaining(key -> {});
                    } catch (Throwable e) {
                        failure.set(e.toString());
                    }
                }
            });
            readers[i].start();
        }
        for (int version = 1; version <= 50; version++) {
            //Replace the file atomically, otherwise readers could reload a partially written file
            File temp = write("messages.tmp", "stable = yes", "version = " + version);
            assertTrue(temp.setLastModified(System.currentTimeMillis() + version * 1000L));
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            Thread.sleep(2);
        }
        done.set(true);
        for (Thread reader : readers) {
            reader.join();
        }
        assertNull(failure.get());
        assertEquals(configuration.getString("version"), "50");
    }

    @Test
    public void testClasspathResource() throws Exception {
        FilePropertiesConfiguration configuration =
                new FilePropertiesConfiguration("file-properties-configuration-test.properties");
        assertEquals(configuration.getString("test.resource.key"), "from classpath");
        assertEquals(configuration.getStringArray("test.resource.list"), new String[] {"one", "two"});
    }

    @Test
    public void testBeanLookupInterpolation() {
        ConfigurationInterpolator interpolator = new ConfigurationInterpolator();
        interpolator.registerLookups(ConfigurationInterpolator.getDefaultPrefixLookups());
        interpolator.registerLookup("serverInfo", new BeanLookup(new ServerInfoBean()));
        assertEquals(interpolator.interpolate("${serverInfo:realPath}/WEB-INF"), "/srv/app/WEB-INF");
        assertEquals(interpolator.interpolate("${serverInfo:missingValue}x"), "x");
    }

    public static class ServerInfoBean {
        public String getRealPath() { return "/srv/app"; }
        public String getMissingValue() { return null; }
    }
}
