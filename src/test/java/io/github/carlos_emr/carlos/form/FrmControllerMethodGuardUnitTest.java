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

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Legacy encounter forms ({@link FrmController}): every endpoint accepts only POST and
 * delegates persistence to {@link LegacyFormRecordService}.
 *
 * @since 2026-10-20
 */
@DisplayName("FrmController saves accept only POST")
@Tag("unit")
@Tag("form")
class FrmControllerMethodGuardUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager security;
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final FrmRecord record = mock(FrmRecord.class);
    private final RemovedForms removedForms = mock(RemovedForms.class);
    private MockedStatic<LoggedInInfo> loggedIn;
    private MockedConstruction<FrmRecordFactory> factories;

    @BeforeEach
    void setUp() throws Exception {
        security = createAndRegisterMock(SecurityInfoManager.class);
        registerMock(RemovedForms.class, removedForms);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), eq("1373"))).thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), eq("1373"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1373))).thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), isNull())).thenReturn(true);
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        loggedIn = mockStatic(LoggedInInfo.class);
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(login);
        factories = mockConstruction(FrmRecordFactory.class,
                (factory, context) -> when(factory.factory("Rourke2017")).thenReturn(record));
        when(record.getFormRecord(any(), anyInt(), anyInt())).thenReturn(new Properties());
        request.setParameter("form_class", "Rourke2017");
        request.setParameter("demographic_no", "1373");
        request.setParameter("formId", "0");
    }

    @AfterEach
    void tearDown() {
        if (factories != null) factories.close();
        if (loggedIn != null) loggedIn.close();
    }

    @ParameterizedTest
    @CsvSource({
            "GET,/form/SaveForm", "HEAD,/form/SaveForm",
            "GET,/form/SaveFormAndClose", "HEAD,/form/SaveFormAndClose",
            "GET,/form/SaveFormAndPrint", "HEAD,/form/SaveFormAndPrint",
            "GET,/form/AutosaveForm", "HEAD,/form/AutosaveForm"
    })
    @DisplayName("should answer 405 and save nothing for a save sent other than by POST")
    void shouldSaveNothing_whenASaveIsNotPosted(String method, String path) throws Exception {
        try (var pages = PageServletFixture.with(security, FrmController.class, () -> newController(FrmController.class))) {
            MockHttpServletRequest nonPost = pages.signedIn(method, path);
            nonPost.setParameter("form_class", "Rourke2017");
            nonPost.setParameter("demographic_no", "1373");
            nonPost.setParameter("formId", "0");

            MockHttpServletResponse result = pages.send(nonPost);

            assertThat(result.getStatus()).isEqualTo(405);
            assertThat(result.getHeader("Allow")).isEqualTo("POST");
            verify(record, never()).saveFormRecord(any(), any());
            verify(record, never()).saveFormRecord(any(Properties.class));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveForm", "saveFormAndClose", "autosaveForm"})
    @DisplayName("should deny every save-only handler without _form write permission")
    void shouldDenyHandler_whenWriteAccessMissing(String handler) {
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), isNull())).thenReturn(false);
        var controller = newController(FrmController.class);
        assertThatThrownBy(() -> DeclaredRights.check(controller, handler, security, request))
                .isInstanceOf(SecurityException.class);
        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), isNull());
        verifyNoInteractions(record);
    }

    @Test
    @DisplayName("should deny saveFormAndPrint without _form read permission")
    void shouldDenySaveFormAndPrint_whenReadAccessMissing() {
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull())).thenReturn(false);
        var controller = newController(FrmController.class);
        assertThatThrownBy(() -> DeclaredRights.check(controller, "saveFormAndPrint", security, request))
                .isInstanceOf(SecurityException.class);
        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull());
        verifyNoInteractions(record);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "42"})
    @DisplayName("should authorize the graph request and forward to the refusal without reading growth history")
    void shouldNotReadGrowthHistoryForRetiredGraphRequests(String id) {
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull())).thenReturn(true);
        request.setMethod("POST");
        request.setParameter("submit", "graph");
        request.setParameter("formId", id);

        assertThat(newController(FrmController.class).saveFormAndPrint(request, response))
                .isEqualTo("forward:/form/createpdf");
        assertThat(request.getAttribute("saveSuccess")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), eq("1373"));
        verifyNoInteractions(record);
    }

    @Test
    void shouldRejectMalformedSaveAndPrintBeforeWriting() {
        request.setMethod("POST");
        request.setParameter("submit", "printall");
        request.setParameter("formId", "invalid");

        assertThat(newController(FrmController.class).saveFormAndPrint(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(record);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"unavailable", "unsent", "unexplained"})
    void shouldReportAStaleSaveAndPrintEvenWhenPackageAdviceIsUnavailable(String scenario) throws Exception {
        request.setMethod("POST");
        request.setServletPath("/form/SaveFormAndPrint");
        request.setParameter("submit", "printall");
        when(record.saveFormRecord(any(LoggedInInfo.class), any(Properties.class)))
                .thenThrow(new StaleFormRevisionException());
        if ("unsent".equals(scenario)) {
            when(removedForms.explainUnsaved(request, response, "Rourke2017"))
                    .thenThrow(new IOException("Unable to show the explanation"));
        } else if ("unavailable".equals(scenario)) {
            when(removedForms.explainUnsaved(request, response, "Rourke2017"))
                    .thenThrow(new IllegalStateException("The advice of the package is unavailable"));
        }

        assertThat(newController(FrmController.class).saveFormAndPrint(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsByteArray()).isEmpty();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldExplainInsteadOfSaving_whenTheFormThatTookThePageOverWasRemoved() throws Exception {
        request.setMethod("POST");
        request.setServletPath("/form/SaveForm");
        when(record.saveFormRecord(any(LoggedInInfo.class), any(Properties.class)))
                .thenThrow(new StaleFormRevisionException());
        when(removedForms.explainUnsaved(request, response, "Rourke2017")).thenReturn(true);

        assertThat(newController(FrmController.class).saveForm(request, response)).isNull();

        assertThat(response.getStatus()).as("the explanation, not an error page").isEqualTo(200);
        verify(removedForms).explainUnsaved(request, response, "Rourke2017");
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"save,-1", "save,0", "exit,-1", "exit,0", "print,-1", "print,0", "autosave,-1", "autosave,0"})
    void shouldNotAcknowledgeOrAuditASave_whenThereIsNoSavedId(String operation, int result) throws Exception {
        request.setMethod("POST");
        when(record.saveFormRecord(any(LoggedInInfo.class), any(Properties.class))).thenReturn(result);
        var controller = newController(FrmController.class);
        String outcome = switch (operation) {
            case "save" -> controller.saveForm(request, response);
            case "exit" -> controller.saveFormAndClose(request, response);
            case "print" -> controller.saveFormAndPrint(request, response);
            case "autosave" -> controller.autosaveForm(request, response);
            default -> throw new IllegalArgumentException(operation);
        };

        assertThat(outcome).isEqualTo("error/errorpage");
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
        request.setParameter("form_link", "formrourke2017p1.jsp");
        when(record.saveFormRecord(any(LoggedInInfo.class), any(Properties.class))).thenReturn(99);
        when(record.findActionValue("save")).thenReturn("save");
        when(record.createActionURL("save", "save", "1373", "99"))
                .thenReturn("save?demographic_no=1373&formId=99");

        assertThat(newController(FrmController.class).saveForm(request, response)).isNull();

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo(
                "/form/FormSaved?form_link=formrourke2017p1.jsp&demographic_no=1373&formId=99");
        verify(record).saveFormRecord(any(LoggedInInfo.class), any(Properties.class));
    }
}
