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
package com.manydesigns.portofino.shiro.mfa;

import com.manydesigns.elements.ElementsThreadLocals;
import com.manydesigns.elements.ognl.OgnlUtils;
import com.manydesigns.portofino.PortofinoProperties;
import org.apache.commons.configuration2.Configuration;
import org.apache.shiro.lang.codec.Hex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

/**
 * The default {@link MfaProvider}: sends a 6-digit one-time code to the email address of the user, valid for
 * {@value #DEFAULT_VALIDITY_MINUTES} minutes. Only a salted hash of the code is kept in the session.
 *
 * Configuration properties:
 * <ul>
 *     <li>{@value #EMAIL_PROPERTY}: the property of the user (principal) with the email address, default "email";</li>
 *     <li>{@value #VALIDITY_MINUTES}: how long the code is valid.</li>
 * </ul>
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class EmailMfaProvider implements MfaProvider {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final String EMAIL_PROPERTY = "mfa.email.property";
    public static final String VALIDITY_MINUTES = "mfa.email.code.validity.minutes";
    public static final int DEFAULT_VALIDITY_MINUTES = 10;
    public static final int CODE_LENGTH = 6;

    private static final Logger logger = LoggerFactory.getLogger(EmailMfaProvider.class);

    protected final SecureRandom random = new SecureRandom();

    public MfaChallenge startChallenge(Serializable principal, MfaContext context) throws Exception {
        Configuration configuration = context.getConfiguration();
        String email = getEmail(principal, configuration.getString(EMAIL_PROPERTY, "email"));
        if (email == null || !email.contains("@")) {
            return null;
        }
        int minutes = configuration.getInt(VALIDITY_MINUTES, DEFAULT_VALIDITY_MINUTES);
        String code = generateCode();
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        MfaChallenge challenge = new MfaChallenge(Instant.now().plus(minutes, ChronoUnit.MINUTES));
        challenge.getData().put("salt", Hex.encodeToString(salt));
        challenge.getData().put("hash", hash(code, salt));
        challenge.setHint(maskEmail(email));
        String appName = configuration.getString(PortofinoProperties.APP_NAME, "");
        context.sendEmail(email,
                ElementsThreadLocals.getText("mfa.email.subject", code, appName),
                ElementsThreadLocals.getText("mfa.email.body", code, minutes, appName));
        logger.debug("Sent a login code to {}", challenge.getHint());
        return challenge;
    }

    public boolean verify(MfaChallenge challenge, String code) {
        if (code == null) {
            return false;
        }
        String normalized = code.replaceAll("\\s", "");
        Serializable salt = challenge.getData().get("salt");
        Serializable expected = challenge.getData().get("hash");
        if (!(salt instanceof String) || !(expected instanceof String) || normalized.length() != CODE_LENGTH) {
            return false;
        }
        String actual = hash(normalized, Hex.decode((String) salt));
        return MessageDigest.isEqual(actual.getBytes(StandardCharsets.UTF_8),
                                     ((String) expected).getBytes(StandardCharsets.UTF_8));
    }

    protected String generateCode() {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(random.nextInt(10));
        }
        return code.toString();
    }

    protected String hash(String code, byte[] salt) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt);
            return Hex.encodeToString(digest.digest(code.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    protected String getEmail(Serializable principal, String property) {
        Object value;
        if (principal instanceof Map) {
            value = ((Map<?, ?>) principal).get(property);
        } else if (principal instanceof String && ((String) principal).contains("@")) {
            value = principal;
        } else {
            value = OgnlUtils.getValueQuietly(property, null, principal);
        }
        return value == null ? null : value.toString().trim();
    }

    /** a***@example.com */
    public static String maskEmail(String email) {
        int at = email.indexOf('@');
        return at <= 1 ? "***" + email.substring(Math.max(at, 0)) : email.charAt(0) + "***" + email.substring(at);
    }
}
