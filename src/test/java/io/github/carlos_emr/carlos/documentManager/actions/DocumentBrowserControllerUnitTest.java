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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.documentManager.DocumentBrowserViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.DocumentReportViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.MultiPageDocDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.ShowDocumentViewModelAssembler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** What a request for a list of documents must say, and whose documents it may ask for. */
@DisplayName("The lists of documents")
@Tag("unit")
@Tag("documentManager")
class DocumentBrowserControllerUnitTest {

    private static final String LIST = "/WEB-INF/jsp/documentManager/documentReport.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DocumentBrowserViewModelAssembler browser = mock(DocumentBrowserViewModelAssembler.class);
    private final DocumentReportViewModelAssembler reportAssembler = mock(DocumentReportViewModelAssembler.class);
    private final ShowDocumentViewModelAssembler showAssembler = mock(ShowDocumentViewModelAssembler.class);
    private final MultiPageDocDisplayViewModelAssembler multiPageAssembler =
            mock(MultiPageDocDisplayViewModelAssembler.class);
    private final DocumentBrowserController controller = new DocumentBrowserController(
            rights, browser, reportAssembler, showAssembler, multiPageAssembler);
    private MockHttpServletRequest sent;

    @BeforeEach
    void letTheUserReadDocuments() {
        when(rights.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"browse", "list", "show", "showAllPages"})
    void shouldNeedTheRightToReadDocuments_forEveryPage(String handler) {
        DeclaredRights.assertNeeds(controller, handler, SecurityInfoManager.READ, "_edoc");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void shouldRefuseTheBrowser_withoutCategory(String category) throws Exception {
        MockHttpServletResponse answer = category == null ? send("GET", "ViewDocumentBrowser", Map.of())
                : send("GET", "ViewDocumentBrowser", Map.of("categorykey", category));

        assertThat(answer.getStatus()).isEqualTo(400);
        assertThat(answer.getErrorMessage()).isEqualTo("missing categorykey");
        assertThat(answer.getForwardedUrl()).isNull();
    }

    /** The page has a sentence for a category that it does not know. */
    @ParameterizedTest
    @CsvSource({"GET,private", "POST,public", "GET,Private Documents", "POST,Remote Documents"})
    void shouldShowTheBrowser_forAnyCategory(String method, String category) throws Exception {
        assertThat(send(method, "ViewDocumentBrowser", Map.of("categorykey", category)).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/documentManager/documentBrowser.jsp");
    }

    @ParameterizedTest
    @CsvSource({"provider,private", "providers,private", "Provider,Private Documents"})
    void shouldAllowOwnPrivateDocuments_whenNoDocumentManagementRight(String function, String category) throws Exception {
        MockHttpServletResponse answer = send("GET", "ViewDocumentBrowser",
                Map.of("function", function, "functionid", "999998", "categorykey", category));

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/documentManager/documentBrowser.jsp");
    }

    @ParameterizedTest
    @CsvSource({"provider,private", "providers,private", "Provider,Private Documents"})
    void shouldRefuseOtherProvidersPrivateDocuments_whenNoDocumentManagementRight(String function, String category)
            throws Exception {
        MockHttpServletResponse answer = send("GET", "ViewDocumentBrowser",
                Map.of("function", function, "functionid", "101", "categorykey", category));

        assertThat(answer.getStatus()).isEqualTo(403);
        assertThat(answer.getForwardedUrl()).isNull();
        verify(browser, never()).assemble(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin.document", "_admin"})
    void shouldAllowOtherProvidersPrivateDocuments_whenDocumentManagementRightGranted(String right) throws Exception {
        when(rights.hasPrivilege(any(), eq(right), eq("r"), isNull())).thenReturn(true);

        MockHttpServletResponse answer = send("GET", "ViewDocumentBrowser",
                Map.of("function", "provider", "functionid", "101", "categorykey", "private"));

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/documentManager/documentBrowser.jsp");
    }

    @Test
    void shouldAllowOtherProvidersPublicDocuments_whenNoDocumentManagementRight() throws Exception {
        MockHttpServletResponse answer = send("GET", "ViewDocumentBrowser",
                Map.of("function", "provider", "functionid", "101", "categorykey", "public"));

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/documentManager/documentBrowser.jsp");
    }

    @Test
    void shouldRefuseBlankProviderIdPrivateDocuments_whenNoDocumentManagementRight() throws Exception {
        MockHttpServletResponse answer = send("GET", "ViewDocumentBrowser",
                Map.of("function", "provider", "functionid", "  ", "categorykey", "private"));

        assertThat(answer.getStatus()).isEqualTo(403);
        assertThat(answer.getForwardedUrl()).isNull();
        verify(browser, never()).assemble(any(), any(), any());
    }

    @Test
    void shouldShowAnEmptyList_withoutFunction() throws Exception {
        assertThat(send("GET", "ViewDocumentReport", Map.of("appointmentNo", "0")).getForwardedUrl()).isEqualTo(LIST);

        assertThat(sent.getAttribute("normalizedFunction")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"demographic", "Demographic"})
    void shouldShowTheDocumentsOfAPatient_whenTheUserMayOpenTheRecord(String function) throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(true);

        assertThat(send("POST", "ViewDocumentReport", Map.of("function", function, "functionid", "123"))
                .getForwardedUrl()).isEqualTo(LIST);

        assertThat(sent.getAttribute("normalizedFunction")).isEqualTo("demographic");
    }

    @ParameterizedTest
    @ValueSource(strings = {"demographic", "Demographic"})
    void shouldRefuseTheDocumentsOfAPatient_whenTheUserMayNotOpenTheRecord(String function) throws Exception {
        MockHttpServletResponse answer =
                send("GET", "ViewDocumentReport", Map.of("function", function, "functionid", "123"));

        assertThat(answer.getStatus()).isEqualTo(403);
        assertThat(answer.getForwardedUrl()).isNull();
        verify(rights).isAllowedAccessToPatientRecord(any(), eq(123));
    }

    @ParameterizedTest
    @CsvSource({"providers,providers", "Providers,providers", "provider,provider"})
    void shouldShowTheDocumentsOfAProvider_withoutAskingForAPatient(String function, String owner) throws Exception {
        assertThat(send("GET", "ViewDocumentReport",
                Map.of("function", function, "functionid", "999998", "curUser", "FAKE-other")).getForwardedUrl())
                .isEqualTo(LIST);

        assertThat(sent.getAttribute("normalizedFunction")).isEqualTo(owner);
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @ParameterizedTest
    @CsvSource({
        "bad-module,1,0,invalid function",
        "demographic,,0,invalid functionid",
        "demographic,0,0,invalid functionid",
        "demographic,123 bad,0,invalid functionid",
        "demographic,99999999999,0,invalid functionid",
        "demographic,2147483648,0,invalid functionid",
        "demographic,\u0661\u0662\u0663,0,invalid functionid",
        "demographic,123,-1,invalid appointmentNo",
        "provider,999998,45&bad=true,invalid appointmentNo",
        ",,\u0661\u0662\u0663,invalid appointmentNo"})
    void shouldRefuseTheList_whenAValueCannotBeRight(String function, String functionId, String appointment,
            String reason) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("appointmentNo", appointment);
        if (function != null) {
            request.setParameter("function", function);
        }
        if (functionId != null) {
            request.setParameter("functionid", functionId);
        }

        MockHttpServletResponse answer = send("GET", "ViewDocumentReport", request.getParameterMap());

        assertThat(answer.getStatus()).isEqualTo(400);
        assertThat(answer.getErrorMessage()).isEqualTo(reason);
        assertThat(sent.getAttribute("normalizedFunction")).isNull();
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @ParameterizedTest
    @CsvSource({"ViewShowDocument,", "ViewShowDocument,42/other", "ViewMultiPageDocDisplay,0",
        "ViewMultiPageDocDisplay,99999999999"})
    void shouldRefuseADocument_withoutItsNumber(String page, String documentNo) throws Exception {
        MockHttpServletResponse answer = documentNo == null ? send("GET", page, Map.of())
                : send("GET", page, Map.of("segmentID", documentNo));

        assertThat(answer.getStatus()).isEqualTo(400);
        assertThat(answer.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void shouldRefuseEveryPage_withoutTheRight() throws Exception {
        SecurityInfoManager none = mock(SecurityInfoManager.class);
        DocumentBrowserController untouched = new DocumentBrowserController(mock(SecurityInfoManager.class),
                mock(DocumentBrowserViewModelAssembler.class),
                mock(DocumentReportViewModelAssembler.class),
                mock(ShowDocumentViewModelAssembler.class),
                mock(MultiPageDocDisplayViewModelAssembler.class));
        try (PageServletFixture pages =
                PageServletFixture.with(none, DocumentBrowserController.class, () -> untouched)) {
            for (String page : new String[] {"ViewDocumentBrowser", "ViewDocumentReport", "ViewShowDocument",
                "ViewMultiPageDocDisplay"}) {
                assertThat(pages.send(pages.signedIn("GET", "/documentManager/" + page)).getStatus()).isEqualTo(403);
            }
        }
        verifyNoInteractions(rights);
    }

    private MockHttpServletResponse send(String method, String page, Map<String, ?> values) throws Exception {
        try (PageServletFixture pages =
                PageServletFixture.with(rights, DocumentBrowserController.class, () -> controller)) {
            sent = pages.signedIn(method, "/documentManager/" + page);
            sent.setParameters(values);
            return pages.send(sent);
        }
    }
}
