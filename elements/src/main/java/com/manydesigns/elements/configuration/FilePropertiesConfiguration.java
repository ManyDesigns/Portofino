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

import org.apache.commons.configuration2.PropertiesConfiguration;
import org.apache.commons.configuration2.convert.DefaultListDelimiterHandler;
import org.apache.commons.configuration2.ex.ConfigurationException;
import org.apache.commons.configuration2.io.FileHandler;
import org.apache.commons.configuration2.reloading.FileHandlerReloadingDetector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * A PropertiesConfiguration bound to the file (or URL) it was loaded from, so that it can be saved and,
 * optionally, reloaded when the file changes. It replaces the file-based PropertiesConfiguration of
 * Commons Configuration 1.x, which Commons Configuration 2 no longer provides.
 *
 * Like in Commons Configuration 1.x (and java.util.Properties), files are read and written as ISO-8859-1 and
 * values are split into lists on commas by default.
 *
 * @author Paolo Predonzani     - paolo.predonzani@manydesigns.com
 * @author Angelo Lupo          - angelo.lupo@manydesigns.com
 * @author Giampiero Granatella - giampiero.granatella@manydesigns.com
 * @author Alessio Stalla       - alessio.stalla@manydesigns.com
 */
public class FilePropertiesConfiguration extends PropertiesConfiguration {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final char DEFAULT_LIST_DELIMITER = ',';
    public static final long DEFAULT_REFRESH_DELAY = 5000;
    public static final String DEFAULT_ENCODING = "ISO-8859-1";

    public static final Logger logger =
            LoggerFactory.getLogger(FilePropertiesConfiguration.class);

    protected final FileHandler fileHandler;
    protected volatile FileHandlerReloadingDetector reloadingDetector;
    protected volatile boolean reloading;

    //--------------------------------------------------------------------------
    // Constructors
    //--------------------------------------------------------------------------

    /**
     * Creates an empty configuration with no associated location.
     */
    public FilePropertiesConfiguration() {
        fileHandler = new FileHandler(this);
        fileHandler.setEncoding(DEFAULT_ENCODING);
        setListDelimiterHandler(new DefaultListDelimiterHandler(DEFAULT_LIST_DELIMITER));
    }

    /**
     * Creates a configuration bound to the given file, loading it if it exists. If it doesn't exist,
     * the configuration is empty and save() creates the file.
     */
    public FilePropertiesConfiguration(File file) throws ConfigurationException {
        this();
        fileHandler.setFile(file);
        if (file.exists()) {
            load();
        }
    }

    /**
     * Creates a configuration loaded from the given URL.
     */
    public FilePropertiesConfiguration(URL url) throws ConfigurationException {
        this();
        fileHandler.setURL(url);
        load();
    }

    /**
     * Creates a configuration loaded from the given file name, which is searched as an absolute path,
     * relative to the user's home directory and in the classpath.
     */
    public FilePropertiesConfiguration(String fileName) throws ConfigurationException {
        this();
        fileHandler.setFileName(fileName);
        load();
    }

    //--------------------------------------------------------------------------
    // Load and save
    //--------------------------------------------------------------------------

    public synchronized void load() throws ConfigurationException {
        //No reloading while the file is being read
        boolean wasReloading = reloading;
        reloading = true;
        try {
            fileHandler.load();
            if (reloadingDetector != null) {
                reloadingDetector.reloadingPerformed();
            }
        } finally {
            reloading = wasReloading;
        }
    }

    public synchronized void save() throws ConfigurationException {
        //Saving reads back the properties: the file being written must not trigger a reload
        boolean wasReloading = reloading;
        reloading = true;
        try {
            fileHandler.save();
            if (reloadingDetector != null) {
                //Don't reload our own changes
                reloadingDetector.reloadingPerformed();
            }
        } finally {
            reloading = wasReloading;
        }
    }

    public FileHandler getFileHandler() {
        return fileHandler;
    }

    public File getFile() {
        return fileHandler.getFile();
    }

    public URL getURL() {
        return fileHandler.getURL();
    }

    //--------------------------------------------------------------------------
    // Reloading
    //--------------------------------------------------------------------------

    /**
     * Enables or disables automatic reloading: when enabled, the file is checked for changes at most every
     * DEFAULT_REFRESH_DELAY milliseconds when the configuration is accessed, and reloaded if it was modified.
     * Only locations on the file system can be reloaded.
     */
    public void setAutoReload(boolean autoReload) {
        setAutoReload(autoReload ? DEFAULT_REFRESH_DELAY : -1);
    }

    /**
     * Enables automatic reloading with the given refresh delay in milliseconds, or disables it if the delay
     * is negative.
     */
    public synchronized void setAutoReload(long refreshDelay) {
        if (refreshDelay < 0) {
            reloadingDetector = null;
        } else {
            reloadingDetector = new FileHandlerReloadingDetector(fileHandler, refreshDelay);
            reloadingDetector.refresh();
        }
    }

    public boolean isAutoReload() {
        return reloadingDetector != null;
    }

    protected void reloadIfNeeded() {
        FileHandlerReloadingDetector detector = reloadingDetector;
        if (detector == null || reloading) {
            return;
        }
        synchronized (this) {
            if (reloading || !detector.isReloadingRequired()) {
                return;
            }
            reloading = true;
            try {
                logger.debug("Reloading configuration from {}", fileHandler.getURL());
                clear();
                fileHandler.load();
                detector.reloadingPerformed();
            } catch (ConfigurationException e) {
                logger.warn("Could not reload configuration from " + fileHandler.getURL(), e);
            } finally {
                reloading = false;
            }
        }
    }

    //When reloading is enabled, reads are synchronized with reloads (like in Commons Configuration 1.x), so that
    //concurrent readers never see a configuration that is being reloaded.

    @Override
    protected Object getPropertyInternal(String key) {
        if (reloadingDetector == null) {
            return super.getPropertyInternal(key);
        }
        synchronized (this) {
            reloadIfNeeded();
            return super.getPropertyInternal(key);
        }
    }

    @Override
    protected Iterator<String> getKeysInternal() {
        if (reloadingDetector == null) {
            return super.getKeysInternal();
        }
        synchronized (this) {
            reloadIfNeeded();
            List<String> keys = new ArrayList<>();
            super.getKeysInternal().forEachRemaining(keys::add);
            return keys.iterator();
        }
    }

    @Override
    protected boolean containsKeyInternal(String key) {
        if (reloadingDetector == null) {
            return super.containsKeyInternal(key);
        }
        synchronized (this) {
            reloadIfNeeded();
            return super.containsKeyInternal(key);
        }
    }
}
