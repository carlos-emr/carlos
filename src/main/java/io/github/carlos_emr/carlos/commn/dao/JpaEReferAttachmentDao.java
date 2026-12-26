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

    private static final String JPQL_WAITING =
            "WHERE a.demographicNo = :demographicNo "
                    + "AND a.archived = false "
                    + "AND a.created > :expiry ";
    private static final String JPQL_NEWEST_FIRST =
            "SELECT a FROM EReferAttachment a " + JPQL_WAITING + "ORDER BY a.created DESC, a.id DESC";
    private static final String JPQL_OLDEST_FIRST =
            "SELECT a FROM EReferAttachment a " + JPQL_WAITING + "ORDER BY a.created ASC, a.id ASC";

    /**
     * Constructs the repository bound to {@link EReferAttachment}.
     */
    public JpaEReferAttachmentDao() {
        super(EReferAttachment.class);
    }

    @Override
    public EReferAttachment getRecentByDemographic(Integer demographicNo, Date expiry) {
        return findFirstWaiting(JPQL_NEWEST_FIRST, demographicNo, expiry, null);
    }

    @Override
    public EReferAttachment lockRecentByDemographic(Integer demographicNo, Date expiry) {
        return findFirstWaiting(JPQL_NEWEST_FIRST, demographicNo, expiry, LockModeType.PESSIMISTIC_WRITE);
    }

    @Override
    public EReferAttachment lockOldestByDemographic(Integer demographicNo, Date expiry) {
        return findFirstWaiting(JPQL_OLDEST_FIRST, demographicNo, expiry, LockModeType.PESSIMISTIC_WRITE);
    }

    @Override
    @Transactional
    public int archiveWaiting(Integer demographicNo, Date expiry) {
        return entityManager.createQuery("UPDATE EReferAttachment a SET a.archived = true " + JPQL_WAITING)
                .setParameter("demographicNo", demographicNo)
                .setParameter("expiry", expiry)
                .executeUpdate();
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

    private EReferAttachment findFirstWaiting(String jpql, Integer demographicNo, Date expiry, LockModeType lockMode) {
        if (demographicNo == null || expiry == null) {
            return null;
        }
        TypedQuery<EReferAttachment> query = entityManager.createQuery(
                jpql, EReferAttachment.class);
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
        EReferAttachment first = results.get(0);
        if (first != null) {
            Hibernate.initialize(first.getAttachments());
        }
        return first;
    }
}
