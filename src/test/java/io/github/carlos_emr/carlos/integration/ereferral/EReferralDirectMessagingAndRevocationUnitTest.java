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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageValidationException;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.pdf.EReferralPdfComposer;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralOutboundRetryDeliveryHandler;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralAppointments;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.ereferral.web.ConvertEConsultToReferral2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralPdfDownload2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.FhirProcessMessageDispatcher;
import io.github.carlos_emr.carlos.integration.ereferral.web.PrintEReferralPacket2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralDetail2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralWorkqueue2Action;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.hl7.fhir.r4.model.Address;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.Attachment;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.CodeType;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Location;
import org.hl7.fhir.r4.model.MessageHeader;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Practitioner;
import org.hl7.fhir.r4.model.PractitionerRole;
import org.hl7.fhir.r4.model.Quantity;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.StringType;
import org.hl7.fhir.r4.model.Task;
import org.hl7.fhir.r4.model.Type;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Clean-room unit tests for Ontario eReferral–eConsult FHIR R4 Direct Messaging
 * ({@code $process-message}), all 10+ IG events, idempotency, eConsult conversion, and mandatory
 * Revocation PHI erasure using synthetic {@code FAKE-*} data only.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("Track 2 Batch 11b — FHIR Direct Messaging ($process-message) & Revocation PHI Erasure")
@ExtendWith(MockInvocationReleaseExtension.class)
class EReferralDirectMessagingAndRevocationUnitTest {

    private static final String PARTNER_ADDRESS = "https://partner.example.test/$process-message";
    private static final String CANARY_NAME = "FAKE-CANARY-PATIENT-NAME";
    private static final String CANARY_HIN = "9991112222";
    private static final String OTHER_PATIENT_HIN = "8882223333";
    private static final String CANARY_REASON = "FAKE-CANARY-CLINICAL-REASON";
    private static final String CANARY_QR_ANSWER = "FAKE-CANARY-QUESTIONNAIRE-ANSWER";
    private static final String CANARY_COMM = "FAKE-CANARY-COMMUNICATION-MESSAGE";

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-21T07:05:00Z"), ZoneOffset.UTC);
    private final AtomicLong seq = new AtomicLong(100);

    private Map<String, EReferralRequest> requestStore;
    private Map<String, EReferralMessageLog> msgLogStore;
    private Map<String, EReferralCommunication> commStore;
    private Map<String, EReferralQuestionnaireResponse> qrStore;
    private Map<Long, Boolean> needsToBeSeenStore;
    private Map<Integer, String> chartHins;

    private SmartFeatureAvailability onAvailability;
    private SmartPlatformConfigDao configDao;
    private EReferralRequestDao requestDao;
    private EReferralMessageLogDao messageLogDao;
    private EReferralCommunicationDao communicationDao;
    private EReferralQuestionnaireResponseDao qrDao;
    private io.github.carlos_emr.carlos.managers.SecurityInfoManager securityInfoManager;
    private EReferralRevocationService revocationService;
    private EReferralDirectMessagingService messagingService;

