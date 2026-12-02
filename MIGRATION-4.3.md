# Migrating to Portofino 4.3 #

Portofino 4.3 is a maintenance release focused on security: it removes end-of-life libraries with known
vulnerabilities that have no fixed version (Commons Configuration 1.x, Commons Lang 2, Ehcache 2) and upgrades the
other dependencies. With 4.3.0 the runtime classpath has no known vulnerabilities (OSV database, October 2026).

Most applications only need to change some imports. This guide lists every incompatible change from 4.2.13, how to
find the affected code in an application and how to fix it.

Requirements are unchanged: Java 17 and a Jakarta EE 10 servlet container (e.g. Tomcat 10.1).

## Quick checklist ##

1. Update `portofino.version` in the application's pom.xml to 4.3.0.
2. Search the application (Java, Groovy, JSP, tag files) for the old packages and fix them as described below:

        grep -rnE "org\.apache\.commons\.(configuration|lang)\.|net\.sf\.ehcache|EHCACHE_MANAGER|javax\.validation" src/

3. If the application has custom OGNL `MemberAccess`/`TypeConverter` implementations, or uses commons-fileupload
   directly, see the corresponding sections.
4. Make sure `jcl-over-slf4j` is still among the application's dependencies (it is in the archetype).
5. Start the application and open every page at least once: Groovy page actions and JSPs are compiled when they are
   first used, so a missed import only shows up at that point.

## Commons Configuration 1.x -> Commons Configuration 2 ##

The configuration (`portofino.properties`, `portofino-local.properties`, `elements.properties`, the module
configurations injected with `@Inject(BaseModule.PORTOFINO_CONFIGURATION)`, etc.) is now an
`org.apache.commons.configuration2.Configuration`.

The methods applications normally use (`getString`, `getBoolean`, `getInt`, `getStringArray`, `getList`,
`containsKey`, `getKeys`, `setProperty`, ...) have the same names and behaviour, so in most cases only the imports
change. Groovy code that doesn't declare the type (`def configuration = ...`) keeps working unchanged.

### Package changes ###

| 4.2 | 4.3 |
|-----|-----|
| `org.apache.commons.configuration.Configuration` | `org.apache.commons.configuration2.Configuration` |
| `org.apache.commons.configuration.CompositeConfiguration` | `org.apache.commons.configuration2.CompositeConfiguration` |
| `org.apache.commons.configuration.PropertiesConfiguration` | `com.manydesigns.elements.configuration.FilePropertiesConfiguration` (see below) |
| `org.apache.commons.configuration.ConfigurationException` | `org.apache.commons.configuration2.ex.ConfigurationException` |
| `org.apache.commons.configuration.ConversionException` | `org.apache.commons.configuration2.ex.ConversionException` |
| `org.apache.commons.configuration.FileConfiguration` | removed, use `FilePropertiesConfiguration` |
| `org.apache.commons.configuration.reloading.FileChangedReloadingStrategy` | removed, use `FilePropertiesConfiguration.setAutoReload(true)` |
| `org.apache.commons.configuration.interpol.ConfigurationInterpolator` | `org.apache.commons.configuration2.interpol.ConfigurationInterpolator` |

Note that a wildcard import `org.apache.commons.configuration2.*` does not include `ConfigurationException` any
more, which moved to the `ex` subpackage.

### Loading and saving configuration files ###

Commons Configuration 2 no longer has file-based configurations that can save themselves. Portofino provides
`com.manydesigns.elements.configuration.FilePropertiesConfiguration`, a `PropertiesConfiguration` bound to its file:

```java
// 4.2
PropertiesConfiguration configuration = new PropertiesConfiguration(file);
configuration.setProperty("key", "value");
configuration.save();

// 4.3
FilePropertiesConfiguration configuration = new FilePropertiesConfiguration(file);
configuration.setProperty("key", "value");
configuration.save();
```

It keeps the defaults of Commons Configuration 1.x, so existing files are read in the same way:

- values are split into lists on commas (`list = a, b, c`; `\,` escapes a comma);
- files are read and written as ISO-8859-1, with `\uXXXX` escapes for other characters;
- a missing file gives an empty configuration, and `save()` creates it.

The constructors accept a `File`, a `URL` or a file name, which is also searched in the classpath.

`CommonsConfigurationUtils.save(configuration)` still saves the Portofino configuration; when a
`portofino-local.properties` is present, changes are saved to it only, as before.
`CommonsConfigurationUtils.getWritableFileConfiguration()` now returns a `FilePropertiesConfiguration` instead of a
`FileConfiguration`.

Files saved by 4.3 may escape backslashes differently from 4.2 (e.g. `x\\, y` instead of `x\, y`); the values read
back are the same.

### Composite configurations ###

