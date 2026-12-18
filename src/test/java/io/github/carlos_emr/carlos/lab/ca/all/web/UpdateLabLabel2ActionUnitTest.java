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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.service.LabLabelService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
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

/**
 * Clean-room unit tests for {@link UpdateLabLabel2Action} and {@link LabLabelService}.
 *
 * @since 2026-12-18
 */
@DisplayName("UpdateLabLabel2Action Unit Tests")
@Tag("unit")
class UpdateLabLabel2ActionUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private PatientLabRoutingDao patientLabRoutingDao;
    private Hl7TextInfoDao hl7TextInfoDao;
    private LoggedInInfo loggedInInfo;
    private UpdateLabLabel2Action action;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        hl7TextInfoDao = mock(Hl7TextInfoDao.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);
        action = new UpdateLabLabel2Action(
                securityInfoManager,
                patientLabRoutingDao,
                new LabLabelService(hl7TextInfoDao));
    }

    @Test
    void shouldDenyWithoutLabWritePrivilegeBeforeParsingOrDaoCalls() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(false);
        action.setLab_no("not-a-number");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> executeAction(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_lab)");
        verify(patientLabRoutingDao, never()).findByLabNoAndLabType(anyInt(), anyString());
        verify(hl7TextInfoDao, never()).createUpdateLabelByLabNumber(anyString(), anyInt());
    }

    @Test
    void shouldReturnHttp400ForInvalidLabNoWithoutQueryingDaos() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse response = new MockHttpServletResponse();
        action.setLab_no("0");

        String result = executeAction(request, response);

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(patientLabRoutingDao, never()).findByLabNoAndLabType(anyInt(), anyString());
        verify(hl7TextInfoDao, never()).createUpdateLabelByLabNumber(anyString(), anyInt());
    }

    @Test
    void shouldEnforcePatientLockOwnershipBeforeUpdatingLabel() {
        PatientLabRouting owner = new PatientLabRouting();
        owner.setDemographicNo(4200);
        when(patientLabRoutingDao.findByLabNoAndLabType(123, "HL7")).thenReturn(List.of(owner));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 4200)).thenReturn(false);

        action.setLab_no("123");
        action.setLabel("Sensitive Label");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        request.setParameter("demographicNo", "1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThatThrownBy(() -> executeAction(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("restricted");
        verify(hl7TextInfoDao, never()).createUpdateLabelByLabNumber(anyString(), anyInt());
    }

    @Test
    void shouldUpdateLabelAndReturnCompleteForFormSubmitOrNullForAjax() {
        PatientLabRouting owner = new PatientLabRouting();
        owner.setDemographicNo(4200);
        when(patientLabRoutingDao.findByLabNoAndLabType(123, "HL7")).thenReturn(List.of(owner));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 4200)).thenReturn(true);

        action.setLab_no("123");
        action.setLabel("CBC Follow-up");
        MockHttpServletRequest formReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse formResp = new MockHttpServletResponse();
        assertThat(executeAction(formReq, formResp)).isEqualTo("complete");
        verify(hl7TextInfoDao).createUpdateLabelByLabNumber("CBC Follow-up", 123);

        action.setAjaxcall("true");
        MockHttpServletRequest ajaxReq = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse ajaxResp = new MockHttpServletResponse();
        assertThat(executeAction(ajaxReq, ajaxResp)).isNull();
    }

    @Test
    void shouldSetErrorAttributeOnEmptyLabelOrDaoFailure() {
        when(patientLabRoutingDao.findByLabNoAndLabType(321, "HL7")).thenReturn(List.of());
        doThrow(new RuntimeException("db failure"))
                .when(hl7TextInfoDao).createUpdateLabelByLabNumber("", 321);

        action.setLab_no("321");
        action.setLabel("");
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/lab/CA/ALL/createLabLabel");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        String result = executeAction(req, resp);

        assertThat(result).isEqualTo("complete");
        assertThat(req.getAttribute("error")).isEqualTo(UpdateLabLabel2Action.SAVE_FAILURE_ERROR);
    }

    private String executeAction(MockHttpServletRequest request, MockHttpServletResponse response) {
        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            return action.execute();
        }
    }
}
