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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRefusedException.Reason;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONRepoDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Correction saves that {@link BillingCorrectionService#updateInvoice} refuses or must accept: a
 * line that cannot be priced, a header with legacy {@code NULL} fields, and the billing provider.
 *
 * @since 2026-12-10
 */
@Tag("unit")
@Tag("billing")
class BillingCorrectionServiceRefusalUnitTest extends CarlosUnitTestBase {
    private final BillingONCHeader1Dao headers = mock(BillingONCHeader1Dao.class);
    private final BillingONPaymentDao payments = mock(BillingONPaymentDao.class);
    private final BillingONExtDao extensions = mock(BillingONExtDao.class);
    private final BillingONRepoDao audit = mock(BillingONRepoDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final BillingServiceDao billingServiceDao = mock(BillingServiceDao.class);
    private final LoggedInInfo operator = mock(LoggedInInfo.class);
    private final BillingCorrectionService service = new BillingCorrectionService(payments, headers, extensions,
            mock(BillingPaymentTypeDao.class), audit, providers, billingServiceDao, org.mockito.Mockito.mock(BillingCorrectionAccessService.class));
    private BillingONCHeader1 bill;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        bill = new BillingONCHeader1();
        ReflectionTestUtils.setField(bill, "id", 42);
        bill.setStatus("O");
        bill.setPayProgram("HCP");
        bill.setProviderNo("999998");
        bill.setDemographicNo(100);
        bill.setTotal(new BigDecimal("50.00"));
        bill.setPaid(BigDecimal.ZERO);
        bill.setBillingDate(java.sql.Date.valueOf("2026-03-04"));
        bill.setAdmissionDate(null);
        bill.setRefNum("");
        bill.setVisitType("00");
        bill.setFaciltyNum("0001");
        bill.setManReview("");
        bill.setComment("");
        bill.setLocation("P1");
        bill.setProvince("ON");
        BillingONItem item = new BillingONItem();
        ReflectionTestUtils.setField(item, "id", 7);
        item.setCh1Id(42);
        item.setServiceCode("A007A");
        item.setServiceCount("1");
        item.setFee("50.00");
        item.setDx("250");
        item.setServiceDate(java.sql.Date.valueOf("2026-03-04"));
        item.setStatus("O");
        bill.addBillingItem(item);
        when(headers.findForUpdate(42)).thenReturn(bill);
        when(headers.findWithItems(42)).thenReturn(bill);
        when(operator.getLoggedInProviderNo()).thenReturn("999998");
        when(providers.getProvider("999998")).thenReturn(provider("999998", "123456", "0001"));
        request = new MockHttpServletRequest();
        request.setPreferredLocales(List.of(Locale.CANADA));
        request.setParameter("xml_billing_no", "42");
        request.setParameter("correctionVersion", BillingOnCorrectionVersion.of(bill, null, null, null));
        request.setParameter("status", "O");
        request.setParameter("oldStatus", "O");
        request.setParameter("payProgram", "HCP");
        request.setParameter("xml_appointment_date", "2026-03-04");
        request.setParameter("xml_vdate", "");
        request.setParameter("rdohip", "");
        request.setParameter("visittype", "00");
        request.setParameter("clinic_ref_code", "0001");
        request.setParameter("provider_no", "999998");
        request.setParameter("comment", "");
        request.setParameter("site", "");
        request.setParameter("hc_type", "ON");
        request.setParameter("xml_slicode", "P1");
        request.setParameter("xml_diagnostic_detail", "250");
        // Row 1 as the page renders line 7: its stored values, then the editable fields.
        request.setParameter("xml_service_code1", "A007A");
        request.setParameter("xml_billing_unit1", "1");
        request.setParameter("xml_billing_amount1", "50.00");
        request.setParameter("servicecode0", "A007A");
        request.setParameter("billingunit0", "1");
        request.setParameter("billingamount0", "50.00");
        request.setParameter("submit", "Save");
    }

    @Test
    void shouldRefuseTheCorrection_whenABlankAmountNamesATerminatedCode() {
        BillingService terminated = new BillingService();
        terminated.setServiceCode("A007A");
        terminated.setValue("50.00");
        terminated.setRegion("ON");
        terminated.setBillingserviceDate(java.sql.Date.valueOf("2025-01-01"));
        terminated.setTerminationDate(java.sql.Date.valueOf("2026-01-01"));
        when(billingServiceDao.findByServiceCodes(List.of("A007A"))).thenReturn(List.of(terminated));
        request.setParameter("billingamount0", "");

        assertRefusedNaming("A007A");
    }

    @Test
    void shouldRefuseTheCorrection_whenABlankAmountNamesAnUnknownCode() {
        request.setParameter("servicecode0", "Z999Z");
        request.setParameter("billingamount0", "");

        assertRefusedNaming("Z999Z");
        verify(billingServiceDao).findByServiceCodes(List.of("Z999Z"));
    }

    @Test
    void shouldRefuseTheCorrection_whenAnAmountOfOnlySpacesNamesAnUnknownCode() {
        request.setParameter("servicecode0", "Z999Z");
        request.setParameter("billingamount0", "   ");

        assertRefusedNaming("Z999Z");
    }

    @Test
    void shouldRefuseTheCorrection_whenNoAmountIsPostedForAnUnknownCode() {
        request.setParameter("servicecode0", "Z999Z");
        request.removeParameter("billingamount0");

        assertRefusedNaming("Z999Z");
    }

    @Test
    void shouldRefuseWithoutNamingTheCode_whenThePostedCodeIsNotACode() {
        request.setParameter("servicecode0", "<b>X</b>");
        request.setParameter("billingamount0", "");

        assertRefusedNaming(null);
    }

    @Test
    void shouldRefuseWithoutNamingTheCode_whenThePostedCodeIsTooLong() {
        request.setParameter("servicecode0", "A007A12345X");
        request.setParameter("billingamount0", "");

        assertRefusedNaming(null);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "missing, K005A, 1, 50.00",
            "'', K005A, 1, 50.00",
            "current, K005A, 2, 50.00",
            "current, K005A, 1, 40.00",
            "current, missing, 1, 50.00"
    }, nullValues = "missing")
    void shouldRefuseAnUnverifiedReplacement_whenTheStoredServiceCodeIsBlank(
            String version, String replacement, String originalUnits, String originalAmount) {
        BillingONItem existing = bill.getBillingItems().getFirst();
        existing.setServiceCode(null);
        request.removeParameter("correctionVersion");
        if (version != null) {
            request.setParameter("correctionVersion", "current".equals(version)
                    ? BillingOnCorrectionVersion.of(bill, null, null, null) : version);
        }
        request.setParameter("xml_service_code1", "");
        request.setParameter("xml_billing_unit1", originalUnits);
        request.setParameter("xml_billing_amount1", originalAmount);
        if (replacement == null) {
            request.removeParameter("servicecode0");
        } else {
            request.setParameter("servicecode0", replacement);
        }

        assertThatThrownBy(() -> service.updateInvoice(operator, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class, refusal -> {
                    if (version == null || version.isBlank()) {
                        assertThat(refusal.reason()).isEqualTo(Reason.STALE);
                    } else {
                        assertThat(refusal.reason()).isEqualTo(Reason.INCOMPLETE_ROW);
                        assertThat(refusal.argument()).isEqualTo("1");
                    }
                });
        assertThat(existing.isActive()).isTrue();
        assertThat(existing.getFee()).isEqualTo("50.00");
        verify(headers, never()).merge(any());
        verifyNoInteractions(audit);
    }

    @Test
    void shouldRefuseTheCorrection_whenTheAmountIsNotANumber() {
        request.setParameter("billingamount0", "defunct");

        assertRefusedNaming("A007A");
    }

    @Test
    void shouldPriceTheLineFromTheSchedule_whenABlankAmountNamesACurrentCode() {
        BillingService current = new BillingService();
        current.setServiceCode("A007A");
        current.setValue("33.70");
        current.setPercentage("0");
        current.setRegion("ON");
        current.setBillingserviceDate(java.sql.Date.valueOf("2026-01-01"));
        current.setTerminationDate(java.sql.Date.valueOf("9999-12-31"));
        when(billingServiceDao.findByServiceCodes(List.of("A007A"))).thenReturn(List.of(current));
        request.setParameter("billingunit0", "2");
        request.setParameter("billingamount0", " ");

        assertThat(service.updateInvoice(operator, request)).isEqualTo("submitClose");

        assertThat(bill.getBillingItems()).singleElement().satisfies(item -> {
            assertThat(item.getServiceCount()).isEqualTo("2");
            assertThat(item.getFee()).isEqualTo("67.40");
        });
        assertThat(bill.getTotal()).isEqualByComparingTo("67.40");
    }

    @Test
    void shouldStoreTheTrimmedAmount_whenATypedAmountHasSpaces() {
        request.setParameter("billingamount0", " 45.00 ");

        assertThat(service.updateInvoice(operator, request)).isEqualTo("submitClose");

        assertThat(bill.getBillingItems()).singleElement()
                .satisfies(item -> assertThat(item.getFee()).isEqualTo("45.00"));
        assertThat(bill.getTotal()).isEqualByComparingTo("45.00");
    }

    @Test
    void shouldSaveTheCorrection_whenAnUnchangedHeaderHasNullFields() {
        BillingONCHeader1 legacy = new BillingONCHeader1();
        ReflectionTestUtils.setField(legacy, "id", 42);
        legacy.setStatus("O");
        legacy.setProviderNo("999998");
        legacy.setDemographicNo(100);
        legacy.setTotal(new BigDecimal("50.00"));
        legacy.setPaid(BigDecimal.ZERO);
        legacy.setBillingDate(java.sql.Date.valueOf("2026-03-04"));
        // refNum, comment, location, province, manReview, visitType, faciltyNum, payProgram and
        // clinic are NULL, as legacy rows can hold them.
        for (String field : List.of("refNum", "comment", "location", "province", "manReview", "visitType",
                "faciltyNum", "payProgram", "clinic")) {
            ReflectionTestUtils.setField(legacy, field, null);
        }
        when(headers.findForUpdate(42)).thenReturn(legacy);
        when(headers.findWithItems(42)).thenReturn(legacy);
        for (String parameter : List.of("payProgram", "rdohip", "visittype", "clinic_ref_code", "comment",
                "site", "hc_type", "xml_slicode", "xml_vdate")) {
            request.setParameter(parameter, "");
        }
        // This empty invoice renders no service table; discard the other bill's row fixture.
        for (String parameter : List.of("xml_service_code1", "xml_billing_unit1", "xml_billing_amount1",
                "servicecode0", "billingunit0", "billingamount0")) {
            request.removeParameter(parameter);
        }
        request.removeParameter("oldStatus");
        request.setParameter("correctionVersion", BillingOnCorrectionVersion.of(legacy, null, null, null));

        assertThat(service.updateInvoice(operator, request)).isEqualTo("submitClose");

        verify(audit, never()).createBillingONCHeader1Entry(any(), any());
        verify(headers).merge(legacy);
    }

    @Test
    void shouldSaveTheLine_whenALegacyBillHasNoBillingDate() {
        // An OSCAR 19 row with a NULL billing date: the page posts a blank date and the line
        // unchanged, so the line's stored date is compared with no date.
        ReflectionTestUtils.setField(bill, "billingDate", null);
        request.setParameter("correctionVersion", BillingOnCorrectionVersion.of(bill, null, null, null));
        request.setParameter("xml_appointment_date", "");

        assertThat(service.updateInvoice(operator, request)).isEqualTo("submitClose");

        assertThat(bill.getBillingItems()).singleElement().satisfies(item -> {
            assertThat(item.getFee()).isEqualTo("50.00");
            assertThat(item.getServiceDate()).isNull();
        });
        // The date changed (2026-03-04 to none), so the line's old values are kept for audit.
        verify(audit).createBillingONItemEntry(any(BillingONItem.class), any());
    }

    @Test
    void shouldWriteNoHeaderAuditRow_whenALineIsRefusedWithAHeaderChange() {
        request.setParameter("comment", "corrected");
        request.setParameter("servicecode0", "Z999Z");
        request.setParameter("billingamount0", "");

        assertRefusedNaming("Z999Z");
        verify(audit, never()).createBillingONCHeader1Entry(any(), any());
        assertThat(bill.getComment()).isEmpty();
    }

    @Test
    void shouldRefuseTheCorrection_whenTheServiceDateIsBlankOnABillThatHasOne() {
        request.setParameter("xml_appointment_date", "");
        request.setParameter("comment", "corrected");

        assertThatThrownBy(() -> service.updateInvoice(operator, request))
                .isExactlyInstanceOf(BillingValidationException.class)
                .hasMessage("Bill correction rejected: the service date is blank; enter the service date and save again.");
        verify(headers, never()).merge(any());
        verify(audit, never()).createBillingONCHeader1Entry(any(), any());
        assertThat(bill.getBillingDate()).isEqualTo(java.sql.Date.valueOf("2026-03-04"));
    }

    @Test
    void shouldRefuseTheCorrection_whenABlankAmountHasNoServiceDateToPriceFrom() {
        ReflectionTestUtils.setField(bill, "billingDate", null);
        request.setParameter("correctionVersion", BillingOnCorrectionVersion.of(bill, null, null, null));
        request.setParameter("xml_appointment_date", "");
        request.setParameter("billingamount0", "");

        assertThatThrownBy(() -> service.updateInvoice(operator, request))
                .isExactlyInstanceOf(BillingValidationException.class)
                .hasMessage("Bill correction rejected: service row 1 has no amount and the bill has no service date"
                        + " to price it from; enter the service date or type the amount.");
        verify(billingServiceDao, never()).findByServiceCodes(any());
        verify(headers, never()).merge(any());
    }

    @Test
    void shouldRefuseTheCorrection_whenARowNoLongerMatchesTheBill() {
        request.setParameter("comment", "corrected");
        request.setParameter("xml_billing_amount1", "45.00");

        assertThatThrownBy(() -> service.updateInvoice(operator, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class, refusal -> {
                    assertThat(refusal.reason()).isEqualTo(Reason.INCOMPLETE_ROW);
                    assertThat(refusal.argument()).isEqualTo("1");
                });
        verify(headers, never()).merge(any());
        verify(audit, never()).createBillingONCHeader1Entry(any(), any());
        verify(audit, never()).createBillingONItemEntry(any(), any());
    }

    @Test
    void shouldRefuseAnIncompleteLine_whenALegacyPostHasNoEditedUnit() {
        // A NULL legacy line still needs complete edited values and a current version.
        request.removeParameter("xml_diagnostic_detail");
        request.removeParameter("billingunit0");
        bill.getBillingItems().get(0).setServiceCount(null);
        bill.getBillingItems().get(0).setFee(null);
        request.setParameter("correctionVersion", BillingOnCorrectionVersion.of(bill, null, null, null));
        request.removeParameter("xml_billing_unit1");
        request.removeParameter("xml_billing_amount1");

        assertThatThrownBy(() -> service.updateInvoice(operator, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                        refusal -> assertThat(refusal.reason()).isEqualTo(Reason.INCOMPLETE_ROW));
        verifyNoInteractions(audit);
    }

    @Test
    void shouldUpdateTheHeader_whenOnlyTheStatusChanges() {
        request.setParameter("status", "B");

        assertThat(service.updateInvoice(operator, request)).isEqualTo("submitClose");

        verify(audit).createBillingONCHeader1Entry(eq(bill), any());
        assertThat(bill.getStatus()).isEqualTo("B");
    }

    @Test
    void shouldUpdateTheHeader_whenOnlyTheVisitDateChanges() {
        request.setParameter("xml_vdate", "2026-03-01");

        assertThat(service.updateInvoice(operator, request)).isEqualTo("submitClose");

        verify(audit).createBillingONCHeader1Entry(eq(bill), any());
    }

    @Test
    void shouldTakeTheRmaNumberFromTheNewProvider_whenTheProviderChanges() {
        when(providers.getProvider("999997")).thenReturn(provider("999997", "654321", "0002"));
        request.setParameter("provider_no", "999997");

        assertThat(service.updateInvoice(operator, request)).isEqualTo("submitClose");

        assertThat(bill.getProviderNo()).isEqualTo("999997");
        assertThat(bill.getProviderOhipNo()).isEqualTo("654321");
        assertThat(bill.getProviderRmaNo()).isEqualTo("0002");
    }

    @Test
    void shouldRefuseTheCorrection_whenThePostedProviderIsUnknown() {
        request.setParameter("provider_no", "999990");

        assertThatThrownBy(() -> service.updateInvoice(operator, request))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("provider not found");
        verify(headers, never()).merge(any());
        verify(audit, never()).createBillingONCHeader1Entry(any(), any());
    }

    private void assertRefusedNaming(String code) {
        assertThatThrownBy(() -> service.updateInvoice(operator, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class, refused -> {
                    assertThat(refused.reason()).isEqualTo(Reason.ITEM_FEE_UNAVAILABLE);
                    assertThat(refused.argument()).isEqualTo(code);
                    assertThat(refused.messageKey())
                            .isEqualTo("billing.billingCorrection.refused.itemFeeUnavailable");
                });
        verify(headers, never()).merge(any());
        verify(audit, never()).createBillingONItemEntry(any(), any());
    }

    private static Provider provider(String providerNo, String ohipNo, String rmaNo) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setOhipNo(ohipNo);
        provider.setRmaNo(rmaNo);
        return provider;
    }

    @Test
    void shouldKeepReciprocalProvinceAndLineDiagnoses_whenOnlyFeeChanges() {
        bill.setProvince("NL");
        bill.setPayProgram("RMB");
        request.setParameter("hc_type", "NL");
        request.setParameter("payProgram", "RMB");
        BillingONItem second = new BillingONItem();
        ReflectionTestUtils.setField(second, "id", 8);
        second.setCh1Id(42);
        second.setServiceCode("A001A");
        second.setServiceCount("1");
        second.setFee("25.00");
        second.setDx("4019");
        second.setStatus("O");
        second.setServiceDate(bill.getBillingDate());
        bill.addBillingItem(second);
        request.setParameter("correctionVersion", BillingOnCorrectionVersion.of(bill, null, null, null));
        request.setParameter("xml_service_code2", "A001A");
        request.setParameter("xml_billing_unit2", "1");
        request.setParameter("xml_billing_amount2", "25.00");
        request.setParameter("servicecode1", "A001A");
        request.setParameter("billingunit1", "1");
        request.setParameter("billingamount1", "25.00");
        request.setParameter("xml_diagnostic_detail", "4019");
        request.setParameter("billingamount0", "51.00");

        assertThat(service.updateInvoice(operator, request)).isEqualTo("submitClose");

        assertThat(bill.getProvince()).isEqualTo("NL");
        assertThat(bill.correctionItems()).extracting(BillingONItem::getDx).containsExactly("250", "4019");
        assertThat(bill.correctionItems().getFirst().getFee()).isEqualTo("51.00");
    }

    @Test
    void shouldKeepFourthCharacter_whenDiagnosisIsEdited() {
        request.setParameter("xml_diagnostic_detail", "2501");
        assertThat(service.updateInvoice(operator, request)).isEqualTo("submitClose");
        assertThat(bill.correctionItems().getFirst().getDx()).isEqualTo("2501");
        verify(audit).createBillingONItemEntry(any(), any());
    }

    @Test
    void shouldRejectOversizedDiagnosis_withoutTruncatingOrEditingBill() {
        request.setParameter("xml_diagnostic_detail", "25019");
        assertThatThrownBy(() -> service.updateInvoice(operator, request))
                .isInstanceOf(BillingValidationException.class);
        assertThat(bill.correctionItems().getFirst().getDx()).isEqualTo("250");
        verifyNoInteractions(audit);
        verify(headers, never()).merge(any());
    }
}
