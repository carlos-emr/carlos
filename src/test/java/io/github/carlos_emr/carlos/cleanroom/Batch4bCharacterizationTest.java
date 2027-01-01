/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.eform.ApCacheLookupParameterResolver;
import io.github.carlos_emr.carlos.library.eforms.SignatureControlController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.signature.action.SignatureCaptureViewModel;
import io.github.carlos_emr.carlos.signature.action.TabletSignatureController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.server.ResponseStatusException;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Pure black-box characterization tests for Track 1 Batch 4b (eForm APCache, Client Libraries &amp;
 * Signature Pad Views).
 *
 * <p>Verifies external page addresses and black-box dispatch via
 * {@link PageRoutes}, the non-oracle parameter and patient authorization
 * contracts of {@link ApCacheLookupParameterResolver}, and the HTTP method/privilege/attribute
 * contracts of {@link SignatureControlController} and {@link TabletSignatureController}.</p>
 *
 * @since 2026-12-18
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Track 1 Batch 4b Clean-Room Characterization")
class Batch4bCharacterizationTest extends CarlosUnitTestBase {

    private static final String APCACHE_LOOKUP_ACTION = "eform/efmformapconfig_lookup";

    private SecurityInfoManager securityInfoManager;
    private EFormDataDao eFormDataDao;

