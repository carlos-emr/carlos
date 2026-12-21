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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnClaimLoader.ItemReportRow;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimItemDto;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * The settle date Billing History shows for a third-party invoice created in CARLOS.
 *
 * <p>Invoice creation ({@link BillingOnClaimPersister#add3rdBillExt}) links every
 * {@code billing_on_ext} row, {@code payDate} included, to the creation payment. A later payment
 * writes its date with {@link BillingONExtDao#setExtItem}, which changes invoice-level rows only and
 * so adds one beside the creation row. The settle date must be the later payment's date.</p>
 *
 * @since 2026-12-09
 */
@DisplayName("BillingOnClaimLoader settle date for invoices created in CARLOS")
@Tag("integration")
@Tag("billing")
@ContextConfiguration(locations = "classpath:test-billing-on-claim-persister-context.xml")
class BillingOnClaimLoaderSettleDateIntegrationTest extends CarlosTestBase {

    private static final int DEMOGRAPHIC_NO = 700001;
    private static final String PROVIDER_NO = "999998";
    private static final String LATER_PAYMENT_DATE = "2026-12-31 16:45:00";

    @Autowired
    private BillingOnClaimPersister persister;

    @Autowired
    private BillingONCHeader1Dao headerDao;

    @Autowired
    private BillingONExtDao extDao;

    @Autowired
    private BillingOnItemPaymentDao itemPaymentDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    @Transactional
    void shouldShowLaterPaymentDateAsSettleDate_whenInvoiceCreatedInCarlosIsPaidAgain() {
        int billingNo = createThirdPartyInvoice("20.00");
        String creationPayDate = payDateRows(billingNo).get(0).getValue();
        assertThat(creationPayDate).isNotEqualTo(LATER_PAYMENT_DATE);

        // A later payment records its date as BillingCorrectionService.createPaymentAndMergeHeader does.
        extDao.setExtItem(billingNo, DEMOGRAPHIC_NO, BillingONExtDao.KEY_PAY_DATE, LATER_PAYMENT_DATE,
                new Date(), '1');
        hibernateTemplate.flush();
        entityManager.flush();
        entityManager.clear();

        // The creation row stays linked to the creation payment; the later date is an invoice-level row.
        assertThat(payDateRows(billingNo))
                .extracting(BillingONExt::getValue)
                .containsExactly(LATER_PAYMENT_DATE, creationPayDate);

        String billingDate = new SimpleDateFormat("yyyy-MM-dd").format(new Date());
        List<BillingClaimHeaderDto> bills = loader().getBillWithSorting(new String[]{"PAT"}, "O", PROVIDER_NO,
                billingDate, billingDate, String.valueOf(DEMOGRAPHIC_NO), null, null, null, null, null);

        assertThat(bills).singleElement()
                .extracting(BillingClaimHeaderDto::settleDate)
                .isEqualTo(LATER_PAYMENT_DATE);
    }

    @Test
    @Transactional
    void shouldReportSignedItemNet_whenRefundIsAllocatedToAnotherItem() {
        int billingNo = createThirdPartyInvoice("0.00");
        BillingONCHeader1 header = entityManager.find(BillingONCHeader1.class, billingNo);
        header.setPaid(new BigDecimal("50.00"));
        BillingONItem first = reportItem(billingNo, "A001A");
        BillingONItem second = reportItem(billingNo, "A007A");
        itemPayment(header, first, "60.00", "0.00");
        itemPayment(header, second, "0.00", "10.00");
        hibernateTemplate.flush();
        entityManager.flush();
        entityManager.clear();

        String day = new SimpleDateFormat("yyyy-MM-dd").format(header.getBillingDate());
        List<ItemReportRow> sorted = loader().getItemReportWithSorting(new String[]{"PAT"}, "O", PROVIDER_NO,
                day, day, String.valueOf(DEMOGRAPHIC_NO), List.of("A001A", "A007A"), null, null, null,
                "ServiceDate", "asc", day, day, null);
        assertReportedItems(sorted, first.getId(), second.getId());
        List<ItemReportRow> simple = loader().getItemReport("PAT", "O", PROVIDER_NO,
                day, day, String.valueOf(DEMOGRAPHIC_NO), "", "", "");
        assertReportedItems(simple, first.getId(), second.getId());
    }

    private void assertReportedItems(List<ItemReportRow> rows, int first, int second) {
        assertThat(rows).extracting(row -> row.header().billingOnItemId(), ItemReportRow::paidForReport)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(String.valueOf(first), "60.00"),
                        org.assertj.core.groups.Tuple.tuple(String.valueOf(second), "-10.00"));
        assertThat(rows.stream().map(ItemReportRow::itemNetPaid).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("50.00");
    }

    private BillingONItem reportItem(int billingNo, String code) {
        BillingONItem row = new BillingONItem();
        row.setCh1Id(billingNo);
        row.setServiceCode(code);
        row.setFee("50.00");
        row.setServiceCount("1");
        row.setServiceDate(new Date());
        row.setStatus("O");
        entityManager.persist(row);
        return row;
    }

    private void itemPayment(BillingONCHeader1 header, BillingONItem item, String paid, String refunded) {
        Date now = new Date();
        BillingONPayment payment = new BillingONPayment();
        payment.setBillingNo(header.getId());
        payment.setBillingOnCheader1(header);
        payment.setPaymentDate(now);
        payment.setPaymentTypeId(1);
        payment.setTotal_payment(new BigDecimal(paid));
        payment.setTotal_refund(new BigDecimal(refunded));
        entityManager.persist(payment);
        BillingOnItemPayment allocation = new BillingOnItemPayment();
        allocation.setCh1Id(header.getId());
        allocation.setBillingOnPaymentId(payment.getId());
        allocation.setBillingOnItemId(item.getId());
        allocation.setPaymentTimestamp(new Timestamp(now.getTime()));
        allocation.setPaid(new BigDecimal(paid));
        allocation.setRefund(new BigDecimal(refunded));
        entityManager.persist(allocation);
    }

    /** Creates a header and its ext rows the way the review page's save does. */
    private int createThirdPartyInvoice(String paidAtCreation) {
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setHeaderId(0);
        header.setDemographicNo(DEMOGRAPHIC_NO);
        header.setProviderNo(PROVIDER_NO);
        header.setStatus("O");
        header.setBillingDate(new Date());
        header.setBillingTime(new Date());
        header.setPayProgram("PAT");
        header.setVisitType("00");
        header.setTotal(new BigDecimal("100.00"));
        header.setPaid(new BigDecimal(paidAtCreation));
        header.setApptProviderNo(PROVIDER_NO);
        header.setCreator(PROVIDER_NO);
        header.setAppointmentNo(0);
        header.setFaciltyNum("0001");
        entityManager.persist(header);
        entityManager.flush();
        int billingNo = header.getId();

        Map<String, String> values = new HashMap<>();
        values.put("demographic_no", String.valueOf(DEMOGRAPHIC_NO));
        values.put("total_payment", paidAtCreation);
        values.put("total_discount", "0.00");
        values.put("payMethod", "1");
        ArrayList<Object> envelope = new ArrayList<>();
        envelope.add(new BillingClaimHeaderDto().withId(String.valueOf(billingNo)).withCreator(PROVIDER_NO));
        envelope.add(List.<BillingClaimItemDto>of());
        assertThat(persister.add3rdBillExt(values, billingNo, envelope)).isTrue();
        hibernateTemplate.flush();
        entityManager.flush();
        entityManager.clear();

        // Precondition: creation linked its payDate row to the creation payment.
        assertThat(payDateRows(billingNo)).singleElement()
                .satisfies(row -> assertThat(row.getPaymentId()).isNotNull().isNotZero());
        return billingNo;
    }

    /** The invoice's payDate rows, newest first. */
    private List<BillingONExt> payDateRows(int billingNo) {
        return extDao.findByBillingNoAndKey(billingNo, BillingONExtDao.KEY_PAY_DATE);
    }

    private BillingOnClaimLoader loader() {
        return new BillingOnClaimLoader(mock(ClinicLocationDao.class), headerDao, extDao,
                mock(BillingONPaymentDao.class), mock(BillingServiceDao.class), itemPaymentDao,
                mock(BillingPercLimitDao.class), mock(BillingPaymentTypeDao.class), mock(ProviderDao.class),
                mock(BillingONItemDao.class), mock(CtlBillingServiceDao.class));
    }
}