To combine configurations with the same comma-splitting behaviour, create the composite with
`CommonsConfigurationUtils.newCompositeConfiguration()` instead of `new CompositeConfiguration()`.

### Variables (`${...}`) ###

Interpolation works as before (`${other.key}`, `${sys:...}`, `${env:...}`, `${serverInfo:realPath}` in
`portofino.properties`), but Commons Configuration 2 has no global lookups:

- `ConfigurationInterpolator.registerGlobalLookup(prefix, lookup)` no longer exists. Register lookups on each
  configuration with `CommonsConfigurationUtils.registerLookup(configuration, prefix, lookup)`, which also handles
  the children of a composite configuration.
- `PortofinoListener.setupCommonsConfiguration()` is now `setupCommonsConfiguration(Configuration)` and is called
  on the loaded configuration. Override it to add custom lookups.
- `BeanLookup` now implements `org.apache.commons.configuration2.interpol.Lookup` instead of extending Commons Lang's
  `StrLookup`.

Commons Configuration 2 disables the `script`, `dns` and `url` lookups by default, so configuration files cannot
run scripts or open network connections through variables.

### Reloading ###

Resource bundles (`portofino-messages*.properties`) are still reloaded automatically when they change. To get the
same behaviour on another configuration, replace `FileChangedReloadingStrategy` with
`FilePropertiesConfiguration.setAutoReload(true)` (or `setAutoReload(delayInMillis)`).

### Logging ###

Like 1.x, Commons Configuration 2 logs through the commons-logging API. Portofino excludes commons-logging, so the
application must provide `org.slf4j:jcl-over-slf4j`, as the archetype already does. Without it, the application fails
at startup with `NoClassDefFoundError: org/apache/commons/logging/Log`.

## Commons Lang 2 -> Commons Lang 3 and Commons Text ##

Commons Lang 2 is no longer on the classpath. Replace `org.apache.commons.lang.` with `org.apache.commons.lang3.`
(classes such as `StringUtils`, `ArrayUtils`, `ObjectUtils`, `BooleanUtils`, `ExceptionUtils`, `ToStringBuilder`,
`StopWatch`, `FastDateFormat`, `SerializationUtils` have the same names and methods) with these exceptions:

| 4.2 (Commons Lang 2) | 4.3 |
|----------------------|-----|
| `org.apache.commons.lang.StringEscapeUtils` | `org.apache.commons.text.StringEscapeUtils` |
| `StringEscapeUtils.escapeHtml(s)` | `StringEscapeUtils.escapeHtml4(s)` |
| `StringEscapeUtils.unescapeHtml(s)` | `StringEscapeUtils.unescapeHtml4(s)` |
| `StringEscapeUtils.escapeJavaScript(s)` | `StringEscapeUtils.escapeEcmaScript(s)` |
| `StringEscapeUtils.escapeXml(s)` | `StringEscapeUtils.escapeXml10(s)` (non-ASCII characters are no longer turned into entities; pages are UTF-8) |
| `StringEscapeUtils.escapeSql(s)` | removed: use query parameters |
| `org.apache.commons.lang.text.StrSubstitutor` | `org.apache.commons.text.StringSubstitutor` |
| `org.apache.commons.lang.text.StrLookup` | `org.apache.commons.text.lookup.StringLookup`, or `org.apache.commons.configuration2.interpol.Lookup` for configuration variables |
| `org.apache.commons.lang.text.StrTokenizer` | `org.apache.commons.text.StringTokenizer` |
| `org.apache.commons.lang.RandomStringUtils` | `RandomStringUtils.secure()` (Commons Lang 3), or `RandomUtil.createRandomId()` |

Pay attention to the `StringEscapeUtils` methods in JSPs and Groovy code: they protect pages from cross-site
scripting, and a wrong replacement compiles but may leave a page unescaped. In JSPs, also update the page directives
(`<%@ page import="org.apache.commons.lang.StringUtils" %>`) and `jsp:useBean` types (e.g. the
`org.apache.commons.lang.time.StopWatch` in `theme/footer.jsp`).

The `elements` tag library functions (`abbreviate`, `abbreviateMiddle`) and the configuration functions now refer to
the new classes; JSPs using them through the taglib don't need changes.

## Ehcache removed ##

Ehcache 2 is end-of-life and its jar contains old, vulnerable copies of Jetty and Jackson. Portofino didn't use it:
it only created a cache manager for applications.

- The servlet context attribute `portofino.ehcache.manager` (`PageactionsModule.EHCACHE_MANAGER`) no longer exists.
- `ehcache.xml` was removed from the archetype.

Applications that used it must declare their own cache library (e.g. Caffeine or Ehcache 3) and create the cache in
their own module or startup code.

## Hibernate Validator removed ##

