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

package com.manydesigns.portofino.shiro;

import com.manydesigns.elements.reflection.ClassAccessor;
import com.manydesigns.elements.reflection.JavaClassAccessor;
import com.manydesigns.portofino.audit.AuditEvent;
import com.manydesigns.portofino.audit.AuditLog;
import com.manydesigns.portofino.di.Inject;
import com.manydesigns.portofino.logic.SecurityLogic;
import com.manydesigns.portofino.modules.BaseModule;
import io.jsonwebtoken.*;
import io.jsonwebtoken.impl.Base64Codec;
import org.apache.commons.configuration2.Configuration;
import org.apache.commons.lang3.StringUtils;
import org.apache.shiro.authc.AuthenticationException;
import org.apache.shiro.authc.AuthenticationInfo;
import org.apache.shiro.authc.AuthenticationToken;
import org.apache.shiro.authc.SimpleAuthenticationInfo;
import org.apache.shiro.authc.credential.PasswordMatcher;
import org.apache.shiro.authc.credential.PasswordService;
import org.apache.shiro.authz.AuthorizationException;
import org.apache.shiro.authz.AuthorizationInfo;
import org.apache.shiro.authz.Permission;
import org.apache.shiro.authz.SimpleAuthorizationInfo;
import org.apache.shiro.crypto.hash.HashService;
import org.apache.shiro.crypto.hash.format.HashFormat;
import org.apache.shiro.lang.codec.Base64;
import org.apache.shiro.realm.AuthorizingRealm;
import org.apache.shiro.subject.PrincipalCollection;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.joda.time.DateTime;

import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.security.Key;
import java.util.*;

/**
 * Default implementation of PortofinoRealm. Provides convenient implementations of the interface methods.
 *
 * @author Paolo Predonzani     - paolo.predonzani@manydesigns.com
 * @author Angelo Lupo          - angelo.lupo@manydesigns.com
 * @author Giampiero Granatella - giampiero.granatella@manydesigns.com
 * @author Alessio Stalla       - alessio.stalla@manydesigns.com
 */
public abstract class AbstractPortofinoRealm extends AuthorizingRealm implements PortofinoRealm {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    @Inject(BaseModule.PORTOFINO_CONFIGURATION)
    protected Configuration portofinoConfiguration;

    protected PasswordService passwordService;

    protected boolean legacyHashing = false;

    private static final Logger logger = LoggerFactory.getLogger(AbstractPortofinoRealm.class);

    protected AbstractPortofinoRealm() {
        //Legacy - let the actual implementation handle hashing
        setup(new PlaintextHashService(), new PlaintextHashFormat());
        legacyHashing = true;
    }

    //--------------------------------------------------------------------------
    // Password hashing
    //--------------------------------------------------------------------------

    /**
     * Hashes new passwords with Argon2id ({@link MigratingPasswordService}) and verifies existing hashes computed
     * with the given legacy password services (e.g. {@code new LegacyPasswordHash("SHA-512", Encoding.HEX)}; none if
     * there are no existing hashes), tried in order. After a successful login, a legacy or weaker hash is replaced through
     * {@link #updatePasswordHash(Serializable, String)}. The password column must hold at least 128 characters.
     */
    protected void setupPasswordHashing(PasswordService... legacyPasswordServices) {
        setupPasswordHashing(new MigratingPasswordService(legacyPasswordServices));
    }

    protected void setupPasswordHashing(MigratingPasswordService passwordService) {
        this.passwordService = passwordService;
        setCredentialsMatcher(new PortofinoPasswordMatcher(this, passwordService));
        this.legacyHashing = false;
    }

    /**
     * Keeps hashing and verifying passwords with a legacy scheme, without migrating them, e.g. while the password
     * column is too short for Argon2id hashes. Legacy hashes are weak: use {@link #setupPasswordHashing} as soon as
     * possible.
     */
    protected void setupLegacyPasswordHashing(PasswordService legacyPasswordService) {
        logger.warn("{} hashes passwords with a weak legacy scheme ({}); see setupPasswordHashing",
                    getClass().getName(), legacyPasswordService);
        this.passwordService = legacyPasswordService;
        setCredentialsMatcher(new PortofinoPasswordMatcher(this, legacyPasswordService));
        this.legacyHashing = false;
    }

    public PasswordService getPasswordService() {
        return passwordService;
    }

    /**
     * Hashes a password with the configured password service. Realms that hash passwords themselves override this
     * method.
     */
    @Override
    public String encryptPassword(String password) {
        return passwordService.encryptPassword(password);
    }

    /**
     * Returns a new hash of the password if the stored hash is legacy or weaker than the current parameters, or
     * null if it doesn't need to be replaced. The password must have already been verified. For realms that verify
     * passwords themselves; the others get their hashes upgraded automatically.
     */
    public String getUpgradedPasswordHash(Object password, String storedHash) {
        if (password == null || !(passwordService instanceof MigratingPasswordService) ||
            !((MigratingPasswordService) passwordService).needsRehash(storedHash)) {
            return null;
        }
        return passwordService.encryptPassword(password);
    }

