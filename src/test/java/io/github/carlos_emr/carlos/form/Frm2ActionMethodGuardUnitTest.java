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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Legacy encounter forms ({@code form/formname}, {@link Frm2Action}): every save comes as the form page's POST, and
 * only the read-only growth graph and print-all views open by GET.
 *
 * @since 2026-10-20
 */
@DisplayName("Frm2Action saves accept only POST")
@Tag("unit")
@Tag("form")
class Frm2ActionMethodGuardUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager security;
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final FrmRecord record = mock(FrmRecord.class);
    private final RemovedForms removedForms = mock(RemovedForms.class);
    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<LoggedInInfo> loggedIn;
    private MockedConstruction<FrmRecordFactory> factories;

    @BeforeEach
    void setUp() throws Exception {
        security = createAndRegisterMock(SecurityInfoManager.class);
        registerMock(RemovedForms.class, removedForms);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), eq("1373"))).thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), eq("1373"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1373))).thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), isNull())).thenReturn(true);
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        loggedIn = mockStatic(LoggedInInfo.class);
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(login);
        factories = mockConstruction(FrmRecordFactory.class,
                (factory, context) -> when(factory.factory("Rourke2017")).thenReturn(record));
        when(record.getFormRecord(any(), anyInt(), anyInt())).thenReturn(new Properties());
        when(record.getGraph(any(LoggedInInfo.class), anyInt(), anyInt())).thenReturn(new Properties());
        request.setParameter("form_class", "Rourke2017");
        request.setParameter("demographic_no", "1373");
        request.setParameter("formId", "0");
    }

    @AfterEach
    void tearDown() {
        if (factories != null) factories.close();
        if (loggedIn != null) loggedIn.close();
        if (servlet != null) servlet.close();
    }

    @ParameterizedTest
    @CsvSource({"GET,save", "HEAD,save", "GET,exit", "GET,print", "GET,autosaveAjax", "GET,saveFormLetter", "GET,''"})
    @DisplayName("should answer 405 and save nothing for a save sent other than by POST")
    void shouldSaveNothing_whenASaveIsNotPosted(String method, String submit) throws Exception {
        request.setMethod(method);
        if (!submit.isEmpty()) request.setParameter("submit", submit);

        assertThat(new Frm2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verify(record, never()).saveFormRecord(any(), any());
        verify(record, never()).saveFormRecord(any(Properties.class));
    }

    @Test
    @DisplayName("should answer 405 and save nothing for an update sent by GET")
    void shouldSaveNothing_whenAnUpdateIsNotPosted() throws Exception {
        request.setMethod("GET");
        request.setParameter("update", "true");

        assertThat(new Frm2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        verify(record, never()).saveFormRecord(any(), any());
        verify(record, never()).saveFormRecord(any(Properties.class));
    }

    @Test
    @DisplayName("should deny a graph before reading the chart without form read permission")
    void shouldDenyTheGraph_whenReadAccessMissing() {
        request.setMethod("GET");
        request.setParameter("submit", "graph");
        var action = new Frm2Action();
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull());
        verify(record, never()).getGraph(any(LoggedInInfo.class), anyInt(), anyInt());
    }

    @Test
    @DisplayName("should still draw the growth graph by GET, as the graph links open it")
    void shouldDrawTheGraph_whenOpenedByGet() throws Exception {
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), isNull())).thenReturn(false);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), eq("1373"))).thenReturn(false);
        request.setMethod("GET");
        request.setParameter("submit", "graph");
        when(record.findActionValue("graph")).thenReturn("graph");
        when(record.createActionURL("graph", "graph", "1373", "0"))
                .thenReturn("graph?demographic_no=1373&formId=0");

        assertThat(new Frm2Action().execute()).isEqualTo("graph");

        assertThat(response.getStatus()).isEqualTo(200);
        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull());
        verify(record).getGraph(any(LoggedInInfo.class), eq(1373), eq(0));
    }

    @Test
    void failedGraphReturnsTheErrorPageWithoutForwardingAPartialPdf() throws Exception {
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull())).thenReturn(true);
        request.setMethod("GET");
        request.setParameter("submit", "graph");
        request.setParameter("formId", "42");
        when(record.getGraph(any(LoggedInInfo.class), eq(1373), eq(42)))
                .thenThrow(new IllegalStateException("Could not load prior growth history"));

        assertThat(new Frm2Action().execute()).isEqualTo("failure");
        assertThat(request.getAttribute("saveSuccess")).isEqualTo(false);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verify(record, never()).findActionValue("graph");
    }

    @Test
    void shouldRejectAPatchWithoutItsEditor_beforeEnteringTheLegacyWriter() {
        request.setMethod("POST");
        request.setParameter("submit", "save");
        request.setParameter("form_link", "formrourke2017p1.jsp");
        request.setParameter("formCreated", "");
        request.setParameter("studyID", "");
        request.setParameter("confirmedIncomplete", "");
        request.setParameter("nativePatch", "{}");

        assertThat(new Frm2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(factories.constructed()).isEmpty();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldPropagateDenial_whenLegacyAccessIsRefused() {
        request.setMethod("POST");
        request.setParameter("submit", "save");
        var actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        var denied = new SecurityException("Legacy access denied");
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.previousView(record)).thenReturn("formrourke2017p1.jsp");
            registry.when(() -> NativeFormRegistry.authorizeLegacy(actor, "formrourke2017p1.jsp")).thenThrow(denied);

            assertThatThrownBy(new Frm2Action()::execute).isSameAs(denied);
        }
        assertThat(response.isCommitted()).isFalse();
        verifyNoInteractions(record);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldExplainInsteadOfSaving_whenTheFormThatTookThePageOverWasRemoved() throws Exception {
        request.setMethod("POST");
        request.setParameter("submit", "save");
        when(removedForms.explainUnsaved(request, response, "Rourke2017")).thenReturn(true);
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.previousView(record)).thenReturn("formrourke2017p1.jsp");
            registry.when(() -> NativeFormRegistry.resolve("formrourke2017p1.jsp", 1373, 0))
                    .thenThrow(new IOException("Package unavailable"));

            assertThat(new Frm2Action().execute()).isEqualTo(ActionSupport.NONE);
        }
        assertThat(response.getStatus()).as("the explanation, not an error page").isEqualTo(200);
        verifyNoInteractions(record);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldStopBeforeSaving_whenLegacyRouteLookupFails() {
        request.setMethod("POST");
        request.setParameter("submit", "save");
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.previousView(record)).thenReturn("formrourke2017p1.jsp");
            registry.when(() -> NativeFormRegistry.resolve("formrourke2017p1.jsp", 1373, 0))
                    .thenThrow(new IOException("Package unavailable"));

            assertThat(new Frm2Action().execute()).isEqualTo(ActionSupport.NONE);
        }
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(request.getAttribute("saveSuccess")).isNull();
        verifyNoInteractions(record);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRejectTheRetiredLetterCommand_withoutAuditingAnUpdate() {
        request.setMethod("POST");
        request.setParameter("submit", "saveFormLetter");

        assertThat(new Frm2Action().execute()).isEqualTo("failure");

        verifyNoInteractions(record);
        assertThat(request.getAttribute("saveSuccess")).isEqualTo(false);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"save,-1", "save,0", "update,-1", "update,0", "autosaveAjax,-1", "autosaveAjax,0"})
    void shouldNotAcknowledgeOrAuditASave_whenThereIsNoSavedId(String operation, int result) throws Exception {
        request.setMethod("POST");
        request.setParameter("submit", operation.equals("update") ? "save" : operation);
        if (operation.equals("update")) request.setParameter("update", "true");
        when(record.saveFormRecord(any(LoggedInInfo.class), any(Properties.class))).thenReturn(result);

        assertThat(new Frm2Action().execute()).isEqualTo("failure");

        assertThat(request.getAttribute("saveSuccess")).isEqualTo(false);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
        verify(record).saveFormRecord(any(LoggedInInfo.class), any(Properties.class));
        verify(record, never()).findActionValue(any());
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should save the form the page posts")
    void shouldSaveTheForm_whenPosted() throws Exception {
        request.setMethod("POST");
        request.setParameter("submit", "save");
        request.setParameter("form_link", "formrourke2017p1.jsp");
        when(record.saveFormRecord(any(LoggedInInfo.class), any(Properties.class))).thenReturn(99);
        when(record.findActionValue("save")).thenReturn("save");
        when(record.createActionURL("save", "save", "1373", "99"))
                .thenReturn("save?demographic_no=1373&formId=99");

        assertThat(new Frm2Action().execute()).isNull();

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo(
                "/form/forwardname?form_link=formrourke2017p1.jsp&demographic_no=1373&formId=99&saved=true");
        verify(record).saveFormRecord(any(LoggedInInfo.class), any(Properties.class));
    }
}
