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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralPartnerCredentialService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralWorkflowService;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralAdministrationController;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralController;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralWorkflowController;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;


/** Verifies the detail page and POST responses for Ontario clinician workflow actions. */
@Tag("unit")
class EReferralWorkflowActionUnitTest {

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final CaseManagementManager programs = mock(CaseManagementManager.class);
    private final EReferralRequestDao requests = mock(EReferralRequestDao.class);
    private final EReferralRequest referral = new EReferralRequest();
    private final LoggedInInfo staff = new LoggedInInfo();

    @BeforeEach
    void bindClinician() {
        staff.setLoggedInProvider(new Provider("999998"));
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
            boolean canSend, boolean canConvert, boolean canReconcile) throws Exception {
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
        var pages = IntegrationPages.of(EReferralController.class, security, requests,
                mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                mock(EReferralMessageLogDao.class), mock(DemographicDao.class), settings,
                new SdcQuestionnaireService(), programs, mock(ConsultationRequestDao.class)).as(staff);

        pages.get("/ereferral/viewDetail", "serviceRequestId", "FAKE-workflow");
        assertThat(pages.page()).isEqualTo("integration/ereferral/detail");
        assertThat(pages.attribute("ereferralCanWrite")).isEqualTo(write);
        assertThat(pages.attribute("ereferralCanSend")).isEqualTo(canSend);
        assertThat(pages.attribute("ereferralCanConvert")).isEqualTo(canConvert);
        assertThat(pages.attribute("ereferralCanReconcile")).isEqualTo(canReconcile);
        assertThat(pages.attribute("ereferralCorrectionMessageId")).isEqualTo(
                canReconcile ? "FAKE-source-message" : null);
        assertThat(pages.attribute("ereferralCorrectionVersion")).isEqualTo(
                canReconcile ? EReferralWorkflowService.pendingReview(referral).orElseThrow().version() : null);
        config.setPccgEndpointUrl("/gateway");
        pages.get("/ereferral/viewDetail", "serviceRequestId", "FAKE-workflow");
        assertThat(pages.page()).isEqualTo("integration/ereferral/detail");
        assertThat(pages.attribute("ereferralMessagesDelivered")).isEqualTo(false);
        assertThat(pages.attribute("ereferralCanSend")).isEqualTo(canSend);
    }

    @ParameterizedTest
    @ValueSource(strings = {SmartPrivileges.CON, SmartPrivileges.EREFERRAL})
    void shouldOfferNoAction_whenWritingIsDeniedForThePatient(String denied) throws Exception {
        referral.setWorkflowKind("ECONSULT");
        referral.setStatus("active");
        when(security.hasPrivilege(any(), any(), eq("r"), any())).thenReturn(true);
        when(security.hasPrivilegeReadOnly(any(), any(), any(), any())).thenReturn(true);
        when(security.hasPatientDenial(staff, denied, "w", 1001, false)).thenReturn(true);
        var pages = IntegrationPages.of(EReferralController.class, security, requests,
                mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                mock(EReferralMessageLogDao.class), mock(DemographicDao.class), mock(EReferralConfigDao.class),
                new SdcQuestionnaireService(), programs, mock(ConsultationRequestDao.class)).as(staff);

        pages.get("/ereferral/viewDetail", "serviceRequestId", "FAKE-workflow");

        assertThat(pages.page()).isEqualTo("integration/ereferral/detail");
        assertThat(pages.attribute("ereferralCanWrite")).isEqualTo(false);
        assertThat(pages.attribute("ereferralCanSend")).isEqualTo(false);
        assertThat(pages.attribute("ereferralCanConvert")).isEqualTo(false);
    }

    @ParameterizedTest
    @CsvSource({
            "https://partner.example.test/fhir?tenant=on, 400, false",
            "https://partner.example.test/fhir?,          400, false",
            "/gateway/pccg/v1,                            400, false",
            "hTtPs://partner.example.test:8443/Fhir,      302, true"
    })
    void shouldValidateDirectEndpointBeforeSavingSettings(String endpoint, int status, boolean direct)
            throws Exception {
        when(security.hasPrivilege(staff, SmartPrivileges.EREFERRAL_ADMIN, "w", (String) null)).thenReturn(true);
        var settings = mock(EReferralConfigDao.class);
        var config = new EReferralConfig();
        when(settings.findSingletonForUpdate()).thenReturn(Optional.of(config));
        var credential = mock(EReferralPartnerCredentialService.class);
        when(credential.isStored()).thenReturn(true);
        var pages = IntegrationPages.of(EReferralAdministrationController.class, security, settings,
                mock(EReferralMessageLogDao.class), credential, new SmartOriginValidator(),
                mock(SmartAuditService.class), Clock.systemUTC()).as(staff);

        try (var log = mockStatic(LogAction.class)) {
            pages.post("/admin/ereferral/saveSettings", "enabled", "true", "directMessagingEnabled", "true",
                    "fhirBaseUrl", "https://emr.example.test/fhir", "pccgEndpointUrl", endpoint);
        }

        assertThat(pages.response().getStatus()).isEqualTo(status);
        if (status == 400) {
            verifyNoInteractions(settings);
        } else {
            verify(settings).saveOrUpdate(config);
            assertThat(config.getPccgEndpointUrl()).isEqualTo(endpoint);
            assertThat(config.directPartnerEndpoint().isPresent()).isEqualTo(direct);
        }
    }