`portofino-jersey` declared hibernate-validator 5.0.1, which implements the old `javax.validation` API and was never
used by Jersey 3. It was removed together with `javax.validation:validation-api`. Applications that use Bean
Validation must declare a Jakarta implementation (hibernate-validator 8 or later) and, for REST resources,
`org.glassfish.jersey.ext:jersey-bean-validation`.

## OpenID removed ##

The `portofino-openid` module was removed. It implemented OpenID 2.0, a protocol that is obsolete and no longer
offered by the major providers, through openid4java (unmaintained), and it shipped old JavaScript libraries
(jQuery 1.2.6, Prototype, MooTools) under `/m/openid/`.

- Remove the `portofino-openid` dependency from the application's pom.xml.
- Remove the `openid.css` and `openid-form.css` links from `theme/head.jsp` (they were in the archetype).
- Remove `module.openid.migration.version` from `portofino.properties`.
- Delete the pages that use `OpenIdLoginAction` and the code that handles `OpenIDToken` in `Security.groovy`:

        grep -rnE "openid|OpenId|OpenID" src/

For single sign-on, use an OpenID Connect provider (e.g. through a Shiro realm or a library such as pac4j), or the
Google login of `portofino-google`.

## OGNL 3.4 ##

OGNL was upgraded from 3.2 to 3.4. Expressions (guards, `%{...}` formats, `@Guard(test = ...)`, etc.) work as
before. Only custom extensions of OGNL are affected:

- `ognl.MemberAccess` and `ognl.TypeConverter` methods now take an `OgnlContext` instead of a `Map`
  (`setup`, `restore`, `isAccessible`, `convertValue`).
- `Ognl.getValue(tree, Map, root)` was removed; use an `OgnlContext` (e.g. `ElementsThreadLocals.getOgnlContext()`).
  `OgnlUtils.getValueQuietly()` still accepts a plain `Map`.
- OGNL expressions can no longer access classes that run code or access the system: Groovy's shell and runtime,
  `javax.script`, JNDI, JMX, RMI, reflection and `java.lang.invoke`, `java.nio.file`, `java.net` (except
  `URLEncoder`/`URLDecoder`), file streams, `Thread`, `Class` (except `getName`, `getSimpleName`, type checks) and
  `System` (except `currentTimeMillis`, `nanoTime`, `lineSeparator`). An expression using them evaluates to `null`
  and logs `Denied access to ... from an OGNL expression`; move that logic to Java/Groovy code and expose the
  result as a property. Expressions reading application data, dates, strings, numbers and collections are not
  affected. To evaluate expressions outside of a request, create the context with `OgnlUtils.createContext(root)`.
- Never concatenate request or database data to an `OgnlTextFormat`/`OgnlSqlFormat` template: a `%{...}` in it
  would be evaluated. Pass data as properties of the root object, or escape URLs with `OgnlTextFormat.escapeUrl()`.

## Commons FileUpload 2.0.0-M5 ##

Only relevant for code using commons-fileupload directly: `setSizeMax()` and `setFileSizeMax()` were renamed to
`setMaxSize()` and `setMaxFileSize()`.

## Other changes ##

- `RandomUtil.createRandomId()` now uses `SecureRandom`. The ids keep the same length and alphabet, but they can no
  longer be predicted, which matters because the `Security.groovy` templates use them as password reset and
  registration tokens. Applications with their own token generation should use `SecureRandom` too.
- Multipart requests (file uploads) with more than 1000 parts (form fields and files) are rejected, to protect
  against denial of service with requests made of many small parts. Forms with more fields can raise the limit with
  the `FileUpload.MaximumPartCount` context parameter in `web.xml` (`-1` disables it), like Stripes'
  `FileUpload.MaximumPostSize`. The temporary files of rejected uploads are now deleted. The names of the temporary
  files no longer contain the name of the uploaded file, which comes from the client.
- `commons-logging` is no longer a dependency of `portofino-pageactions`, `portofino-database` and `portofino-s3`:
  the commons-logging API is provided by `jcl-over-slf4j`, which the application must declare (see the checklist).
- After login, Shiro 2.2 replaces the session with a new one (session fixation protection), keeping its attributes.
  Code that stores the session id or the `HttpSession` object across the login must get it again.
- `portofino-base` declares the Jakarta JSTL API (`jakarta.servlet.jsp.jstl-api`), which the GlassFish JSTL
  implementation doesn't bring transitively.

## Security changes ##

4.3.0 (and 4.2.14) fix several vulnerabilities. Most fixes need no changes in applications,
except for the following.

- **Copied theme files.** Applications created from the archetype have their own `theme/header.jsp`: apply the same
  changes as the archetype (escape the user's display name with `<c:out value="<%= prettyName %>"/>` and the action
  path in the `javascript:` links with `Util.escapeJavaScript`/`mde:escapeJavaScript` and `Util.escapeHtml`/
  `mde:escapeHtml`). Check custom JSPs for request data written without escaping, especially in JavaScript strings
  and in `onclick`/`href="javascript:..."` attributes.
