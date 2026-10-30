import com.manydesigns.elements.ElementsThreadLocals
import com.manydesigns.elements.reflection.ClassAccessor
import com.manydesigns.elements.util.RandomUtil
import com.manydesigns.mail.stripes.SendMailAction
import com.manydesigns.portofino.di.Inject
import com.manydesigns.portofino.model.database.Database
import com.manydesigns.portofino.model.database.DatabaseLogic
import com.manydesigns.portofino.model.database.Table
import com.manydesigns.portofino.modules.DatabaseModule
import com.manydesigns.portofino.persistence.Persistence
import com.manydesigns.portofino.reflection.TableAccessor
import com.manydesigns.portofino.shiro.AbstractPortofinoRealm
import com.manydesigns.portofino.shiro.ExistingUserException
import com.manydesigns.portofino.shiro.LegacyPasswordHash
import com.manydesigns.portofino.shiro.OneTimeTokens
import com.manydesigns.portofino.shiro.PasswordResetToken
import com.manydesigns.portofino.shiro.SignUpToken
import com.manydesigns.portofino.shiro.google.GoogleToken
import org.hibernate.Criteria
import org.hibernate.Session
import org.hibernate.criterion.Restrictions
import org.hibernate.exception.ConstraintViolationException
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.apache.shiro.authc.*
import com.manydesigns.portofino.logic.SecurityLogic

class Security extends AbstractPortofinoRealm {

    public static final String ADMIN_GROUP_NAME = "admin";
    public static final String PROJECT_MANAGER_GROUP_NAME = "project-manager";

    private static final Logger logger = LoggerFactory.getLogger(Security.class);

    Security() {
        //New passwords are hashed with Argon2id. Existing SHA-512 hashes (and the SHA-1 hash of the initial admin
        //user) are verified and replaced with Argon2id hashes at the next login.
        setupPasswordHashing(
                new LegacyPasswordHash("SHA-512", LegacyPasswordHash.Encoding.HEX),
                new LegacyPasswordHash("SHA-1", LegacyPasswordHash.Encoding.HEX))
    }

    @Inject(DatabaseModule.PERSISTENCE)
    Persistence persistence;

    //--------------------------------------------------------------------------
    // Authentication
    //--------------------------------------------------------------------------

    @Override
    protected AuthenticationInfo doGetAuthenticationInfo(AuthenticationToken token) {
        return loadAuthenticationInfo(token);
    }

    public AuthenticationInfo loadAuthenticationInfo(UsernamePasswordToken usernamePasswordToken) {
        String login = usernamePasswordToken.username;
        String plainTextPassword;
        if (usernamePasswordToken.password == null) {
            plainTextPassword = "";
        } else {
            plainTextPassword = new String(usernamePasswordToken.password);
        }

        Session session = persistence.getSession("tt");

        Criteria criteria = session.createCriteria("users");
        criteria.add(Restrictions.eq("email", login).ignoreCase());

        Serializable principal = (Serializable) criteria.uniqueResult();

        if (principal == null) {
            throw new UnknownAccountException("Unknown user");
        } else if (!passwordService.passwordsMatch(plainTextPassword, principal.password)) {
            throw new IncorrectCredentialsException("Wrong password");
        } else if (principal.validated == null) {
            throw new DisabledAccountException("User not validated");
        } else {
            String upgradedHash = getUpgradedPasswordHash(plainTextPassword, principal.password);
            if (upgradedHash != null) {
                logger.info("Upgrading the password hash of user {}", principal.id);
                principal.password = upgradedHash;
            }
            logger.debug("Updating access fields.");
            updateAccess(principal, new Date());
            session.update("users", (Object)principal);
            session.getTransaction().commit();
        }

        //The password has been verified above: return it as credentials
        SimpleAuthenticationInfo info =
                new SimpleAuthenticationInfo(
                        cleanUser(principal), plainTextPassword.toCharArray(), getName());
        return info;
    }