    @BeforeEach
    void setUp() {
        requestStore = new ConcurrentHashMap<>();
        msgLogStore = new ConcurrentHashMap<>();
        commStore = new ConcurrentHashMap<>();
        qrStore = new ConcurrentHashMap<>();
        needsToBeSeenStore = new ConcurrentHashMap<>();
        chartHins = new ConcurrentHashMap<>(Map.of(1001, CANARY_HIN, 2002, OTHER_PATIENT_HIN));

        onAvailability = mock(SmartFeatureAvailability.class);
        when(onAvailability.isOntarioBillingRegion()).thenReturn(true);

        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setId(1);
        cfg.setEnabled(true);
        cfg.setSmartEnabled(true);
        cfg.setDirectMessagingEnabled(true);
        cfg.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");

        configDao = mock(SmartPlatformConfigDao.class);
        when(configDao.findSingleton()).thenReturn(Optional.of(cfg));

        requestDao = mock(EReferralRequestDao.class);
        when(requestDao.findByFhirServiceRequestId(anyString())).thenAnswer(inv ->
                Optional.ofNullable(requestStore.get(inv.getArgument(0, String.class))));
        when(requestDao.findByFhirServiceRequestIdForUpdate(anyString())).thenAnswer(inv ->
                Optional.ofNullable(requestStore.get(inv.getArgument(0, String.class))));
        when(requestDao.find(any(Long.class))).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return requestStore.values().stream().filter(r -> id.equals(r.getId())).findFirst().orElse(null);
        });
        doAnswer(inv -> {
            EReferralRequest r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId(seq.incrementAndGet());
            }
            requestStore.put(r.getFhirServiceRequestId(), r);
            return null;
        }).when(requestDao).persist(any(EReferralRequest.class));
        doAnswer(inv -> {
            EReferralRequest r = inv.getArgument(0);
            requestStore.put(r.getFhirServiceRequestId(), r);
            return r;
        }).when(requestDao).merge(any(EReferralRequest.class));

        messageLogDao = mock(EReferralMessageLogDao.class);
        when(messageLogDao.findInbound(anyString(), anyString(), anyString())).thenAnswer(inv ->
                Optional.ofNullable(msgLogStore.get(inv.getArgument(2, String.class))));
        doAnswer(inv -> {
            EReferralMessageLog m = inv.getArgument(0);
            if (m.getId() == null) {
                m.setId(seq.incrementAndGet());
            }
            msgLogStore.put(m.getMessageHeaderId(), m);
            return null;
        }).when(messageLogDao).persist(any(EReferralMessageLog.class));

        communicationDao = mock(EReferralCommunicationDao.class);
        when(communicationDao.findByFhirCommunicationId(anyString())).thenAnswer(inv ->
                Optional.ofNullable(commStore.get(inv.getArgument(0, String.class))));
        when(communicationDao.findByEReferralRequestId(any(Long.class))).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return commStore.values().stream().filter(c -> id.equals(c.getEreferralRequestId())).toList();
        });
        doAnswer(inv -> {
            EReferralCommunication c = inv.getArgument(0);
            if (c.getId() == null) {
                c.setId(seq.incrementAndGet());
            }
            commStore.put(c.getFhirCommunicationId(), c);
            return null;
        }).when(communicationDao).persist(any(EReferralCommunication.class));
        doAnswer(inv -> {
            EReferralCommunication c = inv.getArgument(0);
            commStore.put(c.getFhirCommunicationId(), c);
            return c;
        }).when(communicationDao).merge(any(EReferralCommunication.class));

        doAnswer(inv -> needsToBeSeenStore.put(inv.getArgument(0), inv.getArgument(1)))
                .when(communicationDao).saveNeedsToBeSeen(any(), anyBoolean(), any(), any(), any(), any());
        when(communicationDao.findNeedsToBeSeen(any())).thenAnswer(inv -> {
            Collection<Long> ids = inv.getArgument(0);
            return ids.stream().filter(id -> Boolean.TRUE.equals(needsToBeSeenStore.get(id)))
                    .collect(Collectors.toSet());
        });

        qrDao = mock(EReferralQuestionnaireResponseDao.class);
        when(qrDao.findByFhirQrId(anyString())).thenAnswer(inv ->
                Optional.ofNullable(qrStore.get(inv.getArgument(0, String.class))));
        when(qrDao.findByEReferralRequestId(any(Long.class))).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return qrStore.values().stream().filter(q -> id.equals(q.getEreferralRequestId())).toList();
        });
        doAnswer(inv -> {
            EReferralQuestionnaireResponse q = inv.getArgument(0);
            if (q.getId() == null) {
                q.setId(seq.incrementAndGet());
            }
            qrStore.put(q.getFhirQrId(), q);
            return null;
        }).when(qrDao).persist(any(EReferralQuestionnaireResponse.class));
        doAnswer(inv -> {
            EReferralQuestionnaireResponse q = inv.getArgument(0);
            qrStore.put(q.getFhirQrId(), q);
            return q;
        }).when(qrDao).merge(any(EReferralQuestionnaireResponse.class));

        securityInfoManager = mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(any(), org.mockito.ArgumentMatchers.eq("_demographic"),
                org.mockito.ArgumentMatchers.eq("r"), org.mockito.ArgumentMatchers.eq("1001")))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), org.mockito.ArgumentMatchers.eq(1001)))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_con"), eq("w"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_con"), eq("w"), eq("1001"))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_con"), eq("r"), eq("1001"))).thenReturn(true);

        revocationService = new EReferralRevocationService(
                requestDao, communicationDao, qrDao, null, fixedClock);
        messagingService = new EReferralDirectMessagingService(
                onAvailability, configDao, requestDao, messageLogDao, communicationDao, qrDao,
                revocationService, new SdcQuestionnaireService(), null, null, null,
                securityInfoManager, null, fixedClock);

        DemographicDao demographicDao = mock(DemographicDao.class);
        when(demographicDao.getDemographicById(any())).thenAnswer(inv ->
                chartHins.containsKey(inv.getArgument(0, Integer.class)) ? chart(inv.getArgument(0)) : null);
        when(demographicDao.searchByHealthCard(anyString())).thenAnswer(inv -> chartHins.entrySet().stream()
                .filter(entry -> entry.getValue().equals(inv.getArgument(0)))
                .map(entry -> chart(entry.getKey()))
                .toList());
        messagingService.setDemographicDao(demographicDao);
    }

    private Demographic chart(Integer demographicNo) {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(demographicNo);
        demographic.setHin(chartHins.get(demographicNo));
        return demographic;
    }

    @Test
    void shouldProcessAllTenPlusEventsAcrossAllFourMessageFamilies_andEnforceIdempotency() {
        String srId = "fake-sr-all-events";
        ServiceRequest sr = buildFakeServiceRequest(srId, "eConsult");
        Patient patient = buildFakePatient("1001");
        QuestionnaireResponse qr = buildFakeQr("fake-qr-1");

        // 1. add-service-request
        Bundle addBundle = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                sr, patient, List.of(qr));
        String addJson = EReferralMessageBundleBuilder.encode(addBundle);
        var addRes = messagingService.processInboundMessage(addJson, "fake-client", "999998", 1001, "corr-1");
        assertThat(addRes.httpStatus()).isEqualTo(200);
        assertThat(addRes.idempotentReplay()).isFalse();
        assertThat(requestStore.get(srId).getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_ECONSULT);
        assertThat(qrStore).containsKey("fake-qr-1");

        // Idempotent replay of exact MessageHeader.id -> no duplicate persistence
        var replayRes = messagingService.processInboundMessage(addJson, "fake-client", "999998", 1001, "corr-1b");
        assertThat(replayRes.idempotentReplay()).isTrue();
        assertThat(msgLogStore).hasSize(1);

        // 2. notify-update-service-request (must preserve taskStatus history)
        requestStore.get(srId).setTaskStatus("in-progress");
        Bundle updBundle = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                sr, patient, List.of());
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(updBundle), "fake-client", "999998", 1001, "corr-2");
        assertThat(requestStore.get(srId).getTaskStatus()).isEqualTo("in-progress");

        // 3. notify-add-service-record & 4. notify-update-service-record (Central Intake routing)
        ServiceRequest routed = new ServiceRequest();
        routed.setId("fake-ci-routed-1");
        routed.setStatus(ServiceRequest.ServiceRequestStatus.ACTIVE);
        routed.addBasedOn(new Reference("ServiceRequest/" + srId));
        Bundle ciAdd = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.NOTIFY_ADD_SERVICE_RECORD, "mh-3",
                "https://intake.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                routed, null, List.of());
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(ciAdd), "fake-client", "999998", 1001, "corr-3");
        assertThat(requestStore.get(srId).getCentralIntakeRoutingId()).isEqualTo("fake-ci-routed-1");

        Bundle ciUpd = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.NOTIFY_UPDATE_SERVICE_RECORD, "mh-4",
                "https://intake.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                routed, null, List.of());
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(ciUpd), "fake-client", "999998", 1001, "corr-4");

        // 5. notify-add-process-request & 6. notify-update-process-request (with need-to-be-seen -> eReferral conversion!)
        Bundle addTask = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_ADD_PROCESS_REQUEST, "mh-5", null,
                "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                srId, Task.TaskStatus.RECEIVED, EReferralRequest.WORKFLOW_ECONSULT, null, false);
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(addTask), "fake-client", "999998", 1001, "corr-5");
        assertThat(requestStore.get(srId).getTaskStatus()).isEqualTo("received");

        Bundle updTask = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-6", null,
                "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                srId, Task.TaskStatus.ACCEPTED, EReferralRequest.WORKFLOW_ECONSULT, "In-person consult needed", true);
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(updTask), "fake-client", "999998", 1001, "corr-6");
        assertThat(requestStore.get(srId).getTaskStatus()).isEqualTo("accepted");
        assertThat(requestStore.get(srId).getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_EREFERRAL);

        // 7. notify-add-appointment
        Appointment appt = new Appointment();
        appt.setId("fake-appt-1");
        appt.setStatus(Appointment.AppointmentStatus.BOOKED);
        appt.setStart(Date.from(Instant.parse("2027-01-15T14:00:00Z")));
        Bundle apptBundle = EReferralMessageBundleBuilder.buildAppointmentBundle(
                "mh-7", "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                srId, appt);
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(apptBundle), "fake-client", "999998", 1001, "corr-7");
        assertThat(requestStore.get(srId).getStatus()).isEqualTo("active");

        // 8. send-communication-from-requester & 9. send-communication-from-provider
        Communication reqComm = new Communication();
        reqComm.setId("fake-comm-req");
        reqComm.setStatus(Communication.CommunicationStatus.COMPLETED);
        reqComm.addPayload().setContent(new StringType(CANARY_COMM));
        PractitionerRole senderRole = new PractitionerRole();
        senderRole.setId("fake-pr-1");
        Bundle commReqBundle = EReferralMessageBundleBuilder.buildCommunicationBundle(
                EReferralEventCode.SEND_COMMUNICATION_FROM_REQUESTER, "mh-8",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                srId, reqComm, senderRole);
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(commReqBundle), "fake-client", "999998", 1001, "corr-8");

        Communication provComm = new Communication();
        provComm.setId("fake-comm-prov");
        provComm.setStatus(Communication.CommunicationStatus.COMPLETED);
        provComm.addPayload().setContent(new StringType("FAKE Specialist clarification"));
        Bundle commProvBundle = EReferralMessageBundleBuilder.buildCommunicationBundle(
                EReferralEventCode.SEND_COMMUNICATION_FROM_PROVIDER, "mh-9",
                "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                srId, provComm, senderRole);
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(commProvBundle), "fake-client", "999998", 1001, "corr-9");
        assertThat(commStore).containsKeys("fake-comm-req", "fake-comm-prov");

        // 10. notify-data-correction (queues review without overwriting patient chart)
        Bundle dcBundle = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.NOTIFY_DATA_CORRECTION, "mh-10",
                "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                sr, patient, List.of());
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(dcBundle), "fake-client", "999998", 1001, "corr-10");
        assertThat(requestStore.get(srId).getPendingCorrectionAt()).isNotNull();
        assertThat(requestStore.get(srId).getStatus()).isEqualTo("active");

        // 11. revoke-service-request -> MANDATORY ATOMIC PHI ERASURE
        Bundle revokeBundle = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.REVOKE_SERVICE_REQUEST, "mh-11",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                sr, null, List.of());
        var revokeRes = messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(revokeBundle), "fake-client", "999998", 1001, "corr-11");
        assertThat(revokeRes.responseJson()).contains("\"cancelled\"");

        // Canary verification: ZERO PHI remains in request, communications, or questionnaire responses!
        EReferralRequest tomb = requestStore.get(srId);
        assertThat(tomb.isRevoked()).isTrue();
        assertThat(tomb.getStatus()).isEqualTo(EReferralRequest.STATUS_REVOKED);
        assertThat(tomb.getTaskStatus()).isEqualTo("cancelled");
        assertThat(tomb.getRevokedAt()).isNotNull();
        assertThat(tomb.getPayloadJson()).isNull();
        assertThat(tomb.getPendingCorrectionJson()).isNull();

        for (EReferralCommunication c : commStore.values()) {
            assertThat(c.isPayloadRedacted()).isTrue();
            assertThat(c.getMessageText()).isNull();
        }
        for (EReferralQuestionnaireResponse q : qrStore.values()) {
            assertThat(q.getResponseJson()).isNull();
            assertThat(q.getNarrativeHtml()).isNull();
            assertThat(q.getStatus()).isEqualTo("entered-in-error");
        }
        String allPersisted = requestStore.values() + "|" + commStore.values() + "|"
                + qrStore.values() + "|" + msgLogStore.values();
        assertThat(allPersisted)
                .doesNotContain(CANARY_NAME)
                .doesNotContain(CANARY_HIN)
                .doesNotContain(CANARY_REASON)
                .doesNotContain(CANARY_QR_ANSWER)
                .doesNotContain(CANARY_COMM);
    }

    @Test
    void shouldRejectInvalidBundlesAndExecuteZeroSqlOutsideOntario() {
        // Invalid bundle type
        Bundle searchset = new Bundle();
        searchset.setType(Bundle.BundleType.SEARCHSET);
        String badTypeJson = EReferralMessageBundleBuilder.encode(searchset);
        assertThatThrownBy(() -> messagingService.processInboundMessage(
                badTypeJson, "fake-client", "999998", 1001, "corr-bad"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .hasMessageContaining("Bundle.type");

        // Appointment event missing Appointment resource
        Bundle badAppt = new Bundle();
        badAppt.setType(Bundle.BundleType.MESSAGE);
        org.hl7.fhir.r4.model.MessageHeader mh = new org.hl7.fhir.r4.model.MessageHeader();
        mh.setId("mh-bad-appt");
        mh.setEvent(new Coding(EReferralEventCode.EVENT_CODE_SYSTEM, "notify-add-appointment", "Appt"));
        badAppt.addEntry().setResource(mh);
        assertThatThrownBy(() -> messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(badAppt), "fake-client", "999998", 1001, "corr-appt"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .hasMessageContaining("Appointment");

        // Zero SQL outside Ontario
        SmartFeatureAvailability bcAvail = mock(SmartFeatureAvailability.class);
        when(bcAvail.isOntarioBillingRegion()).thenReturn(false);
        SmartPlatformConfigDao freshConfigDao = mock(SmartPlatformConfigDao.class);
        EReferralDirectMessagingService bcService = new EReferralDirectMessagingService(
                bcAvail, freshConfigDao, requestDao, messageLogDao, communicationDao, qrDao,
                revocationService, new SdcQuestionnaireService(), null, null, null, null, fixedClock);
        assertThatThrownBy(() -> bcService.processInboundMessage(badTypeJson, "c", "1", 1, "corr-bc"))
                .isInstanceOf(EReferralMessageValidationException.class);
        verify(freshConfigDao, never()).findSingleton();
    }

    @Test
    void shouldEnforceSmartScopeAndFhirContentTypeInProcessMessageDispatcher() throws Exception {
        FhirProcessMessageDispatcher dispatcher = new FhirProcessMessageDispatcher(messagingService);
        assertThat(dispatcher.handles("/$process-message", "POST")).isTrue();
        assertThat(dispatcher.handles("/$process-message", "GET")).isFalse();

        // Read-only scope must be refused with 403 insufficient_scope
        SmartAuthorizationService.SmartPrincipal readOnlyPrincipal = new SmartAuthorizationService.SmartPrincipal(
                "grant-1", "client-1", "999998", 1, 1001, null, null, "patient/Patient.r", null, "NATIVE_MFA");
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/fhir/r4/$process-message");
        req.setContentType("application/fhir+json; fhirVersion=4.0");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        assertThatThrownBy(() -> dispatcher.handle(req, resp, readOnlyPrincipal, "/$process-message", "corr-scope"))
                .isInstanceOf(SmartProtocolException.class)
                .hasMessageContaining("scope");

        // Write scope with valid bundle returns 200 application/fhir+json
        SmartAuthorizationService.SmartPrincipal writePrincipal = new SmartAuthorizationService.SmartPrincipal(
                "grant-2", "client-1", "999998", 1, 1001, null, null,
                "user/Bundle.c user/ServiceRequest.crus", null, "NATIVE_MFA");
        Bundle addBundle = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "mh-disp-1",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                buildFakeServiceRequest("fake-sr-disp-1", "eReferral"), buildFakePatient("1001"), List.of());
        req.setContent(EReferralMessageBundleBuilder.encode(addBundle).getBytes(StandardCharsets.UTF_8));
        dispatcher.handle(req, resp, writePrincipal, "/$process-message", "corr-ok");
        assertThat(resp.getStatus()).isEqualTo(200);
        assertThat(resp.getContentType()).startsWith("application/fhir+json");
        assertThat(resp.getContentAsString()).contains("notify-add-process-request");
    }

    @Test
    void shouldEnforcePatientIsolationAndChartAccess_andRefuseChangesToRevokedReferral() {
        // Phase C B3a: patient/* SMART token bound to 1001 MUST NOT create or mutate Patient 2002
        SmartAuthorizationService.SmartPrincipal pat1001Principal = new SmartAuthorizationService.SmartPrincipal(
                "g-pat-1001", "client-1", "999998", 1, 1001, null, null,
                "patient/Bundle.c patient/ServiceRequest.crus", null, "NATIVE_MFA");
        Bundle addPat2002 = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "mh-cross-2002",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                buildFakeServiceRequest("fake-sr-2002", "eReferral"),
                buildFakePatient("2002", OTHER_PATIENT_HIN), List.of());
        assertThatThrownBy(() -> messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(addPat2002), pat1001Principal, "corr-b3-cross"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(403));

        // Phase C B3b: user/* SMART token lacking #3903 chart authorization for Patient 2002 -> 403
        SmartAuthorizationService.SmartPrincipal userPrincipal = new SmartAuthorizationService.SmartPrincipal(
                "g-user-1", "client-1", "999998", 1, null, null, null,
                "user/Bundle.c user/ServiceRequest.crus", null, "NATIVE_MFA");
        assertThatThrownBy(() -> messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(addPat2002), userPrincipal, "corr-b3-3903"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(403));

        // Create and revoke a valid referral for Patient 1001
        String srId = "fake-sr-immut-1";
        ServiceRequest sr = buildFakeServiceRequest(srId, "eReferral");
        Patient pat1001 = buildFakePatient("1001");
        Bundle createBundle = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "mh-immut-add",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                sr, pat1001, List.of());
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(createBundle), pat1001Principal, "corr-immut-add");

        Bundle revBundle = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.REVOKE_SERVICE_REQUEST, "mh-immut-rev",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                sr, null, List.of());
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(revBundle), pat1001Principal, "corr-immut-rev");
        assertThat(requestStore.get(srId).isRevoked()).isTrue();

        // Phase C B3c: ALL inbound mutations against already-revoked ServiceRequest MUST fail closed with 409!
        Bundle reAdd = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "mh-immut-readd",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                sr, pat1001, List.of());
        Bundle dataCorr = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.NOTIFY_DATA_CORRECTION, "mh-immut-dc",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                sr, pat1001, List.of());
        ServiceRequest routed = new ServiceRequest();
        routed.setId("fake-ci-rev");
        routed.setStatus(ServiceRequest.ServiceRequestStatus.ACTIVE);
        routed.addBasedOn(new Reference("ServiceRequest/" + srId));
        Bundle routing = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.NOTIFY_ADD_SERVICE_RECORD, "mh-immut-route",
                "https://intake.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                routed, null, List.of());
        Bundle taskUpd = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-immut-task", null,
                "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                srId, Task.TaskStatus.ACCEPTED, EReferralRequest.WORKFLOW_EREFERRAL, null, false);
        Appointment appt = new Appointment();
        appt.setId("fake-appt-rev");
        appt.setStatus(Appointment.AppointmentStatus.BOOKED);
        appt.setStart(Date.from(Instant.parse("2027-02-01T14:00:00Z")));
        Bundle addAppt = EReferralMessageBundleBuilder.buildAppointmentBundle(
                "mh-immut-appt", "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                srId, appt);

        for (Bundle forbidden : List.of(reAdd, dataCorr, routing, taskUpd, addAppt)) {
            assertThatThrownBy(() -> messagingService.processInboundMessage(
                    EReferralMessageBundleBuilder.encode(forbidden), pat1001Principal, "corr-immut-409"))
                    .isInstanceOf(EReferralMessageValidationException.class)
                    .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus())
                            .isEqualTo(409));
        }
        assertThat(requestStore.get(srId).isRevoked()).isTrue();
    }

    /** Published in the Ontario guide 0.11.0 and 0.11.1. */
    private static final String ONTARIO_ADDRESS =
            "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-eConsult-ext-patient-needs-to-be-seen";
    /** Published in the pan-Canadian guide 1.0.0-TU. */
    private static final String INFOWAY_ADDRESS =
            "http://fhir.infoway-inforoute.ca/io/CA-eReC/StructureDefinition/CA-eReC-patient-needs-to-be-seen-EXT";

    @ParameterizedTest
    @ValueSource(strings = {ONTARIO_ADDRESS, INFOWAY_ADDRESS})
    void shouldStoreAndShowThatPatientMustBeSeen_forBothPublishedAddresses(String address) throws Exception {
        String srId = "cd5278a4-0c4a-11ed-861d-0242ac120002";
        Long rowId = receiveConsultWithoutEconsultCategory(srId);

        String reply = receive(consultTask("fake-mh-seen", srId, "completed", needsToBeSeen(address, true)));

        assertThat(needsToBeSeenStore).containsEntry(rowId, true);
        assertThat(requestStore.get(srId).getTaskStatus()).isEqualTo("completed");
        assertThat(reply)
                .as("the reply uses the address of the guide version the partner uses")
                .contains("\"" + address + "\"")
                .containsOnlyOnce("needs-to-be-seen");
        assertThat(showDetail(srId).getAttribute("ereferralNeedsToBeSeen")).isEqualTo(Boolean.TRUE);
        assertThat(showWorkqueue().getAttribute("ereferralNeedsToBeSeenIds")).isEqualTo(java.util.Set.of(rowId));
        assertThat(jsp("detail.jsp")).contains("<c:if test=\"${ereferralNeedsToBeSeen}\">");
        assertThat(jsp("workqueue.jsp")).contains("ereferralNeedsToBeSeenIds.contains(item.id)");
    }

    @Test
    void shouldRecogniseEconsult_byPublishedTaskCode() {
        String srId = "cd5278a4-0c4a-11ed-861d-0242ac120002";
        Long rowId = receiveConsultWithoutEconsultCategory(srId);
        assertThat(requestStore.get(srId).getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_EREFERRAL);

        receive(consultTask("fake-mh-ready", srId, "ready", ""));

        assertThat(requestStore.get(srId).getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_ECONSULT);
        assertThat(needsToBeSeenStore).doesNotContainKey(rowId);
    }

    @Test
    void shouldKeepAnswerUntilPartnerChangesIt_acrossLaterTasks() {
        String srId = "cd5278a4-0c4a-11ed-861d-0242ac120002";
        Long rowId = receiveConsultWithoutEconsultCategory(srId);
        receive(consultTask("fake-mh-1", srId, "completed", needsToBeSeen(ONTARIO_ADDRESS, true)));

        receive(consultTask("fake-mh-2", srId, "completed", ""));
        assertThat(needsToBeSeenStore).containsEntry(rowId, true);
        assertThat(requestStore.get(srId).getWorkflowKind())
                .as("a later consult Task does not undo the conversion to a referral")
                .isEqualTo(EReferralRequest.WORKFLOW_EREFERRAL);

        String reply = receive(consultTask("fake-mh-3", srId, "completed", needsToBeSeen(ONTARIO_ADDRESS, false)));
        assertThat(needsToBeSeenStore).containsEntry(rowId, false);
        assertThat(reply).doesNotContain("needs-to-be-seen");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"/gateway/pccg/v1", "https://partner.example.test/fhir"})
    void shouldKeepReferral_whenClinicianConvertedConsult(String partnerAddress) throws Exception {
        configDao.findSingleton().orElseThrow().setPccgEndpointUrl(partnerAddress);
        when(messageLogDao.findByServiceRequestRef(anyString())).thenAnswer(inv -> msgLogStore.values().stream()
                .filter(row -> inv.getArgument(0).equals(row.getServiceRequestRef())).toList());
        when(requestDao.convertToReferralIfActive(anyString(), any(), any())).thenAnswer(inv -> {
            requestStore.get(inv.getArgument(0, String.class)).setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
            return 1;
        });
        String srId = "cd5278a4-0c4a-11ed-861d-0242ac120002";
        receiveConsultWithoutEconsultCategory(srId);
        receive(consultTask("fake-mh-first", srId, "in-progress", ""));
        assertThat(requestStore.get(srId).getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_ECONSULT);

        convert(srId);
        receive(consultTask("fake-mh-late", srId, "completed", ""));

        assertThat(requestStore.get(srId).getTaskStatus()).isEqualTo("completed");
        assertThat(requestStore.get(srId).getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_EREFERRAL);
    }

    @Test
    void shouldShowDeliveryState_ofEachSentMessage() throws Exception {
        String srId = "cd5278a4-0c4a-11ed-861d-0242ac120002";
        Long requestId = receiveConsultWithoutEconsultCategory(srId);
        List<EReferralCommunication> thread = List.of(
                message("comm-queued", requestId, "OUTBOUND"), message("comm-delivering", requestId, "OUTBOUND"),
                message("comm-sent", requestId, "OUTBOUND"), message("comm-failed", requestId, "OUTBOUND"),
                message("comm-never-queued", requestId, "OUTBOUND"), message("comm-received", requestId, "INBOUND"));
        when(communicationDao.findByEReferralRequestId(requestId)).thenReturn(thread);
        when(messageLogDao.findByServiceRequestRef(srId)).thenReturn(List.of(
                delivery("comm-queued", EReferralMessageLog.OUTCOME_RETRY_PENDING),
                delivery("comm-delivering", EReferralMessageLog.OUTCOME_IN_FLIGHT),
                delivery("comm-sent", EReferralMessageLog.OUTCOME_SENT),
                delivery("comm-failed", EReferralMessageLog.OUTCOME_DEAD_LETTER),
                delivery("comm-received", EReferralMessageLog.OUTCOME_PROCESSED)));

        assertThat(showDetail(srId).getAttribute("ereferralDeliveryStates")).isEqualTo(Map.of(
                "comm-queued", "ereferral.delivery.queued",
                "comm-delivering", "ereferral.delivery.queued",
                "comm-sent", "ereferral.delivery.sent",
                "comm-failed", "ereferral.delivery.failed",
                "comm-never-queued", "ereferral.delivery.notSent"));
        assertThat(jsp("detail.jsp")).contains("ereferralDeliveryStates[comm.fhirCommunicationId]");
    }

    private static EReferralCommunication message(String id, Long requestId, String direction) {
        EReferralCommunication message = new EReferralCommunication();
        message.setFhirCommunicationId(id);
        message.setEreferralRequestId(requestId);
        message.setDirection(direction);
        message.setMessageText("FAKE message");
        return message;
    }

    private static EReferralMessageLog delivery(String communicationId, String outcome) {
        EReferralMessageLog entry = new EReferralMessageLog();
        entry.setMessageHeaderId("mh-" + communicationId);
        entry.setDirection(communicationId.equals("comm-received")
                ? EReferralMessageLog.DIRECTION_INBOUND : EReferralMessageLog.DIRECTION_OUTBOUND);
        entry.setOutcome(outcome);
        return entry;
    }

    /** As in the guide's consult sample, nothing in the request itself says that it is an eConsult. */
    private Long receiveConsultWithoutEconsultCategory(String srId) {
        Bundle add = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "fake-mh-add",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                buildFakeServiceRequest(srId, "424008009"), buildFakePatient("1001"), List.of());
        receive(EReferralMessageBundleBuilder.encode(add));
        return requestStore.get(srId).getId();
    }

    private String receive(String json) {
        return messagingService.processInboundMessage(json, "fake-client", "999998", 1001, "corr-seen").responseJson();
    }

    private static String needsToBeSeen(String address, boolean value) {
        return "\"extension\": [{\"url\": \"" + address + "\", \"valueBoolean\": " + value + "}],";
    }

    /**
     * The guide's own notify-update-process-request message for a consult (MessageHeader, Task and ServiceRequest
     * joined by {@code urn:uuid} references, Task without {@code focus}), with FAKE parties.
     */
    private static String consultTask(String headerId, String srId, String status, String extension) {
        return """
                {"resourceType": "Bundle", "type": "message",
                 "meta": {"profile": ["http://ehealthontario.ca/fhir/StructureDefinition/eReferralBundle|1.0.0"]},
                 "entry": [
                  {"fullUrl": "urn:uuid:%1$s",
                   "resource": {"resourceType": "MessageHeader", "id": "%1$s",
                    "eventCoding": {"system": "https://ehealthontario.ca/fhir/CodeSystem/message-event-code",
                                    "code": "notify-update-process-request"},
                    "destination": [{"name": "RMS Source", "endpoint": "https://source.example.test/$process-message"}],
                    "source": {"name": "RMS Target", "endpoint": "https://target.example.test/$process-message"},
                    "focus": [{"reference": "urn:uuid:688d994e-0c4a-11ed-861d-0242ac120002"}]}},
                  {"fullUrl": "urn:uuid:688d994e-0c4a-11ed-861d-0242ac120002",
                   "resource": {"resourceType": "Task", "id": "688d994e-0c4a-11ed-861d-0242ac120002", %4$s
                    "basedOn": [{"reference": "urn:uuid:%2$s"}],
                    "status": "%3$s", "intent": "proposal",
                    "code": {"coding": [{"system": "https://ehealthontario.ca/fhir/CodeSystem/task-code",
                                         "code": "process-request-consult"}],
                             "text": "Process Request Consult"}}},
                  {"fullUrl": "urn:uuid:%2$s",
                   "resource": {"resourceType": "ServiceRequest", "id": "%2$s", "status": "active",
                    "intent": "order", "subject": {"display": "FAKE Patient"}}}]}
                """.formatted(headerId, srId, status, extension);
    }

    private MockHttpServletRequest showDetail(String srId) throws Exception {
        var action = new ViewEReferralDetail2Action(
                securityInfoManager, onAvailability, requestDao, communicationDao, qrDao, messageLogDao,
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class), configDao,
                new SdcQuestionnaireService());
        action.setServiceRequestId(srId);
        return show(action, "/ereferral/viewDetail");
    }

    private MockHttpServletRequest showWorkqueue() throws Exception {
        when(requestDao.findForWorkqueue(isNull(), eq(false), isNull(), isNull(), anyInt()))
                .thenReturn(List.copyOf(requestStore.values()));
        var access = mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.PrivilegeSnapshot.class);
        when(access.hasPrivilegeOrThrow(any(), any(), any())).thenReturn(true);
        when(access.isAllowedAccessToPatientRecord(any())).thenReturn(true);
        when(securityInfoManager.readOnlySnapshot(any(), any())).thenReturn(access);
        return show(new ViewEReferralWorkqueue2Action(
                securityInfoManager, onAvailability, requestDao, communicationDao,
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class)), "/ereferral/viewWorkqueue");
    }

    private void convert(String srId) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_con"), eq("w"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_con"), eq("w"), eq("1001"))).thenReturn(true);
        var action = new ConvertEConsultToReferral2Action(
                securityInfoManager, onAvailability, requestDao, null, fixedClock);
        action.setConfigDao(configDao);
        action.setMessageLogDao(messageLogDao);
        action.setServiceRequestId(srId);
        assertThat(run(action, new MockHttpServletRequest("POST", "/ereferral/convertToReferral"))).isEqualTo("none");
    }

    private MockHttpServletRequest show(ActionSupport action, String path) throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_con"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_con"), eq("r"), eq("1001"))).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        assertThat(run(action, request)).isEqualTo("success");
        return request;
    }

    private static String run(ActionSupport action, MockHttpServletRequest request) throws Exception {
        LoggedInInfo clinician = new LoggedInInfo();
        clinician.setLoggedInProvider(new Provider("999998"));
        request.getSession(true).setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
        ActionContext.of().bind();
        try {
            ServletActionContext.setRequest(request);
            ServletActionContext.setResponse(new MockHttpServletResponse());
            return action.execute();
        } finally {
            ActionContext.clear();
        }
    }

    private static String jsp(String name) throws Exception {
        return Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/integration/ereferral", name));
    }

    private static ServiceRequest buildFakeServiceRequest(String id, String categoryCode) {
        ServiceRequest sr = new ServiceRequest();
        sr.setId(id);
        sr.setStatus(ServiceRequest.ServiceRequestStatus.ACTIVE);
        sr.setIntent(ServiceRequest.ServiceRequestIntent.ORDER);
        sr.addIdentifier(new Identifier().setSystem("urn:fake:placer").setValue("FAKE-PLACER-1"));
        sr.addCategory(new CodeableConcept().addCoding(new Coding("urn:fake:cat", categoryCode, categoryCode)));
        sr.addReasonCode(new CodeableConcept().setText(CANARY_REASON));
        return sr;
    }

    private static Patient buildFakePatient(String id) {
        return buildFakePatient(id, CANARY_HIN);
    }

    private static Patient buildFakePatient(String id, String hin) {
        Patient p = new Patient();
        p.setId(id);
        p.addIdentifier(new Identifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(hin));
        p.addName().setFamily(CANARY_NAME).addGiven("FAKE");
        return p;
    }

    private static QuestionnaireResponse buildFakeQr(String id) {
        QuestionnaireResponse qr = new QuestionnaireResponse();
        qr.setId(id);
        qr.setQuestionnaire("https://eforms.example.test/Questionnaire/fake-cardio");
        qr.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        qr.addItem().setLinkId("reason").setText("Clinical Reason")
                .addAnswer().setValue(new StringType(CANARY_QR_ANSWER));
        return qr;
    }

    private static final String THIS_SERVER = "https://emr.example.test/carlos/fhir/r4/";

    /** A clinician who may open every chart, in an app that was opened from the chart of patient 1001. */
    private SmartAuthorizationService.SmartPrincipal clinicianWithAllCharts() {
        when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        return new SmartAuthorizationService.SmartPrincipal(
                "g-user-all", "client-1", "999998", 1, 1001, null, null,
                "user/Bundle.c user/ServiceRequest.crus", null, "NATIVE_MFA");
    }

    private void receiveReferralFor(Patient patient, SmartAuthorizationService.SmartPrincipal principal) {
        Bundle message = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "mh-hcn",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                buildFakeServiceRequest("fake-sr-hcn", "eReferral"), patient, List.of());
        if (patient.getIdElement().hasBaseUrl()) {
            message.getEntry().getLast().setFullUrl(patient.getIdElement().getValue());
        }
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(message), principal, "corr-hcn");
    }

    @ParameterizedTest
    @CsvSource({
            // The number the sender gives its own patient record is not a CARLOS chart number.
            "2002, 9991112222, 1001",
            "4242, 9991112222, 1001",
            "0b7a2c1e-93cd-4e6b-9f3a-4f1f0a3c7a55, 8882223333, 2002",
            "https://source.example.test/fhir/r4/Patient/1001, 8882223333, 2002",
            // The chart the app was opened from, or an address of this server.
            "1001, 9991112222, 1001",
            "1001, 9991-112-222, 1001",
            "https://emr.example.test/carlos/fhir/r4/Patient/2002, 8882223333, 2002"
    })
    void shouldFileReferral_onChartWithSameHealthCardNumber(String patientId, String hcn, Integer expectedChart) {
        receiveReferralFor(buildFakePatient(patientId, hcn), clinicianWithAllCharts());

        assertThat(requestStore.get("fake-sr-hcn").getDemographicNo()).isEqualTo(expectedChart);
    }

    @ParameterizedTest
    @CsvSource({
            // The chart holds another health card number.
            "1001, 8882223333",
            "1001, 7773334444",
            "https://emr.example.test/carlos/fhir/r4/Patient/2002, 9991112222",
            // No chart holds the health card number.
            "0b7a2c1e-93cd-4e6b-9f3a-4f1f0a3c7a55, 7773334444",
            "2002, 7773334444",
            // The chart does not exist.
            "https://emr.example.test/carlos/fhir/r4/Patient/999999, 9991112222"
    })
    void shouldRefuseReferral_whenHealthCardNumberIsNotThatOfChart(String patientId, String hcn) {
        SmartAuthorizationService.SmartPrincipal clinician = clinicianWithAllCharts();

        assertRefusedUnstored(buildFakePatient(patientId, hcn), clinician);
    }

    @Test
    void shouldRefuseReferral_whenOnlyLaunchPatientIsLeftToGuess() {
        SmartAuthorizationService.SmartPrincipal patientScoped = new SmartAuthorizationService.SmartPrincipal(
                "g-pat-1001", "client-1", "999998", 1, 1001, null, null,
                "patient/Bundle.c patient/ServiceRequest.crus", null, "NATIVE_MFA");

        assertRefusedUnstored(buildFakePatient("fake-partner-patient", "7773334444"), patientScoped);
    }

    @Test
    void shouldAcceptChartWithoutHealthCardNumber_onlyForLaunchPatient() {
        SmartAuthorizationService.SmartPrincipal clinician = clinicianWithAllCharts();
        chartHins.putAll(Map.of(1001, "", 2002, ""));

        assertRefusedUnstored(buildFakePatient(THIS_SERVER + "Patient/2002", "7773334444"), clinician);
        receiveReferralFor(buildFakePatient("1001", "7773334444"), clinician);
        assertThat(requestStore.get("fake-sr-hcn").getDemographicNo()).isEqualTo(1001);
    }

    @Test
    void shouldRefuseLaunchChartWithoutHealthCardNumber_whenAnotherChartHoldsNumber() {
        SmartAuthorizationService.SmartPrincipal clinician = clinicianWithAllCharts();
        chartHins.put(1001, "");

        assertRefusedUnstored(buildFakePatient("1001", OTHER_PATIENT_HIN), clinician);
    }

    private void assertRefusedUnstored(Patient patient, SmartAuthorizationService.SmartPrincipal principal) {
        assertThatThrownBy(() -> receiveReferralFor(patient, principal))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, ex -> {
                    assertThat(ex.getHttpStatus()).isEqualTo(422);
                    assertThat(ex.getMessage())
                            .doesNotContain(patient.getIdentifierFirstRep().getValue())
                            .doesNotContain(CANARY_NAME);
                });
        assertThat(requestStore).isEmpty();
        assertThat(msgLogStore).isEmpty();
    }

    @Test
    void shouldTellPartnerThatPatientMustBeSeen_whenEconsultIsConverted() throws Exception {
        storeReferral("fake-sr-consult", EReferralRequest.WORKFLOW_ECONSULT, "completed");

        MockHttpServletResponse response = convert("fake-sr-consult", 1);

        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(msgLogStore).hasSize(1);
        Task sent = (Task) deliver(msgLogStore.values().iterator().next()).getEntry().get(1).getResource();
        assertThat(sent.getExtension()).singleElement().satisfies(mark -> {
            assertThat(mark.getUrl()).isEqualTo(
                    "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-eConsult-ext-patient-needs-to-be-seen");
            assertThat(mark.getValue().primitiveValue()).isEqualTo("true");
        });
        assertThat(sent.getStatus()).as("the consult itself has been answered").isEqualTo(Task.TaskStatus.COMPLETED);
        assertThat(sent.getFocus().getReference()).isEqualTo("ServiceRequest/fake-sr-consult");
    }

    @Test
    void shouldSendTheReferralItIsAbout_whenEconsultIsConverted() throws Exception {
        storeReferral("fake-sr-consult", EReferralRequest.WORKFLOW_ECONSULT, "completed")
                .setPayloadJson(consultWithPeopleAndAnswers("fake-sr-consult"));
        convert("fake-sr-consult", 1);

        Bundle sent = sentTo(PARTNER_ADDRESS, msgLogStore.values().iterator().next());

        Map<String, Resource> entries = new LinkedHashMap<>();
        sent.getEntry().forEach(entry -> entries.put(entry.getFullUrl(), entry.getResource()));
        assertThat(entries.values()).extracting(Resource::fhirType)
                .as("as the guide lists them, without the answers and files of the referral")
                .containsExactlyInAnyOrder("MessageHeader", "Task", "ServiceRequest", "Patient",
                        "PractitionerRole", "Practitioner", "Organization");
        Task task = (Task) sent.getEntry().get(1).getResource();
        assertThat(List.of(task.getBasedOnFirstRep(), task.getFocus())).allSatisfy(link ->
                assertThat(entries.get(link.getReference())).isInstanceOfSatisfying(ServiceRequest.class, referral -> {
                    assertThat(referral.getIdElement().getIdPart()).isEqualTo("fake-sr-consult");
                    assertThat(referral.getReasonCodeFirstRep().getText()).isEqualTo(CANARY_REASON);
                }));
        assertThat(entries.values()).allSatisfy(resource -> assertThat(EReferralMessageBundleBuilder.FHIR_R4.newTerser()
                .getAllPopulatedChildElementsOfType(resource, Reference.class))
                .filteredOn(Reference::hasReference)
                .extracting(Reference::getReference)
                .allMatch(entries::containsKey, "an entry of the message"));
    }

    @Test
    void shouldSendThePeople_whenReferralNamesThemByTheirIds() throws Exception {
        // As in the samples of guide 1.0.0: urn:uuid: and the id of the resource, while its entry has another address.
        ObjectNode consult = (ObjectNode) new ObjectMapper().readTree(consultWithPeopleAndAnswers("fake-sr-consult"));
        consult.path("entry").forEach(entry -> ((ObjectNode) entry).put("fullUrl", "urn:uuid:" + UUID.randomUUID()));
        storeReferral("fake-sr-consult", EReferralRequest.WORKFLOW_ECONSULT, "completed")
                .setPayloadJson(consult.toString());
        convert("fake-sr-consult", 1);

        Bundle sent = sentTo(PARTNER_ADDRESS, msgLogStore.values().iterator().next());

        assertThat(sent.getEntry()).extracting(entry -> entry.getResource().fhirType())
                .containsExactlyInAnyOrder("MessageHeader", "Task", "ServiceRequest", "Patient",
                        "PractitionerRole", "Practitioner", "Organization");
        assertThat(sent.getEntry()).extracting(Bundle.BundleEntryComponent::getFullUrl)
                .contains(((ServiceRequest) sent.getEntry().get(2).getResource()).getRequester().getReference());
    }

    @ParameterizedTest
    @CsvSource({
        // The guide's samples have the sender's own $process-message address, with http.
        "http://partner.example.test/fhir/$process-message, https://partner.example.test/fhir/$process-message",
        "https://PARTNER.example.test:443/fhir/r4, https://partner.example.test/fhir/r4/$process-message",
        "https://partner.example.test/fhir/r4/, https://partner.example.test/fhir/r4"
    })
    void shouldSendTheReferral_whenItCameFromThePartner(String sender, String partner) throws Exception {
        Bundle sent = noticeOfConversion(sender, partner);

        assertThat(sent.getEntry()).extracting(entry -> entry.getResource().fhirType())
                .contains("ServiceRequest", "Patient", "PractitionerRole");
    }

    @ParameterizedTest
    @CsvSource({
        "https://other-partner.example.test/$process-message, https://partner.example.test/$process-message",
        "https://partner.example.test:8443/$process-message, https://partner.example.test/$process-message",
        // Two clinics on the server of one vendor.
        "https://vendor.example.test/clinic-a/$process-message, https://vendor.example.test/clinic-b/$process-message",
        "https://vendor.example.test/clinic-b2/$process-message, https://vendor.example.test/clinic-b/$process-message",
        "https://vendor.example.test, https://vendor.example.test/clinic-b/$process-message",
        "urn:oid:2.16.840.1.113883.3.239, https://partner.example.test/$process-message",
        "not an address, https://partner.example.test/$process-message"
    })
    void shouldNotSendTheReferral_whenItCameFromSomebodyElse(String sender, String partner) throws Exception {
        Bundle sent = noticeOfConversion(sender, partner);

        assertThat(sent.getEntry()).extracting(entry -> entry.getResource().fhirType())
                .containsExactly("MessageHeader", "Task");
        assertThat(((Task) sent.getEntry().get(1).getResource()).getBasedOnFirstRep().getReference())
                .isEqualTo("ServiceRequest/fake-sr-consult");
        assertThat(EReferralMessageBundleBuilder.encode(sent)).doesNotContain(CANARY_REASON, CANARY_NAME, CANARY_HIN);
    }

    /** What the partner gets after a clinician converted the consult of the given sender. */
    private Bundle noticeOfConversion(String sender, String partner) throws Exception {
        Bundle consult = EReferralMessageBundleBuilder.parseBundle(consultWithPeopleAndAnswers("fake-sr-consult"));
        ((MessageHeader) consult.getEntryFirstRep().getResource()).getSource().setEndpoint(sender);
        storeReferral("fake-sr-consult", EReferralRequest.WORKFLOW_ECONSULT, "completed")
                .setPayloadJson(EReferralMessageBundleBuilder.encode(consult));
        convert("fake-sr-consult", 1);
        return sentTo(partner, msgLogStore.values().iterator().next());
    }

    /** A partner's consult with its patient, the clinician who asks, and the answers and notes that came with it. */
    private static String consultWithPeopleAndAnswers(String srId) {
        ServiceRequest consult = buildFakeServiceRequest(srId, "eConsult");
        consult.setSubject(new Reference("Patient/fake-partner-patient"));
        consult.setRequester(new Reference("urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6b01"));
        consult.addSupportingInfo(new Reference("urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6b04"));
        PractitionerRole role = new PractitionerRole();
        role.setId("0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6b01");
        role.setPractitioner(new Reference("urn:uuid:0C9C6B5E-6A7E-4B53-9D1F-0D0D8A3F6B02"));
        role.setOrganization(new Reference("Organization/fake-clinic"));
        Practitioner clinician = new Practitioner();
        clinician.setId("0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6b02");
        clinician.addName().setFamily("FAKE-REQUESTER");
        Organization clinic = new Organization();
        clinic.setId("fake-clinic");
        clinic.setName("FAKE Clinic");
        QuestionnaireResponse answers = buildFakeQr("0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6b04");
        return EReferralMessageBundleBuilder.encode(EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "fake-mh-consult", PARTNER_ADDRESS,
                "https://emr.example.test/carlos/fhir/r4", consult, buildFakePatient("fake-partner-patient"),
                List.of(role, clinician, clinic, answers)));
    }

    @Test
    void shouldQueueNothing_whenConsultIsAlreadyReferral() throws Exception {
        storeReferral("fake-sr-referral", EReferralRequest.WORKFLOW_EREFERRAL, "active");

        MockHttpServletResponse response = convert("fake-sr-referral", 0);

        assertThat(msgLogStore).isEmpty();
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).endsWith("/ereferral/viewDetail?serviceRequestId=fake-sr-referral");
        assertThat(readPage("detail.jsp"))
                .containsPattern("(?s)<c:if test=\"\\$\\{ereferralRequest\\.workflowKind == 'ECONSULT'}\">\\s*"
                        + "<form method=\"post\" action=\"<c:url value='/ereferral/convertToReferral'/>\">");
    }

    @Test
    void shouldNotMarkOrdinaryStatusUpdate_asPatientMustBeSeen() {
        storeReferral("fake-sr-status", EReferralRequest.WORKFLOW_ECONSULT, "active");
        EReferralMessageLog statusUpdate = new EReferralMessageLog();
        statusUpdate.setMessageHeaderId("mh-status-1");
        statusUpdate.setEventCode(EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST.getCode());
        statusUpdate.setServiceRequestRef("fake-sr-status");

        Task sent = (Task) deliver(statusUpdate).getEntry().get(1).getResource();

        assertThat(sent.getExtension()).isEmpty();
        assertThat(sent.getStatus()).isEqualTo(Task.TaskStatus.RECEIVED);
    }

    private EReferralRequest storeReferral(String srId, String workflowKind, String status) {
        EReferralRequest referral = new EReferralRequest();
        referral.setId(seq.incrementAndGet());
        referral.setFhirServiceRequestId(srId);
        referral.setDemographicNo(1001);
        referral.setWorkflowKind(workflowKind);
        referral.setStatus(status);
        referral.setTaskStatus("received");
        requestStore.put(srId, referral);
        return referral;
    }

    private MockHttpServletResponse convert(String srId, int convertedRows) throws Exception {
        when(requestDao.convertToReferralIfActive(anyString(), any(), any())).thenReturn(convertedRows);
        configDao.findSingleton().orElseThrow().setPccgEndpointUrl(PARTNER_ADDRESS);
        var action = new ConvertEConsultToReferral2Action(
                securityInfoManager, onAvailability, requestDao, null, fixedClock);
        action.setConfigDao(configDao);
        action.setMessageLogDao(messageLogDao);
        action.setServiceRequestId(srId);
        MockHttpServletResponse response = new MockHttpServletResponse();
        run(action, new MockHttpServletRequest("POST", "/ereferral/convertToReferral"), response);
        return response;
    }

    /** Hands a queued message to the delivery handler and returns what would go to the partner. */
    private Bundle deliver(EReferralMessageLog queued) {
        return sentTo(PARTNER_ADDRESS, queued);
    }

    /** The same while the settings name the given partner. */
    private Bundle sentTo(String partnerAddress, EReferralMessageLog queued) {
        configDao.findSingleton().orElseThrow().setPccgEndpointUrl(partnerAddress);
        EReferralOutboundTransport transport = mock(EReferralOutboundTransport.class);
        when(transport.redeliverViaDirectPartnerWithoutLogging(any(), any(), any(), any())).thenReturn(
                new EReferralOutboundTransport.DeliveryResult(true, 200, "mh", "corr", null, null, false));
        new EReferralOutboundRetryDeliveryHandler(transport, configDao, requestDao, communicationDao)
                .attemptRedelivery(queued);
        ArgumentCaptor<Bundle> sent = ArgumentCaptor.forClass(Bundle.class);
        verify(transport).redeliverViaDirectPartnerWithoutLogging(any(), any(), sent.capture(), any());
        return sent.getValue();
    }

    private String run(ActionSupport action, MockHttpServletRequest request, MockHttpServletResponse response)
            throws Exception {
        for (String privilege : List.of("r", "w")) {
            when(securityInfoManager.hasPrivilege(any(), anyString(), org.mockito.ArgumentMatchers.eq(privilege),
                    org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
            when(securityInfoManager.hasPrivilege(any(), anyString(), org.mockito.ArgumentMatchers.eq(privilege),
                    org.mockito.ArgumentMatchers.eq("1001"))).thenReturn(true);
        }
        LoggedInInfo clinician = new LoggedInInfo();
        clinician.setLoggedInProvider(new Provider("999998"));
        request.getSession(true).setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
        ActionContext.of().bind();
        try {
            ServletActionContext.setRequest(request);
            ServletActionContext.setResponse(response);
            return action.execute();
        } finally {
            ActionContext.clear();
        }
    }

    private static String readPage(String name) throws Exception {
        return Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/integration/ereferral", name));
    }

    private static final String NO_REASON = "The newest message gives no reason for referral.";
    private static final String ANSWER_NOT_SHOWN =
            "The answer holds a file or other content that CARLOS cannot show. Ask the sender for it.";
    private static final String UCUM = "http://unitsofmeasure.org";

    @Test
    void shouldShowReasonServicePriorityAndNotes_onPageAndInBothPdfs(@TempDir Path directory) throws Exception {
        ServiceRequest sr = buildFakeServiceRequest("fake-sr-reason", "eReferral");
        sr.addReasonCode(new CodeableConcept().addCoding(
                new Coding("http://snomed.info/sct", "FAKE-1", "FAKE chest pain <on exertion>")));
        sr.setCode(new CodeableConcept().addCoding(
                new Coding("http://snomed.info/sct", "FAKE-2", "FAKE cardiology service")));
        sr.setPriority(ServiceRequest.ServiceRequestPriority.URGENT);
        sr.addNote().setText("FAKE note: please call the daughter");
        receiveServiceRequest(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-reason", sr);

        assertThat(readCopies("fake-sr-reason", null, directory)).allSatisfy(copy -> assertThat(copy).contains(
                CANARY_REASON, "FAKE chest pain <on exertion>", "FAKE cardiology service", "urgent",
                "FAKE note: please call the daughter"));
    }

    @Test
    void shouldSayThatNewestMessageGivesNoReason_whenUpdateLeavesItOut(@TempDir Path directory) throws Exception {
        ServiceRequest sr = buildFakeServiceRequest("fake-sr-update", "eReferral");
        receiveServiceRequest(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-first", sr);
        sr.setReasonCode(null);
        receiveServiceRequest(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-second", sr);

        assertThat(readCopies("fake-sr-update", null, directory)).allSatisfy(copy ->
                assertThat(copy).contains(NO_REASON).doesNotContain(CANARY_REASON));
    }

    @Test
    void shouldPointToTheForm_whenReasonCanStandInItsAnswers(@TempDir Path directory) throws Exception {
        ServiceRequest sr = buildFakeServiceRequest("fake-sr-form", "eReferral");
        sr.setReasonCode(null);
        receiveServiceRequest(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-form", sr, buildFakeQr("fake-qr-reason"));

        List<String> copies = readCopies("fake-sr-form", null, directory);

        assertThat(copies).isNotEmpty().allSatisfy(copy -> assertThat(copy).doesNotContain(NO_REASON)
                .contains("The newest message gives no separate reason for referral.",
                        "A form came with this referral and may give it: see its answers below.",
                        "Clinical Reason", CANARY_QR_ANSWER));
    }

    @Test
    void shouldShowAnswersOfEachForm_onTheDetailsPage(@TempDir Path directory) throws Exception {
        QuestionnaireResponse first = buildFakeQr("fake-qr-first");
        first.getItem().getFirst().addAnswer().setValue(new StringType("FAKE <b>second</b> answer & more"));
        first.addItem().setLinkId("empty").setText("FAKE question left blank");
        QuestionnaireResponse second = new QuestionnaireResponse();
        second.setId("fake-qr-second");
        second.setQuestionnaire("https://eforms.example.test/Questionnaire/fake-history");
        second.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        second.addItem().setLinkId("group").setText("FAKE group").addItem().setLinkId("smoker").setText("FAKE smoker?")
                .addAnswer().setValue(new BooleanType(false));
        receiveServiceRequest(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-forms",
                buildFakeServiceRequest("fake-sr-forms", "eReferral"), first, second);

        String page = readDetailPage("fake-sr-forms", null, directory);

        assertThat(page).contains("Answers in the Attached Form")
                .containsSubsequence("Clinical Reason", CANARY_QR_ANSWER, "FAKE <b>second</b> answer & more")
                .contains("FAKE smoker? false")
                .doesNotContain("FAKE question left blank", "CARLOS cannot show its answers");
    }

    static List<Arguments> answersThatAreNotText() {
        Reference unnamed = new Reference();
        unnamed.setIdentifier(new Identifier().setValue("FAKE-77"));
        StringType declined = new StringType();
        declined.addExtension("http://hl7.org/fhir/StructureDefinition/data-absent-reason", new CodeType("asked-declined"));
        return List.of(
                Arguments.of("a file with a title", "FAKE letter.pdf",
                        new Attachment().setTitle("FAKE letter.pdf").setUrl("https://eforms.example.test/Binary/1")),
                Arguments.of("a file without a title", "",
                        new Attachment().setContentType("image/png").setData("FAKE picture".getBytes(StandardCharsets.UTF_8))),
                Arguments.of("a file whose title looks like markup", "", new Attachment().setTitle("FAKE <form 1>.pdf")),
                Arguments.of("a reference without a name", "", unnamed),
                Arguments.of("a reason why there is no answer", "", declined));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("answersThatAreNotText")
    void shouldSayThatAnswerIsNotShown_whenItIsNoText(
            String kind, String shown, Type value, @TempDir Path directory) throws Exception {
        QuestionnaireResponse form = buildFakeQr("fake-qr-file");
        form.getItem().getFirst().setText("FAKE referral letter").getAnswer().getFirst().setValue(value);
        ServiceRequest sr = buildFakeServiceRequest("fake-sr-file", "eReferral");
        sr.setReasonCode(null);
        receiveServiceRequest(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-file", sr, form);

        assertThat(readCopies("fake-sr-file", null, directory)).allSatisfy(copy -> assertThat(copy)
                .doesNotContain(NO_REASON)
                .contains("A form came with this referral and may give it: see its answers below.")
                .containsSubsequence("FAKE referral letter", shown, ANSWER_NOT_SHOWN));
    }

    @Test
    void shouldShowOtherAnswers_besideTheOneThatIsAFile(@TempDir Path directory) throws Exception {
        QuestionnaireResponse form = buildFakeQr("fake-qr-mixed");
        form.getItem().getFirst().addAnswer().setValue(new Attachment().setTitle("FAKE letter.pdf"));
        form.addItem().setLinkId("smoker").setText("FAKE smoker?").addAnswer().setValue(new BooleanType(false));
        receiveServiceRequest(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-mixed",
                buildFakeServiceRequest("fake-sr-mixed", "eReferral"), form);

        assertThat(readCopies("fake-sr-mixed", null, directory)).allSatisfy(copy -> assertThat(copy)
                .containsSubsequence(CANARY_QR_ANSWER, "FAKE letter.pdf", ANSWER_NOT_SHOWN, "FAKE smoker?", "false")
                .containsOnlyOnce(ANSWER_NOT_SHOWN));
    }

    @ParameterizedTest
    @CsvSource({"<, mL/min, , < 15 mL/min", "<=, , mg/dL, <= 15 mg/dL", ">=, mL/min, mg/dL, >= 15 mL/min",
            ">, , , > 15", ", mL/min, , 15 mL/min"})
    void shouldShowMeasuredAnswer_withItsLimitAndUnit(
            String comparator, String unit, String code, String shown, @TempDir Path directory) throws Exception {
        Quantity measured = new Quantity().setValue(new BigDecimal("15"))
                .setUnit(unit).setCode(code).setSystem(code == null ? null : UCUM);
        if (comparator != null) {
            measured.setComparator(Quantity.QuantityComparator.fromCode(comparator));
        }

        assertThat(readCopiesOfMeasuredAnswer(measured, directory)).allSatisfy(copy -> assertThat(copy)
                .containsPattern("FAKE measured ?" + Pattern.quote(shown) + "\\s*FAKE next question"));
    }

    @ParameterizedTest
    @CsvSource({UCUM + ", , 1", ", , 1", UCUM + ", 1, 1", UCUM + ", , {score}", UCUM + ", , 1{score}"})
    void shouldShowNumberAlone_whenItHasNoUnit(
            String system, String unit, String code, @TempDir Path directory) throws Exception {
        Quantity count = new Quantity().setValue(new BigDecimal("3")).setUnit(unit).setCode(code).setSystem(system);

        assertThat(readCopiesOfMeasuredAnswer(count, directory)).allSatisfy(copy -> assertThat(copy)
                .containsPattern("FAKE measured ?3\\s*FAKE next question"));
    }

    @ParameterizedTest
    @CsvSource({"http://snomed.info/sct, 258684004", ", mg/dL"})
    void shouldSayThatUnitIsNotShown_whenItsCodeIsUnknown(
            String system, String code, @TempDir Path directory) throws Exception {
        Quantity dose = new Quantity().setValue(new BigDecimal("500")).setCode(code).setSystem(system);

        assertThat(readCopiesOfMeasuredAnswer(dose, directory)).allSatisfy(copy -> assertThat(copy)
                .containsPattern("FAKE measured ?500\\s*" + Pattern.quote(ANSWER_NOT_SHOWN) + "\\s*FAKE next question"));
    }

    private List<String> readCopiesOfMeasuredAnswer(Quantity measured, Path directory) throws Exception {
        QuestionnaireResponse form = buildFakeQr("fake-qr-measured");
        form.getItem().getFirst().setText("FAKE measured").getAnswer().getFirst().setValue(measured);
        form.addItem().setLinkId("next").setText("FAKE next question").addAnswer().setValue(new BooleanType(false));
        receiveServiceRequest(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-measured",
                buildFakeServiceRequest("fake-sr-measured", "eReferral"), form);
        return readCopies("fake-sr-measured", null, directory);
    }

    @Test
    void shouldSayThatFormCannotBeShown_whenStoredFormIsUnreadable(@TempDir Path directory) throws Exception {
        receiveServiceRequest(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-damaged",
                buildFakeServiceRequest("fake-sr-damaged", "eReferral"), buildFakeQr("fake-qr-damaged"),
                buildFakeQr("fake-qr-whole"));
        qrStore.get("fake-qr-damaged").setResponseJson("{ not a form");

        assertThat(readDetailPage("fake-sr-damaged", null, directory))
                .contains("A form came with this referral, but CARLOS cannot show its answers.",
                        CANARY_REASON, CANARY_QR_ANSWER);
    }

    @Test
    void shouldGiveNoFormSection_whenFormHasNoAnswers(@TempDir Path directory) throws Exception {
        QuestionnaireResponse blank = new QuestionnaireResponse();
        blank.setId("fake-qr-blank");
        blank.setQuestionnaire("https://eforms.example.test/Questionnaire/fake-cardio");
        blank.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        blank.addItem().setLinkId("reason").setText("Clinical Reason");
        ServiceRequest sr = buildFakeServiceRequest("fake-sr-blank", "eReferral");
        sr.setReasonCode(null);
        receiveServiceRequest(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-blank", sr, blank);

        assertThat(readDetailPage("fake-sr-blank", null, directory)).contains(NO_REASON)
                .doesNotContain("Answers in the Attached Form", "see its answers below");
    }

    @Test
    void shouldShowReasonOfLinkedConsultation_ratherThanThatOfMessage(@TempDir Path directory) throws Exception {
        ServiceRequest sr = buildFakeServiceRequest("fake-sr-linked", "eReferral");
        sr.setPriority(ServiceRequest.ServiceRequestPriority.ASAP);
        receiveServiceRequest(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-linked", sr);
        requestStore.get("fake-sr-linked").setConsultationRequestId(77);
        ConsultationRequest consultation = new ConsultationRequest();
        consultation.setReasonForReferral("FAKE reason typed in the consultation");
        ConsultationRequestDao consultations = mock(ConsultationRequestDao.class);
        when(consultations.find(any())).thenReturn(consultation);

        assertThat(readCopies("fake-sr-linked", consultations, directory)).allSatisfy(copy ->
                assertThat(copy).contains("FAKE reason typed in the consultation", "asap")
                        .doesNotContain(CANARY_REASON));
    }

    @Test
    void shouldReadOnlyThisReferral_fromStoredMessage(@TempDir Path directory) throws Exception {
        EReferralRequest referral = storeReferral("fake-sr-own", EReferralRequest.WORKFLOW_EREFERRAL, "active");
        ServiceRequest origin = buildFakeServiceRequest("fake-sr-origin", "eReferral");
        origin.setReasonCode(List.of(new CodeableConcept().setText("FAKE reason of another request")));
        referral.setPayloadJson(EReferralMessageBundleBuilder.encode(
                EReferralMessageBundleBuilder.buildServiceRequestBundle(
                        EReferralEventCode.ADD_SERVICE_REQUEST, "mh-two",
                        "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                        origin, null, List.of(buildFakeServiceRequest("fake-sr-own", "eReferral")))));

        assertThat(readCopies("fake-sr-own", null, directory)).allSatisfy(copy ->
                assertThat(copy).contains(CANARY_REASON).doesNotContain("FAKE reason of another request"));

        referral.setPayloadJson("{ not a message");
        assertThat(readCopies("fake-sr-own", null, directory)).allSatisfy(copy ->
                assertThat(copy).contains(NO_REASON));
    }

    private void receiveServiceRequest(
            EReferralEventCode event, String messageHeaderId, ServiceRequest sr, Resource... attached) {
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(EReferralMessageBundleBuilder.buildServiceRequestBundle(
                        event, messageHeaderId,
                        "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                        sr, buildFakePatient("1001"), List.of(attached))),
                "fake-client", "999998", 1001, "corr-" + messageHeaderId);
    }

    /** The text a clinician reads on the details page and in each of the two PDFs. */
    private List<String> readCopies(String srId, ConsultationRequestDao consultations, Path directory)
            throws Exception {
        var packet = new PrintEReferralPacket2Action(securityInfoManager, onAvailability, requestDao, qrDao,
                new SdcQuestionnaireService(), new EReferralPdfComposer());
        packet.setConsultationRequestDao(consultations);
        packet.setServiceRequestId(srId);
        var summary = new EReferralPdfDownload2Action(onAvailability, requestDao, qrDao,
                new SdcQuestionnaireService(), new EReferralPdfComposer(), securityInfoManager);
        summary.setConsultationRequestDao(consultations);
        summary.setServiceRequestId(srId);
        return List.of(readDetailPage(srId, consultations, directory), readPdf(packet), readPdf(summary));
    }

    private String readDetailPage(String srId, ConsultationRequestDao consultations, Path directory)
            throws Exception {
        var action = new ViewEReferralDetail2Action(
                securityInfoManager, onAvailability, requestDao, communicationDao, qrDao, messageLogDao,
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class), configDao,
                new SdcQuestionnaireService());
        action.setConsultationRequestDao(consultations);
        action.setServiceRequestId(srId);
        MockHttpServletRequest shown = new MockHttpServletRequest("GET", "/ereferral/viewDetail");
        assertThat(run(action, shown, new MockHttpServletResponse())).isEqualTo("success");
        String page = "/WEB-INF/jsp/integration/ereferral/detail.jsp";
        try (var server = JspRenderServer.builder(directory).jsp(page).start()) {
            return server.render(page, request -> shown.getAttributeNames().asIterator()
                            .forEachRemaining(name -> request.setAttribute(name, shown.getAttribute(name))))
                    .assertOk().document().text();
        }
    }

    private String readPdf(ActionSupport action) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        run(action, new MockHttpServletRequest("GET", "/ereferral/printPacket"), response);
        StringBuilder text = new StringBuilder();
        try (PdfReader pdf = new PdfReader(response.getContentAsByteArray())) {
            for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                text.append(new PdfTextExtractor(pdf).getTextFromPage(page)).append(' ');
            }
        }
        return text.toString().replaceAll("\\s+", " ");
    }

    private static final String MORNING = "2027-01-15T14:00:00Z";
    private static final String NEXT_WEEK = "2027-01-22T19:30:00Z";
    private static final String PLACE = "FAKE Harbour Clinic, 12 FAKE Street, Barrie, ON, X0X 0X0";

    @Test
    void shouldShowAppointment_withTimeStatusPlaceAndInstructions(@TempDir Path directory) throws Exception {
        storeReferral("fake-sr-appt", EReferralRequest.WORKFLOW_EREFERRAL, "active");

        String answer = receiveAppointments(EReferralEventCode.NOTIFY_ADD_APPOINTMENT, "mh-booked",
                appointment("fake-appt-1", Appointment.AppointmentStatus.BOOKED, MORNING));

        assertThat(answer).contains("Appointment recorded");
        assertThat(readCopies("fake-sr-appt", null, directory)).allSatisfy(copy -> assertThat(copy).contains(
                onClinicClock(MORNING), "booked", PLACE, "FAKE assessment <by phone>", "FAKE bring your medication list",
                "FAKE parking behind the building"));
    }

    @Test
    void shouldChangeStoredAppointment_whenPartnerSendsUpdate(@TempDir Path directory) throws Exception {
        storeReferral("fake-sr-appt", EReferralRequest.WORKFLOW_EREFERRAL, "active");
        receiveAppointments(EReferralEventCode.NOTIFY_ADD_APPOINTMENT, "mh-booked",
                appointment("fake-appt-1", Appointment.AppointmentStatus.BOOKED, MORNING));

        String answer = receiveAppointments(EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-moved",
                appointment("fake-appt-1", Appointment.AppointmentStatus.PENDING, NEXT_WEEK));

        assertThat(answer).contains("Appointment recorded");
        assertThat(requestStore.get("fake-sr-appt").getTaskStatus()).as("no Task was sent").isEqualTo("received");
        assertThat(readCopies("fake-sr-appt", null, directory)).allSatisfy(copy -> assertThat(copy)
                .contains(onClinicClock(NEXT_WEEK), "pending").doesNotContain(onClinicClock(MORNING), "booked"));
    }

    @Test
    void shouldStoreEveryAppointmentAndTaskStatus_whenUpdateCarriesBoth(@TempDir Path directory) throws Exception {
        storeReferral("fake-sr-appt", EReferralRequest.WORKFLOW_EREFERRAL, "active");
        Bundle message = appointmentMessage(EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-both",
                appointment("fake-appt-1", Appointment.AppointmentStatus.FULFILLED, MORNING),
                appointment("fake-appt-2", Appointment.AppointmentStatus.BOOKED, NEXT_WEEK));
        Task task = new Task();
        task.setId("fake-task-1");
        task.setStatus(Task.TaskStatus.ACCEPTED);
        task.setFocus(new Reference("ServiceRequest/fake-sr-appt"));
        message.addEntry().setResource(task);

        receiveMessage(message);

        assertThat(requestStore.get("fake-sr-appt").getTaskStatus()).isEqualTo("accepted");
        assertThat(readCopies("fake-sr-appt", null, directory)).allSatisfy(copy -> assertThat(copy).contains(
                onClinicClock(MORNING), "fulfilled", onClinicClock(NEXT_WEEK), "booked"));
    }

    @ParameterizedTest
    @CsvSource({"notify-add-appointment", "notify-update-process-request"})
    void shouldNotAnswerRecorded_whenAppointmentCannotBeStored(String event) {
        storeReferral("fake-sr-appt", EReferralRequest.WORKFLOW_EREFERRAL, "active");
        EReferralEventCode eventCode = EReferralEventCode.fromCode(event).orElseThrow();
        Appointment withoutStatus = appointment("fake-appt-1", null, MORNING);
        Appointment ofOtherReferral = appointment("fake-appt-2", Appointment.AppointmentStatus.BOOKED, MORNING);
        ofOtherReferral.setBasedOn(List.of(new Reference("ServiceRequest/fake-sr-other")));
        Appointment withoutId = appointment(null, Appointment.AppointmentStatus.BOOKED, MORNING);

        for (Appointment refused : List.of(withoutStatus, ofOtherReferral, withoutId)) {
            assertThatThrownBy(() -> receiveAppointments(eventCode, "mh-refused",
                    appointment("fake-appt-good", Appointment.AppointmentStatus.BOOKED, NEXT_WEEK), refused))
                    .isInstanceOfSatisfying(EReferralMessageValidationException.class,
                            ex -> assertThat(ex.getHttpStatus()).isEqualTo(422));
        }
        assertThat(requestStore.get("fake-sr-appt")).hasFieldOrPropertyWithValue("appointmentsJson", null);
        assertThat(msgLogStore).isEmpty();
    }

    @Test
    void shouldEraseAppointments_whenReferralIsRevoked() {
        EReferralRequest referral = storeReferral("fake-sr-appt", EReferralRequest.WORKFLOW_EREFERRAL, "active");
        receiveAppointments(EReferralEventCode.NOTIFY_ADD_APPOINTMENT, "mh-booked",
                appointment("fake-appt-1", Appointment.AppointmentStatus.BOOKED, MORNING));
        assertThat(referral).extracting("appointmentsJson").asString().contains("FAKE Harbour Clinic");

        revocationService.revokeAndErasePhi("fake-sr-appt", "999998", "fake-client", "corr-revoke");

        assertThat(referral).hasFieldOrPropertyWithValue("appointmentsJson", null);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreserveLocalAppointment_whenNoChangeToTheSelectedVisitArrives(boolean includeOtherVisit) {
        ConsultationRequest consultation = linkedConsultation();
        Bundle current = appointmentMessage(EReferralEventCode.NOTIFY_ADD_APPOINTMENT, "mh-current",
                appointment("fake-appt-1", Appointment.AppointmentStatus.BOOKED, NEXT_WEEK));
        current.setTimestamp(Date.from(Instant.parse("2026-12-20T08:00:00Z")));
        receiveMessage(current);
        assertThat(consultation.getAppointmentDate()).isEqualTo(Date.from(Instant.parse(NEXT_WEEK)));

        // Clinic staff then reschedule the consultation locally.
        Date local = Date.from(Instant.parse("2027-01-28T14:00:00Z"));
        consultation.setAppointmentDate(local);
        consultation.setAppointmentTime(local);
        Bundle stale = appointmentMessage(EReferralEventCode.NOTIFY_ADD_APPOINTMENT, "mh-stale",
                appointment("fake-appt-1", Appointment.AppointmentStatus.CANCELLED, MORNING));
        if (includeOtherVisit) {
            stale.addEntry().setResource(appointment("fake-appt-2", Appointment.AppointmentStatus.FULFILLED, MORNING));
        }
        stale.setTimestamp(Date.from(Instant.parse("2026-12-19T08:00:00Z")));
        receiveMessage(stale);

        assertThat(consultation.getAppointmentDate()).isEqualTo(local);
        assertThat(consultation.getAppointmentTime()).isEqualTo(io.github.carlos_emr.carlos.utility.TimeOfDay.of(local));
    }

    private ConsultationRequest linkedConsultation() {
        storeReferral("fake-sr-appt", EReferralRequest.WORKFLOW_EREFERRAL, "active").setConsultationRequestId(77);
        ConsultationRequest consultation = new ConsultationRequest();
        ConsultationRequestDao consultations = mock(ConsultationRequestDao.class);
        when(consultations.find(any())).thenReturn(consultation);
        messagingService = new EReferralDirectMessagingService(
                onAvailability, configDao, requestDao, messageLogDao, communicationDao, qrDao,
                revocationService, new SdcQuestionnaireService(), null, consultations, null,
                securityInfoManager, null, fixedClock);
        return consultation;
    }

    @Test
    void shouldKeepDateOfNextVisit_whenAnotherAppointmentIsOverOrCancelled() {
        ConsultationRequest consultation = linkedConsultation();
        receiveAppointments(EReferralEventCode.NOTIFY_ADD_APPOINTMENT, "mh-next",
                appointment("fake-appt-1", Appointment.AppointmentStatus.BOOKED, NEXT_WEEK));
        receiveAppointments(EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-over",
                appointment("fake-appt-2", Appointment.AppointmentStatus.FULFILLED, MORNING),
                appointment("fake-appt-3", Appointment.AppointmentStatus.CANCELLED, MORNING));

        assertThat(consultation.getAppointmentDate()).isEqualTo(Date.from(Instant.parse(NEXT_WEEK)));

        Bundle late = appointmentMessage(EReferralEventCode.NOTIFY_ADD_APPOINTMENT, "mh-late",
                appointment("fake-appt-4", Appointment.AppointmentStatus.BOOKED, MORNING));
        late.setTimestamp(Date.from(Instant.parse("2026-01-02T08:00:00Z")));
        receiveMessage(late);

        assertThat(consultation.getAppointmentDate()).as("a message sent before the others arrives last")
                .isEqualTo(Date.from(Instant.parse(NEXT_WEEK)));
        assertThat(EReferralAppointments.read(requestStore.get("fake-sr-appt").getAppointmentsJson()))
                .extracting(EReferralAppointments.Entry::id).contains("fake-appt-4");
    }

    @Test
    void shouldNameThePractitionerOfEachOffice_whenSeveralTakePart(@TempDir Path directory) throws Exception {
        storeReferral("fake-sr-appt", EReferralRequest.WORKFLOW_EREFERRAL, "active");
        Bundle message = bookedMessage();
        addFamilyDoctor(message);

        receiveMessage(message);

        assertThat(readCopies("fake-sr-appt", null, directory)).allSatisfy(copy -> assertThat(copy).contains(
                PLACE + " (FAKE Specialist); FAKE Family Practice (FAKE Family Doctor)"));
    }

    @Test
    void shouldLeaveOutTheOffice_ofPractitionerWhoDoesNotSeeThePatient() {
        storeReferral("fake-sr-appt", EReferralRequest.WORKFLOW_EREFERRAL, "active");
        Bundle informed = bookedMessage();
        addFamilyDoctor(informed).setRequired(Appointment.ParticipantRequired.INFORMATIONONLY);
        Bundle referrer = bookedMessage();
        addFamilyDoctor(referrer);
        ServiceRequest referral = buildFakeServiceRequest("fake-sr-appt", "eReferral");
        referral.setRequester(new Reference("urn:uuid:fake-role-gp"));
        referrer.addEntry().setResource(referral);
        booked(referrer).addParticipant().setActor(new Reference().setDisplay("FAKE patient, named without an address"));

        assertThat(placeAfter(informed)).isEqualTo(PLACE + " (FAKE Specialist)");
        assertThat(placeAfter(referrer)).isEqualTo(PLACE + " (FAKE Specialist)");
    }

    @Test
    void shouldShowParticipatingLocation_ratherThanAnyOffice() {
        storeReferral("fake-sr-appt", EReferralRequest.WORKFLOW_EREFERRAL, "active");
        for (Reference place : List.of(new Reference("Location/fake-hospital"), new Reference().setType("Location"))) {
            Bundle message = bookedMessage();
            booked(message).addParticipant().setActor(place.setDisplay("FAKE Hospital, Toronto"));

            assertThat(placeAfter(message)).as("address %s", place.getReference()).isEqualTo("FAKE Hospital, Toronto");
        }
    }

    /** Samples of the Ontario guide write the street only into the text, next to a separate city and postal code. */
    @Test
    void shouldKeepStreet_whenAddressGivesItOnlyInItsText() {
        storeReferral("fake-sr-appt", EReferralRequest.WORKFLOW_EREFERRAL, "active");
        Bundle message = bookedMessage();
        Address address = message.getEntry().stream().map(Bundle.BundleEntryComponent::getResource)
                .filter(Location.class::isInstance).map(Location.class::cast).findFirst().orElseThrow().getAddress();

        address.setText("12 FAKE Street, Barrie, ON X0X 0X0, Canada");
        assertThat(placeAfter(message)).as("street apart as well").isEqualTo(PLACE + " (FAKE Specialist)");

        String withText = "FAKE Harbour Clinic, 12 FAKE Street, Barrie, ON X0X 0X0, Canada (FAKE Specialist)";
        address.setLine(null);
        assertThat(placeAfter(message)).as("no street apart").isEqualTo(withText);
        address.addLineElement().addExtension(
                "http://hl7.org/fhir/StructureDefinition/data-absent-reason", new CodeType("unknown"));
        assertThat(placeAfter(message)).as("street apart marked as unknown").isEqualTo(withText);

        address.setText(null);
        assertThat(placeAfter(message)).as("no street at all")
                .isEqualTo("FAKE Harbour Clinic, Barrie, ON, X0X 0X0 (FAKE Specialist)");
    }

    @Test
    void shouldTakeNeitherPatientNorReferrer_forAnotherResourceWithSameNumber() {
        storeReferral("fake-sr-appt", EReferralRequest.WORKFLOW_EREFERRAL, "active");
        Bundle message = bookedMessage();
        booked(message).addParticipant().setActor(new Reference("Patient/fake-place-1"));
        ServiceRequest referral = buildFakeServiceRequest("fake-sr-appt", "eReferral");
        referral.setRequester(new Reference("Practitioner/fake-role-1"));
        message.addEntry().setResource(referral);

        assertThat(placeAfter(message)).isEqualTo(PLACE + " (FAKE Specialist)");
    }

    /** A published sample of the Ontario guide gives the referring doctor and the specialist the same id. */
    @Test
    void shouldGiveNoPlace_whenTwoPractitionersShareOneId() {
        storeReferral("fake-sr-appt", EReferralRequest.WORKFLOW_EREFERRAL, "active");
        for (String fullUrl : new String[] {null, "urn:uuid:fake-role-1"}) {
            Bundle message = bookedMessage();
            message.getEntry().stream().filter(entry -> entry.getResource() instanceof PractitionerRole)
                    .forEach(entry -> entry.setFullUrl(fullUrl));
            PractitionerRole other = new PractitionerRole();
            other.setId("fake-role-1");
            message.addEntry().setFullUrl(fullUrl).setResource(other);

            assertThat(placeAfter(message)).as("fullUrl %s", fullUrl).isNull();
        }
    }

    private static Bundle bookedMessage() {
        return appointmentMessage(EReferralEventCode.NOTIFY_ADD_APPOINTMENT, "mh-place",
                appointment("fake-appt-1", Appointment.AppointmentStatus.BOOKED, MORNING));
    }

    private static Appointment booked(Bundle message) {
        return (Appointment) message.getEntry().get(1).getResource();
    }

    private static Appointment.AppointmentParticipantComponent addFamilyDoctor(Bundle message) {
        PractitionerRole role = new PractitionerRole();
        role.setId("fake-role-gp");
        role.addLocation(new Reference("urn:uuid:fake-place-gp"));
        role.setPractitioner(new Reference("urn:uuid:fake-gp").setDisplay("FAKE Family Doctor"));
        Location office = new Location();
        office.setId("fake-place-gp");
        office.setName("FAKE Family Practice");
        message.addEntry().setResource(role);
        message.addEntry().setResource(office);
        return booked(message).addParticipant().setActor(new Reference("urn:uuid:fake-role-gp"));
    }

    private String placeAfter(Bundle message) {
        ((MessageHeader) message.getEntryFirstRep().getResource()).setId("mh-place-" + seq.incrementAndGet());
        receiveMessage(message);
        return EReferralAppointments.read(requestStore.get("fake-sr-appt").getAppointmentsJson()).get(0).place();
    }

    private static Appointment appointment(String id, Appointment.AppointmentStatus status, String start) {
        Appointment appointment = new Appointment();
        appointment.setId(id);
        appointment.setStatus(status);
        appointment.setStart(Date.from(Instant.parse(start)));
        appointment.setEnd(Date.from(Instant.parse(start).plusSeconds(1800)));
        appointment.setDescription("FAKE assessment <by phone>");
        appointment.setPatientInstruction("FAKE bring your medication list");
        appointment.setComment("FAKE parking behind the building");
        appointment.addParticipant().setActor(new Reference("urn:uuid:fake-role-1").setDisplay("FAKE Specialist"));
        return appointment;
    }

    /** Shaped like the guide's samples: the place is that of the role in which the practitioner takes part. */
    private static Bundle appointmentMessage(
            EReferralEventCode event, String messageHeaderId, Appointment... appointments) {
        Bundle message = EReferralMessageBundleBuilder.buildAppointmentBundle(
                messageHeaderId, "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                "fake-sr-appt", appointments[0]);
        ((MessageHeader) message.getEntryFirstRep().getResource()).getEventCoding().setCode(event.getCode());
        for (int i = 1; i < appointments.length; i++) {
            message.addEntry().setResource(appointments[i]);
        }
        PractitionerRole role = new PractitionerRole();
        role.setId("fake-role-1");
        role.addLocation(new Reference("urn:uuid:fake-place-1"));
        message.addEntry().setResource(role);
        Location place = new Location();
        place.setId("fake-place-1");
        place.setName("FAKE Harbour Clinic");
        place.getAddress().addLine("12 FAKE Street").setCity("Barrie").setState("ON").setPostalCode("X0X 0X0");
        message.addEntry().setResource(place);
        return message;
    }

    private String receiveAppointments(EReferralEventCode event, String messageHeaderId, Appointment... appointments) {
        return receiveMessage(appointmentMessage(event, messageHeaderId, appointments));
    }

    private String receiveMessage(Bundle message) {
        return messagingService.processInboundMessage(EReferralMessageBundleBuilder.encode(message),
                "fake-client", "999998", 1001, "corr-appt").responseJson();
    }

    private static String onClinicClock(String instant) {
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(Instant.parse(instant).atZone(ZoneId.systemDefault()));
    }

    @Test
    @DisplayName("should revoke referral when revoke-service-request carries only urn:uuid focus without ServiceRequest entry")
    void shouldRevokeReferral_whenRevokeNoticeCarriesOnlyUrnUuidFocus() {
        String srId = "fake-sr-urn-focus-only";
        receiveServiceRequest(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-add-urn-focus",
                buildFakeServiceRequest(srId, "eReferral"));
        assertThat(requestStore.get(srId).isRevoked()).isFalse();

        String focusOnlyRevokeJson = """
                {"resourceType": "Bundle", "type": "message",
                 "entry": [
                   {"fullUrl": "urn:uuid:mh-rev-focus-only",
                    "resource": {"resourceType": "MessageHeader", "id": "mh-rev-focus-only",
                     "eventCoding": {"system": "https://ehealthontario.ca/fhir/CodeSystem/message-event-code",
                                     "code": "revoke-service-request"},
                     "destination": [{"name": "RMS Target", "endpoint": "https://emr.example.test/carlos/fhir/r4"}],
                     "source": {"name": "RMS Source", "endpoint": "https://source.example.test/fhir/r4"},
                     "focus": [{"reference": "urn:uuid:%s"}]}}]}
                """.formatted(srId);

        var outcome = messagingService.processInboundMessage(
                focusOnlyRevokeJson, "fake-client", "999998", 1001, "corr-urn-rev");
        assertThat(outcome.httpStatus()).isEqualTo(200);
        assertThat(requestStore.get(srId).isRevoked()).isTrue();
    }

    @Test
    @DisplayName("should recompute linked ConsultationRequest appointment date/time when appointments are added and cancelled")
    void shouldRecomputeConsultationAppointment_whenAppointmentsAddedAndCancelled() {
        var consultDao = mock(io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao.class);
        var consult = new io.github.carlos_emr.carlos.commn.model.ConsultationRequest();
        org.springframework.test.util.ReflectionTestUtils.setField(consult, "id", 55);
        when(consultDao.find(Integer.valueOf(55))).thenReturn(consult);

        messagingService = new EReferralDirectMessagingService(
                onAvailability, configDao, requestDao, messageLogDao, communicationDao, qrDao,
                revocationService, new SdcQuestionnaireService(), null, consultDao, null,
                securityInfoManager, null, fixedClock);
        DemographicDao demographicDao = mock(DemographicDao.class);
        when(demographicDao.getDemographicById(any())).thenAnswer(inv ->
                chartHins.containsKey(inv.getArgument(0, Integer.class)) ? chart(inv.getArgument(0)) : null);
        when(demographicDao.searchByHealthCard(anyString())).thenAnswer(inv -> chartHins.entrySet().stream()
                .filter(entry -> entry.getValue().equals(inv.getArgument(0)))
                .map(entry -> chart(entry.getKey()))
                .toList());
        messagingService.setDemographicDao(demographicDao);

        receiveServiceRequest(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-add-consult-appt",
                buildFakeServiceRequest("fake-sr-appt", "eReferral"));
        requestStore.get("fake-sr-appt").setConsultationRequestId(55);

        String earlier = "2026-12-20T14:00:00Z";
        String later = "2026-12-22T16:30:00Z";
        receiveAppointments(EReferralEventCode.NOTIFY_ADD_APPOINTMENT, "mh-appt-early",
                appointment("fake-appt-early", Appointment.AppointmentStatus.BOOKED, earlier));
        receiveAppointments(EReferralEventCode.NOTIFY_ADD_APPOINTMENT, "mh-appt-late",
                appointment("fake-appt-late", Appointment.AppointmentStatus.BOOKED, later));
        Date laterDate = Date.from(Instant.parse(later));
        Date earlierDate = Date.from(Instant.parse(earlier));
        assertThat(consult.getAppointmentDate()).isEqualTo(laterDate);
        assertThat(consult.getAppointmentTime())
                .isEqualTo(io.github.carlos_emr.carlos.utility.TimeOfDay.of(laterDate));

        // Cancel the later appointment -> ConsultationRequest reverts to the earlier active appointment.
        receiveAppointments(EReferralEventCode.NOTIFY_ADD_APPOINTMENT, "mh-appt-late-cancel",
                appointment("fake-appt-late", Appointment.AppointmentStatus.CANCELLED, later));
        assertThat(consult.getAppointmentDate()).isEqualTo(earlierDate);
        assertThat(consult.getAppointmentTime())
                .isEqualTo(io.github.carlos_emr.carlos.utility.TimeOfDay.of(earlierDate));

        // Cancel the remaining appointment -> ConsultationRequest clears both fields to null.
        receiveAppointments(EReferralEventCode.NOTIFY_ADD_APPOINTMENT, "mh-appt-early-cancel",
                appointment("fake-appt-early", Appointment.AppointmentStatus.CANCELLED, earlier));
        assertThat(consult.getAppointmentDate()).isNull();
        assertThat(consult.getAppointmentTime()).isNull();
    }

    @Test
    @DisplayName("should enforce patient chart access before 409 revoked check and run conversion inside one transaction")
    void shouldCheckPatientAccessBeforeRevoked_andRunConversionInSingleTransaction() throws Exception {
        String srId = "fake-sr-conv-auth";
        receiveServiceRequest(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-add-conv-auth",
                buildFakeServiceRequest(srId, "eConsult"));
        requestStore.get(srId).setRevoked(true);

        // Closed chart on a revoked referral must throw SecurityException (403) before 409 revoked check.
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(false);
        var closedAction = new ConvertEConsultToReferral2Action(
                securityInfoManager, onAvailability, requestDao, null, fixedClock);
        closedAction.setConfigDao(configDao);
        closedAction.setMessageLogDao(messageLogDao);
        closedAction.setServiceRequestId(srId);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> run(closedAction, new MockHttpServletRequest("POST", "/ereferral/convertToReferral")))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        // Active referral conversion runs convertToReferralIfActive + messageLog persist inside one TX.
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        requestStore.get(srId).setRevoked(false);
        when(requestDao.convertToReferralIfActive(eq(srId), any(), any())).thenReturn(1);
        var txManager = mock(org.springframework.transaction.PlatformTransactionManager.class);
        var txStatus = mock(org.springframework.transaction.TransactionStatus.class);
        when(txManager.getTransaction(any())).thenReturn(txStatus);

        var okAction = new ConvertEConsultToReferral2Action(
                securityInfoManager, onAvailability, requestDao, null, fixedClock);
        okAction.setConfigDao(configDao);
        okAction.setMessageLogDao(messageLogDao);
        okAction.setTransactionManager(txManager);
        okAction.setServiceRequestId(srId);
        assertThat(run(okAction, new MockHttpServletRequest("POST", "/ereferral/convertToReferral")))
                .isEqualTo("none");
        var order = org.mockito.Mockito.inOrder(txManager, requestDao, messageLogDao);
        order.verify(txManager).getTransaction(any());
        order.verify(requestDao).convertToReferralIfActive(eq(srId), any(), any());
        order.verify(messageLogDao).persist(any(EReferralMessageLog.class));
        order.verify(txManager).commit(txStatus);
    }
}
