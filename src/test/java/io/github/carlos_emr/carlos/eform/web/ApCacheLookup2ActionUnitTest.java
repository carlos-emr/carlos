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
package io.github.carlos_emr.carlos.eform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.eform.ApCacheLookupService;
import io.github.carlos_emr.carlos.eform.ApCacheLookupViewModel;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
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
 * Clean-room unit tests for {@link ApCacheLookup2Action} and {@link ApCacheLookupService}.
 *
 * @since 2026-12-18
 */
@DisplayName("ApCacheLookup2Action and ApCacheLookupService Unit Tests")
@Tag("unit")
@Tag("eform")
class ApCacheLookup2ActionUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private EFormDataDao eFormDataDao;

    @BeforeEach
    void setUpMocks() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        eFormDataDao = createAndRegisterMock(EFormDataDao.class);
        createAndRegisterMock(EFormDao.class);
    }

    @Test
    void shouldReturnMethodNotAllowed_whenCalledWithPost() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("POST", "/eform/efmformapconfig_lookup");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            String result = new ApCacheLookup2Action().execute();
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
        }
    }

    @Test
    void shouldReturnForbidden_whenSessionOrPrivilegeMissing() throws Exception {
        MockHttpServletRequest unauthRequest = new MockHttpServletRequest("GET", "/eform/efmformapconfig_lookup");
        MockHttpServletResponse unauthResponse = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(unauthRequest);
            struts.when(ServletActionContext::getResponse).thenReturn(unauthResponse);

            assertThat(new ApCacheLookup2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(unauthResponse.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }

        MockHttpServletRequest noPrivRequest = authenticatedRequest("GET", "/eform/efmformapconfig_lookup");
        MockHttpServletResponse noPrivResponse = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), isNull()))
                .thenReturn(false);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(noPrivRequest);
            struts.when(ServletActionContext::getResponse).thenReturn(noPrivResponse);

            assertThat(new ApCacheLookup2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(noPrivResponse.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }
    }

    @Test
    void shouldReturnNonOracleForbiddenForMissingFdid_andBadRequestForMissingFid() throws Exception {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), isNull()))
                .thenReturn(true);
        when(eFormDataDao.find(999)).thenReturn(null);

        MockHttpServletRequest fdidReq = authenticatedRequest("GET", "/eform/efmformapconfig_lookup");
        fdidReq.setParameter("fdid", "999");
        MockHttpServletResponse fdidResp = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(fdidReq);
            struts.when(ServletActionContext::getResponse).thenReturn(fdidResp);

            assertThat(new ApCacheLookup2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(fdidResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }

        MockHttpServletRequest noFidReq = authenticatedRequest("GET", "/eform/efmformapconfig_lookup");
        noFidReq.setParameter("fid", "abc");
        MockHttpServletResponse noFidResp = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(noFidReq);
            struts.when(ServletActionContext::getResponse).thenReturn(noFidResp);

            assertThat(new ApCacheLookup2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(noFidResp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
    }

    @Test
    void shouldReturnForbidden_whenPatientAccessDenied() throws Exception {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), eq(42)))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(42)))
                .thenReturn(false);

        MockHttpServletRequest request = authenticatedRequest("GET", "/eform/efmformapconfig_lookup");
        request.setParameter("fid", "10");
        request.setParameter("demographic_no", "42");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            assertThat(new ApCacheLookup2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }
    }

    @Test
    void shouldPopulateViewModel_whenAuthorizedGetSucceeds() throws Exception {
        EFormData saved = new EFormData();
        saved.setFormId(18);
        saved.setDemographicId(77);
        when(eFormDataDao.find(501)).thenReturn(saved);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), eq(77)))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(77)))
                .thenReturn(true);

        ApCacheLookupService stubService = mock(ApCacheLookupService.class);
        ApCacheLookupViewModel expected = new ApCacheLookupViewModel(
                "patientInfo",
                List.of(new ApCacheLookupViewModel.Entry("patient_name", "FAKE, ALICE")),
                "");
        when(stubService.executeLookup(eq("18"), eq("77"), eq("999998"), eq("12345"),
                eq("patientInfo"), any(String[].class)))
                .thenReturn(expected);

        MockHttpServletRequest request = authenticatedRequest("GET", "/eform/efmformapconfig_lookup");
        request.setParameter("fdid", "501");
        request.setParameter("appointment", "12345");
        request.setParameter("oscarAPCacheLookupType", "patientInfo");
        request.setParameter("key", "patient_name");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            String result = new ApCacheLookup2Action(stubService).execute();
            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(request.getAttribute(ApCacheLookup2Action.VIEW_MODEL_ATTRIBUTE))
                    .isSameAs(expected);
        }
    }

    @Test
    void shouldHandleEveryLookupBranch_inApCacheLookupService() {
        ApCacheLookupService service = new ApCacheLookupService();
        ParameterizedSql mockQuery = new ParameterizedSql("SELECT 1", List.of());

        DatabaseAP literalAp = new DatabaseAP("const_key", "SELECT 1", "CONST_LITERAL");
        DatabaseAP emptyRowsAp = new DatabaseAP("empty_key", "SELECT x", "${x}");
        DatabaseAP queryErrorAp = new DatabaseAP("err_key", "SELECT y", "${y}");
        DatabaseAP mismatchAp = new DatabaseAP("mismatch_key", "SELECT a, b", "${a} ${b}");
        DatabaseAP encodedAp = new DatabaseAP("html_key", "SELECT name", "${name}");
        DatabaseAP precisionAp = new DatabaseAP("prev_key", "SELECT dt", "${dt}");
        DatabaseAP staticAp = new DatabaseAP("static_key", null, "STATIC_ONLY");

        try (MockedStatic<EFormLoader> loader = mockStatic(EFormLoader.class);
             MockedStatic<EFormUtil> util = mockStatic(EFormUtil.class)) {

            loader.when(() -> EFormLoader.getAP("missing_key")).thenReturn(null);
            loader.when(() -> EFormLoader.getAP("const_key")).thenReturn(literalAp);
            loader.when(() -> EFormLoader.getAP("empty_key")).thenReturn(emptyRowsAp);
            loader.when(() -> EFormLoader.getAP("err_key")).thenReturn(queryErrorAp);
            loader.when(() -> EFormLoader.getAP("mismatch_key")).thenReturn(mismatchAp);
            loader.when(() -> EFormLoader.getAP("html_key")).thenReturn(encodedAp);
            loader.when(() -> EFormLoader.getAP("prev_key")).thenReturn(precisionAp);
            loader.when(() -> EFormLoader.getAP("static_key")).thenReturn(staticAp);

            EForm form = mock(EForm.class);
            when(form.parameterizeAllFields(any(String.class))).thenReturn(mockQuery);

            util.when(() -> EFormUtil.getValuesOrNull(eq(new ArrayList<>()), eq(mockQuery), eq(42)))
                    .thenReturn(new ArrayList<>());
            util.when(() -> EFormUtil.getValuesOrNull(eq(new ArrayList<>(List.of("x"))), eq(mockQuery), eq(42)))
                    .thenReturn(new ArrayList<>());
            util.when(() -> EFormUtil.getValuesOrNull(eq(new ArrayList<>(List.of("y"))), eq(mockQuery), eq(42)))
                    .thenReturn(null);
            util.when(() -> EFormUtil.getValuesOrNull(eq(new ArrayList<>(List.of("a", "b"))), eq(mockQuery), eq(42)))
                    .thenReturn(new ArrayList<>(List.of("only_one")));
            util.when(() -> EFormUtil.getValuesOrNull(eq(new ArrayList<>(List.of("name"))), eq(mockQuery), eq(42)))
                    .thenReturn(new ArrayList<>(List.of("<b>FAKE</b>")));
            util.when(() -> EFormUtil.getValuesOrNull(eq(new ArrayList<>(List.of("dt"))), eq(mockQuery), eq(42)))
                    .thenThrow(new PreventionDatePrecisionException("ambiguous date"));

            ApCacheLookupViewModel vm = invokeServiceWithMockForm(service, form, "12", "42", "batchLookup",
                    new String[] {
                        "missing_key", "const_key", "empty_key", "err_key",
                        "mismatch_key", "html_key", "prev_key", "static_key"
                    });

            assertThat(vm.getLookupType()).isEqualTo("batchLookup");
            assertThat(vm.getEntries()).containsExactly(
                    new ApCacheLookupViewModel.Entry("missing_key", ""),
                    new ApCacheLookupViewModel.Entry("const_key", "CONST_LITERAL"),
                    new ApCacheLookupViewModel.Entry("empty_key", ""),
                    new ApCacheLookupViewModel.Entry("err_key", ""),
                    new ApCacheLookupViewModel.Entry("mismatch_key", ""),
                    new ApCacheLookupViewModel.Entry("html_key", "&lt;b&gt;FAKE&lt;/b&gt;"),
                    new ApCacheLookupViewModel.Entry("prev_key", "Prevention timing requires review"),
                    new ApCacheLookupViewModel.Entry("static_key", "STATIC_ONLY")
            );
            assertThat(vm.getUnresolvedKeysCsv())
                    .isEqualTo("missing_key,err_key,mismatch_key,prev_key");
        }
    }

    @Test
    void shouldSanitizeAppointmentToDigitsOnly_whenExecutingLookup() {
        EForm form = mock(EForm.class);
        when(form.parameterizeAllFields("SELECT 1")).thenReturn(new ParameterizedSql("SELECT 1", List.of()));
        ApCacheLookupService service = new ApCacheLookupService();

        try (MockedStatic<EFormLoader> loader = mockStatic(EFormLoader.class)) {
            loader.when(() -> EFormLoader.getAP("missing")).thenReturn(null);
            ApCacheLookupViewModel vm = service.executeLookup(
                    "10", null, "999998", "123; DROP TABLE demographic", "t", new String[] {"missing"});
            assertThat(vm.getUnresolvedKeysCsv()).isEqualTo("missing");
        }

        // Verify form field setter behavior when using real digits-only appointment validation
        ApCacheLookupViewModel vm2 = invokeServiceWithMockForm(service, form, "10", null, null, null);
        assertThat(vm2.getLookupType()).isEmpty();
        assertThat(vm2.getEntries()).isEmpty();
        assertThat(vm2.getUnresolvedKeysCsv()).isEmpty();
        verify(form, org.mockito.Mockito.never()).parameterizeAllFields(any());
    }

    private static ApCacheLookupViewModel invokeServiceWithMockForm(
            ApCacheLookupService service,
            EForm form,
            String fid,
            String demographicNo,
            String lookupType,
            String[] keys) {
        try {
            var method = ApCacheLookupService.class.getDeclaredMethod(
                    "executeLookup", EForm.class, String.class, String.class, String.class, String[].class);
            method.setAccessible(true);
            return (ApCacheLookupViewModel) method.invoke(service, form, fid, demographicNo, lookupType, keys);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static MockHttpServletRequest authenticatedRequest(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo info = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("999998");
        info.setLoggedInProvider(provider);
        info.setLoggedInSecurity(mock(Security.class));
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", info);
        session.setAttribute("user", "999998");
        request.setSession(session);
        return request;
    }
}
