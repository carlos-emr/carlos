/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.form;

import java.util.Properties;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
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

@Tag("unit")
class Frm2ActionPostGuardUnitTest extends CarlosWebTestBase {
    private void prepare(String method, String submit) {
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123))).thenReturn(true);
        mockRequest.setMethod(method); addRequestParameter("submit", submit);
        addRequestParameter("form_class", "Rourke2017");
        addRequestParameter("demographic_no", "123"); addRequestParameter("formId", "7");
    }

    @ParameterizedTest
    @CsvSource({"GET,save", "HEAD,save", "PUT,save", "DELETE,save", "GET,autosaveAjax", "HEAD,autosaveAjax", "GET,saveFormLetter", "GET,printall", "GET,unknown"})
    void shouldRefuseWritesBeforeRecordConstructionAndIdentifierParsing(String method, String submit) {
        prepare(method, submit); addRequestParameter("demographic_no", "invalid"); addRequestParameter("formId", "invalid");
        try (var factory = mockConstruction(FrmRecordFactory.class)) {
            assertThat(new Frm2Action().execute()).isEqualTo("none");
            assertThat(mockResponse.getStatus()).isEqualTo(405); assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
            assertThat(factory.constructed()).isEmpty();
            verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), eq(null));
        }
    }

    @Test
    void shouldRefuseDefaultAndUpdateWritesWithoutAnExplicitSaveSubmit() {
        prepare("GET", ""); addRequestParameter("update", "true"); addRequestParameter("formId", "invalid");
        try (var factory = mockConstruction(FrmRecordFactory.class)) {
            assertThat(new Frm2Action().execute()).isEqualTo("none"); assertThat(factory.constructed()).isEmpty();
            assertThat(mockResponse.getStatus()).isEqualTo(405);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldRetainAuthorizationFailureBeforeMethodOrRecordHandling(String method) {
        prepare(method, "save"); addRequestParameter("formId", "invalid");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("w"), eq(null))).thenReturn(false);
        try (var factory = mockConstruction(FrmRecordFactory.class)) {
            assertThatThrownBy(() -> new Frm2Action().execute()).isInstanceOf(SecurityException.class);
            assertThat(mockResponse.getHeader("Allow")).isNull(); assertThat(factory.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRefuseWellFormedSaveWithoutConstructingItsRecord(String method) {
        prepare(method, "save"); addRequestParameter("weight", "5.5");
        try (var factory = mockConstruction(FrmRecordFactory.class)) {
            assertThat(new Frm2Action().execute()).isEqualTo("none"); assertThat(mockResponse.getStatus()).isEqualTo(405);
            assertThat(factory.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource({"GET,graph", "HEAD,graph", "GET,printAll", "HEAD,printAll", "GET,printAllJasperReport", "HEAD,printAllJasperReport"})
    void shouldPreserveReadOnlyGraphAndSavedRecordPrintBranches(String method, String submit) throws Exception {
        prepare(method, submit);
        FrmRecord formRecord = mock(FrmRecord.class);
        when(formRecord.getGraph(any(), eq(123), eq(7))).thenReturn(new Properties());
        when(formRecord.getFormRecord(any(), eq(123), eq(7))).thenReturn(new Properties());
        when(formRecord.findActionValue(submit)).thenReturn(submit);
        when(formRecord.createActionURL(submit, submit, "123", "7")).thenReturn(submit + "?formId=7");
        try (var _ = mockConstruction(FrmRecordFactory.class, (created, context) -> when(created.factory("Rourke2017")).thenReturn(formRecord))) {
            assertThat(new Frm2Action().execute()).isEqualTo(submit); assertThat(mockResponse.getStatus()).isEqualTo(200);
            verify(formRecord, never()).saveFormRecord(any(), any());
            verify(formRecord, never()).saveFormRecord(any(Properties.class));
            if (submit.equals("graph")) verify(formRecord).getGraph(any(), eq(123), eq(7));
            else verify(formRecord).getFormRecord(any(), eq(123), eq(7));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "autosaveAjax", "exit"})
    void shouldReturnConflictWithoutSuccessOrAudit_whenTheLegacyWriterRefusesAStaleSave(String submit)
            throws Exception {
        prepare("POST", submit);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        var formRecord = mock(FrmRecord.class);
        when(formRecord.saveFormRecord(eq(mockLoggedInInfo), any(Properties.class))).thenThrow(new RehabSubmission.Stale());
        try (var audit = mockStatic(LogAction.class);
             var _ = mockConstruction(FrmRecordFactory.class,
                     (factory, _) -> when(factory.factory("Rourke2017")).thenReturn(formRecord))) {
            assertThat(new Frm2Action().execute()).isEqualTo("none");
            verify(formRecord).saveFormRecord(eq(mockLoggedInInfo), any(Properties.class));
            assertThat(mockResponse.getStatus()).isEqualTo(409);
            assertThat(mockResponse.getRedirectedUrl()).isNull();
            assertThat(mockResponse.getContentAsByteArray()).isEmpty();
            assertThat(mockRequest.getAttribute("saveSuccess")).isNull();
            audit.verifyNoInteractions();
        }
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
                     (factory, _) -> when(factory.factory("Rourke2017")).thenReturn(formRecord))) {
            assertThat(new Frm2Action().execute()).isNull();
            assertThat(mockResponse.getContentAsString()).contains(
                    "\"newNewUrl\":\"?formname=Rourke2017&demographic_no=123&appointmentNo=21&formId=99\"");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "autosaveAjax", "update"})
    void shouldPreserveAuthorizedNativePostSavingAndItsResponse(String operation) throws Exception {
        String submit = operation.equals("update") ? "save" : operation;
        prepare("POST", submit); mockRequest.setContextPath("/carlos");
        if (operation.equals("update")) addRequestParameter("update", "true");
        addRequestParameter("weight", "5.5"); addRequestParameter("form_link", "formrourke2017p1.jsp");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        FrmRecord formRecord = mock(FrmRecord.class); when(formRecord.saveFormRecord(any(), any())).thenReturn(99);
        when(formRecord.findActionValue(submit)).thenReturn("save");
        when(formRecord.createActionURL("save", "save", "123", "99")).thenReturn("save?demographic_no=123&formId=99");
        try (var _ = mockStatic(LogAction.class);
             var _ = mockConstruction(FrmRecordFactory.class, (created, context) -> when(created.factory("Rourke2017")).thenReturn(formRecord))) {
            assertThat(new Frm2Action().execute()).isNull();
            ArgumentCaptor<Properties> saved = ArgumentCaptor.forClass(Properties.class); verify(formRecord).saveFormRecord(eq(mockLoggedInInfo), saved.capture());
            assertThat(saved.getValue().getProperty("weight")).isEqualTo("5.5");
            assertThat(saved.getValue().getProperty("provider_no")).isEqualTo("999998");
            if (operation.equals("autosaveAjax")) assertThat(mockResponse.getContentAsString()).contains("\"success\":true", "99");
            else assertThat(mockResponse.getRedirectedUrl()).contains("/form/forwardname?", "formId=99");
        }
    }
}
