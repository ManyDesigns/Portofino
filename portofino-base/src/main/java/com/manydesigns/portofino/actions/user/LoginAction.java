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

package com.manydesigns.portofino.actions.user;

import com.github.cage.Cage;
import com.manydesigns.elements.ElementsThreadLocals;
import com.manydesigns.elements.forms.FieldSet;
import com.manydesigns.elements.fields.PasswordField;
import com.manydesigns.elements.FormElement;
import com.manydesigns.elements.Mode;
import com.manydesigns.elements.forms.Form;
import com.manydesigns.elements.forms.FormBuilder;
import com.manydesigns.elements.messages.SessionMessages;
import com.manydesigns.elements.servlet.ServletUtils;
import com.manydesigns.elements.util.SecurityUtil;
import com.manydesigns.portofino.PortofinoProperties;
import com.manydesigns.portofino.audit.AuditEvent;
import com.manydesigns.portofino.audit.AuditLog;
import com.manydesigns.portofino.shiro.OneTimeTokens;
import com.manydesigns.portofino.shiro.PasswordPolicies;
import com.manydesigns.portofino.shiro.mfa.Mfa;
import com.manydesigns.portofino.shiro.mfa.MfaChallenge;
import com.manydesigns.portofino.shiro.mfa.MfaContext;
import com.manydesigns.portofino.shiro.mfa.MfaVerifiedToken;
import com.manydesigns.portofino.shiro.throttling.LoginAttemptLimiter;
import com.manydesigns.portofino.shiro.throttling.LoginThrottling;
import com.manydesigns.portofino.buttons.annotations.Button;
import com.manydesigns.portofino.di.Inject;
import com.manydesigns.portofino.modules.BaseModule;
import com.manydesigns.portofino.shiro.*;
import com.manydesigns.portofino.stripes.AbstractActionBean;
import com.manydesigns.portofino.stripes.AuthenticationRequiredResolution;
import net.sourceforge.stripes.action.*;
import net.sourceforge.stripes.util.UrlBuilder;
import org.apache.commons.configuration2.Configuration;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.authc.*;
import org.apache.shiro.authz.annotation.RequiresUser;
import org.apache.shiro.session.Session;
import org.apache.shiro.subject.Subject;
import org.json.JSONStringer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.*;
import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.net.MalformedURLException;
import java.net.URL;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Action that handles the standard Portofino login form.
 *
 * @author Paolo Predonzani     - paolo.predonzani@manydesigns.com
 * @author Angelo Lupo          - angelo.lupo@manydesigns.com
 * @author Giampiero Granatella - giampiero.granatella@manydesigns.com
 * @author Alessio Stalla       - alessio.stalla@manydesigns.com
 */
public abstract class LoginAction extends AbstractActionBean {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    //**************************************************************************
    // Injections
    //**************************************************************************

    @Inject(BaseModule.PORTOFINO_CONFIGURATION)
    public Configuration portofinoConfiguration;

    //**************************************************************************
    // Request parameters
    //**************************************************************************

    public String userName;
    public String pwd;
    public boolean rememberMe;

    public String email;

    public String newPassword;
    public String confirmNewPassword;

    public String token;

    //**************************************************************************
    // Presentation elements
    //**************************************************************************

    protected Form signUpForm;
    public String returnUrl;
    public Boolean embedded;
    public String cancelReturnUrl;

    //**************************************************************************
    // Captcha
    //**************************************************************************

    private static Cage cage;
    public static final String CAPTCHA_SESSION_ATTRIBUTE = "LoginAction.captcha";
    public boolean captchaValidationFailed;

    public static final Logger logger =
            LoggerFactory.getLogger(LoginAction.class);

    static {
        try {
            cage = new CaptchaGenerator();
        } catch (NoClassDefFoundError e) {
            cage = null;
            logger.warn("Captcha generator not available", e);
        }
    }

    public LoginAction() {}

    //**************************************************************************
    // Login
    //**************************************************************************

    @DefaultHandler
    public Resolution execute() {
        Subject subject = SecurityUtils.getSubject();
        if (subject.isAuthenticated()) {
            logger.debug("Already logged in");
            return redirectToReturnUrl();
        }
        return authenticate();
    }

