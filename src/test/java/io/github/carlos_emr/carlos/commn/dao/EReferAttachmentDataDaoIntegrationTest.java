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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.Date;

import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room JPA integration tests for {@link EReferAttachmentDataDaoImpl}.
 *
 * @since 2026-12-18
 */
@DisplayName("EReferAttachmentDataDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Transactional
public class EReferAttachmentDataDaoIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    private EReferAttachmentDataDaoImpl dao;

    @Autowired
    private EReferAttachmentDao parentDao;

    @Test
    void shouldIsolateByPatientExpiryAndArchivedFlag_whenFetchingRecentByDocumentId() {
        long now = System.currentTimeMillis();
        Date expiry = new Date(now - 60_000L);

        EReferAttachment otherPatient = createAttachment(2001, new Date(now), false, 501, "DOC");
        createAttachment(1001, new Date(now - 120_000L), false, 501, "DOC");
        createAttachment(1001, new Date(now), true, 501, "DOC");
        EReferAttachment matching = createAttachment(1001, new Date(now + 1000L), false, 501, "DOC");
        entityManager.flush();
        entityManager.clear();

        EReferAttachmentData found = dao.getRecentByDocumentId(501, "DOC", 1001, expiry);

        assertThat(found).isNotNull();
        assertThat(found.geteReferAttachment().getId()).isEqualTo(matching.getId());
        assertThat(found.geteReferAttachment().getId()).isNotEqualTo(otherPatient.getId());
        assertThat(Hibernate.isInitialized(found.geteReferAttachment().getAttachments())).isTrue();
        assertThat(dao.getRecentByDocumentId(501, "DOC", 9999, expiry)).isNull();
    }

    @Test
    void shouldPreserveNonEmptyParentAndRemoveEmptyParent_whenRemovingFromPendingQueue() {
        Date created = new Date();
        EReferAttachment parent = new EReferAttachment(3001);
        parent.setCreated(created);
        parent.setAttachments(new ArrayList<>());
        parentDao.persist(parent);

        EReferAttachmentData first = new EReferAttachmentData(parent, 11, "DOC");
        EReferAttachmentData second = new EReferAttachmentData(parent, 12, "LAB");
        parent.getAttachments().add(first);
        parent.getAttachments().add(second);
        dao.persist(first);
        dao.persist(second);
        entityManager.flush();

        dao.removeFromPendingQueue(first);
        entityManager.flush();
        entityManager.clear();

        EReferAttachment afterFirst = parentDao.find(parent.getId());
        assertThat(afterFirst).isNotNull();
        EReferAttachmentData remaining = dao.getRecentByDocumentId(12, "LAB", 3001, new Date(created.getTime() - 5000L));
        assertThat(remaining).isNotNull();

        dao.removeFromPendingQueue(remaining);
        entityManager.flush();
        entityManager.clear();

        assertThat(parentDao.find(parent.getId())).isNull();
    }

    @Test
    void shouldDeleteOnlyMatchingRecentUnarchivedRowsForPatient_whenRemoveRecentByDocumentIdCalled() {
        long now = System.currentTimeMillis();
        Date expiry = new Date(now - 30_000L);

        createAttachment(4001, new Date(now), false, 88, "HRM");
        createAttachment(4001, new Date(now - 60_000L), false, 88, "HRM");
        createAttachment(4001, new Date(now), true, 88, "HRM");
        createAttachment(4002, new Date(now), false, 88, "HRM");
        entityManager.flush();
        entityManager.clear();

        int deleted = dao.removeRecentByDocumentId(88, "HRM", 4001, expiry);

        assertThat(deleted).isEqualTo(1);
        assertThat(dao.getRecentByDocumentId(88, "HRM", 4001, expiry)).isNull();
        assertThat(dao.getRecentByDocumentId(88, "HRM", 4002, expiry)).isNotNull();
    }

    @Test
    void shouldThrowIllegalArgumentException_whenScopeArgumentsAreInvalid() {
        Date expiry = new Date();
        assertThatThrownBy(() -> dao.removeRecentByDocumentId(0, "DOC", 10, expiry))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid pending attachment scope");
        assertThatThrownBy(() -> dao.removeRecentByDocumentId(10, " ", 10, expiry))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.removeRecentByDocumentId(10, "DOC", 0, expiry))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.removeRecentByDocumentId(10, "DOC", 10, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private EReferAttachment createAttachment(
            int demographicNo, Date created, boolean archived, int docId, String type) {
        EReferAttachment parent = new EReferAttachment(demographicNo);
        parent.setCreated(created);
        parent.setArchived(archived);
        parent.setAttachments(new ArrayList<>());
        parentDao.persist(parent);
        EReferAttachmentData data = new EReferAttachmentData(parent, docId, type);
        parent.getAttachments().add(data);
        dao.persist(data);
        return parent;
    }
}