- **Links sent by email.** Set `app.url` in `portofino.properties` to the public URL of the application, including
  the context path (e.g. `https://app.example.com/myapp`), or list the allowed host names in `portofino.hostnames`.
  Password reset and sign up links are no longer built from the Host header of the request.
- **CSRF.** Requests coming from other sites to event handlers annotated with `@Button`/`@Buttons` are rejected with
  403. Links in emails or other sites must not point to button events (e.g. `?delete`); regular page links and
  the password reset/sign up confirmation links are not affected. Event handlers that modify data should be
  annotated with `@Button`. The check can be disabled with `csrf.protection.enabled=false`.
- **Security headers.** All responses have `X-Content-Type-Options`, `X-Frame-Options: SAMEORIGIN`,
  `Content-Security-Policy: frame-ancestors 'self'; object-src 'none'; base-uri 'self'`, `Referrer-Policy` and, over
  HTTPS, `Strict-Transport-Security`. An application that must be embedded in frames of other sites can redeclare
  the `PortofinoSecurityHeadersFilter` filter in `web.xml` with empty `X-Frame-Options` and
  `Content-Security-Policy` init-params.
- **JSON Web Tokens.** Only data classes can be deserialized from the principal of a token. Applications with a
  custom principal class outside `com.manydesigns` must add its package to `jwt.principal.serialization.filter`
  (an `ObjectInputFilter` pattern; see `AbstractPortofinoRealm.DEFAULT_JWT_PRINCIPAL_SERIALIZATION_FILTER`).
  Configure `jwt.secret` with a random value: without it, a new secret is generated at every start.
- **Return URLs.** `returnUrl` values starting with `//` or containing backslashes are ignored.
- **Popups.** `popupCloseCallback` only accepts a JavaScript function name.
- **Path parameters** (`;name=value` in the URL) are removed from `ActionBeanContext.getActionPath()`.

## Audit log ##

4.3.0 adds an audit log of security events and user actions, for accountability (GDPR art. 5(2), 32) and incident
handling (NIS2 art. 21). Events are passed to an `AuditSink`, which decides what to record and where.

The default sink, `LoggerAuditSink`, writes each event as a line of JSON, with all its fields and details
(including values), to the `portofino.audit` logger at INFO level. Without logging configuration the events go to
the application log; send them to a dedicated file or to a SIEM, with a defined retention, e.g. with Logback (see
`demo-tt/src/main/resources/logback.xml`):

```xml
<appender name="AUDIT" class="ch.qos.logback.core.rolling.RollingFileAppender">
    <file>${catalina.base:-.}/logs/myapp-audit.log</file>
    <rollingPolicy class="ch.qos.logback.core.rolling.TimeBasedRollingPolicy">
        <fileNamePattern>${catalina.base:-.}/logs/myapp-audit.%d{yyyy-MM-dd}.log</fileNamePattern>
        <maxHistory>365</maxHistory>
    </rollingPolicy>
    <encoder><pattern>%msg%n</pattern></encoder>
</appender>
<logger name="portofino.audit" additivity="false" level="INFO">
    <appender-ref ref="AUDIT"/>
</logger>
```

Example of event:

```json
{"timestamp":"2026-10-30T10:15:30.123Z","category":"security","action":"login","outcome":"FAILURE","user":"ada","remoteAddress":"10.0.0.5","method":"POST","uri":"/myapp/login","details":{"authentication":"UsernamePasswordToken","reason":"IncorrectCredentialsException","rememberMe":false}}
```

Recorded events:

| Category | Action | When |
|----------|--------|------|
| `security` | `login` | Login (any method: form, HTTP basic, Google, ...), successful or failed. Successful JSON Web Token authentications, which happen at every API request, are not recorded. |
| `security` | `logout` | Logout. |
| `security` | `password.reset.request` | Password reset requested (with the email address; outcome FAILURE for unknown addresses). |
| `security` | `password.reset` | Password reset with the token received by email. |
| `security` | `password.change` | Password changed by the user. |
| `security` | `signup`, `signup.confirm` | Self registration and its confirmation. |
| `action` | event name (e.g. `save`, `update`, `delete`, `bulkDelete`, `updatePagePermissions`) | Execution of any event bound to a button (`@Button`): the user, the page and the outcome (SUCCESS, FAILURE, DENIED). Request parameters are not recorded. |
| `denied` | `forbidden` | Access denied to an authenticated user. |
| `denied` | `cross-site.request` | Cross-site request rejected (CSRF). |
| `denied` | `multipart.too-many-parts` | Upload rejected for too many parts. |
| `data` | `insert`, `update`, `delete` | Changes to persistent data made through Hibernate (CRUD pages, Groovy code, REST API), recorded after commit. Target: entity name; key: identifier; details: the database name and, for insert and delete, `values` (the property values), for update, `changes` (old and new value of each modified property). Changes flushed to the database but rolled back have outcome FAILURE. |
| `access` | `read`, `search` or the event name (e.g. `downloadBlob`, `jsonReadData`) | Read access to the pages and REST resources annotated with `@LogAccesses` (or to all pages, with `audit.access.all=true`). For CRUD pages: the key of the object read, or the search criteria (`searchString`), the number of results and the keys of the objects found (at most 100). The values read are not recorded. |

