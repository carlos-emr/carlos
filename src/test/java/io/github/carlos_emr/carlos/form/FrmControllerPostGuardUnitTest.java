/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import java.util.Properties;
import java.util.concurrent.Callable;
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
    private void prepare(String method, String submit) {
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123))).thenReturn(true);
        mockRequest.setMethod(method); addRequestParameter("submit", submit);
        addRequestParameter("form_class", "AnnualV2");
        addRequestParameter("demographic_no", "123"); addRequestParameter("formId", "7");
    }

    @ParameterizedTest
    @CsvSource({"GET,save", "HEAD,save", "PUT,save", "DELETE,save", "GET,autosaveAjax", "HEAD,autosaveAjax", "GET,saveFormLetter", "GET,printall", "GET,unknown"})
    void shouldRefuseWritesBeforeRecordConstructionAndIdentifierParsing(String method, String submit) throws Exception {
        prepare(method, submit); addRequestParameter("demographic_no", "invalid"); addRequestParameter("formId", "invalid");
        try (var factory = mockConstruction(FrmRecordFactory.class)) {
            assertThat(newController(FrmController.class).execute(mockRequest, mockResponse)).isEqualTo("none");
            assertThat(mockResponse.getStatus()).isEqualTo(405); assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
            assertThat(factory.constructed()).isEmpty();
            verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), eq(null));
        }
    }

    @Test
    void shouldRefuseDefaultAndUpdateWritesWithoutAnExplicitSaveSubmit() throws Exception {
        prepare("GET", ""); addRequestParameter("update", "true"); addRequestParameter("formId", "invalid");
        try (var factory = mockConstruction(FrmRecordFactory.class)) {
            assertThat(newController(FrmController.class).execute(mockRequest, mockResponse)).isEqualTo("none"); assertThat(factory.constructed()).isEmpty();
            assertThat(mockResponse.getStatus()).isEqualTo(405);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldRetainAuthorizationFailureBeforeMethodOrRecordHandling(String method) {
        prepare(method, "save"); addRequestParameter("formId", "invalid");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), eq(null))).thenReturn(false);
        try (var factory = mockConstruction(FrmRecordFactory.class)) {
            assertThatThrownBy(() -> newController(FrmController.class).execute(mockRequest, mockResponse)).isInstanceOf(SecurityException.class);
            assertThat(mockResponse.getHeader("Allow")).isNull(); assertThat(factory.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRefuseWellFormedSaveWithoutConstructingItsRecord(String method) throws Exception {
        prepare(method, "save"); addRequestParameter("weight", "5.5");
        try (var factory = mockConstruction(FrmRecordFactory.class)) {
            assertThat(newController(FrmController.class).execute(mockRequest, mockResponse)).isEqualTo("none"); assertThat(mockResponse.getStatus()).isEqualTo(405);
            assertThat(factory.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource({"GET,graph", "HEAD,graph", "POST,graph", "GET,printAll", "HEAD,printAll", "POST,printAll",
            "GET,printAllJasperReport", "HEAD,printAllJasperReport", "POST,printAllJasperReport"})
    void shouldForwardToPrintRefusalWithoutLoadingOrSavingRecords(String method, String submit) {
        prepare(method, submit);
        FrmRecord formRecord = mock(FrmRecord.class);
        try (var _ = mockConstruction(FrmRecordFactory.class,
                (created, context) -> when(created.factory("AnnualV2")).thenReturn(formRecord))) {
            assertThat(newController(FrmController.class).execute(mockRequest, mockResponse)).isEqualTo(submit);
            verifyNoInteractions(formRecord);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "autosaveAjax", "exit"})
    void shouldReturnConflictWithoutSuccessOrAudit_whenTheLegacyWriterRefusesAStaleSave(String submit)
            throws Exception {
        prepare("POST", submit);
        expectRefusal("AnnualV2", new StaleFormRevisionException());
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(mockResponse.getHeader("X-Native-Reopen")).isEqualTo("1");
        assertThat(mockRequest.getAttribute("nativeFormStorageUnavailable")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"AnnualV2,save,7", "AnnualV2,autosaveAjax,0", "AnnualV2,exit,-1",
                "MMSE,save,-1", "MMSE,autosaveAjax,7", "MMSE,exit,0"})
    void shouldShowStorageAdviceWithoutSuccessOrAudit_whenLegacyTablesAreUnavailable(
            String formClass, String submit, String source) throws Exception {
        prepare("POST", submit);
        addRequestParameter("form_class", formClass);
        addRequestParameter("formId", source);
        expectRefusal(formClass, new FormStorageUnavailableException());
        assertThat(mockResponse.getStatus()).isEqualTo(503);
        assertThat(mockResponse.getHeader("X-Native-Reopen")).isNull();
        assertThat(mockRequest.getAttribute("nativeFormStorageUnavailable")).isEqualTo(Boolean.TRUE);
    }

    private void expectRefusal(String formClass, RuntimeException failure) throws Exception {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        var formRecord = mock(FrmRecord.class);
        when(formRecord.saveFormRecord(eq(mockLoggedInInfo), any(Properties.class))).thenThrow(failure);
        try (var audit = mockStatic(LogAction.class);
             var _ = mockConstruction(FrmRecordFactory.class,
                     (factory, _) -> when(factory.factory(formClass)).thenReturn(formRecord))) {
            assertThat(newController(FrmController.class).execute(mockRequest, mockResponse)).isEqualTo("none");
            verify(formRecord).saveFormRecord(eq(mockLoggedInInfo), any(Properties.class));
            assertThat(mockResponse.getRedirectedUrl()).isNull();
            assertThat(mockResponse.getContentAsByteArray()).isEmpty();
            assertThat(mockRequest.getAttribute("saveSuccess")).isNull();
            audit.verifyNoInteractions();
        }
    }

    private String executeLegacySave(String formClass, FrmRecord formRecord, Callable<String> dispatch) throws Exception {
        mockRequest.addHeader("X-Native-Manual", "1");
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
        try (var pages = PageServletFixture.with(FrmController.class, () -> newController(FrmController.class))) {
            mockResponse = pages.send(mockRequest);
            return mockResponse.getForwardedUrl();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"printall", "printLabReq"})
    void shouldSaveOnceBeforeRefusingOldLabPrintCommands(String submit) throws Exception {
        prepare("POST", submit);
        mockRequest.setContextPath("/carlos");
        mockRequest.setRequestURI("/carlos/form/formname");
        mockRequest.setServletPath("/form/formname");
        var formRecord = mock(FrmLabReqRecord.class);
        when(formRecord.findActionValue(anyString())).thenCallRealMethod();
        when(formRecord.createActionURL(anyString(), anyString(), anyString(), anyString())).thenCallRealMethod();

        assertThat(executeLegacySave("LabReq", formRecord, this::dispatchForm)).isEqualTo("/form/createpdf");
        assertThat(mockRequest.getAttribute("saveSuccess")).isEqualTo(Boolean.TRUE);
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "exit"})
    void shouldPreserveDocumentNavigationForLegacyForms_whenSentTheManualHeader(String submit)
            throws Exception {
        prepare("POST", submit);
        mockRequest.setContextPath("/carlos");
        mockRequest.setRequestURI("/carlos/form/formname");
        mockRequest.setServletPath("/form/formname");
        var formRecord = mock(FrmCounsellorAssessmentRecord.class);
        when(formRecord.findActionValue(anyString())).thenCallRealMethod();
        when(formRecord.createActionURL(anyString(), anyString(), anyString(), anyString())).thenCallRealMethod();
        String page = executeLegacySave("CounsellorAssessment", formRecord, this::dispatchForm);
        if ("exit".equals(submit)) {
            assertThat(page).isEqualTo("/WEB-INF/jsp/encounter/close.jsp");
            assertThat(mockRequest.getAttribute("saveSuccess")).isEqualTo(Boolean.TRUE);
            assertThat(mockResponse.getRedirectedUrl()).isNull();
            assertThat(mockResponse.getStatus()).isEqualTo(200);
        } else {
            assertThat(page).isNull();
            assertThat(mockResponse.getStatus()).isEqualTo(302);
            assertThat(mockResponse.getRedirectedUrl()).isEqualTo(
                    "/carlos/form/forwardname?form_link=formcounsellorassessmentcomplete.jsp&demographic_no=123&formId=99&saved=true");
        }
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldCarryTheAppointmentInTheAutosaveReopenUrl() throws Exception {
        prepare("POST", "autosaveAjax");
        addRequestParameter("appointmentNo", "21");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        var formRecord = mock(FrmRecord.class);
        when(formRecord.saveFormRecord(eq(mockLoggedInInfo), any(Properties.class))).thenReturn(99);
        try (var _ = mockStatic(LogAction.class);
             var _ = mockConstruction(FrmRecordFactory.class,
                     (factory, _) -> when(factory.factory("AnnualV2")).thenReturn(formRecord))) {
            assertThat(newController(FrmController.class).execute(mockRequest, mockResponse)).isNull();
            assertThat(mockResponse.getContentAsString()).contains(
                    "\"newNewUrl\":\"?formname=AnnualV2&demographic_no=123&appointmentNo=21&formId=99\"");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "autosaveAjax", "update"})
    void shouldPreserveAuthorizedNativePostSavingAndItsResponse(String operation) throws Exception {
        String submit = operation.equals("update") ? "save" : operation;
        prepare("POST", submit); mockRequest.setContextPath("/carlos");
        if (operation.equals("update")) addRequestParameter("update", "true");
        addRequestParameter("weight", "5.5"); addRequestParameter("form_link", "formannualV2.jsp");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        FrmRecord formRecord = mock(FrmRecord.class); when(formRecord.saveFormRecord(any(), any())).thenReturn(99);
        when(formRecord.findActionValue(submit)).thenReturn("save");
        when(formRecord.createActionURL("save", "save", "123", "99")).thenReturn("save?demographic_no=123&formId=99");
        try (var _ = mockStatic(LogAction.class);
             var _ = mockConstruction(FrmRecordFactory.class, (created, context) -> when(created.factory("AnnualV2")).thenReturn(formRecord))) {
            assertThat(newController(FrmController.class).execute(mockRequest, mockResponse)).isNull();
            ArgumentCaptor<Properties> saved = ArgumentCaptor.forClass(Properties.class); verify(formRecord).saveFormRecord(eq(mockLoggedInInfo), saved.capture());
            assertThat(saved.getValue().getProperty("weight")).isEqualTo("5.5");
            assertThat(saved.getValue().getProperty("provider_no")).isEqualTo("999998");
            if (operation.equals("autosaveAjax")) assertThat(mockResponse.getContentAsString()).contains("\"success\":true", "99");
            else assertThat(mockResponse.getRedirectedUrl()).contains("/form/forwardname?", "formId=99");
        }
    }
}
