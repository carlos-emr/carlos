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

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimItemDto;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingServiceLine;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code BillingClaimSubmissionService} claim-save submission rules and legacy compatibility. */
@DisplayName("BillingClaimSubmissionService")
@Tag("unit")
@Tag("billing")
class BillingClaimSubmissionServiceUnitTest extends CarlosUnitTestBase {

    @Mock private BillingOnClaimPersister mockPersister;
    @Mock private BillingOnLookupService mockLookupService;
    @Mock private io.github.carlos_emr.carlos.commn.dao.BillingServiceDao mockBillingServiceDao;
    @Mock private HttpServletRequest mockRequest;

    private AutoCloseable mockitoCloseable;
    private BillingClaimSubmissionService service;
    private io.github.carlos_emr.carlos.commn.model.Demographic patient;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        service = new BillingClaimSubmissionService(mockPersister, mockLookupService, mockBillingServiceDao);
        patient = new io.github.carlos_emr.carlos.commn.model.Demographic();
        patient.setDemographicNo(123); patient.setLastName("Doe"); patient.setFirstName("Jane");
        var patientManager = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        when(patientManager.getDemographic(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(123))).thenReturn(patient);
        registerMock(io.github.carlos_emr.carlos.managers.DemographicManager.class, patientManager);
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() throws Exception {
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldRejectInactivePrivateCode_whenFinalSaveBypassesReview() {
        var submission = privateSubmission("PAT", "2026-02-28");
        when(mockBillingServiceDao.findBillingCodesByCodeAndTerminationDate(
                "_OMA_F10", java.sql.Date.valueOf("2026-02-28"))).thenReturn(List.of());

        assertThatThrownBy(() -> service.addBillingRecord(submission))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("not active on the service date");
        org.mockito.Mockito.verifyNoInteractions(mockPersister);
    }

    @Test
    void shouldSaveActivePrivateCode_whenFinalSaveUsesEffectiveDate() {
        var submission = privateSubmission("PAT", "2026-03-01");
        when(mockBillingServiceDao.findBillingCodesByCodeAndTerminationDate(
                "_OMA_F10", java.sql.Date.valueOf("2026-03-01"))).thenReturn(List.of("_OMA_F10"));
        when(mockPersister.addOneClaimHeaderRecord(submission.header())).thenReturn(1234);

        assertThat(service.addBillingRecord(submission).saved()).isTrue();
        verify(mockPersister).addItemRecord(submission.items(), 1234);
    }

    @Test
    void shouldRejectPrivateCode_whenFinalSaveUsesOhipProgram() {
        assertThatThrownBy(() -> service.addBillingRecord(privateSubmission("HCP", "2026-03-01")))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("private billing program");
        org.mockito.Mockito.verifyNoInteractions(mockPersister, mockBillingServiceDao);
    }

    private static BillingClaimSubmissionService.BillingClaimSubmission unitSubmission(String program, String unit) {
        return new BillingClaimSubmissionService.BillingClaimSubmission(
                new BillingClaimHeaderDto().withPayProgram(program),
                List.of(new BillingClaimItemDto().withServiceCode("A007A").withServiceNumber(unit)));
    }

    @ParameterizedTest
    @CsvSource({"HCP,0", "RMB,100", "WCB,1.5", "HCP,-1", "RMB,00", "WCB,9999"})
    void shouldRejectSave_whenMinistryClaimHasUnitOutsideOneToNinetyNine(String program, String unit) {
        assertThatThrownBy(() -> service.addBillingRecord(unitSubmission(program, unit)))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("whole number from 1 to 99");
        org.mockito.Mockito.verifyNoInteractions(mockPersister);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "01", "99"})
    void shouldSaveMinistryClaim_whenUnitIsBlankOrInRange(String unit) {
        var submission = unitSubmission("HCP", unit);
        when(mockPersister.addOneClaimHeaderRecord(submission.header())).thenReturn(1234);

        assertThat(service.addBillingRecord(submission).saved()).isTrue();
        verify(mockPersister).addItemRecord(submission.items(), 1234);
    }

