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
package com.manydesigns.portofino.persistence.hibernate;

import com.manydesigns.portofino.audit.AuditEvent;
import com.manydesigns.portofino.audit.AuditLog;
import org.apache.commons.configuration2.Configuration;
import org.hibernate.SessionFactory;
import org.hibernate.engine.internal.ForeignKeys;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.*;
import org.hibernate.persister.entity.EntityPersister;
import org.hibernate.type.EntityType;
import org.hibernate.type.Type;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Blob;
import java.sql.Clob;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Records in the audit log the changes to persistent data made through Hibernate (CRUD pages, Groovy code, REST
 * API, etc.), after the transaction is committed: events with category {@value AuditEvent#DATA}, action
 * insert, update or delete, the entity name as target and the identifier as key. The details contain the database
 * name and:
 * <ul>
 *     <li>insert and delete: "values", the values of the properties;</li>
 *     <li>update: "changes", the old and new values of the modified properties.</li>
 * </ul>
 * Changes that were sent to the database but not committed (rollback, failed commit) are recorded with outcome
 * FAILURE.
 *
 * Associations are recorded as the identifier of the associated object; collections are not recorded; binary
 * values and LOBs are replaced by their size or type. The values of properties whose name matches
 * {@value #AUDIT_DATA_MASKED_PROPERTIES} (by default passwords, secrets and tokens) are replaced with
 * {@value #MASK}. What is actually written is decided by the {@link com.manydesigns.portofino.audit.AuditSink}.
 *
 * Changes made with HQL/SQL statements (executeUpdate, native queries) are not recorded.
 *
 * Configuration properties:
 * <ul>
 *     <li>{@value #AUDIT_DATA_ENABLED}: true (default) or false;</li>
 *     <li>{@value #AUDIT_DATA_EXCLUDED_ENTITIES}: regular expression of the names of the entities not to record;</li>
 *     <li>{@value #AUDIT_DATA_MASKED_PROPERTIES}: regular expression of the names of the properties whose values are
 *     masked (default {@value #DEFAULT_MASKED_PROPERTIES}).</li>
 * </ul>
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
public class AuditEventListener
        implements PostCommitInsertEventListener, PostCommitUpdateEventListener, PostCommitDeleteEventListener {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public static final String AUDIT_DATA_ENABLED = "audit.data.enabled";
    public static final String AUDIT_DATA_EXCLUDED_ENTITIES = "audit.data.excluded.entities";
    public static final String AUDIT_DATA_MASKED_PROPERTIES = "audit.data.masked.properties";
    public static final String DEFAULT_MASKED_PROPERTIES = "(?i).*(password|passwd|pwd|secret|token).*";
    public static final String MASK = "***";

    private static final Logger logger = LoggerFactory.getLogger(AuditEventListener.class);

    protected final String databaseName;
    protected final Pattern excludedEntities;
    protected final Pattern maskedProperties;

    public AuditEventListener(String databaseName, Pattern excludedEntities, Pattern maskedProperties) {
        this.databaseName = databaseName;
        this.excludedEntities = excludedEntities;
        this.maskedProperties = maskedProperties;
    }

    /**
     * Registers the listener on the session factory, according to the configuration.
     */
    public static void register(SessionFactory sessionFactory, String databaseName, Configuration configuration) {
        if (!configuration.getBoolean(AUDIT_DATA_ENABLED, true)) {
            return;
        }
        String excluded = configuration.getString(AUDIT_DATA_EXCLUDED_ENTITIES);
        String masked = configuration.getString(AUDIT_DATA_MASKED_PROPERTIES, DEFAULT_MASKED_PROPERTIES);
        AuditEventListener listener = new AuditEventListener(
                databaseName,
                excluded == null || excluded.trim().isEmpty() ? null : Pattern.compile(excluded.trim()),
                masked == null || masked.trim().isEmpty() ? null : Pattern.compile(masked.trim()));
        EventListenerRegistry registry = ((SessionFactoryImplementor) sessionFactory)
                .getServiceRegistry().getService(EventListenerRegistry.class);
        registry.appendListeners(EventType.POST_COMMIT_INSERT, listener);
        registry.appendListeners(EventType.POST_COMMIT_UPDATE, listener);
        registry.appendListeners(EventType.POST_COMMIT_DELETE, listener);
        logger.debug("Audit of data changes enabled for database {}", databaseName);
    }

    public boolean requiresPostCommitHanding(EntityPersister persister) {
        return AuditLog.isEnabled() && !isExcluded(persister);
    }

    protected boolean isExcluded(EntityPersister persister) {
        return excludedEntities != null && excludedEntities.matcher(persister.getEntityName()).matches();
    }

    //Insert

    public void onPostInsert(PostInsertEvent event) {
        recordInsert(event, AuditEvent.Outcome.SUCCESS);
    }

    public void onPostInsertCommitFailed(PostInsertEvent event) {
        recordInsert(event, AuditEvent.Outcome.FAILURE);
    }

    protected void recordInsert(PostInsertEvent event, AuditEvent.Outcome outcome) {
        if (requiresPostCommitHanding(event.getPersister())) {
            record(newEvent("insert", event.getPersister(), event.getId(), outcome)
                    .detail("values", values(event.getPersister(), event.getState(), event.getSession())));
        }
    }

    //Update

    public void onPostUpdate(PostUpdateEvent event) {
        recordUpdate(event, AuditEvent.Outcome.SUCCESS);
    }

    public void onPostUpdateCommitFailed(PostUpdateEvent event) {
        recordUpdate(event, AuditEvent.Outcome.FAILURE);
    }

    protected void recordUpdate(PostUpdateEvent event, AuditEvent.Outcome outcome) {
        EntityPersister persister = event.getPersister();
        if (!requiresPostCommitHanding(persister)) {
            return;
        }
        AuditEvent auditEvent = newEvent("update", persister, event.getId(), outcome);
        Object[] oldState = event.getOldState();
        Object[] state = event.getState();
        if (oldState == null) {
            //Detached object updated without loading it: the previous values are unknown
            auditEvent.detail("values", values(persister, state, event.getSession()));
        } else {
            String[] names = persister.getPropertyNames();
            Type[] types = persister.getPropertyTypes();
            Map<String, Object> changes = new LinkedHashMap<>();
            for (int i = 0; i < names.length; i++) {
                if (types[i].isCollectionType()) {
                    continue;
                }
                Object oldValue = toAuditValue(names[i], types[i], oldState[i], event.getSession());
                Object newValue = toAuditValue(names[i], types[i], state[i], event.getSession());
                if (!Objects.equals(oldValue, newValue) || isDirty(event.getDirtyProperties(), i)) {
                    Map<String, Object> change = new LinkedHashMap<>();
                    change.put("old", oldValue);
                    change.put("new", newValue);
                    changes.put(names[i], change);
                }
            }
            if (changes.isEmpty()) {
                return;
            }
            auditEvent.detail("changes", changes);
        }
        record(auditEvent);
    }

    protected boolean isDirty(int[] dirtyProperties, int index) {
        if (dirtyProperties != null) {
            for (int dirty : dirtyProperties) {
                if (dirty == index) {
                    return true;
                }
            }
        }
        return false;
    }

    //Delete

    public void onPostDelete(PostDeleteEvent event) {
        recordDelete(event, AuditEvent.Outcome.SUCCESS);
    }

    public void onPostDeleteCommitFailed(PostDeleteEvent event) {
        recordDelete(event, AuditEvent.Outcome.FAILURE);
    }

    protected void recordDelete(PostDeleteEvent event, AuditEvent.Outcome outcome) {
        if (requiresPostCommitHanding(event.getPersister())) {
            record(newEvent("delete", event.getPersister(), event.getId(), outcome)
                    .detail("values", values(event.getPersister(), event.getDeletedState(), event.getSession())));
        }
    }

    //Utility methods

    protected AuditEvent newEvent(String action, EntityPersister persister, Object id, AuditEvent.Outcome outcome) {
        return AuditLog.event(AuditEvent.DATA, action)
                .setOutcome(outcome)
                .setTarget(persister.getEntityName())
                .setKey(id == null ? null : String.valueOf(id))
                .detail("database", databaseName);
    }

    protected void record(AuditEvent event) {
        //Never break the request because of the audit log
        try {
            event.record();
        } catch (RuntimeException e) {
            logger.error("Could not record audit event " + event, e);
        }
    }

    protected Map<String, Object> values(EntityPersister persister, Object[] state, EventSource session) {
        Map<String, Object> values = new LinkedHashMap<>();
        if (state == null) {
            return values;
        }
        String[] names = persister.getPropertyNames();
        Type[] types = persister.getPropertyTypes();
        for (int i = 0; i < names.length && i < state.length; i++) {
            if (!types[i].isCollectionType()) {
                values.put(names[i], toAuditValue(names[i], types[i], state[i], session));
            }
        }
        return values;
    }

    /**
     * Converts a property value to the value recorded in the audit log.
     */
    protected Object toAuditValue(String name, Type type, Object value, EventSource session) {
        if (value == null) {
            return null;
        }
        if (maskedProperties != null && maskedProperties.matcher(name).matches()) {
            return MASK;
        }
        if (type.isEntityType()) {
            try {
                Object id = ForeignKeys.getEntityIdentifierIfNotUnsaved(
                        ((EntityType) type).getAssociatedEntityName(), value, session);
                return id == null ? null : String.valueOf(id);
            } catch (Exception e) {
                return null;
            }
        }
        if (value instanceof byte[]) {
            return "<" + ((byte[]) value).length + " bytes>";
        }
        if (value instanceof Blob || value instanceof Clob) {
            return "<" + value.getClass().getSimpleName() + ">";
        }
        return value;
    }
}
