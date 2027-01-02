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
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionAccessService;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.carlos_emr.carlos.billings.ca.on.BillingPaymentLedger;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimItemDto;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentsViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnTransactionDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;
import io.github.carlos_emr.carlos.commn.model.BillingOnTransaction;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentDeletionService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentSaveService;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentCaptor.forClass;
import org.mockito.ArgumentCaptor;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code BillingOnPayments2Action} dispatch, guards, and JSON response contracts. */
@DisplayName("BillingOnPayments2Action")
@Tag("unit")
@Tag("billing")
class BillingOnPayments2ActionUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private SecurityInfoManager mockSecurityInfoManager;
    private LoggedInInfo mockLoggedInInfo;
    private final BillingOnSave2ActionUnitTest.RecordingTransactionManager transactions =
            new BillingOnSave2ActionUnitTest.RecordingTransactionManager();

    @BeforeEach
    void registerActionDependencies() {
        var access = createAndRegisterMock(BillingCorrectionAccessService.class);
        mockSecurityInfoManager = mock(SecurityInfoManager.class);
        mockLoggedInInfo = mock(LoggedInInfo.class);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(BillingONItemDao.class, mock(BillingONItemDao.class));
        registerMock(BillingONPaymentDao.class, mock(BillingONPaymentDao.class));
        registerMock(BillingPaymentTypeDao.class, mock(BillingPaymentTypeDao.class));
        registerMock(BillingONCHeader1Dao.class, mock(BillingONCHeader1Dao.class));
        registerMock(BillingONExtDao.class, mock(BillingONExtDao.class));
        registerMock(BillingOnItemPaymentDao.class, mock(BillingOnItemPaymentDao.class));
        registerMock(BillingOnTransactionDao.class, mock(BillingOnTransactionDao.class));
        registerMock(BillingPaymentSaveService.class, mock(BillingPaymentSaveService.class));
        registerMock(BillingPaymentDeletionService.class, mock(BillingPaymentDeletionService.class));
        registerMock(PlatformTransactionManager.class, transactions);
        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest)
                .thenReturn(new MockHttpServletRequest());
        servletActionContextMock.when(ServletActionContext::getResponse)
                .thenReturn(new MockHttpServletResponse());

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void closeServletActionContextMock() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    // -- parseStrictAmount: gates the savePayment() rejection-vs-persist
    // -- decision. The legacy flow silently zeroed malformed amounts and
    // -- persisted $0 rows; the strict variant must surface the failure.

    @Test
    void shouldReturnParsedAmount_whenInputIsValid() {
        assertThat(BillingOnPayments2Action.parseStrictAmount("12.34"))
                .isEqualByComparingTo("12.34");
    }

    @Test
    void shouldReturnZero_whenInputIsNull() {
        assertThat(BillingOnPayments2Action.parseStrictAmount(null))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void shouldReturnZero_whenInputIsEmpty() {
        assertThat(BillingOnPayments2Action.parseStrictAmount(""))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void shouldReturnZero_whenInputIsWhitespaceOnly() {
        assertThat(BillingOnPayments2Action.parseStrictAmount("   "))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void shouldThrow_whenInputIsMalformed() {
        assertThatThrownBy(() -> BillingOnPayments2Action.parseStrictAmount("1OO"))
                .isInstanceOf(NumberFormatException.class)
                .hasMessageContaining("1OO");
    }

    @Test
    void shouldThrow_whenInputHasMixedAlphaNumeric() {
        assertThatThrownBy(() -> BillingOnPayments2Action.parseStrictAmount("12abc"))
                .isInstanceOf(NumberFormatException.class)
                .hasMessageContaining("12abc");
    }

    @Test
    void shouldThrow_whenInputIsNegative() {
        assertThatThrownBy(() -> BillingOnPayments2Action.parseStrictAmount("-12.34"))
                .isInstanceOf(NumberFormatException.class)
                .hasMessageContaining("cannot be negative");
    }

    @Test
    void shouldTrimSurroundingWhitespace_beforeParsing() {
        assertThat(BillingOnPayments2Action.parseStrictAmount("  42.00  "))
                .isEqualByComparingTo("42.00");
    }

    @Test
    void shouldReturn400_whenListPaymentsCalledWithoutBillingNo() throws Exception {
        // Pre-fix: NumberFormatException("Cannot parse null string") leaked
        // out of execute() and crashed the whole request with a 500 (visible
        // when navigating directly to /billing/CA/ON/billingON3rdPayments
        // without a query string). Defensive parse → 400 with a clear message.
        MockHttpServletRequest request = new MockHttpServletRequest();
        // No billingNo parameter set.
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        String result = new BillingOnPayments2Action().listPayments();

        assertThat(result).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getErrorMessage()).contains("billingNo");
    }

    @Test
    void shouldReturn404_whenBillingNoIsValidButCheaderNotFound() throws Exception {
        // Round-6 M7 fix: a concurrent delete or otherwise-missing claim
        // would NPE on cheader.getTotal() and produce a 500. The action
        // now null-checks cheader and returns 404 with a clear message.
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("billingNo", "999999");
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        // Default mocks return null for ch1Dao.find — exactly the scenario.
        String result = new BillingOnPayments2Action().listPayments();

        assertThat(result).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getErrorMessage()).contains("Billing record not found");
    }

    @Test
    void shouldCheckPrivilege_whenListPaymentsCalledDirectly() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> new BillingOnPayments2Action().listPayments())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");
    }

    @Test
    void shouldNotDoublePrefixNegativeItemCurrencyValues_forCurrencyRendering() {
        BillingClaimItemDto item = new BillingClaimItemDto();
        item = item.withId("1");
        item = item.withServiceCode("A001A");
        item = item.withFee("10.00");
        item = item.withPaid("0.00");
        item = item.withDiscount("0.00");
        item = item.withCredit("15.00");

        BillingOnThirdPartyPaymentsViewModel model = new BillingOnPayments2Action()
                .buildPaymentsViewModel(123, List.of(item), List.of(),
                        new BigDecimal("10.00"), new BigDecimal("-5.00"), List.of());

        assertThat(model.getItems()).hasSize(1);
        assertThat(model.getItems().get(0).realPaidDisplay()).doesNotContain("--");
        assertThat(model.getItems().get(0).balanceDisplay()).doesNotContain("--");
        assertThat(model.getBalanceDisplay()).doesNotContain("--");
    }

    @Test
    void shouldEndRunningBalanceAtPageBalance_whenOscar19AmountsUnconfirmed() {
        // Two OSCAR 19 payments whose linked rows were rewritten with the running total (70.00
        // each, adding up to more than the header), then a CARLOS payment of 20.00. Header 90.00.
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setPaid(new BigDecimal("90.00"));
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header, List.of(
                oscar19Payment(1, "70.00"), oscar19Payment(2, "70.00"), carlosPayment(3, "20.00")));
        assertThat(ledger.amountsConfirmed()).isFalse();
        BigDecimal unlisted = BillingOnPayments2Action.unlistedNet(ledger);
        assertThat(unlisted).isEqualByComparingTo("70.00");

        BigDecimal total = new BigDecimal("100.00");
        BigDecimal pageBalance = ledger.balance(total);
        BillingOnThirdPartyPaymentsViewModel model = new BillingOnPayments2Action()
                .buildPaymentsViewModel(42, List.of(), ledger.entries(), unlisted, total, pageBalance, List.of());

        java.text.NumberFormat currency = java.text.NumberFormat.getCurrencyInstance();
        assertThat(model.getPayments()).extracting(BillingOnThirdPartyPaymentsViewModel.PaymentRow::balanceDisplay)
                .containsExactly(currency.format(new BigDecimal("100.00")),
                        currency.format(new BigDecimal("30.00")),
                        currency.format(new BigDecimal("10.00")));
        assertThat(model.getPayments().get(2).balanceDisplay()).isEqualTo(model.getBalanceDisplay());
        assertThat(model.isAmountsUnconfirmed()).isTrue();
    }

    @Test
    void shouldNotFlagUnconfirmedAmounts_whenOscar19AmountsConfirmed() {
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setPaid(new BigDecimal("70.00"));
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header, List.of(
                oscar19Payment(1, "50.00"), carlosPayment(2, "20.00")));
        assertThat(ledger.amountsConfirmed()).isTrue();

        BillingOnThirdPartyPaymentsViewModel model = new BillingOnPayments2Action()
                .buildPaymentsViewModel(42, List.of(), ledger.entries(), BillingOnPayments2Action.unlistedNet(ledger),
                        new BigDecimal("100.00"), new BigDecimal("30.00"), List.of());

        assertThat(model.isAmountsUnconfirmed()).isFalse();
        assertThat(model.getPayments().get(1).balanceDisplay()).isEqualTo(model.getBalanceDisplay());
    }

    @Test
    void shouldUseThePaymentInvoiceTotal_whenAReceiptListHasNoExplicitTotal() {
        var header = new BillingONCHeader1();
        header.setTotal(new BigDecimal("75.00"));
        header.setPaid(new BigDecimal("25.00"));
        var payment = carlosPayment(1, "25.00");
        payment.setBillingOnCheader1(header);
        var ledger = BillingPaymentLedger.of(header, List.of(payment));

        var model = new BillingOnPayments2Action().buildPaymentsViewModel(
                42, List.of(), ledger.entries(), null, new BigDecimal("50.00"), List.of());

        assertThat(model.getPayments()).singleElement()
                .extracting(BillingOnThirdPartyPaymentsViewModel.PaymentRow::balanceDisplay)
                .isEqualTo(model.getBalanceDisplay());
        assertThat(model.getBalanceDisplay()).isEqualTo(java.text.NumberFormat.getCurrencyInstance().format(50));
    }

    @Test
    void shouldRenderNoReceipts_whenTheJspHasNoPaymentList() {
        var model = new BillingOnPayments2Action().buildPaymentsViewModel(
                42, null, null, null, null, List.of());

        assertThat(model.getItems()).isEmpty();
        assertThat(model.getPayments()).isEmpty();
        assertThat(model.isAmountsUnconfirmed()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldMarkUnknownLegacyAmountsWithoutInventingABalanceAdjustment_whenNoUnlistedNetIsAvailable(boolean missingNet) {
        var header = new BillingONCHeader1();
        header.setTotal(new BigDecimal("100.00"));
        header.setPaid(new BigDecimal("20.00"));
        // A zero-total payment whose amount was never stored cannot be itemized. The other
        // receipt already accounts for the running-paid figure, so no adjustment can be added.
        var missing = oscar19Payment(1, "70.00");
        var recorded = carlosPayment(2, "20.00");
        var ledger = BillingPaymentLedger.of(header, List.of(missing, recorded));
        assertThat(ledger.amountsConfirmed()).isFalse();

        var net = missingNet ? null : BillingOnPayments2Action.unlistedNet(ledger);
        var model = new BillingOnPayments2Action().buildPaymentsViewModel(
                42, List.of(), ledger.entries(), net, header.getTotal(), ledger.balance(header.getTotal()), List.of());

        java.text.NumberFormat currency = java.text.NumberFormat.getCurrencyInstance();
        assertThat(model.isAmountsUnconfirmed()).isTrue();
        assertThat(model.getPayments()).extracting(BillingOnThirdPartyPaymentsViewModel.PaymentRow::balanceDisplay)
                .containsExactly(currency.format(100), currency.format(80));
    }

    @Test
    void shouldShowRefundInPageBalance_whenPaymentWasRefunded() throws Exception {
        // 100.00 billed, 60.00 paid with 5.00 written off, then 10.00 refunded: 45.00 is owed,
        // not the 35.00 a balance without the refund shows (#7154 C1).
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("billingNo", "42");
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        BillingONCHeader1Dao headers = mock(BillingONCHeader1Dao.class);
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setTotal(new BigDecimal("100"));
        when(headers.find((Object) Integer.valueOf(42))).thenReturn(header);
        registerMock(BillingONCHeader1Dao.class, headers);
        BillingONPayment paid = carlosPayment(1, "60.00");
        paid.setTotal_discount(new BigDecimal("5.0"));
        BillingONPayment refunded = new BillingONPayment();
        refunded.setId(2);
        refunded.setBillingNo(42);
        refunded.setTotal_refund(new BigDecimal("10"));
        BillingONPaymentDao payments = mock(BillingONPaymentDao.class);
        when(payments.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(paid, refunded));
        registerMock(BillingONPaymentDao.class, payments);

        String result = new BillingOnPayments2Action().listPayments();

        assertThat(result).isEqualTo("success");
        assertThat(request.getAttribute("balance")).isEqualTo(new BigDecimal("45.00"));
        java.text.NumberFormat currency = java.text.NumberFormat.getCurrencyInstance();
        BillingOnThirdPartyPaymentsViewModel model =
                (BillingOnThirdPartyPaymentsViewModel) request.getAttribute("paymentsViewModel");
        assertThat(model.getBalanceDisplay()).isEqualTo(currency.format(new BigDecimal("45.00")));
        assertThat(model.getPayments()).extracting(BillingOnThirdPartyPaymentsViewModel.PaymentRow::balanceDisplay)
                .containsExactly(currency.format(new BigDecimal("35.00")),
                        currency.format(new BigDecimal("45.00")));
    }

    @Test
    void shouldAddItemRefund_toItemBalance() {
        BillingClaimItemDto item = new BillingClaimItemDto();
        item = item.withId("1");
        item = item.withServiceCode("A001A");
        item = item.withFee("100");
        item = item.withPaid("60.00");
        item = item.withRefund("10");
        item = item.withDiscount("5.0");
        item = item.withCredit("0");

        BillingOnThirdPartyPaymentsViewModel model = new BillingOnPayments2Action()
                .buildPaymentsViewModel(42, List.of(item), List.of(),
                        new BigDecimal("100"), new BigDecimal("45.00"), List.of());

        assertThat(model.getItems()).singleElement()
                .extracting(BillingOnThirdPartyPaymentsViewModel.ItemSummary::balanceDisplay)
                .isEqualTo(java.text.NumberFormat.getCurrencyInstance().format(new BigDecimal("45.00")));
    }

    private static BillingONPayment oscar19Payment(int id, String amount) {
        BillingONPayment row = new BillingONPayment();
        row.setId(id);
        row.setBillingNo(42);
        BillingONExt linked = new BillingONExt();
        linked.setId(500 + id);
        linked.setBillingNo(42);
        linked.setPaymentId(id);
        linked.setKeyVal(BillingONExtDao.KEY_PAYMENT);
        linked.setValue(amount);
        row.getBillingONExtItems().add(linked);
        return row;
    }

    private static BillingONPayment carlosPayment(int id, String amount) {
        BillingONPayment row = new BillingONPayment();
        row.setId(id);
        row.setBillingNo(42);
        row.setTotal_payment(new BigDecimal(amount));
        return row;
    }

    @Test
    void shouldFlagAmountUnreadable_whenStoredAmountMalformed() {
        BillingOnPayments2Action.ParsedAmount parsed = BillingOnPayments2Action.parseDec("not-money");

        assertThat(parsed.value()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(parsed.unreadable()).isTrue();
    }

    // -- savePayment(): JSON rejection contract.
    //
    // The legacy shape silently zeroed malformed amounts inside per-item
    // catch blocks and persisted $0 rows for every malformed cell — turning
    // a typo into a duplicate-/zero-payment ledger row. The current
    // implementation validates every amount UPFRONT and aborts the entire
    // request before any persist if any single cell fails. The tests below
    // pin that contract end-to-end so a regression that re-introduces an
    // empty per-item catch is caught.

    private MockHttpServletRequest savePaymentRequestWithItem(String paymentValue, String discountValue) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");                     // required by savePayment POST gate
        request.setParameter("size", "1");
        request.setParameter("billingNo", "4242");
        request.setParameter("paymentDate", "2026-04-29");
        request.setParameter("paymentType", "1");
        request.setParameter("status", "");
        request.getSession().setAttribute("user", "999998");
        request.setParameter("itemId0", "11");
        request.setParameter("sel0", "payment");
        request.setParameter("payment0", paymentValue);
        request.setParameter("discount0", discountValue);
        return request;
    }

    @Test
    void shouldReturn405WithAllowHeader_whenSavePaymentInvokedViaGet() throws Exception {
        // Pre-fix: HttpMethodGuardFilter's "save" token didn't match
        // "savePayment", so a forged GET could drive ~10 DAO writes.
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setParameter("size", "0");
        request.setParameter("billingNo", "1");
        request.setParameter("paymentDate", "2026-04-29");

        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        new BillingOnPayments2Action().savePayment();

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    void shouldReturnFailure_whenDeletePaymentInvokedViaGet() throws Exception {
        // Pre-fix: HttpMethodGuardFilter's "delete" token didn't match
        // "deletePayment", so a forged GET could wipe a payment.
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setParameter("id", "1");

        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        String result = new BillingOnPayments2Action().deletePayment();

        assertThat(result).isEqualTo("failure");
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    void shouldListPaymentsWithReason_whenDeletionIsRefused() throws Exception {
        storedPayment(7, 42);
        // The deletion service refuses an OSCAR 19 payment whose amount cannot be confirmed; the
        // operator sees the payments again with the reason instead of the generic failure page.
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("id", "7");
        request.setParameter("billingNo", "42");
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        BillingPaymentDeletionService deletion = mock(BillingPaymentDeletionService.class);
        doThrow(new BillingValidationException("The amount of this payment cannot be confirmed from its stored records"))
                .when(deletion).deletePayment(7);
        registerMock(BillingPaymentDeletionService.class, deletion);
        BillingONCHeader1Dao headers = mock(BillingONCHeader1Dao.class);
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setTotal(new java.math.BigDecimal("50.00"));
        header.setPaid(new java.math.BigDecimal("20.00"));
        when(headers.find((Object) Integer.valueOf(42))).thenReturn(header);
        registerMock(BillingONCHeader1Dao.class, headers);

        String result = new BillingOnPayments2Action().deletePayment();

        assertThat(result).isEqualTo("success");
        BillingOnThirdPartyPaymentsViewModel model =
                (BillingOnThirdPartyPaymentsViewModel) request.getAttribute("paymentsViewModel");
        assertThat(model.getErrors()).singleElement().asString().contains("cannot be confirmed");
    }

    @Test
    void shouldListPaymentsWithRefundReason_whenDeletionWouldLeaveNetPaidBelowZero() throws Exception {
        // The real deletion service: 60.00 paid, then 10.00 refunded on another row. Deleting the
        // 60.00 payment would leave -10.00 received, so it is refused, the payments window is
        // listed again with the reason, and nothing is written (#7154 C1).
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("method", "deletePayment");
        request.setParameter("id", "101");
        request.setParameter("billingNo", "42");
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setTotal(new BigDecimal("100.00"));
        header.setPaid(new BigDecimal("50.00"));
        header.setDemographicNo(7);
        header.setPayProgram("PAT");
        BillingONPayment paid = carlosPayment(101, "60.00");
        paid.setBillingOnCheader1(header);
        BillingONPayment refunded = new BillingONPayment();
        refunded.setId(102);
        refunded.setBillingNo(42);
        refunded.setTotal_refund(new BigDecimal("10.00"));
        BillingONPaymentDao payments = mock(BillingONPaymentDao.class);
        when(payments.find(101)).thenReturn(paid);
        when(payments.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(paid, refunded));
        BillingONCHeader1Dao headers = mock(BillingONCHeader1Dao.class);
        when(headers.findForUpdate(42)).thenReturn(header);
        when(headers.find((Object) Integer.valueOf(42))).thenReturn(header);
        BillingONExtDao ext = mock(BillingONExtDao.class);
        BillingOnItemPaymentDao itemPayments = mock(BillingOnItemPaymentDao.class);
        registerMock(BillingONPaymentDao.class, payments);
        registerMock(BillingONCHeader1Dao.class, headers);
        registerMock(BillingONExtDao.class, ext);
        registerMock(BillingOnItemPaymentDao.class, itemPayments);
        registerMock(BillingPaymentDeletionService.class,
                new BillingPaymentDeletionService(payments, headers, ext, itemPayments));

        String result = new BillingOnPayments2Action().execute();

        assertThat(result).isEqualTo("success");
        BillingOnThirdPartyPaymentsViewModel model =
                (BillingOnThirdPartyPaymentsViewModel) request.getAttribute("paymentsViewModel");
        assertThat(model.getErrors()).containsExactly("Delete the refunds recorded after this payment first.");
        assertThat(model.getPayments()).hasSize(2);
        verify(payments, never()).remove(anyInt());
        verify(itemPayments, never()).deleteByPaymentId(anyInt());
        verify(headers, never()).merge(any());
        verify(ext, never()).setExtItem(anyInt(), anyInt(), any(), any(), any(), org.mockito.ArgumentMatchers.anyChar());
        assertThat(header.getPaid()).isEqualByComparingTo("50.00");
    }

    private MockHttpServletResponse executeSavePayment(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        // Stub the item lookup so the savePayment loop reaches the parse step.
        BillingONItemDao itemDao = mock(BillingONItemDao.class);
        when(itemDao.find(anyInt())).thenReturn(new BillingONItem());
        registerMock(BillingONItemDao.class, itemDao);

        new BillingOnPayments2Action().savePayment();
        return response;
    }

    @Test
    void shouldWriteJsonRejectionAndSkipPersist_whenSingleItemPaymentMalformed() throws Exception {
        openInvoice4242();
        MockHttpServletRequest request = savePaymentRequestWithItem("not-a-number", "0.00");
        BillingONPaymentDao paymentDao = mock(BillingONPaymentDao.class);
        BillingOnItemPaymentDao itemPaymentDao = mock(BillingOnItemPaymentDao.class);
        BillingOnTransactionDao txDao = mock(BillingOnTransactionDao.class);
        registerMock(BillingONPaymentDao.class, paymentDao);
        registerMock(BillingOnItemPaymentDao.class, itemPaymentDao);
        registerMock(BillingOnTransactionDao.class, txDao);

        MockHttpServletResponse response = executeSavePayment(request);

        assertThat(response.getContentAsString()).contains("\"ret\":1");
        assertThat(response.getContentAsString()).contains("Invalid amount on row 0");
        assertThat(response.getContentAsString()).contains("not-a-number");
        assertThat(response.getContentType()).contains("application/json");

        // Critical contract: nothing persists when any single amount is malformed.
        verify(paymentDao, never()).persist(any(BillingONPayment.class));
        verify(itemPaymentDao, never()).persist(any(BillingOnItemPayment.class));
        verify(txDao, never()).persist(any(BillingOnTransaction.class));
    }

    @Test
    void shouldWriteJsonRejection_whenSizeParamMissing() throws Exception {
        // Pre-fix: NumberFormatException on Integer.parseInt(null) leaked
        // out as a 500. Defensive parse → JSON rejection contract.
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        // size NOT set
        request.setParameter("billingNo", "4242");
        request.setParameter("paymentDate", "2026-04-29");

        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        new BillingOnPayments2Action().savePayment();

        assertThat(response.getContentAsString()).contains("\"ret\":1");
        assertThat(response.getContentAsString()).contains("size");
        assertThat(response.getContentType()).contains("application/json");
    }

    @Test
    void shouldWriteJsonRejection_whenBillingNoParamMissing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("size", "1");
        // billingNo NOT set
        request.setParameter("paymentDate", "2026-04-29");

        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        new BillingOnPayments2Action().savePayment();

        assertThat(response.getContentAsString()).contains("\"ret\":1");
        assertThat(response.getContentAsString()).contains("billingNo");
    }

    @Test
    void shouldWriteJsonRejection_whenItemIdMalformed() throws Exception {
        openInvoice4242();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("size", "1");
        request.setParameter("billingNo", "4242");
        request.setParameter("paymentDate", "2026-04-29");
        request.setParameter("paymentType", "1");
        request.setParameter("status", "");
        request.getSession().setAttribute("user", "999998");
        request.setParameter("itemId0", "not-an-int");  // malformed
        request.setParameter("sel0", "payment");
        request.setParameter("payment0", "10.00");
        request.setParameter("discount0", "0.00");

        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        new BillingOnPayments2Action().savePayment();

        assertThat(response.getContentAsString()).contains("\"ret\":1");
        assertThat(response.getContentAsString()).contains("Invalid itemId on row 0");
        assertThat(response.getContentAsString()).contains("not-an-int");
    }

    @Test
    void shouldWriteJsonRejectionAndSkipPersist_whenSingleItemDiscountMalformed() throws Exception {
        openInvoice4242();
        MockHttpServletRequest request = savePaymentRequestWithItem("10.00", "abc");
        BillingONPaymentDao paymentDao = mock(BillingONPaymentDao.class);
        registerMock(BillingONPaymentDao.class, paymentDao);

        MockHttpServletResponse response = executeSavePayment(request);

        assertThat(response.getContentAsString()).contains("\"ret\":1");
        assertThat(response.getContentAsString()).contains("Invalid amount on row 0");

        verify(paymentDao, never()).persist(any(BillingONPayment.class));
    }

    @Test
    void shouldRejectFirstMalformedRowAndNotProcessLaterRows_whenMultipleItems() throws Exception {
        openInvoice4242();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("size", "3");
        request.setParameter("billingNo", "4242");
        request.setParameter("paymentDate", "2026-04-29");
        request.setParameter("paymentType", "1");
        request.setParameter("status", "");
        request.getSession().setAttribute("user", "999998");
        // Row 0 valid, row 1 malformed, row 2 valid → must reject on row 1.
        request.setParameter("itemId0", "11"); request.setParameter("sel0", "payment");
        request.setParameter("payment0", "10.00"); request.setParameter("discount0", "0.00");
        request.setParameter("itemId1", "12"); request.setParameter("sel1", "payment");
        request.setParameter("payment1", "BAD");  request.setParameter("discount1", "0.00");
        request.setParameter("itemId2", "13"); request.setParameter("sel2", "payment");
        request.setParameter("payment2", "5.00"); request.setParameter("discount2", "0.00");

        BillingONPaymentDao paymentDao = mock(BillingONPaymentDao.class);
        registerMock(BillingONPaymentDao.class, paymentDao);

        MockHttpServletResponse response = executeSavePayment(request);

        // The rejection should reference row 1 (zero-indexed) — proving
        // validation iterated past row 0 but stopped at row 1.
        assertThat(response.getContentAsString()).contains("Invalid amount on row 1");

        // Critical: even though row 0 was valid, NO persist call happened.
        // This is what makes the upfront-validate-then-persist split safe.
        verify(paymentDao, never()).persist(any(BillingONPayment.class));
    }

    @Test
    void shouldNormalizePaymentTypeAfterSingleParse_whenSavingPayment() throws Exception {
        MockHttpServletRequest request = savePaymentRequestWithItem("10.00", "0.00");
        request.setParameter("paymentType", "007");
        request.setParameter("status", io.github.carlos_emr.carlos.commn.model.BillingONCHeader1.OPEN);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

        BillingONItemDao itemDao = mock(BillingONItemDao.class);
        when(itemDao.find(11)).thenReturn(new BillingONItem());
        registerMock(BillingONItemDao.class, itemDao);

        BillingONCHeader1Dao headerDao = mock(BillingONCHeader1Dao.class);
        io.github.carlos_emr.carlos.commn.model.BillingONCHeader1 header =
                new io.github.carlos_emr.carlos.commn.model.BillingONCHeader1();
        header.setStatus(io.github.carlos_emr.carlos.commn.model.BillingONCHeader1.OPEN);
        when(headerDao.find(4242)).thenReturn(header);
        registerMock(BillingONCHeader1Dao.class, headerDao);

        BillingPaymentSaveService saveService = mock(BillingPaymentSaveService.class);
        registerMock(BillingPaymentSaveService.class, saveService);

        new BillingOnPayments2Action().savePayment();

        ArgumentCaptor<BillingPaymentSaveService.Command> commandCaptor =
                forClass(BillingPaymentSaveService.Command.class);
        verify(saveService).saveThirdPartyPayment(commandCaptor.capture());
        assertThat(commandCaptor.getValue().paymentTypeId).isEqualTo(7);
        assertThat(commandCaptor.getValue().paymentTypeIdRaw).isEqualTo("7");
    }

    @Test
    void shouldWriteJsonRejection_whenBillingHeaderMissingDuringSave() throws Exception {
        MockHttpServletRequest request = savePaymentRequestWithItem("10.00", "0.00");
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        BillingONItemDao itemDao = mock(BillingONItemDao.class);
        when(itemDao.find(11)).thenReturn(new BillingONItem());
        registerMock(BillingONItemDao.class, itemDao);

        BillingONCHeader1Dao headerDao = mock(BillingONCHeader1Dao.class);
        when(headerDao.find(4242)).thenReturn(null);
        registerMock(BillingONCHeader1Dao.class, headerDao);

        String result = new BillingOnPayments2Action().savePayment();

        assertThat(result).isNull();
        assertThat(response.getContentType()).contains("application/json");
        assertThat(response.getContentAsString()).contains("\"ret\":1");
        assertThat(response.getContentAsString()).contains("no longer exists");
    }

    // -- viewPayment_ext: returns "failure" instead of null on bad input
    // -- or missing payment so the JSP renders an explicit error page
    // -- rather than the silent blank page the legacy contract produced.

    @Test
    void shouldReturnFailure_whenBillPaymentIdIsNonNumeric() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("billPaymentId", "not-an-int");
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

        String result = new BillingOnPayments2Action().viewPayment_ext();

        // Pre-fix: returned null → JSP rendered an empty page with no error.
        assertThat(result).isEqualTo("failure");
    }

    @Test
    void shouldCheckPrivilege_whenViewPaymentExtCalledDirectly() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> new BillingOnPayments2Action().viewPayment_ext())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");
    }

    @Test
    void shouldCheckPrivilege_whenViewPaymentCalledDirectly() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> new BillingOnPayments2Action().viewPayment())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");
    }

    @Test
    void shouldReturnFailure_whenBillingONPaymentNotFound() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("billPaymentId", "9999");
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

        BillingONPaymentDao paymentDao = mock(BillingONPaymentDao.class);
        when(paymentDao.find(9999)).thenReturn(null);
        registerMock(BillingONPaymentDao.class, paymentDao);

        String result = new BillingOnPayments2Action().viewPayment_ext();

        // Same blank-page bug fix — null lookup must surface as "failure".
        assertThat(result).isEqualTo("failure");
    }

    @Test
    void shouldShowTheConfirmedLinkedRefund_whenAnOscar19ReceiptIsOpened() {
        var header = new BillingONCHeader1();
        header.setTotal(new BigDecimal("100.00"));
        header.setPaid(new BigDecimal("20.00"));
        var oldRefund = oscar19Payment(19, "12.50");
        oldRefund.setBillingNo(42);
        oldRefund.getBillingONExtItems().getFirst().setKeyVal(BillingONExtDao.KEY_REFUND);
        var receipt = carlosPayment(20, "32.50");
        var paymentDao = mock(BillingONPaymentDao.class);
        when(paymentDao.find(19)).thenReturn(oldRefund);
        when(paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(oldRefund, receipt));
        registerMock(BillingONPaymentDao.class, paymentDao);
        var headerDao = mock(BillingONCHeader1Dao.class);
        when(headerDao.find((Object) Integer.valueOf(42))).thenReturn(header);
        registerMock(BillingONCHeader1Dao.class, headerDao);
        var request = viewPaymentRequest(19);

        assertThat(new BillingOnPayments2Action().viewPayment_ext()).isEqualTo("viewPayment");

        assertDisplayedPaymentAmounts(request, "0.00", "0.00", "0.00", "12.50");
        var ledger = BillingPaymentLedger.of(header, List.of(oldRefund, receipt));
        assertThat(ledger.amountsConfirmed()).isTrue();
        var model = new BillingOnPayments2Action().buildPaymentsViewModel(
                42, List.of(), ledger.entries(), header.getTotal(), ledger.balance(header.getTotal()), List.of());
        assertThat(model.isAmountsUnconfirmed()).isFalse();
        assertThat(model.getPayments()).extracting(BillingOnThirdPartyPaymentsViewModel.PaymentRow::totalRefund)
                .containsExactly("12.50", "0.00");
    }

    enum MissingLedger { BILLING_NO, INVOICE, PAYMENT_ENTRY }

    @ParameterizedTest
    @EnumSource(MissingLedger.class)
    void shouldUseStoredReceiptTotals_whenNoMatchingLedgerEntryCanBeLoaded(MissingLedger unavailable) {
        var payment = carlosPayment(22, "20.00");
        payment.setTotal_discount(new BigDecimal("2.00"));
        payment.setTotal_credit(new BigDecimal("3.00"));
        payment.setTotal_refund(new BigDecimal("4.00"));
        var paymentDao = mock(BillingONPaymentDao.class);
        when(paymentDao.find(22)).thenReturn(payment);
        registerMock(BillingONPaymentDao.class, paymentDao);
        var headerDao = mock(BillingONCHeader1Dao.class);
        registerMock(BillingONCHeader1Dao.class, headerDao);
        if (unavailable == MissingLedger.BILLING_NO) {
            payment.setBillingNo(null);
        }
        if (unavailable == MissingLedger.PAYMENT_ENTRY) {
            when(headerDao.find((Object) Integer.valueOf(42))).thenReturn(new BillingONCHeader1());
            when(paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of());
        }
        var request = viewPaymentRequest(22);
        if (unavailable != MissingLedger.PAYMENT_ENTRY) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> new BillingOnPayments2Action().viewPayment_ext())
                    .isInstanceOf(SecurityException.class);
            return;
        }

        assertThat(new BillingOnPayments2Action().viewPayment_ext()).isEqualTo("viewPayment");
        assertDisplayedPaymentAmounts(request, "20.00", "2.00", "3.00", "4.00");
        if (unavailable == MissingLedger.BILLING_NO) {
            org.mockito.Mockito.verifyNoInteractions(headerDao);
        }
    }

    private MockHttpServletRequest viewPaymentRequest(int paymentId) {
        var request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setParameter("billPaymentId", String.valueOf(paymentId));
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        return request;
    }

    private static void assertDisplayedPaymentAmounts(MockHttpServletRequest request,
            String paid, String discount, String credit, String refund) {
        assertThat((BigDecimal) request.getAttribute("paymentAmountPaid")).isEqualByComparingTo(paid);
        assertThat((BigDecimal) request.getAttribute("paymentAmountDiscount")).isEqualByComparingTo(discount);
        assertThat((BigDecimal) request.getAttribute("paymentAmountCredit")).isEqualByComparingTo(credit);
        assertThat((BigDecimal) request.getAttribute("paymentAmountRefund")).isEqualByComparingTo(refund);
    }

    @Test
    void shouldRenderViewPaymentJsp_againstBillingClaimItemRecordProperties() throws Exception {
        String jsp = Files.readString(Path.of(
                "src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingON3rdViewPayment.jsp"));

        assertThat(jsp)
                .contains("itemData.claimHeaderId")
                .contains("itemData.serviceCode")
                .doesNotContain("itemData.ch1_id")
                .doesNotContain("itemData.service_code");
    }

    @Test
    void shouldWriteRejectionJson_whenStatusOnlySettleRefused() throws Exception {
        BillingPaymentSaveService saveService = openInvoice4242();
        String reason = "This bill cannot be settled from its current status; status not updated.";
        doThrow(new BillingValidationException(reason)).when(saveService).updateStatusOnly(4242, "S");
        MockHttpServletRequest request = windowSave("0.00", "4242");
        request.setParameter("status", BillingONCHeader1.SETTLED);

        MockHttpServletResponse response = send(request);

        assertThat(response.getContentAsString()).contains("\"ret\":1").contains(reason);
        assertThat(transactions.commits).isZero();
    }

    @Test
    void shouldListPaymentsWithReason_whenDeletionOnMinistryBillRefused() throws Exception {
        // The real deletion service on an OHIP bill: refused, nothing written, and the payments
        // window lists the payments again with the reason.
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("method", "deletePayment");
        request.setParameter("id", "101");
        request.setParameter("billingNo", "42");
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setTotal(new BigDecimal("100.00"));
        header.setPaid(new BigDecimal("50.00"));
        header.setDemographicNo(7);
        header.setPayProgram("HCP");
        BillingONPayment paid = carlosPayment(101, "50.00");
        paid.setBillingOnCheader1(header);
        BillingONPaymentDao payments = mock(BillingONPaymentDao.class);
        when(payments.find(101)).thenReturn(paid);
        when(payments.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(paid));
        BillingONCHeader1Dao headers = mock(BillingONCHeader1Dao.class);
        when(headers.findForUpdate(42)).thenReturn(header);
        when(headers.find((Object) Integer.valueOf(42))).thenReturn(header);
        BillingONExtDao ext = mock(BillingONExtDao.class);
        BillingOnItemPaymentDao itemPayments = mock(BillingOnItemPaymentDao.class);
        registerMock(BillingONPaymentDao.class, payments);
        registerMock(BillingONCHeader1Dao.class, headers);
        registerMock(BillingONExtDao.class, ext);
        registerMock(BillingOnItemPaymentDao.class, itemPayments);
        registerMock(BillingPaymentDeletionService.class,
                new BillingPaymentDeletionService(payments, headers, ext, itemPayments));

        String result = new BillingOnPayments2Action().execute();

        assertThat(result).isEqualTo("success");
        BillingOnThirdPartyPaymentsViewModel model =
                (BillingOnThirdPartyPaymentsViewModel) request.getAttribute("paymentsViewModel");
        assertThat(model.getErrors()).containsExactly("Payments on a Ministry or deleted bill cannot be deleted here.");
        verify(payments, never()).remove(anyInt());
        verify(itemPayments, never()).deleteByPaymentId(anyInt());
        verify(headers, never()).merge(any());
        verify(ext, never()).setExtItem(anyInt(), anyInt(), any(), any(), any(), org.mockito.ArgumentMatchers.anyChar());
        assertThat(header.getPaid()).isEqualByComparingTo("50.00");
    }

    @Test
    void shouldListPaymentsWithReason_whenDeletionOnDeletedBillRefused() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("method", "deletePayment");
        request.setParameter("id", "101");
        request.setParameter("billingNo", "42");
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setTotal(new BigDecimal("100.00"));
        header.setPaid(new BigDecimal("50.00"));
        header.setDemographicNo(7);
        header.setPayProgram("PAT");
        header.setStatus("D");
        BillingONPayment paid = carlosPayment(101, "50.00");
        paid.setBillingOnCheader1(header);
        BillingONPaymentDao payments = mock(BillingONPaymentDao.class);
        when(payments.find(101)).thenReturn(paid);
        when(payments.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(paid));
        BillingONCHeader1Dao headers = mock(BillingONCHeader1Dao.class);
        when(headers.findForUpdate(42)).thenReturn(header);
        when(headers.find((Object) Integer.valueOf(42))).thenReturn(header);
        BillingONExtDao ext = mock(BillingONExtDao.class);
        BillingOnItemPaymentDao itemPayments = mock(BillingOnItemPaymentDao.class);
        registerMock(BillingONPaymentDao.class, payments);
        registerMock(BillingONCHeader1Dao.class, headers);
        registerMock(BillingONExtDao.class, ext);
        registerMock(BillingOnItemPaymentDao.class, itemPayments);
        registerMock(BillingPaymentDeletionService.class,
                new BillingPaymentDeletionService(payments, headers, ext, itemPayments));

        String result = new BillingOnPayments2Action().execute();

        assertThat(result).isEqualTo("success");
        BillingOnThirdPartyPaymentsViewModel model =
                (BillingOnThirdPartyPaymentsViewModel) request.getAttribute("paymentsViewModel");
        assertThat(model.getErrors()).containsExactly("Payments on a Ministry or deleted bill cannot be deleted here.");
        verify(payments, never()).remove(anyInt());
        verify(headers, never()).merge(any());
    }

    // -- Payment deletion audit (#7154 F3): who removed which payment from which invoice.

    /** A POST deleting payment 9 of invoice 4242 whose deletion service is {@code deletion}. */
    private void storedPayment(int id, int bill) {
        var payments = createAndRegisterMock(BillingONPaymentDao.class);
        var payment = new BillingONPayment();
        payment.setBillingNo(bill);
        when(payments.find(id)).thenReturn(payment);
    }

    private MockHttpServletRequest deletePayment9Of4242(BillingPaymentDeletionService deletion) {
        storedPayment(9, 4242);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("id", "9");
        request.setParameter("billingNo", "4242");
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        registerMock(BillingPaymentDeletionService.class, deletion);
        BillingONCHeader1Dao headers = mock(BillingONCHeader1Dao.class);
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setTotal(new BigDecimal("50.00"));
        header.setPaid(new BigDecimal("20.00"));
        when(headers.find((Object) Integer.valueOf(4242))).thenReturn(header);
        registerMock(BillingONCHeader1Dao.class, headers);
        return request;
    }

    @Test
    void shouldAuditDeletion_whenPaymentDeleted() throws Exception {
        BillingPaymentDeletionService deletion = mock(BillingPaymentDeletionService.class);
        when(deletion.deletePayment(9)).thenReturn(new BillingPaymentDeletionService.DeletedPayment(4242, 77));
        deletePayment9Of4242(deletion);

        String result = new BillingOnPayments2Action().deletePayment();

        assertThat(result).isEqualTo("success");
        logActionMock.verify(() -> LogAction.addLogSynchronous(mockLoggedInInfo, LogConst.DELETE,
                LogConst.CON_BILLING, "4242", "77", "paymentId=9"), times(1));
    }

    @Test
    void shouldAuditWithoutPatient_whenBillHasNoPatient() throws Exception {
        BillingPaymentDeletionService deletion = mock(BillingPaymentDeletionService.class);
        when(deletion.deletePayment(9)).thenReturn(new BillingPaymentDeletionService.DeletedPayment(4242, null));
        deletePayment9Of4242(deletion);

        new BillingOnPayments2Action().deletePayment();

        logActionMock.verify(() -> LogAction.addLogSynchronous(mockLoggedInInfo, LogConst.DELETE,
                LogConst.CON_BILLING, "4242", null, "paymentId=9"), times(1));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Delete the refunds recorded after this payment first.",
            "This payment has extension records that cannot be matched to its invoice. It was not deleted.",
            "This payment has item allocations that cannot be matched to its invoice. It was not deleted."
    })
    void shouldNotAudit_whenDeletionRefused(String reason) throws Exception {
        BillingPaymentDeletionService deletion = mock(BillingPaymentDeletionService.class);
        when(deletion.deletePayment(9)).thenThrow(new BillingValidationException(reason));
        MockHttpServletRequest request = deletePayment9Of4242(deletion);

        String result = new BillingOnPayments2Action().deletePayment();

        assertThat(result).isEqualTo("success");
        assertThat(((BillingOnThirdPartyPaymentsViewModel) request.getAttribute("paymentsViewModel"))
                .getErrors()).containsExactly(reason);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldNotAudit_whenPaymentNotFound() throws Exception {
        BillingPaymentDeletionService deletion = mock(BillingPaymentDeletionService.class);
        when(deletion.deletePayment(9)).thenThrow(new BillingPaymentDeletionService.PaymentNotFoundException(9));
        MockHttpServletRequest request = deletePayment9Of4242(deletion);

        String result = new BillingOnPayments2Action().deletePayment();

        assertThat(result).isEqualTo("success");
        assertThat(request.getAttribute("paymentsViewModel")).isNotNull();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldStillListPayments_whenAuditThrowsAfterDeletion() throws Exception {
        // LogAction.addLogSynchronous swallows a persistence failure but throws
        // IllegalStateException when the session has no signed-in user. The payment is already
        // deleted and committed, so the operator must see the payments, not an error page.
        BillingPaymentDeletionService deletion = mock(BillingPaymentDeletionService.class);
        when(deletion.deletePayment(9)).thenReturn(new BillingPaymentDeletionService.DeletedPayment(4242, 77));
        MockHttpServletRequest request = deletePayment9Of4242(deletion);

        logActionMock.when(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), any(), any(), any(),
                any(), any())).thenThrow(new IllegalStateException("An audit entry needs the signed-in user"));

        String result = new BillingOnPayments2Action().deletePayment();

        assertThat(result).isEqualTo("success");
        BillingOnThirdPartyPaymentsViewModel model =
                (BillingOnThirdPartyPaymentsViewModel) request.getAttribute("paymentsViewModel");
        assertThat(model.getErrors()).isEmpty();
    }

    // -- One payment per rendering of the payments window (issue #4225) --------
    //
    // A double click, a repeat after a lost response, or Save followed by Save & settle on
    // the same page used to record the payment again (and add it to the invoice's paid
    // total again). The window's token makes the second submission write nothing.

    /** Invoice 4242 exists and is open; returns the save service the action will call. */
    private BillingPaymentSaveService openInvoice4242() {
        BillingONItemDao itemDao = mock(BillingONItemDao.class);
        when(itemDao.find(11)).thenReturn(new BillingONItem());
        registerMock(BillingONItemDao.class, itemDao);
        BillingONCHeader1Dao headerDao = mock(BillingONCHeader1Dao.class);
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setStatus(BillingONCHeader1.OPEN);
        when(headerDao.find(4242)).thenReturn(header);
        registerMock(BillingONCHeader1Dao.class, headerDao);
        BillingPaymentSaveService saveService = mock(BillingPaymentSaveService.class);
        registerMock(BillingPaymentSaveService.class, saveService);
        return saveService;
    }

    /** A Save of {@code paymentValue} on invoice 4242 from a window whose token is bound to {@code boundTo}. */
    private MockHttpServletRequest windowSave(String paymentValue, String boundTo) {
        MockHttpServletRequest request = savePaymentRequestWithItem(paymentValue, "0.00");
        request.removeParameter("status");
        request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_ON_PAYMENT, boundTo));
        return request;
    }

    /** The same window's Save sent again (same session, same token) with {@code paymentValue}. */
    private MockHttpServletRequest resend(MockHttpServletRequest first, String paymentValue) {
        MockHttpServletRequest repeat = savePaymentRequestWithItem(paymentValue, "0.00");
        repeat.removeParameter("status");
        repeat.setSession(first.getSession());
        repeat.setParameter(FormSubmissionGuard.PARAMETER, first.getParameter(FormSubmissionGuard.PARAMETER));
        return repeat;
    }

    private MockHttpServletResponse send(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        new BillingOnPayments2Action().savePayment();
        return response;
    }

    @Test
    void shouldRecordThePaymentOnce_whenTheSameWindowIsSavedTwice() throws Exception {
        BillingPaymentSaveService saveService = openInvoice4242();
        MockHttpServletRequest first = windowSave("10.00", "4242");

        MockHttpServletResponse firstResponse = send(first);
        MockHttpServletResponse repeatResponse = send(resend(first, "10.00"));

        verify(saveService, times(1)).saveThirdPartyPayment(any(BillingPaymentSaveService.Command.class));
        assertThat(transactions.commits).isEqualTo(1);
        // The repeat ends as the first save did, so the window reports success and reloads.
        assertThat(firstResponse.getContentAsString()).isEqualTo("{\"ret\":0}");
        assertThat(repeatResponse.getContentAsString()).isEqualTo("{\"ret\":0}");
    }

    @Test
    void shouldSettleWithoutAddingAReceipt_whenALegacyWindowHasNoSubmissionToken() throws Exception {
        BillingPaymentSaveService saveService = openInvoice4242();
        var request = savePaymentRequestWithItem("0.00", "0.00");
        request.removeParameter(FormSubmissionGuard.PARAMETER);
        request.setParameter("status", BillingONCHeader1.SETTLED);

        MockHttpServletResponse response = send(request);

        assertThat(response.getContentAsString()).isEqualTo("{\"ret\":0}");
        verify(saveService).updateStatusOnly(4242, BillingONCHeader1.SETTLED);
        verify(saveService, never()).saveThirdPartyPayment(any());
    }

    @Test
    void shouldSettleOnce_whenSaveAndSettleIsSentTwiceWithNoAmounts() throws Exception {
        BillingPaymentSaveService saveService = openInvoice4242();
        MockHttpServletRequest first = windowSave("0.00", "4242");
        first.setParameter("status", BillingONCHeader1.SETTLED);
        MockHttpServletRequest repeat = resend(first, "0.00");
        repeat.setParameter("status", BillingONCHeader1.SETTLED);

        send(first);
        MockHttpServletResponse repeatResponse = send(repeat);

        verify(saveService, times(1)).updateStatusOnly(4242, BillingONCHeader1.SETTLED);
        assertThat(repeatResponse.getContentAsString()).isEqualTo("{\"ret\":0}");
    }

    @Test
    void shouldRefuseWithoutWriting_whenTheWindowWasOpenedForAnotherInvoice() throws Exception {
        BillingPaymentSaveService saveService = openInvoice4242();

        MockHttpServletResponse response = send(windowSave("10.00", "9999"));

        verify(saveService, never()).saveThirdPartyPayment(any(BillingPaymentSaveService.Command.class));
        assertThat(transactions.commits).isZero();
        assertThat(response.getContentAsString()).contains("\"ret\":1").contains("out of date");
    }

    @Test
    void shouldSaveTheCorrectedRetry_whenTheFirstSaveWasRejectedAndRolledBack() throws Exception {
        BillingPaymentSaveService saveService = openInvoice4242();
        doThrow(new BillingValidationException("Item 11 is no longer billable"))
                .doNothing()
                .when(saveService).saveThirdPartyPayment(any(BillingPaymentSaveService.Command.class));
        MockHttpServletRequest first = windowSave("10.00", "4242");

        MockHttpServletResponse rejected = send(first);
        MockHttpServletResponse retried = send(resend(first, "10.00"));

        assertThat(rejected.getContentAsString()).contains("\"ret\":1").contains("no longer billable");
        assertThat(transactions.rollbacks).isEqualTo(1);
        verify(saveService, times(2)).saveThirdPartyPayment(any(BillingPaymentSaveService.Command.class));
        assertThat(retried.getContentAsString()).isEqualTo("{\"ret\":0}");
    }

    @Test
    void shouldSaveTheCorrectedRetry_whenAnAmountWasRejectedBeforeAnyWrite() throws Exception {
        BillingPaymentSaveService saveService = openInvoice4242();
        MockHttpServletRequest first = windowSave("abc", "4242");

        MockHttpServletResponse rejected = send(first);
        MockHttpServletResponse corrected = send(resend(first, "10.00"));

        assertThat(rejected.getContentAsString()).contains("Invalid amount on row 0");
        verify(saveService, times(1)).saveThirdPartyPayment(any(BillingPaymentSaveService.Command.class));
        assertThat(corrected.getContentAsString()).isEqualTo("{\"ret\":0}");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-02-31", "2026-06-31", "31-01-2026", "2026-13-01", " "})
    void shouldRefuseThePayment_whenItsDateDoesNotExist(String typed) throws Exception {
        BillingPaymentSaveService saveService = openInvoice4242();
        MockHttpServletRequest first = windowSave("10.00", "4242");
        first.setParameter("paymentDate", typed);
        MockHttpServletRequest corrected = resend(first, "10.00");

        MockHttpServletResponse refused = send(first);

        assertThat(refused.getContentAsString()).contains("\"ret\":1").contains("payment not saved");
        verifyNoInteractions(saveService);
        // The refusal leaves the window's token free for the corrected date.
        assertThat(send(corrected).getContentAsString()).isEqualTo("{\"ret\":0}");
    }

    @Test
    void shouldNotSettle_whenThePaymentDateDoesNotExist() throws Exception {
        BillingPaymentSaveService saveService = openInvoice4242();
        MockHttpServletRequest request = windowSave("0.00", "4242");
        request.setParameter("status", BillingONCHeader1.SETTLED);
        request.setParameter("paymentDate", "2026-02-31");

        assertThat(send(request).getContentAsString()).contains("\"ret\":1").contains("payment not saved");
        verifyNoInteractions(saveService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-04-09", "2026-4-9", " 2026-04-09 "})
    void shouldSaveThePaymentUnderTheTypedDate_whenItExists(String typed) throws Exception {
        BillingPaymentSaveService saveService = openInvoice4242();
        MockHttpServletRequest request = windowSave("10.00", "4242");
        request.setParameter("paymentDate", typed);

        assertThat(send(request).getContentAsString()).isEqualTo("{\"ret\":0}");

        ArgumentCaptor<BillingPaymentSaveService.Command> command = forClass(BillingPaymentSaveService.Command.class);
        verify(saveService).saveThirdPartyPayment(command.capture());
        assertThat(command.getValue().paymentDate)
                .isEqualTo(java.sql.Timestamp.valueOf("2026-04-09 00:00:00"));
    }

    @Test
    void shouldIssueATokenForTheInvoice_whenThePaymentsWindowIsRendered() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("billingNo", "4242");
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        BillingONCHeader1Dao headerDao = mock(BillingONCHeader1Dao.class);
        // listPayments looks the invoice up by its boxed number, which is the find(Object) overload.
        when(headerDao.find(Integer.valueOf(4242))).thenReturn(new BillingONCHeader1());
        registerMock(BillingONCHeader1Dao.class, headerDao);

        String result = new BillingOnPayments2Action().listPayments();

        assertThat(response.getErrorMessage()).isNull();
        assertThat(result).isEqualTo("success");

        String token = (String) request.getAttribute("formSubmissionToken");
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(), token,
                FormSubmissionGuard.Scope.BILLING_ON_PAYMENT, "4242", 0);
        assertThat(attempt.verdict()).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
        attempt.claim().close();
    }

    @Test
    void shouldPostTheWindowsToken_withEverySave() throws Exception {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingON3rdPayments.jsp"));
        int form = jsp.indexOf("id=\"editPayment\"");
        int token = jsp.indexOf("name=\"" + FormSubmissionGuard.PARAMETER + "\"");

        // Both Save and Save & settle serialize #editPayment, so the token must be inside it.
        assertThat(form).isPositive();
        assertThat(token).isGreaterThan(form);
        assertThat(jsp.indexOf("</form>", form)).isGreaterThan(token);
        assertThat(jsp.substring(token)).startsWith("name=\"carlosFormSubmission\" value=\"<carlos:encode value='${formSubmissionToken}' context='htmlAttribute'/>\"");
    }
}