    @Test
    void shouldSaveMinistryClaim_whenUnitIsNull() {
        var submission = unitSubmission("HCP", null);
        when(mockPersister.addOneClaimHeaderRecord(submission.header())).thenReturn(1234);

        assertThat(service.addBillingRecord(submission).saved()).isTrue();
    }

    @Test
    void shouldSaveFractionalUnit_whenPayProgramIsPrivate() {
        var submission = unitSubmission("PAT", "1.5");
        when(mockPersister.addOneClaimHeaderRecord(submission.header())).thenReturn(1234);

        assertThat(service.addBillingRecord(submission).saved()).isTrue();
        verify(mockPersister).addItemRecord(submission.items(), 1234);
    }

    @Test
    void shouldSettleNetItemAmounts_whenCanonicalActionOverridesEchoedSubmitLabel() {
        MockHttpServletRequest request = settlePrintRequest();
        var submission = service.getSubmission(request);
        assertThat(submission.header().getStatus()).isEqualTo("S");
        assertThat(submission.header().getPaid()).isEqualTo("85.00");
        assertThat(submission.items()).extracting(BillingClaimItemDto::getPaid)
                .containsExactly("50.00", "35.00");
    }

    @Test
    void shouldIgnorePostedPaymentTotals_whenSettlingTheEntireInvoice() {
        MockHttpServletRequest request = settlePrintRequest();
        request.setParameter("total_payment", "9999.00");
        request.setParameter("paid_0", "0.01");
        assertThat(service.getSubmission(request).header().getPaid()).isEqualTo("85.00");
    }

    @Test
    void shouldRejectSettlePrint_whenDiscountExceedsItemFee() {
        MockHttpServletRequest request = settlePrintRequest();
        request.setParameter("discount_0", "60.01");
        assertThatThrownBy(() -> service.getSubmission(request)).isInstanceOf(BillingValidationException.class);
    }

    @Test
    void shouldRejectSettlePrint_whenHeaderAndItemTotalsDiffer() {
        MockHttpServletRequest request = settlePrintRequest();
        request.setParameter("total", "999.00");
        assertThatThrownBy(() -> service.getSubmission(request)).isInstanceOf(BillingValidationException.class);
    }

    @Test
    void shouldPersistDerivedSettlementTotals_inPrivateInvoiceExtensions() {
        MockHttpServletRequest request = settlePrintRequest();
        var envelope = service.getSubmission(request).toLegacyArrayList();
        when(mockPersister.add3rdBillExt(anyMap(), eq(1234), same(envelope))).thenReturn(true);
        assertThat(service.addPrivateBillExtRecord(request, envelope, 1234)).isTrue();
        verify(mockPersister).add3rdBillExt(argThat(values ->
                "85.00".equals(values.get("total_payment"))
                        && "15.00".equals(values.get("total_discount"))), eq(1234), same(envelope));
    }

    @Test
    void shouldRejectMinistrySettlement_whenPrivatePrintActionIsPosted() {
        MockHttpServletRequest request = settlePrintRequest();
        request.setParameter("xml_billtype", "HCP");
        assertThatThrownBy(() -> service.getSubmission(request)).isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("private billing program");
    }

    @Test
    void shouldKeepInvoiceUnpaid_whenSavePrintIsSelected() {
        MockHttpServletRequest request = settlePrintRequest();
        request.setParameter("billingAction", "SAVE_PRINT");
        var submission = service.getSubmission(request);
        assertThat(submission.header().getStatus()).isEqualTo("P");
        assertThat(submission.items()).extracting(BillingClaimItemDto::getPaid).containsExactly("0.00", "0.00");
    }

