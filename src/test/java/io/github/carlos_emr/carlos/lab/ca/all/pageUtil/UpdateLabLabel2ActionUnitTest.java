/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.service.LabLabelService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link UpdateLabLabel2Action}.
 *
 * @since 2026-12-18
 */
@DisplayName("UpdateLabLabel2Action Unit Tests")
@Tag("unit")
class UpdateLabLabel2ActionUnitTest {

    private SecurityInfoManager security;
    private PatientLabRoutingDao patientLabRoutingDao;
    private LabLabelService labLabelService;
    private LoggedInInfo loggedInInfo;
    private UpdateLabLabel2Action action;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        labLabelService = mock(LabLabelService.class);
        loggedInInfo = mock(LoggedInInfo.class);
        action = new UpdateLabLabel2Action(security, patientLabRoutingDao, labLabelService);
    }

    @Test
    void shouldThrowSecurityExceptionFirst_whenLabWritePrivilegeDenied() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(false);

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_lab)");
        }
        verify(patientLabRoutingDao, never()).findByLabNoAndLabType(anyInt(), anyString());
        verify(labLabelService, never()).updateLabel(anyInt(), anyString());
    }

    @Test
    void shouldReturnHttp405WithAllowPost_whenNonPostMethodReceived() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setParameter("lab_no", "50");
        request.setParameter("label", "CBC");
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verify(patientLabRoutingDao, never()).findByLabNoAndLabType(anyInt(), anyString());
    }

    @Test
    void shouldReturnHttp400_whenLabNoInvalidOrNonPositive() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setParameter("lab_no", "0");
        request.setParameter("label", "CBC");
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
        verify(patientLabRoutingDao, never()).findByLabNoAndLabType(anyInt(), anyString());
    }

    @Test
    void shouldThrowSecurityException_whenPatientOwnerRecordIsLocked() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setParameter("lab_no", "77");
        request.setParameter("label", "CBC");

        PatientLabRouting routing = new PatientLabRouting();
        routing.setDemographicNo(88);
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);
        when(patientLabRoutingDao.findByLabNoAndLabType(77, "HL7")).thenReturn(List.of(routing));
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 88)).thenReturn(false);

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        }
        verify(labLabelService, never()).updateLabel(anyInt(), anyString());
    }

    @Test
    void shouldShortCircuitBlankLabelBeforeDao_forAjaxAndNonAjaxPosts() throws Exception {
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);
        when(patientLabRoutingDao.findByLabNoAndLabType(77, "HL7")).thenReturn(List.of());

        MockHttpServletRequest ajaxReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse ajaxResp = new MockHttpServletResponse();
        ajaxReq.setParameter("lab_no", "77");
        ajaxReq.setParameter("label", "   ");
        ajaxReq.addHeader("X-Requested-With", "XMLHttpRequest, OWASP CSRFGuard Project");

        MockHttpServletRequest formReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse formResp = new MockHttpServletResponse();
        formReq.setParameter("lab_no", "77");
        formReq.setParameter("label", "");

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            servletMock.when(ServletActionContext::getRequest).thenReturn(ajaxReq);
            servletMock.when(ServletActionContext::getResponse).thenReturn(ajaxResp);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(ajaxResp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            servletMock.when(ServletActionContext::getRequest).thenReturn(formReq);
            servletMock.when(ServletActionContext::getResponse).thenReturn(formResp);
            assertThat(action.execute()).isEqualTo(UpdateLabLabel2Action.RESULT_COMPLETE);
            assertThat(formReq.getAttribute("error")).isNotNull();
        }
        verify(labLabelService, never()).updateLabel(anyInt(), anyString());
    }

    @Test
    void shouldReturnEmptyHttp200ForAjaxAndCompleteForForm_whenLabelPersisted() throws Exception {
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);
        when(patientLabRoutingDao.findByLabNoAndLabType(77, "HL7")).thenReturn(List.of());

        MockHttpServletRequest ajaxReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse ajaxResp = new MockHttpServletResponse();
        ajaxReq.setParameter("lab_no", "77");
        ajaxReq.setParameter("label", "Lipid Panel");
        ajaxReq.setParameter("ajaxcall", "yes");

        MockHttpServletRequest formReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse formResp = new MockHttpServletResponse();
        formReq.setParameter("lab_no", "77");
        formReq.setParameter("label", "Lipid Panel");
        formReq.setParameter("ajaxcall", "null");

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            servletMock.when(ServletActionContext::getRequest).thenReturn(ajaxReq);
            servletMock.when(ServletActionContext::getResponse).thenReturn(ajaxResp);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(ajaxResp.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(ajaxResp.getContentAsString()).isEmpty();

            servletMock.when(ServletActionContext::getRequest).thenReturn(formReq);
            servletMock.when(ServletActionContext::getResponse).thenReturn(formResp);
            assertThat(action.execute()).isEqualTo(UpdateLabLabel2Action.RESULT_COMPLETE);
        }
    }

    @Test
    void shouldReturnHttp500ForAjaxAndErrorAttributeForForm_whenServiceThrows() throws Exception {
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);
        when(patientLabRoutingDao.findByLabNoAndLabType(77, "HL7")).thenReturn(List.of());
        doThrow(new RuntimeException("db error")).when(labLabelService).updateLabel(77, "A1C");

        MockHttpServletRequest ajaxReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse ajaxResp = new MockHttpServletResponse();
        ajaxReq.setParameter("lab_no", "77");
        ajaxReq.setParameter("label", "A1C");
        ajaxReq.setParameter("ajaxcall", "true");

        MockHttpServletRequest formReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse formResp = new MockHttpServletResponse();
        formReq.setParameter("lab_no", "77");
        formReq.setParameter("label", "A1C");

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            servletMock.when(ServletActionContext::getRequest).thenReturn(ajaxReq);
            servletMock.when(ServletActionContext::getResponse).thenReturn(ajaxResp);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(ajaxResp.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);

            servletMock.when(ServletActionContext::getRequest).thenReturn(formReq);
            servletMock.when(ServletActionContext::getResponse).thenReturn(formResp);
            assertThat(action.execute()).isEqualTo(UpdateLabLabel2Action.RESULT_COMPLETE);
            assertThat(formReq.getAttribute("error")).isNotNull();
        }
    }
}
