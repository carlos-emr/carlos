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

import java.lang.reflect.Field;
import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingPercLimit;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingServiceLine;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingShortcutPg2ViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A percentage code is priced once: its stored unit is "1" whatever unit count was typed, and
 * the Confirmation page warns when a count was ignored.
 *
 * @since 2026-12-10
 */
@DisplayName("BillingShortcutPg2Service percentage rows")
@Isolated("Temporarily sets isNewONbilling property")
@Tag("unit")
@Tag("billing")
class BillingShortcutPg2ServiceCalculationUnitTest extends CarlosUnitTestBase {

    private BillingDao billingDao;
    private BillingDetailDao billingDetailDao;
    private BillingServiceDao billingServiceDao;
    private BillingPercLimitDao billingPercLimitDao;
    private BillingClaimSubmissionService submissionService;
    private BillingShortcutPg2Service service;
    private String previousNewBilling;

    @BeforeEach
    void setUp() {
        previousNewBilling = CarlosProperties.getInstance().getProperty("isNewONbilling");
        billingDao = mock(BillingDao.class);
        billingDetailDao = mock(BillingDetailDao.class);
        billingServiceDao = mock(BillingServiceDao.class);
        submissionService = mock(BillingClaimSubmissionService.class);
        billingPercLimitDao = mock(BillingPercLimitDao.class);
        service = new BillingShortcutPg2Service(billingDao, billingDetailDao, mock(ProviderDao.class),
                mock(DemographicDao.class), billingServiceDao, billingPercLimitDao,
                submissionService);
        when(submissionService.addBillingRecord(any()))
                .thenReturn(new BillingClaimSubmissionService.SaveResult(true, 1));
        // Every fee these tests price is in force on its date.
        when(billingServiceDao.findBillingCodesByCodeAndTerminationDate(any(), any()))
                .thenAnswer(call -> List.of(call.<String>getArgument(0)));
        when(billingServiceDao.findByServiceCodeAndLatestDate(eq("A007A"), any()))
                .thenReturn(List.of(code("A007A", "30.00", "")));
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

    private static BillingService code(String serviceCode, String value, String percentage) {
        BillingService bs = new BillingService();
        bs.setServiceCode(serviceCode);
        bs.setDescription("desc " + serviceCode);
        bs.setValue(value);
        bs.setPercentage(percentage);
        return bs;
    }

    private void stubFee(String serviceCode, String value, String percentage) {
        when(billingServiceDao.findByServiceCodeAndLatestDate(eq(serviceCode), any()))
                .thenReturn(List.of(code(serviceCode, value, percentage)));
    }

    private static MockHttpServletRequest baseRequest(String percentageUnit) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("serviceDate0", "A007A");
        request.setParameter("serviceUnit0", "1");
        request.setParameter("serviceDate1", "E409A");
        request.setParameter("serviceUnit1", percentageUnit);
        request.setParameter("billDate", "2026-04-02");
        request.setParameter("submit", "Next");
        request.setParameter("xml_billtype", "ODP | Bill OHIP");
        return request;
    }

    private static void confirm(MockHttpServletRequest request) {
        request.setParameter("addition", "Confirm");
        request.setParameter("button", "Save");
    }