Recording read access is opt-in: annotate with `@LogAccesses` the page actions (the `action.groovy` class, or
single handlers) that show personal data, especially special categories (GDPR art. 9) or data that must be
traceable; `@LogAccesses(false)` excludes a handler, e.g. images. Other actions can describe what they read by
implementing `com.manydesigns.portofino.audit.AccessAuditable`.

Notes on `data` events:

- associations are recorded as the identifier of the associated object, collections are not recorded, binary values
  and LOBs are replaced by their size or type;
- the values of properties named like passwords, secrets and tokens are replaced with `***`;
- changes made with HQL/SQL statements (`executeUpdate`, native queries) are not recorded: record them explicitly
  with `AuditLog.event(...)` where needed;
- the events contain the personal data being changed: protect the audit log accordingly, or filter the values in a
  custom sink.

The user is the identifier returned by the realm (`PortofinoRealm.getUserId`). Behind a reverse proxy, configure
Tomcat's `RemoteIpValve` so that `remoteAddress` is the client's address.

Configuration (`portofino.properties`):

- `audit.enabled`: `false` disables the audit log (default `true`);
- `audit.sink.class`: the class of a custom sink, with a public no-argument constructor;
- `audit.access.all`: `true` records the read access to all pages, not only those annotated with `@LogAccesses`
  (default `false`);
- `audit.data.enabled`: `false` disables the `data` events (default `true`);
- `audit.data.excluded.entities`: regular expression of the names of the entities whose changes are not recorded
  (e.g. log or session tables);
- `audit.data.masked.properties`: regular expression of the names of the properties whose values are replaced with
  `***` (default `(?i).*(password|passwd|pwd|secret|token).*`).

A custom sink implements `com.manydesigns.portofino.audit.AuditSink` (it must be thread safe and fast, or write
asynchronously). To change only which events or fields are written, extend `LoggerAuditSink` and override
`accept(AuditEvent)` or `toMap(AuditEvent)`, e.g. to keep only security events or to mask some details:

```java
public class MyAuditSink extends LoggerAuditSink {
    @Override
    protected boolean accept(AuditEvent event) {
        return !AuditEvent.ACTION.equals(event.getCategory());
    }

    @Override
    protected Map<String, Object> toMap(AuditEvent event) {
        Map<String, Object> map = super.toMap(event);
        map.remove("remoteAddress");
        return map;
    }
}
```

A sink can also be set from code with `AuditLog.setSink(...)` (e.g. to combine several sinks). Applications record
their own events with:

```java
AuditLog.event(AuditEvent.ACTION, "invoice.approve").setTarget("invoices").setKey(id).detail("amount", amount).record();
```

Events must never contain passwords or tokens.

## Limits on login attempts ##

4.3.0 can limit the attempts of login, password reset requests and password changes, against brute force,
credential stuffing and password spraying attacks and against email flooding. It is **disabled by default**;
enable it in `portofino.properties` (demo-tt does):

```properties
login.throttling.enabled = true
```

The default implementation, `InMemoryLoginAttemptLimiter`, blocks temporarily, never permanently (so that an
attacker cannot lock users out of their accounts):

| Operation | Counted by | Limit | Block |
|-----------|------------|-------|-------|
| Login (form, REST login, HTTP basic) | user and address | 5 failures in 15 minutes | 15 minutes, doubled at each new block up to 24 hours; reset by a successful login |
| Login | user, from any address | 20 failures in 15 minutes | 15 minutes |
| Login | address, for any user | 100 failures in 15 minutes | 15 minutes |
| Password reset request | email | 3 requests in 1 hour | 1 hour |
| Password reset request | address | 20 requests in 1 hour | 1 hour |
| Password change | user | 5 wrong current passwords in 15 minutes | 15 minutes |

While blocked, logins fail with `ExcessiveAttemptsException` (also while the password is right) and the user sees
"Too many attempts. Please try again later."; password reset requests show the usual message but no email is sent.
Blocks are logged and recorded in the audit log (`login` with reason `ExcessiveAttemptsException`,
`password.reset.request` and `password.change` with outcome DENIED). Logins with tokens (JSON Web Tokens, password
reset and sign up links) are not limited.

Notes:

