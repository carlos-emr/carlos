/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 2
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
package io.github.carlos_emr.carlos.eform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.eform.service.ApConfigLookupService;
import io.github.carlos_emr.carlos.eform.viewmodel.ApConfigLookupViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Unit tests for {@link ApConfigLookup2Action}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("eform")
@DisplayName("ApConfigLookup2Action Unit Tests")
class ApConfigLookup2ActionUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private EFormDataDao eFormDataDao;
    private ApConfigLookupService lookupService;
    private ApConfigLookup2Action action;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        eFormDataDao = createAndRegisterMock(EFormDataDao.class);
        lookupService = mock(ApConfigLookupService.class);
        action = new ApConfigLookup2Action(securityInfoManager, eFormDataDao, lookupService);
    }

    @Test
    void shouldLoadSavedFormOnceEnforceRoleAndDerivePatientFromSavedRow_whenFdidProvided() throws Exception {
        EFormData saved = new EFormData();
        saved.setFormId(18);
        saved.setDemographicId(77);
        saved.setRoleType("nurse");

        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
        when(eFormDataDao.find(Integer.valueOf(501))).thenReturn(saved);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform.nurse"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(false);

        MockHttpServletRequest deniedReq = authenticatedRequest("GET");
        deniedReq.setParameter("fdid", "501");
        MockHttpServletResponse deniedResp = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(deniedReq);
            struts.when(ServletActionContext::getResponse).thenReturn(deniedResp);

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(deniedResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
            verify(eFormDataDao, times(1)).find(Integer.valueOf(501));
            verify(lookupService, never()).lookup(any(), any(), any(), any(), any(), any());
        }

        // Now grant role and patient access; query-string demographic_no=999 must be ignored
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform.nurse"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), eq(77)))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(77)))
                .thenReturn(true);
        ApConfigLookupViewModel expectedVm = new ApConfigLookupViewModel(
                "today", List.of(new ApConfigLookupViewModel.Entry("today", "2026-12-19")), "");
        when(lookupService.lookup(eq("18"), eq("77"), eq("999998"), isNull(), eq("today"), eq(List.of("today"))))
                .thenReturn(expectedVm);

        MockHttpServletRequest okReq = authenticatedRequest("GET");
        okReq.setParameter("fdid", "501");
        okReq.setParameter("demographic_no", "999");
        okReq.setParameter("appointment", "bad-appt");
        okReq.setParameter("oscarAPCacheLookupType", "today");
        okReq.setParameter("key", "today");
        MockHttpServletResponse okResp = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(okReq);
            struts.when(ServletActionContext::getResponse).thenReturn(okResp);

            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(action.getLookupViewModel()).isEqualTo(expectedVm);
            assertThat(okReq.getAttribute(ApConfigLookup2Action.VIEW_MODEL_ATTR)).isEqualTo(expectedVm);
            verify(eFormDataDao, times(2)).find(Integer.valueOf(501));
            logActionMock.verify(() -> LogAction.addLogSynchronous(
                    any(LoggedInInfo.class), eq(LogConst.READ), eq("eform_apconfig_lookup"), eq("18"), eq("77"), isNull()));
        }
    }

    @Test
    void shouldCanonicalizePlusPrefixedDemographicAndPassDigitsOnlyAppointment_onDirectFormLookup()
            throws Exception {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), eq(5)))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(5)))
                .thenReturn(true);

        ApConfigLookupViewModel vm = new ApConfigLookupViewModel("patient", List.of(), "");
        when(lookupService.lookup(eq("12"), eq("5"), eq("888888"), eq("42"), eq("patient"), anyList()))
                .thenReturn(vm);

        MockHttpServletRequest request = authenticatedRequest("HEAD");
        request.getSession(false).setAttribute("user", "888888");
        request.setParameter("fid", "12");
        request.setParameter("demographic_no", "+5");
        request.setParameter("appointment", "42");
        request.setParameter("oscarAPCacheLookupType", "patient");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
            verify(lookupService).lookup(eq("12"), eq("5"), eq("888888"), eq("42"), eq("patient"), anyList());
            logActionMock.verify(() -> LogAction.addLogSynchronous(
                    any(LoggedInInfo.class), eq(LogConst.READ), eq("eform_apconfig_lookup"), eq("12"), eq("5"), isNull()));
        }
    }

    @Test
    void shouldRejectZeroOrNegativeFidWithBadRequest_onDirectFormLookup() throws Exception {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);

        MockHttpServletRequest zeroFidReq = authenticatedRequest("GET");
        zeroFidReq.setParameter("fid", "0");
        MockHttpServletResponse zeroFidResp = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(zeroFidReq);
            struts.when(ServletActionContext::getResponse).thenReturn(zeroFidResp);

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(zeroFidResp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            verify(lookupService, never()).lookup(anyString(), any(), any(), any(), any(), any());
        }
    }

    private static MockHttpServletRequest authenticatedRequest(String method) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/eform/efmformapconfig_lookup");
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo info = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("999998");
        info.setLoggedInProvider(provider);
        info.setLoggedInSecurity(mock(Security.class));
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", info);
        request.setSession(session);
        return request;
    }
}
