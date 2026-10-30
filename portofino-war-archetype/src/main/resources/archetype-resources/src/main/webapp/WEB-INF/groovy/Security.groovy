import com.manydesigns.elements.util.RandomUtil
import com.manydesigns.portofino.logic.SecurityLogic
import com.manydesigns.portofino.shiro.AbstractPortofinoRealm
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.apache.shiro.authc.*

/**
 * Initial security of the application: a single administrator, "admin", until real users are configured (e.g. with
 * the application wizard, which replaces this file).
 *
 * The password of the administrator is configured with the security.admin.password property in
 * portofino.properties, as an Argon2id hash. If it's not configured, a random password is generated at every start
 * and written to the log, with the line to add to portofino.properties to keep it.
 */
class Security extends AbstractPortofinoRealm {

    private static final Logger logger = LoggerFactory.getLogger(Security.class);

    private static final String ADMIN_LOGIN = "admin";
    public static final String ADMIN_PASSWORD_PROPERTY = "security.admin.password";

    private String adminPasswordHash;

    Security() {
        setupPasswordHashing();
    }

    //--------------------------------------------------------------------------
    // Authentication
    //--------------------------------------------------------------------------

    @Override
    protected AuthenticationInfo doGetAuthenticationInfo(AuthenticationToken token) {
        return loadAuthenticationInfo(token);
    }

    AuthenticationInfo loadAuthenticationInfo(UsernamePasswordToken usernamePasswordToken) {
        String userName = usernamePasswordToken.username;
        String password = new String(usernamePasswordToken.password);

        if (ADMIN_LOGIN.equals(userName) && passwordService.passwordsMatch(password, getAdminPasswordHash())) {
            //The password has been verified: return it as credentials
            return new SimpleAuthenticationInfo(userName, password.toCharArray(), getName());
        } else {
            throw new AuthenticationException("Login failed");
        }
    }

    protected synchronized String getAdminPasswordHash() {
        if (adminPasswordHash == null) {
            //Argon2 hashes contain commas, on which Portofino splits configuration values
            String[] parts = portofinoConfiguration?.getStringArray(ADMIN_PASSWORD_PROPERTY);
            String configured = parts ? parts.join(",") : null;
            if (configured != null && configured.startsWith("\$shiro2\$")) {
                adminPasswordHash = configured;
            } else {
                if (configured != null) {
                    logger.error("{} must be an Argon2id hash, not a password: ignored", ADMIN_PASSWORD_PROPERTY);
                }
                String generated = RandomUtil.createRandomId(16);
                adminPasswordHash = encryptPassword(generated);
                logger.warn("No {} configured: the password of the '{}' user is {} until the application is " +
                            "restarted. To keep it, add this line to portofino.properties:\n{} = {}",
                            ADMIN_PASSWORD_PROPERTY, ADMIN_LOGIN, generated, ADMIN_PASSWORD_PROPERTY,
                            adminPasswordHash);
            }
        }
        return adminPasswordHash;
    }

    //--------------------------------------------------------------------------
    // Authorization
    //--------------------------------------------------------------------------

    @Override
    protected Collection<String> loadAuthorizationInfo(Serializable principal) {
        if (ADMIN_LOGIN.equals(principal)) {
            return [ SecurityLogic.getAdministratorsGroup(portofinoConfiguration) ]
        } else {
            return []
        }
    }

    //--------------------------------------------------------------------------
    // Users CRUD
    //--------------------------------------------------------------------------

    Map<Serializable, String> getUsers() {
        def result = new LinkedHashMap();
        result.put(ADMIN_LOGIN, ADMIN_LOGIN);
        return result;
    }

    @Override
    String getUserPrettyName(Serializable user) {
        user
    }

    Serializable getUserId(Serializable user) {
        user
    }

    @Override
    public Serializable getUserById(String username) {
        username
    }

}
