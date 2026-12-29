/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralWorkflowService;
import io.github.carlos_emr.carlos.integration.ereferral.web.ConvertEConsultToReferralController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ConvertEConsultToReferralForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.ReconcileEReferralCorrectionController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ReconcileEReferralCorrectionForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.RevokeEReferralRequestController;
import io.github.carlos_emr.carlos.integration.ereferral.web.RevokeEReferralRequestForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.SaveEReferralSettingsController;
import io.github.carlos_emr.carlos.integration.ereferral.web.SaveEReferralSettingsForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.SendEReferralMessageController;
import io.github.carlos_emr.carlos.integration.ereferral.web.SendEReferralMessageForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralDetailController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralDetailForm;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/** Verifies the detail page and POST responses for Ontario clinician workflow actions. */
@Tag("unit")
class EReferralWorkflowActionUnitTest {

    private final SmartFeatureAvailability availability = new SmartFeatureAvailability(() -> "ON");
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final CaseManagementManager programs = mock(CaseManagementManager.class);
    private final EReferralRequestDao requests = mock(EReferralRequestDao.class);
    private final EReferralRequest referral = new EReferralRequest();
    private final LoggedInInfo staff = new LoggedInInfo();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void bindClinician() {
        staff.setLoggedInProvider(new Provider("999998"));
        request.getSession().setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
        request.setContextPath("/carlos");
        referral.setFhirServiceRequestId("FAKE-workflow");
        referral.setId(1L);
        referral.setDemographicNo(1001);
        when(requests.findByFhirServiceRequestId("FAKE-workflow")).thenReturn(Optional.of(referral));
        when(security.hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", "1001")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(staff, 1001)).thenReturn(true);
        when(programs.isClientInProgramDomain("999998", "1001")).thenReturn(true);
    }

    @ParameterizedTest
    @CsvSource({
            "EREFERRAL,active,                  false,true, true, false,false",
            "ECONSULT, active,                  false,true, true, true, false",
            "EREFERRAL,data-correction-pending, false,true, true, false,true",
            "ECONSULT, data-correction-pending, false,true, true, true, true",
            "ECONSULT, data-correction-pending, true, true, false,false,false",
            "ECONSULT, data-correction-pending, false,false,false,false,false",
            "ECONSULT, completed,               false,true, true, false,false",
            "ECONSULT, rejected,                false,true, true, false,false",
            "ECONSULT, revoked,                 false,true, false,false,false",
            "ECONSULT, entered-in-error,        false,true, false,false,false",
            "EREFERRAL,REVOKED,                 false,true, false,false,false",
            "EREFERRAL,Entered-In-Error,        false,true, false,false,false"
    })
    void shouldShowOnlyApplicableActions(String kind, String status, boolean revoked, boolean write,
            boolean canSend, boolean canConvert, boolean canReconcile) throws IOException {
        request.setMethod("GET");
        referral.setWorkflowKind(kind);
        referral.setStatus(status);
        referral.setPayloadJson("""
                    {"resourceType":"Bundle","type":"message","entry":[
                      {"resource":{"resourceType":"MessageHeader","id":"FAKE-source-message",
                        "eventCoding":{"code":"notify-data-correction"}}},
                      {"resource":{"resourceType":"ServiceRequest","id":"FAKE-workflow","status":"active","intent":"order"}}
                    ]}
                    """);
        referral.setRevoked(revoked);
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "r", (String) null)).thenReturn(true);
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "r", "1001")).thenReturn(true);
        when(security.hasPrivilegeReadOnly(staff, SmartPrivileges.CON, "w", (String) null)).thenReturn(write);
        when(security.hasPrivilegeReadOnly(staff, SmartPrivileges.CON, "w", "1001")).thenReturn(write);
        var config = new EReferralConfig();
        config.setEnabled(true);
        config.setDirectMessagingEnabled(true);
        config.setPccgEndpointUrl("HTTPS://partner.example.test/fhir");
        var settings = mock(EReferralConfigDao.class);
        when(settings.findSingleton()).thenReturn(Optional.of(config));
        var action = newController(ViewEReferralDetailController.class, security, availability, requests,
                mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class), settings,
                new io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService(), programs, mock(ConsultationRequestDao.class));
        ViewEReferralDetailForm form = new ViewEReferralDetailForm();
        form.setServiceRequestId("FAKE-workflow");

        assertThat(action.execute(request, response, form)).isEqualTo("success");
        assertThat(request.getAttribute("ereferralCanWrite")).isEqualTo(write);
        assertThat(request.getAttribute("ereferralCanSend")).isEqualTo(canSend);
        assertThat(request.getAttribute("ereferralCanConvert")).isEqualTo(canConvert);
        assertThat(request.getAttribute("ereferralCanReconcile")).isEqualTo(canReconcile);
        assertThat(request.getAttribute("ereferralCorrectionMessageId")).isEqualTo(
                canReconcile ? "FAKE-source-message" : null);
        assertThat(request.getAttribute("ereferralCorrectionVersion")).isEqualTo(
                canReconcile ? EReferralWorkflowService.pendingReview(referral).orElseThrow().version() : null);
        config.setPccgEndpointUrl("/gateway");
        assertThat(action.execute(request, response, form)).isEqualTo("success");
        assertThat(request.getAttribute("ereferralMessagesDelivered")).isEqualTo(false);
        assertThat(request.getAttribute("ereferralCanSend")).isEqualTo(canSend);
    }

    @ParameterizedTest
    @CsvSource({
            "https://partner.example.test/fhir?tenant=on, 400, false",
            "https://partner.example.test/fhir?,          400, false",
            "/gateway/pccg/v1,                            400, false",
            "hTtPs://partner.example.test:8443/Fhir,      303, true"
    })
    void shouldValidateDirectEndpointBeforeSavingSettings(String endpoint, int status, boolean direct)
            throws IOException {
        request.setMethod("POST");
        when(security.hasPrivilege(staff, SmartPrivileges.EREFERRAL_ADMIN, "w", (String) null)).thenReturn(true);
        var settings = mock(EReferralConfigDao.class);
        var config = new EReferralConfig();
        when(settings.findSingletonForUpdate()).thenReturn(Optional.of(config));
        var credential = mock(io.github.carlos_emr.carlos.integration.ereferral.service.EReferralPartnerCredentialService.class);
        when(credential.isStored()).thenReturn(true);
        var action = new SaveEReferralSettingsController(security, availability, providerOf(settings),
                providerOf(org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao.class)),
                providerOf(credential), providerOf(new io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator()),
                providerOf(mock(SmartAuditService.class)), java.time.Clock.systemUTC(), mock(PlatformTransactionManager.class));
        SaveEReferralSettingsForm form = new SaveEReferralSettingsForm();
        form.setEnabled(true);
        form.setDirectMessagingEnabled(true);
        form.setFhirBaseUrl("https://emr.example.test/fhir");
        form.setPccgEndpointUrl(endpoint);

        try (var log = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            action.execute(request, response, form);
        }

        assertThat(response.getStatus()).isEqualTo(status);
        if (status == 400) {
            verifyNoInteractions(settings);
        } else {
            verify(settings).saveOrUpdate(config);
            assertThat(config.getPccgEndpointUrl()).isEqualTo(endpoint);
            assertThat(config.directPartnerEndpoint().isPresent()).isEqualTo(direct);
        }
    }

    @Test
    void shouldRejectClarificationWithoutRecordingIt_whenLegacyEndpointHasQuery() throws IOException {
        request.setMethod("POST");
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "w", (String) null)).thenReturn(true);
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "w", "1001")).thenReturn(true);
        referral.setStatus("active");
        when(requests.findByFhirServiceRequestIdForUpdate("FAKE-workflow")).thenReturn(Optional.of(referral));
        var config = new EReferralConfig();
        config.setEnabled(true);
        config.setDirectMessagingEnabled(true);
        config.setPccgEndpointUrl("https://partner.example.test/fhir?tenant=on");
        var settings = mock(EReferralConfigDao.class);
        when(settings.findSingleton()).thenReturn(Optional.of(config));
        var communications = mock(EReferralCommunicationDao.class);
        var messages = mock(EReferralMessageLogDao.class);
        var action = newController(SendEReferralMessageController.class,
                security, availability, settings, requests, communications, messages, programs, mock(PlatformTransactionManager.class));
        SendEReferralMessageForm form = new SendEReferralMessageForm();
        form.setServiceRequestId("FAKE-workflow");
        form.setMessageText("FAKE clarification");

        action.execute(request, response, form);

        assertThat(response.getStatus()).isEqualTo(409);
        verify(settings).findSingleton();
        verifyNoInteractions(communications, messages);
    }

    @Test
    void shouldReportMissingRevocation_whenLockedLookupDoesNotMatchExactId() throws IOException {
        request.setMethod("POST");
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "w", (String) null)).thenReturn(true);
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "w", "1001")).thenReturn(true);
        referral.setFhirServiceRequestId("fake-workflow");
        var revocations = mock(EReferralRevocationService.class);
        when(revocations.revokeAndErasePhi(eq("FAKE-workflow"), eq("999998"), isNull(), anyString(), eq(true)))
                .thenReturn(new EReferralRevocationService.RevocationReceipt("FAKE-workflow", false, 0, 0, null, false));
        var action = new RevokeEReferralRequestController(security, availability, providerOf(requests), providerOf(revocations), programs);
        RevokeEReferralRequestForm form = new RevokeEReferralRequestForm();
        form.setServiceRequestId("FAKE-workflow");
        action.execute(request, response, form);
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Location")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    void shouldRedirectOnlyAfterSuccessfulTransition(boolean convert, boolean changed) throws IOException {
        request.setMethod("POST");
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "w", (String) null)).thenReturn(true);
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "w", "1001")).thenReturn(true);
        var workflow = mock(EReferralWorkflowService.class);
        if (convert) {
            when(workflow.convertToReferral(referral, "999998")).thenReturn(changed);
            var action = new ConvertEConsultToReferralController(security, availability, providerOf(requests), providerOf(workflow), programs);
            ConvertEConsultToReferralForm form = new ConvertEConsultToReferralForm();
            form.setServiceRequestId("FAKE-workflow");
            action.execute(request, response, form);
        } else {
            when(workflow.reconcileCorrection(referral, "999998", "FAKE-version")).thenReturn(changed);
            var action = new ReconcileEReferralCorrectionController(security, availability, providerOf(requests),
                    providerOf(org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService.class)),
                    providerOf(mock(SmartAuditService.class)), providerOf(workflow), programs);
            ReconcileEReferralCorrectionForm actionForm = new ReconcileEReferralCorrectionForm();
            actionForm.setCorrectionVersion("FAKE-version");
            actionForm.setServiceRequestId("FAKE-workflow");
            action.execute(request, response, actionForm);
        }
        assertThat(response.getStatus()).isEqualTo(changed ? 303 : 409);
        assertThat(response.getHeader("Location")).isEqualTo(
                changed ? "/carlos/ereferral/viewDetail?serviceRequestId=FAKE-workflow" : null);
    }
}