- behind a reverse proxy, configure Tomcat's `RemoteIpValve`: otherwise all requests come from the proxy's address,
  and the limit per address (100 failures) applies to all users together;
- the counters are kept in the memory of each node: in a cluster each node counts separately, and they are lost at
  restart;
- the protection is installed by replacing Shiro's default `ModularRealmAuthenticator`; with a custom authenticator
  configured in `shiro.ini`, extend `ThrottlingAuthenticator` instead.

To use different rules or a shared store (e.g. a database or Redis in a cluster), implement
`com.manydesigns.portofino.shiro.throttling.LoginAttemptLimiter` (or extend `InMemoryLoginAttemptLimiter` and
override `createRules()`) and configure it:

```properties
login.throttling.limiter.class = com.example.MyLoginAttemptLimiter
```

The class needs a public constructor taking the application's `Configuration`, or a no-argument one. The limiter
can also be set from code with `LoginThrottling.setLimiter(...)`, and applications can limit their own operations
with `LoginThrottling.getBlockedFor`/`recordFailure`/`recordSuccess`.

## Default credentials ##

Applications created from the archetype of earlier versions accept the users `admin`/`admin` and `guest`/`guest`,
and the `Security.groovy` generated by the wizard contained an `admin`/`admin` fallback. At startup, 4.3.0 logs an
error (`SECURITY: ... accepts the hardcoded password 'admin'`) if `Security.groovy` still contains them: replace it
before going to production.

The archetype's `Security.groovy` now has only the `admin` user, whose password is configured in
`portofino.properties` as an Argon2id hash:

```properties
security.admin.password = $shiro2$argon2id$v=19$t=2,m=19456,p=1$...
```

If it's not configured, a random password is generated at every start and written to the log, together with the
line to add to `portofino.properties` to keep it. The wizard's `Security.groovy` no longer has a fallback user.

## Multi-factor authentication ##

4.3.0 supports multi-factor authentication (MFA) on the login page, **disabled by default** (enabled in demo-tt):

```properties
mfa.enabled = true
```

After the password, the user enters a 6-digit code sent by email (`EmailMfaProvider`), valid for 10 minutes;
at most 5 wrong codes and 3 codes per login, then the password must be entered again. The email address is read from
the `email` property of the user (principal) returned by the realm (`mfa.email.property` to change it); the mail
queue must be configured. Users without a second factor cannot log in, unless
`mfa.allow.users.without.factor = true`. Challenges, verifications and failures are recorded in the audit log
(`mfa.challenge`, `mfa.verify`).

When MFA is enabled, logins with user name and password outside the login page (REST login, HTTP basic
authentication) are rejected, since they would bypass the second factor; JSON Web Tokens keep working. Password reset
and sign up confirmation links still log the user in, as they prove control of the email address.

Other second factors (TOTP apps, SMS, push notifications, etc.) implement
`com.manydesigns.portofino.shiro.mfa.MfaProvider` (`startChallenge` sends or prepares the challenge and returns its
state, kept in the session; `verify` checks the code) and are configured with:

```properties
mfa.provider.class = com.example.TotpMfaProvider
```

The class needs a public constructor taking the application's `Configuration`, or a no-argument one; it can also
be set with `Mfa.setProvider(...)`. The page is `/m/base/actions/user/mfa.jsp` (`LoginAction.getMfaPage()`).

## Password policy and expiring links ##

New passwords (sign up, password reset, password change) follow a policy based on NIST SP 800-63B, **enabled by
default**: at least 12 characters (`password.policy.min.length`) and at most 128, not a common password, not the user
name or email, not a single repeated character; no composition rules. `password.policy.enabled = false` restores the
rules of earlier versions (at least 8 characters, not only letters). Custom rules implement
`com.manydesigns.portofino.shiro.PasswordPolicy` and are configured with `password.policy.class` (or
`PasswordPolicies.setPolicy(...)`). The list of common passwords is
`com/manydesigns/portofino/shiro/common-passwords.txt`; a policy can check a larger list, e.g. the Have I Been Pwned
range API.

Password reset and sign up confirmation links now expire, **by default** after 60 minutes
(`password.reset.token.validity.minutes`) and 48 hours (`signup.token.validity.hours`). The expiration is part of
the token (`<random>-<epoch seconds>`, 43 characters), so no database column is needed; the token column must hold
it. `Security.groovy` must create the tokens with `OneTimeTokens.newPasswordResetToken()` (in
`generateOneTimeToken`) and `OneTimeTokens.newSignUpToken()` (in `saveSelfRegisteredUser`) instead of
`RandomUtil.createRandomId()`, as demo-tt and the wizard do. Links created before the upgrade, without expiration,
are rejected: users request a new one. `one.time.token.expiration.enabled = false` disables expiration.

## Password hashing ##