    @Test
    void shouldLeavePaidBlank_whenNoSaveActionIsPosted() {
        MockHttpServletRequest request = standardBillingRequest("PAT", "Next");
        request.setParameter("total_payment", "25.00");
        request.setParameter("totalItem", "0");

        ArrayList claim = service.getBillingClaimObj(request);

        assertThat(((BillingClaimHeaderDto) claim.get(0)).getPaid()).isEmpty();
    }

    @Test
    void shouldSettleWithZeroPayment_whenFullyDiscounted() {
        MockHttpServletRequest request = settlePrintRequest();
        request.setParameter("discount_0", "60.00");
        request.setParameter("discount_1", "40.00");
        var submission = service.getSubmission(request);
        assertThat(submission.header().getStatus()).isEqualTo("S");
        assertThat(submission.header().getPaid()).isEqualTo("0.00");
    }

    private MockHttpServletRequest settlePrintRequest() {
        MockHttpServletRequest request = standardBillingRequest("PAT", "Suivant");
        request.setParameter("billingAction", "SETTLE_PRINT");
        request.setParameter("totalItem", "2");
        request.setParameter("total", "100.00");
        request.setParameter("gstBilledTotal", "100.00");
        request.setParameter("total_payment", "0.00");
        request.setParameter("total_discount", "0.00");
        request.setParameter("xserviceCode_0", "_OMA_A007");
        request.setParameter("percCodeSubtotal_0", "60.00");
        request.setParameter("xserviceUnit_0", "1");
        request.setParameter("paid_0", "0.00");
        request.setParameter("discount_0", "10.00");
        request.setParameter("xserviceCode_1", "_OMA_A001");
        request.setParameter("percCodeSubtotal_1", "40.00");
        request.setParameter("xserviceUnit_1", "1");
        request.setParameter("paid_1", "0.00");
        request.setParameter("discount_1", "5.00");
        return request;
    }

    private static BillingClaimSubmissionService.BillingClaimSubmission privateSubmission(String program, String serviceDate) {
        return new BillingClaimSubmissionService.BillingClaimSubmission(
                new BillingClaimHeaderDto().withPayProgram(program),
                List.of(new BillingClaimItemDto().withServiceCode("_OMA_F10").withServiceDate(serviceDate)));
    }

    @Test
    void shouldReturnGeneratedBillingId_fromAddABillingRecord() {
        BillingClaimHeaderDto header = new BillingClaimHeaderDto();
        List<BillingClaimItemDto> items = List.of(new BillingClaimItemDto());
        ArrayList<Object> claim = new ArrayList<>();
        claim.add(header);
        claim.add(items);

        when(mockPersister.addOneClaimHeaderRecord(header)).thenReturn(1234);

        BillingClaimSubmissionService.SaveResult result = service.addABillingRecord(claim);

        assertThat(result.saved()).isTrue();
        assertThat(result.billingId()).isEqualTo(1234);
        assertThat((BillingClaimHeaderDto) claim.get(0))
                .extracting(BillingClaimHeaderDto::getId)
                .isEqualTo("1234");
        verify(mockPersister).addItemRecord(items, 1234);
    }

    @Test
    void shouldReturnZeroBillingIdAndSkipItems_whenHeaderPersistFails() {
        BillingClaimHeaderDto header = new BillingClaimHeaderDto();
        List<BillingClaimItemDto> items = List.of(new BillingClaimItemDto());
        ArrayList<Object> claim = new ArrayList<>();
        claim.add(header);
        claim.add(items);

        when(mockPersister.addOneClaimHeaderRecord(header)).thenReturn(0);

        BillingClaimSubmissionService.SaveResult result = service.addABillingRecord(claim);

        assertThat(result.saved()).isFalse();
        assertThat(result.billingId()).isZero();
        verify(mockPersister, never()).addItemRecord(items, 0);
    }