    AuthenticationInfo loadAuthenticationInfo(GoogleToken googleToken) {
        boolean checkDomain = portofinoConfiguration.getProperty("google.check.domain")
        String domain = portofinoConfiguration.getProperty("google.domain")
        boolean createUserIfNotExists = portofinoConfiguration.getProperty("google.create.user.if.not.exists")

        if (checkDomain) {
            if (!googleToken.getHd().equals(domain)) {
                logger.warn("Current google account '{}' is not in the domain '{}'", googleToken.email, domain)
                throw new AuthenticationException("Login failed")
            }
        }

        Session session = persistence.getSession("tt");
        Criteria criteria = session.createCriteria("users");
        criteria.add(Restrictions.eq("email", googleToken.email));

        List result = criteria.list()

        if (result.size() == 1) {
            def user = cleanUser(result[0])
            return new SimpleAuthenticationInfo(user, "", name)
        } else {
            if (createUserIfNotExists) {
                Map persistentUser = new HashMap()
                persistentUser["email"] = googleToken.getPrincipal()
                persistentUser["first_name"] = googleToken.getGiven_name()
                persistentUser["last_name"] = googleToken.getFamily_name()
                persistentUser["registration"] = new Date()
                persistentUser["registration_ip"] = "localhost"
                persistentUser["admin"] = false
                persistentUser["project_manager"] = false

                def tx = session.transaction;
                if (!tx.isActive())
                    tx.begin()

                try {
                    session.save("users", (Object) persistentUser)
                } catch (ConstraintViolationException e) {
                    throw new ExistingUserException(e);
                }
                tx.commit()
                return new SimpleAuthenticationInfo(persistentUser, "", name)
            } else {
                throw new IncorrectCredentialsException("Login failed");
            }
        }
    }

    public AuthenticationInfo loadAuthenticationInfo(
            PasswordResetToken passwordResetToken) {
        String token = passwordResetToken.token;
        String newPassword = passwordResetToken.newPassword;

        String encryptedPassword = encryptPassword(newPassword);
        Session session = persistence.getSession("tt");
        Criteria criteria = session.createCriteria("users");
        criteria.add(Restrictions.eq("token", token));

        Serializable principal = (Serializable) criteria.uniqueResult();

        if (principal == null) {
            throw new IncorrectCredentialsException();
        } else {
            logger.debug("Updating fields.");
            updateAccess(principal, new Date());
            principal.token = null;
            if (principal.validated == null) {
                principal.validated = new Date();
            }
            principal.password = encryptedPassword;
            session.update("users", (Object)principal);
            session.getTransaction().commit();
        }

        SimpleAuthenticationInfo info =
                new SimpleAuthenticationInfo(
                        cleanUser(principal), token, getName());
        return info;
    }

    public AuthenticationInfo loadAuthenticationInfo(
            SignUpToken signUpToken) {
        String token = signUpToken.token;

        Session session = persistence.getSession("tt");
        Criteria criteria = session.createCriteria("users");
        criteria.add(Restrictions.eq("token", token));

        Serializable principal = (Serializable)criteria.uniqueResult();

        if (principal == null) {
            throw new IncorrectCredentialsException();
        } else {
            logger.debug("Updating fields.");
            Date now = new Date();
            updateAccess(principal, now);
            principal.token = null;
            principal.validated = now;
            session.update("users", (Object)principal);
            session.getTransaction().commit();
        }

        SimpleAuthenticationInfo info =
                new SimpleAuthenticationInfo(
                        cleanUser(principal), token, getName());
        return info;
    }

    private void updateAccess(Object principal, Date now) {
        def request = ElementsThreadLocals.getHttpServletRequest();
        principal.last_access = now;
        principal.last_access_ip = request.getRemoteAddr();
    }

    protected Map cleanUser(user) {
        Map cleanUser = new HashMap()
        user.each { k, v ->
            if (v instanceof List || v instanceof Map) {
                logger.debug("Skipping {}", k)
            } else {
                cleanUser.put(k, v)
            }
        }
        cleanUser
    }


    @Override
    boolean supports(AuthenticationToken token) {
        token instanceof PasswordResetToken || token instanceof SignUpToken || token instanceof GoogleToken || super.supports(token)
    }

    //--------------------------------------------------------------------------
    // Authorization
    //--------------------------------------------------------------------------

