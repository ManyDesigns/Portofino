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
package com.manydesigns.portofino.servlets;

import com.manydesigns.elements.ElementsThreadLocals;
import org.apache.commons.configuration2.Configuration;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reports unexpected errors to users without revealing their details (exception messages often contain SQL,
 * table and column names, file paths or data). The exception is logged with a random error id, and the user is
 * shown a generic message with the id, so that the administrator can find the details in the log.
 *
 * The details can be shown to users, e.g. during development, with the configuration property
 * {@value #ERROR_DETAILS_VISIBLE}.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public final class ErrorDetails {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final String ERROR_DETAILS_VISIBLE = "error.details.visible";
    public static final String ERROR_ID_ATTRIBUTE = "portofino.error.id";

    private static final SecureRandom random = new SecureRandom();
    private static volatile boolean visible;

    private ErrorDetails() {}

    public static void configure(Configuration configuration) {
        visible = configuration.getBoolean(ERROR_DETAILS_VISIBLE, false);
    }

    public static boolean isVisible() {
        return visible;
    }

    public static void setVisible(boolean visible) {
        ErrorDetails.visible = visible;
    }

    public static String newErrorId() {
        byte[] bytes = new byte[4];
        random.nextBytes(bytes);
        return HexFormat.of().withUpperCase().formatHex(bytes);
    }

    /**
     * Logs the exception with a new error id and returns the id.
     */
    public static String log(Logger logger, String message, Throwable e) {
        String errorId = newErrorId();
        logger.warn("{} [error id {}]: {}", message, errorId, ExceptionUtils.getRootCauseMessage(e), e);
        return errorId;
    }

    /**
     * Returns what to show to the user about an error: the root cause if details are visible, otherwise the id.
     */
    public static String describe(String errorId, Throwable e) {
        return visible ? ExceptionUtils.getRootCauseMessage(e) : errorId;
    }

    /**
     * Logs the exception and returns the message to show to the user: a generic message with the error id, or the
     * root cause message if details are visible.
     */
    public static String report(Logger logger, String message, Throwable e) {
        String errorId = log(logger, message, e);
        return getUserMessage(errorId, e);
    }

    public static String getUserMessage(String errorId, Throwable e) {
        if (visible) {
            return ExceptionUtils.getRootCauseMessage(e);
        }
        String key = "an.error.occurred.reference._";
        try {
            String text = ElementsThreadLocals.getText(key, errorId);
            if (text != null && !text.startsWith(key)) {
                return text;
            }
        } catch (RuntimeException notAvailable) {
            //No Elements context, e.g. outside of a request
        }
        return "An error occurred (reference " + errorId + ").";
    }

    /**
     * Logs the exception and returns the body of a REST error response, with the message and the error id.
     */
    public static Map<String, Object> reportAsMap(Logger logger, String message, Throwable e) {
        String errorId = log(logger, message, e);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", getUserMessage(errorId, e));
        body.put("errorId", errorId);
        return body;
    }
}
