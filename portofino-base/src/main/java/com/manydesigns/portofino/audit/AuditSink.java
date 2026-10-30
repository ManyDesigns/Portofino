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

/**
 * Receives the events of the audit log. Implementations decide what to record (e.g. which categories, fields and
 * values), how (e.g. log, database, message queue, SIEM) and where.
 *
 * Implementations must be thread safe. {@link #record(AuditEvent)} is called synchronously by the thread that
 * performs the audited action: slow destinations should be written asynchronously. Exceptions thrown by sinks are
 * logged and don't interrupt the action.
 *
 * The sink is configured with the {@value AuditLog#AUDIT_SINK_CLASS} property (a class with a public no-argument
 * constructor) or programmatically with {@link AuditLog#setSink(AuditSink)}.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public interface AuditSink {

    void record(AuditEvent event);

}