    @Test
    void shouldThrowBillingValidationException_whenItemsEnvelopeMissingAfterHeaderPersist() {
        BillingClaimHeaderDto header = new BillingClaimHeaderDto();
        ArrayList<Object> claim = new ArrayList<>();
        claim.add(header);

        when(mockPersister.addOneClaimHeaderRecord(header)).thenReturn(1234);

        assertThatThrownBy(() -> service.addABillingRecord(claim))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("No billing item")
                .hasMessageContaining("1234");

        verify(mockPersister, never()).addItemRecord(org.mockito.ArgumentMatchers.anyList(), eq(1234));
    }

    @Test
    void shouldPassExplicitBillingId_toPrivateBillExtPersist() {
        ArrayList<Object> claim = new ArrayList<>();
        when(mockRequest.getParameter("submit")).thenReturn("Save");
        when(mockPersister.add3rdBillExt(anyMap(), eq(4321), same(claim))).thenReturn(true);

        boolean saved = service.addPrivateBillExtRecord(mockRequest, claim, 4321);

        assertThat(saved).isTrue();
        verify(mockPersister).add3rdBillExt(anyMap(), eq(4321), same(claim));
    }

    @Test
    void shouldBuildHospitalItemTotals_withoutBinaryFloatingPointRounding() {
        MockHttpServletRequest request = hospitalBillingRequest();

        List<BillingServiceLine> lines = List.of(
                new BillingServiceLine("A001", "Office visit", "1", "1.005"));

        ArrayList claim = service.getBillingClaimHospObj(request, "2026-04-28", "1.01", lines);
        List<BillingClaimItemDto> items = (List<BillingClaimItemDto>) claim.get(1);

        assertThat(items).singleElement()
                .satisfies(item -> assertThat(item.getFee()).isEqualTo("1.01"));
    }

    @Test
    void shouldTreatBlankHospitalFeeAndUnit_asZero() {
        MockHttpServletRequest request = hospitalBillingRequest();

        List<BillingServiceLine> lines = List.of(
                new BillingServiceLine("A001", "Office visit", "", ""));

        ArrayList claim = service.getBillingClaimHospObj(request, "2026-04-28", "0.00", lines);
        List<BillingClaimItemDto> items = (List<BillingClaimItemDto>) claim.get(1);

        assertThat(items).singleElement()
                .satisfies(item -> {
                    assertThat(item.getFee()).isEqualTo("0.00");
                    assertThat(item.serviceNumber()).isEqualTo("1");
                });
    }

    @Test
    void shouldBuildStandardOhipClaimHeaderAndItems_fromRequest() {
        MockHttpServletRequest request = standardBillingRequest("HCP", "Save");
        request.setParameter("totalItem", "2");
        request.setParameter("xserviceCode_0", "A001A");
        request.setParameter("xsliCode_0", "OFF");
        request.setParameter("percCodeSubtotal_0", "33.70");
        request.setParameter("xserviceUnit_0", "");
        request.setParameter("paid_0", "1.00");
        request.setParameter("discount_0", "2.00");
        request.setParameter("xserviceCode_1", "K005A");
        request.setParameter("percCodeSubtotal_1", "62.75");
        request.setParameter("xserviceUnit_1", "3");

        ArrayList claim = service.getBillingClaimObj(request);

        BillingClaimHeaderDto header = (BillingClaimHeaderDto) claim.get(0);
        assertThat(header.getHin()).isEqualTo("1234567890");
        assertThat(header.getVer()).isEqualTo("AB");
        assertThat(header.demographicName()).isEqualTo("Doe, Jane");
        assertThat(header.lastName()).isEqualTo("Doe");
        assertThat(header.firstName()).isEqualTo("Jane");
        assertThat(header.getProviderNo()).isEqualTo("999998");
        assertThat(header.providerOhipNo()).isEqualTo("123456");
        assertThat(header.facilityNumber()).isEqualTo("0000");
        assertThat(header.visitType()).isEqualTo("00");
        assertThat(header.getPaid()).isEqualTo("5.00");
        assertThat(header.getStatus()).isEqualTo("O");
        assertThat(header.getCreator()).isEqualTo("999998");

        List<BillingClaimItemDto> items = (List<BillingClaimItemDto>) claim.get(1);
        assertThat(items).hasSize(2);
        assertThat(items.get(0).serviceCode()).isEqualTo("A001A");
        assertThat(items.get(0).serviceNumber()).isEqualTo("1");
        assertThat(items.get(0).getLocation()).isEqualTo("OFF");
        assertThat(items.get(0).getPaid()).isEqualTo("1.00");
        assertThat(items.get(0).getDiscount()).isEqualTo("2.00");
        assertThat(items.get(0).getStatus()).isEqualTo("O");
        assertThat(items.get(1).serviceNumber()).isEqualTo("3");
        assertThat(items.get(1).getPaid()).isEqualTo("0.00");
        assertThat(items.get(1).getDiscount()).isEqualTo("0.00");
    }

