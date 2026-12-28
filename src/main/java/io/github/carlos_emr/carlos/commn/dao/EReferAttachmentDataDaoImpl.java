/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentDataCompositeKey;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Repository;

/**
 * JPA/Hibernate 7 repository implementation for {@link EReferAttachmentDataDao}.
 *
 * <p>Remains non-final with a public no-arg constructor so Spring CGLIB concrete-type injection
 * succeeds for callers requesting {@code EReferAttachmentDataDaoImpl.class}.</p>
 *
 * @since 2026-12-19
 */
@Repository
public class EReferAttachmentDataDaoImpl
        extends AbstractDaoImpl<EReferAttachmentData>
        implements EReferAttachmentDataDao {

    private static final List<String> PARENT_ACCESSOR_NAMES =
            List.of("getEReferAttachment", "geteReferAttachment");

    /**
     * Constructs the repository bound to {@link EReferAttachmentData}.
     */
    public EReferAttachmentDataDaoImpl() {
        super(EReferAttachmentData.class);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public EReferAttachmentData getRecentByDocumentId(
            Integer docId, String type, Integer demographicNo, Date expiry) {
        if (docId == null || type == null || type.isBlank() || demographicNo == null || expiry == null) {
            return null;
        }
        TypedQuery<Object[]> query = entityManager.createQuery(
                "SELECT d, a FROM EReferAttachmentData d JOIN d.eReferAttachment a "
                        + "WHERE d.labId = :docId AND d.labType = :type "
                        + "AND a.demographicNo = :demographicNo "
                        + "AND a.archived = false AND a.created > :expiry "
                        + "ORDER BY a.id ASC",
                Object[].class);
        query.setParameter("docId", docId);
        query.setParameter("type", type);
        query.setParameter("demographicNo", demographicNo);
        query.setParameter("expiry", expiry);
        query.setMaxResults(1);

        List<Object[]> results = query.getResultList();
        if (results.isEmpty()) {
            return null;
        }
        Object[] match = results.get(0);
        EReferAttachmentData attachmentData = (EReferAttachmentData) match[0];
        EReferAttachment parent = (EReferAttachment) match[1];
        if (parent != null) {
            Hibernate.initialize(parent.getAttachments());
        }
        return attachmentData;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void removeFromPendingQueue(EReferAttachmentData data) {
        if (data == null) {
            return;
        }
        EReferAttachment parentRef = resolveParentAttachment(data);
        Integer queueId = parentRef != null ? parentRef.getId() : null;
        Integer labId = data.getLabId();
        String labType = data.getLabType();
        if (queueId == null || labId == null || labType == null) {
            return;
        }

        // Acquire a parent-first pessimistic write lock by ID rather than locking caller-supplied
        // entities, which may be detached across transaction boundaries.
        EReferAttachment lockedParent = entityManager.find(
                EReferAttachment.class, queueId, LockModeType.PESSIMISTIC_WRITE);
        if (lockedParent == null || lockedParent.isArchived()) {
            return;
        }

        // Flush pending changes and detach managed parent/matching child instances before bulk
        // deletes so Hibernate 7 does not attempt composite-key FK nulling or cascade re-persist.
        entityManager.flush();
        detachInitializedMatchingChildren(lockedParent, labId, labType);
        if (parentRef != null && parentRef != lockedParent) {
            detachInitializedMatchingChildren(parentRef, labId, labType);
        }
        entityManager.detach(data);
        entityManager.detach(lockedParent);
        if (parentRef != null && parentRef != lockedParent) {
            entityManager.detach(parentRef);
        }

        Query deleteChild = entityManager.createQuery(
                "DELETE FROM EReferAttachmentData d "
                        + "WHERE d.eReferAttachment.id = :queueId "
                        + "AND d.labId = :labId AND d.labType = :labType");
        deleteChild.setParameter("queueId", queueId);
        deleteChild.setParameter("labId", labId);
        deleteChild.setParameter("labType", labType);
        deleteChild.executeUpdate();
        deleteEmptyBatches(List.of(queueId));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int removeRecentByDocumentId(int docId, String type, int demographicNo, Date expiry) {
        if (docId <= 0 || demographicNo <= 0 || type == null || type.isBlank() || expiry == null) {
            throw new IllegalArgumentException("Invalid pending attachment removal scope");
        }

        TypedQuery<EReferAttachment> lockQuery = entityManager.createQuery(
                "SELECT a FROM EReferAttachment a "
                        + "WHERE a.demographicNo = :demographicNo "
                        + "AND a.archived = false AND a.created > :expiry "
                        + "ORDER BY a.id ASC",
                EReferAttachment.class);
        lockQuery.setParameter("demographicNo", demographicNo);
        lockQuery.setParameter("expiry", expiry);
        lockQuery.setLockMode(LockModeType.PESSIMISTIC_WRITE);

        List<EReferAttachment> lockedParents = lockQuery.getResultList();
        if (lockedParents.isEmpty()) {
            return 0;
        }

        List<Integer> queueIds = new ArrayList<>(lockedParents.size());
        for (EReferAttachment parent : lockedParents) {
            if (parent != null && parent.getId() != null) {
                queueIds.add(parent.getId());
            }
        }
        if (queueIds.isEmpty()) {
            return 0;
        }

        entityManager.flush();
        for (EReferAttachment parent : lockedParents) {
            if (parent != null) {
                detachInitializedMatchingChildren(parent, docId, type);
                entityManager.detach(parent);
            }
        }

        Query deleteChildren = entityManager.createQuery(
                "DELETE FROM EReferAttachmentData d "
                        + "WHERE d.labId = :docId AND d.labType = :type "
                        + "AND d.eReferAttachment.id IN :queueIds");
        deleteChildren.setParameter("docId", docId);
        deleteChildren.setParameter("type", type);
        deleteChildren.setParameter("queueIds", queueIds);
        int removed = deleteChildren.executeUpdate();
        deleteEmptyBatches(queueIds);
        return removed;
    }

    /**
     * Deletes those of the locked batches that hold no item any more: Ocean collects the oldest
     * waiting batch, so an empty one would be handed to the next referral in place of a filled one.
     *
     * <p>The sub-query names the batches by value, never through the alias of the outer delete. The
     * packaged MySQL dialect wraps it in a derived table, where MariaDB does not know that alias
     * (error 1054). One statement, not a read and then a delete: a delete sees an item that another
     * request committed after this transaction's snapshot was taken, a plain read would miss it.</p>
     */
    private void deleteEmptyBatches(List<Integer> queueIds) {
        Query deleteEmpty = entityManager.createQuery(
                "DELETE FROM EReferAttachment a WHERE a.id IN :queueIds AND a.id NOT IN ("
                        + "SELECT d.eReferAttachment.id FROM EReferAttachmentData d "
                        + "WHERE d.eReferAttachment.id IN :queueIds)");
        deleteEmpty.setParameter("queueIds", queueIds);
        deleteEmpty.executeUpdate();
    }

    private void detachInitializedMatchingChildren(
            EReferAttachment parent, Integer labId, String labType) {
        if (!Hibernate.isInitialized(parent)) {
            return;
        }
        List<EReferAttachmentData> children = parent.getAttachments();
        if (children == null || !Hibernate.isInitialized(children)) {
            return;
        }
        for (EReferAttachmentData child : new ArrayList<>(children)) {
            if (child != null
                    && Objects.equals(child.getLabId(), labId)
                    && Objects.equals(child.getLabType(), labType)) {
                entityManager.detach(child);
            }
        }
    }

    private static EReferAttachment resolveParentAttachment(EReferAttachmentData data) {
        EReferAttachment direct = invokeParentAccessor(data);
        if (direct != null) {
            return direct;
        }
        EReferAttachmentDataCompositeKey key = data.getId();
        return key != null ? invokeParentAccessor(key) : null;
    }

    private static EReferAttachment invokeParentAccessor(Object target) {
        for (String methodName : PARENT_ACCESSOR_NAMES) {
            try {
                Method accessor = target.getClass().getMethod(methodName);
                if (EReferAttachment.class.isAssignableFrom(accessor.getReturnType())) {
                    return (EReferAttachment) accessor.invoke(target);
                }
            } catch (NoSuchMethodException _) {
                // Try next public accessor spelling.
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Unable to read parent eReferral attachment", e);
            }
        }
        return null;
    }
}