    /**
     * Called after a successful login: replaces a legacy or weak stored hash with a new one, calling
     * {@link #updatePasswordHash(Serializable, String)}. Errors are logged and don't affect the login.
     */
    protected void rehashPasswordIfNeeded(Object principal, Object password, String storedHash) {
        String newHash = getUpgradedPasswordHash(password, storedHash);
        if (newHash == null || !(principal instanceof Serializable)) {
            return;
        }
        try {
            updatePasswordHash((Serializable) principal, newHash);
            logger.info("Upgraded the password hash of user {}", AuditLog.getUserId(principal));
            AuditLog.event(AuditEvent.SECURITY, "password.rehash").setUser(AuditLog.getUserId(principal)).record();
        } catch (UnsupportedOperationException e) {
            if (!rehashUnsupportedLogged) {
                rehashUnsupportedLogged = true;
                logger.warn("{} doesn't implement updatePasswordHash: legacy password hashes are not upgraded",
                            getClass().getName());
            }
        } catch (Exception e) {
            logger.warn("Could not upgrade the password hash of user " + AuditLog.getUserId(principal), e);
            AuditLog.event(AuditEvent.SECURITY, "password.rehash").setUser(AuditLog.getUserId(principal))
                    .setOutcome(AuditEvent.Outcome.FAILURE).detail("reason", e.getClass().getName()).record();
        }
    }

    private volatile boolean rehashUnsupportedLogged;

    /**
     * Saves a new hash of the password of a user, replacing a legacy or weak one; it must commit the change. The
     * default implementation throws UnsupportedOperationException, so hashes are not upgraded.
     *
     * @param principal the principal returned by the realm at login.
     * @param passwordHash the new hash, to be stored as is.
     */
    public void updatePasswordHash(Serializable principal, String passwordHash) {
        throw new UnsupportedOperationException();
    }

    /**
     * JSON Web Tokens are verified by their signature in {@link #loadAuthenticationInfo(JSONWebToken)}.
     */
    @Override
    protected void assertCredentialsMatch(AuthenticationToken token, AuthenticationInfo info)
            throws AuthenticationException {
        if (token instanceof JSONWebToken) {
            return;
        }
        super.assertCredentialsMatch(token, info);
    }

    //--------------------------------------------------------------------------
    // Authentication
    //--------------------------------------------------------------------------

    @Override
    public boolean supports(AuthenticationToken token) {
        return token instanceof JSONWebToken || super.supports(token);
    }

    public AuthenticationInfo loadAuthenticationInfo(JSONWebToken token) {
        Key key = getJWTKey();
        Jws<Claims>  jwt;
        try {
            jwt = Jwts.parser().setSigningKey(key).parseClaimsJws(token.getPrincipal());
        } catch (JwtException e) {
            throw new AuthenticationException(e);
        }
        Map<String, Object> body = jwt.getBody();
        //The token is verified by its signature: no password hashing (it would cost an Argon2 computation per request)
        String credentials = token.getCredentials();
        String base64Principal = (String) body.get("serialized-principal");
        byte[] serializedPrincipal = Base64.decode(base64Principal);
        Object principal;
        try {
            principal = deserializePrincipal(serializedPrincipal);
        } catch (Exception e) {
            throw new AuthenticationException(e);
        }
        return new SimpleAuthenticationInfo(principal, credentials, getName());
    }

    /**
     * Deserializes the principal of a JSON Web Token. Only the classes allowed by the
     * {@value #JWT_PRINCIPAL_SERIALIZATION_FILTER} property (an ObjectInputFilter pattern, by default
     * {@value #DEFAULT_JWT_PRINCIPAL_SERIALIZATION_FILTER}) can be deserialized: the token is signed, but if the
     * secret were disclosed or guessed, deserializing arbitrary classes would allow to run code on the server.
     */
    protected Object deserializePrincipal(byte[] serializedPrincipal) throws IOException, ClassNotFoundException {
        String pattern = portofinoConfiguration.getString(
                JWT_PRINCIPAL_SERIALIZATION_FILTER, DEFAULT_JWT_PRINCIPAL_SERIALIZATION_FILTER);
        return deserialize(serializedPrincipal, pattern);
    }

    public static Object deserialize(byte[] serializedPrincipal, String pattern)
            throws IOException, ClassNotFoundException {
        try (ObjectInputStream objectInputStream =
                     new ObjectInputStream(new ByteArrayInputStream(serializedPrincipal))) {
            objectInputStream.setObjectInputFilter(ObjectInputFilter.Config.createFilter(pattern));
            return objectInputStream.readObject();
        }
    }