    @Test
    void shouldThrowBillingValidation_whenLocationIsTooShort() {
        MockHttpServletRequest request = standardBillingRequest("HCP", "Save");
        request.setParameter("xml_location", "12");
        request.setParameter("totalItem", "0");

        assertThatThrownBy(() -> service.getBillingClaimObj(request))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("xml_location")
                .hasMessageContaining("malformed");
    }

    @Test
    void shouldThrowBillingValidation_whenProviderIsMissingPipe() {
        MockHttpServletRequest request = standardBillingRequest("HCP", "Save");
        request.setParameter("xml_provider", "999998");
        request.setParameter("totalItem", "0");

        assertThatThrownBy(() -> service.getBillingClaimObj(request))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("xml_provider")
                .hasMessageContaining("malformed");
    }

    @Test
    void shouldThrowBillingValidation_whenVisitTypeIsTooShort() {
        MockHttpServletRequest request = standardBillingRequest("HCP", "Save");
        request.setParameter("xml_visittype", "0");
        request.setParameter("totalItem", "0");

        assertThatThrownBy(() -> service.getBillingClaimObj(request))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("xml_visittype")
                .hasMessageContaining("malformed");
    }

    @Test
    void shouldThrowBillingValidation_whenBillTypeIsMissing() {
        MockHttpServletRequest request = standardBillingRequest("HCP", "Save");
        request.removeParameter("xml_billtype");
        request.setParameter("totalItem", "0");

        assertThatThrownBy(() -> service.getBillingClaimObj(request))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("xml_billtype")
                .hasMessageContaining("missing required field");
    }

    @Test
    void shouldNormalizeAppointmentPreloadedDateAndTime_whenSingleDigitValuesSubmitted() {
        MockHttpServletRequest request = standardBillingRequest("HCP", "Save");
        request.setParameter("service_date", "2026-4-7");
        request.setParameter("xml_vdate", "2026-4-7");
        request.setParameter("start_time", "0:00:00");
        request.setParameter("totalItem", "1");
        request.setParameter("xserviceCode_0", "A001A");
        request.setParameter("percCodeSubtotal_0", "33.70");
        request.setParameter("xserviceUnit_0", "1");

        ArrayList claim = service.getBillingClaimObj(request);

        BillingClaimHeaderDto header = (BillingClaimHeaderDto) claim.get(0);
        List<BillingClaimItemDto> items = (List<BillingClaimItemDto>) claim.get(1);
        assertThat(header.billingDate()).isEqualTo("2026-04-07");
        assertThat(header.admissionDate()).isEqualTo("2026-04-07");
        assertThat(header.billingTime()).isEqualTo("00:00:00");
        assertThat(items).singleElement()
                .satisfies(item -> assertThat(item.serviceDate()).isEqualTo("2026-04-07"));
    }

    @Test
    void shouldDefaultHeaderStatusToOpen_whenSubmitParameterIsMissing() {
        MockHttpServletRequest request = standardBillingRequest("HCP", "Save");
        request.removeParameter("submit");
        request.setParameter("totalItem", "0");

        ArrayList claim = service.getBillingClaimObj(request);

        BillingClaimHeaderDto header = (BillingClaimHeaderDto) claim.get(0);
        assertThat(header.getStatus()).isEqualTo("O");
    }