    @Button(list = "login-buttons", key = "login", order = 1, type = Button.TYPE_PRIMARY)
    public Resolution login() {
        Subject subject = SecurityUtils.getSubject();
        if (subject.isAuthenticated()) {
            logger.debug("Already logged in");
            return redirectToReturnUrl();
        }

        userName = StringUtils.defaultString(userName);
        try {
            UsernamePasswordToken usernamePasswordToken =
                    new UsernamePasswordToken(userName, pwd);
            usernamePasswordToken.setRememberMe(rememberMe);
            if (Mfa.isEnabled()) {
                return startMfa(usernamePasswordToken);
            }
            subject.login(usernamePasswordToken);
            logger.info("User {} login", ShiroUtils.getUserId(subject));
            String successMsg = ElementsThreadLocals.getText("user._.logged.in.successfully", userName);
            SessionMessages.addInfoMessage(successMsg);
            return redirectToReturnUrl();
        } catch (DisabledAccountException e) {
            String errMsg = ElementsThreadLocals.getText("user._.is.not.active", userName);
            SessionMessages.addErrorMessage(errMsg);
            logger.warn("Login failed for '" + userName + "': " + e.getMessage());
        } catch (IncorrectCredentialsException e) {
            String errMsg = ElementsThreadLocals.getText("login.failed.for.user._", userName);
            SessionMessages.addErrorMessage(errMsg);
            logger.warn("Login failed for '" + userName + "': " + e.getMessage());
        } catch (UnknownAccountException e) {
            String errMsg = ElementsThreadLocals.getText("login.failed.for.user._", userName);
            SessionMessages.addErrorMessage(errMsg);
            logger.warn("Login failed for '" + userName + "': " + e.getMessage());
        } catch (ExcessiveAttemptsException e) {
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("too.many.attempts.retry.later"));
            logger.warn("Login refused for '" + userName + "': " + e.getMessage());
        } catch (AuthenticationException e) {
            String errMsg = ElementsThreadLocals.getText("login.failed.for.user._", userName);
            SessionMessages.addErrorMessage(errMsg);
            logger.warn("Login failed for '" + userName + "': " + e.getMessage(), e);
        }
        return authenticate();
    }

    public Resolution authenticate() {
        Subject subject = SecurityUtils.getSubject();
        context.getResponse().setStatus(401);
        context.getResponse().setHeader(
                AuthenticationRequiredResolution.LOGIN_PAGE_HEADER,
                context.getRequest().getRequestURL().toString());
        if(subject.isRemembered()) {
            Serializable principal = (Serializable) ShiroUtils.getPrimaryPrincipal(subject);
            userName = getRememberedUserName(principal);
            rememberMe = true;
            return new ForwardResolution(getAuthenticationPage());
        } else {
            return new ForwardResolution(getLoginPage());
        }
    }

    @POST
    @Produces("application/json")
    public String login(@FormParam("username") String username, @FormParam("password") String password)
            throws AuthenticationException{
        Subject subject = SecurityUtils.getSubject();
        if(!subject.isAuthenticated()) try {
            UsernamePasswordToken usernamePasswordToken = new UsernamePasswordToken(username, password);
            usernamePasswordToken.setRememberMe(false);
            subject.login(usernamePasswordToken);
            logger.info("User {} login", ShiroUtils.getUserId(subject));
            Session session = subject.getSession(true);
            JSONStringer stringer = new JSONStringer();
            stringer.object().key("portofinoSessionId").value(session.getId()).endObject();
            return stringer.toString();
        } catch (AuthenticationException e) {
            logger.warn("Login failed for '" + username + "': " + e.getMessage(), e);
        }
        return "{}";
    }

    protected String getLoginPage() {
        return "/m/base/actions/user/login.jsp";
    }

    protected String getAuthenticationPage() {
        return "/m/base/actions/user/authenticate.jsp";
    }

    protected String getRememberedUserName(Serializable principal) {
        PortofinoRealm realm = ShiroUtils.getPortofinoRealm();
        return realm.getUserPrettyName(principal);
    }

    //**************************************************************************
    // Multi-factor authentication
    //**************************************************************************

    public static final String MFA_PENDING_SESSION_ATTRIBUTE = LoginAction.class.getName() + ".mfaPending";

    /** The code entered by the user. */
    public String mfaCode;

    /**
     * A login waiting for the second factor, kept in the session. The authentication info comes from the
     * verification of the password.
     */
    public static class PendingMfaLogin implements Serializable {
        public final AuthenticationInfo info;
        public final boolean rememberMe;
        public MfaChallenge challenge;
        public int challenges;

        public PendingMfaLogin(AuthenticationInfo info, boolean rememberMe) {
            this.info = info;
            this.rememberMe = rememberMe;
        }
    }

    protected MfaContext getMfaContext() {
        return new MfaContext() {
            public Configuration getConfiguration() {
                return portofinoConfiguration;
            }

            public void sendEmail(String to, String subject, String htmlBody) {
                sendForgotPasswordEmail(
                        portofinoConfiguration.getString(PortofinoProperties.MAIL_FROM, "example@example.com"),
                        to, subject, htmlBody);
            }
        };
    }

    /**
     * Verifies the password and starts the verification of the second factor.
     */
    protected Resolution startMfa(UsernamePasswordToken token) {
        AuthenticationInfo info = Mfa.authenticateFirstFactor(SecurityUtils.getSecurityManager(), token);
        Serializable principal = (Serializable) info.getPrincipals().getPrimaryPrincipal();
        PendingMfaLogin pending = new PendingMfaLogin(info, token.isRememberMe());
        MfaChallenge challenge;
        try {
            challenge = Mfa.getProvider().startChallenge(principal, getMfaContext());
        } catch (Exception e) {
            logger.error("Could not start the verification of the second factor for user " + userName, e);
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("mfa.failed"));
            return authenticate();
        }
        if (challenge == null) {
            if (Mfa.isAllowUsersWithoutFactor()) {
                logger.warn("User {} has no second factor: logging in with the password only", userName);
                return completeMfaLogin(pending);
            }
            AuditLog.event(AuditEvent.SECURITY, "mfa.challenge").setUser(AuditLog.getUserId(principal))
                    .setOutcome(AuditEvent.Outcome.DENIED).detail("reason", "no second factor").record();
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("mfa.not.available"));
            return authenticate();
        }
        pending.challenge = challenge;
        pending.challenges = 1;
        context.getRequest().getSession().setAttribute(MFA_PENDING_SESSION_ATTRIBUTE, pending);
        AuditLog.event(AuditEvent.SECURITY, "mfa.challenge").setUser(AuditLog.getUserId(principal))
                .detail("provider", Mfa.getProvider().getClass().getSimpleName()).record();
        return new ForwardResolution(getMfaPage());
    }

    protected String getMfaPage() {
        return "/m/base/actions/user/mfa.jsp";
    }

    protected PendingMfaLogin getPendingMfaLogin() {
        Object pending = context.getRequest().getSession().getAttribute(MFA_PENDING_SESSION_ATTRIBUTE);
        return pending instanceof PendingMfaLogin ? (PendingMfaLogin) pending : null;
    }

    /** Where the code was sent, for the MFA page. */
    public String getMfaHint() {
        PendingMfaLogin pending = getPendingMfaLogin();
        return pending != null && pending.challenge != null ? pending.challenge.getHint() : null;
    }

    @Button(list = "mfa-buttons", key = "mfa.verify", order = 1, type = Button.TYPE_PRIMARY)
    public Resolution verifyMfa() {
        PendingMfaLogin pending = getPendingMfaLogin();
        if (pending == null || pending.challenge == null || pending.challenge.isExpired()) {
            context.getRequest().getSession().removeAttribute(MFA_PENDING_SESSION_ATTRIBUTE);
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("mfa.expired"));
            return authenticate();
        }
        Object principal = pending.info.getPrincipals().getPrimaryPrincipal();
        if (Mfa.getProvider().verify(pending.challenge, mfaCode)) {
            AuditLog.event(AuditEvent.SECURITY, "mfa.verify").setUser(AuditLog.getUserId(principal)).record();
            return completeMfaLogin(pending);
        }
        pending.challenge.recordFailedAttempt();
        AuditLog.event(AuditEvent.SECURITY, "mfa.verify").setUser(AuditLog.getUserId(principal))
                .setOutcome(AuditEvent.Outcome.FAILURE).detail("failedAttempts", pending.challenge.getFailedAttempts())
                .record();
        if (pending.challenge.getFailedAttempts() >= Mfa.MAX_FAILED_ATTEMPTS) {
            context.getRequest().getSession().removeAttribute(MFA_PENDING_SESSION_ATTRIBUTE);
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("too.many.attempts.retry.later"));
            return authenticate();
        }
        SessionMessages.addErrorMessage(ElementsThreadLocals.getText("mfa.wrong.code"));
        return new ForwardResolution(getMfaPage());
    }

    @Button(list = "mfa-buttons", key = "mfa.resend", order = 2)
    public Resolution resendMfa() {
        PendingMfaLogin pending = getPendingMfaLogin();
        if (pending == null || pending.challenges >= Mfa.MAX_CHALLENGES) {
            context.getRequest().getSession().removeAttribute(MFA_PENDING_SESSION_ATTRIBUTE);
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("mfa.expired"));
            return authenticate();
        }
        Serializable principal = (Serializable) pending.info.getPrincipals().getPrimaryPrincipal();
        try {
            MfaChallenge challenge = Mfa.getProvider().startChallenge(principal, getMfaContext());
            if (challenge != null) {
                pending.challenge = challenge;
                pending.challenges++;
            }
        } catch (Exception e) {
            logger.error("Could not resend the second factor code", e);
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("mfa.failed"));
        }
        return new ForwardResolution(getMfaPage());
    }

    protected Resolution completeMfaLogin(PendingMfaLogin pending) {
        context.getRequest().getSession().removeAttribute(MFA_PENDING_SESSION_ATTRIBUTE);
        Subject subject = SecurityUtils.getSubject();
        subject.login(new MfaVerifiedToken(pending.info, pending.rememberMe));
        logger.info("User {} login with multi-factor authentication", ShiroUtils.getUserId(subject));
        String name = StringUtils.defaultIfEmpty(userName, String.valueOf(ShiroUtils.getUserId(subject)));
        SessionMessages.addInfoMessage(ElementsThreadLocals.getText("user._.logged.in.successfully", name));
        return redirectToReturnUrl();
    }

    //**************************************************************************
    // Cancel
    //**************************************************************************

    @Button(list = "login-buttons", key = "cancel", order = 2)
    public Resolution cancel() {
        String url = "/";
        if(!StringUtils.isBlank(cancelReturnUrl)) {
            url = cancelReturnUrl;
        } else if(!StringUtils.isBlank(returnUrl)) {
            url = returnUrl;
        }
        return redirectToReturnUrl(url);
    }

    //**************************************************************************
    // Logout
    //**************************************************************************

    @Path("{sessionId}")
    @DELETE
    @Deprecated
    public void logout(@PathParam("sessionId") String sessionId) {
        logoutREST();
    }

    @DELETE
    public void logoutREST() {
        Subject subject = SecurityUtils.getSubject();
        subject.logout();
        logger.info("User logout");
    }

    public Resolution logout() {
        Subject subject = SecurityUtils.getSubject();
        subject.logout();
        HttpSession session = context.getRequest().getSession(false);
        if (session != null) {
            session.invalidate();
        }

        String msg = ElementsThreadLocals.getText("user.disconnected");
        SessionMessages.addInfoMessage(msg);
        logger.info("User logout");

        return new RedirectResolution("/");
    }

    //**************************************************************************
    // Forgot password
    //**************************************************************************

    public Resolution forgotPassword() {
        Subject subject = SecurityUtils.getSubject();
        if (subject.isAuthenticated()) {
            logger.debug("Already logged in");
            return redirectToReturnUrl();
        }

        return new ForwardResolution(getForgotPasswordPage());
    }

    public Resolution forgotPassword2() {
        Subject subject = SecurityUtils.getSubject();
        if (subject.isAuthenticated()) {
            logger.debug("Already logged in");
            return redirectToReturnUrl();
        }

        PortofinoRealm portofinoRealm = ShiroUtils.getPortofinoRealm();
        try {
            //Every request counts: limits email flooding and the probing of addresses
            Duration blockedFor = LoginThrottling.getBlockedFor(LoginAttemptLimiter.PASSWORD_RESET_REQUEST, email);
            LoginThrottling.recordFailure(LoginAttemptLimiter.PASSWORD_RESET_REQUEST, email);
            if(blockedFor != null) {
                logger.warn("Too many password reset requests for {}; no email sent", email);
                AuditLog.event(AuditEvent.SECURITY, "password.reset.request")
                        .setOutcome(AuditEvent.Outcome.DENIED).detail("email", email)
                        .detail("reason", "too many requests").record();
                //Same message as when the email is sent, not to reveal anything
                SessionMessages.addInfoMessage(ElementsThreadLocals.getText("check.your.mailbox.and.follow.the.instructions"));
                return new RedirectResolution(context.getActionPath());
            }
            Serializable user = portofinoRealm.getUserByEmail(email);
            if(user != null) {
                String token = portofinoRealm.generateOneTimeToken(user);
                String siteUrl = getApplicationBaseUrl();
                String url = siteUrl + context.getActionPath();
                UrlBuilder urlBuilder = new UrlBuilder(Locale.getDefault(), url, true);
                urlBuilder.setEvent("resetPassword");
                urlBuilder.addParameter("token", token);

                String changePasswordLink = urlBuilder.toString();

                String body = getResetPasswordEmailBody(siteUrl, changePasswordLink);

                String from = portofinoConfiguration.getString(
                        PortofinoProperties.MAIL_FROM, "example@example.com");
                sendForgotPasswordEmail(
                        from, email, ElementsThreadLocals.getText("password.reset.confirmation.required"), body);
                AuditLog.event(AuditEvent.SECURITY, "password.reset.request")
                        .setUser(AuditLog.getUserId(user)).detail("email", email).record();
            } else {
                logger.warn("Forgot password request for nonexistent email");
                AuditLog.event(AuditEvent.SECURITY, "password.reset.request")
                        .setOutcome(AuditEvent.Outcome.FAILURE).detail("email", email)
                        .detail("reason", "unknown email").record();
            }

            //This is by design, for better security. Always give the successful message even if no mail was sent.
            SessionMessages.addInfoMessage(ElementsThreadLocals.getText("check.your.mailbox.and.follow.the.instructions"));
        } catch (Exception e) {
            logger.error("Error during password reset", e);
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("password.reset.failed"));
        }
        return new RedirectResolution(context.getActionPath());
    }

    /**
     * Returns the base URL of the application (including the context path) for the links sent by email. They
     * contain password reset and sign up tokens, so they must not be built from the Host header of the request, which
     * an attacker can set to their own server (password reset poisoning): the URL is taken from the app.url property
     * or, if it's not set, the host of the request must be one of portofino.hostnames.
     */
    protected String getApplicationBaseUrl() {
        String appUrl = portofinoConfiguration.getString(PortofinoProperties.APP_URL);
        if (!StringUtils.isBlank(appUrl)) {
            return StringUtils.removeEnd(appUrl.trim(), "/");
        }
        HttpServletRequest req = context.getRequest();
        List<Object> hostnames = portofinoConfiguration.getList(PortofinoProperties.HOSTNAMES);
        if (hostnames.isEmpty()) {
            logger.warn("Neither " + PortofinoProperties.APP_URL + " nor " + PortofinoProperties.HOSTNAMES +
                        " are configured: the links sent by email are built from the Host of the request, " +
                        "which can be forged");
        } else if (!hostnames.contains(req.getServerName())) {
            throw new IllegalStateException("Host " + req.getServerName() + " is not one of " +
                                            PortofinoProperties.HOSTNAMES + " " + hostnames);
        }
        return ServletUtils.getApplicationBaseUrl(req);
    }

    protected String getResetPasswordEmailBody(String siteUrl, String changePasswordLink) throws IOException {
        String countryIso = context.getLocale().getLanguage().toLowerCase();
        InputStream is = LoginAction.class.getResourceAsStream("passwordResetEmail." + countryIso + ".html");
        if(is == null) {
            is = LoginAction.class.getResourceAsStream("passwordResetEmail.en.html");
        }
        String template = IOUtils.toString(is);
        IOUtils.closeQuietly(is);
        String body = template.replace("$link", changePasswordLink).replace("$site", siteUrl);
        return body;
    }

    public Resolution resetPassword() {
        Subject subject = SecurityUtils.getSubject();
        if (subject.isAuthenticated()) {
            logger.debug("Already logged in");
            return redirectToReturnUrl();
        }

        if (OneTimeTokens.isExpired(token)) {
            return expiredTokenResolution("password.reset", "the.password.reset.link.is.no.longer.active");
        }
        return new ForwardResolution("/m/base/actions/user/resetPassword.jsp");
    }

    protected Resolution expiredTokenResolution(String auditAction, String messageKey) {
        AuditLog.event(AuditEvent.SECURITY, auditAction).setOutcome(AuditEvent.Outcome.DENIED)
                .detail("reason", "expired link").record();
        SessionMessages.addErrorMessage(ElementsThreadLocals.getText(messageKey));
        return authenticate();
    }

    public Resolution resetPassword2() {
        Subject subject = SecurityUtils.getSubject();
        if (subject.isAuthenticated()) {
            logger.debug("Already logged in");
            return redirectToReturnUrl();
        }

        if (!ObjectUtils.equals(newPassword, confirmNewPassword)) {
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("passwords.dont.match"));
            return new ForwardResolution("/m/base/actions/user/resetPassword.jsp");
        }

        List<String> errorMessages = new ArrayList<String>();
        if (!checkPasswordStrength(newPassword, errorMessages)) {
            for (String current : errorMessages) {
                SessionMessages.addErrorMessage(current);
            }
            return new ForwardResolution("/m/base/actions/user/resetPassword.jsp");
        }

        if (OneTimeTokens.isExpired(this.token)) {
            return expiredTokenResolution("password.reset", "the.password.reset.link.is.no.longer.active");
        }
        PasswordResetToken token = new PasswordResetToken(this.token, newPassword);
        try {
            subject.login(token);
            SessionMessages.addInfoMessage(ElementsThreadLocals.getText("password.successfully.reset"));
            return redirectToReturnUrl();
        } catch (AuthenticationException e) {
            String errMsg = ElementsThreadLocals.getText("the.password.reset.link.is.no.longer.active");
            SessionMessages.addErrorMessage(errMsg);
            logger.warn(errMsg, e);
            return authenticate();
        }
    }

    protected abstract void sendForgotPasswordEmail(String from, String to, String subject, String body);

    protected String getForgotPasswordPage() {
        return "/m/base/actions/user/forgotPassword.jsp";
    }

    //**************************************************************************
    // Sign up
    //**************************************************************************

    public Resolution captcha() {
        final String token = cage.getTokenGenerator().next();
        context.getRequest().getSession().setAttribute(CAPTCHA_SESSION_ATTRIBUTE, token);
        if(token != null) {
            return new StreamingResolution("image/" + cage.getFormat()) {

                @Override
                protected void applyHeaders(HttpServletResponse response) {
                    super.applyHeaders(response);
                    response.setHeader("Cache-Control", "no-cache, no-store");
                    response.setHeader("Pragma", "no-cache");
                    long time = System.currentTimeMillis();
                    response.setDateHeader("Last-Modified", time);
                    response.setDateHeader("Date", time);
                    response.setDateHeader("Expires", time);
                }

                @Override
                protected void stream(HttpServletResponse response) throws Exception {
                    cage.draw(token, response.getOutputStream());
                }
            };
        } else {
            return new ErrorResolution(404);
        }
    }

    public Resolution signUp() {
        Subject subject = SecurityUtils.getSubject();
        if (subject.getPrincipal() != null) {
            logger.debug("Already logged in");
            return redirectToReturnUrl();
        }

        setupSignUpForm(ShiroUtils.getPortofinoRealm());
        return getSignUpView();
    }

    public Resolution signUp2() {
        Subject subject = SecurityUtils.getSubject();
        if (subject.getPrincipal() != null) {
            logger.debug("Already logged in");
            return redirectToReturnUrl();
        }

        PortofinoRealm portofinoRealm = ShiroUtils.getPortofinoRealm();
        setupSignUpForm(portofinoRealm);
        signUpForm.readFromRequest(context.getRequest());
        if (!signUpForm.validate() || !validateCaptcha()) {
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("please.correct.the.errors.before.proceeding"));
            return getSignUpView();
        }

        List<String> errorMessages = new ArrayList<String>();
        if (!validateSignUpPassword(errorMessages)) {
            for (String current : errorMessages) {
                SessionMessages.addErrorMessage(current);
            }
            return getSignUpView();
        }

        try {
            Object user = portofinoRealm.getSelfRegisteredUserClassAccessor().newInstance();
            signUpForm.writeToObject(user);
            String token = portofinoRealm.saveSelfRegisteredUser(user);
            AuditLog.event(AuditEvent.SECURITY, "signup").setUser(AuditLog.getUserId(user)).record();

            String siteUrl = getApplicationBaseUrl();
            String url = siteUrl + context.getActionPath();
            UrlBuilder urlBuilder = new UrlBuilder(Locale.getDefault(), url, true);
            urlBuilder.setEvent("confirmSignUp");
            urlBuilder.addParameter("token", token);

            String changePasswordLink = urlBuilder.toString();

            String body = getConfirmSignUpEmailBody(siteUrl, changePasswordLink);

            String from = portofinoConfiguration.getString(
                    PortofinoProperties.MAIL_FROM, "example@example.com");
            //TODO this line below assumes that the email property of the user is called 'email' but it should be
            //extracted dynamically from the user object
            sendSignupConfirmationEmail(
                    from, email, ElementsThreadLocals.getText("confirm.signup"), body);
            SessionMessages.addInfoMessage(ElementsThreadLocals.getText("check.your.mailbox.and.follow.the.instructions"));
            return authenticate();
        } catch (ExistingUserException e) {
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("a.user.with.the.same.username.already.exists"));
            return getSignUpView();
        } catch (Exception e) {
            logger.error("Error during sign-up", e);
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("signup.failed"));
            return getSignUpView();
        }
    }

    protected boolean validateCaptcha() {
        HttpServletRequest request = context.getRequest();
        HttpSession session = request.getSession();
        boolean valid = StringUtils.equalsIgnoreCase(
                request.getParameter("captchaText"),
                (String) session.getAttribute(CAPTCHA_SESSION_ATTRIBUTE));
        session.removeAttribute(CAPTCHA_SESSION_ATTRIBUTE);
        captchaValidationFailed = !valid;
        return valid;
    }

    protected String getConfirmSignUpEmailBody(String siteUrl, String confirmSignUpLink) throws IOException {
        String countryIso = context.getLocale().getCountry().toLowerCase();
        InputStream is = LoginAction.class.getResourceAsStream("confirmSignUpEmail." + countryIso + ".html");
        if(is == null) {
            is = LoginAction.class.getResourceAsStream("confirmSignUpEmail.en.html");
        }
        String template = IOUtils.toString(is);
        IOUtils.closeQuietly(is);
        String body = template.replace("$link", confirmSignUpLink).replace("$site", siteUrl);
        return body;
    }

    protected abstract void sendSignupConfirmationEmail(String from, String to, String subject, String body);

    public Resolution confirmSignUp() {
        Subject subject = SecurityUtils.getSubject();
        if (subject.getPrincipal() != null) {
            logger.debug("Already logged in");
            return redirectToReturnUrl();
        }

        if (OneTimeTokens.isExpired(this.token)) {
            AuditLog.event(AuditEvent.SECURITY, "signup.confirm").setOutcome(AuditEvent.Outcome.DENIED)
                    .detail("reason", "expired link").record();
            SessionMessages.addErrorMessage(
                    ElementsThreadLocals.getText("the.sign.up.confirmation.link.is.no.longer.active"));
            return signUp();
        }
        SignUpToken token = new SignUpToken(this.token);
        try {
            subject.login(token);
            SessionMessages.addInfoMessage(ElementsThreadLocals.getText("user.created"));
            return redirectToReturnUrl();
        } catch (AuthenticationException e) {
            String errMsg = ElementsThreadLocals.getText("the.sign.up.confirmation.link.is.no.longer.active");
            SessionMessages.addErrorMessage(errMsg);
            logger.warn(errMsg, e);
            return signUp();
        }
    }

    protected Resolution getSignUpView() {
        return new ForwardResolution("/m/base/actions/user/signUp.jsp");
    }

    protected void setupSignUpForm(PortofinoRealm realm) {
        FormBuilder formBuilder = new FormBuilder(realm.getSelfRegisteredUserClassAccessor())
                .configMode(Mode.CREATE)
                .configReflectiveFields();
        signUpForm = formBuilder.build();
    }

    protected boolean validateSignUpPassword(List<String> errorMessages) {
        boolean valid = true;
        for(FieldSet fieldSet : signUpForm) {
            for(FormElement element : fieldSet) {
                if(element instanceof PasswordField) {
                    PasswordField field = (PasswordField) element;
                    List<String> fieldErrors = new ArrayList<String>();
                    if(!PasswordPolicies.check(field.getStringValue(), null, fieldErrors)) {
                        field.getErrors().addAll(fieldErrors);
                        errorMessages.addAll(fieldErrors);
                        valid = false;
                    }
                }
            }
        }
        return valid;
    }

    //**************************************************************************
    // Change password
    //**************************************************************************

    @RequiresUser
    public Resolution changePassword() throws Exception {
        return new ForwardResolution("/m/base/actions/user/changePassword.jsp");
    }

    @Button(list = "changepassword", key = "ok", order = 1, type = Button.TYPE_PRIMARY)
    @RequiresUser
    public Resolution changePassword2() throws Exception {
        Subject subject = SecurityUtils.getSubject();

        Serializable principal = (Serializable) subject.getPrincipal();
        if (!ObjectUtils.equals(newPassword, confirmNewPassword)) {
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("passwords.dont.match"));
            return new ForwardResolution("/m/base/actions/user/changePassword.jsp");
        }

        List<String> errorMessages = new ArrayList<String>();
        if (!checkPasswordStrength(newPassword, errorMessages)) {
            for (String current : errorMessages) {
                SessionMessages.addErrorMessage(current);
            }
            return new ForwardResolution("/m/base/actions/user/changePassword.jsp");
        }

        PortofinoRealm portofinoRealm =
                ShiroUtils.getPortofinoRealm();
        String userId = String.valueOf(portofinoRealm.getUserId(principal));
        if (LoginThrottling.getBlockedFor(LoginAttemptLimiter.PASSWORD_CHANGE, userId) != null) {
            AuditLog.event(AuditEvent.SECURITY, "password.change").setOutcome(AuditEvent.Outcome.DENIED)
                    .detail("reason", "too many attempts").record();
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("too.many.attempts.retry.later"));
            return new ForwardResolution("/m/base/actions/user/changePassword.jsp");
        }
        try {
            portofinoRealm.changePassword(principal, pwd, newPassword);
            LoginThrottling.recordSuccess(LoginAttemptLimiter.PASSWORD_CHANGE, userId);
            //With MFA, logging in again with the password only would bypass the second factor
            if(subject.isRemembered() && !Mfa.isEnabled()) {
                UsernamePasswordToken usernamePasswordToken =
                        new UsernamePasswordToken(getRememberedUserName(principal), newPassword);
                usernamePasswordToken.setRememberMe(true);
                try {
                    subject.login(usernamePasswordToken);
                } catch (Exception e) {
                    logger.warn(
                            "User {} changed password but could not be subsequently authenticated",
                            portofinoRealm.getUserId(principal));
                }
            }
            SessionMessages.addInfoMessage(ElementsThreadLocals.getText("password.changed.successfully"));
            AuditLog.event(AuditEvent.SECURITY, "password.change").record();
        } catch (IncorrectCredentialsException e) {
            LoginThrottling.recordFailure(LoginAttemptLimiter.PASSWORD_CHANGE, userId);
            logger.warn("User {} password change: Incorrect credentials", portofinoRealm.getUserId(principal));
            AuditLog.event(AuditEvent.SECURITY, "password.change").setOutcome(AuditEvent.Outcome.FAILURE)
                    .detail("reason", "wrong password").record();
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("wrong.password"));
            return new ForwardResolution("/m/base/actions/user/changePassword.jsp");
        } catch (Exception e) {
            logger.error("Password update failed for user " + portofinoRealm.getUserId(principal), e);
            AuditLog.event(AuditEvent.SECURITY, "password.change").setOutcome(AuditEvent.Outcome.FAILURE)
                    .detail("reason", e.getClass().getName()).record();
            SessionMessages.addErrorMessage(ElementsThreadLocals.getText("password.change.failed"));
            return new ForwardResolution("/m/base/actions/user/changePassword.jsp");
        }
        return redirectToReturnUrl();
    }

    //**************************************************************************
    // Utility methods
    //**************************************************************************

    /**
     * Checks a new password with the password policy (see PasswordPolicies).
     */
    protected boolean checkPasswordStrength(String password, List<String> errorMessages) {
        return PasswordPolicies.check(password, null, errorMessages);
    }

    protected Resolution redirectToReturnUrl() {
        return redirectToReturnUrl(returnUrl);
    }

    protected Resolution redirectToReturnUrl(String returnUrl) {
        boolean prependContext = true; //TODO da valutare
        if (StringUtils.isEmpty(returnUrl) || !SecurityUtil.isValidUrl(context,returnUrl)) {
            returnUrl = "/";
            return new RedirectResolution(returnUrl, true);
        }
        logger.debug("Redirecting to: {}", returnUrl);
        return new RedirectResolution(returnUrl, false);
    }

    protected boolean isValidReturnUrl(URL url) {
        return context.getRequest().getServerName().equals(url.getHost());
    }

    //**************************************************************************
    // Getters/setters
    //**************************************************************************

    public abstract String getApplicationName();

    public String getReturnUrl() {
        return returnUrl;
    }

    public void setReturnUrl(String returnUrl) {
        if(SecurityUtil.isValidUrl(context,returnUrl))
            this.returnUrl = returnUrl;
    }

    public String getCancelReturnUrl() {
        return cancelReturnUrl;
    }

    public void setCancelReturnUrl(String cancelReturnUrl) {
        if(SecurityUtil.isValidUrl(context,cancelReturnUrl))
            this.cancelReturnUrl = cancelReturnUrl;
    }

    public Configuration getPortofinoConfiguration() {
        return portofinoConfiguration;
    }

    public Form getSignUpForm() {
        return signUpForm;
    }

    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName;
    }

    public String getPwd() {
        return pwd;
    }

    public void setPwd(String pwd) {
        this.pwd = pwd;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getNewPassword() {
        return newPassword;
    }

    public void setNewPassword(String newPassword) {
        this.newPassword = newPassword;
    }

    public String getConfirmNewPassword() {
        return confirmNewPassword;
    }

    public void setConfirmNewPassword(String confirmNewPassword) {
        this.confirmNewPassword = confirmNewPassword;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public boolean isRememberMe() {
        return rememberMe;
    }

    public void setRememberMe(boolean rememberMe) {
        this.rememberMe = rememberMe;
    }

    public boolean isCaptchaValidationFailed() {
        return captchaValidationFailed;
    }

    public Boolean isEmbedded() {
        return embedded;
    }
}