    @Test
    void shouldRejectClarificationWithoutRecordingIt_whenLegacyEndpointHasQuery() throws Exception {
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
        var pages = IntegrationPages.of(EReferralWorkflowController.class,
                security, settings, requests, communications, messages, programs, Clock.systemUTC()).as(staff);

        var response = pages.post("/ereferral/sendMessage",
                "serviceRequestId", "FAKE-workflow", "messageText", "FAKE clarification");

        assertThat(response.getStatus()).isEqualTo(409);
        verify(settings).findSingleton();
        verifyNoInteractions(communications, messages);
    }

    @Test
    void shouldReportMissingRevocation_whenLockedLookupDoesNotMatchExactId() throws Exception {
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "w", (String) null)).thenReturn(true);
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "w", "1001")).thenReturn(true);
        referral.setFhirServiceRequestId("fake-workflow");
        var revocations = mock(EReferralRevocationService.class);
        when(revocations.revokeAndErasePhi(eq("FAKE-workflow"), eq("999998"), isNull(), anyString(), eq(true)))
                .thenReturn(new EReferralRevocationService.RevocationReceipt("FAKE-workflow", false, 0, 0, null, false));
        var response = IntegrationPages.of(EReferralWorkflowController.class, security, requests, revocations, programs)
                .as(staff).post("/ereferral/revokeRequest", "serviceRequestId", "FAKE-workflow");
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Location")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    void shouldRedirectOnlyAfterSuccessfulTransition(boolean convert, boolean changed) throws Exception {
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "w", (String) null)).thenReturn(true);
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "w", "1001")).thenReturn(true);
        var workflow = mock(EReferralWorkflowService.class);
        when(workflow.convertToReferral(referral, "999998")).thenReturn(changed);
        when(workflow.reconcileCorrection(referral, "999998", "FAKE-version")).thenReturn(changed);
        var pages = IntegrationPages.of(EReferralWorkflowController.class, security, requests, workflow, programs).as(staff);

        var response = convert
                ? pages.post("/ereferral/convertToReferral", "serviceRequestId", "FAKE-workflow")
                : pages.post("/ereferral/reconcileCorrection", "serviceRequestId", "FAKE-workflow",
                        "correctionVersion", "FAKE-version");

        assertThat(response.getStatus()).isEqualTo(changed ? 302 : 409);
        assertThat(response.getHeader("Location")).isEqualTo(
                changed ? "/carlos/ereferral/viewDetail?serviceRequestId=FAKE-workflow" : null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"accept", "keep"})
    void shouldPointToTheAddressForADecision_whenOneIsSentToTheReview(String decision) throws Exception {
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "w", (String) null)).thenReturn(true);
        var workflow = mock(EReferralWorkflowService.class);

        var response = IntegrationPages.of(EReferralWorkflowController.class, security, workflow).as(staff)
                .post("/ereferral/reconcileCorrection", "serviceRequestId", "FAKE-workflow", "decision", decision);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(workflow, requests);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "accept, 2027-01-04T09:30, 2027-01-04T09:00, 302",
            "keep,   2027-01-04T09:30, '',               302",
            "keep,   2027-01-04T09:30, -,                302",
            "other,  2027-01-04T09:30, -,                400",
            "-,      2027-01-04T09:30, -,                400",
            "accept, yesterday,        -,                400",
            "accept, -,                -,                400",
            "accept, 2027-01-04T09:30, yesterday,        400"})
    void shouldDecideOnTheCorrectionThatThePageShowed(String decision, String received, String applied, int status)
            throws Exception {
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "w", (String) null)).thenReturn(true);
        when(security.hasPrivilege(staff, SmartPrivileges.CON, "w", "1001")).thenReturn(true);
        var corrections = mock(EReferralDirectMessagingService.class);
        when(corrections.decideOnCorrection(any(), any(), any(), anyBoolean(), any())).thenReturn(true);

        var response = IntegrationPages.of(EReferralWorkflowController.class, security, requests, corrections, programs)
                .as(staff).post("/ereferral/decideOnCorrection", "serviceRequestId", "FAKE-workflow",
                        "decision", decision, "correctionReceived", received, "contentApplied", applied);

        assertThat(response.getStatus()).isEqualTo(status);
        if (status == 302) {
            assertThat(response.getHeader("Location"))
                    .isEqualTo("/carlos/ereferral/viewDetail?serviceRequestId=FAKE-workflow");
            verify(corrections).decideOnCorrection("FAKE-workflow", LocalDateTime.of(2027, 1, 4, 9, 30),
                    "accept".equals(decision) ? LocalDateTime.of(2027, 1, 4, 9, 0) : null,
                    "accept".equals(decision), "999998");
        } else {
            verifyNoInteractions(corrections);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"sendMessage", "revokeRequest", "convertToReferral", "reconcileCorrection", "decideOnCorrection"})
    void shouldChangeNothing_byLinkOrOutsideOntario(String operation) throws Exception {
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        var pages = IntegrationPages.of(EReferralWorkflowController.class, security, requests).as(staff);

        assertThat(pages.get("/ereferral/" + operation, "serviceRequestId", "FAKE-workflow").getStatus()).isEqualTo(405);
        assertThat(pages.in("BC").post("/ereferral/" + operation, "serviceRequestId", "FAKE-workflow").getStatus())
                .isEqualTo(404);
        verifyNoInteractions(requests);
    }
}
