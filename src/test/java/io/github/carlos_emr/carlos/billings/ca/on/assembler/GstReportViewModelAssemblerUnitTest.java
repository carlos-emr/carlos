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

import java.util.ArrayList;
import java.util.Properties;
import java.util.List;
import io.github.carlos_emr.carlos.billings.ca.on.dto.ProviderDropdownEntry;

import io.github.carlos_emr.carlos.billings.ca.on.service.GstReportService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.GstReportViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnLookupService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code GstReportViewModelAssembler} GST report presentation rows. */
@DisplayName("GstReportViewModelAssembler")
@Tag("unit")
@Tag("billing")
class GstReportViewModelAssemblerUnitTest {

    @Test
    void shouldLimitGstRowsToTheTeam_whenSingleSiteLoginHasBillingOnlyAndSeededSiteGrants() {
        var security = mock(SecurityInfoManager.class);
        var reports = mock(GstReportService.class);
        var lookup = mock(BillingOnLookupService.class);
        var login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("803601");
        when(security.hasPrivilege(login, "_team_billing_only", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_site_access_privacy", "r", null)).thenReturn(true);
        when(lookup.getCurTeamProviderStr("803601")).thenReturn(List.of(
                new ProviderDropdownEntry("803601", "FAKE", "Biller", "123456", "0000", "00")));
        var assembler = new GstReportViewModelAssembler(security, reports, lookup);
        var request = new MockHttpServletRequest();
        assertThat(assembler.assemble(request, login).getRows()).isEmpty();
        request.setParameter("providerview", "all");
        assertThat(assembler.assemble(request, login).getRows()).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(reports);
        request.setParameter("providerview", "803602");
        assertThatThrownBy(() -> assembler.assemble(request, login)).isInstanceOf(SecurityException.class);
        org.mockito.Mockito.verifyNoInteractions(reports);
        request.setParameter("providerview", "803601");
        assertThat(assembler.assemble(request, login).getProviderOptions()).hasSize(1);
        org.mockito.Mockito.verify(reports).getGST(login, "803601", "", "");
    }

    @Test
    void shouldTreatNullProviderLookup_asEmptyList() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        GstReportService gstReport = mock(GstReportService.class);
        BillingOnLookupService lookupService = mock(BillingOnLookupService.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), any(String.class), eq("r"), isNull()))
                .thenReturn(false);
        when(lookupService.getCurProviderStr()).thenReturn(null);
        when(gstReport.getGST(eq(loggedInInfo), eq(""), eq(""), eq("")))
                .thenReturn(new ArrayList<>());
        GstReportViewModelAssembler assembler =
                new GstReportViewModelAssembler(securityInfoManager, gstReport, lookupService);

        GstReportViewModel model = assembler.assemble(new MockHttpServletRequest(), loggedInInfo);

        assertThat(model.getProviderOptions()).isEmpty();
        assertThat(model.getRows()).isEmpty();
    }

    @Test
    void shouldThrowDataLoadException_whenGstAmountIsMalformed() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        GstReportService gstReport = mock(GstReportService.class);
        BillingOnLookupService lookupService = mock(BillingOnLookupService.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), any(String.class), eq("r"), isNull()))
                .thenReturn(false);
        when(lookupService.getCurProviderStr()).thenReturn(null);
        Properties row = new Properties();
        row.setProperty("total", "100.00");
        row.setProperty("gst", "not-money");
        when(gstReport.getGST(eq(loggedInInfo), eq("803601"), eq(""), eq("")))
                .thenReturn(new ArrayList<>(java.util.List.of(row)));
        GstReportViewModelAssembler assembler =
                new GstReportViewModelAssembler(securityInfoManager, gstReport, lookupService);

        var request = new MockHttpServletRequest();
        request.setParameter("providerview", "803601");
        assertThatThrownBy(() -> assembler.assemble(request, loggedInInfo))
                .isInstanceOf(BillingDataLoadException.class)
                .hasMessageContaining("GST report amount");
    }
}
