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
import org.hibernate.Hibernate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;

/**
 * Clean-room JPA repository implementation of {@link EReferAttachmentDao}.
 *
 * @since 2026-12-19
 */
@Repository
public class JpaEReferAttachmentDao extends AbstractDaoImpl<EReferAttachment> implements EReferAttachmentDao {

    private static final String JPQL_RECENT_BY_DEMOGRAPHIC =
            "SELECT a FROM EReferAttachment a "
                    + "WHERE a.demographicNo = :demographicNo "
                    + "AND a.archived = false "
                    + "AND a.created > :expiry "
                    + "ORDER BY a.created DESC, a.id DESC";

    /**
     * Constructs the repository bound to {@link EReferAttachment}.
     */
    public JpaEReferAttachmentDao() {
        super(EReferAttachment.class);
    }

    @Override
    public EReferAttachment getRecentByDemographic(Integer demographicNo, Date expiry) {
        return findRecentByDemographic(demographicNo, expiry, null);
    }

    @Override
    public EReferAttachment lockRecentByDemographic(Integer demographicNo, Date expiry) {
        return findRecentByDemographic(demographicNo, expiry, LockModeType.PESSIMISTIC_WRITE);
    }

    @Override
    @Transactional
    public void appendRecent(Integer demographicNo, Date expiry, int documentId, String type) {
        if (demographicNo == null || expiry == null || type == null || type.isBlank()) {
            return;
        }
        EReferAttachment parent = lockRecentByDemographic(demographicNo, expiry);
        boolean isNewParent = (parent == null);
        if (isNewParent) {
            parent = new EReferAttachment(demographicNo);
            parent.setAttachments(new ArrayList<>());
            entityManager.persist(parent);
        }

        List<EReferAttachmentData> items = parent.getAttachments();
        if (items == null) {
            items = new ArrayList<>();
            parent.setAttachments(items);
        }

        boolean alreadyQueued = items.stream()
                .filter(Objects::nonNull)
                .anyMatch(item -> Objects.equals(item.getLabId(), documentId)
                        && Objects.equals(item.getLabType(), type));
        if (!alreadyQueued) {
            EReferAttachmentData entry = new EReferAttachmentData(parent, documentId, type);
            items.add(entry);
            if (!isNewParent) {
                entityManager.persist(entry);
            }
        }
    }

    private EReferAttachment findRecentByDemographic(Integer demographicNo, Date expiry, LockModeType lockMode) {
        if (demographicNo == null || expiry == null) {
            return null;
        }
        TypedQuery<EReferAttachment> query = entityManager.createQuery(
                JPQL_RECENT_BY_DEMOGRAPHIC, EReferAttachment.class);
        query.setParameter("demographicNo", demographicNo);
        query.setParameter("expiry", expiry);
        query.setMaxResults(1);
        if (lockMode != null) {
            query.setLockMode(lockMode);
        }
        List<EReferAttachment> results = query.getResultList();
        if (results == null || results.isEmpty()) {
            return null;
        }
        EReferAttachment latest = results.get(0);
        if (latest != null) {
            Hibernate.initialize(latest.getAttachments());
        }
        return latest;
    }
}
