/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingServiceLine;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.PublicReason;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingShortcutPg2ViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Hospital Billing saves one claim per chosen service date, at the fees in force that day. The
 * Confirmation shows each date's own charge (#7283); it names a date a requested code has no fee
 * on and offers no Save, and a save that arrives anyway writes no claim (#7300). A code ticked in
 * page 1's grid is priced the same way, whatever fee page 1 posted beside it; a fee that has ended
 * is refused as the main billing review refuses it; a code with two fee rows on one effective date
 * is billed once; and a date listed twice is refused.
 *
 * <p>The fee lookup answers as {@code BillingServiceDao.findByServiceCodeAndLatestDate} does: the
 * fee whose first day is the latest on or before the day asked, and nothing before a code's first
 * fee. The in-force check ({@code findBillingCodesByCodeAndTerminationDate}) passes every fee
 * unless a test ends one. The synthetic codes and amounts are the ones #7283 and #7300 report.</p>
 *
 * @since 2026-12-19
 */
@DisplayName("BillingShortcutPg2Service dated claims")
@Isolated("Temporarily sets isNewONbilling property")
@Tag("unit")
@Tag("billing")
class BillingShortcutPg2DatedClaimsUnitTest extends CarlosUnitTestBase {

    private static final String UNIT_ERROR =
            "Error: service units for OHIP, WCB and bonus claims must be a whole number from 1 to 99.";
    private static final String PICK_FROM_CALENDAR =
            "Use Back to Edit and pick the service dates from the calendar.";

    private BillingDao billingDao;
    private BillingDetailDao billingDetailDao;
    private BillingServiceDao billingServiceDao;
    private BillingClaimSubmissionService submissionService;
    private BillingShortcutPg2Service service;
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private String previousNewBilling;

    @BeforeEach
    void setUp() {
        previousNewBilling = CarlosProperties.getInstance().getProperty("isNewONbilling");
        CarlosProperties.getInstance().setProperty("isNewONbilling", "true");
        billingDao = mock(BillingDao.class);
        billingDetailDao = mock(BillingDetailDao.class);
        billingServiceDao = mock(BillingServiceDao.class);
        submissionService = mock(BillingClaimSubmissionService.class);
        service = new BillingShortcutPg2Service(billingDao, billingDetailDao, mock(ProviderDao.class),
                mock(DemographicDao.class), billingServiceDao, mock(BillingPercLimitDao.class),
                submissionService);
        when(submissionService.addBillingRecord(any()))
                .thenReturn(new BillingClaimSubmissionService.SaveResult(true, 1));
        // No fee ends unless a test says so (endingFee).
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(any(), any()))
                .thenAnswer(call -> List.of(call.<String>getArgument(0)));

        // #7283: one fee to 6 November, another from the 7th.
        fees("X729A", "2026-11-01", "12.34", "2026-11-07", "23.45");
        // #7300: X730A has no fee before 7 November; X731A has one from the 1st.
        fees("X730A", "2026-11-07", "5.67");
        fees("X731A", "2026-11-01", "11.11");
        fees("A007A", "2010-01-01", "30.00");
        when(billingServiceDao.findByServiceCodeAndLatestDate(eq("E409A"), any()))
                .thenReturn(List.of(code("E409A", "", "0.5")));
    }

    @AfterEach
    void tearDown() {
        if (previousNewBilling == null) {
            CarlosProperties.getInstance().remove("isNewONbilling");
        } else {
            CarlosProperties.getInstance().setProperty("isNewONbilling", previousNewBilling);
        }
    }

    @Nested
    @DisplayName("each service date at its own fee (#7283)")
    class EachDateAtItsOwnFee {

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', textBlock = """
                dates in order          | 2026-11-02 2026-11-08 | 24.68 46.90 | 71.58
                later date chosen first | 2026-11-08 2026-11-02 | 46.90 24.68 | 71.58
                the fee change day      | 2026-11-06 2026-11-07 | 24.68 46.90 | 71.58
                same fee on both dates  | 2026-11-08 2026-11-09 | 46.90 46.90 | 93.80
                """)
        void shouldShowEachDateWithItsOwnCharge_whenSeveralDatesAreChosen(String scenario, String days,
                                                                           String charges, String billTotal) {
            BillingShortcutPg2ViewModel model = service.assemble(bill(calendar(days), "X729A", "2"), user);

            String html = model.getCalculationHtml();
            String[] day = days.split(" ");
            String[] charge = charges.split(" ");
            int previous = -1;
            for (int i = 0; i < day.length; i++) {
                int block = html.indexOf("<tr><td colspan='2'>Calculation for " + day[i] + "</td></tr>");
                assertThat(block).as(scenario + ": " + day[i] + " shown in the order chosen").isGreaterThan(previous);
                assertThat(html).as(scenario).contains("Total for " + day[i] + ": " + charge[i] + "</td></tr>");
                previous = block;
            }
            assertThat(html).as(scenario)
                    .endsWith("<tr><td align='right' colspan='2'><b>Total for 2 claims: " + billTotal + "</b></td></tr>");
            assertThat(model.getTotalAmount()).as(scenario).isEqualTo(billTotal);
            assertThat(model.getCombinedMsgs()).as(scenario).doesNotContain("Error");
            assertThat(model.isSaveRefused()).as(scenario).isFalse();
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', textBlock = """
                dates in order          | 2026-11-02 2026-11-08 | 12.34 23.45 | 24.68 46.90
                later date chosen first | 2026-11-08 2026-11-02 | 23.45 12.34 | 46.90 24.68
                the fee change day      | 2026-11-06 2026-11-07 | 12.34 23.45 | 24.68 46.90
                same fee on both dates  | 2026-11-08 2026-11-09 | 23.45 23.45 | 46.90 46.90
                """)
        void shouldSaveEachDateAtTheChargeItShowed_whenTheBillIsConfirmed(String scenario, String days,
                                                                          String fees, String charges) {
            MockHttpServletRequest request = bill(calendar(days), "X729A", "2");
            confirm(request);

            BillingShortcutPg2ViewModel model = service.assemble(request, user);

            String[] day = days.split(" ");
            String[] fee = fees.split(" ");
            String[] charge = charges.split(" ");
            InOrder saves = inOrder(submissionService);
            for (int i = 0; i < day.length; i++) {
                saves.verify(submissionService).getHospitalSubmission(any(), eq(day[i]), eq(charge[i]), any());
                saves.verify(submissionService).addBillingRecord(any());
            }
            ArgumentCaptor<List<BillingServiceLine>> lines = linesCaptor();
            verify(submissionService, times(2)).getHospitalSubmission(any(), any(), any(), lines.capture());
            assertThat(lines.getAllValues()).as(scenario)
                    .extracting(claim -> claim.getFirst().code() + " " + claim.getFirst().unit() + " x " + claim.getFirst().price())
                    .containsExactly("X729A 2 x " + fee[0], "X729A 2 x " + fee[1]);
            assertThat(model.getCalculationHtml()).endsWith("<br>Billing records were added.<br>");
            assertThat(model.getPostSaveAction()).isEqualTo(BillingShortcutPg2ViewModel.PostSaveAction.CLOSE_WINDOW);
        }

        @Test
        void shouldSaveEachDateAtItsOwnFee_onLegacyBillingPath() throws Exception {
            CarlosProperties.getInstance().setProperty("isNewONbilling", "false");
            MockHttpServletRequest request = legacyBill(calendar("2026-11-08 2026-11-02"), "X729A", "2");
            confirm(request);

            service.assemble(request, user);

            ArgumentCaptor<Billing> claims = ArgumentCaptor.forClass(Billing.class);
            verify(billingDao, times(2)).persist(claims.capture());
            assertThat(claims.getAllValues()).extracting(Billing::getTotal, Billing::getBillingDate)
                    .containsExactly(tuple("46.90", MyDateFormat.getSysDate("2026-11-08")),
                            tuple("24.68", MyDateFormat.getSysDate("2026-11-02")));
            ArgumentCaptor<BillingDetail> lines = ArgumentCaptor.forClass(BillingDetail.class);
            verify(billingDetailDao, times(2)).persist(lines.capture());
            assertThat(lines.getAllValues())
                    .extracting(BillingDetail::getServiceCode, BillingDetail::getBillingUnit, BillingDetail::getBillingAmount)
                    .containsExactly(tuple("X729A", "2", "4690"), tuple("X729A", "2", "2468"));
        }

        @Test
        void shouldShowTheSingleDateCalculationAsBefore_whenOneDateIsChosen() {
            BillingShortcutPg2ViewModel model = service.assemble(
                    bill(calendar("2026-04-02"), "A007A", "1", "E409A", "1"), user);

            assertThat(model.getCalculationHtml())
                    .startsWith("<tr><td colspan='2'>Calculation</td></tr><tr bgcolor='#EEEEFF'>")
                    .endsWith("</td></tr><tr><td align='right' colspan='2'>Total: 45.00</td></tr>")
                    .doesNotContain("Calculation for", "claims:");
            assertThat(model.getTotalAmount()).isEqualTo("45.00");
        }

        @Test
        void shouldSayThePercentageWarningOnce_whenSeveralDatesIgnoreItsUnit() {
            BillingShortcutPg2ViewModel model = service.assemble(
                    bill(calendar("2026-11-02 2026-11-08"), "X729A", "1", "E409A", "3"), user);

            assertThat(model.getCombinedMsgs())
                    .containsOnlyOnce("Warning: percentage code E409A is billed once; its unit count was ignored.");
            assertThat(model.isSaveRefused()).isFalse();
        }

        @Test
        void shouldSayTheUnitErrorOnce_whenEveryDateRefusesTheUnit() {
            BillingShortcutPg2ViewModel model = service.assemble(
                    bill(calendar("2026-11-02 2026-11-08"), "X729A", "100"), user);

            assertThat(model.getCombinedMsgs()).containsOnlyOnce(UNIT_ERROR);
            assertThat(model.getCalculationHtml()).isEmpty();
            assertThat(model.getTotalAmount()).isEqualTo("0.00");
            assertThat(model.isSaveRefused()).isTrue();
        }

        @Test
        void shouldStopTheSave_whenAClaimHeaderIsNotWritten() {
            when(submissionService.addBillingRecord(any()))
                    .thenReturn(new BillingClaimSubmissionService.SaveResult(false, 0));
            MockHttpServletRequest request = bill(calendar("2026-11-02 2026-11-08"), "X729A", "2");
            confirm(request);

            // The service's class-level transaction rolls back on this throw, so no claim of the
            // bill stays behind, and the page never reports a bill that was not saved.
            assertThatThrownBy(() -> service.assemble(request, user))
                    .isInstanceOf(BillingValidationException.class)
                    .hasMessage("Bill save rolled back: a hospital claim header was not written");
            verify(submissionService, times(1)).addBillingRecord(any());
            verify(submissionService, never()).getHospitalSubmission(any(), eq("2026-11-08"), any(), any());
        }
    }

    @Nested
    @DisplayName("a date a requested code has no fee on (#7300)")
    class NoFeeOnADate {

        @ParameterizedTest
        @ValueSource(strings = {"2026-11-10 2026-11-04", "2026-11-04 2026-11-10"})
        void shouldNameTheCodeAndTheDate_whenACodeHasNoFeeOnAChosenDate(String days) {
            BillingShortcutPg2ViewModel model = service.assemble(bill(calendar(days), "X730A", "2"), user);

            assertThat(model.getCombinedMsgs())
                    .contains("<font color='red'>Error: service code X730A has no fee on 2026-11-04. Use Back to"
                            + " Edit to change the date or the code; an administrator can add the fee.</font>")
                    .doesNotContain("no fee on 2026-11-10");
            assertThat(model.getCalculationHtml())
                    .contains("<tr bgcolor='#FFDDDD'><td align='right' width='20%'>X730A</td>"
                            + "<td align='right'>No fee on 2026-11-04</td></tr>")
                    .contains("Total for 2026-11-04: 0.00", "Total for 2026-11-10: 11.34");
            assertThat(model.isSaveRefused()).isTrue();
        }

        @ParameterizedTest
        @ValueSource(strings = {"2026-11-10 2026-11-04", "2026-11-04 2026-11-10"})
        void shouldStillPriceTheOtherCodes_whenOneCodeHasNoFeeOnADate(String days) {
            BillingShortcutPg2ViewModel model = service.assemble(
                    bill(calendar(days), "X730A", "2", "X731A", "1"), user);

            assertThat(model.getCombinedMsgs())
                    .containsOnlyOnce("has no fee")
                    .contains("service code X730A has no fee on 2026-11-04.");
            assertThat(model.getCalculationHtml())
                    .contains("Total for 2026-11-04: 11.11", "Total for 2026-11-10: 22.45");
            assertThat(model.isSaveRefused()).isTrue();
        }

        @Test
        void shouldNameEveryDate_whenACodeHasNoFeeOnSeveralDates() {
            BillingShortcutPg2ViewModel model = service.assemble(
                    bill(calendar("2026-11-03 2026-11-04"), "X730A", "1"), user);

            assertThat(model.getCombinedMsgs())
                    .contains("service code X730A has no fee on 2026-11-03.", "service code X730A has no fee on 2026-11-04.");
            assertThat(model.getTotalAmount()).isEqualTo("0.00");
        }

        @Test
        void shouldEncodeTheCode_whenAnUnpricedCodeCarriesMarkup() {
            BillingShortcutPg2ViewModel model = service.assemble(bill(calendar("2026-11-04"), "<i>X</i>", "1"), user);

            assertThat(model.getCombinedMsgs()).contains("service code &lt;i&gt;X&lt;/i&gt; has no fee").doesNotContain("<i>");
            assertThat(model.getCalculationHtml()).contains(">&lt;i&gt;X&lt;/i&gt;<").doesNotContain("<i>");
        }

        @ParameterizedTest(name = "new billing {0}, dates {1}")
        @CsvSource({
                "true, 2026-11-10 2026-11-04",
                "true, 2026-11-04 2026-11-10",
                "false, 2026-11-10 2026-11-04",
                "false, 2026-11-04 2026-11-10"
        })
        void shouldWriteNoClaim_whenASaveArrivesForADateACodeHasNoFeeOn(boolean newBilling, String days)
                throws Exception {
            CarlosProperties.getInstance().setProperty("isNewONbilling", String.valueOf(newBilling));
            MockHttpServletRequest request = legacyBill(calendar(days), "X730A", "2", "X731A", "1");
            confirm(request);

            assertRefusedUnpriced(request);
            verifyNoClaimWritten();
        }

        @Test
        void shouldSaveEveryClaim_whenTheDatesAreMovedOntoTheFee() {
            MockHttpServletRequest request = bill(calendar("2026-11-10 2026-11-07"), "X730A", "2", "X731A", "1");
            assertThat(service.assemble(request, user).isSaveRefused()).isFalse();
            confirm(request);

            service.assemble(request, user);

            InOrder saves = inOrder(submissionService);
            saves.verify(submissionService).getHospitalSubmission(any(), eq("2026-11-10"), eq("22.45"), any());
            saves.verify(submissionService).getHospitalSubmission(any(), eq("2026-11-07"), eq("22.45"), any());
        }

        @Test
        void shouldBillTheZeroFee_whenTheFeeInForceIsZero() {
            fees("X732A", "2026-11-01", "0.00");
            MockHttpServletRequest request = bill(calendar("2026-11-04"), "X731A", "1", "X732A", "1");
            BillingShortcutPg2ViewModel review = service.assemble(request, user);
            assertThat(review.getCombinedMsgs()).doesNotContain("Error");
            assertThat(review.isSaveRefused()).isFalse();
            confirm(request);

            service.assemble(request, user);

            ArgumentCaptor<List<BillingServiceLine>> lines = linesCaptor();
            verify(submissionService).getHospitalSubmission(any(), eq("2026-11-04"), eq("11.11"), lines.capture());
            assertThat(lines.getValue()).extracting(BillingServiceLine::code, BillingServiceLine::price)
                    .containsExactly(tuple("X731A", "11.11"), tuple("X732A", "0.00"));
        }
    }

    @Nested
    @DisplayName("the chosen service dates")
    class ChosenDates {

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", " \n "})
        void shouldRefuseTheBill_whenNoServiceDateIsChosen(String billDate) throws Exception {
            MockHttpServletRequest request = bill(billDate, "A007A", "1");

            BillingShortcutPg2ViewModel model = service.assemble(request, user);

            assertThat(model.getCombinedMsgs()).contains("Error: no service date was chosen. " + PICK_FROM_CALENDAR);
            assertThat(model.getCalculationHtml()).isEmpty();
            assertThat(model.getTotalAmount()).isEqualTo("0.00");
            assertThat(model.isSaveRefused()).isTrue();
            confirm(request);
            assertRefusedUnpriced(request);
            verifyNoClaimWritten();
        }

        @ParameterizedTest
        @ValueSource(strings = {"unused", "2026-02-30", "2026-4-2", "2026-04-02x", "02.04.2026"})
        void shouldRefuseTheBill_whenAChosenDateIsNotADate(String text) throws Exception {
            MockHttpServletRequest request = bill(calendar("2026-04-02 " + text), "A007A", "1");

            BillingShortcutPg2ViewModel model = service.assemble(request, user);

            assertThat(model.getCombinedMsgs())
                    .contains("Error: \"" + SafeEncode.forHtml(text) + "\" is not a service date. " + PICK_FROM_CALENDAR);
            // The real date is still priced, so the page shows what it would cost.
            assertThat(model.getCalculationHtml()).endsWith("Total: 30.00</td></tr>");
            assertThat(model.isSaveRefused()).isTrue();
            confirm(request);
            assertRefusedUnpriced(request);
            verifyNoClaimWritten();
        }

        @Test
        void shouldEncodeTheText_whenAChosenDateCarriesMarkup() {
            BillingShortcutPg2ViewModel model = service.assemble(bill("<b>2026</b>", "A007A", "1"), user);

            assertThat(model.getCombinedMsgs())
                    .contains("\"&lt;b&gt;2026&lt;/b&gt;\" is not a service date.")
                    .doesNotContain("<b>");
        }

        @Test
        void shouldPriceTheDate_whenTheListHasBlankLinesAroundIt() {
            BillingShortcutPg2ViewModel model = service.assemble(bill("\n 2026-04-02 \r\n\n", "A007A", "1"), user);

            assertThat(model.getCombinedMsgs()).isEmpty();
            assertThat(model.isSaveRefused()).isFalse();
            assertThat(model.getCalculationHtml()).endsWith("<tr><td align='right' colspan='2'>Total: 30.00</td></tr>");
        }

        @ParameterizedTest
        @ValueSource(strings = {"2026-11-02 2026-11-08 2026-11-02", "2026-11-02 2026-11-02 2026-11-08 2026-11-02"})
        void shouldRefuseTheBill_whenADateIsListedTwice(String days) throws Exception {
            // The calendar takes a day off when it is picked again; only an edited or replayed
            // request lists one twice, and it would bill that day twice.
            MockHttpServletRequest request = bill(calendar(days), "X729A", "1");

            BillingShortcutPg2ViewModel model = service.assemble(request, user);

            assertThat(model.getCombinedMsgs())
                    .containsOnlyOnce("Error: service date 2026-11-02 is listed more than once. " + PICK_FROM_CALENDAR);
            assertThat(model.getCalculationHtml()).containsOnlyOnce("Calculation for 2026-11-02")
                    .endsWith("<b>Total for 2 claims: 35.79</b></td></tr>");
            assertThat(model.isSaveRefused()).isTrue();
            confirm(request);
            assertRefusedUnpriced(request);
            verifyNoClaimWritten();
        }
    }

    @Nested
    @DisplayName("the service code rows")
    class ServiceCodeRows {

        @Test
        void shouldBillTheCodesBelowABlankRow_whenARowIsLeftEmpty() {
            MockHttpServletRequest request = bill(calendar("2026-11-08"));
            request.setParameter("serviceDate0", " ");
            request.setParameter("serviceDate1", "");
            request.setParameter("serviceDate2", " X729A ");
            request.setParameter("serviceUnit2", "2");
            // Row 4 (serviceDate3) is not posted at all; row 5 has no unit, which bills one.
            request.setParameter("serviceDate4", "X731A");
            confirm(request);

            service.assemble(request, user);

            ArgumentCaptor<List<BillingServiceLine>> lines = linesCaptor();
            verify(submissionService).getHospitalSubmission(any(), eq("2026-11-08"), eq("58.01"), lines.capture());
            assertThat(lines.getValue()).extracting(BillingServiceLine::code, BillingServiceLine::unit, BillingServiceLine::price)
                    .containsExactly(tuple("X729A", "2", "23.45"), tuple("X731A", "1", "11.11"));
        }
    }

    @Nested
    @DisplayName("codes ticked in page 1's grid")
    class TickedCodes {

        @ParameterizedTest
        @ValueSource(strings = {"2026-11-02 2026-11-08", "2026-11-08 2026-11-02"})
        void shouldSaveATickedCodeAtEachDatesFee_whenSeveralDatesAreChosen(String days) {
            // Page 1 posts the grid's fee as it reads it today; the review prices each date itself.
            MockHttpServletRequest request = tick(bill(calendar(days)), "X729A", "2");
            BillingShortcutPg2ViewModel review = service.assemble(request, user);
            assertThat(review.getCalculationHtml())
                    .contains("Total for 2026-11-02: 24.68", "Total for 2026-11-08: 46.90")
                    .doesNotContain("99.99");
            assertThat(review.isSaveRefused()).isFalse();
            confirm(request);

            service.assemble(request, user);

            String[] day = days.split(" ");
            InOrder saves = inOrder(submissionService);
            for (String each : day) {
                saves.verify(submissionService).getHospitalSubmission(any(), eq(each),
                        eq("2026-11-02".equals(each) ? "24.68" : "46.90"), any());
            }
            ArgumentCaptor<List<BillingServiceLine>> lines = linesCaptor();
            verify(submissionService, times(2)).getHospitalSubmission(any(), any(), any(), lines.capture());
            assertThat(lines.getAllValues()).extracting(List::getFirst)
                    .extracting(BillingServiceLine::code, BillingServiceLine::description, BillingServiceLine::unit,
                            BillingServiceLine::price)
                    .containsExactly(
                            tuple("X729A", "desc X729A", "2", "2026-11-02".equals(day[0]) ? "12.34" : "23.45"),
                            tuple("X729A", "desc X729A", "2", "2026-11-02".equals(day[1]) ? "12.34" : "23.45"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"2026-11-10 2026-11-04", "2026-11-04 2026-11-10"})
        void shouldNameTheDate_whenATickedCodeHasNoFeeOnIt(String days) throws Exception {
            MockHttpServletRequest request = tick(bill(calendar(days), "X731A", "1"), "X730A", "2");

            BillingShortcutPg2ViewModel model = service.assemble(request, user);

            assertThat(model.getCombinedMsgs())
                    .containsOnlyOnce("has no fee")
                    .contains("<font color='red'>Error: service code X730A has no fee on 2026-11-04. Use Back to"
                            + " Edit to change the date or the code; an administrator can add the fee.</font>");
            assertThat(model.getCalculationHtml())
                    .contains("<tr bgcolor='#FFDDDD'><td align='right' width='20%'>X730A</td>"
                            + "<td align='right'>No fee on 2026-11-04</td></tr>")
                    .contains("Total for 2026-11-04: 11.11", "Total for 2026-11-10: 22.45")
                    .doesNotContain("99.99");
            assertThat(model.isSaveRefused()).isTrue();
            confirm(request);
            assertRefusedUnpriced(request);
            verifyNoClaimWritten();
        }

        @Test
        void shouldPriceATickedPercentageCodeAtItsOwnRate_whenThePagePostsAnother() {
            MockHttpServletRequest request = tick(bill(calendar("2026-04-02"), "A007A", "1"), "E409A", "1");
            request.setParameter("price_xml_E409A", "");
            request.setParameter("perc_xml_E409A", "0.9");

            BillingShortcutPg2ViewModel model = service.assemble(request, user);

            assertThat(model.getTotalAmount()).isEqualTo("45.00");
            assertThat(model.getCalculationHtml()).contains("Percentage : 30.00 x 0.50 = 15.00");
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = "")
        void shouldBillOneUnit_whenTheTickedCodeHasNoCount(String unit) {
            MockHttpServletRequest request = tick(bill(calendar("2026-11-08")), "X731A", unit);
            confirm(request);

            service.assemble(request, user);

            ArgumentCaptor<List<BillingServiceLine>> lines = linesCaptor();
            verify(submissionService).getHospitalSubmission(any(), eq("2026-11-08"), eq("11.11"), lines.capture());
            assertThat(lines.getValue()).extracting(BillingServiceLine::code, BillingServiceLine::unit)
                    .containsExactly(tuple("X731A", "1"));
        }

        @Test
        void shouldBillTheCodeInCapitals_whenTheGridNamesItInLowerCase() {
            MockHttpServletRequest request = tick(bill(calendar("2026-11-08")), "x729a", "3");
            confirm(request);

            service.assemble(request, user);

            ArgumentCaptor<List<BillingServiceLine>> lines = linesCaptor();
            verify(submissionService).getHospitalSubmission(any(), eq("2026-11-08"), eq("70.35"), lines.capture());
            assertThat(lines.getValue()).extracting(BillingServiceLine::code, BillingServiceLine::unit,
                            BillingServiceLine::price)
                    .containsExactly(tuple("X729A", "3", "23.45"));
        }

        @Test
        void shouldIgnoreAParameter_whenItIsNotAGridCode() {
            MockHttpServletRequest request = bill(calendar("2026-11-08"), "X731A", "1");
            // Neither names a grid code: the old loop billed each as a code it made up.
            request.setParameter("code_xml_", "checked");
            request.setParameter("xcode_xml_X729A", "checked");

            BillingShortcutPg2ViewModel model = service.assemble(request, user);

            assertThat(model.getCombinedMsgs()).isEmpty();
            assertThat(model.getTotalAmount()).isEqualTo("11.11");
            verify(billingServiceDao).findByServiceCodeAndLatestDate(eq("X731A"), any());
            verify(billingServiceDao, never()).findByServiceCodeAndLatestDate(eq("X729A"), any());
            verify(billingServiceDao, never()).findByServiceCodeAndLatestDate(eq(""), any());
        }
    }

    @Nested
    @DisplayName("a fee that has ended")
    class EndedFees {

        @ParameterizedTest
        @ValueSource(strings = {"2026-11-04 2026-11-05", "2026-11-05 2026-11-04"})
        void shouldRefuseTheDateTheFeeHasEnded_whenItsTerminationDateIsReached(String days) {
            endingFee("X733A", "2026-11-05");

            BillingShortcutPg2ViewModel model = service.assemble(bill(calendar(days), "X733A", "1"), user);

            assertThat(model.getCombinedMsgs())
                    .containsOnlyOnce("is not billable")
                    .contains("<font color='red'>Error: service code X733A is not billable on 2026-11-05: its fee's"
                            + " termination date is 2026-11-05. Use Back to Edit to change the date or the code.</font>");
            assertThat(model.getCalculationHtml())
                    .contains("<tr bgcolor='#FFDDDD'><td align='right' width='20%'>X733A</td>"
                            + "<td align='right'>Not billable on 2026-11-05</td></tr>")
                    .contains("Total for 2026-11-04: 8.00", "Total for 2026-11-05: 0.00");
            assertThat(model.isSaveRefused()).isTrue();
        }

        @Test
        void shouldSayTheFeeHasNoTerminationDate_whenNoneIsStored() {
            endingFee("X733A", null);

            BillingShortcutPg2ViewModel model = service.assemble(bill(calendar("2026-11-04"), "X733A", "1"), user);

            assertThat(model.getCombinedMsgs()).contains("Error: service code X733A is not billable on 2026-11-04:"
                    + " its fee has no termination date, which an administrator can set. Use Back to Edit to change"
                    + " the date or the code.");
            assertThat(model.isSaveRefused()).isTrue();
        }

        @ParameterizedTest(name = "ticked in the grid: {0}")
        @ValueSource(booleans = {false, true})
        void shouldWriteNoClaim_whenASaveArrivesForADateTheFeeHasEnded(boolean ticked) throws Exception {
            endingFee("X733A", "2026-11-05");
            MockHttpServletRequest request = ticked
                    ? tick(bill(calendar("2026-11-04 2026-11-06"), "A007A", "1"), "X733A", "1")
                    : bill(calendar("2026-11-04 2026-11-06"), "A007A", "1", "X733A", "1");
            assertThat(service.assemble(request, user).getCombinedMsgs())
                    .contains("service code X733A is not billable on 2026-11-06");
            confirm(request);

            assertRefusedUnpriced(request);
            verifyNoClaimWritten();
        }

        @Test
        void shouldAskWhetherTheCodeIsInForceOnEachDate_whenSeveralDatesAreChosen() {
            service.assemble(bill(calendar("2026-11-02 2026-11-08"), "X729A", "1"), user);

            verify(billingServiceDao).findBillingCodesByCodeAndTerminationDate("X729A",
                    ConversionUtils.fromDateString("2026-11-02"));
            verify(billingServiceDao).findBillingCodesByCodeAndTerminationDate("X729A",
                    ConversionUtils.fromDateString("2026-11-08"));
        }
    }

    @Nested
    @DisplayName("a fee row whose stored amount is not a number")
    class StoredAmounts {

        // The fee form stores what an administrator typed in a code's fee, a blank included; such a
        // row failed the page without naming the code.
        @ParameterizedTest(name = "fee \"{0}\", percentage \"{1}\"")
        @CsvSource(nullValues = "NULL", value = {
                "NULL, NULL",
                "'', ''",
                "'  ', NULL",
                "abc, ''",
        })
        void shouldNameTheCode_whenItsStoredFeeIsNotANumber(String value, String percentage) {
            storedFee("X734A", value, percentage);
            MockHttpServletRequest request = bill(calendar("2026-11-04"), "A007A", "1", "X734A", "1");

            BillingShortcutPg2ViewModel model = service.assemble(request, user);

            assertThat(model.getCombinedMsgs()).contains("<font color='red'>Error: service code X734A has no fee on"
                    + " 2026-11-04: its stored fee is not a number. Use Back to Edit to change the date or the code;"
                    + " an administrator can correct the fee.</font>");
            assertThat(model.getCalculationHtml())
                    .contains("<tr bgcolor='#FFDDDD'><td align='right' width='20%'>X734A</td>"
                            + "<td align='right'>No fee on 2026-11-04</td></tr>")
                    .endsWith("Total: 30.00</td></tr>");
            assertThat(model.isSaveRefused()).isTrue();
            confirm(request);

            assertRefusedUnpriced(request);
            verifyNoClaimWritten();
        }

        @ParameterizedTest(name = "percentage \"{0}\"")
        @ValueSource(strings = {"x", "  "})
        void shouldNameTheCode_whenItsStoredPercentageIsNotANumber(String percentage) {
            storedFee("X734A", ".00", percentage);

            BillingShortcutPg2ViewModel model = service.assemble(
                    bill(calendar("2026-11-04"), "A007A", "1", "X734A", "1"), user);

            assertThat(model.getCombinedMsgs()).contains("Error: service code X734A has no fee on 2026-11-04: its"
                    + " stored percentage is not a number. Use Back to Edit to change the date or the code; an"
                    + " administrator can correct the percentage.");
            assertThat(model.isSaveRefused()).isTrue();
        }

        @ParameterizedTest(name = "fee \"{0}\"")
        @NullSource
        @ValueSource(strings = {"", "abc", "0.00"})
        void shouldBillThePercentage_whenAPercentageCodeHasNoFeeThatIsANumber(String value) {
            storedFee("X734A", value, "0.50");
            MockHttpServletRequest request = bill(calendar("2026-11-04"), "A007A", "1", "X734A", "1");

            BillingShortcutPg2ViewModel model = service.assemble(request, user);

            assertThat(model.getCombinedMsgs()).doesNotContain("Error");
            assertThat(model.getCalculationHtml()).contains("Percentage : 30.00 x 0.50 = 15.00");
            assertThat(model.getTotalAmount()).isEqualTo("45.00");
        }

        @Test
        void shouldBillTheZeroFee_whenNoPercentageIsStored() {
            storedFee("X734A", "0.00", null);
            MockHttpServletRequest request = bill(calendar("2026-11-04"), "A007A", "1", "X734A", "1");
            assertThat(service.assemble(request, user).isSaveRefused()).isFalse();
            confirm(request);

            service.assemble(request, user);

            ArgumentCaptor<List<BillingServiceLine>> lines = linesCaptor();
            verify(submissionService).getHospitalSubmission(any(), eq("2026-11-04"), eq("30.00"), lines.capture());
            assertThat(lines.getValue()).extracting(BillingServiceLine::code, BillingServiceLine::price)
                    .containsExactly(tuple("A007A", "30.00"), tuple("X734A", "0.00"));
        }
    }

    @Nested
    @DisplayName("a code with two fee rows on one effective date")
    class TwoFeeRows {

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', textBlock = """
                older row first       | 5:10.00 9:12.00
                newer row first       | 9:12.00 5:10.00
                unsaved row first     | -:10.00 5:12.00
                unsaved row second    | 5:12.00 -:10.00
                neither row is stored | -:12.00 -:10.00
                """)
        void shouldBillTheCodeOnceAtTheNewestRow_whenTwoRowsShareItsEffectiveDate(String scenario, String rows) {
            List<BillingService> found = Arrays.stream(rows.split(" ")).map(row -> {
                String[] idAndValue = row.split(":");
                BillingService fee = code("X735A", idAndValue[1], "");
                if (!"-".equals(idAndValue[0])) {
                    fee.setBillingserviceNo(Integer.parseInt(idAndValue[0]));
                }
                return fee;
            }).toList();
            when(billingServiceDao.findByServiceCodeAndLatestDate(eq("X735A"), any())).thenReturn(found);
            MockHttpServletRequest request = bill(calendar("2026-11-04"), "X735A", "1");
            confirm(request);

            service.assemble(request, user);

            ArgumentCaptor<List<BillingServiceLine>> lines = linesCaptor();
            verify(submissionService).getHospitalSubmission(any(), eq("2026-11-04"), eq("12.00"), lines.capture());
            assertThat(lines.getValue()).as(scenario).extracting(BillingServiceLine::code, BillingServiceLine::price)
                    .containsExactly(tuple("X735A", "12.00"));
        }
    }

    /**
     * Stubs a fee of 8.00 from 2026-01-01 that ends: the in-force check refuses it from
     * {@code termination} on, as the DAO's {@code terminationDate > day} does, and on every day when
     * no termination date is stored.
     */
    private void endingFee(String serviceCode, String termination) {
        BillingService fee = code(serviceCode, "8.00", "");
        fee.setTerminationDate(termination == null ? null : ConversionUtils.fromDateString(termination));
        // doAnswer, so stubbing does not run setUp's answer for the in-force check with no arguments.
        doAnswer(call -> ConversionUtils.fromDateString("2026-01-01").after(call.getArgument(1)) ? List.of() : List.of(fee))
                .when(billingServiceDao).findByServiceCodeAndLatestDate(eq(serviceCode), any());
        doAnswer(call -> fee.getTerminationDate() != null && fee.getTerminationDate().after(call.getArgument(1))
                ? List.of(serviceCode) : List.of())
                .when(billingServiceDao).findBillingCodesByCodeAndTerminationDate(eq(serviceCode), any());
    }

    /**
     * Ticks {@code serviceCode} in page 1's grid with {@code unit} beside it (none posted when null),
     * and posts page 1's hidden fields for it with a fee that is in force on none of the dates, so a
     * test sees they are not read.
     */
    private static MockHttpServletRequest tick(MockHttpServletRequest request, String serviceCode, String unit) {
        request.setParameter("code_xml_" + serviceCode, "checked");
        if (unit != null) {
            request.setParameter("unit_xml_" + serviceCode, unit);
        }
        request.setParameter("desc_xml_" + serviceCode, "FAKE description page 1 showed");
        request.setParameter("price_xml_" + serviceCode, "99.99");
        request.setParameter("perc_xml_" + serviceCode, "");
        request.setParameter("sli_xml_" + serviceCode, "false");
        return request;
    }

    /**
     * Stubs the dated fee lookup as the DAO answers it.
     *
     * @param firstDayThenValue each fee's first day, ascending, followed by its value
     */
    private void fees(String serviceCode, String... firstDayThenValue) {
        when(billingServiceDao.findByServiceCodeAndLatestDate(eq(serviceCode), any())).thenAnswer(call -> {
            Date day = call.getArgument(1);
            List<BillingService> inForce = List.of();
            for (int i = 0; i < firstDayThenValue.length; i += 2) {
                if (!ConversionUtils.fromDateString(firstDayThenValue[i]).after(day)) {
                    inForce = List.of(code(serviceCode, firstDayThenValue[i + 1], ""));
                }
            }
            return inForce;
        });
    }

    private static BillingService code(String serviceCode, String value, String percentage) {
        BillingService fee = new BillingService();
        fee.setServiceCode(serviceCode);
        fee.setDescription("desc " + serviceCode);
        fee.setValue(value);
        fee.setPercentage(percentage);
        fee.setTerminationDate(ConversionUtils.fromDateString("9999-12-31"));
        return fee;
    }

    /** {@code serviceCode}'s one fee row, in force on every date, stored with this fee and percentage. */
    private void storedFee(String serviceCode, String value, String percentage) {
        when(billingServiceDao.findByServiceCodeAndLatestDate(eq(serviceCode), any()))
                .thenReturn(List.of(code(serviceCode, value, percentage)));
    }

    /** The service dates as page 1's calendar writes them: one per line, in the order chosen. */
    private static String calendar(String spaceSeparatedDays) {
        return String.join("\n", Arrays.asList(spaceSeparatedDays.split(" "))) + "\n";
    }

    /**
     * A hospital bill as page 1's Next posts it.
     *
     * @param billDate the service date list, or null to post none
     * @param codeThenUnit each row's service code followed by its unit count
     */
    private static MockHttpServletRequest bill(String billDate, String... codeThenUnit) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        for (int row = 0; row < codeThenUnit.length / 2; row++) {
            request.setParameter("serviceDate" + row, codeThenUnit[2 * row]);
            request.setParameter("serviceUnit" + row, codeThenUnit[2 * row + 1]);
        }
        if (billDate != null) {
            request.setParameter("billDate", billDate);
        }
        request.setParameter("submit", "Next");
        request.setParameter("xml_billtype", "ODP | Bill OHIP");
        request.setParameter("dxCode", "250");
        return request;
    }

    /** A bill with what the legacy save path also writes: the patient, clinic and visit. */
    private MockHttpServletRequest legacyBill(String billDate, String... codeThenUnit) throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(123);
        patient.setLastName("FAKE-Doe");
        patient.setFirstName("FAKE-Jane");
        DemographicManager patientManager = mock(DemographicManager.class);
        when(patientManager.getDemographic(any(), eq(123))).thenReturn(patient);
        registerMock(DemographicManager.class, patientManager);
        Field id = Billing.class.getDeclaredField("id");
        id.setAccessible(true);
        doAnswer(call -> {
            id.set(call.getArgument(0), 77);
            return null;
        }).when(billingDao).persist(any());
        doAnswer(call -> {
            ((BillingDetail) call.getArgument(0)).setId(1);
            return null;
        }).when(billingDetailDao).persist(any());

        MockHttpServletRequest request = bill(billDate, codeThenUnit);
        request.setParameter("clinic_no", "1");
        request.setParameter("demographic_no", "123");
        request.setParameter("appointment_no", "0");
        request.setParameter("start_time", "09:00");
        request.setParameter("xml_location", "0000|Clinic");
        request.setParameter("xml_visittype", "00| Clinic");
        return request;
    }

    private static void confirm(MockHttpServletRequest request) {
        request.setParameter("addition", "Confirm");
        request.setParameter("button", "Save");
    }

    private void assertRefusedUnpriced(MockHttpServletRequest request) {
        assertThatThrownBy(() -> service.assemble(request, user))
                .isInstanceOfSatisfying(BillingValidationException.class,
                        refused -> assertThat(refused.publicReason()).isEqualTo(PublicReason.HOSPITAL_DATE_NOT_PRICED));
    }

    private void verifyNoClaimWritten() {
        verify(submissionService, never()).getHospitalSubmission(any(), any(), any(), any());
        verify(submissionService, never()).addBillingRecord(any());
        verify(billingDao, never()).persist(any());
        verify(billingDetailDao, never()).persist(any());
    }

    @SuppressWarnings("unchecked")
    private static ArgumentCaptor<List<BillingServiceLine>> linesCaptor() {
        return ArgumentCaptor.forClass(List.class);
    }
}
