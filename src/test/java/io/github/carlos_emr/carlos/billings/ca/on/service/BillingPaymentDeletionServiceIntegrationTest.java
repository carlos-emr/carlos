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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.math.BigDecimal;
import java.util.Date;

import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link BillingPaymentDeletionService} against H2 with the real payment, header and ext DAOs:
 * deleting a payment takes its discount off the invoice's {@code discount} row as
 * {@code getAccountVal} reads it back, and a deletion that would leave net paid below zero is
 * refused with every row left as it was (#7154 C1).
 *
 * <p>The item-payment DAO is a mock: {@code BillingOnItemPayment} is not in the test persistence
 * unit, and the allocation rows are not what these tests check.</p>
 *
 * @since 2026-12-10
 */
@DisplayName("BillingPaymentDeletionService integration")
@Tag("integration")
@Tag("billing")
@Transactional
public class BillingPaymentDeletionServiceIntegrationTest extends CarlosTestBase {

    @Autowired
    private BillingONCHeader1Dao headerDao;
    @Autowired
    private BillingONPaymentDao paymentDao;
    @Autowired
    private BillingONExtDao extDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private BillingOnItemPaymentDao itemPaymentDao;
    private BillingPaymentDeletionService service;
    private BillingONCHeader1 header;

    @BeforeEach
    void setUp() {
        itemPaymentDao = Mockito.mock(BillingOnItemPaymentDao.class);
        service = new BillingPaymentDeletionService(paymentDao, headerDao, extDao, itemPaymentDao);

        header = new BillingONCHeader1();
        header.setHeaderId(0);
        header.setDemographicNo(1);
        header.setProviderNo("999998");
        header.setStatus("O");
        header.setBillingDate(new Date());
        header.setBillingTime(new Date());
        header.setPayProgram("PAT");
        header.setVisitType("00");
        header.setTotal(new BigDecimal("100.00"));
        header.setApptProviderNo("999998");
        header.setCreator("999998");
        header.setAppointmentNo(0);
        header.setFaciltyNum("0001");
    }

    @Test
    @DisplayName("deleting a discounted payment takes its discount off the invoice")
    void shouldTakeDiscountOffInvoice_whenDiscountedPaymentDeleted() {
        header.setPaid(new BigDecimal("60.00"));
        entityManager.persist(header);
        BillingONPayment discounted = payment("40.00", "0.00", "5.00");
        payment("20.00", "0.00", "0.00");
        account(BillingONExtDao.KEY_PAYMENT, "60.00");
        account(BillingONExtDao.KEY_DISCOUNT, "5.00");
        flushAndClear();

        service.deletePayment(discounted.getId());
        flushAndClear();

        assertThat(paymentDao.find(discounted.getId())).isNull();
        assertThat(headerDao.find(header.getId()).getPaid()).isEqualByComparingTo("20.00");
        assertThat(extDao.getAccountVal(header.getId(), BillingONExtDao.KEY_PAYMENT)).isEqualByComparingTo("20.00");
        assertThat(extDao.getAccountVal(header.getId(), BillingONExtDao.KEY_DISCOUNT)).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("a deletion that would leave net paid below zero changes nothing")
    void shouldLeaveEveryRow_whenDeletionWouldLeaveNetPaidBelowZero() {
        header.setPaid(new BigDecimal("50.00"));
        entityManager.persist(header);
        BillingONPayment paid = payment("60.00", "0.00", "0.00");
        payment("0.00", "10.00", "0.00");
        account(BillingONExtDao.KEY_PAYMENT, "50.00");
        account(BillingONExtDao.KEY_REFUND, "10.00");
        flushAndClear();

        assertThatThrownBy(() -> service.deletePayment(paid.getId()))
                .isInstanceOf(BillingValidationException.class)
                .hasMessage("Delete the refunds recorded after this payment first.");
        flushAndClear();

        assertThat(paymentDao.find(paid.getId())).isNotNull();
        assertThat(headerDao.find(header.getId()).getPaid()).isEqualByComparingTo("50.00");
        assertThat(extDao.getAccountVal(header.getId(), BillingONExtDao.KEY_PAYMENT)).isEqualByComparingTo("50.00");
        assertThat(extDao.getAccountVal(header.getId(), BillingONExtDao.KEY_REFUND)).isEqualByComparingTo("10.00");
        Mockito.verifyNoInteractions(itemPaymentDao);
    }

    private BillingONPayment payment(String paid, String refund, String discount) {
        BillingONPayment row = new BillingONPayment();
        row.setBillingNo(header.getId());
        row.setPaymentDate(new Date());
        row.setTotal_payment(new BigDecimal(paid));
        row.setTotal_refund(new BigDecimal(refund));
        row.setTotal_discount(new BigDecimal(discount));
        row.setTotal_credit(new BigDecimal("0.00"));
        paymentDao.persist(row);
        return row;
    }

    /** The invoice-level account row of {@code key}, written the way every save writes it. */
    private void account(String key, String value) {
        extDao.setExtItem(header.getId(), 1, key, value, new Date(), '1');
    }

    private void flushAndClear() {
        entityManager.flush();
        hibernateTemplate.flush();
        entityManager.clear();
    }
}
