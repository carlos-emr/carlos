/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.form.structured.controller.NativeFormController;
import io.github.carlos_emr.carlos.form.structured.controller.NativeFormController.Saved;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** The controller supplies the committed revision. The action chooses how to deliver that result. */
@Tag("unit")
@Tag("form")
class Frm2ActionManualSaveUnitTest extends CarlosUnitTestBase {
    private static final String MANUAL = "X-Native-Manual";
    private static final String REDIRECT = "/clinic/form/forwardname?form_link=formrourke2017p2.jsp"
            + "&demographic_no=123&formId=99&appointmentNo=21&saved=true";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/clinic/form/formname");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private MockedStatic<NativeFormController> controller;
    private Frm2Action action;

    @BeforeEach
    void openForm() {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "w", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_form", "w", "123")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 123)).thenReturn(true);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        request.setContextPath("/clinic");
        request.setParameter("form_class", "Rourke2017");
        request.setParameter("form_link", "formrourke2017p1.jsp");
        request.setParameter("demographic_no", "123");
        request.setParameter("formId", "7");
        request.setParameter("structuredEditor", "01234567-89ab-cdef-0123-456789abcdef");
        request.setParameter("submit", "save");
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            action = new Frm2Action();
        }
        controller = mockStatic(NativeFormController.class);
        controller.when(() -> NativeFormController.reject(eq(request), eq(response), any(Exception.class)))
                .thenCallRealMethod();
    }

    @AfterEach
    void closeController() {
        if (controller != null) controller.close();
    }

    private void savedPage(boolean appended) {
        request.setParameter("nextPage", "2");
        request.setParameter("appointmentNo", "21");
        controller.when(() -> NativeFormController.submit(request, response, actor))
                .thenReturn(new Saved(99, 123, "formrourke2017p2.jsp", false, appended, false, "21"));
    }

    private void savedExit() {
        request.setParameter("submit", "exit");
        controller.when(() -> NativeFormController.submit(request, response, actor))
                .thenReturn(new Saved(99, 123, "formrourke2017p1.jsp", true, true, false, ""));
    }

    private JsonNode receipt() throws IOException {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(request.getAttribute("saveSuccess")).isNull();
        return JSON.readTree(response.getContentAsByteArray());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReturnTheSameSavedPage_whenAppendingOrReplaying(boolean appended) throws IOException {
        request.addHeader(MANUAL, "1");
        savedPage(appended);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(receipt()).isEqualTo(JSON.createObjectNode().put("formId", 99).put("patient", 123)
                .put("action", "save").put("redirect", REDIRECT));
        if (appended) {
            logActionMock.verify(() -> LogAction.addLog("999998", LogConst.ADD, "Rourke2017", "99",
                    request.getRemoteAddr(), "123"));
        } else {
            logActionMock.verifyNoInteractions();
        }
    }

    private void legacyPost(String submit) {
        createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        request.removeParameter("structuredEditor");
        request.setParameter("submit", submit);
        request.setParameter("__rourke2017NotesVersion", "1");
        request.setParameter("p3_immunization", "one\nline");
        request.setParameter("p4_immunization", "");
    }

    @ParameterizedTest
    @CsvSource({"save,p3_immunization", "exit,p4_immunization", "autosaveAjax,__rourke2017NotesVersion"})
    void shouldRejectRepeatedLegacyNoteValuesBeforeReducingTheRequestToProperties(String submit, String name) {
        legacyPost(submit);
        request.addParameter(name, "duplicate");
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("saveSuccess")).isNull();
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "autosaveAjax"})
    void shouldSendBothLegacyNotesAndRejectMissingStorageWithoutASuccessReceipt(String submit) {
        legacyPost(submit);
        NativeFormController.LegacyWriter unavailable = props -> {
            assertThat(props).containsEntry("p3_immunization", "one\nline").containsEntry("p4_immunization", "")
                    .containsEntry("__rourke2017NotesVersion", "1").containsEntry("provider_no", "999998");
            throw new StorageUnavailable();
        };
        controller.when(() -> NativeFormController.checkLegacy(eq(request), eq(actor), any(FrmRourke2017Record.class)))
                .thenReturn(unavailable);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(request.getAttribute("nativeFormStorageUnavailable")).isEqualTo(true);
        assertThat(request.getAttribute("saveSuccess")).isNull();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldOmitTheRedirect_whenAcknowledgingSaveAndExit() throws IOException {
        request.addHeader(MANUAL, "1");
        savedExit();

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(receipt()).isEqualTo(JSON.createObjectNode().put("formId", 99).put("patient", 123)
                .put("action", "exit"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "true"})
    void shouldPreserveTheDocumentRedirect_withoutExplicitOptIn(String header) {
        if (header != null) request.addHeader(MANUAL, header);
        savedPage(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo(REDIRECT);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldPreserveTheClosePage_withoutExplicitOptIn() {
        savedExit();

        assertThat(action.execute()).isEqualTo("exit");
        assertThat(request.getAttribute("saveSuccess")).isEqualTo(true);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldLeaveTheExistingResponseAlone_whenAutosaveAlreadyWroteIt() throws IOException {
        request.addHeader(MANUAL, "1");
        request.addHeader("X-Native-Autosave", "1");
        String autosave = "{\"formId\":99,\"reopenRequired\":true}";
        controller.when(() -> NativeFormController.submit(request, response, actor)).thenAnswer(_ -> {
            response.getWriter().write(autosave);
            return new Saved(99, 123, "formrourke2017p1.jsp", false, true, true, "");
        });

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo(autosave);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    void shouldReturnConflictWithoutAReceipt_whenTheEditorIsStale() {
        request.addHeader(MANUAL, "1");
        controller.when(() -> NativeFormController.submit(request, response, actor))
                .thenThrow(new RehabSubmission.Stale());

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsByteArray()).isEmpty();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldPropagateDenialWithoutAReceipt_whenTheControllerDeniesAccess() {
        request.addHeader(MANUAL, "1");
        var denied = new SecurityException("Access denied");
        controller.when(() -> NativeFormController.submit(request, response, actor)).thenThrow(denied);

        assertThatThrownBy(action::execute).isSameAs(denied);
        assertThat(response.getContentAsByteArray()).isEmpty();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldWithholdTheReceipt_whenTheAuditFails() {
        request.addHeader(MANUAL, "1");
        savedPage(true);
        logActionMock.when(() -> LogAction.addLog("999998", LogConst.ADD, "Rourke2017", "99",
                request.getRemoteAddr(), "123")).thenThrow(new IllegalStateException("Audit unavailable"));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"0,123", "99,0"})
    void shouldRefuseAnIncompleteReceipt_whenTheCommittedIdentityIsUnavailable(int id, int patient) {
        request.addHeader(MANUAL, "1");
        controller.when(() -> NativeFormController.submit(request, response, actor))
                .thenReturn(new Saved(id, patient, "formrourke2017p1.jsp", false, false, false, ""));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldRefuseAnUnsafeRedirect_whenReturningAReceipt() {
        request.addHeader(MANUAL, "1");
        request.setContextPath("//invalid.example");
        savedPage(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }
}
