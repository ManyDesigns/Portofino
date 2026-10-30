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

package com.manydesigns.portofino.modules;

import com.manydesigns.elements.util.ElementsFileUtils;
import com.manydesigns.portofino.PortofinoProperties;
import com.manydesigns.portofino.audit.AuditAuthenticationListener;
import com.manydesigns.portofino.cache.CacheResetEvent;
import com.manydesigns.portofino.cache.CacheResetListener;
import com.manydesigns.portofino.cache.CacheResetListenerRegistry;
import com.manydesigns.portofino.di.Inject;
import com.manydesigns.portofino.dispatcher.DispatcherLogic;
import com.manydesigns.portofino.pageactions.activitystream.ActivityStreamAction;
import com.manydesigns.portofino.pageactions.custom.CustomAction;
import com.manydesigns.portofino.pageactions.form.FormAction;
import com.manydesigns.portofino.pageactions.form.TableFormAction;
import com.manydesigns.portofino.pageactions.registry.PageActionRegistry;
import com.manydesigns.portofino.pageactions.registry.TemplateRegistry;
import com.manydesigns.portofino.pageactions.text.TextAction;
import com.manydesigns.portofino.shiro.SecurityGroovyRealm;
import com.manydesigns.portofino.shiro.StaleRequestSessionListener;
import com.manydesigns.portofino.shiro.mfa.Mfa;
import com.manydesigns.portofino.shiro.throttling.LoginThrottling;
import groovy.util.GroovyScriptEngine;
import org.apache.commons.configuration2.Configuration;
import org.apache.shiro.lang.util.LifecycleUtils;
import org.apache.shiro.mgt.RealmSecurityManager;
import org.apache.shiro.realm.SimpleAccountRealm;
import org.apache.shiro.web.env.EnvironmentLoader;
import org.apache.shiro.web.env.WebEnvironment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.ServletContext;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.regex.Pattern;

/*
* @author Paolo Predonzani     - paolo.predonzani@manydesigns.com
* @author Angelo Lupo          - angelo.lupo@manydesigns.com
* @author Giampiero Granatella - giampiero.granatella@manydesigns.com
* @author Alessio Stalla       - alessio.stalla@manydesigns.com
*/
public class PageactionsModule implements Module {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    //**************************************************************************
    // Fields
    //**************************************************************************

    @Inject(BaseModule.SERVLET_CONTEXT)
    public ServletContext servletContext;

    @Inject(BaseModule.PORTOFINO_CONFIGURATION)
    public Configuration configuration;

    @Inject(BaseModule.APPLICATION_DIRECTORY)
    public File applicationDirectory;

    @Inject(BaseModule.GROOVY_SCRIPT_ENGINE)
    public GroovyScriptEngine groovyScriptEngine;

    @Inject(BaseModule.GROOVY_CLASS_PATH)
    public File groovyClasspath;

    @Inject(BaseModule.CACHE_RESET_LISTENER_REGISTRY)
    public CacheResetListenerRegistry cacheResetListenerRegistry;

    protected EnvironmentLoader environmentLoader = new EnvironmentLoader();

    protected ModuleStatus status = ModuleStatus.CREATED;

    //**************************************************************************
    // Constants
    //**************************************************************************

    public static final String PAGES_DIRECTORY = "PAGES_DIRECTORY";
    public static final String PAGE_ACTIONS_REGISTRY =
            "com.manydesigns.portofino.pageactions.registry.PageActionRegistry";
    public static final String TEMPLATES_REGISTRY =
            "com.manydesigns.portofino.pageactions.templates.registry";

    //**************************************************************************
    // Logging
    //**************************************************************************

    public static final Logger logger =
            LoggerFactory.getLogger(PageactionsModule.class);

    @Override
    public String getModuleVersion() {
        return ModuleRegistry.getPortofinoVersion();
    }

    @Override
    public int getMigrationVersion() {
        return 1;
    }

    @Override
    public double getPriority() {
        return 10;
    }

    @Override
    public String getId() {
        return "pageactions";
    }

    @Override
    public String getName() {
        return "Pageactions";
    }

    @Override
    public int install() {
        return 1;
    }

    @Override
    public void init() {
        logger.debug("Initializing dispatcher");
        DispatcherLogic.init(configuration);

        File pagesDirectory = new File(applicationDirectory, "pages");
        logger.info("Pages directory: " + pagesDirectory);
        ElementsFileUtils.ensureDirectoryExistsAndWarnIfNotWritable(pagesDirectory);

        if(configuration.getBoolean(PortofinoProperties.GROOVY_PRELOAD_PAGES, false)) {
            logger.info("Preloading pages");
            preloadPageActions(pagesDirectory);
        }
        if(configuration.getBoolean(PortofinoProperties.GROOVY_PRELOAD_CLASSES, false)) {
            logger.info("Preloading Groovy classes");
            preloadGroovyClasses(groovyClasspath);
        }
        servletContext.setAttribute(PAGES_DIRECTORY, pagesDirectory);

        logger.debug("Creating pageactions registry");
        PageActionRegistry pageActionRegistry = new PageActionRegistry();
        pageActionRegistry.register(ActivityStreamAction.class);
        pageActionRegistry.register(CustomAction.class);
        pageActionRegistry.register(FormAction.class);
        pageActionRegistry.register(TableFormAction.class);
        pageActionRegistry.register(TextAction.class);
        servletContext.setAttribute(PAGE_ACTIONS_REGISTRY, pageActionRegistry);

        servletContext.setAttribute(TEMPLATES_REGISTRY, new TemplateRegistry());

        cacheResetListenerRegistry.getCacheResetListeners().add(new ConfigurationCacheResetListener());

        if(!configuration.containsKey("jwt.secret")) {
            //The secret must not be logged: whoever knows it can sign tokens and log in as any user
            byte[] secret = new byte[64];
            new SecureRandom().nextBytes(secret);
            String jwtSecret = Base64.getEncoder().encodeToString(secret);
            logger.warn("No jwt.secret property was set, so we generated a random one. It will only be valid until the application stops.");
            configuration.setProperty("jwt.secret", jwtSecret);
        }

        status = ModuleStatus.ACTIVE;
    }

