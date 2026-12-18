/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;

import org.hibernate.Hibernate;
import org.springframework.stereotype.Repository;

/**
 * JPA repository for pending eReferral attachment queue items stored in
 * {@code erefer_attachment_data} and {@code erefer_attachment}.
 *
 * <p>Uses parent-first {@link LockModeType#PESSIMISTIC_WRITE} locking and explicit
 * persistence-context detachment prior to bulk deletes so Hibernate 7 never attempts
 * composite-key foreign-key nulling or re-persists deleted attachments via
 * {@code CascadeType.PERSIST}.</p>
 *
 * @since 2026-12-18
 */
@Repository
public class EReferAttachmentDataDaoImpl extends AbstractDaoImpl<EReferAttachmentData>
        implements EReferAttachmentDataDao {

    public EReferAttachmentDataDaoImpl() {
        super(EReferAttachmentData.class);
    }

    @Override
    public EReferAttachmentData getRecentByDocumentId(
            Integer docId, String type, Integer demographicNo, Date expiry) {
        if (docId == null || type == null || type.isBlank() || demographicNo == null || expiry == null) {
            return null;
        }
        String jpql = "SELECT d FROM EReferAttachmentData d JOIN d.eReferAttachment a "
                + "WHERE d.labId = :labId AND d.labType = :labType "
                + "AND a.demographicNo = :demographicNo AND a.archived = false AND a.created > :expiry "
                + "ORDER BY a.created DESC, a.id DESC";
        TypedQuery<EReferAttachmentData> query = entityManager.createQuery(jpql, EReferAttachmentData.class);
        query.setParameter("labId", docId);
        query.setParameter("labType", type);
        query.setParameter("demographicNo", demographicNo);
        query.setParameter("expiry", expiry);
        query.setMaxResults(1);

        List<EReferAttachmentData> matches = query.getResultList();
        if (matches.isEmpty()) {
            return null;
        }
        EReferAttachmentData row = matches.getFirst();
        if (row.geteReferAttachment() != null) {
            Hibernate.initialize(row.geteReferAttachment().getAttachments());
        }
        return row;
    }

    @Override
    public void removeFromPendingQueue(EReferAttachmentData data) {
        if (data == null || data.geteReferAttachment() == null || data.geteReferAttachment().getId() == null) {
            return;
        }
        Integer queueId = data.geteReferAttachment().getId();
        Integer labId = data.getLabId();
        String labType = data.getLabType();

        EReferAttachment lockedParent = entityManager.find(
                EReferAttachment.class, queueId, LockModeType.PESSIMISTIC_WRITE);
        entityManager.flush();

        detachIfManaged(data);
        detachIfManaged(data.geteReferAttachment());
        detachParentAndMatchingChildren(lockedParent, labId, labType);

        entityManager.createQuery(
                "DELETE FROM EReferAttachmentData d "
                        + "WHERE d.eReferAttachment.id = :queueId AND d.labId = :labId AND d.labType = :labType")
                .setParameter("queueId", queueId)
                .setParameter("labId", labId)
                .setParameter("labType", labType)
                .executeUpdate();

        entityManager.createQuery(
                "DELETE FROM EReferAttachment a "
                        + "WHERE a.id = :queueId AND NOT EXISTS ("
                        + "SELECT 1 FROM EReferAttachmentData d WHERE d.eReferAttachment.id = a.id)")
                .setParameter("queueId", queueId)
                .executeUpdate();
    }

    @Override
    public int removeRecentByDocumentId(int docId, String type, int demographicNo, Date expiry) {
        if (docId <= 0 || demographicNo <= 0 || type == null || type.isBlank() || expiry == null) {
            throw new IllegalArgumentException("Invalid pending attachment removal scope");
        }
        TypedQuery<EReferAttachment> parentQuery = entityManager.createQuery(
                "SELECT a FROM EReferAttachment a "
                        + "WHERE a.demographicNo = :demographicNo AND a.archived = false AND a.created > :expiry "
                        + "ORDER BY a.id ASC",
                EReferAttachment.class);
        parentQuery.setParameter("demographicNo", demographicNo);
        parentQuery.setParameter("expiry", expiry);
        parentQuery.setLockMode(LockModeType.PESSIMISTIC_WRITE);

        List<EReferAttachment> lockedParents = parentQuery.getResultList();
        if (lockedParents.isEmpty()) {
            return 0;
        }

        List<Integer> parentIds = new ArrayList<>(lockedParents.size());
        for (EReferAttachment parent : lockedParents) {
            if (parent.getId() != null) {
                parentIds.add(parent.getId());
            }
            detachParentAndMatchingChildren(parent, docId, type);
        }
        if (parentIds.isEmpty()) {
            return 0;
        }

        return entityManager.createQuery(
                "DELETE FROM EReferAttachmentData d "
                        + "WHERE d.labId = :labId AND d.labType = :labType "
                        + "AND d.eReferAttachment.id IN :parentIds")
                .setParameter("labId", docId)
                .setParameter("labType", type)
                .setParameter("parentIds", parentIds)
                .executeUpdate();
    }

    private void detachParentAndMatchingChildren(EReferAttachment parent, Integer labId, String labType) {
        if (parent == null) {
            return;
        }
        if (Hibernate.isInitialized(parent.getAttachments()) && parent.getAttachments() != null) {
            for (EReferAttachmentData child : parent.getAttachments()) {
                if (child != null
                        && Objects.equals(child.getLabId(), labId)
                        && Objects.equals(child.getLabType(), labType)) {
                    detachIfManaged(child);
                }
            }
        }
        detachIfManaged(parent);
    }

    private void detachIfManaged(Object entity) {
        if (entity != null && entityManager.contains(entity)) {
            entityManager.detach(entity);
        }
    }
}