    public String generateWebToken(Object principal) {
        Key key = getJWTKey();
        Map<String, Object> claims = new HashMap<>();
        claims.put("principal", principal);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ObjectOutputStream objectOutputStream = null;
        try {
            objectOutputStream = new ObjectOutputStream(bytes);
            objectOutputStream.writeObject(principal);
            objectOutputStream.close();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        claims.put("serialized-principal", bytes.toByteArray());
        return Jwts.builder().
                setClaims(claims).
                setExpiration(new DateTime().plusDays(1).toDate()).
                signWith(SignatureAlgorithm.HS512, key).
                compact();
    }

    @NotNull
    public static final String JWT_PRINCIPAL_SERIALIZATION_FILTER = "jwt.principal.serialization.filter";
    public static final String DEFAULT_JWT_PRINCIPAL_SERIALIZATION_FILTER =
            "maxdepth=20;maxrefs=10000;maxbytes=1000000;java.lang.*;java.util.*;java.math.*;java.sql.*;java.time.*;" +
            "com.manydesigns.**;org.hibernate.collection.**;!*";

    protected Key getJWTKey() {
        String secret = portofinoConfiguration.getString("jwt.secret");
        return new SecretKeySpec(Base64Codec.BASE64.decode(secret), SignatureAlgorithm.HS512.getJcaName());
    }

    // --------------------------------------------------------------------------
    // Authorization
    //--------------------------------------------------------------------------

    /**
     * {@inheritDoc}
     * <p>This default implementation handles built-in groups (all, anonymous, registered, etc.), delegating
     * to loadAuthorizationInfo method the actual loading of application-specific groups.</p>
     *
     * @return
     */
    public AuthorizationInfo doGetAuthorizationInfo(PrincipalCollection principals) {
        Object principal = principals.getPrimaryPrincipal();
        Set<String> groups = getGroups(principal);

        SimpleAuthorizationInfo info = new SimpleAuthorizationInfo(groups);
        if(groups.contains(SecurityLogic.getAdministratorsGroup(portofinoConfiguration))) {
            info.addStringPermission("*");
        }
        Permission permission = new GroupPermission(groups);
        info.setObjectPermissions(Collections.singleton(permission));
        return info;
    }

    /**
     * Loads the groups associated to a given user.
     * @param principal the user object.
     * @return the groups as a collection of strings.
     */
    protected Collection<String> loadAuthorizationInfo(Serializable principal) {
        return Collections.emptySet();
    }

    //--------------------------------------------------------------------------
    // Groups CRUD
    //--------------------------------------------------------------------------

    /**
     * {@inheritDoc}
     * <p>This default implementation returns the built-in groups
     * (all, anonymous, registered, administrators).
     * You can override it to add custom groups for your application.</p>
     * @return
     */
    public Set<String> getGroups() {
        Set<String> groups = new LinkedHashSet<String>();
        groups.add(SecurityLogic.getAllGroup(portofinoConfiguration));
        groups.add(SecurityLogic.getAnonymousGroup(portofinoConfiguration));
        groups.add(SecurityLogic.getRegisteredGroup(portofinoConfiguration));
        groups.add(SecurityLogic.getAdministratorsGroup(portofinoConfiguration));
        return groups;
    }

    @Override
    @NotNull
    public Set<String> getGroups(Object principal) {
        Set<String> groups = new HashSet<String>();
        groups.add(SecurityLogic.getAllGroup(portofinoConfiguration));
        if (principal == null) {
            groups.add(SecurityLogic.getAnonymousGroup(portofinoConfiguration));
        } else if (principal instanceof Serializable) {
            groups.add(SecurityLogic.getRegisteredGroup(portofinoConfiguration));
            groups.addAll(loadAuthorizationInfo((Serializable) principal));
        } else {
            throw new AuthorizationException("Invalid principal: " + principal);
        }
        return groups;
    }

    //--------------------------------------------------------------------------
    // Users CRUD
    //--------------------------------------------------------------------------

    @Override
    public Serializable getUserById(String encodedUserId) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Serializable getUserByEmail(String email) {
        throw new UnsupportedOperationException();
    }

    @Override
    public ClassAccessor getSelfRegisteredUserClassAccessor() {
        return JavaClassAccessor.getClassAccessor(User.class);
    }

    @Override
    public String getUserPrettyName(Serializable user) {
        return user.toString();
    }

    //--------------------------------------------------------------------------
    // User workflow
    //--------------------------------------------------------------------------

    @Override
    public void verifyUser(Serializable user) {
        throw new UnsupportedOperationException();
    }

    //--------------------------------------------------------------------------
    // User password management
    //--------------------------------------------------------------------------

    @Override
    public void changePassword(Serializable user, String oldPassword, String newPassword) {
        throw new UnsupportedOperationException();
    }

    @Override
    public String generateOneTimeToken(Serializable user) {
        throw new UnsupportedOperationException();
    }

    @Override
    public String saveSelfRegisteredUser(Object user) {
        throw new UnsupportedOperationException();
    }

    protected void setup(HashService hashService, HashFormat hashFormat) {
        PortofinoPasswordService passwordService = new PortofinoPasswordService();
        passwordService.setHashService(hashService);
        passwordService.setHashFormat(hashFormat);
        PasswordMatcher passwordMatcher = new PasswordMatcher();
        passwordMatcher.setPasswordService(passwordService);
        setCredentialsMatcher(passwordMatcher);
        this.passwordService = passwordService;
        this.legacyHashing = false;
    }
}
