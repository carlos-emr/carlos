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

import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingErrorReportDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingProviderDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.ProviderDropdownEntry;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnClaimLoader.ItemReportRow;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnErrorReportService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnLookupService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingRaLookupService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingStatusLoader;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnStatusViewModel;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies invoice query routing and preservation of submitted filters.
 * Omitted filter parameters retain the legacy simple-query route. Explicitly blank
 * service codes use the same filtered, sorted query as the wildcard so unpaid
 * claims stay visible and the other filter dimensions are preserved.
 *
 * @since 2026-04-29
 */
@DisplayName("BillingOnStatusViewModelAssembler routing")
@Tag("unit")
@Tag("billing")
class BillingOnStatusViewModelAssemblerRoutingUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private BillingOnLookupService lookupService;
    private BillingStatusLoader statusPrep;
    private BillingOnErrorReportService errorRepImpl;
    private SiteDao siteDao;
    private BillingRaLookupService raLookupService;
    private LoggedInInfo loggedInInfo;
    private BillingOnStatusViewModelAssembler assembler;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        lookupService = mock(BillingOnLookupService.class);
        statusPrep = mock(BillingStatusLoader.class);
        errorRepImpl = mock(BillingOnErrorReportService.class);
        siteDao = mock(SiteDao.class);
        raLookupService = mock(BillingRaLookupService.class);
        loggedInInfo = mock(LoggedInInfo.class);

        when(lookupService.getCurProviderStr()).thenReturn(Collections.emptyList());
        when(lookupService.getCurTeamProviderStr(any())).thenReturn(Collections.emptyList());

        when(statusPrep.getBills(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Collections.<BillingClaimHeaderDto>emptyList());
        when(statusPrep.getItemReportWithSorting(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Collections.<ItemReportRow>emptyList());

        assembler = new BillingOnStatusViewModelAssembler(
                securityInfoManager, lookupService, statusPrep, errorRepImpl, siteDao, raLookupService);
    }

    private MockHttpServletRequest baseRequest() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        // Marks `search=true` so the assembler actually queries the DAO.
        req.setParameter("billType", "OHIP");
        return req;
    }

    @Test
    void shouldRouteToSimpleGetBills_whenServiceCodeAndBillingFormFiltersAbsent() {
        MockHttpServletRequest req = baseRequest();
        // serviceCode + billing_form intentionally not set — the assembler must
        // observe their absence (before defaulting) and pick the simpler path.

        assembler.assemble(req, loggedInInfo);

        verify(statusPrep, atLeastOnce())
                .getBills(any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(statusPrep, never()).getItemReportWithSorting(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldShowAnEmptyStatusReport_whenTheHeaderLookupReturnsNull() {
        when(statusPrep.getBills(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(null);

        BillingOnStatusViewModel report = assembler.assemble(baseRequest(), loggedInInfo);

        assertThat(report.getBillRows()).isEmpty();
        assertThat(report.getPatientCount()).isZero();
        assertThat(report.getTotalBilled()).isEqualTo("0.00");
        assertThat(report.getTotalPaid()).isEqualTo("0.00");
    }

    @Test
    @DisplayName("should show the rejected claims of the other providers when one of them is not active any more")
    void shouldShowTheOtherRejectedClaims_whenAProviderIsNotActiveAnyMore() {
        MockHttpServletRequest req = baseRequest();
        req.setParameter("statusType", "_");
        when(lookupService.getCurProviderStr()).thenReturn(List.of(
                new ProviderDropdownEntry("101", "FAKE", "Gone", "010100", "0000", "00"),
                new ProviderDropdownEntry("102", "FAKE", "Active", "010200", "0000", "00")));
        BillingProviderDto active = new BillingProviderDto();
        when(lookupService.getProviderObj("102")).thenReturn(active);
        BillingErrorReportDto rejected = new BillingErrorReportDto();
        rejected.setBilling_no("42");
        rejected.setFee("10.00");
        when(errorRepImpl.getErrorRecords(eq(active), any(), any(), any())).thenReturn(List.of(rejected));
        when(errorRepImpl.getErrorRecords((BillingProviderDto) isNull(), any(), any(), any()))
                .thenThrow(NullPointerException.class);

        assertThat(assembler.assemble(req, loggedInInfo).getRejectedBillRows()).hasSize(1);
    }

    @Test
    void shouldRouteToGetBillsWithSorting_whenBothFiltersPresent() {
        MockHttpServletRequest req = baseRequest();
        req.setParameter("serviceCode", "A001");
        req.setParameter("billing_form", "X1");

        assembler.assemble(req, loggedInInfo);

        verify(statusPrep, never())
                .getBills(any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(statusPrep, times(1)).getItemReportWithSorting(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldRouteToSimpleGetBills_whenOnlyServiceCodeFilterAbsent() {
        // Legacy OR-semantics: missing either filter triggers the simpler path.
        MockHttpServletRequest req = baseRequest();
        req.setParameter("billing_form", "X1");

        assembler.assemble(req, loggedInInfo);

        verify(statusPrep, atLeastOnce())
                .getBills(any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(statusPrep, never()).getItemReportWithSorting(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldRouteToGetBillsWithSorting_whenDxIsLongEnough() {
        // dx >= 2 chars must always route to the sorted path, even with no
        // serviceCode/billing_form filters.
        MockHttpServletRequest req = baseRequest();
        req.setParameter("dx", "789");

        assembler.assemble(req, loggedInInfo);

        verify(statusPrep, never())
                .getBills(any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(statusPrep, times(1)).getItemReportWithSorting(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldIncludeSignedItemPaidInRowsAndFooter_whenARefundExceedsThatLinesReceipts() {
        MockHttpServletRequest req = baseRequest();
        req.setParameter("billType", "PAT");
        req.setParameter("serviceCode", "A001A");
        req.setParameter("billing_form", "X1");

        var header = new BillingClaimHeaderDto().withId("42").withDemographicNo("7").withPayProgram("PAT")
                .withBillingDate("2026-04-01").withTotal("50.00").withStatus("O");
        when(statusPrep.getItemReportWithSorting(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(new ItemReportRow(header.withBillingOnItemId("401").withNumItems(new BigDecimal("1.5")), new BigDecimal("60.00")),
                        new ItemReportRow(header.withBillingOnItemId("402").withNumItems(BigDecimal.ONE), new BigDecimal("-10.00"))));

        BillingOnStatusViewModel report = assembler.assemble(req, loggedInInfo);

        assertThat(report.getBillRows()).extracting(BillingOnStatusViewModel.BillRow::amountPaid)
                .containsExactly("60.00", "-10.00");
        assertThat(report.getTotalPaid()).isEqualTo("50.00");
        assertThat(report.getBillRows()).extracting(BillingOnStatusViewModel.BillRow::qty)
                .containsExactly("1.5", "1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", " \t ", "%"})
    void shouldKeepFilteredQueryAndSort_whenServiceCodeIsBlankOrWildcard(String code) {
        MockHttpServletRequest req = baseRequest();
        req.setParameter("serviceCode", code);
        req.setParameter("billing_form", "X1");
        req.setParameter("sortName", "LOCATION");
        req.setParameter("sortOrder", "desc");
        req.setParameter("claimNo", "12345678901");
        req.setParameter("paymentStartDate", "2026-03-01");
        req.setParameter("paymentEndDate", "2026-03-04");

        assembler.assemble(req, loggedInInfo);

        verify(statusPrep, never()).getBills(any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(statusPrep).getItemReportWithSorting(any(), any(), any(), any(), any(), any(), eq("%"),
                eq(""), eq("-"), eq("X1"), any(), eq("LOCATION"), eq("desc"),
                eq("2026-03-01"), eq("2026-03-04"), eq("12345678901"));
    }

}
