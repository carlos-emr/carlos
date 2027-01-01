/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import java.util.Properties;
import java.util.concurrent.Callable;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class FrmControllerPostGuardUnitTest extends CarlosWebTestBase {
    private void prepare(String method, String path) {
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull())).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), isNull())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123))).thenReturn(true);
        mockRequest.setMethod(method);
        mockRequest.setContextPath("/carlos");
        mockRequest.setServletPath(path);
        mockRequest.setRequestURI("/carlos" + path);
        addRequestParameter("form_class", "AnnualV2");
        addRequestParameter("demographic_no", "123");
        addRequestParameter("formId", "7");
    }

    private String pathFor(String operation) {
        return switch (operation) {
            case "save" -> "/form/SaveForm";
            case "exit" -> "/form/SaveFormAndClose";
            case "print", "printall", "printLabReq", "printAll", "printAllJasperReport", "graph" -> "/form/SaveFormAndPrint";
            case "autosave", "autosaveAjax" -> "/form/AutosaveForm";
            default -> throw new IllegalArgumentException(operation);
        };
    }

    private String invoke(FrmController controller, String operation) {
        return switch (operation) {
            case "save" -> controller.saveForm(mockRequest, mockResponse);
            case "exit" -> controller.saveFormAndClose(mockRequest, mockResponse);
            case "print", "printall", "printLabReq", "printAll", "printAllJasperReport", "graph" ->
                    controller.saveFormAndPrint(mockRequest, mockResponse);
            case "autosave", "autosaveAjax" -> controller.autosaveForm(mockRequest, mockResponse);
            default -> throw new IllegalArgumentException(operation);
        };
    }

    @ParameterizedTest
    @CsvSource({
            "GET,/form/SaveForm", "HEAD,/form/SaveForm", "PUT,/form/SaveForm", "DELETE,/form/SaveForm",
            "GET,/form/SaveFormAndClose", "HEAD,/form/SaveFormAndClose",
            "GET,/form/SaveFormAndPrint", "HEAD,/form/SaveFormAndPrint",
            "GET,/form/AutosaveForm", "HEAD,/form/AutosaveForm"
    })
    void shouldRefuseWritesBeforeRecordConstructionAndIdentifierParsing(String method, String path) throws Exception {
        prepare(method, path);
        addRequestParameter("demographic_no", "invalid");
        addRequestParameter("formId", "invalid");
        try (var pages = PageServletFixture.with(mockSecurityInfoManager, FrmController.class,
                     () -> newController(FrmController.class));
             var factory = mockConstruction(FrmRecordFactory.class)) {
            mockResponse = pages.send(mockRequest);
            assertThat(mockResponse.getStatus()).isEqualTo(405);
            assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
            assertThat(factory.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveForm", "saveFormAndClose", "autosaveForm"})
    void shouldRetainAuthorizationFailureBeforeMethodOrRecordHandling(String handler) {
        prepare("POST", "/form/SaveForm");
        addRequestParameter("formId", "invalid");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), isNull())).thenReturn(false);
        var controller = newController(FrmController.class);
        try (var factory = mockConstruction(FrmRecordFactory.class)) {
            assertThatThrownBy(() -> DeclaredRights.check(controller, handler, mockSecurityInfoManager, mockRequest))
                    .isInstanceOf(SecurityException.class);
            assertThat(mockResponse.getHeader("Allow")).isNull();
            assertThat(factory.constructed()).isEmpty();
        }
    }

    @Test
    void shouldRetainReadAuthorizationFailureForSaveFormAndPrintBeforeRecordHandling() {
        prepare("POST", "/form/SaveFormAndPrint");
        addRequestParameter("formId", "invalid");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull())).thenReturn(false);
        var controller = newController(FrmController.class);
        try (var factory = mockConstruction(FrmRecordFactory.class)) {
            assertThatThrownBy(() -> DeclaredRights.check(controller, "saveFormAndPrint", mockSecurityInfoManager, mockRequest))
                    .isInstanceOf(SecurityException.class);
            assertThat(mockResponse.getHeader("Allow")).isNull();
            assertThat(factory.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"graph", "printAll", "printAllJasperReport"})
    void shouldForwardToPrintRefusalWithoutLoadingOrSavingRecords(String submit) {
        prepare("POST", "/form/SaveFormAndPrint");
        addRequestParameter("submit", submit);
        FrmRecord formRecord = mock(FrmRecord.class);
        try (var _ = mockConstruction(FrmRecordFactory.class,
                (created, context) -> when(created.factory("AnnualV2")).thenReturn(formRecord))) {
            assertThat(newController(FrmController.class).saveFormAndPrint(mockRequest, mockResponse))
                    .isEqualTo("forward:/form/createpdf");
            verifyNoInteractions(formRecord);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "autosave", "exit"})
    void shouldReturnConflictWithoutSuccessOrAudit_whenTheLegacyWriterRefusesAStaleSave(String operation)
            throws Exception {
        prepare("POST", pathFor(operation));
        expectRefusal("AnnualV2", operation, new StaleFormRevisionException());
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(mockResponse.getHeader("X-Native-Reopen")).isEqualTo("1");
        assertThat(mockRequest.getAttribute("nativeFormStorageUnavailable")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"AnnualV2,save,7", "AnnualV2,autosave,0", "AnnualV2,exit,-1",
                "MMSE,save,-1", "MMSE,autosave,7", "MMSE,exit,0"})
    void shouldShowStorageAdviceWithoutSuccessOrAudit_whenLegacyTablesAreUnavailable(
            String formClass, String operation, String source) throws Exception {
        prepare("POST", pathFor(operation));
        addRequestParameter("form_class", formClass);
        addRequestParameter("formId", source);
        expectRefusal(formClass, operation, new FormStorageUnavailableException());
        assertThat(mockResponse.getStatus()).isEqualTo(503);
        assertThat(mockResponse.getHeader("X-Native-Reopen")).isNull();
        assertThat(mockRequest.getAttribute("nativeFormStorageUnavailable")).isEqualTo(Boolean.TRUE);
    }

    private void expectRefusal(String formClass, String operation, RuntimeException failure) throws Exception {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        var formRecord = mock(FrmRecord.class);
        when(formRecord.saveFormRecord(eq(mockLoggedInInfo), any(Properties.class))).thenThrow(failure);
        try (var audit = mockStatic(LogAction.class);
             var _ = mockConstruction(FrmRecordFactory.class,
                     (factory, _) -> when(factory.factory(formClass)).thenReturn(formRecord))) {
            assertThat(invoke(newController(FrmController.class), operation)).isNull();
            verify(formRecord).saveFormRecord(eq(mockLoggedInInfo), any(Properties.class));
            assertThat(mockResponse.getRedirectedUrl()).isNull();
            assertThat(mockResponse.getContentAsByteArray()).isEmpty();
            assertThat(mockRequest.getAttribute("saveSuccess")).isNull();
            audit.verifyNoInteractions();
        }
    }

    private String executeLegacySave(String formClass, FrmRecord formRecord, boolean manualHeader,
                                     Callable<String> dispatch) throws Exception {
        if (manualHeader) {
            mockRequest.addHeader("X-Native-Manual", "1");
        }
        addRequestParameter("form_class", formClass);
        addRequestParameter("form_link", "form" + formClass.toLowerCase(java.util.Locale.ROOT) + "complete.jsp");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(formRecord.saveFormRecord(eq(mockLoggedInInfo), any(Properties.class))).thenReturn(99);
        try (var _ = mockStatic(LogAction.class);
             var _ = mockConstruction(FrmRecordFactory.class,
                     (factory, _) -> when(factory.factory(formClass)).thenReturn(formRecord))) {
            String result = dispatch.call();
            verify(formRecord).saveFormRecord(eq(mockLoggedInInfo), any(Properties.class));
            return result;
        }
    }

    /** The page servlet calls the action and follows its outcome. */
    private String dispatchForm() throws Exception {
        try (var pages = PageServletFixture.with(mockSecurityInfoManager, FrmController.class,
                () -> newController(FrmController.class))) {
            mockResponse = pages.send(mockRequest);
            return mockResponse.getForwardedUrl();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"printall", "printLabReq", ""})
    void shouldSaveOnceBeforeRefusingOldLabPrintCommands(String submit) throws Exception {
        prepare("POST", "/form/SaveFormAndPrint");
        if (!submit.isEmpty()) {
            addRequestParameter("submit", submit);
        }
        var formRecord = mock(FrmLabReqRecord.class);
        when(formRecord.findActionValue(anyString())).thenCallRealMethod();
        when(formRecord.createActionURL(anyString(), anyString(), anyString(), anyString())).thenCallRealMethod();

        assertThat(executeLegacySave("LabReq", formRecord, true, this::dispatchForm)).isEqualTo("/form/createpdf");
        assertThat(mockRequest.getAttribute("saveSuccess")).isEqualTo(Boolean.TRUE);
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "exit"})
    void shouldReturnJsonReceiptForLegacyForms_whenSentTheManualHeader(String operation) throws Exception {
        prepare("POST", pathFor(operation));
        var formRecord = mock(FrmCounsellorAssessmentRecord.class);
        when(formRecord.findActionValue(anyString())).thenCallRealMethod();
        when(formRecord.createActionURL(anyString(), anyString(), anyString(), anyString())).thenCallRealMethod();
        String page = executeLegacySave("CounsellorAssessment", formRecord, true, this::dispatchForm);
        assertThat(page).isNull();
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(mockResponse.getContentType()).startsWith("application/json");
        if ("exit".equals(operation)) {
            assertThat(mockResponse.getContentAsString()).isEqualTo(
                    "{\"formId\":99,\"patient\":123,\"action\":\"exit\"}");
            assertThat(mockResponse.getContentAsString()).doesNotContain("redirect");
        } else {
            assertThat(mockResponse.getContentAsString()).isEqualTo(
                    "{\"formId\":99,\"patient\":123,\"action\":\"save\",\"redirect\":"
                            + "\"/carlos/form/FormSaved?form_link=formcounsellorassessmentcomplete.jsp"
                            + "&demographic_no=123&formId=99\"}");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "exit"})
    void shouldPreserveDocumentNavigationForLegacyForms_withoutManualHeader(String operation) throws Exception {
        prepare("POST", pathFor(operation));
        var formRecord = mock(FrmCounsellorAssessmentRecord.class);
        when(formRecord.findActionValue(anyString())).thenCallRealMethod();
        when(formRecord.createActionURL(anyString(), anyString(), anyString(), anyString())).thenCallRealMethod();
        String page = executeLegacySave("CounsellorAssessment", formRecord, false, this::dispatchForm);
        if ("exit".equals(operation)) {
            assertThat(page).isEqualTo("/WEB-INF/jsp/encounter/close.jsp");
            assertThat(mockRequest.getAttribute("saveSuccess")).isEqualTo(Boolean.TRUE);
            assertThat(mockResponse.getRedirectedUrl()).isNull();
            assertThat(mockResponse.getStatus()).isEqualTo(200);
        } else {
            assertThat(page).isNull();
            assertThat(mockResponse.getStatus()).isEqualTo(302);
            assertThat(mockResponse.getRedirectedUrl()).isEqualTo(
                    "/carlos/form/FormSaved?form_link=formcounsellorassessmentcomplete.jsp&demographic_no=123&formId=99");
        }
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldCarryTheAppointmentInTheAutosaveReopenUrl() throws Exception {
        prepare("POST", "/form/AutosaveForm");
        addRequestParameter("appointmentNo", "21");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        var formRecord = mock(FrmRecord.class);
        when(formRecord.saveFormRecord(eq(mockLoggedInInfo), any(Properties.class))).thenReturn(99);
        try (var _ = mockStatic(LogAction.class);
             var _ = mockConstruction(FrmRecordFactory.class,
                     (factory, _) -> when(factory.factory("AnnualV2")).thenReturn(formRecord))) {
            assertThat(newController(FrmController.class).autosaveForm(mockRequest, mockResponse)).isNull();
            assertThat(mockResponse.getContentAsString()).contains(
                    "\"newNewUrl\":\"?formname=AnnualV2&demographic_no=123&appointmentNo=21&formId=99\"");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "autosave"})
    void shouldPreserveAuthorizedNativePostSavingAndItsResponse(String operation) throws Exception {
        prepare("POST", pathFor(operation));
        addRequestParameter("weight", "5.5");
        addRequestParameter("form_link", "formannualV2.jsp");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        FrmRecord formRecord = mock(FrmRecord.class);
        when(formRecord.saveFormRecord(any(), any())).thenReturn(99);
        when(formRecord.findActionValue("save")).thenReturn("save");
        when(formRecord.createActionURL("save", "save", "123", "99")).thenReturn("save?demographic_no=123&formId=99");
        try (var _ = mockStatic(LogAction.class);
             var _ = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory("AnnualV2")).thenReturn(formRecord))) {
            assertThat(invoke(newController(FrmController.class), operation)).isNull();
            ArgumentCaptor<Properties> saved = ArgumentCaptor.forClass(Properties.class);
            verify(formRecord).saveFormRecord(eq(mockLoggedInInfo), saved.capture());
            assertThat(saved.getValue().getProperty("weight")).isEqualTo("5.5");
            assertThat(saved.getValue().getProperty("provider_no")).isEqualTo("999998");
            if (operation.equals("autosave")) {
                assertThat(mockResponse.getContentAsString()).contains("\"success\":true", "99");
            } else {
                assertThat(mockResponse.getRedirectedUrl())
                        .contains("/form/FormSaved?", "formId=99")
                        .doesNotContain("saved=true");
            }
        }
    }

    @Test
    void shouldAllowReadOnlyFormUserOnPrintAll_andRefuseSavingPrint() throws Exception {
        prepare("POST", "/form/SaveFormAndPrint");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull())).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), eq("123"))).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), isNull())).thenReturn(false);
        addRequestParameter("submit", "printAll");
        var formRecord = mock(FrmRecord.class);
        try (var _ = mockConstruction(FrmRecordFactory.class,
                (factory, _) -> when(factory.factory("AnnualV2")).thenReturn(formRecord))) {
            assertThat(dispatchForm()).isEqualTo("/form/createpdf");
            verify(formRecord, never()).saveFormRecord(any(), any());
        }

        prepare("POST", "/form/SaveFormAndPrint");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull())).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), isNull())).thenReturn(false);
        addRequestParameter("submit", "printall");
        assertThatThrownBy(() -> newController(FrmController.class).saveFormAndPrint(mockRequest, mockResponse))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_form");
    }

    @Test
    void shouldReturnBadRequest_whenMultiPageSaveOmitsFormId() throws Exception {
        prepare("POST", "/form/SaveForm");
        mockRequest.removeParameter("formId");
        addRequestParameter("c_lastVisited", "pg1");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), eq("123"))).thenReturn(true);
        var formRecord = mock(FrmRecord.class);
        try (var _ = mockConstruction(FrmRecordFactory.class,
                (factory, _) -> when(factory.factory("AnnualV2")).thenReturn(formRecord))) {
            assertThat(newController(FrmController.class).saveForm(mockRequest, mockResponse)).isNull();
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            verify(formRecord, never()).getFormRecord(any(), anyInt(), anyInt());
            verify(formRecord, never()).saveFormRecord(any(), any());
        }
    }
}