    protected void preloadPageActions(File directory) {
        for(File file : directory.listFiles()) {
            logger.debug("visit {}", file);
            if(file.isDirectory()) {
                if(!file.equals(directory) && !file.equals(directory.getParentFile())) {
                    preloadPageActions(file);
                }
            } else if("action.groovy".equals(file.getName())) {
                logger.debug("Preloading page: {}", file);
                try {
                    Class<?> clazz = DispatcherLogic.getActionClass(configuration, directory);
                    clazz.newInstance();
                } catch(Throwable t) {
                    logger.warn("PageAction preload failed for page " + file.getAbsolutePath(), t);
                }
            }
        }
    }

    protected void preloadGroovyClasses(File directory) {
        for(File file : directory.listFiles()) {
            logger.debug("visit {}", file);
            if(file.isDirectory()) {
                if(!file.equals(directory) && !file.equals(directory.getParentFile())) {
                    preloadGroovyClasses(file);
                }
            } else {
                String scriptName = file.toURI().toString();
                logger.debug("Preloading " + scriptName);
                try {
                    groovyScriptEngine.loadScriptByName(scriptName);
                } catch(Throwable t) {
                    logger.warn("Groovy class preload failed for " + scriptName, t);
                }
            }
        }
    }

    @Override
    public void start() {
        logger.info("Initializing Shiro environment");
        WebEnvironment environment = environmentLoader.initEnvironment(servletContext);
        RealmSecurityManager rsm = (RealmSecurityManager) environment.getWebSecurityManager();
        //Before setting the realm, and before installing listeners on the authenticator
        LoginThrottling.install(rsm, configuration);
        StaleRequestSessionListener.install(rsm);
        AuditAuthenticationListener.install(rsm);
        logger.debug("Creating SecurityGroovyRealm");
        try {
            File securityGroovyFile = new File(groovyClasspath, "Security.groovy");
            if(hasHardcodedCredentials(securityGroovyFile)) {
                logger.error("SECURITY: {} accepts the hardcoded password 'admin' (generated by an earlier version " +
                             "of Portofino): replace it before going to production, see MIGRATION-4.3.md",
                             securityGroovyFile.getAbsolutePath());
            }
            String securityGroovy = securityGroovyFile.toURI().toString();
            logger.debug("Security.groovy URL: {}", securityGroovy);
            SecurityGroovyRealm realm = new SecurityGroovyRealm(groovyScriptEngine, securityGroovy, servletContext);
            LifecycleUtils.init(realm);
            rsm.setRealm(realm);
            status = ModuleStatus.STARTED;
        } catch (Exception  e) {
            logger.error("Security.groovy not found or invalid; installing dummy realm", e);
            SimpleAccountRealm realm = new SimpleAccountRealm();
            LifecycleUtils.init(realm);
            rsm.setRealm(realm);
            status = ModuleStatus.FAILED;
        }
        //After the realm has been set
        Mfa.install(rsm, configuration);
    }

    /**
     * Patterns of the hardcoded admin/admin and guest/guest credentials of the Security.groovy files generated by the
     * archetype and the wizard of earlier versions.
     */
    protected static final Pattern[] HARDCODED_CREDENTIALS = {
            Pattern.compile("\"admin\"\\s*\\.equals\\(\\s*password\\s*\\)"),
            Pattern.compile("(ADMIN|GUEST)_PASSWORD\\s*=\\s*\"(admin|guest)\"")
    };

    /**
     * Returns true if the given Security.groovy contains the hardcoded credentials of earlier versions.
     */
    public static boolean hasHardcodedCredentials(File securityGroovy) {
        try {
            return securityGroovy.isFile() &&
                   hasHardcodedCredentials(new String(Files.readAllBytes(securityGroovy.toPath()), StandardCharsets.UTF_8));
        } catch (Exception e) {
            logger.debug("Could not read " + securityGroovy, e);
            return false;
        }
    }

    public static boolean hasHardcodedCredentials(String source) {
        for(Pattern pattern : HARDCODED_CREDENTIALS) {
            if(pattern.matcher(source).find()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void stop() {
        status = ModuleStatus.STOPPED;
    }

    @Override
    public void destroy() {
        logger.info("Destroying Shiro environment...");
        environmentLoader.destroyEnvironment(servletContext);
        status = ModuleStatus.DESTROYED;
    }

    @Override
    public ModuleStatus getStatus() {
        return status;
    }

    private static class ConfigurationCacheResetListener implements CacheResetListener {
        @Override
        public void handleReset(CacheResetEvent e) {
            DispatcherLogic.clearConfigurationCache();
        }
    }
}