    @Test
    void shouldStorePercentageLineOnce_whenPercentageCodeHasUnitCount() {
        CarlosProperties.getInstance().setProperty("isNewONbilling", "true");
        MockHttpServletRequest request = baseRequest("3");
        confirm(request);

        service.assemble(request, mock(LoggedInInfo.class));

        ArgumentCaptor<List<BillingServiceLine>> lines = ArgumentCaptor.forClass(List.class);
        verify(submissionService).getHospitalSubmission(any(), eq("2026-04-02"), eq("45.00"), lines.capture());
        assertThat(lines.getValue()).extracting(BillingServiceLine::code, BillingServiceLine::unit,
                        BillingServiceLine::price)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("A007A", "1", "30.00"),
                        org.assertj.core.groups.Tuple.tuple("E409A", "1", "15.00"));
    }

    @Test
    void shouldPriceEachPremiumAtItsDatedCap_whenConfirmingSeveralServiceDates() {
        CarlosProperties.getInstance().setProperty("isNewONbilling", "true");
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("billDate", "2026-06-15\n2026-07-15");
        confirm(request);

        BillingPercLimit june = new BillingPercLimit();
        june.setMin("0.00");
        june.setMax("20.00");
        BillingPercLimit july = new BillingPercLimit();
        july.setMin("0.00");
        july.setMax("50.00");
        when(billingServiceDao.findByServiceCodeAndLatestDate(eq("A007A"), any()))
                .thenReturn(List.of(code("A007A", "100.00", "")));
        when(billingPercLimitDao.findByServiceCodeAndLatestDate("E409A",
                io.github.carlos_emr.carlos.util.ConversionUtils.fromDateString("2026-06-15")))
                .thenReturn(List.of(june));
        when(billingPercLimitDao.findByServiceCodeAndLatestDate("E409A",
                io.github.carlos_emr.carlos.util.ConversionUtils.fromDateString("2026-07-15")))
                .thenReturn(List.of(july));

        service.assemble(request, mock(LoggedInInfo.class));

        ArgumentCaptor<List<BillingServiceLine>> lines = ArgumentCaptor.forClass(List.class);
        verify(submissionService).getHospitalSubmission(any(), eq("2026-06-15"), eq("120.00"), lines.capture());
        verify(submissionService).getHospitalSubmission(any(), eq("2026-07-15"), eq("150.00"), lines.capture());
        assertThat(lines.getAllValues()).extracting(claim -> claim.getLast().price())
                .containsExactly("20.00", "50.00");
    }

    @Test
    void shouldStorePercentageLineOnce_onLegacyBillingPath() throws Exception {
        CarlosProperties.getInstance().setProperty("isNewONbilling", "false");
        Demographic patient = new Demographic();
        patient.setDemographicNo(123);
        patient.setLastName("Doe");
        patient.setFirstName("Jane");
        DemographicManager patientManager = mock(DemographicManager.class);
        when(patientManager.getDemographic(any(), eq(123))).thenReturn(patient);
        registerMock(DemographicManager.class, patientManager);
        doAnswer(call -> {
            Field id = Billing.class.getDeclaredField("id");
            id.setAccessible(true);
            id.set(call.getArgument(0), 77);
            return null;
        }).when(billingDao).persist(any());
        doAnswer(call -> {
            ((BillingDetail) call.getArgument(0)).setId(1);
            return null;
        }).when(billingDetailDao).persist(any());

        MockHttpServletRequest request = baseRequest("3");
        when(billingServiceDao.findByServiceCodeAndLatestDate(eq("E410A"), any()))
                .thenReturn(List.of(code("E410A", "", "0.1")));
        request.setParameter("serviceDate2", "E410A");
        request.setParameter("serviceUnit2", "1");
        confirm(request);
        request.setParameter("clinic_no", "1");
        request.setParameter("demographic_no", "123");
        request.setParameter("appointment_no", "0");
        request.setParameter("start_time", "09:00");
        request.setParameter("xml_location", "0000|Clinic");
        request.setParameter("xml_visittype", "00| Clinic");
        request.setParameter("dxCode", "401");

        service.assemble(request, mock(LoggedInInfo.class));

        ArgumentCaptor<BillingDetail> details = ArgumentCaptor.forClass(BillingDetail.class);
        verify(billingDetailDao, org.mockito.Mockito.times(3)).persist(details.capture());
        assertThat(details.getAllValues()).extracting(BillingDetail::getServiceCode, BillingDetail::getBillingUnit, BillingDetail::getBillingAmount)
                .contains(org.assertj.core.groups.Tuple.tuple("E410A", "1", "300"));
        BillingDetail percentage = details.getAllValues().stream()
                .filter(d -> "E409A".equals(d.getServiceCode())).findFirst().orElseThrow();
        assertThat(percentage.getBillingUnit()).isEqualTo("1");
        assertThat(percentage.getBillingAmount()).isEqualTo("1500");
    }

    @Test
    void shouldWarnThatUnitWasIgnored_whenPercentageCodeHasUnitCount() {
        BillingShortcutPg2ViewModel model = service.assemble(baseRequest("3"), mock(LoggedInInfo.class));

        assertThat(model.getCombinedMsgs()).contains(
                "Warning: percentage code E409A is billed once; its unit count was ignored.");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPriceThePercentageOnceWithoutWarning_whenItsUnitIsOmitted(boolean useServiceGrid) {
        MockHttpServletRequest request = baseRequest("1");
        request.removeParameter("serviceUnit1");
        if (useServiceGrid) {
            request.removeParameter("serviceDate1");
            request.setParameter("code_xml_E409A", "E409A");
            request.setParameter("desc_xml_E409A", "Percentage premium");
            request.setParameter("perc_xml_E409A", "0.5");
        }

        var model = service.assemble(request, mock(LoggedInInfo.class));

        assertThat(model.getTotalAmount()).isEqualTo("45.00");
        assertThat(model.getCalculationHtml()).contains("E409A (1)", "15.00");
        assertThat(model.getCombinedMsgs()).doesNotContain("unit count was ignored");
    }

    @Test
    void shouldNotWarn_whenPercentageUnitIsOne() {
        BillingShortcutPg2ViewModel model = service.assemble(baseRequest("01"), mock(LoggedInInfo.class));

        assertThat(model.getCombinedMsgs()).doesNotContain("billed once");
    }

    @Test
    void shouldRefuseTheSave_whenNoServiceDateCanBeBilled() {
        // Once skipped, which saved no claim yet reported "Billing records were added" (#7300).
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("billDate", "unused");
        confirm(request);

        assertThatThrownBy(() -> service.assemble(request, mock(LoggedInInfo.class)))
                .isInstanceOf(BillingValidationException.class)
                .extracting(refused -> ((BillingValidationException) refused).publicReason())
                .isEqualTo(BillingValidationException.PublicReason.HOSPITAL_DATE_NOT_PRICED);
        verify(submissionService, never()).getHospitalSubmission(any(), any(), any(), any());
        verify(submissionService, never()).addBillingRecord(any());
        verify(billingDao, never()).persist(any());
    }

    @Test
    void shouldRefuseTheBatch_whenAnInvalidMinistryLineIsOnlyAvailableOnTheLaterDate() {
        CarlosProperties.getInstance().setProperty("isNewONbilling", "true");
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("billDate", "2026-06-15\n2026-07-15");
        request.setParameter("serviceUnit0", "100");
        confirm(request);
        when(billingServiceDao.findByServiceCodeAndLatestDate("A007A",
                io.github.carlos_emr.carlos.util.ConversionUtils.fromDateString("2026-06-15")))
                .thenReturn(List.of());

        assertThatThrownBy(() -> service.assemble(request, mock(LoggedInInfo.class)))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("whole number from 1 to 99");
        verify(submissionService, never()).getHospitalSubmission(any(), eq("2026-07-15"), any(), any());
    }

    private static final String UNIT_ERROR =
            "Error: service units for OHIP, WCB and bonus claims must be a whole number from 1 to 99.";

    @ParameterizedTest
    @ValueSource(strings = {"0", "100", "-1", "1.5", "x"})
    void shouldShowUnitError_whenShortcutUnitIsOutOfRange(String unit) {
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("serviceUnit0", unit);

        BillingShortcutPg2ViewModel model = service.assemble(request, mock(LoggedInInfo.class));

        assertThat(model.getCombinedMsgs()).contains(UNIT_ERROR);
    }

    @Test
    void shouldShowUnitError_whenShortcutUnitIsZero() {
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("serviceUnit0", "0");

        assertThat(service.assemble(request, mock(LoggedInInfo.class)).getCombinedMsgs()).contains(UNIT_ERROR);
    }

    @Test
    void shouldRefuseSave_whenShortcutUnitIsOutOfRangeOnConfirm() {
        CarlosProperties.getInstance().setProperty("isNewONbilling", "true");
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("serviceUnit0", "100");
        confirm(request);

        assertThatThrownBy(() -> service.assemble(request, mock(LoggedInInfo.class)))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("whole number from 1 to 99");
        verify(submissionService, never()).getHospitalSubmission(any(), any(), any(), any());
        verify(submissionService, never()).addBillingRecord(any());
    }

    @Test
    void shouldRefuseSave_whenShortcutUnitIsOutOfRangeOnLegacyPath() {
        CarlosProperties.getInstance().setProperty("isNewONbilling", "false");
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("serviceUnit0", "0");
        confirm(request);

        assertThatThrownBy(() -> service.assemble(request, mock(LoggedInInfo.class)))
                .isInstanceOf(BillingValidationException.class);
        verify(billingDao, never()).persist(any());
    }

    @Test
    void shouldAcceptBlankShortcutUnit_whenBillTypeIsMinistry() {
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("serviceUnit0", "");

        assertThat(service.assemble(request, mock(LoggedInInfo.class)).getCombinedMsgs())
                .doesNotContain("whole number");
    }

    // Page 1's Cal.% mode "Only Above" takes a percentage code's percentage of the fee codes typed
    // above it, "All" of every fee code on the bill.
    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "onlyAboveCode, 30.00 x 0.50 = 15.00, 55.00",
            "allAboveCode,  40.00 x 0.50 = 20.00, 60.00",
    })
    void shouldTakeThePercentageOfTheCodesItsRuleCovers_whenAFeeCodeIsTypedBelowIt(String rule, String percentage,
                                                                                 String total) {
        stubFee("X741A", "10.00", "");
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("serviceDate2", "X741A");
        request.setParameter("serviceUnit2", "1");
        request.setParameter("rulePerc", rule);

        BillingShortcutPg2ViewModel model = service.assemble(request, mock(LoggedInInfo.class));

        assertThat(model.getCalculationHtml()).contains("Percentage : " + percentage);
        assertThat(model.getTotalAmount()).isEqualTo(total);
    }

    @Test
    void shouldTakeThePercentageOfTheFirstFeeCode_whenThePercentageCodeIsTypedFirstInAboveOnlyMode() {
        // With nothing typed above it, OSCAR 19 took the percentage of the first fee code's line.
        stubFee("X741A", "10.00", "");
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("serviceDate0", "E409A");
        request.setParameter("serviceDate1", "A007A");
        request.setParameter("serviceDate2", "X741A");
        request.setParameter("serviceUnit2", "1");
        request.setParameter("rulePerc", "onlyAboveCode");

        BillingShortcutPg2ViewModel model = service.assemble(request, mock(LoggedInInfo.class));

        assertThat(model.getCalculationHtml()).contains("Percentage : 30.00 x 0.50 = 15.00");
        assertThat(model.getTotalAmount()).isEqualTo("55.00");
    }

    @Test
    void shouldTakeEveryPercentageOfTheFirstOnesBase_whenTwoAreTypedInAboveOnlyMode() {
        stubFee("X741A", "10.00", "");
        stubFee("E410A", "", "0.75");
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("serviceDate2", "X741A");
        request.setParameter("serviceUnit2", "1");
        request.setParameter("serviceDate3", "E410A");
        request.setParameter("serviceUnit3", "1");
        request.setParameter("rulePerc", "onlyAboveCode");

        BillingShortcutPg2ViewModel model = service.assemble(request, mock(LoggedInInfo.class));

        assertThat(model.getCalculationHtml())
                .contains("Percentage : 30.00 x 0.50 = 15.00", "Percentage : 30.00 x 0.75 = 22.50");
        assertThat(model.getTotalAmount()).isEqualTo("77.50");
    }

    private static final String TICKED_PERCENTAGE_ERROR = "Error: percentage code E409A is ticked in the code list,"
            + " so Cal.% mode Only Above, which takes a percentage of the codes typed above a percentage code, has"
            + " nothing to take it of. Use Back to Edit and choose Cal.% mode All, or untick E409A and type it below"
            + " the codes it applies to.";

    /** {@code request} with E409A ticked in page 1's list, {@code unit} beside it, in place of typed row 1. */
    private static MockHttpServletRequest tickE409A(MockHttpServletRequest request, String unit) {
        request.removeParameter("serviceDate1");
        request.removeParameter("serviceUnit1");
        request.setParameter("code_xml_E409A", "checked");
        request.setParameter("unit_xml_E409A", unit);
        return request;
    }

    // A code ticked in the list has no row among the typed codes, so "Only Above" has no base for it
    // when no percentage code is typed.
    @Test
    void shouldRefuseATickedPercentageCode_whenAboveOnlyModeHasNoTypedOne() {
        MockHttpServletRequest request = tickE409A(baseRequest("1"), "3");
        request.setParameter("rulePerc", "onlyAboveCode");
        request.setParameter("billDate", "2026-04-02\n2026-04-03\n");

        BillingShortcutPg2ViewModel model = service.assemble(request, mock(LoggedInInfo.class));

        assertThat(model.getCombinedMsgs())
                .containsOnlyOnce(TICKED_PERCENTAGE_ERROR)
                .doesNotContain("unit count was ignored");
        assertThat(model.getCalculationHtml())
                .contains("<tr bgcolor='#FFDDDD'><td align='right' width='20%'>E409A</td>"
                        + "<td align='right'>Not priced in Cal.% mode Only Above</td></tr>")
                .doesNotContain("Percentage :");
        assertThat(model.getTotalAmount()).isEqualTo("60.00");
        assertThat(model.isSaveRefused()).isTrue();
    }

    @Test
    void shouldPriceTheBillAsBefore_whenAboveOnlyModeHasNoPercentageCode() {
        // The mode page 1 opens in: an ordinary bill, with no percentage code, is not refused.
        stubFee("X741A", "10.00", "");
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("serviceDate1", "X741A");
        request.setParameter("code_xml_A007A", "checked");
        request.setParameter("rulePerc", "onlyAboveCode");

        BillingShortcutPg2ViewModel model = service.assemble(request, mock(LoggedInInfo.class));

        assertThat(model.getCombinedMsgs()).doesNotContain("Error");
        assertThat(model.getCalculationHtml()).doesNotContain("Percentage :", "Not priced");
        assertThat(model.getTotalAmount()).isEqualTo("70.00");
        assertThat(model.isSaveRefused()).isFalse();
    }

    @Test
    void shouldRefuseTheSave_whenATickedPercentageCodeHasNoBaseInAboveOnlyMode() {
        CarlosProperties.getInstance().setProperty("isNewONbilling", "true");
        MockHttpServletRequest request = tickE409A(baseRequest("1"), "1");
        request.setParameter("rulePerc", "onlyAboveCode");
        confirm(request);

        assertThatThrownBy(() -> service.assemble(request, mock(LoggedInInfo.class)))
                .isInstanceOfSatisfying(BillingValidationException.class, refused -> assertThat(refused.publicReason())
                        .isEqualTo(BillingValidationException.PublicReason.HOSPITAL_DATE_NOT_PRICED));
        verify(submissionService, never()).getHospitalSubmission(any(), any(), any(), any());
        verify(submissionService, never()).addBillingRecord(any());
        verify(billingDao, never()).persist(any());
    }

    @Test
    void shouldTakeATickedPercentageCodesPercentageOfEveryFeeCode_whenTheModeIsAll() {
        stubFee("X741A", "10.00", "");
        MockHttpServletRequest request = tickE409A(baseRequest("1"), "1");
        request.setParameter("serviceDate2", "X741A");
        request.setParameter("serviceUnit2", "1");
        request.setParameter("rulePerc", "allAboveCode");

        BillingShortcutPg2ViewModel model = service.assemble(request, mock(LoggedInInfo.class));

        assertThat(model.getCalculationHtml()).contains("Percentage : 40.00 x 0.50 = 20.00");
        assertThat(model.getTotalAmount()).isEqualTo("60.00");
        assertThat(model.isSaveRefused()).isFalse();
    }

    @Test
    void shouldTakeATickedPercentageCodesPercentageOfTheTypedOnesBase_whenOneIsTypedInAboveOnlyMode() {
        stubFee("X741A", "10.00", "");
        stubFee("E410A", "", "0.75");
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("serviceDate2", "X741A");
        request.setParameter("serviceUnit2", "1");
        request.setParameter("code_xml_E410A", "checked");
        request.setParameter("rulePerc", "onlyAboveCode");

        BillingShortcutPg2ViewModel model = service.assemble(request, mock(LoggedInInfo.class));

        assertThat(model.getCalculationHtml())
                .contains("Percentage : 30.00 x 0.50 = 15.00", "Percentage : 30.00 x 0.75 = 22.50");
        assertThat(model.getTotalAmount()).isEqualTo("77.50");
        assertThat(model.isSaveRefused()).isFalse();
    }

    private static final String UNIT_NUMBER_ERROR =
            "Error: service units must be decimal numbers of at most four characters, such as 1 or 0.5.";

    // A count that is not a number failed the page on any bill but a Ministry claim; the main
    // billing review refuses it.
    @ParameterizedTest(name = "unit \"{0}\", ticked in the grid: {1}")
    @CsvSource({"x, false", ".5, false", "1., false", "x, true"})
    void shouldRefuseAUnitThatIsNotANumber_whenTheBillIsNotAMinistryClaim(String unit, boolean ticked) {
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("xml_billtype", "PAT | Bill Patient");
        if (ticked) {
            request.removeParameter("serviceDate0");
            request.removeParameter("serviceUnit0");
            request.setParameter("code_xml_A007A", "checked");
            request.setParameter("unit_xml_A007A", unit);
        } else {
            request.setParameter("serviceUnit0", unit);
        }

        BillingShortcutPg2ViewModel model = service.assemble(request, mock(LoggedInInfo.class));

        assertThat(model.getCombinedMsgs()).contains(UNIT_NUMBER_ERROR).doesNotContain("whole number");
        assertThat(model.getCalculationHtml()).isEmpty();
        assertThat(model.isSaveRefused()).isTrue();
    }

    @Test
    void shouldRefuseTheSave_whenAUnitIsNotANumberOnABillThatIsNotAMinistryClaim() {
        CarlosProperties.getInstance().setProperty("isNewONbilling", "true");
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("xml_billtype", "PAT | Bill Patient");
        request.setParameter("serviceUnit0", "x");
        confirm(request);

        assertThatThrownBy(() -> service.assemble(request, mock(LoggedInInfo.class)))
                .isInstanceOf(BillingValidationException.class)
                .hasMessage(BillingShortcutPg2Service.UNIT_NUMBER_SAVE_REJECTED);
        verify(submissionService, never()).getHospitalSubmission(any(), any(), any(), any());
        verify(submissionService, never()).addBillingRecord(any());
        verify(billingDao, never()).persist(any());
    }

    @Test
    void shouldAcceptFractionalShortcutUnit_whenBillTypeIsThirdParty() {
        MockHttpServletRequest request = baseRequest("1");
        request.setParameter("xml_billtype", "PAT | Bill Patient");
        request.setParameter("serviceUnit0", "1.5");

        assertThat(service.assemble(request, mock(LoggedInInfo.class)).getCombinedMsgs())
                .doesNotContain("whole number");
    }
}