    @Override
    protected Collection<String> loadAuthorizationInfo(Serializable principal) {
        List<String> result = new ArrayList<String>()
        if (principal.admin) {
            result.add(ADMIN_GROUP_NAME);
            result.add(SecurityLogic.getAdministratorsGroup(portofinoConfiguration));
        }
        if (principal.project_manager) {
            result.add(PROJECT_MANAGER_GROUP_NAME);
        }
        return result;
    }

    protected boolean isLocalUser() {
        String remoteIp = ElementsThreadLocals.getHttpServletRequest().getRemoteAddr();
        InetAddress clientAddr = InetAddress.getByName(remoteIp);
        return SendMailAction.isLocalIPAddress(clientAddr)
    }


    //--------------------------------------------------------------------------
    // Users crud
    //--------------------------------------------------------------------------

    @Override
    Map<Serializable, String> getUsers() {
        Session session = persistence.getSession("tt");
        Criteria criteria = session.createCriteria("users");
        List users = criteria.list();

        Map result = new HashMap();
        for (Serializable user : users) {
            long id = user.id;
            String prettyName = getUserPrettyName(user);
            result.put(id, prettyName);
        }

        return result;
    }

    @Override
    Set<String> getGroups() {
        Set<String> result = super.getGroups();
        result.add(ADMIN_GROUP_NAME);
        result.add(PROJECT_MANAGER_GROUP_NAME);
        return result;
    }

    @Override
    Serializable getUserById(String encodedUserId) {
        Session session = persistence.getSession("tt");
        return (Serializable) session.get("users", Long.parseLong(encodedUserId));
    }

    @Override
    Serializable getUserByEmail(String email) {
        Session session = persistence.getSession("tt");
        def criteria = session.createCriteria("users");
        criteria.add(Restrictions.eq("email", email).ignoreCase());
        return (Serializable) criteria.uniqueResult();
    }

    @Override
    String getUserPrettyName(Serializable user) {
        return "${user.first_name} ${user.last_name}";
    }

    @Override
    Serializable getUserId(Serializable user) {
        return user.id
    }

    @Override
    ClassAccessor getSelfRegisteredUserClassAccessor() {
        Database database = DatabaseLogic.findDatabaseByName(persistence.model, "tt");
        Table table = DatabaseLogic.findTableByEntityName(database, "users");
        return new TableAccessor(table);
    }

    @Override
    String saveSelfRegisteredUser(Object principal) {
        Session session = persistence.getSession("tt");
        logger.debug("Check if user already registered. Email: {}", principal.email);
        Criteria criteria = session.createCriteria("users");
        criteria.add(Restrictions.eq("email", principal.email));
        Object user2 = criteria.uniqueResult();
        if (user2 != null) {
            throw new ExistingUserException(principal.email);
        }

        logger.debug("Marking registration ip and date");
        String token = OneTimeTokens.newSignUpToken();
        def now = new Date()
        principal.password = encryptPassword(principal.password);
        principal.token = token;
        principal.registration = now;
        def request = ElementsThreadLocals.getHttpServletRequest();
        principal.registration_ip = request.getRemoteAddr();
        principal.admin = false;
        principal.project_manager = false;

        session.save("users", (Object)principal);
        session.getTransaction().commit();

        return token;

    }

    @Override
    void changePassword(Serializable user, String oldPassword, String newPassword) {
        //Salted hashes cannot be compared in a query: load the user and verify the old password
        def session = persistence.getSession("tt");
        def persistentUser = session.get("users", user.id);
        if (persistentUser == null || !passwordService.passwordsMatch(oldPassword, persistentUser.password)) {
            throw new IncorrectCredentialsException("Password not changed");
        }
        persistentUser.password = encryptPassword(newPassword);
        session.update("users", (Object)persistentUser);
        session.getTransaction().commit();
    }

    @Override
    String generateOneTimeToken(Serializable principal) {
        Session session = persistence.getSession("tt");
        String token = OneTimeTokens.newPasswordResetToken();
        principal.token = token;
        session.save("users", (Object)principal);
        session.getTransaction().commit();

        return token;
    }


}