Applications created with earlier versions hash passwords with an unsalted digest (MD5, SHA-1, SHA-256, SHA-512)
computed once, or store them as plain text: stolen hashes can be reversed very quickly. 4.3.0 supports Argon2id
(OWASP parameters: 19 MiB of memory, 2 iterations, parallelism 1, random salt), with the transparent migration of
the existing hashes: they are verified with the legacy algorithm and replaced with Argon2id hashes at the next
login of each user. Migration is **opt-in**, because Argon2id hashes are about 100 characters long.

**`Security.groovy` generated by the wizard of earlier versions doesn't start with Shiro 2** (the version used since
the Jakarta migration): its constructor calls `DefaultHashService.setHashIterations`, `setHashAlgorithmName` and
`setGeneratePublicSalt`, which no longer exist, so Portofino installs a dummy realm and nobody can log in. Replace
the constructor and the `hashIterations`, `hashAlgorithm` and `hashFormat` fields as follows.

To migrate an application:

1. Make sure the password column holds at least 128 characters (255 recommended), e.g.
   `ALTER TABLE users ALTER COLUMN password TYPE varchar(255)` (PostgreSQL) or
   `ALTER TABLE users MODIFY password varchar(255)` (MySQL).
2. In the constructor of `Security.groovy`, declare how the existing hashes are computed:

   ```groovy
   import com.manydesigns.portofino.shiro.LegacyPasswordHash

   public Security() {
       setupPasswordHashing(new LegacyPasswordHash("SHA-256", LegacyPasswordHash.Encoding.HEX))
   }
   ```

   Use `LegacyPasswordHash.plaintext()` for plain text passwords, several legacy hashes if the application changed
   algorithm over time (they are tried in order), and `setupPasswordHashing()` without arguments if there are no
   existing passwords. Remove `encryptPassword` from `Security.groovy` if it computes the hash itself: the inherited
   one uses Argon2id.
3. Implement `updatePasswordHash`, which saves the upgraded hash after login (it must commit), e.g.:

   ```groovy
   @Override
   void updatePasswordHash(Serializable user, String passwordHash) {
       Session session = persistence.getSession(databaseName)
       def savedUser = session.load(userTableEntityName, user[userIdProperty] as Serializable)
       savedUser[passwordProperty] = passwordHash
       session.transaction.commit()
   }
   ```

   Without it, logins keep working, but the hashes are not upgraded (a warning is logged once).
4. Salted hashes cannot be compared in a query: code like `update users set password = :new where id = :id and
   password = :old` must load the user and check the old password with
   `passwordService.passwordsMatch(oldPassword, user.password)`.
5. Realms that verify the password themselves in `loadAuthenticationInfo` (returning the submitted password as
   credentials, like demo-tt) must use `passwordService.passwordsMatch(password, storedHash)` and save
   `getUpgradedPasswordHash(password, storedHash)` when it's not null. See `demo-tt/.../groovy/Security.groovy`.

If the column cannot be enlarged yet, `setupLegacyPasswordHashing(new LegacyPasswordHash(...))` keeps the legacy
algorithm (with a warning at startup).

The wizard now generates Argon2id hashing and `updatePasswordHash`; for an existing users table, choose the algorithm
of the existing passwords, which are migrated at login (if the password column is shorter than 128 characters, the
generated code keeps the legacy algorithm and the wizard shows a warning). MD5, SHA-1 and plain text are offered only
to read existing passwords.

Notes:

- Argon2id is expensive on purpose (about 70 ms and 19 MiB per login): enable the limits on login attempts
  (`login.throttling.enabled`), so that it cannot be abused to overload the server;
- upgrades are recorded in the audit log (`security/password.rehash`);
- the hashes of users who don't log in stay in the legacy format: consider resetting their passwords or, in the
  future, replacing them with Argon2id hashes of the legacy hashes;
- JSON Web Tokens are no longer hashed at every request (they are verified by their signature).

## Error messages ##

Unexpected errors no longer show their details to users: exception messages often contain SQL, table and
column names, constraint names, file paths or data. The exception is logged with an error id (e.g.
`Could not save object [error id 3FA9C21B]`), and the user sees a generic message with that id:

* CRUD create, update, bulk update and delete failures, and blob save failures (flash messages);
* REST CRUD errors and errors of the REST interceptors: the body is `{"message": ..., "errorId": ...}` instead of the
  serialized exception (which included the stack trace);
* the message shown when a page fails while being prepared, and the error box of `pageaction-error.jsp`
  (`forwardToPageActionError`, used e.g. by charts).

portofino-base also declares a default error page, `/m/base/error.jsp`, for errors and uncaught exceptions: unlike
Tomcat's, it doesn't show the exception, its stack trace or the server version. An `<error-page>` in the
application's web.xml takes precedence.

