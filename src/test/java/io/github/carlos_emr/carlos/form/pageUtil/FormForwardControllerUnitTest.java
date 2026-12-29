/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.form.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.form.data.FrmData;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
@Tag("security")
@DisplayName("FormForwardController")
class FormForwardControllerUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should return bad request when form name is missing")
    void shouldReturnBadRequest_whenFormNameIsMissing() throws Exception {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(EncounterFormDao.class, mock(EncounterFormDao.class));
        registerMock(RemovedForms.class, mock(RemovedForms.class));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/form/forward");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setContextPath("/carlos");
        request.addParameter("demographic_no", "123");
        when(securityInfoManager.hasPrivilege(any(), eq("_form"), eq(SecurityInfoManager.READ), eq("123")))
                .thenReturn(true);

        try (MockedStatic<CurrentRequest> servletActionContext = mockStatic(CurrentRequest.class);
             MockedConstruction<FrmData> frmDataConstruction = mockConstruction(FrmData.class)) {
            servletActionContext.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);

            FormForwardController action = newController(FormForwardController.class);

            assertThat(action.execute()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(frmDataConstruction.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should return bad request when form name encoding is malformed")
    void shouldReturnBadRequest_whenFormNameEncodingIsMalformed() throws Exception {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(EncounterFormDao.class, mock(EncounterFormDao.class));
        registerMock(RemovedForms.class, mock(RemovedForms.class));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/form/forward");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setContextPath("/carlos");
        request.addParameter("demographic_no", "123");
        request.addParameter("formname", "%");
        when(securityInfoManager.hasPrivilege(any(), eq("_form"), eq(SecurityInfoManager.READ), eq("123")))
                .thenReturn(true);

        try (MockedStatic<CurrentRequest> servletActionContext = mockStatic(CurrentRequest.class);
             MockedConstruction<FrmData> frmDataConstruction = mockConstruction(FrmData.class)) {
            servletActionContext.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);

            FormForwardController action = newController(FormForwardController.class);

            assertThat(action.execute()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(frmDataConstruction.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should omit form name when action path cannot be resolved")
    void shouldOmitFormName_whenActionPathCannotBeResolved() throws Exception {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(EncounterFormDao.class, mock(EncounterFormDao.class));
        registerMock(RemovedForms.class, mock(RemovedForms.class));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/form/forward");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setContextPath("/carlos");
        request.addParameter("demographic_no", "123");
        request.addParameter("formname", "bad%0D%0Aform");
        when(securityInfoManager.hasPrivilege(any(), eq("_form"), eq(SecurityInfoManager.READ), eq("123")))
                .thenReturn(true);

        try (MockedStatic<CurrentRequest> servletActionContext = mockStatic(CurrentRequest.class);
             MockedConstruction<FrmData> frmDataConstruction = mockConstruction(FrmData.class,
                     (frmData, context) -> when(frmData.getShortcutFormValue("123", "bad\r\nform"))
                             .thenReturn(new String[]{"/unknown-form"}));
             LogCapture capture = LogCapture.forLogger(FormForwardController.class)) {
            servletActionContext.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);

            FormForwardController action = newController(FormForwardController.class);

            assertThat(action.execute()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(frmDataConstruction.constructed()).hasSize(1);
            String logged = capture.messages().stream()
                    .filter(message -> message.startsWith("Invalid form shortcut path requested"))
                    .findFirst()
                    .orElseThrow();
            assertThat(logged).doesNotContain("\r").doesNotContain("\n");
            assertThat(logged).doesNotContain("bad\r\nform", "bad\\r\\nform");
        }
    }

    @Test
    @DisplayName("should explain a known form that nothing opens any more")
    void shouldExplainTheForm_whenOnlyItsNameIsStillKnown() throws Exception {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(EncounterFormDao.class, mock(EncounterFormDao.class));
        RemovedForms removed = mock(RemovedForms.class);
        registerMock(RemovedForms.class, removed);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/form/forwardshortcutname");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.addParameter("demographic_no", "123");
        request.addParameter("formname", "FAKE+old+form");
        when(securityInfoManager.hasPrivilege(any(), eq("_form"), eq(SecurityInfoManager.READ), eq("123"))).thenReturn(true);
        when(removed.explainName(request, response, "FAKE+old+form")).thenAnswer(call -> {
            response.setStatus(503);
            return true;
        });

        try (MockedStatic<CurrentRequest> servletActionContext = mockStatic(CurrentRequest.class);
             MockedConstruction<FrmData> frmDataConstruction = mockConstruction(FrmData.class,
                     (frmData, context) -> when(frmData.getShortcutFormValue("123", "FAKE old form")).thenReturn(new String[] {"", "0"}))) {
            servletActionContext.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);

            assertThat(newController(FormForwardController.class).execute()).isEqualTo(PageSupport.NONE);

            assertThat(frmDataConstruction.constructed()).hasSize(1);
            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(response.getErrorMessage()).isNull();
        }
    }
}
