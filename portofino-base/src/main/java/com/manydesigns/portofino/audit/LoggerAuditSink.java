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
package com.manydesigns.portofino.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The default {@link AuditSink}: writes each event as a line of JSON to the {@value #LOGGER_NAME} logger at INFO
 * level, with all its fields and details (including the values). Configure the logging framework to send that
 * logger to a dedicated file or to a SIEM, with the appropriate retention, e.g. with Logback:
 * <pre>
 * &lt;appender name="AUDIT" class="ch.qos.logback.core.rolling.RollingFileAppender"&gt;
 *     &lt;file&gt;logs/audit.log&lt;/file&gt;
 *     &lt;rollingPolicy class="ch.qos.logback.core.rolling.TimeBasedRollingPolicy"&gt;
 *         &lt;fileNamePattern&gt;logs/audit.%d{yyyy-MM-dd}.log&lt;/fileNamePattern&gt;
 *         &lt;maxHistory&gt;365&lt;/maxHistory&gt;
 *     &lt;/rollingPolicy&gt;
 *     &lt;encoder&gt;&lt;pattern&gt;%msg%n&lt;/pattern&gt;&lt;/encoder&gt;
 * &lt;/appender&gt;
 * &lt;logger name="portofino.audit" level="INFO" additivity="false"&gt;
 *     &lt;appender-ref ref="AUDIT" /&gt;
 * &lt;/logger&gt;
 * </pre>
 * Subclasses can choose which events to write by overriding {@link #accept(AuditEvent)}, and what to write by
 * overriding {@link #toMap(AuditEvent)} (e.g. to remove or mask some details) or {@link #format(AuditEvent)}.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class LoggerAuditSink implements AuditSink {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final String LOGGER_NAME = "portofino.audit";

    private static final Logger errorLogger = LoggerFactory.getLogger(LoggerAuditSink.class);

    protected final Logger logger;
    protected final ObjectMapper objectMapper = new ObjectMapper()
            .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    public LoggerAuditSink() {
        this(LoggerFactory.getLogger(LOGGER_NAME));
    }

    public LoggerAuditSink(Logger logger) {
        this.logger = logger;
    }

    public void record(AuditEvent event) {
        if (logger.isInfoEnabled() && accept(event)) {
            logger.info(format(event));
        }
    }

    /**
     * Returns true if the event must be written. The default implementation accepts all events.
     */
    protected boolean accept(AuditEvent event) {
        return true;
    }

    /**
     * Returns the event as a single line.
     */
    protected String format(AuditEvent event) {
        Map<String, Object> map = toMap(event);
        try {
            return objectMapper.writeValueAsString(map);
        } catch (Exception e) {
            //Some detail cannot be serialized as JSON (e.g. a lazy Hibernate proxy): write it as a string
            errorLogger.debug("Could not serialize audit event details", e);
            Map<String, Object> details = new LinkedHashMap<>();
            event.getDetails().forEach((k, v) -> details.put(k, v == null ? null : String.valueOf(v)));
            map.put("details", details);
            try {
                return objectMapper.writeValueAsString(map);
            } catch (Exception e2) {
                return map.toString();
            }
        }
    }

    /**
     * Returns the fields of the event to write; null fields and empty details are omitted.
     */
    protected Map<String, Object> toMap(AuditEvent event) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("timestamp", event.getTimestamp() != null ? event.getTimestamp().toString() : null);
        map.put("category", event.getCategory());
        map.put("action", event.getAction());
        map.put("outcome", event.getOutcome());
        map.put("user", event.getUser());
        map.put("remoteAddress", event.getRemoteAddress());
        map.put("method", event.getMethod());
        map.put("uri", event.getUri());
        map.put("target", event.getTarget());
        map.put("key", event.getKey());
        map.put("message", event.getMessage());
        map.values().removeIf(v -> v == null);
        if (!event.getDetails().isEmpty()) {
            map.put("details", new LinkedHashMap<>(event.getDetails()));
        }
        return map;
    }
}
