/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.dxresearch;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.dxresearch.gate.CurrentCodeListViewModel;
import io.github.carlos_emr.carlos.dxresearch.gate.CurrentCodeListViewModelAssembler;
import io.github.carlos_emr.carlos.dxresearch.gate.QuickCodeListViewModel;
import io.github.carlos_emr.carlos.dxresearch.gate.QuickCodeListViewModelAssembler;
import io.github.carlos_emr.carlos.dxresearch.gate.ViewDxResearchController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class DxResearchPatientUnitTest extends CarlosUnitTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private SecurityInfoManager security;
    private QuickCodeListViewModelAssembler quickCodeLists;
    private CurrentCodeListViewModelAssembler currentCodeLists;

    @BeforeEach
    void prepare() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        quickCodeLists = createAndRegisterMock(QuickCodeListViewModelAssembler.class);
        currentCodeLists = createAndRegisterMock(CurrentCodeListViewModelAssembler.class);
        when(quickCodeLists.assemble(anyString())).thenReturn(QuickCodeListViewModel.empty());
        when(currentCodeLists.assemble(anyString(), nullable(String.class)))
                .thenReturn(CurrentCodeListViewModel.empty());
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        request.setServletPath("/oscarResearch/oscarDxResearch/ViewCurrentCodeList");
        request.setParameter("demographicNo", "42");
    }

    @Test
    void shouldCheckCodeListPatientBeforeRendering() {
        when(security.hasPrivilege(actor, "_dxresearch", "r", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_dxresearch", "r", "42")).thenReturn(true);
        var action = newController(ViewDxResearchController.class);
        var response = new MockHttpServletResponse();
        var model = new ExtendedModelMap();
        assertThrows(SecurityException.class, () -> action.viewCurrentCodeList(request, response, model));
        when(security.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        assertEquals("oscarResearch/oscarDxResearch/currentCodeList", action.viewCurrentCodeList(request, response, model));
        assertEquals(CurrentCodeListViewModel.empty(), model.getAttribute("page"));
        request.removeParameter("demographicNo");
        assertNull(action.viewCurrentCodeList(request, response, model));
        request.setParameter("demographicNo", "");
        assertNull(action.viewCurrentCodeList(request, response, model));
        request.setParameter("demographicNo", "   ");
        assertNull(action.viewCurrentCodeList(request, response, model));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/oscarResearch/oscarDxResearch/ViewCurrentCodeList",
        "/oscarResearch/oscarDxResearch/ViewQuickCodeList"
    })
    void shouldReturnEmptyOkWithoutForward_whenCodeListDemographicNoIsMissingOrBlank(String address) throws Exception {
        when(security.hasPrivilege(any(), eq("_dxresearch"), eq("r"), isNull())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(
                security, ViewDxResearchController.class, () -> new ViewDxResearchController(security, quickCodeLists, currentCodeLists))) {
            for (String method : List.of("GET", "POST")) {
                MockHttpServletRequest missing = pages.signedIn(method, address);
                MockHttpServletResponse missingResponse = pages.send(missing);
                assertEquals(200, missingResponse.getStatus());
                assertNull(missingResponse.getForwardedUrl());
                assertEquals("", missingResponse.getContentAsString());

                for (String blank : List.of("", "   ")) {
                    MockHttpServletRequest blankRequest = pages.signedIn(method, address);
                    blankRequest.setParameter("demographicNo", blank);
                    MockHttpServletResponse blankResponse = pages.send(blankRequest);
                    assertEquals(200, blankResponse.getStatus());
                    assertNull(blankResponse.getForwardedUrl());
                    assertEquals("", blankResponse.getContentAsString());
                }
            }
        }
        verify(security, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @ParameterizedTest
    @CsvSource({
        "/oscarResearch/oscarDxResearch/ViewCurrentCodeList, /WEB-INF/jsp/oscarResearch/oscarDxResearch/currentCodeList.jsp",
        "/oscarResearch/oscarDxResearch/ViewQuickCodeList, /WEB-INF/jsp/oscarResearch/oscarDxResearch/quickCodeList.jsp"
    })
    void shouldForwardToCodeList_whenPatientRecordAccessAllowed(String address, String expectedView) throws Exception {
        when(security.hasPrivilege(any(), eq("_dxresearch"), eq("r"), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_dxresearch"), eq("r"), eq("42"))).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(
                security, ViewDxResearchController.class, () -> new ViewDxResearchController(security, quickCodeLists, currentCodeLists))) {
            MockHttpServletRequest deniedRequest = pages.signedIn("GET", address);
            deniedRequest.setParameter("demographicNo", "42");
            assertEquals(403, pages.send(deniedRequest).getStatus());

            when(security.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
            MockHttpServletRequest allowedRequest = pages.signedIn("GET", address);
            allowedRequest.setParameter("demographicNo", "42");
            MockHttpServletResponse allowedResponse = pages.send(allowedRequest);
            assertEquals(200, allowedResponse.getStatus());
            assertEquals(expectedView, allowedResponse.getForwardedUrl());
        }
    }

    @ParameterizedTest
    @CsvSource({
        "/oscarResearch/oscarDxResearch/ViewDxResearchCustomization, /WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearchCustomization.jsp",
        "/oscarResearch/oscarDxResearch/ViewDxResearchNewQuickList, /WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearchNewQuickList.jsp"
    })
    void shouldForwardToView_whenPatientFreeOrAuthorized(String address, String expectedView) throws Exception {
        when(security.hasPrivilege(any(), eq("_dxresearch"), eq("r"), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_dxresearch"), eq("r"), eq("42"))).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(
                security, ViewDxResearchController.class, () -> new ViewDxResearchController(security, quickCodeLists, currentCodeLists))) {
            MockHttpServletResponse patientFree = pages.send(pages.signedIn("GET", address));
            assertEquals(200, patientFree.getStatus());
            assertEquals(expectedView, patientFree.getForwardedUrl());

            MockHttpServletRequest deniedRequest = pages.signedIn("GET", address);
            deniedRequest.setParameter("demographicNo", "42");
            assertEquals(403, pages.send(deniedRequest).getStatus());

            when(security.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
            MockHttpServletRequest allowedRequest = pages.signedIn("GET", address);
            allowedRequest.setParameter("demographicNo", "42");
            MockHttpServletResponse allowedResponse = pages.send(allowedRequest);
            assertEquals(200, allowedResponse.getStatus());
            assertEquals(expectedView, allowedResponse.getForwardedUrl());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/oscarResearch/oscarDxResearch/ViewDxResearchCustomization",
        "/oscarResearch/oscarDxResearch/ViewDxResearchNewQuickList",
        "/oscarResearch/oscarDxResearch/ViewCurrentCodeList",
        "/oscarResearch/oscarDxResearch/ViewQuickCodeList"
    })
    void shouldDenyAccess_whenDxResearchReadPrivilegeMissing(String address) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(
                security, ViewDxResearchController.class, () -> new ViewDxResearchController(security, quickCodeLists, currentCodeLists))) {
            MockHttpServletRequest requestWithPatient = pages.signedIn("GET", address);
            requestWithPatient.setParameter("demographicNo", "42");
            assertEquals(403, pages.send(requestWithPatient).getStatus());
        }
        verify(security, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }
}