    @BeforeEach
    void setUpBatch4bMocks() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        eFormDataDao = createAndRegisterMock(EFormDataDao.class);
    }

    @Test
    void shouldResolvePageAddresses_forApCacheAndSignatureViews() {
        assertThat(PageRoutes.has("/" + APCACHE_LOOKUP_ACTION)).isTrue();
        assertThat(PageRoutes.has("/library/eforms/signatureControl")).isTrue();
        assertThat(PageRoutes.has("/library/eforms/signatureControl.jsp")).isTrue();
        assertThat(PageRoutes.has("/signature_pad/tabletSignature")).isTrue();
    }

    @Test
    void shouldRejectPostWithMethodNotAllowed_whenApCacheLookupIsRequested() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("POST", "/" + APCACHE_LOOKUP_ACTION);
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(
                any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);

        PageRoutes.Route route = PageRoutes.of("/" + APCACHE_LOOKUP_ACTION);
        String result = PageRequests.answer(route.newController(), route.handler(), securityInfoManager, request, response);
        assertThat(result).isNull();
        assertThat(response.isCommitted()).isTrue();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
    }

    @Test
    @Tag("spec-fix")
    void shouldReturnBadRequest_whenApCacheLookupReceivesOverflowingFid() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("GET", "/" + APCACHE_LOOKUP_ACTION);
        request.setParameter("fid", "99999999999999999999");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(
                any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);

        String result = PageRoutes.of("/" + APCACHE_LOOKUP_ACTION).call(request, response);
        assertThat(result).isNull();
        assertThat(response.isCommitted()).isTrue();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @Test
    void shouldReturnUniformForbidden_whenApCacheLookupLacksPrivilegeOrSavedFormIsMissingOrRestricted()
            throws Exception {
        MockHttpServletRequest deniedReq = authenticatedRequest("GET", "/" + APCACHE_LOOKUP_ACTION);
        deniedReq.setParameter("fid", "10");
        when(securityInfoManager.hasPrivilege(
                any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(PageRoutes.of("/" + APCACHE_LOOKUP_ACTION).newController(), securityInfoManager, deniedReq))
                .isInstanceOf(SecurityException.class);

        when(securityInfoManager.hasPrivilege(
                any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
        when(eFormDataDao.find(Integer.valueOf(500))).thenReturn(null);

        MockHttpServletRequest missingSavedReq = authenticatedRequest("GET", "/" + APCACHE_LOOKUP_ACTION);
        missingSavedReq.setParameter("fdid", "500");
        MockHttpServletResponse missingSavedResp = new MockHttpServletResponse();

        PageRoutes.Route route = PageRoutes.of("/" + APCACHE_LOOKUP_ACTION);
        assertThat(route.call(missingSavedReq, missingSavedResp)).isNull();
        assertThat(missingSavedResp.isCommitted()).isTrue();
        assertThat(missingSavedResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);

        EFormData restricted = new EFormData();
        restricted.setFormId(18);
        restricted.setRoleType("nurse");
        when(eFormDataDao.find(Integer.valueOf(501))).thenReturn(restricted);
        when(securityInfoManager.hasPrivilege(
                any(LoggedInInfo.class), eq("_eform.nurse"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(false);
        MockHttpServletRequest restrictedReq = authenticatedRequest("GET", route.address());
        restrictedReq.setParameter("fdid", "501");
        MockHttpServletResponse restrictedResp = new MockHttpServletResponse();
        assertThat(route.call(restrictedReq, restrictedResp)).isNull();
        assertThat(restrictedResp.isCommitted()).isTrue();
        assertThat(restrictedResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(restrictedResp.getErrorMessage()).isEqualTo(missingSavedResp.getErrorMessage());
    }

    @Test
    void shouldResolveFidWithPlainOverPrefixedPrecedence_whenBothProvided() {
        MockHttpServletRequest both = new MockHttpServletRequest("GET", "/" + APCACHE_LOOKUP_ACTION);
        both.setParameter("fid", "12");
        both.setParameter("efmfid", "99");
        assertThat(ApCacheLookupParameterResolver.resolveFid(both, eFormDataDao)).isEqualTo("12");

        MockHttpServletRequest prefixedOnly = new MockHttpServletRequest("GET", "/" + APCACHE_LOOKUP_ACTION);
        prefixedOnly.setParameter("efmfid", "99");
        assertThat(ApCacheLookupParameterResolver.resolveFid(prefixedOnly, eFormDataDao)).isEqualTo("99");
    }

    @Test
    void shouldSignalSavedFormNonOracleRefusal_whenFdidNamesMissingRow() {
        when(eFormDataDao.find(Integer.valueOf(500))).thenReturn(null);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/" + APCACHE_LOOKUP_ACTION);
        request.setParameter("fdid", "500");

        assertThat(ApCacheLookupParameterResolver.namesSavedForm(request)).isTrue();
        assertThat(ApCacheLookupParameterResolver.resolveFid(request, eFormDataDao)).isNull();
    }

    @Test
    void shouldPreferSavedFormPatientOverQueryParam_whenFdidResolvesSavedRow() {
        EFormData saved = new EFormData();
        saved.setFormId(18);
        saved.setDemographicId(77);
        when(eFormDataDao.find(Integer.valueOf(501))).thenReturn(saved);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/" + APCACHE_LOOKUP_ACTION);
        request.setParameter("fdid", "501");
        request.setParameter("demographic_no", "999");

        assertThat(ApCacheLookupParameterResolver.resolveFid(request, eFormDataDao)).isEqualTo("18");
        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(request, eFormDataDao)).isEqualTo("77");
    }

    @Test
    void shouldHandleLiteralNullDemographicAndEnforcePatientAccess_inMayReadPatient() {
        MockHttpServletRequest noPatientReq = new MockHttpServletRequest("GET", "/" + APCACHE_LOOKUP_ACTION);
        noPatientReq.setParameter("fid", "10");
        noPatientReq.setParameter("demographic_no", "null");
        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(noPatientReq, eFormDataDao)).isNull();

        LoggedInInfo loggedInInfo = buildLoggedInInfo("999998");
        assertThat(ApCacheLookupParameterResolver.mayReadPatient(securityInfoManager, loggedInInfo, null)).isTrue();
        assertThat(ApCacheLookupParameterResolver.mayReadPatient(securityInfoManager, loggedInInfo, "null")).isTrue();
        assertThat(ApCacheLookupParameterResolver.mayReadPatient(securityInfoManager, loggedInInfo, "abc")).isFalse();

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, 42)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 42)).thenReturn(true);
        assertThat(ApCacheLookupParameterResolver.mayReadPatient(securityInfoManager, loggedInInfo, "42")).isTrue();

        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 43)).thenReturn(false);
        assertThat(ApCacheLookupParameterResolver.mayReadPatient(securityInfoManager, loggedInInfo, "43")).isFalse();
    }

    @Test
    void shouldThrowSecurityException_whenSignatureControlLacksSessionOrWritePrivilege() {
        MockHttpServletRequest unauthRequest = new MockHttpServletRequest("GET", "/library/eforms/signatureControl");

        {
            SignatureControlController action = newController(SignatureControlController.class);
            assertThatThrownBy(() -> DeclaredRights.check(action, "show", securityInfoManager, unauthRequest)).isInstanceOf(SecurityException.class);
        }

        MockHttpServletRequest readOnlyRequest = authenticatedRequest("GET", "/library/eforms/signatureControl");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(false);

        {
            SignatureControlController action = newController(SignatureControlController.class);
            assertThatThrownBy(() -> DeclaredRights.check(action, "show", securityInfoManager, readOnlyRequest)).isInstanceOf(SecurityException.class);
        }
    }

    @Test
    void shouldReturnMethodNotAllowedWithAllowHeader_whenSignatureControlReceivesPost() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("POST", "/library/eforms/signatureControl");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(true);

        DeclaredMethods.refuse(newController(SignatureControlController.class), "show", request, response);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
    }

    @Test
    void shouldReturnSuccess_whenSignatureControlReceivesAuthorizedGet() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("GET", "/library/eforms/signatureControl");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(true);

        String result = PageRequests.answer(newController(SignatureControlController.class), "show", securityInfoManager,
                request, new MockHttpServletResponse());
        assertThat(result).isEqualTo("library/eforms/signatureControl");
    }

    @Test
    void shouldReturnMethodNotAllowedAndBadRequest_whenTabletSignatureReceivesInvalidMethodOrDemographic()
            throws Exception {
        MockHttpServletRequest postRequest = authenticatedRequest("POST", "/signature_pad/tabletSignature");
        MockHttpServletResponse postResponse = new MockHttpServletResponse();

        {
            DeclaredMethods.refuse(newController(TabletSignatureController.class), "show", postRequest, postResponse);
            assertThat(postResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(postResponse.getHeader("Allow")).isEqualTo("GET, HEAD");
        }

        MockHttpServletRequest badDemoReq = authenticatedRequest("GET", "/signature_pad/tabletSignature");
        badDemoReq.setParameter("demographicNo", "not-a-number");
        MockHttpServletResponse badDemoResp = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(true);

        {
            TabletSignatureController pad = newController(TabletSignatureController.class);
            assertThatThrownBy(() -> PageRequests.call(pad, "show", badDemoReq, badDemoResp))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            refused -> assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
    }

    @Test
    void shouldPopulateCaptureAttributes_whenTabletSignatureReceivesAuthorizedEformGet() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("GET", "/signature_pad/tabletSignature");
        request.setParameter("demographicNo", "42");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), eq("42")))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(42)))
                .thenReturn(true);

        String result = PageRequests.call(newController(TabletSignatureController.class), "show", request, response);
        assertThat(result).isEqualTo("signature_pad/tabletSignature");
        SignatureCaptureViewModel page = (SignatureCaptureViewModel) request.getAttribute("page");
        assertThat(page.requestId()).isNotBlank();
        assertThat(page.module()).isEqualTo("E_FORM");
        assertThat(page.patient()).isEqualTo(42);
    }

    private static LoggedInInfo buildLoggedInInfo(String providerNo) {
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn(providerNo);
        loggedInInfo.setLoggedInProvider(provider);
        loggedInInfo.setLoggedInSecurity(mock(Security.class));
        return loggedInInfo;
    }

    private static MockHttpServletRequest authenticatedRequest(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", buildLoggedInInfo("999998"));
        request.setSession(session);
        return request;
    }
}
