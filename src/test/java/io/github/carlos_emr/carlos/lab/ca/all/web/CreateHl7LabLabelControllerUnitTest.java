/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.web;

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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.service.Hl7LabLabelService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Clean-room unit tests for {@link CreateHl7LabLabelController} and {@link Hl7LabLabelService}.
 *
 * @since 2026-12-19
 */
@DisplayName("CreateHl7LabLabelController Unit Tests")
@Tag("unit")
@Tag("lab")
class CreateHl7LabLabelControllerUnitTest {

    private SecurityInfoManager security;
    private PatientLabRoutingDao patientLabRoutingDao;
    private Hl7TextInfoDao hl7TextInfoDao;
    private Hl7LabLabelService service;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        hl7TextInfoDao = mock(Hl7TextInfoDao.class);
        service = new Hl7LabLabelService(hl7TextInfoDao);
        loggedInInfo = mock(LoggedInInfo.class);
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);
        when(patientLabRoutingDao.findByLabNoAndLabType(anyInt(), anyString())).thenReturn(List.of());
    }

    @Test
    void shouldThrowSecurityExceptionFirst_whenLabWritePrivilegeDenied() {
        when(security.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(false);
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        assertThatThrownBy(() -> invoke(req, resp))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_lab)");
        verify(patientLabRoutingDao, never()).findByLabNoAndLabType(anyInt(), anyString());
        verify(hl7TextInfoDao, never()).createUpdateLabelByLabNumber(anyString(), anyInt());
    }

    @Test
    void shouldRejectNonPostWith405AndAllowPostBeforeParsingLabNo_whenMethodIsGet() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/lab/CA/ALL/createLabLabel");
        req.setParameter("lab_no", "invalid");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        assertThat(invoke(req, resp)).isEqualTo(PageSupport.NONE);
        assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(resp.getHeader("Allow")).isEqualTo("POST");
        verify(patientLabRoutingDao, never()).findByLabNoAndLabType(anyInt(), anyString());
    }

    @Test
    void shouldReturn400BeforeCheckingOwnership_whenLabNoIsInvalid() throws Exception {
        for (String badLabNo : new String[] {null, "", "0", "-5", "abc", "999999999999"}) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
            if (badLabNo != null) {
                req.setParameter("lab_no", badLabNo);
            }
            req.setParameter("label", "HbA1c");
            MockHttpServletResponse resp = new MockHttpServletResponse();

            assertThat(invoke(req, resp)).isEqualTo(PageSupport.NONE);
            assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
        verify(patientLabRoutingDao, never()).findByLabNoAndLabType(anyInt(), anyString());
        verify(hl7TextInfoDao, never()).createUpdateLabelByLabNumber(anyString(), anyInt());
    }

    @Test
    void shouldThrowSecurityException_whenOwningPatientIsRestricted() {
        PatientLabRouting owner = new PatientLabRouting(42, "HL7", 555);
        when(patientLabRoutingDao.findByLabNoAndLabType(42, "HL7")).thenReturn(List.of(owner));
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 555)).thenReturn(false);

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        req.setParameter("lab_no", "42");
        req.setParameter("label", "   ");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        assertThatThrownBy(() -> invoke(req, resp))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("restricted");
        verify(hl7TextInfoDao, never()).createUpdateLabelByLabNumber(anyString(), anyInt());
    }

    @Test
    void shouldShortCircuitBlankLabelBeforeDao_forAjaxAndNonAjaxRequests() throws Exception {
        MockHttpServletRequest ajaxReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        ajaxReq.setParameter("lab_no", "42");
        ajaxReq.setParameter("label", "   ");
        ajaxReq.addHeader("X-Requested-With", "XMLHttpRequest, OWASP CSRFGuard Project");
        MockHttpServletResponse ajaxResp = new MockHttpServletResponse();

        assertThat(invoke(ajaxReq, ajaxResp)).isEqualTo(PageSupport.NONE);
        assertThat(ajaxResp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

        MockHttpServletRequest formReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        formReq.setParameter("lab_no", "42");
        formReq.setParameter("label", "");
        formReq.setParameter("ajaxcall", "false");
        MockHttpServletResponse formResp = new MockHttpServletResponse();

        assertThat(invoke(formReq, formResp)).isEqualTo(CreateHl7LabLabelController.COMPLETE);
        assertThat(formReq.getAttribute("error")).asString().isNotBlank();
        verify(hl7TextInfoDao, never()).createUpdateLabelByLabNumber(anyString(), anyInt());
    }

    @Test
    void shouldRemoveTheLabel_whenAskedWithItsOwnParameter() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        req.setParameter("lab_no", "42");
        req.setParameter("removeLabel", "true");
        req.setParameter("ajaxcall", "true");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        assertThat(invoke(req, resp)).isEqualTo(PageSupport.NONE);
        assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        verify(hl7TextInfoDao).createUpdateLabelByLabNumber("", 42);
    }

    @Test
    void shouldKeepTheLabel_whenRemovalIsNotConfirmedByItsValue() throws Exception {
        for (String value : new String[] {"", "false", "no"}) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
            req.setParameter("lab_no", "42");
            req.setParameter("label", "");
            req.setParameter("removeLabel", value);
            req.setParameter("ajaxcall", "true");
            MockHttpServletResponse resp = new MockHttpServletResponse();

            assertThat(invoke(req, resp)).isEqualTo(PageSupport.NONE);
            assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
        verify(hl7TextInfoDao, never()).createUpdateLabelByLabNumber(anyString(), anyInt());
    }

    @Test
    void shouldCheckTheOwningPatient_beforeRemovingALabel() {
        PatientLabRouting owner = new PatientLabRouting(42, "HL7", 555);
        when(patientLabRoutingDao.findByLabNoAndLabType(42, "HL7")).thenReturn(List.of(owner));
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 555)).thenReturn(false);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        req.setParameter("lab_no", "42");
        req.setParameter("removeLabel", "true");

        assertThatThrownBy(() -> invoke(req, new MockHttpServletResponse())).isInstanceOf(SecurityException.class);
        verify(hl7TextInfoDao, never()).createUpdateLabelByLabNumber(anyString(), anyInt());
    }

    @Test
    void shouldReturnEmpty200ForAjaxAndCompleteForForm_whenLabelSavedSuccessfully() throws Exception {
        MockHttpServletRequest ajaxReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        ajaxReq.setParameter("lab_no", "42");
        ajaxReq.setParameter("label", "CBC Panel");
        ajaxReq.setParameter("ajaxcall", "true");
        MockHttpServletResponse ajaxResp = new MockHttpServletResponse();

        assertThat(invoke(ajaxReq, ajaxResp)).isEqualTo(PageSupport.NONE);
        assertThat(ajaxResp.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(ajaxResp.getContentAsString()).isEmpty();
        verify(hl7TextInfoDao).createUpdateLabelByLabNumber("CBC Panel", 42);

        MockHttpServletRequest formReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        formReq.setParameter("lab_no", "43");
        formReq.setParameter("label", "Lipid Panel");
        MockHttpServletResponse formResp = new MockHttpServletResponse();

        assertThat(invoke(formReq, formResp)).isEqualTo(CreateHl7LabLabelController.COMPLETE);
        assertThat(formReq.getAttribute("error")).isNull();
        verify(hl7TextInfoDao).createUpdateLabelByLabNumber("Lipid Panel", 43);
    }

    @Test
    void shouldReturnHttp500ForAjaxAndErrorAttributeForForm_whenDaoThrowsRuntimeException() throws Exception {
        doThrow(new RuntimeException("db error"))
                .when(hl7TextInfoDao).createUpdateLabelByLabNumber(anyString(), anyInt());

        MockHttpServletRequest ajaxReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        ajaxReq.setParameter("lab_no", "42");
        ajaxReq.setParameter("label", "Sensitive PHI Label");
        ajaxReq.setParameter("ajaxcall", "1");
        MockHttpServletResponse ajaxResp = new MockHttpServletResponse();

        assertThat(invoke(ajaxReq, ajaxResp)).isEqualTo(PageSupport.NONE);
        assertThat(ajaxResp.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);

        MockHttpServletRequest formReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        formReq.setParameter("lab_no", "42");
        formReq.setParameter("label", "Sensitive PHI Label");
        MockHttpServletResponse formResp = new MockHttpServletResponse();

        assertThat(invoke(formReq, formResp)).isEqualTo(CreateHl7LabLabelController.COMPLETE);
        assertThat(formReq.getAttribute("error")).asString().isNotBlank().doesNotContain("Sensitive PHI");
    }

    private String invoke(MockHttpServletRequest req, MockHttpServletResponse resp) throws Exception {
        try (MockedStatic<CurrentRequest> servletMock = mockStatic(CurrentRequest.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(CurrentRequest::getRequest).thenReturn(req);
            servletMock.when(CurrentRequest::getResponse).thenReturn(resp);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            CreateHl7LabLabelController action =
                    new CreateHl7LabLabelController(security, patientLabRoutingDao, service);
            return action.execute();
        }
    }
}
