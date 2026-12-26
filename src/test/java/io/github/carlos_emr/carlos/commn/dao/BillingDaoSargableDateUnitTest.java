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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.Collections;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for sargable {@code service_date} filtering in {@link BillingDaoImpl}.
 *
 * @since 2026-12-25
 */
@DisplayName("BillingDaoImpl Sargable Date Unit Tests")
@Tag("unit")
@Tag("dao")
@Tag("billing")
class BillingDaoSargableDateUnitTest {

    @Test
    void shouldGenerateSargableServiceDatePredicates_whenDatesAreStandardFormat() {
        BillingDaoImpl dao = new BillingDaoImpl();
        EntityManager em = mock(EntityManager.class);
        Query query = mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyInt(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(Collections.emptyList());
        ReflectionTestUtils.setField(dao, "entityManager", em);

        dao.findByManyThings(null, "all", "2026-03-01", "20260331", null, false, false, false, false);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(em).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getValue())
                .contains("and ((bm.service_date >= ?1 and bm.service_date <= ?2) or ")
                .contains(" else bm.service_date end) >= to_days(?7) and ")
                .contains(" else bm.service_date end) <= to_days(?8) ");
        verify(query).setParameter(1, "20260301");
        verify(query).setParameter(2, "20260331");
        verify(query).setParameter(7, "20260301");
        verify(query).setParameter(8, "20260331");
    }

    @Test
    void shouldFallBackToToDaysPredicates_whenDatesAreNonStandardOrYearZero() {
        BillingDaoImpl dao = new BillingDaoImpl();
        EntityManager em = mock(EntityManager.class);
        Query query = mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyInt(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(Collections.emptyList());
        ReflectionTestUtils.setField(dao, "entityManager", em);

        dao.findByManyThings(null, "all", "2026/03/01", "0000-01-01", "41", false, false, false, false);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(em).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getValue())
                .contains(" else bm.service_date end) >= to_days(?9) and ")
                .contains(" else bm.service_date end) <= to_days(?10) ")
                .contains("and b.demographic_no = ?11");
        verify(query).setParameter(9, "2026/03/01");
        verify(query).setParameter(10, "0000-01-01");
        verify(query).setParameter(11, "41");
    }

    @Test
    void shouldNumberTheParametersInOrder_whenNotSubmittedClaimsAreFiltered() {
        BillingDaoImpl dao = new BillingDaoImpl();
        EntityManager em = mock(EntityManager.class);
        Query query = mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyInt(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(Collections.emptyList());
        ReflectionTestUtils.setField(dao, "entityManager", em);

        dao.findByManyThings("O", "999998", "2026-03-01", "20260331", "41", false, false, false, true);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(em).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getValue())
                .contains(" and bm.billingstatus in (?1, ?2) and b.provider_no = ?3")
                .contains("and ((bm.service_date >= ?4 and bm.service_date <= ?5) or ")
                .contains(" else bm.service_date end) <= to_days(?11) ")
                .contains(" and b.demographic_no = ?12 and b.billingType != ?13");
        verify(query).setParameter(1, "O");
        verify(query).setParameter(2, "I");
        verify(query).setParameter(3, "999998");
        verify(query).setParameter(4, "20260301");
        verify(query).setParameter(11, "20260331");
        verify(query).setParameter(12, "41");
        verify(query).setParameter(13, "ICBC");
    }

    @Test
    void shouldOmitDatePredicates_whenStartAndEndDatesAreNullOrBlank() {
        BillingDaoImpl dao = new BillingDaoImpl();
        EntityManager em = mock(EntityManager.class);
        Query query = mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.getResultList()).thenReturn(Collections.emptyList());
        ReflectionTestUtils.setField(dao, "entityManager", em);

        dao.findByManyThings(null, "all", null, "   ", null, false, false, false, false);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(em).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getValue())
                .doesNotContain("service_date")
                .doesNotContain("to_days(");
    }
}
