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

import jakarta.persistence.TypedQuery;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Repository;

/**
 * Spring JPA repository for pending eReferral attachment queue items in {@code erefer_attachment_data}.
 *
 * @since 2026-12-18
 */
@Repository
public class EReferAttachmentDataDaoImpl extends AbstractDaoImpl<EReferAttachmentData> implements EReferAttachmentDataDao {

    public EReferAttachmentDataDaoImpl() {
        super(EReferAttachmentData.class);
    }

    @Override
    public EReferAttachmentData getRecentByDocumentId(Integer docId, String type, Integer demographicNo, Date expiry) {
        TypedQuery<EReferAttachmentData> query = entityManager.createQuery(
                "SELECT d FROM EReferAttachmentData d "
                        + "WHERE d.labId = :docId "
                        + "AND d.labType = :type "
                        + "AND d.eReferAttachment.created > :expiry "
                        + "AND d.eReferAttachment.archived = FALSE "
                        + "AND d.eReferAttachment.demographicNo = :demographicNo "
                        + "ORDER BY d.eReferAttachment.created DESC, d.eReferAttachment.id DESC",
                EReferAttachmentData.class);
        query.setParameter("docId", docId);
        query.setParameter("type", type);
        query.setParameter("expiry", expiry);
        query.setParameter("demographicNo", demographicNo);
        query.setMaxResults(1);

        List<EReferAttachmentData> matches = query.getResultList();
        if (matches.isEmpty()) {
            return null;
        }
        EReferAttachmentData selected = matches.get(0);
        if (selected.geteReferAttachment() != null) {
            Hibernate.initialize(selected.geteReferAttachment().getAttachments());
        }
        return selected;
    }

    @Override
    public void removeFromPendingQueue(EReferAttachmentData data) {
        if (data == null || data.geteReferAttachment() == null || data.geteReferAttachment().getId() == null) {
            return;
        }
        EReferAttachment parent = data.geteReferAttachment();
        Integer queueId = parent.getId();
        Integer documentId = data.getLabId();
        String type = data.getLabType();

        // Flush pending changes and detach both entities before bulk JPQL deletion so
        // Hibernate 7 does not attempt composite-key FK nulling or CascadeType.PERSIST re-saves.
        entityManager.flush();
        entityManager.detach(data);
        entityManager.detach(parent);

        entityManager.createQuery(
                        "DELETE FROM EReferAttachmentData d "
                                + "WHERE d.eReferAttachment.id = :queue "
                                + "AND d.labId = :document "
                                + "AND d.labType = :type")
                .setParameter("queue", queueId)
                .setParameter("document", documentId)
                .setParameter("type", type)
                .executeUpdate();

        entityManager.createQuery(
                        "DELETE FROM EReferAttachment q "
                                + "WHERE q.id = :queue "
                                + "AND NOT EXISTS ("
                                + "SELECT d.labId FROM EReferAttachmentData d WHERE d.eReferAttachment.id = :queue)")
                .setParameter("queue", queueId)
                .executeUpdate();
    }

    @Override
    public int removeRecentByDocumentId(int docId, String type, int demographicNo, Date expiry) {
        if (docId <= 0 || demographicNo <= 0 || type == null || type.isBlank() || expiry == null) {
            throw new IllegalArgumentException("Invalid pending attachment scope");
        }
        return entityManager.createQuery(
                        "DELETE FROM EReferAttachmentData d "
                                + "WHERE d.labId = :doc "
                                + "AND d.labType = :type "
                                + "AND d.eReferAttachment.id IN ("
                                + "SELECT e.id FROM EReferAttachment e "
                                + "WHERE e.demographicNo = :patient "
                                + "AND e.archived = FALSE "
                                + "AND e.created > :expiry)")
                .setParameter("doc", docId)
                .setParameter("type", type)
                .setParameter("patient", demographicNo)
                .setParameter("expiry", expiry)
                .executeUpdate();
    }
}
