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
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import java.util.List;

import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;

/**
 * Spring JPA repository for {@link HRMDocumentComment}.
 *
 * @since 2026-12-18
 */
@Repository
public class HRMDocumentCommentDao extends AbstractDaoImpl<HRMDocumentComment> {

    public HRMDocumentCommentDao() {
        super(HRMDocumentComment.class);
    }

    public List<HRMDocumentComment> getCommentsForDocument(Integer documentId) {
        TypedQuery<HRMDocumentComment> query = entityManager.createQuery(
                "SELECT c FROM HRMDocumentComment c WHERE c.hrmDocumentId = :docId "
                        + "AND (c.deleted = false OR c.deleted IS NULL) "
                        + "ORDER BY c.commentTime DESC, c.id DESC",
                HRMDocumentComment.class);
        query.setParameter("docId", documentId);
        return query.getResultList();
    }

    public void deleteComment(Integer commentId) {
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