`error.details.visible = true` shows the details again, e.g. during development. Applications that relied on the
message of an exception thrown in `createValidate`/`createPostProcess` and similar methods to inform the user must
add it with `SessionMessages.addErrorMessage(...)` instead. The administration pages still show error details to
administrators. Custom actions can use `com.manydesigns.portofino.servlets.ErrorDetails.report(logger, message, e)`
to do the same.

## Encryption (`@Encrypted`, portofino-cryptography) ##

Only applications that set `com.manydesigns.crypto.algorithm = SIM` and use `@Encrypted` properties or blobs are
affected.

Before 4.3, values and blobs were encrypted with AES in ECB mode (equal values gave equal ciphertexts, with no
integrity protection) using the first 128 bits of the SHA-1 of the passphrase as key, and errors were only logged:
if encryption was not configured or failed, values and blobs were **saved in clear**.

In 4.3:

* Values are encrypted with AES-256-GCM and a random IV, stored as `pf1:<key id>:<base64>`: the column must hold
  about 4/3 of the value's length plus 60 characters. Blobs use AES-256-GCM in 64 KiB segments, with a `PFE1`
  header; their size grows by 28 bytes plus 16 per segment.
* Data encrypted by earlier versions is still decrypted (with the key derived from the passphrase as before) and is
  re-encrypted in the new format the next time it's saved. There's no bulk migration: to re-encrypt everything, load
  and save each record and blob.
* Encryption and decryption errors throw an exception instead of saving the value in clear or showing the
  ciphertext. If `@Encrypted` is used without encryption being configured, saving fails.
* Values encrypted with a random IV can't be searched, so `@Encrypted` properties no longer have a search field.
  Properties that must be searched (by exact match) use
  `@Encrypted("com.manydesigns.elements.DeterministicFieldEncrypter")`, which encrypts equal values to equal
  ciphertexts (`pf1d:` prefix), revealing which records share a value. Values written by earlier versions, or with
  a previous key, are not found until they are saved again.
* Custom `FieldEncrypter`s are searchable unless they override `isSearchable()`.
* `BlobUtils.encrypt`/`decrypt` throw `IOException`. `SimpleBlobManager` and `S3BlobManager` now decrypt encrypted
  blobs when reading them (before, only `HierarchicalBlobManager` did); `S3BlobManager` sets the content length of
  encrypted blobs correctly (earlier versions could store them truncated).

Keys:

* With a passphrase (`com.manydesigns.crypto.passphrase`, as before) the key is derived with PBKDF2-HMAC-SHA256
  (600,000 iterations). The salt is `com.manydesigns.crypto.salt` (default `com.manydesigns.crypto`); changing it
  changes the key, so set it, if at all, before encrypting any data. The `.sum` check file next to the passphrase,
  which contained an unsalted hash of the passphrase, is upgraded to the id of the derived key on the first start.
* Recommended: a key file, `com.manydesigns.crypto.key = <file name>` in `com.manydesigns.crypto.location`, with
  random 256 bit keys in base64, one per line (`openssl rand -base64 32`). The first key encrypts; the others, and the
  passphrase if still configured, only decrypt, so keys are rotated by adding a new first line and removing old keys
  once the data has been re-encrypted. Keep the passphrase while there is data written by earlier versions.
  `com.manydesigns.crypto.delete.key = true` deletes the key file after reading it, as it does with the passphrase.
* Back up the passphrase or key file: without it the data can't be decrypted.

`com.manydesigns.crypto.legacy.write = true` keeps writing in the old format (AES/ECB, searchable): use it only
temporarily, e.g. if other applications read the same data with an earlier version.

## Library versions ##

| Library | 4.2.13 | 4.3.0 |
|---------|--------|-------|
| Commons Configuration | 1.10 | 2.15.1 (`commons-configuration2`) |
| Commons Lang | 2.6 | 3.21.0 (`commons-lang3`) |
| Commons Text | - | 1.15.0 |
| Commons IO | 2.15.1 | 2.22.0 |
| Commons BeanUtils | 1.10.1 | 1.11.0 |
| Commons FileUpload 2 | 2.0.0-M2 | 2.0.0-M5 |
| Ehcache | 2.10.5 | removed |
| Hibernate Validator | 5.0.1.Final | removed |
| OGNL | 3.2.21 | 3.4.17 |
| Jackson | 2.15.3 | 2.22.4 |
| Apache Shiro | 2.0.4 | 2.2.1 |
| c3p0 | 0.9.5.5 | 0.14.2 |
| jsoup | 1.18.3 | 1.23.2 |
| org.json (JSON-java) | 20231013 | 20260814 |
| Guava | 33.0.0-jre | 33.7.2-jre |
| Jakarta Mail | 2.0.1 | 2.0.2 |
| Logback | 1.3.15 | 1.5.38 |
