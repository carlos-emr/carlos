/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for the net-of-refunds item payment total.
 *
 * @since 2026-12-10
 * @see BillingOnItemPaymentDao#getNetAmountPaidByItemId(int)
 */
@DisplayName("BillingOnItemPaymentDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("billing")
@Transactional
public class BillingOnItemPaymentDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private BillingOnItemPaymentDao billingOnItemPaymentDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private void persistRow(int itemId, String paid, String refund) {
        BillingOnItemPayment row = new BillingOnItemPayment();
        row.setBillingOnItemId(itemId);
        row.setBillingOnPaymentId(1);
        row.setCh1Id(1);
        row.setPaid(new BigDecimal(paid));
        row.setRefund(new BigDecimal(refund));
        row.setPaymentTimestamp(new Timestamp(System.currentTimeMillis()));
        entityManager.persist(row);
    }

    @Test
    void shouldSubtractRefunds_whenSummingItemPayments() {
        persistRow(11, "60.00", "0.00");
        persistRow(11, "0.00", "10.00");
        entityManager.flush();

        assertThat(billingOnItemPaymentDao.getNetAmountPaidByItemId(11)).isEqualTo(new BigDecimal("50.00"));
    }

    @Test
    void shouldReturnZero_whenItemHasNoPayments() {
        assertThat(billingOnItemPaymentDao.getNetAmountPaidByItemId(12)).isEqualByComparingTo(new BigDecimal("0.00"));
    }
}
