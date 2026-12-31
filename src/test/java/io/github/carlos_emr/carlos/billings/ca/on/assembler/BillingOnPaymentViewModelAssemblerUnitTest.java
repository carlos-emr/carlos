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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnPaymentViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPremiumDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.RaDetailDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.BillingONPremium;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.RaDetail;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import jakarta.servlet.jsp.jstl.core.Config;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import java.math.BigDecimal;
import java.util.Date;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Smoke tests for {@link BillingOnPaymentViewModelAssembler}, the 500+
 * LOC payment-report assembler. Pins the no-provider-selected guard,
 * the SecurityException path for {@code isThisProviderOnly} with no
 * OHIP, and the report-rendered=false short-circuit so a future refactor
 * of the entry point fails this suite instead of silently shipping an
 * empty report or DAO-storming the page when no filter was selected.
 */
@DisplayName("BillingOnPaymentViewModelAssembler smoke")
@Tag("unit")
@Tag("billing")
class BillingOnPaymentViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private ProviderDao providerDao;
    private RaDetailDao raDetailDao;
    private BillingONCHeader1Dao bCh1Dao;
    private BillingONPremiumDao bPremiumDao;
    private BillingONPaymentDao bPaymentDao;
    private BillingOnItemPaymentDao bItemPaymentDao;
    private DemographicDao demographicDao;
    private LoggedInInfo loggedInInfo;
    private BillingOnPaymentViewModelAssembler assembler;

    @BeforeEach
    void setUp() {
        providerDao = mock(ProviderDao.class);
        raDetailDao = mock(RaDetailDao.class);
        bCh1Dao = mock(BillingONCHeader1Dao.class);
        bPremiumDao = mock(BillingONPremiumDao.class);
        bPaymentDao = mock(BillingONPaymentDao.class);
        bItemPaymentDao = mock(BillingOnItemPaymentDao.class);
        demographicDao = mock(DemographicDao.class);
        loggedInInfo = mock(LoggedInInfo.class);

        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999");
        when(providerDao.getBillableProviders()).thenReturn(Collections.emptyList());

        when(security.readOnlySnapshot(eq(loggedInInfo), any())).thenCallRealMethod();
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 456)).thenReturn(true);
        assembler = new BillingOnPaymentViewModelAssembler(
                providerDao, raDetailDao, bCh1Dao, bPremiumDao,
                bPaymentDao, bItemPaymentDao, demographicDao, security);
    }

    @Test
    void shouldShortCircuit_whenNoProviderSelected() {
        // No providerList param: the form hasn't been submitted yet.
        // reportRendered must be false so the JSP doesn't render empty
        // RA / premium / 3rd-party tables and the DAOs don't get called
        // for those queries.
        MockHttpServletRequest req = new MockHttpServletRequest();

        BillingOnPaymentViewModel vm = assembler.assemble(req, loggedInInfo, false, false);

        assertThat(vm).isNotNull();
        assertThat(vm.isReportRendered())
                .as("no providerList → reportRendered=false")
                .isFalse();
    }

    @Test
    void shouldShortCircuit_whenStartDateUnparseable() {
        // Bad date string lands in the catch-and-error branch; the form
        // still renders but the report doesn't run.
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("startDateText", "not-a-date");
        req.setParameter("providerList", "");

        BillingOnPaymentViewModel vm = assembler.assemble(req, loggedInInfo, false, false);

        assertThat(vm).isNotNull();
        assertThat(vm.isReportRendered()).isFalse();
        assertThat(vm.getErrorMsg()).isNotEmpty();
    }

    /**
     * Assembles with Toronto as the JVM zone, on a new thread. {@code CachedDateFormats} keeps one
     * formatter per pattern per thread, holding the zone that was the default when it was built,
     * so on this test thread the dates could still parse in whatever zone an earlier test used.
     */
    private BillingOnPaymentViewModel assembleInToronto(MockHttpServletRequest req) throws Exception {
        TimeZone original = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"));
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            return executor.submit(() -> assembler.assemble(req, loggedInInfo, false, false)).get();
        } finally {
            executor.shutdownNow();
            TimeZone.setDefault(original);
        }
    }

    @Test
    @DisplayName("should reject an end date one day before the start across spring forward (#6047)")
    void shouldRejectEndBeforeStart_whenSpanIsTheSpringForwardDay() throws Exception {
        // 2026-03-08 is 23 hours long in Toronto. Dividing elapsed time by 24 hours counted
        // March 9 back to March 8 as zero days, so the reversed range ran the report.
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("startDateText", "2026-03-09");
        req.setParameter("endDateText", "2026-03-08");
        req.setParameter("providerList", "");

        BillingOnPaymentViewModel vm = assembleInToronto(req);

        assertThat(vm.getErrorMsg()).isNotEmpty();
        assertThat(vm.isReportRendered()).isFalse();
        verify(raDetailDao, never()).getRaDetailByDate(any(), any(), any());
    }

    @Test
    @DisplayName("should accept a one-day range that is the spring-forward day (#6047)")
    void shouldAcceptOrderedRange_whenSpanIsTheSpringForwardDay() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("startDateText", "2026-03-08");
        req.setParameter("endDateText", "2026-03-09");

        BillingOnPaymentViewModel vm = assembleInToronto(req);

        assertThat(vm.getErrorMsg()).isEmpty();
    }

    @ParameterizedTest
    @DisplayName("should refuse the dates in the language of the page, not in that of the browser")
    @CsvSource(delimiter = '|', textBlock = """
            yesterday  | 2026-03-09 | Date non valide
            2026-03-09 | 2026-03-08 | La date de fin précède la date de début
            """)
    void shouldRefuseTheDates_inTheLanguageThatTheUserHasChosen(String from, String to, String refusal) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("Accept-Language", "en-CA");
        Config.set(req.getSession(), Config.FMT_LOCALE, Locale.CANADA_FRENCH);
        req.setParameter("startDateText", from);
        req.setParameter("endDateText", to);

        assertThat(assembler.assemble(req, loggedInInfo, false, false).getErrorMsg()).isEqualTo(refusal);
    }

    @Test
    @DisplayName("should suggest dates that can be sent back if CARLOS does not have the language of the browser")
    void shouldSuggestDatesInDigits_whenTheBrowserIsPersian() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("Accept-Language", "fa-IR");

        BillingOnPaymentViewModel vm = assembler.assemble(req, loggedInInfo, false, false);

        assertThat(List.of(vm.getStartDateStr(), vm.getEndDateStr())).allMatch(date -> date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"));
    }

    @Test
    void shouldThrowSecurityException_whenIsThisProviderOnlyWithNoOhipNumber() {
        // _admin.invoices grant routes through the dropdown-restriction
        // path; provider with no OHIP number must throw, so that the
        // controller can send the user to /noRights.html.
        MockHttpServletRequest req = new MockHttpServletRequest();
        Provider p = new Provider();
        p.setProviderNo("999");
        p.setOhipNo("");
        when(providerDao.getProvider(anyString())).thenReturn(p);

        assertThatThrownBy(() -> assembler.assemble(req, loggedInInfo, true, false))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("OHIP");
    }

    @Test
    void shouldExposeProviderDropdown_whenBillableProvidersResolved() {
        // The dropdown must always populate, even when the report itself
        // doesn't render — operators see who's selectable before they
        // pick.
        MockHttpServletRequest req = new MockHttpServletRequest();
        Provider p1 = new Provider();
        p1.setProviderNo("100");
        p1.setLastName("Smith");
        p1.setFirstName("John");
        when(providerDao.getBillableProviders()).thenReturn(List.of(p1));

        BillingOnPaymentViewModel vm = assembler.assemble(req, loggedInInfo, false, false);

        assertThat(vm.getProviderOptions()).hasSize(1);
        assertThat(vm.getProviderOptions().get(0).displayName()).contains("Smith");
    }

    @Test
    void shouldRequestWholeCalendarMonthOfEndDate_whenQueryingRaDetails() {
        // RaDetailDao treats both bounds as inclusive (issue #4430), so the assembler must hand it
        // the first and the last day of the End Date's month for an RA paid on the 31st to appear.
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("providerList", "");
        req.setParameter("startDateText", "2026-10-05");
        req.setParameter("endDateText", "2026-10-20");

        assembler.assemble(req, loggedInInfo, false, false);

        ArgumentCaptor<Date> from = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> to = ArgumentCaptor.forClass(Date.class);
        verify(raDetailDao).getRaDetailByDate(from.capture(), to.capture(), any());
        assertThat(new java.sql.Date(from.getValue().getTime()).toLocalDate()).isEqualTo(java.time.LocalDate.of(2026, java.time.Month.OCTOBER, 1));
        assertThat(new java.sql.Date(to.getValue().getTime()).toLocalDate()).isEqualTo(java.time.LocalDate.of(2026, java.time.Month.OCTOBER, 31));
    }

    @Test
    void shouldIncludeReturnedBoundaryPremiums_inSubtotalAndFinalPaidTotal() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("providerList", "");
        req.setParameter("startDateText", "2026-12-30");
        req.setParameter("endDateText", "2026-12-31");
        BillingONPremium start = new BillingONPremium();
        start.setPayDate(java.sql.Date.valueOf("2026-12-30"));
        start.setAmountPay("11.11");
        BillingONPremium end = new BillingONPremium();
        end.setPayDate(java.sql.Date.valueOf("2026-12-31"));
        end.setAmountPay("22.22");
        when(bPremiumDao.getActiveRAPremiumsByPayDate(any(), any(), any())).thenReturn(List.of(start, end));

        BillingOnPaymentViewModel vm = assembler.assemble(req, loggedInInfo, false, false);

        assertThat(vm.getPremiumRows()).hasSize(2);
        assertThat(vm.getPremiumItemCount()).isEqualTo(2);
        assertThat(vm.getPremiumTotal()).isEqualTo("33.33");
        assertThat(vm.getFinalTotal()).isEqualTo("33.33");
        assertThat(vm.isPaymentsPartial()).isFalse();
    }

    @Test
    void shouldFlagPaymentsPartial_whenPremiumAmountCannotBeTallied() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("providerList", "");

        BillingONPremium premium = new BillingONPremium();
        premium.setAmountPay("not-money");
        premium.setPayDate(new Date());
        when(bPremiumDao.getActiveRAPremiumsByPayDate(any(), any(), any()))
                .thenReturn(List.of(premium));

        BillingOnPaymentViewModel vm = assembler.assemble(req, loggedInInfo, false, false);

        assertThat(vm.isPaymentsPartial()).isTrue();
        assertThat(vm.getPremiumRows()).hasSize(1);
        assertThat(vm.getPremiumRows().get(0).amountPaid()).isEqualTo("not-money");
        assertThat(vm.getPremiumTotal()).isEqualTo("0.00");
        assertThat(vm.getFinalTotal()).isEqualTo("0.00");
    }

    @Test
    void shouldFlagPaymentsPartial_whenThirdPartyItemFeeCannotBeTallied() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("providerList", "");

        BillingONCHeader1 header = mock(BillingONCHeader1.class);
        when(header.getId()).thenReturn(123);
        when(header.getBillingDate()).thenReturn(new Date());
        when(header.getDemographicNo()).thenReturn(456);
        when(header.getPayProgram()).thenReturn("PAT");
        when(header.getStatus()).thenReturn(BillingONCHeader1.OPEN);
        when(bCh1Dao.get3rdPartyInvoiceByDate(any(), any(), any()))
                .thenReturn(List.of(header));

        BillingONPayment payment = new BillingONPayment();
        payment.setBillingNo(123);
        payment.setTotal_payment(new BigDecimal("10.00"));
        payment.setTotal_refund(new BigDecimal("0.00"));
        payment.setPaymentDate(new Date());
        when(bPaymentDao.find3rdPartyPayRecordsByBills(any(), any(), any()))
                .thenReturn(List.of(payment));

        BillingONItem item = mock(BillingONItem.class);
        when(item.getId()).thenReturn(987);
        when(item.getCh1Id()).thenReturn(123);
        when(item.getFee()).thenReturn("bad-fee");
        when(item.getDx()).thenReturn("401");
        when(item.getServiceCode()).thenReturn("A001A");
        when(item.getServiceCount()).thenReturn("1");
        when(bCh1Dao.findActiveItemsByInvoiceNos(any())).thenReturn(List.of(item));
        when(bItemPaymentDao.findByBillingNos(any()))
                .thenReturn(Collections.emptyList());
        when(demographicDao.getDemographics(any())).thenReturn(Collections.emptyList());

        BillingOnPaymentViewModel vm = assembler.assemble(req, loggedInInfo, false, false);

        assertThat(vm.isPaymentsPartial()).isTrue();
        assertThat(vm.getThirdPartyRows()).hasSize(1);
        assertThat(vm.getThirdPartyRows().get(0).items().get(0).amtBilled()).isEqualTo("bad-fee");
        assertThat(vm.getThirdPartyBilledTotal()).isEqualTo("0.00");
    }

    private static BillingONCHeader1 thirdPartyInvoice(int id, String paid) {
        BillingONCHeader1 header = mock(BillingONCHeader1.class);
        when(header.getId()).thenReturn(id);
        when(header.getBillingDate()).thenReturn(new Date());
        when(header.getDemographicNo()).thenReturn(456);
        when(header.getPayProgram()).thenReturn("PAT");
        when(header.getStatus()).thenReturn(BillingONCHeader1.OPEN);
        when(header.getPaid()).thenReturn(new BigDecimal(paid));
        return header;
    }

    /** A zero-total payment row; with {@code linkedPayment} it is one OSCAR 19's correction page recorded. */
    private static BillingONPayment zeroTotalPayment(int id, int billingNo, String linkedPayment) {
        BillingONPayment payment = new BillingONPayment();
        payment.setId(id);
        payment.setBillingNo(billingNo);
        payment.setPaymentDate(new Date());
        if (linkedPayment != null) {
            io.github.carlos_emr.carlos.commn.model.BillingONExt linked =
                    new io.github.carlos_emr.carlos.commn.model.BillingONExt();
            linked.setId(id * 10);
            linked.setBillingNo(billingNo);
            linked.setPaymentId(id);
            linked.setKeyVal("payment");
            linked.setValue(linkedPayment);
            payment.getBillingONExtItems().add(linked);
        }
        return payment;
    }

    @Test
    void shouldReadFullLedgersInOneQuery_whenSeveralInvoicesHaveZeroTotalPayments() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("providerList", "");
        // Built before the stubbing below: Mockito refuses a mock stubbed inside thenReturn.
        List<BillingONCHeader1> invoices = List.of(thirdPartyInvoice(123, "25.00"), thirdPartyInvoice(124, "40.00"));
        when(bCh1Dao.get3rdPartyInvoiceByDate(any(), any(), any())).thenReturn(invoices);
        // The window query returns the rows without their ext items, so both look like nothing.
        when(bPaymentDao.find3rdPartyPayRecordsByBills(any(), any(), any()))
                .thenReturn(List.of(zeroTotalPayment(1, 123, null), zeroTotalPayment(2, 124, null)));
        when(bPaymentDao.find3rdPartyPaymentsByBillingNosWithExtItems(any()))
                .thenReturn(List.of(zeroTotalPayment(1, 123, "25.00"), zeroTotalPayment(2, 124, "40.00")));
        when(bCh1Dao.findActiveItemsByInvoiceNos(any())).thenReturn(Collections.emptyList());
        when(bItemPaymentDao.findByBillingNos(any())).thenReturn(Collections.emptyList());
        when(demographicDao.getDemographics(any())).thenReturn(Collections.emptyList());

        BillingOnPaymentViewModel vm = assembler.assemble(req, loggedInInfo, false, false);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Integer>> ids = ArgumentCaptor.forClass(List.class);
        verify(bPaymentDao).find3rdPartyPaymentsByBillingNosWithExtItems(ids.capture());
        assertThat(ids.getValue()).containsExactly(123, 124);
        verify(bPaymentDao, never()).find3rdPartyPaymentsByBillingNoWithExtItems(any());
        assertThat(vm.getThirdPartyRows()).hasSize(2);
        assertThat(vm.getThirdPartyPaidTotal()).isEqualTo("65.00");
    }

    private static BillingONPayment totalsPayment(int id, int billingNo, String paid, String discount) {
        BillingONPayment payment = new BillingONPayment();
        payment.setId(id);
        payment.setBillingNo(billingNo);
        payment.setTotal_payment(new BigDecimal(paid));
        payment.setTotal_refund(new BigDecimal("0.00"));
        payment.setTotal_discount(new BigDecimal(discount));
        payment.setTotal_credit(new BigDecimal("0.00"));
        payment.setPaymentDate(new Date());
        return payment;
    }

    private static BillingOnItemPayment itemPayment(int id, int paymentId, String paid) {
        BillingOnItemPayment itemPayment = new BillingOnItemPayment();
        itemPayment.setId(id);
        itemPayment.setCh1Id(123);
        itemPayment.setBillingOnItemId(987);
        itemPayment.setBillingOnPaymentId(paymentId);
        itemPayment.setPaid(new BigDecimal(paid));
        itemPayment.setRefund(new BigDecimal("0.00"));
        itemPayment.setDiscount(new BigDecimal("0.00"));
        itemPayment.setCredit(new BigDecimal("0.00"));
        return itemPayment;
    }

    private BillingOnPaymentViewModel assembleReportOfItem987(BillingONPayment windowPayment,
                                                              List<BillingONPayment> fullLedger,
                                                              List<BillingOnItemPayment> itemPayments) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("providerList", "");
        BillingONCHeader1 invoice = thirdPartyInvoice(123, "0.00");
        when(invoice.getTotal()).thenReturn(new BigDecimal("120.00"));
        when(bCh1Dao.get3rdPartyInvoiceByDate(any(), any(), any())).thenReturn(List.of(invoice));
        when(bPaymentDao.find3rdPartyPayRecordsByBills(any(), any(), any())).thenReturn(List.of(windowPayment));
        when(bPaymentDao.find3rdPartyPaymentsByBillingNosWithExtItems(any())).thenReturn(fullLedger);
        BillingONItem item = mock(BillingONItem.class);
        when(item.getId()).thenReturn(987);
        when(item.getCh1Id()).thenReturn(123);
        when(item.getFee()).thenReturn("100.00");
        when(item.getDx()).thenReturn("401");
        when(item.getServiceCode()).thenReturn("A001A");
        when(item.getServiceCount()).thenReturn("1");
        when(bCh1Dao.findActiveItemsByInvoiceNos(any())).thenReturn(List.of(item));
        when(bItemPaymentDao.findByBillingNos(any())).thenReturn(itemPayments);
        when(demographicDao.getDemographics(any())).thenReturn(Collections.emptyList());
        return assembler.assemble(req, loggedInInfo, false, false);
    }

    @Test
    void shouldCountOnlyWindowItemPayments_whenItemWasAlsoPaidEarlier() {
        BillingOnPaymentViewModel vm = assembleReportOfItem987(
                totalsPayment(2, 123, "40.00", "0.00"),
                List.of(totalsPayment(1, 123, "30.00", "0.00"), totalsPayment(2, 123, "40.00", "0.00")),
                List.of(itemPayment(1, 1, "30.00"), itemPayment(2, 2, "40.00")));

        assertThat(vm.getThirdPartyRows()).hasSize(1);
        assertThat(vm.getThirdPartyRows().get(0).items().get(0).amtPaid()).isEqualTo("40.00");
    }

    @Test
    void shouldCountEarlierPayments_inOutstanding() {
        BillingOnPaymentViewModel vm = assembleReportOfItem987(
                totalsPayment(2, 123, "40.00", "0.00"),
                List.of(totalsPayment(1, 123, "60.00", "0.00"), totalsPayment(2, 123, "40.00", "0.00")),
                List.of());

        assertThat(vm.getThirdPartyRows()).singleElement().satisfies(row -> {
            assertThat(row.totalBilled()).isEqualTo("100.00");
            assertThat(row.outstandingAmt()).isEqualTo("0.00");
            assertThat(row.outstandingBold()).isFalse();
        });
        assertThat(vm.getThirdPartyPaidTotal()).isEqualTo("40.00");
    }

    @Test
    void shouldSubtractDiscounts_fromOutstanding() {
        BillingONPayment payment = totalsPayment(2, 123, "60.00", "5.00");
        BillingOnPaymentViewModel vm = assembleReportOfItem987(payment, List.of(payment), List.of());

        assertThat(vm.getThirdPartyRows().get(0).outstandingAmt()).isEqualTo("35.00");
    }

    @Test
    void shouldReadFullLedger_whenEveryPaymentInWindowHasTotals() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("providerList", "");
        BillingONCHeader1 invoice = thirdPartyInvoice(123, "10.00");
        when(bCh1Dao.get3rdPartyInvoiceByDate(any(), any(), any())).thenReturn(List.of(invoice));
        BillingONPayment payment = new BillingONPayment();
        payment.setId(1);
        payment.setBillingNo(123);
        payment.setTotal_payment(new BigDecimal("10.00"));
        payment.setPaymentDate(new Date());
        when(bPaymentDao.find3rdPartyPayRecordsByBills(any(), any(), any())).thenReturn(List.of(payment));
        when(bPaymentDao.find3rdPartyPaymentsByBillingNosWithExtItems(any())).thenReturn(List.of(payment));
        when(bCh1Dao.findActiveItemsByInvoiceNos(any())).thenReturn(Collections.emptyList());
        when(bItemPaymentDao.findByBillingNos(any())).thenReturn(Collections.emptyList());
        when(demographicDao.getDemographics(any())).thenReturn(Collections.emptyList());

        BillingOnPaymentViewModel vm = assembler.assemble(req, loggedInInfo, false, false);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Integer>> ids = ArgumentCaptor.forClass(List.class);
        verify(bPaymentDao).find3rdPartyPaymentsByBillingNosWithExtItems(ids.capture());
        assertThat(ids.getValue()).containsExactly(123);
        assertThat(vm.getThirdPartyPaidTotal()).isEqualTo("10.00");
    }

    @Test
    void shouldSkipInvoiceWithNoWindowPayment_whenAnotherInvoiceHasOne() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("providerList", "");
        List<BillingONCHeader1> invoices = List.of(thirdPartyInvoice(123, "0.00"), thirdPartyInvoice(124, "0.00"));
        when(bCh1Dao.get3rdPartyInvoiceByDate(any(), any(), any())).thenReturn(invoices);
        BillingONPayment payment = totalsPayment(2, 123, "40.00", "0.00");
        when(bPaymentDao.find3rdPartyPayRecordsByBills(any(), any(), any())).thenReturn(List.of(payment));
        when(bPaymentDao.find3rdPartyPaymentsByBillingNosWithExtItems(any())).thenReturn(List.of(payment));
        when(bCh1Dao.findActiveItemsByInvoiceNos(any())).thenReturn(Collections.emptyList());
        when(bItemPaymentDao.findByBillingNos(any())).thenReturn(Collections.emptyList());
        when(demographicDao.getDemographics(any())).thenReturn(Collections.emptyList());

        BillingOnPaymentViewModel vm = assembler.assemble(req, loggedInInfo, false, false);

        assertThat(vm.getThirdPartyRows()).hasSize(1);
        assertThat(vm.getThirdPartyRows().get(0).billingNo()).isEqualTo("123");
        assertThat(vm.getThirdPartyItemCount()).isEqualTo(1);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Integer>> ids = ArgumentCaptor.forClass(List.class);
        verify(bPaymentDao, times(1)).find3rdPartyPaymentsByBillingNosWithExtItems(ids.capture());
        assertThat(ids.getValue()).containsExactly(123);
    }

    @ParameterizedTest
    @CsvSource({"HCP,O", "RMB,O", "WCB,O", "PAT,D"})
    void shouldHideOutstanding_whenBillIsHcpRmbWcbOrDeleted(String payProgram, String status) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("providerList", "");
        BillingONCHeader1 invoice = thirdPartyInvoice(123, "0.00");
        when(invoice.getPayProgram()).thenReturn(payProgram);
        when(invoice.getStatus()).thenReturn(status);
        BillingONPayment payment = totalsPayment(2, 123, "40.00", "0.00");
        when(bCh1Dao.get3rdPartyInvoiceByDate(any(), any(), any())).thenReturn(List.of(invoice));
        when(bPaymentDao.find3rdPartyPayRecordsByBills(any(), any(), any())).thenReturn(List.of(payment));
        when(bPaymentDao.find3rdPartyPaymentsByBillingNosWithExtItems(any())).thenReturn(List.of(payment));
        when(bCh1Dao.findActiveItemsByInvoiceNos(any())).thenReturn(Collections.emptyList());
        when(bItemPaymentDao.findByBillingNos(any())).thenReturn(Collections.emptyList());
        when(demographicDao.getDemographics(any())).thenReturn(Collections.emptyList());

        BillingOnPaymentViewModel vm = assembler.assemble(req, loggedInInfo, false, false);

        assertThat(vm.getThirdPartyRows()).hasSize(1);
        assertThat(vm.getThirdPartyRows().get(0).hasOutstanding()).isFalse();
        assertThat(vm.getThirdPartyRows().get(0).outstandingAmt()).isEmpty();
    }

    @Test
    void shouldTreatBlankRaPaidAmountAsZero_whenRenderingRaReport() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("providerList", "");

        RaDetailRowFixture fixture = arrangeRaDetailWithPaidAmount("");

        BillingOnPaymentViewModel vm = assembler.assemble(req, loggedInInfo, false, false);

        assertThat(vm.getRaRows()).hasSize(1);
        assertThat(vm.getRaPaidTotal()).isEqualTo("0.00");
        assertThat(vm.getRaAdjTotal()).isEqualTo("10.00");
        assertThat(fixture.header.getStatus()).isEqualTo(BillingONCHeader1.OPEN);
    }

    @Test
    void shouldThrowDataLoadException_whenRaPaidAmountIsMalformed() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("providerList", "");
        arrangeRaDetailWithPaidAmount("not-money");

        assertThatThrownBy(() -> assembler.assemble(req, loggedInInfo, false, false))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException.class)
                .hasMessageContaining("RA payment amount");
    }

    private RaDetailRowFixture arrangeRaDetailWithPaidAmount(String amountPay) {
        // The assembler stitches one RA detail row together with its matching
        // header/item lookups; keep the fixture minimal so failures point at
        // payment parsing rather than unrelated report state.
        RaDetail rad = new RaDetail();
        rad.setBillingNo(42);
        rad.setServiceCode("A001A");
        rad.setServiceDate("2026-04-01");
        rad.setAmountClaim("10.00");
        rad.setAmountPay(amountPay);
        when(raDetailDao.getRaDetailByDate(any(), any(), any()))
                .thenReturn(List.of(rad));

        BillingONCHeader1 header = mock(BillingONCHeader1.class);
        when(header.getId()).thenReturn(42);
        when(header.getStatus()).thenReturn(BillingONCHeader1.OPEN);
        when(header.getBillingDate()).thenReturn(new Date());
        when(header.getDemographicNo()).thenReturn(456);
        when(bCh1Dao.getInvoicesByIds(List.of(42))).thenReturn(List.of(header));
        when(bCh1Dao.findItemsByInvoiceNos(List.of(42))).thenReturn(Collections.emptyList());
        return new RaDetailRowFixture(header);
    }

    private record RaDetailRowFixture(BillingONCHeader1 header) {
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "998"})
    void shouldRejectOutOfScopeProvider_whenSelfOrTeamRestricted(String provider) {
        Provider self = new Provider("999");
        self.setOhipNo("FAKE");
        when(providerDao.getProvider("999")).thenReturn(self);
        when(providerDao.getBillableProvidersOnTeam(self)).thenReturn(List.of(self));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("providerList", provider);

        assertThatThrownBy(() -> assembler.assemble(request, loggedInInfo, true, false))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> assembler.assemble(request, loggedInInfo, false, true))
                .isInstanceOf(SecurityException.class);
        org.mockito.Mockito.verifyNoInteractions(raDetailDao, bCh1Dao, bPremiumDao);
    }

    @Test
    void shouldOmitLockedPatients_whenCalculatingPayments() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("providerList", "");
        BillingONCHeader1 locked = mock(BillingONCHeader1.class);
        when(locked.getDemographicNo()).thenReturn(789);
        when(bCh1Dao.get3rdPartyInvoiceByDate(any(), any(), any())).thenReturn(List.of(locked));

        var result = assembler.assemble(request, loggedInInfo, false, false);

        verify(security).isAllowedAccessToPatientRecord(loggedInInfo, 789);
        assertThat(result.getThirdPartyRows()).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(demographicDao);
    }
}
