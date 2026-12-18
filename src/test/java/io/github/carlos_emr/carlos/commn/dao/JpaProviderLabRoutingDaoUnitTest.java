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

import java.lang.reflect.Method;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link JpaProviderLabRoutingDao}.
 *
 * @since 2026-12-18
 */
@DisplayName("JpaProviderLabRoutingDao Unit Tests")
@Tag("unit")
class JpaProviderLabRoutingDaoUnitTest {

    private EntityManager entityManager;
    private JpaProviderLabRoutingDao dao;

    @BeforeEach
    void setUp() {
        entityManager = mock(EntityManager.class);
        dao = new JpaProviderLabRoutingDao();
        dao.entityManager = entityManager;
    }

    @Test
    void shouldRequireMandatoryTransactionPropagation_onConcurrencyAndTransitionMethods() throws Exception {
        for (Method method : new Method[]{
            JpaProviderLabRoutingDao.class.getMethod("lockRoutingReport", int.class),
            JpaProviderLabRoutingDao.class.getMethod("findRoutingForUpdate", int.class, String.class, String.class),
            JpaProviderLabRoutingDao.class.getMethod("transitionNewRoutingRows", int.class, String.class, String.class, char.class)
        }) {
            Transactional tx = method.getAnnotation(Transactional.class);
            assertThat(tx).as(method.getName()).isNotNull();
            assertThat(tx.propagation()).isEqualTo(Propagation.MANDATORY);
        }
    }

    @Test
    void shouldUpsertCoordinationLockRow_whenLockRoutingReportCalled() {
        Query query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);

        dao.lockRoutingReport(ProviderLabRoutingDao.PROVIDER_LINKING_RULES_LOCK);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getValue())
                .contains("providerLabRoutingLock")
                .contains("ON DUPLICATE KEY UPDATE");
        verify(query).setParameter("labNo", Integer.MIN_VALUE);
        verify(query).executeUpdate();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldLockAndRefreshEachRow_whenFindRoutingForUpdateCalled() {
        TypedQuery<ProviderLabRoutingModel> query = mock(TypedQuery.class);
        ProviderLabRoutingModel row = new ProviderLabRoutingModel("100", 55, "N", "", null, "HL7");
        when(entityManager.createQuery(anyString(), eq(ProviderLabRoutingModel.class))).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.setLockMode(LockModeType.PESSIMISTIC_WRITE)).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(row));

        List<ProviderLabRoutingModel> result = dao.findRoutingForUpdate(55, "HL7", "100");

        assertThat(result).containsExactly(row);
        verify(query).setLockMode(LockModeType.PESSIMISTIC_WRITE);
        verify(entityManager).refresh(row, LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void shouldShortCircuitForStatusNAndUpdateOnlyNewRowsOtherwise_whenTransitionNewRoutingRowsCalled() {
        assertThat(dao.transitionNewRoutingRows(55, "HL7", "100", 'N')).isZero();
        verify(entityManager, never()).createQuery(anyString());

        Query update = mock(Query.class);
        when(entityManager.createQuery(anyString())).thenReturn(update);
        when(update.setParameter(anyString(), any())).thenReturn(update);
        when(update.executeUpdate()).thenReturn(1);

        int changed = dao.transitionNewRoutingRows(55, "HL7", "100", 'A');
        assertThat(changed).isEqualTo(1);
        verify(update).setParameter("targetStatus", "A");
    }

    @Test
    void shouldUseLeftJoinsOmitBlankMdsPidFiltersAndAvoidMaxStatus_whenSearchingMdsResults() {
        Query query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());

        dao.findMdsResultResultDataByManyThings("N", "", "", "", "");

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createNativeQuery(sqlCaptor.capture());
        String sql = sqlCaptor.getValue();
        assertThat(sql)
                .contains("LEFT JOIN mdsMSH")
                .contains("LEFT JOIN mdsPID")
                .contains("SELECT plr.lab_no")
                .contains("GROUP BY plr.id, plr.lab_no, plr.status")
                .doesNotContain("MAX(plr.status)")
                .doesNotContain("pid.patientName LIKE")
                .doesNotContain("pid.healthNumber LIKE");
    }

    @Test
    void shouldShortCircuitInvalidDemographicId_whenFindMdsResultResultDataByDemoIdCalled() {
        assertThat(dao.findMdsResultResultDataByDemoId(null)).isEmpty();
        assertThat(dao.findMdsResultResultDataByDemoId("   ")).isEmpty();
        assertThat(dao.findMdsResultResultDataByDemoId("abc")).isEmpty();
        assertThat(dao.findMdsResultResultDataByDemoId("0")).isEmpty();
        assertThat(dao.findMdsResultResultDataByDemoId("-5")).isEmpty();
        verify(entityManager, never()).createNativeQuery(anyString());

        Query query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());

        dao.findMdsResultResultDataByDemoId(" 42 ");
        verify(query).setParameter("demographicNo", 42);
    }
}