    @Test
    void shouldSanitizeAuthoritativePatientName_ignoringCallerName() {
        MockHttpServletRequest request = standardBillingRequest("HCP", "Save");
        request.setParameter("demographic_name", "Untrusted, Caller");
        patient.setLastName("O'Neil-Jane"); patient.setFirstName("");
        request.setParameter("totalItem", "0");

        ArrayList claim = service.getBillingClaimObj(request);

        BillingClaimHeaderDto header = (BillingClaimHeaderDto) claim.get(0);
        assertThat(header.lastName()).isEqualTo("ONeilJane");
        assertThat(header.firstName()).isEmpty();
    }

    @Test
    void shouldResolvePatientNameParts_whenCallerNameIsMissing() {
        MockHttpServletRequest request = standardBillingRequest("HCP", "Save");
        request.removeParameter("demographic_name");
        request.setParameter("totalItem", "0");

        ArrayList claim = service.getBillingClaimObj(request);

        BillingClaimHeaderDto header = (BillingClaimHeaderDto) claim.get(0);
        assertThat(header.lastName()).isEqualTo("Doe");
        assertThat(header.firstName()).isEqualTo("Jane");
    }

    @Test
    void shouldBuildPrivateClaimItems_asPaidStatus() {
        MockHttpServletRequest request = standardBillingRequest("PAT", "Settle");
        request.setParameter("totalItem", "1");
        request.setParameter("xserviceCode_0", "P001");
        request.setParameter("percCodeSubtotal_0", "100.00");
        request.setParameter("xserviceUnit_0", "1");

        ArrayList claim = service.getBillingClaimObj(request);

        BillingClaimHeaderDto header = (BillingClaimHeaderDto) claim.get(0);
        List<BillingClaimItemDto> items = (List<BillingClaimItemDto>) claim.get(1);
        assertThat(header.payProgram()).isEqualTo("PAT");
        assertThat(header.getPaid()).isEqualTo("100.00");
        assertThat(header.getStatus()).isEqualTo("S");
        assertThat(items).singleElement()
                .satisfies(item -> assertThat(item.getStatus()).isEqualTo("P"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SAVE", "SAVE_ADD_ANOTHER", "SAVE_PRINT"})
    void shouldRecordTheTypedPaymentOnTheHeader_whenTheReviewPageSavesAPrivateBill(String billingAction) {
        // As the review page posts it: page 1's "Next" button echoed back as submit, the save
        // itself in billingAction, and the payment typed on the review page in total_payment.
        MockHttpServletRequest request = standardBillingRequest("PAT", "Next");
        request.setParameter("billingAction", billingAction);
        request.setParameter("total_payment", "40.00");
        request.setParameter("totalItem", "1");
        request.setParameter("xserviceCode_0", "_OMA_A007");
        request.setParameter("percCodeSubtotal_0", "100.00");
        request.setParameter("xserviceUnit_0", "1");

        BillingClaimHeaderDto header = (BillingClaimHeaderDto) service.getBillingClaimObj(request).get(0);

        assertThat(header.getPaid()).isEqualTo("40.00");
        assertThat(header.getStatus()).isEqualTo("P");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Save & Print Invoice", "Settle & Print Invoice", "Save", "Save & Add Another Bill"})
    void shouldRecordTheTypedPaymentOnTheHeader_whenALegacySaveButtonIsPosted(String submit) {
        // Posts that name the save in "submit" and send no billingAction still count.
        MockHttpServletRequest request = standardBillingRequest("PAT", submit);
        request.setParameter("total_payment", "40.00");
        request.setParameter("totalItem", "1");
        request.setParameter("xserviceCode_0", "_OMA_A007");
        request.setParameter("percCodeSubtotal_0", "100.00");
        request.setParameter("xserviceUnit_0", "1");

        BillingClaimHeaderDto header = (BillingClaimHeaderDto) service.getBillingClaimObj(request).get(0);

        assertThat(header.getPaid()).isEqualTo("40.00");
    }

    @Test
    void shouldLockTheAppointmentThroughTheLookupService_whenAskedToLockIt() {
        service.lockAppointment("77");

        verify(mockLookupService).lockAppointment("77");
    }

    @Test
    void shouldBuildBonClaim_withoutPatientIdentityFields() {
        MockHttpServletRequest request = standardBillingRequest("BON", "Save");
        request.setParameter("totalItem", "1");
        request.setParameter("xserviceCode_0", "B001");
        request.setParameter("percCodeSubtotal_0", "10.00");
        request.setParameter("xserviceUnit_0", "1");

        ArrayList claim = service.getBillingClaimObj(request);

        BillingClaimHeaderDto header = (BillingClaimHeaderDto) claim.get(0);
        assertThat(header.getHin()).isEmpty();
        assertThat(header.getVer()).isEmpty();
        assertThat(header.demographicName()).isEmpty();
        assertThat(header.getProvince()).isEqualTo("ON");
        assertThat(header.getStatus()).isEqualTo("I");
    }

    @Test
    void shouldBuildHospitalClaimHeaderAndItems_fromLines() {
        MockHttpServletRequest request = hospitalBillingRequest();
        List<BillingServiceLine> lines = List.of(
                new BillingServiceLine("A001", "Visit", "2", "10.00"),
                new BillingServiceLine("K005", "Consult", "1", "5.25"));

        ArrayList claim = service.getBillingClaimHospObj(request, "2026-04-28", "25.25", lines);

        BillingClaimHeaderDto header = (BillingClaimHeaderDto) claim.get(0);
        assertThat(header.getHin()).isEqualTo("1234567890");
        assertThat(header.getVer()).isEqualTo("AB");
        assertThat(header.billingDate()).isEqualTo("2026-04-28");
        assertThat(header.getTotal()).isEqualTo("25.25");
        assertThat(header.getProviderNo()).isEqualTo("999998|123456");
        assertThat(header.providerOhipNo()).isEqualTo("123456");
        assertThat(header.getStatus()).isEqualTo("O");

        List<BillingClaimItemDto> items = (List<BillingClaimItemDto>) claim.get(1);
        assertThat(items).hasSize(2);
        assertThat(items.get(0).serviceCode()).isEqualTo("A001");
        assertThat(items.get(0).getFee()).isEqualTo("20.00");
        assertThat(items.get(0).serviceNumber()).isEqualTo("2");
        assertThat(items.get(1).serviceNumber()).isEqualTo("1");
    }

    @Test
    void shouldDelegateAppointmentStatusUpdate_toLookupService() {
        when(mockLookupService.updateApptStatus("456", "B", "999998")).thenReturn(true);

        boolean updated = service.updateApptStatus("456", "B", "999998");

        assertThat(updated).isTrue();
        verify(mockLookupService).updateApptStatus("456", "B", "999998");
    }

    @Test
    void shouldNotExposePublicRawArrayListClaimApis_forSecurityContract() {
        assertThat(BillingClaimSubmissionService.class.getMethods())
                .filteredOn(method -> method.getDeclaringClass().equals(BillingClaimSubmissionService.class))
                .allSatisfy(this::assertDoesNotExposeArrayList);
    }

    private void assertDoesNotExposeArrayList(Method method) {
        assertThat(method.getReturnType())
                .as(method.getName() + " return type")
                .isNotEqualTo(ArrayList.class);
        assertThat(method.getParameterTypes())
                .as(method.getName() + " parameter types")
                .doesNotContain(ArrayList.class);
    }

    private MockHttpServletRequest standardBillingRequest(String billType, String submit) {
        // Keep this fixture close to the legacy form contract: tests mutate a
        // few fields per scenario, but the shared baseline mirrors the request
        // shape the Struts action/service boundary normally receives.
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute("user", "999998");
        request.setParameter("xml_billtype", billType);
        request.setParameter("hin", "1234567890");
        request.setParameter("ver", "AB");
        request.setParameter("demographic_dob", "1980-01-01");
        request.setParameter("appointment_no", "456");
        request.setParameter("demographic_name", "Doe,Jane");
        request.setParameter("sex", "F");
        request.setParameter("hc_type", "ON");
        request.setParameter("referralCode", "REF123");
        request.setParameter("xml_location", "0000 Clinic");
        request.setParameter("xml_vdate", "2026-04-28");
        request.setParameter("xml_slicode", "SLI");
        request.setParameter("demographic_no", "123");
        request.setParameter("xml_provider", "999998|123456");
        request.setParameter("service_date", "2026-04-28");
        request.setParameter("start_time", "09:00");
        request.setParameter("total", "100.00");
        request.setParameter("total_payment", "5.00");
        request.setParameter("submit", submit);
        request.setParameter("comment", "comment");
        request.setParameter("xml_visittype", "00");
        request.setParameter("apptProvider_no", "999998");
        request.setParameter("site", "site");
        request.setParameter("dxCode", "250");
        request.setParameter("dxCode1", "401");
        request.setParameter("dxCode2", "272");
        return request;
    }

    static MockHttpServletRequest hospitalBillingRequest() {
        // Hospital/ODP billing uses a slightly different field mix than the
        // standard office-billing path, so it gets its own baseline fixture.
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute("user", "999998");
        request.setParameter("hin", "1234567890AB");
        request.setParameter("demographic_dob", "1980-01-01");
        request.setParameter("xml_billtype", "ODP");
        request.setParameter("hc_type", "ON");
        request.setParameter("payMethod", "P");
        request.setParameter("referralCode", "");
        request.setParameter("xml_location", "0000 Hospital");
        request.setParameter("xml_vdate", "2026-04-28");
        request.setParameter("xml_slicode", "00");
        request.setParameter("demographic_no", "123");
        request.setParameter("xml_provider", "999998|123456");
        request.setParameter("appointment_no", "456");
        request.setParameter("demographic_name", "Doe,Jane");
        request.setParameter("sex", "F");
        request.setParameter("start_time", "09:00");
        request.setParameter("xml_visittype", "00");
        request.setParameter("proOHIPNO", "123456");
        request.setParameter("apptProvider_no", "999998");
        request.setParameter("site", "site");
        request.setParameter("dxCode", "250");
        request.setParameter("dxCode1", "");
        request.setParameter("dxCode2", "");
        request.setParameter("payment", "");
        request.setParameter("refund", "");
        request.setParameter("discount", "");
        return request;
    }
    @Test
    void shouldKeepClaimPayeeSeparate_fromThirdPartyPaymentMethod() {
        for (String billType : List.of("PAT", "IFH", "CPP", "STD", "OCF", "ODS")) {
            var request = standardBillingRequest(billType, "Save");
            request.setParameter("totalItem", "0");
            request.setParameter("payMethod", "123");
            assertThat(service.getSubmission(request).header().getPayee()).as(billType).isEqualTo("P");
            when(mockPersister.add3rdBillExt(anyMap(), eq(1234))).thenReturn(true);
            assertThat(service.addPrivateBillExtRecord(request, 1234)).isTrue();
        }
        verify(mockPersister, times(6)).add3rdBillExt(
                argThat(values -> "123".equals(values.get("payMethod"))), eq(1234));
        var request = hospitalBillingRequest();
        request.setParameter("totalItem", "0");
        request.setParameter("payMethod", "123");
        assertThat(service.getHospitalSubmission(request, "2026-04-28", "0.00", List.of()).header().getPayee()).isEqualTo("P");
    }

}
