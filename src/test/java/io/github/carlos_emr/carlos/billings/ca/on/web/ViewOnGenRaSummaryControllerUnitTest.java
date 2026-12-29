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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaSummaryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaSummaryTotalsService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnRaSummaryViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pins when opening an Ontario RA summary rewrites the RA header's stored totals.
 *
 * <p>The RA list opens the summary with no provider; the assembler reads that as
 * "all", which matches no detail rows, so its totals are zero. Merging them would
 * replace the header's stored totals with zeros (#6935, BUG-D12-01).</p>
 *
 * @since 2026-12-08
 */
@DisplayName("ViewOnGenRaSummaryController")
@Tag("unit")
@Tag("billing")
class ViewOnGenRaSummaryControllerUnitTest {

    private SecurityInfoManager securityInfoManager;
    private OnRaSummaryViewModelAssembler assembler;
    private OnRaSummaryTotalsService totalsService;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private OnRaSummaryViewModel model;
    private ViewOnGenRaSummaryController action;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        assembler = mock(OnRaSummaryViewModelAssembler.class);
        totalsService = mock(OnRaSummaryTotalsService.class);
        request = new MockHttpServletRequest("POST", "/billing/CA/ON/ViewOnGenRASummary");
        response = new MockHttpServletResponse();
        request.setParameter("rano", "17");

        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(jakarta.servlet.http.HttpServletRequest.class))).thenReturn(loggedInInfo);
        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);

        model = OnRaSummaryViewModel.builder().raNo("17").build();
        when(assembler.assemble(eq("17"), any())).thenReturn(model);
        when(assembler.assemble(eq("17"), isNull())).thenReturn(model);
        action = new ViewOnGenRaSummaryController(securityInfoManager, assembler, totalsService);
    }

    @AfterEach
    void tearDown() {
        servletActionContextMock.close();
        loggedInInfoMock.close();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  ", "all"})
    void shouldShowSummaryWithoutRewritingHeaderTotals_whenNoProviderIsNamed(String proNo) throws Exception {
        if (proNo != null) {
            request.setParameter("proNo", proNo);
        }

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("model")).isSameAs(model);
        verify(totalsService, never()).mergeTotals(any(OnRaSummaryViewModel.class));
    }

    @Test
    void shouldRewriteHeaderTotals_whenSummaryIsForNamedProvider() throws Exception {
        request.setParameter("proNo", "123456");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verify(assembler).assemble("17", "123456");
        verify(totalsService).mergeTotals(model);
    }
}
