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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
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
    void shouldNormalizeIsoAndCompactDates_whenValidAndInMariaDbRange() {
        assertThat(BillingDaoImpl.toYyyyMmDdOrNull(" 2026-03-04 ")).isEqualTo("20260304");
        assertThat(BillingDaoImpl.toYyyyMmDdOrNull("2024-02-29")).isEqualTo("20240229");
        assertThat(BillingDaoImpl.toYyyyMmDdOrNull("0001-01-01")).isEqualTo("00010101");
        assertThat(BillingDaoImpl.toYyyyMmDdOrNull(" 20260304 ")).isEqualTo("20260304");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "   ",
        "2026-3-4",
        "2026/03/04",
        "2026-03/04",
        "2026030",
        "202603045",
        "2026030a",
        "2026030/",
        "\u0662\u0660\u0662\u0666\u0660\u0663\u0660\u0664",
        "0000-01-01",
        "00000101",
        "2026-02-30",
        "20260230"
    })
    void shouldReturnNull_whenDateIsMalformedYearZeroOrNonAscii(String raw) {
        assertThat(BillingDaoImpl.toYyyyMmDdOrNull(raw)).isNull();
    }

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
                .contains("and bm.service_date >= ?1")
                .contains("and bm.service_date >= '00010101' and bm.service_date <= ?2")
                .doesNotContain("to_days(");
        verify(query).setParameter(1, "20260301");
        verify(query).setParameter(2, "20260331");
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

        dao.findByManyThings(null, "all", "2026/03/01", "0000-01-01", null, false, false, false, false);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(em).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getValue())
                .contains("to_days(service_date) >= to_days(?1)")
                .contains("to_days(service_date) <= to_days(?2)");
        verify(query).setParameter(1, "2026/03/01");
        verify(query).setParameter(2, "0000-01-01");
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
