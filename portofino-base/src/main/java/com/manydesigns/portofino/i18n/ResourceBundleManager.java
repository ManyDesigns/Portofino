/*
 * Copyright (C) 2005-2025 ManyDesigns srl.  All rights reserved.
 * https://www.manydesigns.com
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

package com.manydesigns.portofino.i18n;

import com.manydesigns.elements.configuration.FilePropertiesConfiguration;
import org.apache.commons.configuration2.CompositeConfiguration;
import org.apache.commons.configuration2.convert.DisabledListDelimiterHandler;
import org.apache.commons.configuration2.ex.ConfigurationException;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * @author Paolo Predonzani     - paolo.predonzani@manydesigns.com
 * @author Angelo Lupo          - angelo.lupo@manydesigns.com
 * @author Giampiero Granatella - giampiero.granatella@manydesigns.com
 * @author Alessio Stalla       - alessio.stalla@manydesigns.com
 */
public class ResourceBundleManager {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    protected LinkedList<String> searchPaths = new LinkedList<String>();
    protected final ConcurrentMap<Locale, ConfigurationResourceBundle> resourceBundles =
            new ConcurrentHashMap<Locale, ConfigurationResourceBundle>();

    public static final Logger logger = LoggerFactory.getLogger(ResourceBundleManager.class);

    protected String getBundleFileName(String baseName, Locale locale) {
        return getBundleName(baseName, locale) + ".properties";
    }

    protected String getBundleName(String baseName, Locale locale) {
        String language = locale.getLanguage();
        String country = locale.getCountry();
        String variant = locale.getVariant();

        if (StringUtils.isBlank(language) && StringUtils.isBlank(country) && StringUtils.isBlank(variant)) {
            return baseName;
        }

        String name = baseName + "_";
        if (!StringUtils.isBlank(variant)) {
            name += language + "_" + country + "_" + variant;
        } else if (!StringUtils.isBlank(country)) {
            name += language + "_" + country;
        } else {
            name += language;
        }
        return name;
    }

    public ResourceBundle getBundle(Locale locale) {
        ConfigurationResourceBundle bundle = resourceBundles.get(locale);
        if(bundle == null) {
            CompositeConfiguration configuration = new CompositeConfiguration();
            Iterator<String> iterator = searchPaths.descendingIterator();
            while(iterator.hasNext()) {
                String path = iterator.next();
                int index = path.lastIndexOf('/') + 1;
                String basePath = path.substring(0, index);
                int suffixIndex = path.length() - ".properties".length();
                String resourceBundleBaseName = path.substring(index, suffixIndex);
                String bundleName = getBundleFileName(resourceBundleBaseName, locale);
                FilePropertiesConfiguration conf;
                try {
                    conf = loadBundle(basePath + bundleName);
                } catch (ConfigurationException e) {
                    logger.debug("Couldn't load resource bundle for locale " + locale + " from " + basePath, e);
                    //Fall back to default .properties without _locale
                    try {
                        String defaultBundleName = basePath + resourceBundleBaseName + ".properties";
                        conf = loadBundle(defaultBundleName);
                    } catch (ConfigurationException e1) {
                        logger.debug("Couldn't load default resource bundle from " + basePath, e1);
                        conf = null;
                    }
                }
                if(conf != null) {
                    conf.setAutoReload(true);
                    configuration.addConfiguration(conf);
                }
            }
            bundle = new ConfigurationResourceBundle(configuration, locale);
            //TODO setParent?
            resourceBundles.put(locale, bundle);
        }
        return bundle;
    }

    /**
     * Loads a bundle from a location, which can be a URL (e.g. inside a jar) or a file path.
     */
    protected FilePropertiesConfiguration loadBundle(String location) throws ConfigurationException {
        FilePropertiesConfiguration conf = new FilePropertiesConfiguration();
        conf.setListDelimiterHandler(DisabledListDelimiterHandler.INSTANCE);
        URL url;
        try {
            url = new URL(location);
        } catch (MalformedURLException e) {
            url = null;
        }
        if (url != null) {
            conf.getFileHandler().setURL(url);
        } else {
            conf.getFileHandler().setFile(new File(location));
        }
        conf.load();
        return conf;
    }

    public void addSearchPath(String searchPath) {
        if(searchPaths.contains(searchPath)) {
            logger.debug("Not adding search path: {}", searchPath);
            return;
        }
        logger.debug("Adding search path: {}", searchPath);
        LinkedList<String> newSearchPaths = new LinkedList<String>(searchPaths);
        newSearchPaths.add(searchPath);
        searchPaths = newSearchPaths;
        resourceBundles.clear(); //Clear cache
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(super.toString() + " search paths: \n");
        for(String s : searchPaths) {
            sb.append(s + "\n");
        }
        return sb.toString();
    }
}
