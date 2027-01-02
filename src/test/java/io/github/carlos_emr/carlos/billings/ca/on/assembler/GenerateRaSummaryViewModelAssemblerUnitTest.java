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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.GenerateRaSummaryViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.RaDetailDao;
import io.github.carlos_emr.carlos.commn.dao.RaHeaderDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.RaDetail;
import io.github.carlos_emr.carlos.commn.model.RaHeader;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Unit coverage for RA summary totals, local clinic classification, and strict amount parsing. */
@DisplayName("GenerateRaSummaryViewModelAssembler")
@Tag("unit")
@Tag("billing")
class GenerateRaSummaryViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    @ParameterizedTest
    @CsvSource({
            "'1234567890',1234567890",
            "'1234567890  ',1234567890",
            "'1234567890  ZZ',1234567890",
            "'123456789012ZZ',123456789012"
    })
    void shouldMatchThePatientNumber_withoutIncludingTheStoredVersion(String storedHin, String patientHin) {
        RaHeaderDao raHeaderDao = mock(RaHeaderDao.class);
        RaDetailDao raDetailDao = mock(RaDetailDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        BillingONCHeader1Dao claimDao = mock(BillingONCHeader1Dao.class);
        RaHeader header = new RaHeader();
        header.setStatus("A");
        when(raHeaderDao.find((Object) 7)).thenReturn(header);
        RaDetail detail = new RaDetail();
        detail.setBillingNo(100);
        detail.setHin(storedHin);
        detail.setAmountClaim("12.34");
        detail.setAmountPay("12.34");
        detail.setServiceDate("20260428");
        detail.setServiceCode("A001");
        when(raDetailDao.search_rasummary_dt(7, "%")).thenReturn(List.of(detail));
        BillingONCHeader1 claim = new BillingONCHeader1();
        claim.setHin(patientHin);
        claim.setDemographicName("FAKE remittance patient");
        claim.setBillingDate(java.sql.Date.valueOf("2026-04-28"));
        when(claimDao.findWithItems(100)).thenReturn(claim);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("rano", "7");
        GenerateRaSummaryViewModelAssembler assembler =
                new GenerateRaSummaryViewModelAssembler(raHeaderDao, raDetailDao, providerDao, claimDao);
        assertThat(assembler.assemble(request, null).getRows()).singleElement().satisfies(row -> {
            assertThat(row.demoHin()).isEqualTo(patientHin);
            assertThat(row.demoName()).isEqualTo("FAKE remittance patient");
        });
    }

    @Test
    void shouldRejectMalformedInvoicedAmount_insteadOfSilentlyZeroingTotal() {
        RaHeaderDao raHeaderDao = mock(RaHeaderDao.class);
        RaDetailDao raDetailDao = mock(RaDetailDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        BillingONCHeader1Dao claimDao = mock(BillingONCHeader1Dao.class);

        RaHeader header = new RaHeader();
        header.setStatus("A");
        when(raHeaderDao.find((Object) 7)).thenReturn(header);
        when(raDetailDao.search_raprovider(7)).thenReturn(Collections.emptyList());
        when(providerDao.getActiveProviders()).thenReturn(Collections.emptyList());

        RaDetail detail = new RaDetail();
        detail.setBillingNo(100);
        detail.setAmountClaim("not-money");
        detail.setAmountPay("12.34");
        detail.setServiceDate("20260428");
        detail.setServiceCode("A001");
        when(raDetailDao.search_rasummary_dt(7, "%")).thenReturn(List.of(detail));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("rano", "7");

        GenerateRaSummaryViewModelAssembler assembler =
                new GenerateRaSummaryViewModelAssembler(raHeaderDao, raDetailDao, providerDao, claimDao);

        assertThatThrownBy(() -> assembler.assemble(request, null))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("invoicedAmount")
                .hasMessageContaining("malformed");
    }

    @Test
    void shouldExposeWarning_whenRaNumberIsMalformed() {
        RaHeaderDao raHeaderDao = mock(RaHeaderDao.class);
        RaDetailDao raDetailDao = mock(RaDetailDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        BillingONCHeader1Dao claimDao = mock(BillingONCHeader1Dao.class);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("rano", "bad-ra");

        GenerateRaSummaryViewModelAssembler assembler =
                new GenerateRaSummaryViewModelAssembler(raHeaderDao, raDetailDao, providerDao, claimDao);

        GenerateRaSummaryViewModel model = assembler.assemble(request, null);

        assertThat(model.isRaFileIncomplete()).isTrue();
        assertThat(model.getRaFileWarning()).contains("Invalid RA number");
    }

    @Test
    void shouldKeepPatientIdentification_whenStoredRaHinIsSpacePadded() {
        // radetail.hin holds the 12-wide H5 field ("1234567890  "); the claim's HIN is
        // the bare 10 digits. OSCAR 19 trimmed before comparing; so must the summary.
        RaHeaderDao raHeaderDao = mock(RaHeaderDao.class);
        RaDetailDao raDetailDao = mock(RaDetailDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        BillingONCHeader1Dao claimDao = mock(BillingONCHeader1Dao.class);

        RaHeader header = new RaHeader();
        header.setStatus("A");
        when(raHeaderDao.find((Object) 7)).thenReturn(header);
        when(raDetailDao.search_raprovider(7)).thenReturn(Collections.emptyList());
        when(providerDao.getActiveProviders()).thenReturn(Collections.emptyList());

        RaDetail detail = new RaDetail();
        detail.setBillingNo(100);
        detail.setHin("1234567890  ");
        detail.setAmountClaim("12.34");
        detail.setAmountPay("12.34");
        detail.setServiceDate("20260428");
        detail.setServiceCode("A001");
        when(raDetailDao.search_rasummary_dt(7, "%")).thenReturn(List.of(detail));

        BillingONCHeader1 claim = new BillingONCHeader1();
        claim.setHin("1234567890");
        claim.setDemographicName("FAKE-PATIENT, TEST");
        when(claimDao.findWithItems(100)).thenReturn(claim);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("rano", "7");

        GenerateRaSummaryViewModel model =
                new GenerateRaSummaryViewModelAssembler(raHeaderDao, raDetailDao, providerDao, claimDao)
                        .assemble(request, null);

        assertThat(model.getRows()).hasSize(1);
        assertThat(model.getRows().get(0).demoHin()).isEqualTo("1234567890");
        assertThat(model.getRows().get(0).demoName()).isEqualTo("FAKE-PATIENT, TEST");
    }

    @Test
    void shouldSumRecoveries_whenPaidAmountIsNegative() {
        // An HR5 recovery carries a negative paid amount (Amount Paid Sign); the page
        // used to throw and skip persisting the totals.
        RaHeaderDao raHeaderDao = mock(RaHeaderDao.class);
        RaDetailDao raDetailDao = mock(RaDetailDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        BillingONCHeader1Dao claimDao = mock(BillingONCHeader1Dao.class);
        RaHeader header = new RaHeader();
        header.setStatus("A");
        when(raHeaderDao.find((Object) 7)).thenReturn(header);
        when(raDetailDao.search_raprovider(7)).thenReturn(Collections.emptyList());
        when(providerDao.getActiveProviders()).thenReturn(Collections.emptyList());
        RaDetail recovery = new RaDetail();
        recovery.setBillingNo(100);
        recovery.setAmountClaim("12.34");
        recovery.setAmountPay("-0.50");
        recovery.setServiceDate("20260428");
        recovery.setServiceCode("A001");
        when(raDetailDao.search_rasummary_dt(7, "%")).thenReturn(List.of(recovery));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("rano", "7");

        GenerateRaSummaryViewModel model =
                new GenerateRaSummaryViewModelAssembler(raHeaderDao, raDetailDao, providerDao, claimDao)
                        .assemble(request, null);

        assertThat(new java.math.BigDecimal(model.getPaidTotal())).isEqualByComparingTo("-0.50");
    }

    @Test
    void shouldTotalEachSpecialtyByServiceCode_whenOneClaimHasSeveralServices() {
        RaHeaderDao raHeaderDao = mock(RaHeaderDao.class);
        RaDetailDao raDetailDao = mock(RaDetailDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        BillingONCHeader1Dao claimDao = mock(BillingONCHeader1Dao.class);
        RaHeader header = new RaHeader();
        header.setStatus("N");
        when(raHeaderDao.find((Object) 7)).thenReturn(header);
        when(raDetailDao.search_rasummary_dt(7, "%")).thenReturn(List.of(
                paidService(100, "P006A", "30.00"), paidService(100, "A004A", "12.00"),
                paidService(100, "A001A", "5.00"), paidService(-1, "P006A", "7.00")));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("rano", "7");

        var model = new GenerateRaSummaryViewModelAssembler(raHeaderDao, raDetailDao, providerDao, claimDao)
                .assemble(request, null);

        assertThat(model.getPaidTotal()).isEqualTo("54.00");
        assertThat(model.getObTotal()).isEqualTo("30.00");
        assertThat(model.getCoTotal()).isEqualTo("12.00");
    }

    @Test
    void shouldClassifyAsLocalClinic_whenClaimMatchesDateProviderAndActiveServiceItem() {
        BillingONCHeader1 claim = localClinicClaim("123456", "2026-04-28",
                billingItem("A001A", BillingONItem.OPEN));
        RaDetail detail = localClinicDetail("123456", "20260428", "A001A", "25.00");

        GenerateRaSummaryViewModel model = assembleSingle(claim, detail);

        assertThat(model.getRows()).singleElement().satisfies(row ->
                assertThat(row.category()).isEqualTo(GenerateRaSummaryViewModel.Category.LOCAL_CLINIC));
        assertThat(model.getClinicPayTotal()).isEqualTo("25.00");
        assertThat(model.getOtherPayTotal()).isEqualTo("0.00");
    }

    @ParameterizedTest(name = "provider={0}, date={1}, code={2}")
    @CsvSource({
            "654321, 20260428, A001A",
            "123456, 20260429, A001A",
            "123456, 20260428, B999B"
    })
    void shouldClassifyAsOther_whenLocalClinicClaimDoesNotMatchRaDetail(String providerOhip,
                                                                      String serviceDate,
                                                                      String serviceCode) {
        BillingONCHeader1 claim = localClinicClaim("123456", "2026-04-28",
                billingItem("A001A", BillingONItem.OPEN));
        RaDetail detail = localClinicDetail(providerOhip, serviceDate, serviceCode, "25.00");

        GenerateRaSummaryViewModel model = assembleSingle(claim, detail);

        assertThat(model.getRows()).singleElement().satisfies(row ->
                assertThat(row.category()).isEqualTo(GenerateRaSummaryViewModel.Category.OTHER));
        assertThat(model.getClinicPayTotal()).isEqualTo("0.00");
        assertThat(model.getOtherPayTotal()).isEqualTo("25.00");
    }

    @Test
    void shouldClassifyAsOther_whenMatchingServiceItemIsDeleted() {
        BillingONCHeader1 claim = localClinicClaim("123456", "2026-04-28",
                billingItem("A001A", BillingONItem.DELETED));
        RaDetail detail = localClinicDetail("123456", "20260428", "A001A", "25.00");

        GenerateRaSummaryViewModel model = assembleSingle(claim, detail);

        assertThat(model.getRows()).singleElement().satisfies(row ->
                assertThat(row.category()).isEqualTo(GenerateRaSummaryViewModel.Category.OTHER));
        assertThat(model.getClinicPayTotal()).isEqualTo("0.00");
        assertThat(model.getOtherPayTotal()).isEqualTo("25.00");
    }

    private static GenerateRaSummaryViewModel assembleSingle(BillingONCHeader1 claim, RaDetail detail) {
        RaHeaderDao raHeaderDao = mock(RaHeaderDao.class);
        RaDetailDao raDetailDao = mock(RaDetailDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        BillingONCHeader1Dao claimDao = mock(BillingONCHeader1Dao.class);
        RaHeader header = new RaHeader();
        header.setStatus("A");
        when(raHeaderDao.find((Object) 7)).thenReturn(header);
        when(raDetailDao.search_raprovider(7)).thenReturn(Collections.emptyList());
        when(providerDao.getActiveProviders()).thenReturn(Collections.emptyList());
        when(raDetailDao.search_rasummary_dt(7, "%")).thenReturn(List.of(detail));
        when(claimDao.findWithItems(100)).thenReturn(claim);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("rano", "7");
        return new GenerateRaSummaryViewModelAssembler(raHeaderDao, raDetailDao, providerDao, claimDao)
                .assemble(request, null);
    }

    private static BillingONCHeader1 localClinicClaim(String providerOhip, String billingDate, BillingONItem item) {
        BillingONCHeader1 claim = new BillingONCHeader1();
        claim.setHin("1234567890");
        claim.setDemographicName("FAKE-PATIENT, LOCAL");
        claim.setVisitType("00");
        claim.setProviderOhipNo(providerOhip);
        claim.setBillingDate(java.sql.Date.valueOf(billingDate));
        claim.addBillingItem(item);
        return claim;
    }

    private static BillingONItem billingItem(String serviceCode, String status) {
        BillingONItem item = new BillingONItem();
        item.setServiceCode(serviceCode);
        item.setStatus(status);
        return item;
    }

    private static RaDetail localClinicDetail(String providerOhip, String serviceDate,
                                              String serviceCode, String amount) {
        RaDetail detail = paidService(100, serviceCode, amount);
        detail.setHin("1234567890");
        detail.setProviderOhipNo(providerOhip);
        detail.setServiceDate(serviceDate);
        return detail;
    }

    private static RaDetail paidService(int billingNo, String serviceCode, String amount) {
        RaDetail detail = new RaDetail();
        detail.setBillingNo(billingNo);
        detail.setAmountClaim(amount);
        detail.setAmountPay(amount);
        detail.setServiceDate("20260428");
        detail.setServiceCode(serviceCode);
        return detail;
    }
}
