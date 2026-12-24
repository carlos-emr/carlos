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
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import jakarta.persistence.TypedQuery;
import java.util.Collections;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * Persistence repository for {@link HRMDocumentComment} annotations.
 *
 * @since 2026-12-19
 */
@Repository
public class HRMDocumentCommentDao extends AbstractDaoImpl<HRMDocumentComment> {

    /**
     * Constructs the repository bound to {@link HRMDocumentComment}.
     */
    public HRMDocumentCommentDao() {
        super(HRMDocumentComment.class);
    }

    /**
     * Returns all non-deleted comments for {@code documentId}, ordered newest-first
     * with a deterministic primary-key descending tie-breaker.
     *
     * @param documentId Integer owning HRM document ID
     * @return List of non-deleted {@link HRMDocumentComment} rows
     */
    public List<HRMDocumentComment> getCommentsForDocument(Integer documentId) {
        if (documentId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentComment> query = entityManager.createQuery(
                "SELECT c FROM HRMDocumentComment c "
                        + "WHERE c.hrmDocumentId = :documentId "
                        + "AND (c.deleted = false OR c.deleted IS NULL) "
                        + "ORDER BY c.commentTime DESC, c.id DESC",
                HRMDocumentComment.class);
        query.setParameter("documentId", documentId);
        return query.getResultList();
    }

    /**
     * Soft-deletes a comment by primary key when present; acts as a safe no-op if absent.
     *
     * @param commentId Integer primary key of the comment to soft-delete
     */
    public void softDeleteComment(Integer commentId) {
        if (commentId == null) {
            return;
        }
        HRMDocumentComment existing = find(commentId);
        if (existing != null) {
            existing.setDeleted(Boolean.TRUE);
            merge(existing);
        }
    }
}
