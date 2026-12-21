/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.Callable;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionProxyFactory;
import org.apache.struts2.dispatcher.Dispatcher;
import org.apache.struts2.dispatcher.HttpParameters;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.GenericWebApplicationContext;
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
        expectRefusal("Rourke2017", new RehabSubmission.Stale());
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(mockResponse.getHeader("X-Native-Reopen")).isEqualTo("1");
        assertThat(mockRequest.getAttribute("nativeFormStorageUnavailable")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"Rourke2017,save,7", "Rourke2017,autosaveAjax,0", "Rourke2017,exit,-1",
                "Rourke2020,save,-1", "Rourke2020,autosaveAjax,7", "Rourke2020,exit,0"})
    void shouldShowStorageAdviceWithoutSuccessOrAudit_whenLegacyTablesAreUnavailable(
            String formClass, String submit, String source) throws Exception {
        prepare("POST", submit);
        addRequestParameter("form_class", formClass);
        addRequestParameter("formId", source);
        expectRefusal(formClass, new StorageUnavailable());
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
            assertThat(new Frm2Action().execute()).isEqualTo("none");
            verify(formRecord).saveFormRecord(eq(mockLoggedInInfo), any(Properties.class));
            assertThat(mockResponse.getRedirectedUrl()).isNull();
            assertThat(mockResponse.getContentAsByteArray()).isEmpty();
            assertThat(mockRequest.getAttribute("saveSuccess")).isNull();
            audit.verifyNoInteractions();
        }
    }

    private String executeLegacyManual(String formClass, FrmRecord formRecord, Callable<String> dispatch) throws Exception {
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

    /** Load the application's real form/formname mapping and execute its result. */
    private String dispatchForm() throws Exception {
        var servlet = mockRequest.getServletContext();
        var thread = Thread.currentThread();
        var previous = thread.getContextClassLoader();
        var config = Path.of("src/main/webapp/WEB-INF/classes").toUri().toURL();
        var root = WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE;
        var original = servlet.getAttribute(root);
        try (var loader = new URLClassLoader(new URL[]{config}, previous);
             var spring = new GenericWebApplicationContext()) {
            spring.refresh();
            servlet.setAttribute(root, spring);
            thread.setContextClassLoader(loader);
            var dispatcher = new Dispatcher(servlet, Map.of(
                    "config", "struts-default.xml,struts-plugin.xml,struts.xml"));
            try {
                dispatcher.init();
                var container = dispatcher.getContainer();
                var context = ActionContext.of(new HashMap<String, Object>())
                        .withContainer(container).withServletContext(servlet)
                        .withServletRequest(mockRequest).withServletResponse(mockResponse)
                        .withSession(ActionContext.getContext().getSession())
                        .withParameters(HttpParameters.create(requestParameters).build());
                context.bind();
                return container.getInstance(ActionProxyFactory.class).createActionProxy(
                        "/", "form/formname", null, context.getContextMap(), true, true).execute();
            } finally {
                dispatcher.cleanup();
                Dispatcher.clearInstance();
            }
        } finally {
            thread.setContextClassLoader(previous);
            servlet.setAttribute(root, original);
            setUpActionContext();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "exit"})
    void shouldPreserveDocumentNavigationForOtherLegacyForms_whenSentTheManualHeader(String submit)
            throws Exception {
        prepare("POST", submit);
        mockRequest.setContextPath("/carlos");
        mockRequest.setRequestURI("/carlos/form/formname");
        var formRecord = mock(FrmRourke2009Record.class);
        when(formRecord.findActionValue(anyString())).thenCallRealMethod();
        when(formRecord.createActionURL(anyString(), anyString(), anyString(), anyString())).thenCallRealMethod();
        String result = executeLegacyManual("Rourke2009", formRecord, this::dispatchForm);
        if ("exit".equals(submit)) {
            assertThat(result).isEqualTo("exit");
            assertThat(mockRequest.getAttribute("saveSuccess")).isEqualTo(Boolean.TRUE);
            assertThat(mockResponse.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/encounter/close.jsp");
            assertThat(mockResponse.getRedirectedUrl()).isNull();
            assertThat(mockResponse.getStatus()).isEqualTo(200);
        } else {
            assertThat(result).isNull();
            assertThat(mockResponse.getStatus()).isEqualTo(302);
            assertThat(mockResponse.getRedirectedUrl()).isEqualTo(
                    "/carlos/form/forwardname?form_link=formrourke2009complete.jsp&demographic_no=123&formId=99&saved=true");
        }
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"Rourke2017,save,false", "Rourke2020,save,false", "Rourke2017,exit,false",
            "Rourke2020,exit,false", "Rourke2017,save,true"})
    void shouldReturnTheCommittedRevisionWithoutReplacingTheEditor_whenManualReceiptRequested(
            String formClass, String submit, boolean update) throws Exception {
        prepare("POST", submit);
        mockRequest.setContextPath("/carlos");
        addRequestParameter("appointmentNo", "21");
        if (update) addRequestParameter("update", "true");
        var formRecord = mock(FrmRecord.class);
        when(formRecord.findActionValue(submit)).thenReturn(submit);
        String url = submit.equals("save") ? "save?demographic_no=123&formId=99" : "exit";
        when(formRecord.createActionURL(submit, submit, "123", "99")).thenReturn(url);
        assertThat(executeLegacyManual(formClass, formRecord, () -> new Frm2Action().execute())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(mockResponse.getRedirectedUrl()).isNull();
        assertThat(mockResponse.getContentType()).startsWith("application/json");
        var receipt = new ObjectMapper().readTree(mockResponse.getContentAsByteArray());
        assertThat(receipt.path("formId").intValue()).isEqualTo(99);
        assertThat(receipt.path("patient").intValue()).isEqualTo(123);
        assertThat(receipt.path("action").asText()).isEqualTo(submit);
        if ("exit".equals(submit)) {
            assertThat(receipt.has("redirect")).isFalse();
        } else {
            assertThat(receipt.path("redirect").asText()).isEqualTo("/carlos/form/forwardname?form_link=form"
                    + formClass.toLowerCase(java.util.Locale.ROOT) + "complete.jsp&demographic_no=123&formId=99&saved=true");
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
