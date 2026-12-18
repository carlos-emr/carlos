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
package io.github.carlos_emr.carlos.eform.apcache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Clean-room unit tests for {@link ApCacheLookup2Action}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
class ApCacheLookup2ActionUnitTest {

    private SecurityInfoManager securityInfoManager;
    private EFormDataDao eFormDataDao;
    private ApCacheLookupService lookupService;
    private ApCacheLookup2Action action;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        eFormDataDao = mock(EFormDataDao.class);
        lookupService = mock(ApCacheLookupService.class);
        action = new ApCacheLookup2Action(securityInfoManager, eFormDataDao, lookupService);
    }

    @Test
    void shouldReturnMethodNotAllowedWithAllowHeader_whenMethodIsPost() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("POST");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            String result = action.execute();
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
            verifyNoInteractions(lookupService);
        }
    }

    @Test
    void shouldReturnForbidden_whenMissingEformReadPrivilege() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("GET");
        request.setParameter("fid", "10");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(false);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            String result = action.execute();
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
            assertThat(response.getErrorMessage()).isEqualTo("Access denied");
            verifyNoInteractions(lookupService);
        }
    }

    @Test
    void shouldReturnIdenticalForbidden_whenSavedFormMissingOrRoleRestricted() throws Exception {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);

        // Missing saved form
        when(eFormDataDao.find(Integer.valueOf(700))).thenReturn(null);
        MockHttpServletRequest missingReq = authenticatedRequest("GET");
        missingReq.setParameter("fdid", "700");
        MockHttpServletResponse missingResp = new MockHttpServletResponse();

        // Role-restricted saved form
        EFormData restricted = new EFormData();
        restricted.setFormId(18);
        restricted.setDemographicId(42);
        restricted.setRoleType("nurse");
        when(eFormDataDao.find(Integer.valueOf(701))).thenReturn(restricted);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform.nurse"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(false);
        MockHttpServletRequest roleReq = authenticatedRequest("GET");
        roleReq.setParameter("fdid", "701");
        MockHttpServletResponse roleResp = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(missingReq);
            struts.when(ServletActionContext::getResponse).thenReturn(missingResp);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

            struts.when(ServletActionContext::getRequest).thenReturn(roleReq);
            struts.when(ServletActionContext::getResponse).thenReturn(roleResp);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        }

        assertThat(missingResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(roleResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(missingResp.getErrorMessage()).isEqualTo(roleResp.getErrorMessage()).isEqualTo("Access denied");
        verify(eFormDataDao, times(1)).find(Integer.valueOf(700));
        verify(eFormDataDao, times(1)).find(Integer.valueOf(701));
        verifyNoInteractions(lookupService);
    }

    @Test
    void shouldLoadSavedFormOnceAndAuditPositivePatient_whenAuthorized() throws Exception {
        EFormData saved = new EFormData();
        saved.setFormId(25);
        saved.setDemographicId(88);
        saved.setRoleType("doctor");
        when(eFormDataDao.find(Integer.valueOf(801))).thenReturn(saved);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform.doctor"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), eq(88)))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(88)))
                .thenReturn(true);

        ApCacheLookupViewModel expectedModel = new ApCacheLookupViewModel(
                "allergies", List.of(new ApCacheLookupEntry("allergies", "None")), List.of());
        when(lookupService.executeLookup(eq("allergies"), eq("25"), eq("88"), eq("999998"), eq("55"), any()))
                .thenReturn(expectedModel);

        MockHttpServletRequest request = authenticatedRequest("GET");
        request.setParameter("fdid", "801");
        request.setParameter("demographic_no", "9999");
        request.setParameter("oscarAPCacheLookupType", "allergies");
        request.setParameter("key", "allergies");
        request.setParameter("appointment", "55");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class);
             MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            String result = action.execute();
            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(request.getAttribute(ApCacheLookup2Action.VIEW_MODEL_ATTR)).isSameAs(expectedModel);
            assertThat(action.getApCacheLookupModel()).isSameAs(expectedModel);

            verify(eFormDataDao, times(1)).find(Integer.valueOf(801));
            logAction.verify(() -> LogAction.addLog(
                    any(LoggedInInfo.class), eq(LogConst.READ), eq("eFormApCache"), eq("25"), eq("88"), eq("fid=25")));
        }
    }

    @Test
    void shouldCanonicalizeLeadingPlusDemographicAndRejectInvalidFid_whenDirectFormRequested() throws Exception {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), eq(5)))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(5)))
                .thenReturn(true);

        ApCacheLookupViewModel expected = new ApCacheLookupViewModel("age", List.of(), List.of());
        when(lookupService.executeLookup(eq("age"), eq("14"), eq("5"), eq("999998"), isNull(), any()))
                .thenReturn(expected);

        MockHttpServletRequest validReq = authenticatedRequest("HEAD");
        validReq.setParameter("fid", "14");
        validReq.setParameter("demographic_no", "+5");
        validReq.setParameter("oscarAPCacheLookupType", "age");
        MockHttpServletResponse validResp = new MockHttpServletResponse();

        MockHttpServletRequest zeroFidReq = authenticatedRequest("GET");
        zeroFidReq.setParameter("fid", "0");
        MockHttpServletResponse zeroFidResp = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class);
             MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(validReq);
            struts.when(ServletActionContext::getResponse).thenReturn(validResp);
            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
            logAction.verify(() -> LogAction.addLog(
                    any(LoggedInInfo.class), eq(LogConst.READ), eq("eFormApCache"), eq("14"), eq("5"), eq("fid=14")));

            struts.when(ServletActionContext::getRequest).thenReturn(zeroFidReq);
            struts.when(ServletActionContext::getResponse).thenReturn(zeroFidResp);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(zeroFidResp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
    }

    private static MockHttpServletRequest authenticatedRequest(String method) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/eform/efmformapconfig_lookup");
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("999998");
        loggedInInfo.setLoggedInProvider(provider);
        loggedInInfo.setLoggedInSecurity(mock(Security.class));
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
        session.setAttribute("user", "999998");
        request.setSession(session);
        return request;
    }
}
