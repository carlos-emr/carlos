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
 * on and offers no Save, and a save that arrives anyway writes no claim (#7300).
 *
 * <p>The fee lookup answers as {@code BillingServiceDao.findByServiceCodeAndLatestDate} does: the
 * fee whose first day is the latest on or before the day asked, and nothing before a code's first
 * fee. The synthetic codes and amounts are the ones #7283 and #7300 report.</p>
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
        return fee;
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
