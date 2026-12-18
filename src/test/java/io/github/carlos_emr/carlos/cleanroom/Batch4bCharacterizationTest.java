/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.eform.ApCacheLookupParameterResolver;
import io.github.carlos_emr.carlos.library.eforms.gate.ViewSignatureControl2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.signature.gate.ViewTabletSignature2Action;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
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

/**
 * Pure black-box characterization tests for Track 1 Batch 4b (eForm APCache &amp; Signature Pad JSPs).
 *
 * <p>Verifies external Struts route mappings via {@link StrutsActionDispatchTestHarness}, the
 * non-oracle parameter and patient authorization contracts of {@link ApCacheLookupParameterResolver},
 * and the HTTP method/privilege/attribute contracts of {@link ViewSignatureControl2Action} and
 * {@link ViewTabletSignature2Action}.</p>
 *
 * @since 2026-12-18
 */
@Tag("unit")
class Batch4bCharacterizationTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private EFormDataDao eFormDataDao;

    @BeforeEach
    void setUpBatch4bMocks() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        eFormDataDao = createAndRegisterMock(EFormDataDao.class);
    }

    @Test
    void shouldResolveStrutsRoutes_forApCacheAndSignatureViews() throws Exception {
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(
                "struts-eform.xml", "eform/efmformapconfig_lookup"))
                .isPresent()
                .get()
                .asString()
                .isNotBlank();
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(
                "struts-integration.xml", "library/eforms/signatureControl"))
                .isPresent()
                .get()
                .asString()
                .isNotBlank();
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(
                "struts-integration.xml", "library/eforms/signatureControl.jsp"))
                .isPresent()
                .get()
                .asString()
                .isNotBlank();
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass(
                "struts-integration.xml", "signature_pad/tabletSignature"))
                .isPresent()
                .get()
                .asString()
                .isNotBlank();
    }

    @Test
    void shouldResolveFidWithPlainOverPrefixedPrecedence_whenBothProvided() {
        MockHttpServletRequest both = new MockHttpServletRequest("GET", "/eform/efmformapconfig_lookup");
        both.setParameter("fid", "12");
        both.setParameter("efmfid", "99");
        assertThat(ApCacheLookupParameterResolver.resolveFid(both)).isEqualTo("12");

        MockHttpServletRequest prefixedOnly = new MockHttpServletRequest("GET", "/eform/efmformapconfig_lookup");
        prefixedOnly.setParameter("efmfid", "99");
        assertThat(ApCacheLookupParameterResolver.resolveFid(prefixedOnly)).isEqualTo("99");
    }

    @Test
    void shouldSignalSavedFormNonOracleRefusal_whenFdidNamesMissingRow() {
        when(eFormDataDao.find(500)).thenReturn(null);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/eform/efmformapconfig_lookup");
        request.setParameter("fdid", "500");

        assertThat(ApCacheLookupParameterResolver.namesSavedForm(request)).isTrue();
        assertThat(ApCacheLookupParameterResolver.resolveFid(request)).isNull();
    }

    @Test
    void shouldPreferSavedFormPatientOverQueryParam_whenFdidResolvesSavedRow() {
        EFormData saved = new EFormData();
        saved.setFormId(18);
        saved.setDemographicId(77);
        when(eFormDataDao.find(501)).thenReturn(saved);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/eform/efmformapconfig_lookup");
        request.setParameter("fdid", "501");
        request.setParameter("demographic_no", "999");

        assertThat(ApCacheLookupParameterResolver.resolveFid(request)).isEqualTo("18");
        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(request)).isEqualTo("77");
    }

    @Test
    void shouldHandleLiteralNullDemographicAndEnforcePatientAccess_inMayReadPatient() {
        MockHttpServletRequest noPatientReq = new MockHttpServletRequest("GET", "/eform/efmformapconfig_lookup");
        noPatientReq.setParameter("fid", "10");
        noPatientReq.setParameter("demographic_no", "null");
        assertThat(ApCacheLookupParameterResolver.resolveDemographicNo(noPatientReq)).isNull();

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
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(unauthRequest);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            ViewSignatureControl2Action action = new ViewSignatureControl2Action();
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        }

        MockHttpServletRequest readOnlyRequest = authenticatedRequest("GET", "/library/eforms/signatureControl");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(false);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(readOnlyRequest);
            struts.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            ViewSignatureControl2Action action = new ViewSignatureControl2Action();
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        }
    }

    @Test
    void shouldReturnMethodNotAllowedWithAllowHeader_whenSignatureControlReceivesPost() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("POST", "/library/eforms/signatureControl");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(true);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            String result = new ViewSignatureControl2Action().execute();
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
        }
    }

    @Test
    void shouldReturnSuccess_whenSignatureControlReceivesAuthorizedGet() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("GET", "/library/eforms/signatureControl");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(true);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            String result = new ViewSignatureControl2Action().execute();
            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        }
    }

    @Test
    void shouldReturnMethodNotAllowedAndBadRequest_whenTabletSignatureReceivesInvalidMethodOrDemographic()
            throws Exception {
        MockHttpServletRequest postRequest = authenticatedRequest("POST", "/signature_pad/tabletSignature");
        MockHttpServletResponse postResponse = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(postRequest);
            struts.when(ServletActionContext::getResponse).thenReturn(postResponse);

            String result = new ViewTabletSignature2Action().execute();
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(postResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(postResponse.getHeader("Allow")).isEqualTo("GET, HEAD");
        }

        MockHttpServletRequest badDemoReq = authenticatedRequest("GET", "/signature_pad/tabletSignature");
        badDemoReq.setParameter("demographicNo", "not-a-number");
        MockHttpServletResponse badDemoResp = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(true);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(badDemoReq);
            struts.when(ServletActionContext::getResponse).thenReturn(badDemoResp);

            String result = new ViewTabletSignature2Action().execute();
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(badDemoResp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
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

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            String result = new ViewTabletSignature2Action().execute();
            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(request.getAttribute(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY))
                    .isInstanceOf(String.class)
                    .asString()
                    .isNotBlank();
            assertThat(request.getAttribute("captureModule")).isEqualTo("E_FORM");
            assertThat(request.getAttribute("capturePatient")).isEqualTo("42");
        }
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
