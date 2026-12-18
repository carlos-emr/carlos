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

import java.lang.reflect.Field;
import java.util.Date;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link EReferAttachmentDataDaoImpl}.
 *
 * @since 2026-12-18
 */
@DisplayName("EReferAttachmentDataDaoImpl Unit Tests")
@Tag("unit")
class EReferAttachmentDataDaoImplUnitTest {

    private EntityManager entityManager;
    private EReferAttachmentDataDaoImpl dao;

    @BeforeEach
    void setUp() throws Exception {
        entityManager = mock(EntityManager.class);
        dao = new EReferAttachmentDataDaoImpl();
        dao.entityManager = entityManager;
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnFirstMatchingRowAndBindPatientFilter_whenRecentAttachmentExists() {
        TypedQuery<EReferAttachmentData> query = mock(TypedQuery.class);
        EReferAttachment parent = new EReferAttachment(42);
        EReferAttachmentData expected = new EReferAttachmentData(parent, 100, "DOC");
        parent.setAttachments(List.of(expected));
        Date expiry = new Date(1_700_000_000_000L);

        when(entityManager.createQuery(anyString(), eq(EReferAttachmentData.class))).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.setMaxResults(1)).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(expected));

        EReferAttachmentData result = dao.getRecentByDocumentId(100, "DOC", 42, expiry);

        assertThat(result).isSameAs(expected);
        verify(query).setParameter("labId", 100);
        verify(query).setParameter("labType", "DOC");
        verify(query).setParameter("demographicNo", 42);
        verify(query).setParameter("expiry", expiry);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnNull_whenNoRecentAttachmentMatchesPatientOrExpiry() {
        TypedQuery<EReferAttachmentData> query = mock(TypedQuery.class);
        when(entityManager.createQuery(anyString(), eq(EReferAttachmentData.class))).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.setMaxResults(1)).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());

        EReferAttachmentData result = dao.getRecentByDocumentId(100, "DOC", 42, new Date());

        assertThat(result).isNull();
    }

    @Test
    void shouldLockParentDetachManagedEntitiesAndRunConditionalDelete_whenRemovingFromPendingQueue() throws Exception {
        EReferAttachment detachedParent = createParentWithId(77, 42);
        EReferAttachmentData detachedData = new EReferAttachmentData(detachedParent, 505, "HRM");

        EReferAttachment lockedParent = createParentWithId(77, 42);
        EReferAttachmentData managedChild = new EReferAttachmentData(lockedParent, 505, "HRM");
        EReferAttachmentData otherChild = new EReferAttachmentData(lockedParent, 506, "LAB");
        lockedParent.setAttachments(List.of(managedChild, otherChild));

        Query deleteChildQuery = mock(Query.class);
        Query deleteParentQuery = mock(Query.class);

        when(entityManager.find(EReferAttachment.class, 77, LockModeType.PESSIMISTIC_WRITE)).thenReturn(lockedParent);
        when(entityManager.contains(detachedData)).thenReturn(false);
        when(entityManager.contains(detachedParent)).thenReturn(false);
        when(entityManager.contains(lockedParent)).thenReturn(true);
        when(entityManager.contains(managedChild)).thenReturn(true);
        when(entityManager.contains(otherChild)).thenReturn(true);
        when(entityManager.createQuery(contains("DELETE FROM EReferAttachmentData"))).thenReturn(deleteChildQuery);
        when(entityManager.createQuery(contains("DELETE FROM EReferAttachment a"))).thenReturn(deleteParentQuery);
        when(deleteChildQuery.setParameter(anyString(), any())).thenReturn(deleteChildQuery);
        when(deleteParentQuery.setParameter(anyString(), any())).thenReturn(deleteParentQuery);

        dao.removeFromPendingQueue(detachedData);

        InOrder order = inOrder(entityManager, deleteChildQuery, deleteParentQuery);
        order.verify(entityManager).find(EReferAttachment.class, 77, LockModeType.PESSIMISTIC_WRITE);
        order.verify(entityManager).flush();
        order.verify(entityManager).detach(managedChild);
        order.verify(entityManager).detach(lockedParent);
        order.verify(deleteChildQuery).executeUpdate();
        order.verify(deleteParentQuery).executeUpdate();
        verify(entityManager, never()).lock(any(), any());
        verify(entityManager, never()).detach(otherChild);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldLockParentsAscendingDetachAndDeleteWithoutRemovingParents_whenRemovingRecentByDocumentId()
            throws Exception {
        TypedQuery<EReferAttachment> parentQuery = mock(TypedQuery.class);
        Query deleteQuery = mock(Query.class);
        EReferAttachment p1 = createParentWithId(11, 42);
        EReferAttachment p2 = createParentWithId(12, 42);
        Date expiry = new Date(1_700_000_000_000L);

        when(entityManager.createQuery(contains("ORDER BY a.id ASC"), eq(EReferAttachment.class)))
                .thenReturn(parentQuery);
        when(parentQuery.setParameter(anyString(), any())).thenReturn(parentQuery);
        when(parentQuery.setLockMode(LockModeType.PESSIMISTIC_WRITE)).thenReturn(parentQuery);
        when(parentQuery.getResultList()).thenReturn(List.of(p1, p2));
        when(entityManager.contains(p1)).thenReturn(true);
        when(entityManager.contains(p2)).thenReturn(true);
        when(entityManager.createQuery(contains("DELETE FROM EReferAttachmentData"))).thenReturn(deleteQuery);
        when(deleteQuery.setParameter(anyString(), any())).thenReturn(deleteQuery);
        when(deleteQuery.executeUpdate()).thenReturn(2);

        int removed = dao.removeRecentByDocumentId(99, "HRM", 42, expiry);

        assertThat(removed).isEqualTo(2);
        verify(parentQuery).setLockMode(LockModeType.PESSIMISTIC_WRITE);
        verify(entityManager).detach(p1);
        verify(entityManager).detach(p2);
        verify(deleteQuery).setParameter("parentIds", List.of(11, 12));
        verify(entityManager, never()).createQuery(contains("DELETE FROM EReferAttachment a"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnZeroWithoutRunningDelete_whenNoMatchingParentQueuesExist() {
        TypedQuery<EReferAttachment> parentQuery = mock(TypedQuery.class);
        when(entityManager.createQuery(contains("ORDER BY a.id ASC"), eq(EReferAttachment.class)))
                .thenReturn(parentQuery);
        when(parentQuery.setParameter(anyString(), any())).thenReturn(parentQuery);
        when(parentQuery.setLockMode(LockModeType.PESSIMISTIC_WRITE)).thenReturn(parentQuery);
        when(parentQuery.getResultList()).thenReturn(List.of());

        int removed = dao.removeRecentByDocumentId(99, "HRM", 42, new Date());

        assertThat(removed).isZero();
        verify(entityManager, never()).createQuery(contains("DELETE FROM"));
    }

    @Test
    void shouldRejectInvalidArguments_whenRemoveRecentByDocumentIdReceivesInvalidScope() {
        Date now = new Date();
        assertThatThrownBy(() -> dao.removeRecentByDocumentId(0, "DOC", 10, now))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, " ", 10, now))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, "DOC", -2, now))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, "DOC", 10, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static EReferAttachment createParentWithId(int id, int demographicNo) throws Exception {
        EReferAttachment parent = new EReferAttachment(demographicNo);
        Field idField = EReferAttachment.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(parent, id);
        return parent;
    }
}
