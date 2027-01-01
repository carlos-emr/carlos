/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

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
        var request = new MockHttpServletRequest("POST", pathFor(submit));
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
        try (var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory(edition)).thenReturn(formRecord))) {
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            assertThat(dispatch(newController(FrmController.class), submit, request, response)).isNull();
            assertThat(factory.constructed()).hasSize(1);
        }
        verifyNoInteractions(formRecord);
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getErrorMessage()).contains("coverage", "before saving or printing");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldAllowSave_whenConflictingCoverageIsResolvedToSingleOption() throws Exception {
        var request = new MockHttpServletRequest("POST", "/form/SaveFormAndClose");
        request.setParameter("form_class", "LabReq10");
        request.setParameter("form_link", "formlabreq10.jsp");
        request.setParameter("demographic_no", "1");
        request.setParameter("formId", "7");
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
        try (var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory("LabReq10")).thenReturn(formRecord))) {
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            assertThat(newController(FrmController.class).saveFormAndClose(request, response))
                    .isEqualTo("encounter/close");
            assertThat(factory.constructed()).hasSize(1);
        }
        verify(formRecord).saveFormRecord(eq(actor), any(Properties.class));
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void shouldKeep422Status_whenSendErrorThrowsIOException() throws Exception {
        var request = new MockHttpServletRequest("POST", "/form/SaveForm");
        request.setParameter("form_class", "LabReq07");
        request.setParameter("demographic_no", "1");
        request.setParameter("formId", "7");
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
        try (var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory("LabReq07")).thenReturn(formRecord))) {
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            assertThat(newController(FrmController.class).saveForm(request, response)).isNull();
            assertThat(factory.constructed()).hasSize(1);
        }
        assertThat(response.getStatus()).isEqualTo(422);
    }

    @Test
    void shouldReturnFailureWithoutSuccess_whenSaveReturnsZero() throws Exception {
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "w", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_form", "w", "1")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 1)).thenReturn(true);
        var formRecord = mock(FrmRecord.class);
        when(formRecord.saveFormRecord(eq(actor), any(Properties.class))).thenReturn(0);

        var zeroSaveReq = new MockHttpServletRequest("POST", "/form/SaveFormAndClose");
        zeroSaveReq.setParameter("form_class", "LabReq10");
        zeroSaveReq.setParameter("demographic_no", "1");
        zeroSaveReq.setParameter("formId", "7");

        try (var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory("LabReq10")).thenReturn(formRecord))) {
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(zeroSaveReq)).thenReturn(actor);
            assertThat(newController(FrmController.class).saveFormAndClose(zeroSaveReq, new MockHttpServletResponse()))
                    .isEqualTo("error/errorpage");
            assertThat(zeroSaveReq.getAttribute("saveSuccess")).isEqualTo(Boolean.FALSE);
            assertThat(factory.constructed()).hasSize(1);
        }
    }

    @Test
    void shouldRefuseMergedDbAndPostCoverageConflict_whenCLastVisitedTriggersMerge() throws Exception {
        var request = new MockHttpServletRequest("POST", "/form/SaveForm");
        request.setParameter("form_class", "LabReq07");
        request.setParameter("demographic_no", "1");
        request.setParameter("formId", "7");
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
        try (var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory("LabReq07")).thenReturn(formRecord))) {
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            assertThat(newController(FrmController.class).saveForm(request, response)).isNull();
            assertThat(factory.constructed()).hasSize(1);
        }
        verify(formRecord, org.mockito.Mockito.never()).saveFormRecord(any(), any(Properties.class));
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getErrorMessage()).contains("PSA", "before saving or printing");
    }

    @Test
    void shouldRefuseReadOnlyPrintAllAndUnreadableCoverageValue() throws Exception {
        var request = new MockHttpServletRequest("POST", "/form/SaveFormAndPrint");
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
        try (var login = mockStatic(LoggedInInfo.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory("LabReq10")).thenReturn(formRecord))) {
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            assertThat(newController(FrmController.class).saveFormAndPrint(request, response)).isNull();
            assertThat(factory.constructed()).hasSize(1);
        }
        verifyNoInteractions(formRecord);
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getErrorMessage()).contains("Vitamin D", "before saving or printing");
    }

    private static String pathFor(String submit) {
        return switch (submit) {
            case "save" -> "/form/SaveForm";
            case "exit" -> "/form/SaveFormAndClose";
            case "autosaveAjax" -> "/form/AutosaveForm";
            case "printall", "printAll" -> "/form/SaveFormAndPrint";
            default -> throw new IllegalArgumentException(submit);
        };
    }

    private static String dispatch(FrmController controller, String submit,
                                   MockHttpServletRequest request, MockHttpServletResponse response) {
        return switch (submit) {
            case "save" -> controller.saveForm(request, response);
            case "exit" -> controller.saveFormAndClose(request, response);
            case "autosaveAjax" -> controller.autosaveForm(request, response);
            case "printall", "printAll" -> controller.saveFormAndPrint(request, response);
            default -> throw new IllegalArgumentException(submit);
        };
    }
}
