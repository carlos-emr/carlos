/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Verifies that {@link FrmController} blocks conflicting LabReq07/10 payment choices outright with
 * HTTP 422 on every submission path—including unrelated edits—until resolved to at most one option.
 */
@Tag("unit")
@Tag("form")
class FrmControllerLabCoverageUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @CsvSource({
            "LabReq07,psa,save",
            "LabReq07,psa,autosaveAjax",
            "LabReq10,psa,exit",
            "LabReq10,vitd,printall"
    })
    void shouldRefuseBeforePrintingOrSaving_whenTwoCoverageOptionsAreSubmitted(
            String edition, String test, String submit) throws Exception {
        var request = new MockHttpServletRequest("POST", "/form/formname");
        request.setParameter("form_class", edition);
        request.setParameter("demographic_no", "1");
        request.setParameter("formId", "7");
        request.setParameter("submit", submit);
        request.setParameter("aci", "FAKE unrelated clinical note edit");
        request.setParameter(test + "_insured", "on");
        request.setParameter(test + "_uninsured", "on");
        var response = new MockHttpServletResponse();
        var actor = mock(LoggedInInfo.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "w", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_form", "w", "1")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 1)).thenReturn(true);
        var formRecord = mock(FrmRecord.class);
        try (var servlet = mockStatic(CurrentRequest.class);
             var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory(edition)).thenReturn(formRecord))) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            assertThat(newController(FrmController.class).execute()).isEqualTo(PageSupport.NONE);
            assertThat(factory.constructed()).hasSize(1);
        }
        verifyNoInteractions(formRecord);
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getErrorMessage()).contains("coverage", "before saving or printing");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldAllowSave_whenConflictingCoverageIsResolvedToSingleOption() throws Exception {
        var request = new MockHttpServletRequest("POST", "/form/formname");
        request.setParameter("form_class", "LabReq10");
        request.setParameter("form_link", "formlabreq10.jsp");
        request.setParameter("demographic_no", "1");
        request.setParameter("formId", "7");
        request.setParameter("submit", "exit");
        request.setParameter("aci", "FAKE updated note");
        request.setParameter("psa_insured", "on");
        var response = new MockHttpServletResponse();
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "w", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_form", "w", "1")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 1)).thenReturn(true);
        var formRecord = mock(FrmRecord.class);
        when(formRecord.saveFormRecord(eq(actor), any(Properties.class))).thenReturn(8);
        when(formRecord.findActionValue("exit")).thenReturn("exit");
        when(formRecord.createActionURL("exit", "exit", "1", "8")).thenReturn("exit");
        try (var servlet = mockStatic(CurrentRequest.class);
             var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory("LabReq10")).thenReturn(formRecord))) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            assertThat(newController(FrmController.class).execute()).isEqualTo("exit");
            assertThat(factory.constructed()).hasSize(1);
        }
        verify(formRecord).saveFormRecord(eq(actor), any(Properties.class));
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void shouldKeep422Status_whenSendErrorThrowsIOException() throws Exception {
        var request = new MockHttpServletRequest("POST", "/form/formname");
        request.setParameter("form_class", "LabReq07");
        request.setParameter("demographic_no", "1");
        request.setParameter("formId", "7");
        request.setParameter("submit", "save");
        request.setParameter("psa_insured", "on");
        request.setParameter("psa_uninsured", "on");
        var response = org.mockito.Mockito.spy(new MockHttpServletResponse());
        org.mockito.Mockito.doThrow(new java.io.IOException("broken pipe"))
                .when(response).sendError(eq(422), org.mockito.ArgumentMatchers.anyString());
        var actor = mock(LoggedInInfo.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "w", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_form", "w", "1")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 1)).thenReturn(true);
        var formRecord = mock(FrmRecord.class);
        try (var servlet = mockStatic(CurrentRequest.class);
             var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory("LabReq07")).thenReturn(formRecord))) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            assertThat(newController(FrmController.class).execute()).isEqualTo(PageSupport.NONE);
            assertThat(factory.constructed()).hasSize(1);
        }
        assertThat(response.getStatus()).isEqualTo(422);
    }

    @Test
    void shouldLogUnsavedAndHandleSaveFormLetter_forNonRetiredForms() throws Exception {
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "w", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_form", "w", "1")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 1)).thenReturn(true);
        var formRecord = mock(FrmRecord.class);
        when(formRecord.saveFormRecord(eq(actor), any(Properties.class))).thenReturn(0);
        when(formRecord.findActionValue("exit")).thenReturn("exit");
        when(formRecord.createActionURL("exit", "exit", "1", "0")).thenReturn("exit");

        var zeroSaveReq = new MockHttpServletRequest("POST", "/form/formname");
        zeroSaveReq.setParameter("form_class", "LabReq10");
        zeroSaveReq.setParameter("demographic_no", "1");
        zeroSaveReq.setParameter("formId", "7");
        zeroSaveReq.setParameter("submit", "exit");
        var letterReq = new MockHttpServletRequest("POST", "/form/formname");
        letterReq.setParameter("form_class", "LabReq10");
        letterReq.setParameter("demographic_no", "1");
        letterReq.setParameter("formId", "7");
        letterReq.setParameter("submit", "saveFormLetter");

        try (var servlet = mockStatic(CurrentRequest.class);
             var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory("LabReq10")).thenReturn(formRecord))) {
            servlet.when(CurrentRequest::getRequest).thenReturn(zeroSaveReq);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(zeroSaveReq)).thenReturn(actor);
            assertThat(newController(FrmController.class).execute()).isEqualTo("failure");
            assertThat(zeroSaveReq.getAttribute("saveSuccess")).isEqualTo(Boolean.FALSE);

            servlet.when(CurrentRequest::getRequest).thenReturn(letterReq);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(letterReq)).thenReturn(actor);
            assertThat(newController(FrmController.class).execute()).isEqualTo("failure");
            assertThat(letterReq.getAttribute("saveSuccess")).isEqualTo(Boolean.FALSE);
            assertThat(factory.constructed()).hasSize(2);
        }
    }

    @Test
    void shouldRefuseMergedDbAndPostCoverageConflict_whenCLastVisitedTriggersMerge() throws Exception {
        var request = new MockHttpServletRequest("POST", "/form/formname");
        request.setParameter("form_class", "LabReq07");
        request.setParameter("demographic_no", "1");
        request.setParameter("formId", "7");
        request.setParameter("submit", "save");
        request.setParameter("c_lastVisited", "pg9");
        request.setParameter("psa_uninsured", "on");
        var response = new MockHttpServletResponse();
        var actor = mock(LoggedInInfo.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "w", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_form", "w", "1")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 1)).thenReturn(true);
        var saved = new Properties();
        saved.setProperty("psa_insured", "checked='checked'");
        var formRecord = mock(FrmRecord.class);
        when(formRecord.getFormRecord(actor, 1, 7)).thenReturn(saved);
        try (var servlet = mockStatic(CurrentRequest.class);
             var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory("LabReq07")).thenReturn(formRecord))) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            assertThat(newController(FrmController.class).execute()).isEqualTo(PageSupport.NONE);
            assertThat(factory.constructed()).hasSize(1);
        }
        verify(formRecord, org.mockito.Mockito.never()).saveFormRecord(any(), any(Properties.class));
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getErrorMessage()).contains("PSA", "before saving or printing");
    }

    @Test
    void shouldRefuseReadOnlyPrintAllAndUnreadableCoverageValue() throws Exception {
        var request = new MockHttpServletRequest("POST", "/form/formname");
        request.setParameter("form_class", "LabReq10");
        request.setParameter("demographic_no", "1");
        request.setParameter("formId", "7");
        request.setParameter("submit", "printAll");
        request.setParameter("vitd_insured", "2");
        var response = new MockHttpServletResponse();
        var actor = mock(LoggedInInfo.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "w", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_form", "r", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_form", "r", "1")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 1)).thenReturn(true);
        var formRecord = mock(FrmRecord.class);
        try (var servlet = mockStatic(CurrentRequest.class);
             var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory("LabReq10")).thenReturn(formRecord))) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            assertThat(newController(FrmController.class).execute()).isEqualTo(PageSupport.NONE);
            assertThat(factory.constructed()).hasSize(1);
        }
        verifyNoInteractions(formRecord);
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getErrorMessage()).contains("Vitamin D", "before saving or printing");
    }
}
