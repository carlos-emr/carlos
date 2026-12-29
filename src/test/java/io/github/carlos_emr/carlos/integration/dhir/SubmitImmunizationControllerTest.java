/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhir;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.*;

import static org.assertj.core.api.Assertions.*;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.DHIRSubmissionManager;
import org.hl7.fhir.dstu3.model.Bundle;
import org.hl7.fhir.dstu3.model.Immunization;
import org.hl7.fhir.dstu3.model.Patient;
import java.util.HashMap;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

@DisplayName("SubmitImmunizationController")
@Tag("unit")
@Tag("prevention")
class SubmitImmunizationControllerTest extends CarlosWebTestBase {

    @BeforeEach
    void configureRequest() {
        mockRequest.setMethod("POST");
    }

    @Test
    void shouldRefuseUnrelatedPatients_beforeConnectingOrAuditing() {
        var transport = mock(DhirSubmissionService.class);
        var audit = mock(DHIRSubmissionManager.class);
        replaceSpringUtilsBean(DHIRSubmissionManager.class, audit);
        stage();
        assertThatThrownBy(() -> executeAction(new SubmitImmunizationController(mockSecurityInfoManager, transport, registered(DHIRSubmissionManager.class))))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(transport, audit);
    }

    private void stage() {
        allowPrivilege("_prevention", "w");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        var bundle = new Bundle();
        bundle.setId("unit-id");
        bundle.addEntry().setResource(new Patient().setId("91"));
        bundle.addEntry().setResource(new Immunization().setId("37"));
        var bundles = new HashMap<String, Bundle>();
        bundles.put("unit-id", bundle);
        mockSession.setAttribute("bundles", bundles);
        mockSession.setAttribute("oneIdEmail", "actor@example.invalid");
        mockSession.setAttribute("delegateOneIdEmail", "delegate@example.invalid");
        mockSession.setAttribute("oneid_token", "synthetic");
        addRequestParameter("uuid", "unit-id");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldClaimTheBundleOnce_andKeepASafeOutcomeOnTimeout(boolean succeeds) throws Exception {
        stage();
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 91)).thenReturn(true);
        var transport = mock(DhirSubmissionService.class);
        var audit = mock(DHIRSubmissionManager.class);
        replaceSpringUtilsBean(DHIRSubmissionManager.class, audit);
        when(audit.claim(anyList())).thenReturn(true);
        var submission = when(transport.submit(any(), any(), anyString(), eq("delegate@example.invalid"), eq("synthetic")));
        if (succeeds) submission.thenReturn(new DhirSubmissionService.Receipt("tx", "response"));
        else submission.thenThrow(new java.net.SocketTimeoutException("synthetic"));
        try (var properties = mockStatic(CarlosProperties.class)) {
            var config = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            when(config.getProperty("backendEconsultUrl")).thenReturn("https://example.invalid");
            when(config.getProperty("dhir.url")).thenReturn("https://registry.invalid");
            when(config.getProperty("dhir.timeout", "60")).thenReturn("10");
            var action = new SubmitImmunizationController(mockSecurityInfoManager, transport, registered(DHIRSubmissionManager.class));
            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("dhirSubmitted")).isEqualTo(succeeds);
            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("dhirSubmitted")).isEqualTo(false);
            verify(audit).claim(argThat(rows -> rows.size() == 1 && rows.getFirst().getPreventionId() == 37
                    && rows.getFirst().getDemographicNo() == 91));
            verify(audit, times(succeeds ? 1 : 0)).acknowledge(anyList(), eq("tx"), eq("response"));
            verify(transport).submit(any(), any(), anyString(), anyString(), anyString());
        }
    }

    @Test
    void shouldRecordRejectionAndRequireFreshReview_whenTheRegistryRefusesTheBundle() throws Exception {
        stage();
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 91)).thenReturn(true);
        var transport = mock(DhirSubmissionService.class);
        var audit = mock(DHIRSubmissionManager.class);
        replaceSpringUtilsBean(DHIRSubmissionManager.class, audit);
        when(audit.claim(anyList())).thenReturn(true);
        when(transport.submit(any(), any(), anyString(), anyString(), anyString()))
                .thenReturn(new DhirSubmissionService.Receipt(null, null, true));
        try (var properties = mockStatic(CarlosProperties.class)) {
            var config = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            when(config.getProperty("backendEconsultUrl")).thenReturn("https://example.invalid");
            when(config.getProperty("dhir.url")).thenReturn("https://registry.invalid");
            when(config.getProperty("dhir.timeout", "60")).thenReturn("10");
            var action = new SubmitImmunizationController(mockSecurityInfoManager, transport, registered(DHIRSubmissionManager.class));
            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("dhirSubmitted")).isEqualTo(false);
            assertThat(mockRequest.getAttribute("dhirRejected")).isEqualTo(true);
            assertThat(mockRequest.getAttribute("dhirPending")).isNull();
            verify(audit).reject(argThat(rows -> rows.size() == 1 && rows.getFirst().getPreventionId() == 37));
            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            verify(transport).submit(any(), any(), anyString(), anyString(), anyString());
        }
    }

    @Test
    void shouldRetryTheSameReview_whenLocalEncodingFails() throws Exception {
        stage();
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 91)).thenReturn(true);
        var transport = org.mockito.Mockito.spy(new DhirSubmissionService());
        var audit = mock(DHIRSubmissionManager.class);
        replaceSpringUtilsBean(DHIRSubmissionManager.class, audit);
        when(audit.claim(anyList())).thenReturn(true);
        org.mockito.Mockito.doCallRealMethod().doReturn(new DhirSubmissionService.Receipt("tx", "response"))
                .when(transport).submit(any(), any(), eq("unit-id"), anyString(), anyString());
        try (var encoding = mockStatic(io.github.carlos_emr.carlos.integration.fhir.api.DHIR.class);
             var properties = mockStatic(CarlosProperties.class)) {
            encoding.when(() -> io.github.carlos_emr.carlos.integration.fhir.api.DHIR.encodeSubmission(
                    any(), anyString(), eq("unit-id"))).thenThrow(new IllegalStateException("encoding failed"));
            var config = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            when(config.getProperty("backendEconsultUrl")).thenReturn("https://example.invalid");
            when(config.getProperty("dhir.url")).thenReturn("https://registry.invalid");
            when(config.getProperty("dhir.timeout", "60")).thenReturn("10");
            var action = new SubmitImmunizationController(mockSecurityInfoManager, transport, registered(DHIRSubmissionManager.class));
            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("dhirSubmitted")).isEqualTo(false);
            assertThat(mockRequest.getAttribute("dhirNotSent")).isEqualTo(true);
            assertThat(mockRequest.getAttribute("dhirPending")).isNull();
            verify(audit).release(argThat(rows -> rows.size() == 1 && rows.getFirst().getPreventionId() == 37));
            assertThat(((java.util.Map<?, ?>) mockSession.getAttribute("bundles")).containsKey("unit-id")).isTrue();
            encoding.verify(() -> io.github.carlos_emr.carlos.integration.fhir.api.DHIR.encodeSubmission(
                    any(), anyString(), eq("unit-id")));
            org.mockito.Mockito.verify(transport, org.mockito.Mockito.never()).client(any());
            mockRequest.removeAttribute("dhirNotSent");
            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("dhirSubmitted")).isEqualTo(true);
            verify(audit, times(2)).claim(anyList());
            verify(audit).acknowledge(anyList(), eq("tx"), eq("response"));
            verify(transport, times(2)).submit(any(), any(), eq("unit-id"), anyString(), anyString());
        }
    }

    @Test
    void shouldReleaseTheClaimAndKeepTheReview_whenNothingReachedTheRegistry() throws Exception {
        stage();
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 91)).thenReturn(true);
        var transport = mock(DhirSubmissionService.class);
        var audit = mock(DHIRSubmissionManager.class);
        replaceSpringUtilsBean(DHIRSubmissionManager.class, audit);
        when(audit.claim(anyList())).thenReturn(true);
        when(transport.submit(any(), any(), eq("unit-id"), anyString(), anyString()))
                .thenReturn(DhirSubmissionService.Receipt.notDelivered())
                .thenReturn(new DhirSubmissionService.Receipt("tx", "response"));
        try (var properties = mockStatic(CarlosProperties.class)) {
            var config = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            when(config.getProperty("backendEconsultUrl")).thenReturn("https://example.invalid");
            when(config.getProperty("dhir.url")).thenReturn("https://registry.invalid");
            when(config.getProperty("dhir.timeout", "60")).thenReturn("10");
            var action = new SubmitImmunizationController(mockSecurityInfoManager, transport, registered(DHIRSubmissionManager.class));
            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("dhirSubmitted")).isEqualTo(false);
            assertThat(mockRequest.getAttribute("dhirNotSent")).isEqualTo(true);
            assertThat(mockRequest.getAttribute("dhirPending")).isNull();
            verify(audit).release(argThat(rows -> rows.size() == 1 && rows.getFirst().getPreventionId() == 37));
            assertThat(((java.util.Map<?, ?>) mockSession.getAttribute("bundles")).containsKey("unit-id")).isTrue();
            mockRequest.removeAttribute("dhirNotSent");
            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("dhirSubmitted")).isEqualTo(true);
            verify(audit, times(2)).claim(anyList());
            verify(audit).acknowledge(anyList(), eq("tx"), eq("response"));
            verify(transport, times(2)).submit(any(), any(), eq("unit-id"), anyString(), anyString());
        }
    }

    @Test
    void shouldKeepThePendingClaim_whenReleaseCannotBeRecorded() throws Exception {
        stage();
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 91)).thenReturn(true);
        var transport = mock(DhirSubmissionService.class);
        var audit = mock(DHIRSubmissionManager.class);
        replaceSpringUtilsBean(DHIRSubmissionManager.class, audit);
        when(audit.claim(anyList())).thenReturn(true);
        doThrow(new jakarta.persistence.PersistenceException("synthetic")).when(audit).release(anyList());
        when(transport.submit(any(), any(), anyString(), anyString(), anyString()))
                .thenReturn(DhirSubmissionService.Receipt.notDelivered());
        try (var properties = mockStatic(CarlosProperties.class)) {
            var config = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            when(config.getProperty("backendEconsultUrl")).thenReturn("https://example.invalid");
            when(config.getProperty("dhir.url")).thenReturn("https://registry.invalid");
            when(config.getProperty("dhir.timeout", "60")).thenReturn("10");
            var action = new SubmitImmunizationController(mockSecurityInfoManager, transport, registered(DHIRSubmissionManager.class));
            assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("dhirPending")).isEqualTo(true);
            assertThat(mockRequest.getAttribute("dhirNotSent")).isNull();
            assertThat(((java.util.Map<?, ?>) mockSession.getAttribute("bundles")).containsKey("unit-id")).isFalse();
            executeAction(action);
            verify(transport).submit(any(), any(), anyString(), anyString(), anyString());
        }
    }

    @Test
    @DisplayName("should return SUCCESS when _prevention write privilege granted")
    void shouldReturnSuccess_whenWritePrivilegeGranted() throws Exception {
        allowPrivilege("_prevention", "w");
        assertThat(executeAction(newController(SubmitImmunizationController.class)))
                .isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    @DisplayName("should throw SecurityException when _prevention write privilege denied")
    void shouldThrowSecurityException_whenWritePrivilegeDenied() {
        denyPrivilege("_prevention", "w");
        assertThatThrownBy(() -> executeAction(newController(SubmitImmunizationController.class)))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_prevention");
    }

    @Test
    @DisplayName("should throw SecurityException when session has no LoggedInInfo")
    void shouldThrowSecurityException_whenSessionMissingLoggedInInfo() {
        String loggedInInfoKey = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
        mockSession.removeAttribute(loggedInInfoKey);

        assertThatThrownBy(() -> executeAction(newController(SubmitImmunizationController.class)))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_prevention)");
    }

    @Test
    void shouldRetainReviewAfterFailedClaim_andNeverRepeatAfterAcceptance() throws Exception {
        stage();
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 91)).thenReturn(true);
        var transport = mock(DhirSubmissionService.class);
        var audit = mock(DHIRSubmissionManager.class);
        replaceSpringUtilsBean(DHIRSubmissionManager.class, audit);
        var failure = new jakarta.persistence.PersistenceException("synthetic");
        when(audit.claim(anyList())).thenThrow(failure).thenReturn(true);
        when(transport.submit(any(), any(), anyString(), anyString(), anyString()))
                .thenReturn(new DhirSubmissionService.Receipt("tx", "response"));
        doThrow(failure).when(audit).acknowledge(anyList(), eq("tx"), eq("response"));
        try (var properties = mockStatic(CarlosProperties.class)) {
            var config = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            when(config.getProperty("backendEconsultUrl")).thenReturn("https://example.invalid");
            when(config.getProperty("dhir.url")).thenReturn("https://registry.invalid");
            when(config.getProperty("dhir.timeout", "60")).thenReturn("10");
            var action = new SubmitImmunizationController(mockSecurityInfoManager, transport, registered(DHIRSubmissionManager.class));
            executeAction(action);
            assertThat(mockRequest.getAttribute("dhirRetry")).isEqualTo(true);
            verifyNoInteractions(transport);
            mockRequest.removeAttribute("dhirRetry");
            executeAction(action);
            assertThat(mockRequest.getAttribute("dhirSubmitted")).isEqualTo(true);
            assertThat(mockRequest.getAttribute("dhirPending")).isEqualTo(true);
            executeAction(action);
            verify(transport).submit(any(), any(), anyString(), anyString(), anyString());
        }
    }
}
