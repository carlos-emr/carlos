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
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link BillingONExtDao} covering full method coverage
 * matching the legacy {@code BillingONExtDaoTest}.
 *
 * <p>Tests cover getPayment, getRefund, getRemitTo, getBillTo, getBillToInactive,
 * and find operations.</p>
 *
 * @since 2026-03-07
 * @see BillingONExtDao
 */
@DisplayName("BillingONExt Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("billing")
@Transactional
public class BillingONExtDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private BillingONExtDao dao;

    @Autowired
    private BillingONPaymentDao paymentDao;

    @Autowired
    private BillingONCHeader1Dao cHeader1Dao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    /** Parent header record satisfying the FK constraint on BillingONPayment.billingNo. */
    private BillingONCHeader1 parentHeader;

    @BeforeEach
    void createParentHeader() {
        parentHeader = new BillingONCHeader1();
        parentHeader.setHeaderId(0);
        parentHeader.setDemographicNo(1);
        parentHeader.setProviderNo("111111");
        parentHeader.setStatus("O");
        cHeader1Dao.persist(parentHeader);
        hibernateTemplate.flush();
    }

    // --- getPayment tests ---

    @Test
    @Tag("read")
    @DisplayName("should return valid payment amount when matching ext record exists")
    void shouldReturnPayment_whenValidDataProvided() throws Exception {
        BillingONPayment paymentRecord = new BillingONPayment();
        paymentRecord.setBillingNo(parentHeader.getId());
        paymentRecord.setPaymentDate(new Date());
        paymentDao.persist(paymentRecord);
        hibernateTemplate.flush();

        BillingONExt extraBillingPayment = new BillingONExt();
        extraBillingPayment.setBillingNo(parentHeader.getId());
        extraBillingPayment.setKeyVal("payment");
        extraBillingPayment.setValue("10");
        extraBillingPayment.setPaymentId(paymentRecord.getId());

        dao.persist(extraBillingPayment);
        hibernateTemplate.flush();

        BigDecimal payment = dao.getPayment(paymentRecord);
        assertThat(payment).isEqualTo(new BigDecimal("10"));
    }

    @Test
    @Tag("read")
    @DisplayName("should return zero when no matching payment ext records exist")
    void shouldReturnZeroPayment_whenNoMatchingRecordsExist() throws Exception {
        BillingONPayment paymentRecord = new BillingONPayment();
        paymentRecord.setBillingNo(parentHeader.getId());
        paymentRecord.setPaymentDate(new Date());
        paymentDao.persist(paymentRecord);
        hibernateTemplate.flush();

        BillingONExt extraBillingPayment = new BillingONExt();
        extraBillingPayment.setPaymentId(paymentRecord.getId());
        extraBillingPayment.setBillingNo(parentHeader.getId());
        extraBillingPayment.setKeyVal("notpayment");

        dao.persist(extraBillingPayment);
        hibernateTemplate.flush();

        BigDecimal payment = dao.getPayment(paymentRecord);
        assertThat(payment).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    @Tag("read")
    @DisplayName("should ignore payment ext rows belonging to a different payment id")
    void shouldIgnorePaymentExtRows_whenPaymentIdDoesNotMatch() throws Exception {
        BillingONPayment targetPayment = new BillingONPayment();
        targetPayment.setBillingNo(parentHeader.getId());
        targetPayment.setPaymentDate(new Date());
        paymentDao.persist(targetPayment);

        BillingONPayment otherPayment = new BillingONPayment();
        otherPayment.setBillingNo(parentHeader.getId());
        otherPayment.setPaymentDate(new Date());
        paymentDao.persist(otherPayment);
        hibernateTemplate.flush();

        BillingONExt otherPaymentExt = new BillingONExt();
        otherPaymentExt.setBillingNo(parentHeader.getId());
        otherPaymentExt.setKeyVal("payment");
        otherPaymentExt.setValue("99.99");
        otherPaymentExt.setPaymentId(otherPayment.getId());
        dao.persist(otherPaymentExt);
        hibernateTemplate.flush();

        BigDecimal payment = dao.getPayment(targetPayment);

        assertThat(payment).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    @Tag("read")
    @DisplayName("should throw BillingValidationException when payment value is corrupt")
    void shouldThrowBillingValidationException_whenPaymentValueIsInvalid() throws Exception {
        // Pre-fix the DAO silently coalesced unparseable currency to $0.00 at WARN
        // — operator saw an understated payment total with no UI signal. The
        // narrowed catch now rethrows as BillingValidationException so the
        // surrounding @Transactional unit-of-work rolls back instead of
        // rendering a silently wrong total.
        BillingONPayment paymentRecord = new BillingONPayment();
        paymentRecord.setBillingNo(parentHeader.getId());
        paymentRecord.setPaymentDate(new Date());
        paymentDao.persist(paymentRecord);
        hibernateTemplate.flush();

        BillingONExt extraBillingPayment = new BillingONExt();
        extraBillingPayment.setBillingNo(parentHeader.getId());
        extraBillingPayment.setKeyVal("payment");
        extraBillingPayment.setValue("abc123");
        extraBillingPayment.setPaymentId(paymentRecord.getId());

        dao.persist(extraBillingPayment);
        hibernateTemplate.flush();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> dao.getPayment(paymentRecord))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("Corrupt billing_on_ext.payment");
    }

    // --- getRefund tests ---

    @Test
    @Tag("read")
    @DisplayName("should return valid refund amount when matching ext record exists")
    void shouldReturnRefund_whenValidDataProvided() throws Exception {
        BillingONPayment paymentRecord = new BillingONPayment();
        paymentRecord.setBillingNo(parentHeader.getId());
        paymentRecord.setPaymentDate(new Date());
        paymentDao.persist(paymentRecord);
        hibernateTemplate.flush();

        BillingONExt extraBillingPayment = new BillingONExt();
        extraBillingPayment.setBillingNo(parentHeader.getId());
        extraBillingPayment.setKeyVal("refund");
        extraBillingPayment.setValue("10");
        extraBillingPayment.setPaymentId(paymentRecord.getId());

        dao.persist(extraBillingPayment);
        hibernateTemplate.flush();

        BigDecimal refund = dao.getRefund(paymentRecord);
        assertThat(refund).isEqualTo(new BigDecimal("10"));
    }

    @Test
    @Tag("read")
    @DisplayName("should return zero refund when no matching refund ext records exist")
    void shouldReturnZeroRefund_whenNoMatchingRecordsExist() throws Exception {
        BillingONPayment paymentRecord = new BillingONPayment();
        paymentRecord.setBillingNo(parentHeader.getId());
        paymentRecord.setPaymentDate(new Date());
        paymentDao.persist(paymentRecord);
        hibernateTemplate.flush();

        BillingONExt extraBillingPayment = new BillingONExt();
        extraBillingPayment.setPaymentId(paymentRecord.getId());
        extraBillingPayment.setBillingNo(parentHeader.getId());
        extraBillingPayment.setKeyVal("notpayment");

        dao.persist(extraBillingPayment);
        hibernateTemplate.flush();

        BigDecimal refund = dao.getRefund(paymentRecord);
        assertThat(refund).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    @Tag("read")
    @DisplayName("should throw BillingValidationException when refund value is corrupt")
    void shouldThrowBillingValidationException_whenRefundValueIsInvalid() throws Exception {
        // Same reasoning as shouldThrowBillingValidationException_whenPaymentValueIsInvalid:
        // a corrupt currency value silently understating the displayed refund
        // is worse than failing loudly.
        BillingONPayment paymentRecord = new BillingONPayment();
        paymentRecord.setBillingNo(parentHeader.getId());
        paymentRecord.setPaymentDate(new Date());
        paymentDao.persist(paymentRecord);
        hibernateTemplate.flush();

        BillingONExt extraBillingPayment = new BillingONExt();
        extraBillingPayment.setBillingNo(parentHeader.getId());
        extraBillingPayment.setKeyVal("refund");
        extraBillingPayment.setValue("abc123");
        extraBillingPayment.setPaymentId(paymentRecord.getId());

        dao.persist(extraBillingPayment);
        hibernateTemplate.flush();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> dao.getRefund(paymentRecord))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("Corrupt billing_on_ext.refund");
    }

    // --- getRemitTo tests ---

    @Test
    @Tag("read")
    @DisplayName("should return remitTo ext record when matching active record exists")
    void shouldReturnRemitTo_whenValidDataProvided() throws Exception {
        BillingONExt extraBillingPayment = new BillingONExt();
        extraBillingPayment.setBillingNo(parentHeader.getId());
        extraBillingPayment.setStatus('1');
        extraBillingPayment.setKeyVal("remitTo");

        dao.persist(extraBillingPayment);
        hibernateTemplate.flush();

        BillingONExt billingRecord = dao.getRemitTo(parentHeader);
        assertThat(billingRecord).isEqualTo(extraBillingPayment);
    }

    @Test
    @Tag("read")
    @DisplayName("should return null remitTo when status does not match active")
    void shouldReturnNullRemitTo_whenStatusIsNotActive() throws Exception {
        BillingONExt extraBillingPayment = new BillingONExt();
        extraBillingPayment.setBillingNo(parentHeader.getId());
        extraBillingPayment.setStatus('A');
        extraBillingPayment.setKeyVal("remitTo");

        dao.persist(extraBillingPayment);
        hibernateTemplate.flush();

        BillingONExt billingRecord = dao.getRemitTo(parentHeader);
        assertThat(billingRecord).isNull();
    }

    // --- getBillTo tests ---

    @Test
    @Tag("read")
    @DisplayName("should return billTo ext record when matching active record exists")
    void shouldReturnBillTo_whenValidDataProvided() throws Exception {
        BillingONExt extraBillingPayment = new BillingONExt();
        extraBillingPayment.setBillingNo(parentHeader.getId());
        extraBillingPayment.setStatus('1');
        extraBillingPayment.setKeyVal("billTo");

        dao.persist(extraBillingPayment);
        hibernateTemplate.flush();

        BillingONExt billingRecord = dao.getBillTo(parentHeader);
        assertThat(billingRecord).isEqualTo(extraBillingPayment);
    }

    @Test
    @Tag("read")
    @DisplayName("should throw when duplicate active billTo ext records exist")
    void shouldThrowDataLoadException_whenDuplicateActiveBillToRecordsExist() {
        BillingONExt first = ext("billTo", '1');
        BillingONExt second = ext("billTo", '1');
        dao.persist(first);
        dao.persist(second);
        hibernateTemplate.flush();

        assertThatThrownBy(() -> dao.getBillTo(parentHeader))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException.class)
                .hasMessageContaining("duplicate active billing_on_ext billTo");
    }

    @Test
    @Tag("read")
    @DisplayName("should return null billTo when status does not match active")
    void shouldReturnNullBillTo_whenStatusIsNotActive() throws Exception {
        BillingONExt extraBillingPayment = new BillingONExt();
        extraBillingPayment.setBillingNo(parentHeader.getId());
        extraBillingPayment.setStatus('A');
        extraBillingPayment.setKeyVal("billTo");

        dao.persist(extraBillingPayment);
        hibernateTemplate.flush();

        BillingONExt billingRecord = dao.getBillTo(parentHeader);
        assertThat(billingRecord).isNull();
    }

    // --- getBillToInactive tests ---

    @Test
    @Tag("read")
    @DisplayName("should return inactive billTo ext record when matching inactive record exists")
    void shouldReturnBillToInactive_whenValidDataProvided() throws Exception {
        BillingONExt extraBillingPayment = new BillingONExt();
        extraBillingPayment.setBillingNo(parentHeader.getId());
        extraBillingPayment.setStatus('0');
        extraBillingPayment.setKeyVal("billTo");

        dao.persist(extraBillingPayment);
        hibernateTemplate.flush();

        BillingONExt billingRecord = dao.getBillToInactive(parentHeader);
        assertThat(billingRecord).isEqualTo(extraBillingPayment);
    }

    @Test
    @Tag("read")
    @DisplayName("should return null billToInactive when status does not match inactive")
    void shouldReturnNullBillToInactive_whenStatusIsNotInactive() throws Exception {
        BillingONExt extraBillingPayment = new BillingONExt();
        extraBillingPayment.setBillingNo(parentHeader.getId());
        extraBillingPayment.setStatus('A');
        extraBillingPayment.setKeyVal("billTo");

        dao.persist(extraBillingPayment);
        hibernateTemplate.flush();

        BillingONExt billingRecord = dao.getBillToInactive(parentHeader);
        assertThat(billingRecord).isNull();
    }

    private BillingONExt ext(String key, char status) {
        // Helper intentionally sets only the fields needed to provoke the
        // duplicate-row guard under the current parent header.
        BillingONExt ext = new BillingONExt();
        ext.setBillingNo(parentHeader.getId());
        ext.setStatus(status);
        ext.setKeyVal(key);
        return ext;
    }

    @Test
    @Tag("read")
    @DisplayName("should reject malformed billingNo when loading active ext items")
    void shouldRejectMalformedBillingNo_whenLoadingActiveExtItems() {
        assertThatThrownBy(() -> dao.getBillingExtItems("not-a-number"))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("billingNo")
                .hasMessageContaining("not-a-number");
    }

    @Test
    @Tag("read")
    @DisplayName("should reject malformed billingNo when loading inactive ext items")
    void shouldRejectMalformedBillingNo_whenLoadingInactiveExtItems() {
        assertThatThrownBy(() -> dao.getInactiveBillingExtItems("not-a-number"))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("billingNo")
                .hasMessageContaining("not-a-number");
    }

    // --- find tests ---

    @Test
    @Tag("read")
    @DisplayName("should return non-null result when finding by billingNo, key, and date range")
    void shouldReturnNonNullResult_whenFindingByBillingNoKeyAndDateRange() throws Exception {
        List<BillingONExt> result = dao.find(100, "KEY", new Date(), new Date());
        assertThat(result).isNotNull();
        assertThat(result).isEmpty();
    }

    @Test
    @Tag("read")
    @DisplayName("should return row created on last day when end is exclusive next day")
    void shouldReturnRowCreatedOnLastDay_whenEndIsExclusiveNextDay() throws Exception {
        persistGst("1.30", io.github.carlos_emr.carlos.util.ConversionUtils.fromTimestampString("2026-02-28 14:30:00"));
        persistGst("2.60", io.github.carlos_emr.carlos.util.ConversionUtils.fromTimestampString("2026-03-01 00:00:00"));
        hibernateTemplate.flush();

        Date start = io.github.carlos_emr.carlos.util.ConversionUtils.fromDateString("2026-02-01");
        List<BillingONExt> inclusive = dao.find(parentHeader.getId(), "gst", start,
                io.github.carlos_emr.carlos.util.ConversionUtils.fromDateString("2026-03-01"));
        assertThat(inclusive).extracting(BillingONExt::getValue).containsExactly("1.30");

        assertThat(dao.find(parentHeader.getId(), "gst", start,
                io.github.carlos_emr.carlos.util.ConversionUtils.fromDateString("2026-02-28"))).isEmpty();
    }

    private void persistGst(String value, Date when) {
        BillingONExt e = new BillingONExt();
        e.setBillingNo(parentHeader.getId());
        e.setDemographicNo(1);
        e.setKeyVal("gst");
        e.setValue(value);
        e.setDateTime(when);
        e.setStatus('1');
        dao.persist(e);
    }

    // --- getClaimExtItem 8-branch named-param whitelist tests (S6 + R6 M-2) ---

    @Test
    @Tag("read")
    @DisplayName("getClaimExtItem should match by billingNo + demographicNo + keyVal")
    void shouldFindClaimExtItem_byAllThreeFilters() throws Exception {
        BillingONExt ext = new BillingONExt();
        ext.setBillingNo(parentHeader.getId());
        ext.setDemographicNo(7777);
        ext.setKeyVal("classify-key");
        ext.setValue("alpha");
        dao.persist(ext);
        hibernateTemplate.flush();

        BillingONExt found = dao.getClaimExtItem(parentHeader.getId(), 7777, "classify-key");
        assertThat(found).isNotNull();
        assertThat(found.getValue()).isEqualTo("alpha");
    }

    @Test
    @Tag("read")
    @DisplayName("getClaimExtItem should match by demographicNo only")
    void shouldFindClaimExtItem_byDemographicNoOnly() throws Exception {
        BillingONExt ext = new BillingONExt();
        ext.setBillingNo(parentHeader.getId());
        ext.setDemographicNo(8888);
        ext.setKeyVal("demo-only-key");
        ext.setValue("beta");
        dao.persist(ext);
        hibernateTemplate.flush();

        // R6 M-2: this branch (demographicNo only) was previously unreachable
        // because the legacy code never evaluated null filters; under the new
        // named-parameter whitelist a null billingNo is bound out of the query.
        BillingONExt found = dao.getClaimExtItem(null, 8888, null);
        assertThat(found).isNotNull();
        assertThat(found.getValue()).isEqualTo("beta");
    }

    @Test
    @Tag("read")
    @DisplayName("getClaimExtItem should match by keyVal only")
    void shouldFindClaimExtItem_byKeyValOnly() throws Exception {
        BillingONExt ext = new BillingONExt();
        ext.setBillingNo(parentHeader.getId());
        ext.setDemographicNo(9999);
        ext.setKeyVal("unique-keyval-only");
        ext.setValue("gamma");
        dao.persist(ext);
        hibernateTemplate.flush();

        BillingONExt found = dao.getClaimExtItem(null, null, "unique-keyval-only");
        assertThat(found).isNotNull();
        assertThat(found.getValue()).isEqualTo("gamma");
    }

    @Test
    @Tag("read")
    @DisplayName("getClaimExtItem should match by billingNo + keyVal (the gap-bug branch)")
    void shouldFindClaimExtItem_byBillingNoAndKeyVal() throws Exception {
        // The pre-S6 wrong-guard bug bound demographicNo whenever billingNo
        // was bound; this test pins that the (billingNo, keyVal, no demoNo)
        // branch now correctly omits the demoNo filter from the query.
        BillingONExt ext = new BillingONExt();
        ext.setBillingNo(parentHeader.getId());
        ext.setKeyVal("bn-and-keyval");
        ext.setValue("delta");
        dao.persist(ext);
        hibernateTemplate.flush();

        BillingONExt found = dao.getClaimExtItem(parentHeader.getId(), null, "bn-and-keyval");
        assertThat(found).isNotNull();
        assertThat(found.getValue()).isEqualTo("delta");
    }

    @Test
    @DisplayName("getClaimExtItem should reject all-null filters (round-7 C2 fail-fast)")
    void shouldThrowIllegalArgumentException_whenAllFiltersAreNull() {
        // Round-7 C2: the pre-fix `else { select ext from BillingONExt ext }`
        // branch would scan the whole table and return either NonUnique on
        // multi-row or an arbitrary row on misuse. Fail-fast is the right
        // surface for "caller forgot to pass any filter".
        assertThatThrownBy(() -> dao.getClaimExtItem(null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least one filter");
    }

    // --- OSCAR 19 invoices: account keys linked to individual payments ---

    /** A zero-total payment row, as OSCAR 19's correction page wrote it. */
    private BillingONPayment oscar19Payment() {
        BillingONPayment payment = new BillingONPayment();
        payment.setBillingNo(parentHeader.getId());
        payment.setPaymentDate(new Date());
        paymentDao.persist(payment);
        hibernateTemplate.flush();
        return payment;
    }

    private BillingONExt accountRow(String key, String value, Integer paymentId) {
        BillingONExt row = ext(key, '1');
        row.setDemographicNo(1);
        row.setValue(value);
        row.setDateTime(new Date());
        row.setPaymentId(paymentId);
        dao.persist(row);
        hibernateTemplate.flush();
        return row;
    }

    @Test
    @Tag("read")
    @DisplayName("portal payment requests read the stored GST from a third-party invoice")
    void shouldReadGstForPortalRequests_whenTaxWasRecordedAtInvoiceCreation() {
        Integer billingNo = parentHeader.getId();
        assertThat(dao.getAccountVal(billingNo, BillingONExtDao.KEY_GST)).isZero();
        accountRow(BillingONExtDao.KEY_GST, "13.00", oscar19Payment().getId());
        assertThat(dao.getAccountVal(billingNo, BillingONExtDao.KEY_GST)).isEqualByComparingTo("13.00");
        accountRow(BillingONExtDao.KEY_GST, "6.50", null);
        assertThat(dao.getAccountVal(billingNo, BillingONExtDao.KEY_GST)).isEqualByComparingTo("6.50");
    }

    @Test
    @Tag("read")
    @DisplayName("account reads prefer the invoice row over rows linked to OSCAR 19 payments")
    void shouldReadInvoiceRow_whenAccountKeyAlsoHasPaymentLinkedRows() {
        BillingONPayment first = oscar19Payment();
        BillingONPayment second = oscar19Payment();
        accountRow("refund", "15.00", null);
        accountRow("refund", "5.00", first.getId());
        accountRow("refund", "10.00", second.getId());

        assertThat(dao.getAccountVal(parentHeader.getId(), "refund")).isEqualByComparingTo("15.00");
        assertThat(dao.getClaimExtItem(parentHeader.getId(), 1, "refund").getValue()).isEqualTo("15.00");
        assertThat(dao.getClaimExtItem(parentHeader.getId(), null, "refund").getValue()).isEqualTo("15.00");
    }

    @Test
    @Tag("read")
    @DisplayName("account reads use the newest linked row when an invoice has no invoice row")
    void shouldReadNewestLinkedRow_whenAccountKeyHasOnlyPaymentLinkedRows() {
        BillingONPayment first = oscar19Payment();
        BillingONPayment second = oscar19Payment();
        accountRow("payDate", "2019-01-01", first.getId());
        accountRow("payDate", "2019-02-01", second.getId());
        accountRow("discount", "2.00", first.getId());
        accountRow("discount", "3.00", second.getId());

        assertThat(dao.getAccountVal(parentHeader.getId(), "discount")).isEqualByComparingTo("3.00");
        assertThat(dao.getClaimExtItem(parentHeader.getId(), 1, "payDate").getValue()).isEqualTo("2019-02-01");
    }

    @Test
    @Tag("update")
    @DisplayName("setExtItem updates the invoice row and leaves OSCAR 19 payment rows alone")
    void shouldLeavePaymentLinkedRows_whenSettingAccountKey() {
        BillingONPayment payment = oscar19Payment();
        BillingONExt linked = accountRow("payment", "25.00", payment.getId());
        BillingONExt invoice = accountRow("payment", "25.00", null);

        dao.setExtItem(parentHeader.getId(), 1, "payment", "65.00", new Date(), '1');
        entityManager.flush();
        entityManager.clear();

        assertThat(dao.find(linked.getId()).getValue()).isEqualTo("25.00");
        assertThat(dao.find(invoice.getId()).getValue()).isEqualTo("65.00");
        assertThat(dao.findByBillingNoAndKey(parentHeader.getId(), "payment")).hasSize(2);
    }

    @Test
    @Tag("create")
    @DisplayName("setExtItem adds an invoice row when an account key has only payment-linked rows")
    void shouldAddInvoiceRow_whenAccountKeyHasOnlyPaymentLinkedRows() {
        BillingONPayment payment = oscar19Payment();
        BillingONExt linked = accountRow("payMethod", "1", payment.getId());

        dao.setExtItem(parentHeader.getId(), 1, "payMethod", "2", new Date(), '1');
        entityManager.flush();
        entityManager.clear();

        assertThat(dao.find(linked.getId()).getValue()).isEqualTo("1");
        List<BillingONExt> invoiceRows = dao.findInvoiceRows(parentHeader.getId(), "payMethod");
        assertThat(invoiceRows).singleElement().satisfies(row -> {
            assertThat(row.getValue()).isEqualTo("2");
            assertThat(row.getPaymentId()).isNull();
        });
        assertThat(dao.getClaimExtItem(parentHeader.getId(), 1, "payMethod").getValue()).isEqualTo("2");
    }

    @Test
    @Tag("read")
    @DisplayName("active ext items list the invoice row last so it wins when folded into a map")
    void shouldListInvoiceRowsLast_whenLoadingActiveExtItems() {
        BillingONPayment payment = oscar19Payment();
        BillingONExt invoice = accountRow("payment", "65.00", null);
        BillingONExt linked = accountRow("payment", "25.00", payment.getId());

        List<BillingONExt> rows = dao.getBillingExtItems(String.valueOf(parentHeader.getId()));

        assertThat(rows).extracting(BillingONExt::getId).containsExactly(linked.getId(), invoice.getId());
    }

    @Test
    @Tag("read")
    @DisplayName("the payment ledger reads an OSCAR 19 correction-page payment through the DAO")
    void shouldReadOscar19PaymentAmount_throughPaymentLedger() {
        BillingONPayment carlos = new BillingONPayment();
        carlos.setBillingNo(parentHeader.getId());
        carlos.setPaymentDate(new Date());
        carlos.setTotal_payment(new BigDecimal("30.00"));
        paymentDao.persist(carlos);
        BillingONPayment legacy = oscar19Payment();
        accountRow("payment", "20.00", legacy.getId());
        parentHeader.setPaid(new BigDecimal("50.00"));
        cHeader1Dao.merge(parentHeader);
        entityManager.flush();
        entityManager.clear();

        io.github.carlos_emr.carlos.billings.ca.on.BillingPaymentLedger ledger =
                io.github.carlos_emr.carlos.billings.ca.on.BillingPaymentLedger.of(
                        cHeader1Dao.find(parentHeader.getId()),
                        paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(parentHeader.getId()));

        assertThat(ledger.amountsConfirmed()).isTrue();
        assertThat(ledger.netPaid()).isEqualByComparingTo("50.00");
        assertThat(ledger.entry(legacy.getId()).paid()).isEqualByComparingTo("20.00");
        assertThat(ledger.entry(legacy.getId()).recordedByOscar19()).isTrue();
    }

    // --- payMethod lookups (C5) ---

    private BillingPaymentType persistPaymentType(String name) {
        BillingPaymentType type = new BillingPaymentType();
        type.setPaymentType(name);
        entityManager.persist(type);
        entityManager.flush();
        return type;
    }

    private BillingONExt payMethodExt(String value) {
        BillingONExt ext = new BillingONExt();
        ext.setBillingNo(parentHeader.getId());
        ext.setKeyVal("payMethod");
        ext.setValue(value);
        ext.setStatus('0');
        return ext;
    }

    @Test
    @Tag("read")
    void shouldReturnNull_whenPayMethodNamesRemovedType() {
        assertThat(dao.getPayMethodDesc(payMethodExt("99999"))).isNull();
    }

    @Test
    @Tag("read")
    void shouldReturnNull_whenPayMethodIsNotANumber() {
        assertThat(dao.getPayMethodDesc(payMethodExt("cash"))).isNull();
    }

    @Test
    @Tag("read")
    void shouldReturnTypeName_whenPayMethodNamesExistingType() {
        BillingPaymentType type = persistPaymentType("FAKE Cheque");

        assertThat(dao.getPayMethodDesc(payMethodExt(String.valueOf(type.getId())))).isEqualTo("FAKE Cheque");
    }

    @Test
    @Tag("read")
    void shouldReportPayMethodInUse_whenExtRowNamesType() {
        BillingPaymentType type = persistPaymentType("FAKE Cheque");
        dao.persist(payMethodExt(String.valueOf(type.getId())));
        hibernateTemplate.flush();

        assertThat(dao.existsByKeyAndValue("payMethod", String.valueOf(type.getId()))).isTrue();
        assertThat(dao.existsByKeyAndValue("payMethod", "99999")).isFalse();
    }
}
