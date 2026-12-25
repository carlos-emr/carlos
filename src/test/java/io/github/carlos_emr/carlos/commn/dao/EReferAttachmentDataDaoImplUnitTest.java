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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

/**
 * Clean-room unit tests for {@link EReferAttachmentDataDaoImpl}.
 *
 * @since 2026-12-19
 */
@DisplayName("EReferAttachmentDataDaoImpl Unit Tests")
@Tag("unit")
@Tag("dao")
class EReferAttachmentDataDaoImplUnitTest {

    private EntityManager entityManager;
    private EReferAttachmentDataDaoImpl dao;

    @BeforeEach
    void setUp() {
        entityManager = mock(EntityManager.class);
        dao = new EReferAttachmentDataDaoImpl();
        dao.entityManager = entityManager;
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldFilterByPatientArchivedAndExpiryAndInitializeParentAttachments_whenRecentMatchFound() {
        TypedQuery<Object[]> query = mock(TypedQuery.class);
        EReferAttachment parent = mock(EReferAttachment.class);
        EReferAttachmentData matched = mock(EReferAttachmentData.class);
        when(parent.getAttachments()).thenReturn(List.of(matched));
        when(entityManager.createQuery(anyString(), eq(Object[].class))).thenReturn(query);
        when(query.getResultList()).thenReturn(List.<Object[]>of(new Object[] {matched, parent}));

        Date expiry = new Date(1_700_000_000_000L);
        EReferAttachmentData actual = dao.getRecentByDocumentId(42, "DOC", 101, expiry);

        assertThat(actual).isSameAs(matched);
        ArgumentCaptor<String> jpqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createQuery(jpqlCaptor.capture(), eq(Object[].class));
        assertThat(jpqlCaptor.getValue())
                .contains("a.demographicNo = :demographicNo")
                .contains("a.archived = false")
                .contains("a.created > :expiry");
        verify(query).setParameter("docId", 42);
        verify(query).setParameter("type", "DOC");
        verify(query).setParameter("demographicNo", 101);
        verify(query).setParameter("expiry", expiry);
        verify(query).setMaxResults(1);
        verify(parent).getAttachments();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnNull_whenNoMatchingRecentAttachmentExists() {
        TypedQuery<Object[]> query = mock(TypedQuery.class);
        when(entityManager.createQuery(anyString(), eq(Object[].class))).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());

        assertThat(dao.getRecentByDocumentId(42, "DOC", 101, new Date())).isNull();
    }

    @Test
    void shouldLockParentFirstFlushDetachAndRunConditionalBulkDeletes_whenRemovingFromPendingQueue() {
        EReferAttachment detachedParent = mock(EReferAttachment.class);
        when(detachedParent.getId()).thenReturn(77);

        EReferAttachment lockedParent = mock(EReferAttachment.class);
        when(lockedParent.getId()).thenReturn(77);

        TestAttachmentData matchingManagedChild = new TestAttachmentData(lockedParent, 500, "LAB");
        TestAttachmentData siblingChild = new TestAttachmentData(lockedParent, 501, "DOC");
        when(lockedParent.getAttachments()).thenReturn(List.of(matchingManagedChild, siblingChild));

        TestAttachmentData callerDetachedData = new TestAttachmentData(detachedParent, 500, "LAB");

        when(entityManager.find(EReferAttachment.class, 77, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(lockedParent);
        Query deleteChild = mock(Query.class);
        Query deleteParent = mock(Query.class);
        when(entityManager.createQuery(anyString())).thenReturn(deleteChild, deleteParent);
        when(deleteChild.executeUpdate()).thenReturn(1);
        when(deleteParent.executeUpdate()).thenReturn(0);

        dao.removeFromPendingQueue(callerDetachedData);

        verify(entityManager, never()).lock(any(), any());
        InOrder order = inOrder(entityManager, deleteChild, deleteParent);
        order.verify(entityManager).find(EReferAttachment.class, 77, LockModeType.PESSIMISTIC_WRITE);
        order.verify(entityManager).flush();
        order.verify(entityManager).detach(matchingManagedChild);
        order.verify(entityManager).detach(callerDetachedData);
        order.verify(entityManager).detach(lockedParent);
        order.verify(entityManager).detach(detachedParent);
        order.verify(deleteChild).executeUpdate();
        order.verify(deleteParent).executeUpdate();
        verify(entityManager, never()).detach(siblingChild);

        ArgumentCaptor<String> queries = ArgumentCaptor.forClass(String.class);
        verify(entityManager, org.mockito.Mockito.times(2)).createQuery(queries.capture());
        assertThat(queries.getAllValues().get(0)).contains("DELETE FROM EReferAttachmentData");
        assertDeletesOnlyEmptyBatches(queries.getAllValues().get(1));
        verify(deleteParent).setParameter("queueIds", List.of(77));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnZeroWithoutDeleting_whenNoPendingParentMatchesRemoveRecent() {
        TypedQuery<EReferAttachment> lockQuery = mock(TypedQuery.class);
        when(entityManager.createQuery(anyString(), eq(EReferAttachment.class))).thenReturn(lockQuery);
        when(lockQuery.getResultList()).thenReturn(List.of());

        int removed = dao.removeRecentByDocumentId(12, "H", 99, new Date());

        assertThat(removed).isZero();
        verify(lockQuery).setLockMode(LockModeType.PESSIMISTIC_WRITE);
        verify(entityManager, never()).createQuery(anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldLockAscendingDetachAndDeleteItemsBeforeEmptyBatches_whenRemoveRecentMatchesParents() {
        TypedQuery<EReferAttachment> lockQuery = mock(TypedQuery.class);
        EReferAttachment parent1 = mock(EReferAttachment.class);
        EReferAttachment parent2 = mock(EReferAttachment.class);
        when(parent1.getId()).thenReturn(10);
        when(parent2.getId()).thenReturn(20);
        TestAttachmentData matchingChild = new TestAttachmentData(parent1, 12, "H");
        when(parent1.getAttachments()).thenReturn(List.of(matchingChild));
        when(parent2.getAttachments()).thenReturn(List.of());

        when(entityManager.createQuery(anyString(), eq(EReferAttachment.class))).thenReturn(lockQuery);
        when(lockQuery.getResultList()).thenReturn(List.of(parent1, parent2));

        Query deleteChildren = mock(Query.class);
        Query deleteEmpty = mock(Query.class);
        when(entityManager.createQuery(anyString())).thenReturn(deleteChildren, deleteEmpty);
        when(deleteChildren.executeUpdate()).thenReturn(2);
        when(deleteEmpty.executeUpdate()).thenReturn(1);

        Date expiry = new Date(1_700_000_000_000L);
        int deleted = dao.removeRecentByDocumentId(12, "H", 99, expiry);

        assertThat(deleted).isEqualTo(2);
        ArgumentCaptor<String> lockJpql = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createQuery(lockJpql.capture(), eq(EReferAttachment.class));
        assertThat(lockJpql.getValue())
                .contains("ORDER BY a.id ASC")
                .contains("a.demographicNo = :demographicNo")
                .contains("a.archived = false")
                .contains("a.created > :expiry");
        verify(lockQuery).setLockMode(LockModeType.PESSIMISTIC_WRITE);

        InOrder order = inOrder(entityManager, deleteChildren, deleteEmpty);
        order.verify(entityManager).flush();
        order.verify(entityManager).detach(matchingChild);
        order.verify(entityManager).detach(parent1);
        order.verify(entityManager).detach(parent2);
        order.verify(deleteChildren).executeUpdate();
        order.verify(deleteEmpty).executeUpdate();

        ArgumentCaptor<String> deleteJpql = ArgumentCaptor.forClass(String.class);
        verify(entityManager, org.mockito.Mockito.times(2)).createQuery(deleteJpql.capture());
        assertThat(deleteJpql.getAllValues().get(0)).contains("DELETE FROM EReferAttachmentData");
        assertDeletesOnlyEmptyBatches(deleteJpql.getAllValues().get(1));
        verify(deleteChildren).setParameter("queueIds", List.of(10, 20));
        verify(deleteEmpty).setParameter("queueIds", List.of(10, 20));
    }

    /**
     * The sub-query may not use the alias of the outer delete: the packaged dialect wraps it in a
     * derived table, where MariaDB does not know that alias (error 1054).
     */
    private static void assertDeletesOnlyEmptyBatches(String jpql) {
        assertThat(jpql).startsWith("DELETE FROM EReferAttachment a").contains("NOT IN (SELECT");
        assertThat(jpql.substring(jpql.indexOf("(SELECT"))).contains(":queueIds").doesNotContain("a.");
    }

    @Test
    void shouldThrowIllegalArgumentException_whenRemoveRecentScopeIsInvalid() {
        Date now = new Date();
        assertThatThrownBy(() -> dao.removeRecentByDocumentId(0, "H", 10, now))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, "H", -1, now))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, "   ", 10, now))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, "H", 10, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    public static final class TestAttachmentData extends EReferAttachmentData {
        private final EReferAttachment parent;
        private final Integer labId;
        private final String labType;

        private TestAttachmentData(EReferAttachment parent, Integer labId, String labType) {
            this.parent = parent;
            this.labId = labId;
            this.labType = labType;
        }

        public EReferAttachment getEReferAttachment() {
            return parent;
        }

        @Override
        public Integer getLabId() {
            return labId;
        }

        @Override
        public String getLabType() {
            return labType;
        }

        @Override
        public boolean equals(Object other) {
            return this == other;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this);
        }
    }
}
