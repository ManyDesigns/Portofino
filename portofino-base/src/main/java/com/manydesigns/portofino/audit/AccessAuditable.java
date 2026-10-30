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

import java.lang.reflect.Method;

/**
 * Implemented by actions and resources that can describe the data read by a request, for the access events of the
 * audit log (category {@value AuditEvent#ACCESS}). E.g. a CRUD page sets the action (read, search), the key of the
 * object read or the keys of the objects found, and the search criteria.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public interface AccessAuditable {

    /**
     * Adds to the event the description of the data read by the handler. Called after the handler has run.
     */
    void describeAccess(AuditEvent event, Method handler);

}
