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

    // --- unconverted OSCAR 19 payment history ---

    private BillingONExt ext(String key, String value, Integer paymentId) {
        BillingONExt e = new BillingONExt();
        e.setBillingNo(parentHeader.getId());
        e.setDemographicNo(1);
        e.setKeyVal(key);
        e.setValue(value);
        e.setDateTime(new Date());
        e.setPaymentId(paymentId);
        dao.persist(e);
        return e;
    }

    private BillingONPayment payment(String totalPayment) {
        BillingONPayment p = new BillingONPayment();
        p.setBillingNo(parentHeader.getId());
        p.setPaymentDate(new Date());
        p.setPaymentTypeId(0);
        p.setTotal_payment(new BigDecimal(totalPayment));
        paymentDao.persist(p);
        return p;
    }

    @Test
    @Tag("read")
    @DisplayName("should list only the account keys an invoice holds in more than one row")
    void shouldListRepeatedAccountKeys_forInvoiceWithCorrectionPagePayments() {
        ext("payment", "10.00", null);
        ext("payment", "15.00", null);
        ext("payDate", "2019-01-02", null);
        ext("payDate", "2019-01-03", null);
        ext("payMethod", "1", null);
        ext("billTo", "a", null);
        ext("billTo", "b", null);
        hibernateTemplate.flush();

        assertThat(dao.findAccountKeysHeldMoreThanOnce(parentHeader.getId()))
                .containsExactly("payDate", "payment");
        assertThat(dao.findAccountKeysHeldMoreThanOnce(parentHeader.getId() + 1)).isEmpty();
    }

    @Test
    @Tag("read")
    @DisplayName("should return amounts linked to zero-total payment rows only")
    void shouldReturnLinkedAmounts_forZeroTotalPaymentRowsOnly() {
        BillingONPayment legacy = payment("0.00");
        BillingONPayment carlos = payment("20.00");
        hibernateTemplate.flush();
        ext("payment", "12.50", legacy.getId());
        ext("refund", "0.00", legacy.getId());
        ext("payDate", "2019-01-02", legacy.getId());
        ext("payment", "20.00", carlos.getId());
        ext("payment", "99.00", null);
        hibernateTemplate.flush();

        assertThat(dao.findAmountsOnZeroTotalPayments(parentHeader.getId()))
                .containsExactly("12.50", "0.00");
    }
}
