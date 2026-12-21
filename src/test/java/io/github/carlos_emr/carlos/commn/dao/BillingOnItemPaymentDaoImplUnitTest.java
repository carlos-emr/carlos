/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.commn.dao;

import jakarta.persistence.EntityManager;
import jakarta.persistence.NoResultException;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("BillingOnItemPaymentDaoImpl")
@Tag("unit")
@Tag("dao")
class BillingOnItemPaymentDaoImplUnitTest {

    private BillingOnItemPaymentDaoImpl dao;
    private EntityManager entityManager;
    private Query query;

    @BeforeEach
    void setUp() throws Exception {
        dao = new BillingOnItemPaymentDaoImpl();
        entityManager = mock(EntityManager.class);
        query = mock(Query.class);

        java.lang.reflect.Field entityManagerField = AbstractDaoImpl.class.getDeclaredField("entityManager");
        entityManagerField.setAccessible(true);
        entityManagerField.set(dao, entityManager);

        when(entityManager.createQuery(anyString())).thenReturn(query);
        when(query.setParameter(eq(1), eq(123))).thenReturn(query);
    }

    @Test
    void shouldReturnZero_whenNoPaymentRowExistsForItem() {
        when(query.getSingleResult()).thenThrow(new NoResultException("no payment"));

        assertThat(dao.getNetAmountPaidByItemId(123)).isEqualByComparingTo(new BigDecimal("0.00"));
    }

    @Test
    void shouldReturnZero_whenSumsAreNull() {
        when(query.getSingleResult()).thenReturn(new Object[]{null, null});

        assertThat(dao.getNetAmountPaidByItemId(123)).isEqualByComparingTo(new BigDecimal("0.00"));
    }

    @Test
    void shouldSubtractRefund_whenBothSumsPresent() {
        when(query.getSingleResult()).thenReturn(new Object[]{new BigDecimal("60.00"), new BigDecimal("10.00")});

        assertThat(dao.getNetAmountPaidByItemId(123)).isEqualTo(new BigDecimal("50.00"));
    }

    @Test
    void shouldPropagateRuntimeFailure_whenAmountQueryFailsForReasonOtherThanNoResult() {
        when(query.getSingleResult()).thenThrow(new IllegalStateException("database unavailable"));

        assertThatThrownBy(() -> dao.getNetAmountPaidByItemId(123))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("database unavailable");
    }

    @Test
    void shouldDeleteAllItemPaymentRows_forPaymentId() {
        when(query.executeUpdate()).thenReturn(2);

        int deleted = dao.deleteByPaymentId(123);

        assertThat(deleted).isEqualTo(2);
        verify(entityManager).createQuery(
                "delete from BillingOnItemPayment boip where boip.billingOnPaymentId = ?1");
        verify(query).setParameter(1, 123);
        verify(query).executeUpdate();
    }
}
