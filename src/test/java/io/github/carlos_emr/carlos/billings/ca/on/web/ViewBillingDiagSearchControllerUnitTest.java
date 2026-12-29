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
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingDiagCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingDiagCodeSearchViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins what the Ontario diagnostic-code search popup searches for (#6944).
 *
 * <p>The billing pages open the popup with the text typed in their diagnosis box
 * as {@code name}; the popup's own search form posts {@code coderange} and
 * {@code codedesc}.</p>
 *
 * @since 2026-12-08
 */
@DisplayName("ViewBillingDiagSearchController (Ontario)")
@Tag("unit")
@Tag("billing")
class ViewBillingDiagSearchControllerUnitTest {

    private SecurityInfoManager securityInfoManager;
    private BillingDiagCodeViewModelAssembler assembler;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private BillingDiagCodeSearchViewModel model;
    private ViewBillingDiagSearchController action;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        assembler = mock(BillingDiagCodeViewModelAssembler.class);
        loggedInInfo = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("GET", "/billing/CA/ON/ViewBillingDigSearch");
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)).thenReturn(true);
        model = mock(BillingDiagCodeSearchViewModel.class);
        when(assembler.assembleSearch(any(), any(), any())).thenReturn(model);
        action = new ViewBillingDiagSearchController(securityInfoManager, assembler);
    }

    @AfterEach
    void tearDown() {
        servletActionContextMock.close();
        loggedInInfoMock.close();
    }

    @Test
    void shouldSearchForCallersTypedText_whenPopupIsOpenedFromBillingPage() throws Exception {
        request.setParameter("name", "250");
        request.setParameter("search", "");
        request.setParameter("name2", "document.forms[0].elements['xml_diagnostic_detail'].value");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verify(assembler).assembleSearch(null, "250",
                "document.forms[0].elements['xml_diagnostic_detail'].value");
        assertThat(request.getAttribute("digSearchModel")).isSameAs(model);
    }

    @Test
    void shouldSearchFormFieldsAndIgnoreName_whenPopupFormIsSubmitted() throws Exception {
        request.setParameter("name", "250");
        request.setParameter("coderange", "4");
        request.setParameter("codedesc", "asthma");

        action.execute();

        verify(assembler).assembleSearch("4", "asthma", null);
    }

    @Test
    void shouldSearchCodeRange_whenDescriptionIsBlank() throws Exception {
        request.setParameter("name", "250");
        request.setParameter("coderange", "4");
        request.setParameter("codedesc", "");

        action.execute();

        verify(assembler).assembleSearch("4", "", null);
    }

    @Test
    void shouldPassNothing_whenPopupIsOpenedWithoutText() throws Exception {
        action.execute();

        verify(assembler).assembleSearch(null, null, null);
    }

    @Test
    void shouldRefuse_whenBillingReadIsMissing() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)).thenReturn(false);
        request.setParameter("name", "250");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");
        verifyNoInteractions(assembler);
    }
}
