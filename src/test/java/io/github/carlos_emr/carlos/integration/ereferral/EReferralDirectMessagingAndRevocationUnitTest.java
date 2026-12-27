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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4RestResourceMapper;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageValidationException;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralOutboundRetryDeliveryHandler;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.ereferral.web.FhirProcessMessageDispatcher;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.Attachment;
import org.hl7.fhir.r4.model.Binary;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.MessageHeader;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.PractitionerRole;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.StringType;
import org.hl7.fhir.r4.model.Task;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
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
class EReferralDirectMessagingAndRevocationUnitTest {

    private static final String CANARY_NAME = "FAKE-CANARY-PATIENT-NAME";
    private static final String CANARY_HIN = "9991112222";
    private static final String CANARY_REASON = "FAKE-CANARY-CLINICAL-REASON";
    private static final String CANARY_QR_ANSWER = "FAKE-CANARY-QUESTIONNAIRE-ANSWER";
    private static final String CANARY_COMM = "FAKE-CANARY-COMMUNICATION-MESSAGE";

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-21T07:05:00Z"), ZoneOffset.UTC);
    private final AtomicLong seq = new AtomicLong(100);

    private Map<String, EReferralRequest> requestStore;
    private Map<String, EReferralMessageLog> msgLogStore;
    private Map<String, EReferralCommunication> commStore;
    private Map<String, EReferralQuestionnaireResponse> qrStore;

    private SmartFeatureAvailability onAvailability;
    private EReferralConfigDao configDao;
    private EReferralRequestDao requestDao;
    private EReferralMessageLogDao messageLogDao;
    private EReferralCommunicationDao communicationDao;
    private EReferralQuestionnaireResponseDao qrDao;
    private io.github.carlos_emr.carlos.managers.SecurityInfoManager securityInfoManager;
    private EReferralRevocationService revocationService;
    private EReferralDirectMessagingService messagingService;
    private DemographicDao demographics;
    private Demographic chart;

    @BeforeEach
    void setUp() {
        requestStore = new ConcurrentHashMap<>();
        msgLogStore = new ConcurrentHashMap<>();
        commStore = new ConcurrentHashMap<>();
        qrStore = new ConcurrentHashMap<>();

        onAvailability = mock(SmartFeatureAvailability.class);
        when(onAvailability.isOntarioBillingRegion()).thenReturn(true);

        EReferralConfig cfg = new EReferralConfig();
        cfg.setId(1);
        cfg.setEnabled(true);
        cfg.setDirectMessagingEnabled(true);
        cfg.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");

        configDao = mock(EReferralConfigDao.class);
        when(configDao.findSingleton()).thenReturn(Optional.of(cfg));

        requestDao = mock(EReferralRequestDao.class);
        when(requestDao.findByFhirServiceRequestIdForUpdate(anyString())).thenAnswer(inv ->
                Optional.ofNullable(requestStore.get(inv.getArgument(0, String.class))));
        when(requestDao.findByFhirServiceRequestId(anyString())).thenAnswer(inv ->
                Optional.ofNullable(requestStore.get(inv.getArgument(0, String.class))));
        when(requestDao.findServiceRequestIdCollisionForAdd(anyString())).thenAnswer(inv ->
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
        when(messageLogDao.findByMessageHeaderId(anyString())).thenAnswer(inv ->
                Optional.ofNullable(msgLogStore.get(inv.getArgument(0, String.class))));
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
        when(securityInfoManager.hasPrivilege(any(), org.mockito.ArgumentMatchers.eq("_ereferral"),
                org.mockito.ArgumentMatchers.eq("w"), org.mockito.ArgumentMatchers.eq("1001")))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), org.mockito.ArgumentMatchers.eq(1001)))
                .thenReturn(true);

        revocationService = new EReferralRevocationService(
                requestDao, communicationDao, qrDao, null, fixedClock);
        messagingService = new EReferralDirectMessagingService(
                onAvailability, configDao, requestDao, messageLogDao, communicationDao, qrDao,
                revocationService, new SdcQuestionnaireService(), null, null, null,
                securityInfoManager, null, fixedClock);
        chart = new Demographic();
        chart.setDemographicNo(1001);
        chart.setHcType("ON");
        chart.setHin(CANARY_HIN);
        demographics = mock(DemographicDao.class);
        when(demographics.getDemographicById(1001)).thenReturn(chart);
        var platform = new SmartPlatformConfig();
        platform.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");
        var settings = mock(SmartPlatformConfigDao.class);
        when(settings.findSingleton()).thenReturn(Optional.of(platform));
        messagingService.setSmartPlatformConfigDao(settings);
        messagingService.setDemographicDao(demographics);
        messagingService.setDemographicMergedDao(mock(DemographicMergedDao.class));
    }

    private static Bundle addMessage(Patient patient) {
        return EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "mh-add",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                buildFakeServiceRequest("fake-sr", "eReferral"), patient, List.of());
    }

    private void submit(Bundle bundle) {
        submit(EReferralMessageBundleBuilder.encode(bundle));
    }

    private void submit(String rawJson) {
        var user = new SmartAuthorizationService.SmartPrincipal(
                "grant", "client", "999998", 1, 1001, null, null,
                "user/ServiceRequest.crus", null, "NATIVE_MFA");
        messagingService.processInboundMessage(rawJson, user, "corr-add");
    }

    private void assertRejected(Bundle bundle, String category) {
        assertRejected(EReferralMessageBundleBuilder.encode(bundle), category);
    }

    private void assertRejected(String rawJson, String category) {
        assertThatThrownBy(() -> submit(rawJson))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, ex -> {
                    assertThat(ex.getHttpStatus()).isEqualTo(422);
                    assertThat(ex.getErrorCategory()).isEqualTo(category);
                });
        assertThat(requestStore).isEmpty();
        assertThat(msgLogStore).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRejectMultiPatientReferral_regardlessOfEntryOrder(boolean reverse) {
        Bundle bundle = addMessage(buildFakePatient("external"));
        Patient other = buildFakePatient("other");
        other.getIdentifierFirstRep().setValue("2223334444");
        String target = "urn:uuid:4638a72b-2562-45be-8edf-640956dad624";
        bundle.addEntry().setFullUrl(target).setResource(other);
        ((ServiceRequest) bundle.getEntry().get(1).getResource()).setSubject(new Reference(target));
        if (reverse) {
            java.util.Collections.swap(bundle.getEntry(), 2, 3);
        }
        assertRejected(bundle, "PATIENT_SUBJECT_MISMATCH");
    }

    @Test
    void shouldRejectConflictingFocus_whenMultipleServiceRequestsAreBundled() {
        Bundle bundle = addMessage(buildFakePatient("1001"));
        ServiceRequest other = buildFakeServiceRequest("other", "eReferral");
        other.setSubject(new Reference("Patient/2002"));
        bundle.addEntry().setResource(other);
        ((MessageHeader) bundle.getEntryFirstRep().getResource())
                .getFocusFirstRep().setReference("ServiceRequest/other");
        assertRejected(bundle, "AMBIGUOUS_SERVICE_REQUEST");
    }

    @Test
    void shouldRejectWrongFocus_whenOnlyOneServiceRequestIsBundled() {
        Bundle bundle = addMessage(buildFakePatient("1001"));
        ((MessageHeader) bundle.getEntryFirstRep().getResource())
                .getFocusFirstRep().setReference("ServiceRequest/other");
        assertRejected(bundle, "SERVICE_REQUEST_FOCUS_MISMATCH");
    }

    @Test
    void shouldRejectConflictingIdentifier_onServiceRequestSubject() {
        Bundle bundle = addMessage(buildFakePatient("1001"));
        ((ServiceRequest) bundle.getEntry().get(1).getResource()).setSubject(new Reference("Patient/1001")
                .setIdentifier(new Identifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue("2223334444")));
        assertRejected(bundle, "PATIENT_SUBJECT_MISMATCH");
    }

    private static List<Reference> unresolvablePatientSubjects() {
        return List.of(
                new Reference().setIdentifier(new Identifier().setSystem("urn:fake:mrn").setValue("FAKE-OTHER")),
                new Reference().setDisplay("FAKE other patient"),
                new Reference("Patient/1001").setType("Group"),
                new Reference().setType("Group").setIdentifier(
                        new Identifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(CANARY_HIN)));
    }

    @ParameterizedTest
    @MethodSource("unresolvablePatientSubjects")
    void shouldRejectUnresolvableServiceRequestSubject_beforeSavingReferral(Reference subject) {
        Bundle bundle = addMessage(buildFakePatient("1001"));
        ((ServiceRequest) bundle.getEntry().get(1).getResource()).setSubject(subject);
        assertRejected(bundle, "PATIENT_SUBJECT_MISMATCH");
    }

    @ParameterizedTest
    @MethodSource("unresolvablePatientSubjects")
    void shouldRejectUnresolvableQuestionnaireSubject_beforeRebinding(Reference subject) {
        Bundle bundle = addMessage(buildFakePatient("1001"));
        bundle.addEntry().setResource(buildFakeQr("other-qr").setSubject(subject));
        assertRejected(bundle, "PATIENT_SUBJECT_MISMATCH");
        assertThat(qrStore).isEmpty();
    }

    private static List<Reference> matchingPatientSubjects() {
        return List.of(
                new Reference().setType("Patient").setIdentifier(
                        new Identifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(CANARY_HIN)),
                new Reference("Patient/1001").setIdentifier(
                        new Identifier().setSystem("urn:fake:mrn").setValue("FAKE-MRN")));
    }

    @ParameterizedTest
    @NullSource
    @MethodSource("matchingPatientSubjects")
    void shouldBindQuestionnaireToChart_whenSubjectsAreAbsentOrResolved(Reference subject) {
        Bundle bundle = addMessage(buildFakePatient("1001"));
        ((ServiceRequest) bundle.getEntry().get(1).getResource()).setSubject(subject);
        bundle.addEntry().setResource(buildFakeQr("fake-qr").setSubject(subject));
        submit(bundle);
        assertThat(requestStore.get("fake-sr").getDemographicNo()).isEqualTo(1001);
        assertThat(qrStore.get("fake-qr").getResponseJson()).contains("Patient/1001", CANARY_QR_ANSWER);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Patient/2002", "Patient/other", "urn:uuid:4638a72b-2562-45be-8edf-640956dad624"})
    void shouldRejectAnotherPatientsQuestionnaire_beforeSavingReferral(String subject) {
        Bundle bundle = addMessage(buildFakePatient("1001"));
        bundle.addEntry().setResource(buildFakeQr("other-qr").setSubject(new Reference(subject)));
        assertRejected(bundle, "PATIENT_SUBJECT_MISMATCH");
        assertThat(qrStore).isEmpty();
    }

    @Test
    void shouldPreserveReferral_whenFocusOnlyRevocationNamesAnotherPatient() {
        addReferralForPatient("1001");
        Bundle revoke = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.REVOKE_SERVICE_REQUEST, "mh-revoke",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                buildFakeServiceRequest("fake-sr", "eReferral"), buildFakePatient("2002"), List.of());
        revoke.getEntry().removeIf(entry -> entry.getResource() instanceof ServiceRequest);
        assertThatThrownBy(() -> messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(revoke), "fake-client", "999998", 1001, "corr-revoke"))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, ex ->
                        assertThat(ex.getErrorCategory()).isEqualTo("PATIENT_SUBJECT_MISMATCH"));
        assertThat(requestStore.get("fake-sr").isRevoked()).isFalse();
        assertThat(msgLogStore).doesNotContainKey("mh-revoke");
    }

    private static Bundle childMessage(String kind, String subject) {
        String source = "https://source.example.test/fhir/r4";
        String target = "https://emr.example.test/carlos/fhir/r4";
        Reference patient = new Reference(subject);
        if ("Task".equals(kind)) {
            Bundle bundle = EReferralMessageBundleBuilder.buildTaskBundle(
                    EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-child", null, source, target,
                    "fake-sr", Task.TaskStatus.ACCEPTED, EReferralRequest.WORKFLOW_EREFERRAL, null, false);
            ((Task) bundle.getEntry().get(1).getResource()).setFor(patient);
            return bundle;
        }
        if ("Appointment".equals(kind)) {
            Appointment appt = new Appointment();
            appt.setStatus(Appointment.AppointmentStatus.BOOKED);
            appt.addParticipant().setActor(patient).setStatus(Appointment.ParticipationStatus.ACCEPTED);
            return EReferralMessageBundleBuilder.buildAppointmentBundle("mh-child", source, target, "fake-sr", appt);
        }
        Communication comm = new Communication();
        comm.setStatus(Communication.CommunicationStatus.COMPLETED);
        comm.addPayload().setContent(new StringType(CANARY_COMM));
        comm.setSubject(patient);
        return EReferralMessageBundleBuilder.buildCommunicationBundle(
                EReferralEventCode.SEND_COMMUNICATION_FROM_REQUESTER, "mh-child", source, target, "fake-sr", comm, null);
    }

    private void assertChildRejected(Bundle bundle, String category) {
        addReferralForPatient("1001");
        assertThatThrownBy(() -> messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(bundle), "fake-client", "999998", 1001, "corr-child"))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, ex -> {
                    assertThat(ex.getHttpStatus()).isEqualTo(422);
                    assertThat(ex.getErrorCategory()).isEqualTo(category);
                });
        verify(requestDao, never()).merge(any());
        assertThat(commStore).isEmpty();
        assertThat(msgLogStore).doesNotContainKey("mh-child");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Task", "Appointment", "Communication"})
    void shouldRefuseFollowUp_forAnotherPatient(String kind) {
        assertChildRejected(childMessage(kind, "Patient/2002"), "PATIENT_SUBJECT_MISMATCH");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Task", "Appointment", "Communication"})
    void shouldAcceptFollowUp_forReferralPatient(String kind) {
        addReferralForPatient("1001");
        messagingService.processInboundMessage(EReferralMessageBundleBuilder.encode(childMessage(kind, "Patient/1001")),
                "fake-client", "999998", 1001, "corr-child");
        assertThat(msgLogStore).containsKey("mh-child");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Task", "Appointment", "Communication"})
    void shouldResolvePatientFromSmartIssuer_whenMessagingHasItsOwnSource(String kind) {
        configDao.findSingleton().orElseThrow().setFhirBaseUrl("https://partner.example.test/messages");
        addReferralForPatient("1001");
        Bundle message = childMessage(kind, "https://emr.example.test/carlos/fhir/r4/Patient/1001");
        var result = messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(message), "fake-client", "999998", 1001, "corr-child");
        assertThat(msgLogStore).containsKey("mh-child");
        assertThat(result.responseJson()).contains("https://partner.example.test/messages");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://EMR.EXAMPLE.TEST/carlos/fhir/r4/Patient/1001",
            "https://emr.example.test:443/carlos/fhir/r4/Patient/1001"
    })
    void shouldRecognizeEquivalentLocalHttpsOrigin_forAbsolutePatient(String reference) {
        addReferralForPatient("1001");
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(childMessage("Task", reference)),
                "fake-client", "999998", 1001, "corr-child");
        assertThat(msgLogStore).containsKey("mh-child");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://emr.example.test/Carlos/fhir/r4/Patient/1001",
            "https://emr.example.test:8443/carlos/fhir/r4/Patient/1001",
            "https://other@emr.example.test/carlos/fhir/r4/Patient/1001",
            "http://emr.example.test/carlos/fhir/r4/Patient/1001"
    })
    void shouldRejectDifferentOriginOrPath_forAbsolutePatient(String reference) {
        assertChildRejected(childMessage("Task", reference), "PATIENT_SUBJECT_MISMATCH");
    }

    @Test
    void shouldRefuseMessagingUrlAsPatientBase_whenItDiffersFromSmartIssuer() {
        configDao.findSingleton().orElseThrow().setFhirBaseUrl("https://partner.example.test/messages");
        assertChildRejected(childMessage("Task", "https://partner.example.test/messages/Patient/1001"),
                "PATIENT_SUBJECT_MISMATCH");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Task", "Appointment", "Communication"})
    void shouldVerifyPartnerChartByCard_whenItsNumberDiffersFromOurs(String kind) {
        addReferralForPatient("1001");
        String remote = "https://source.example.test/fhir/r4/Patient/2002";
        Bundle message = childMessage(kind, remote);
        message.addEntry().setFullUrl(remote).setResource(buildFakePatient("2002"));
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(message), "fake-client", "999998", 1001, "corr-child");
        assertThat(msgLogStore).containsKey("mh-child");
        verify(demographics, never()).getDemographicById(2002);
    }

    private static Bundle orderWithPartnerPatient(String orderBase, String reference) {
        Bundle message = addMessage(buildFakePatient("2002"));
        var order = message.getEntry().get(1);
        if (orderBase != null) {
            order.setFullUrl(orderBase + "/ServiceRequest/fake-sr");
        }
        ((ServiceRequest) order.getResource()).setSubject(new Reference(reference));
        message.getEntry().get(2).setFullUrl("https://source.example.test/fhir/r4/Patient/2002");
        return message;
    }

    @ParameterizedTest
    @CsvSource({
            "https://source.example.test/fhir/r4, Patient/1001",
            "https://other.example.test/fhir/r4, Patient/2002",
            "https://source.example.test:8443/fhir/r4, Patient/2002",
            "https://SOURCE.example.test:443/Fhir/r4, Patient/2002",
            "https://other@source.example.test/fhir/r4, Patient/2002",
            "http://source.example.test/fhir/r4, Patient/2002",
            ", Patient/1001"
    })
    void shouldRejectConflictingRelativePatient_evenWhenCardMatchesLocalChart(String orderBase, String reference) {
        assertRejected(orderWithPartnerPatient(orderBase, reference), "PATIENT_SUBJECT_MISMATCH");
        verify(demographics, never()).findOntarioHealthCardCandidates(anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://SOURCE.example.test/fhir/r4",
            "https://source.example.test:443/fhir/r4",
            "https://SOURCE.example.test:443/fhir/r4"
    })
    void shouldResolveRelativePatient_whenPartnerHttpsOriginsAreEquivalent(String orderBase) {
        when(demographics.findOntarioHealthCardCandidates(CANARY_HIN)).thenReturn(List.of(chart));
        submit(orderWithPartnerPatient(orderBase, "Patient/2002"));
        assertThat(requestStore.get("fake-sr").getDemographicNo()).isEqualTo(1001);
        verify(demographics).findOntarioHealthCardCandidates(CANARY_HIN);
        verify(demographics, never()).getDemographicById(2002);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Patient/2002", "https://emr.example.test/carlos/fhir/r4/Patient/1001"})
    void shouldAllowResolvedPartnerOrExplicitLocalPatient_whenCardMatches(String reference) {
        when(demographics.findOntarioHealthCardCandidates(CANARY_HIN)).thenReturn(List.of(chart));
        submit(orderWithPartnerPatient("https://source.example.test/fhir/r4", reference));
        assertThat(requestStore.get("fake-sr").getDemographicNo()).isEqualTo(1001);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Task", "Appointment", "Communication"})
    void shouldRejectUnresolvedRelativePatient_whenFollowUpHasPartnerBase(String kind) {
        Bundle message = childMessage(kind, "Patient/1001");
        var child = message.getEntry().get(1);
        child.setFullUrl("https://source.example.test/fhir/r4/" + kind + "/"
                + child.getResource().getIdElement().getIdPart());
        assertChildRejected(message, "PATIENT_SUBJECT_MISMATCH");
    }

    @Test
    void shouldRejectPartnerChart_whenItsNumberMatchesButCardDoesNot() {
        String remote = "https://source.example.test/fhir/r4/Patient/1001";
        Bundle message = childMessage("Task", remote);
        Patient patient = buildFakePatient("1001");
        patient.getIdentifierFirstRep().setValue("2223334444");
        message.addEntry().setFullUrl(remote).setResource(patient);
        assertChildRejected(message, "PATIENT_HCN_MISMATCH");
    }

    @Test
    void shouldRequireCard_whenPartnerNumberCoincidesWithLocalChart() {
        String remote = "https://source.example.test/fhir/r4/Patient/1001";
        Bundle message = childMessage("Task", remote);
        Patient patient = buildFakePatient("1001");
        patient.getIdentifier().clear();
        message.addEntry().setFullUrl(remote).setResource(patient);
        assertChildRejected(message, "MISSING_ONTARIO_HCN");
    }

    private EReferralRequest addEconsult() {
        Bundle add = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "mh-add",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                buildFakeServiceRequest("fake-sr", "eConsult"), buildFakePatient("1001"), List.of());
        submit(add);
        return requestStore.get("fake-sr");
    }

    private void completeEconsult(boolean needToBeSeen) {
        Bundle task = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-completed", null,
                "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                "fake-sr", Task.TaskStatus.COMPLETED, EReferralRequest.WORKFLOW_ECONSULT, null, needToBeSeen);
        messagingService.processInboundMessage(EReferralMessageBundleBuilder.encode(task),
                "fake-client", "999998", 1001, "corr-completed");
    }

    @Test
    void shouldAllowAppointment_whenCompletedEconsultRequiresInPersonReferral() {
        EReferralRequest request = addEconsult();
        completeEconsult(true);
        assertThat(request.getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_EREFERRAL);
        assertThat(request.getStatus()).isEqualTo("active");
        assertThat(request.getTaskStatus()).isEqualTo("completed");

        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(childMessage("Appointment", "Patient/1001")),
                "fake-client", "999998", 1001, "corr-child");
        assertThat(msgLogStore).containsKey("mh-child");
        assertThat(request.getStatus()).isEqualTo("active");
        assertThat(request.getTaskStatus()).isEqualTo("completed");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepInPersonReferralOpen_whenConvertedTaskCompletesLater(boolean omitCode) {
        EReferralRequest request = addEconsult();
        Bundle message = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-accepted", null,
                "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                "fake-sr", Task.TaskStatus.ACCEPTED, EReferralRequest.WORKFLOW_ECONSULT, null, true);
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(message), "fake-client", "999998", 1001, "corr-task");
        assertThat(request.getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_EREFERRAL);

        message.getEntryFirstRep().getResource().setId("mh-completed");
        Task task = (Task) message.getEntry().get(1).getResource();
        task.setStatus(Task.TaskStatus.COMPLETED);
        if (omitCode) {
            task.setCode(null);
        } else {
            task.getCode().getCodingFirstRep().setCode("eReferral");
        }
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(message), "fake-client", "999998", 1001, "corr-task");
        assertThat(request.getTaskStatus()).isEqualTo("completed");
        assertThat(request.getStatus()).isEqualTo("active");
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(childMessage("Appointment", "Patient/1001")),
                "fake-client", "999998", 1001, "corr-appointment");
        assertThat(msgLogStore).containsKey("mh-child");
    }

    private EReferralRequest acceptEconsultWithVisit() {
        EReferralRequest request = addEconsult();
        Bundle accepted = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-accepted", null,
                "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                "fake-sr", Task.TaskStatus.ACCEPTED, EReferralRequest.WORKFLOW_ECONSULT, null, true);
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(accepted), "fake-client", "999998", 1001, "corr-accepted");
        assertThat(request.isInPersonVisitRequired()).isTrue();
        assertThat(request.getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_EREFERRAL);
        return request;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreservePartnerHold_whenCompletedEconsultStillNeedsVisit(boolean underReview) {
        EReferralRequest request = acceptEconsultWithVisit();
        if (underReview) {
            submit(correction(new Reference("Patient/1001"), null));
        }
        updateServiceRequest(ServiceRequest.ServiceRequestStatus.ONHOLD);
        assertThat(request.workflowStatus()).isEqualTo("on-hold");

        completeEconsult(false); // the builder omits the optional extension
        assertThat(request.getTaskStatus()).isEqualTo("completed");
        assertThat(request.isInPersonVisitRequired()).isTrue();
        assertThat(request.getStatus()).isEqualTo(underReview ? "data-correction-pending" : "on-hold");
        assertThat(request.workflowStatus()).isEqualTo("on-hold");

        updateServiceRequest(ServiceRequest.ServiceRequestStatus.ACTIVE);
        assertThat(request.workflowStatus()).isEqualTo("active");
        assertThat(request.awaitsCorrection()).isEqualTo(underReview);
    }

    @ParameterizedTest
    @CsvSource({"false, COMPLETED", "true, COMPLETED", "true, INPROGRESS"})
    void shouldRetainVisitRequestUntilExplicitlyCleared_whenTaskChanges(boolean clear, Task.TaskStatus status) {
        EReferralRequest request = acceptEconsultWithVisit();
        Bundle completion = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-completion", null,
                "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                "fake-sr", status, EReferralRequest.WORKFLOW_ECONSULT, null, false);
        Task task = (Task) completion.getEntry().get(1).getResource();
        if (clear) {
            task.addExtension(EReferralEventCode.NEED_TO_BE_SEEN_EXTENSION_URL, new BooleanType(false));
        }
        var result = messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(completion), "fake-client", "999998", 1001, "corr-completion");
        assertThat(request.getTaskStatus()).isEqualTo(status.toCode());
        boolean closed = clear && status == Task.TaskStatus.COMPLETED;
        assertThat(request.getStatus()).isEqualTo(closed ? "completed" : "active");
        assertThat(request.getWorkflowKind()).isEqualTo(clear
                ? EReferralRequest.WORKFLOW_ECONSULT : EReferralRequest.WORKFLOW_EREFERRAL);
        Task projected = FhirR4RestResourceMapper.toFhirTask(request);
        Task acknowledged = (Task) EReferralMessageBundleBuilder.parseBundle(result.responseJson())
                .getEntry().get(1).getResource();
        for (Task response : List.of(projected, acknowledged)) {
            assertThat(response.getCode().getCodingFirstRep().getCode()).isEqualTo(clear ? "eConsult" : "eReferral");
            assertThat(response.hasExtension(EReferralEventCode.NEED_TO_BE_SEEN_EXTENSION_URL)).isEqualTo(!clear);
        }
        if (!clear) {
            assertThat(result.responseJson()).contains(EReferralEventCode.NEED_TO_BE_SEEN_EXTENSION_URL);
            messagingService.processInboundMessage(
                    EReferralMessageBundleBuilder.encode(childMessage("Appointment", "Patient/1001")),
                    "fake-client", "999998", 1001, "corr-appointment");
            assertThat(msgLogStore).containsKey("mh-child");
        }
    }

    @Test
    void shouldAcknowledgeStoredTaskAndVisit_withoutReapplyingRetriedCompletion() {
        EReferralRequest request = acceptEconsultWithVisit();
        String completion = EReferralMessageBundleBuilder.encode(EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-done", null,
                "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                "fake-sr", Task.TaskStatus.COMPLETED, EReferralRequest.WORKFLOW_ECONSULT, null, false));
        var clinician = new SmartAuthorizationService.SmartPrincipal(
                "grant", "client", "999998", 1, 1001, null, null, "user/Task.u", null, "NATIVE_MFA");
        var initial = messagingService.processInboundMessage(completion, clinician, "corr-initial");
        assertThat(initial.idempotentReplay()).isFalse();
        org.mockito.Mockito.clearInvocations(requestDao, messageLogDao);
        var retry = messagingService.processInboundMessage(completion, clinician, "corr-retry");
        assertThat(retry.idempotentReplay()).isTrue();
        for (var result : List.of(initial, retry)) {
            Bundle response = EReferralMessageBundleBuilder.parseBundle(result.responseJson());
            MessageHeader header = (MessageHeader) response.getEntryFirstRep().getResource();
            assertThat(header.getEventCoding().getCode()).isEqualTo("notify-update-process-request");
            assertThat(header.getResponse().getIdentifier()).isEqualTo("mh-done");
            Task task = (Task) response.getEntry().get(1).getResource();
            assertThat(task.getStatus()).isEqualTo(Task.TaskStatus.COMPLETED);
            assertThat(task.getCode().getCodingFirstRep().getCode()).isEqualTo("eReferral");
            assertThat(task.hasExtension(EReferralEventCode.NEED_TO_BE_SEEN_EXTENSION_URL)).isTrue();
        }
        assertThat(request.getStatus()).isEqualTo("active");
        verify(requestDao, never()).merge(any());
        verify(messageLogDao, never()).persist(any());
    }

    private static Bundle correction(Reference subject, Patient patient) {
        return EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.NOTIFY_DATA_CORRECTION, "mh-correction",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                buildFakeServiceRequest("fake-sr", "eReferral").setSubject(subject), patient, List.of());
    }

    private Reference reconciliationSubject(String payload) {
        EReferralRequest request = new EReferralRequest();
        request.setFhirServiceRequestId("fake-sr");
        request.setDemographicNo(1001);
        request.setStatus("active");
        request.setPayloadJson(payload);
        EReferralMessageLog notification = stageReconciliation(request);
        return messagingService.verifiedReconciliationSubject(request, configDao.findSingleton().orElseThrow(),
                notification.getMessageHeaderId());
    }

    private EReferralMessageLog stageReconciliation(EReferralRequest request) {
        request.setStatus(request.workflowStatus());
        EReferralMessageLog notification = new EReferralMessageLog();
        notification.setMessageHeaderId(EReferralMessageLog.RECONCILIATION_HEADER_PREFIX + "first");
        notification.setEventCode(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST.getCode());
        notification.setServiceRequestRef(request.getFhirServiceRequestId());
        notification.setOutcome(EReferralMessageLog.OUTCOME_IN_FLIGHT);
        msgLogStore.put(notification.getMessageHeaderId(), notification);
        return notification;
    }

    private EReferralRequest acceptCorrectionWithCard() {
        addReferralForPatient("1001");
        Patient patient = buildFakePatient("external");
        patient.getIdentifierFirstRep().setValue("9991-112-222 AB");
        Bundle message = correction(new Reference("Patient/external"), patient);
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(message), "fake-client", "999998", 1001, "corr-review");
        EReferralRequest request = requestStore.get("fake-sr");
        assertThat(request.getReconciliationHcn()).isEqualTo(CANARY_HIN);
        assertThat(request.toString()).doesNotContain(CANARY_HIN);
        return request;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSendReviewedCardAndLatestStatus_whenHoldWithoutCardArrivesBeforeDelivery(boolean legacy) {
        EReferralRequest request = acceptCorrectionWithCard();
        if (legacy) {
            request.setReconciliationHcn(null);
        }
        EReferralMessageLog notification = stageReconciliation(request);
        String hold = updateServiceRequest(ServiceRequest.ServiceRequestStatus.ONHOLD);
        assertThat(request.getReconciliationHcn()).isEqualTo(CANARY_HIN);
        assertThat(request.getPayloadJson()).isEqualTo(hold).doesNotContain(CANARY_HIN);
        configDao.findSingleton().orElseThrow().setPccgEndpointUrl("https://partner.example.test/fhir");
        var transport = mock(EReferralOutboundTransport.class);
        var handler = new EReferralOutboundRetryDeliveryHandler(
                transport, configDao, requestDao, communicationDao, messagingService);
        when(transport.redeliverViaDirectPartnerWithoutLogging(any(), any(), any(), any())).thenReturn(
                new EReferralOutboundTransport.DeliveryResult(
                        true, 200, notification.getMessageHeaderId(), null, null, null, false));

        assertThat(handler.attemptRedelivery(notification).delivered()).isTrue();
        var sent = ArgumentCaptor.forClass(Bundle.class);
        verify(transport).redeliverViaDirectPartnerWithoutLogging(any(), any(), sent.capture(), any());
        ServiceRequest order = (ServiceRequest) sent.getValue().getEntry().get(1).getResource();
        assertThat(order.getStatus()).isEqualTo(ServiceRequest.ServiceRequestStatus.ONHOLD);
        assertThat(order.getSubject().getIdentifier().getValue()).isEqualTo(CANARY_HIN);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepVerifiedCard_whenOnlyCorrectionQuestionnaireIdentifiesPatient(boolean legacy) {
        addReferralForPatient("1001");
        Bundle message = correction(new Reference("Patient/1001"), null);
        QuestionnaireResponse qr = buildFakeQr("related");
        qr.setSubject(new Reference().setIdentifier(new Identifier()
                .setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue("9991-112-222 AB")));
        message.addEntry().setResource(qr);
        String payload = EReferralMessageBundleBuilder.encode(message);
        if (legacy) {
            assertThat(reconciliationSubject(payload).getIdentifier().getValue()).isEqualTo(CANARY_HIN);
            return;
        }
        submit(payload);
        EReferralRequest request = requestStore.get("fake-sr");
        assertThat(request.getReconciliationHcn()).isEqualTo(CANARY_HIN);
        EReferralMessageLog notification = stageReconciliation(request);
        updateServiceRequest(ServiceRequest.ServiceRequestStatus.ONHOLD);
        Reference subject = messagingService.verifiedReconciliationSubject(request,
                configDao.findSingleton().orElseThrow(), notification.getMessageHeaderId());
        assertThat(subject.getIdentifier().getValue()).isEqualTo(CANARY_HIN);
    }

    @Test
    void shouldRejectCorrection_whenRelatedSubjectsDisagreeOnCard() {
        addReferralForPatient("1001");
        Bundle message = correction(new Reference("Patient/1001"), null);
        for (String number : List.of(CANARY_HIN, "2223334444")) {
            QuestionnaireResponse qr = buildFakeQr("related-" + message.getEntry().size());
            qr.setSubject(new Reference().setIdentifier(new Identifier()
                    .setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(number)));
            message.addEntry().setResource(qr);
        }
        assertThatThrownBy(() -> submit(message)).isInstanceOfSatisfying(
                EReferralMessageValidationException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(422));
        EReferralRequest request = requestStore.get("fake-sr");
        assertThat(request.awaitsCorrection()).isFalse();
        assertThat(request.getReconciliationHcn()).isNull();
    }

    @Test
    void shouldRejectBoundCard_whenChartChangesAfterReview() {
        EReferralRequest request = acceptCorrectionWithCard();
        EReferralMessageLog notification = stageReconciliation(request);
        chart.setHin("2223334444");
        assertThatThrownBy(() -> messagingService.verifiedReconciliationSubject(
                request, configDao.findSingleton().orElseThrow(), notification.getMessageHeaderId()))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class,
                        ex -> assertThat(ex.getErrorCategory()).isEqualTo("PATIENT_HCN_MISMATCH"));
    }

    @Test
    void shouldClearEarlierBinding_whenReplacementCorrectionOmitsCard() {
        EReferralRequest request = acceptCorrectionWithCard();
        Bundle replacement = correction(new Reference("Patient/1001"), null);
        replacement.getEntryFirstRep().getResource().setId("mh-replacement");
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(replacement), "fake-client", "999998", 1001, "corr-replace");
        assertThat(request.getReconciliationHcn()).isNull();
        EReferralMessageLog notification = stageReconciliation(request);
        assertThatThrownBy(() -> messagingService.verifiedReconciliationSubject(
                request, configDao.findSingleton().orElseThrow(), notification.getMessageHeaderId()))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class,
                        ex -> assertThat(ex.getErrorCategory()).isEqualTo("MISSING_ONTARIO_HCN"));
    }

    @Test
    void shouldCancelOlderNotificationsOnlyOnce_whenNewCorrectionIsReplayed() {
        addReferralForPatient("1001");
        String payload = EReferralMessageBundleBuilder.encode(correction(new Reference("Patient/1001"), null));
        messagingService.processInboundMessage(payload, "fake-client", "999998", 1001, "corr-new");
        var replay = messagingService.processInboundMessage(payload, "fake-client", "999998", 1001, "corr-replay");
        assertThat(replay.idempotentReplay()).isTrue();
        verify(messageLogDao).cancelSupersededReconciliations("fake-sr", "999998", LocalDateTime.now(fixedClock));
    }

    @Test
    void shouldRejectClaimedNotification_whenNewerCorrectionHasAlreadyBeenReconciled() {
        EReferralRequest request = acceptCorrectionWithCard();
        stageReconciliation(request);
        EReferralMessageLog older = new EReferralMessageLog();
        older.setOutcome(EReferralMessageLog.OUTCOME_CANCELLED);
        msgLogStore.put("mh-rec-older", older);
        assertThatThrownBy(() -> messagingService.verifiedReconciliationSubject(
                request, configDao.findSingleton().orElseThrow(), "mh-rec-older"))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class,
                        ex -> assertThat(ex.getErrorCategory()).isEqualTo("RECONCILIATION_SUPERSEDED"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldVerifyLegacyCorrection_whenCardSuppliedOnSubjectOrPatient(boolean bundled) {
        Patient patient = bundled ? buildFakePatient("external") : null;
        Reference subject = bundled ? new Reference("Patient/external") : new Reference();
        subject.setDisplay(CANARY_NAME);
        Identifier card = bundled ? patient.getIdentifierFirstRep() : subject.getIdentifier();
        card.setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue("9991-112-222 AB")
                .setUse(Identifier.IdentifierUse.OFFICIAL);
        Bundle message = correction(subject, patient);
        chart.setHcType("CA-ON");
        Reference result = reconciliationSubject(EReferralMessageBundleBuilder.encode(message));

        assertThat(result.getType()).isEqualTo("Patient");
        assertThat(result.hasReference()).isFalse();
        assertThat(result.hasDisplay()).isFalse();
        assertThat(result.getIdentifier().getSystem()).isEqualTo(EReferralEventCode.ONTARIO_HCN_SYSTEM);
        assertThat(result.getIdentifier().getValue()).isEqualTo(CANARY_HIN);
        assertThat(result.getIdentifier().hasUse()).isFalse();
    }

    @Test
    void shouldRejectUnboundReconciliation_whenOnlyLaterUpdateSuppliesCard() {
        Bundle update = correction(new Reference("Patient/external"), buildFakePatient("external"));
        ((MessageHeader) update.getEntryFirstRep().getResource()).getEventCoding()
                .setCode(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST.getCode());
        assertReconciliationRejected(EReferralMessageBundleBuilder.encode(update));
    }

    private static List<Bundle> unverifiableCorrections() {
        Bundle otherOrder = correction(new Reference("Patient/external"), buildFakePatient("external"));
        Bundle multiplePatients = otherOrder.copy();
        multiplePatients.addEntry().setResource(buildFakePatient("other"));
        Bundle multipleOrders = otherOrder.copy();
        multipleOrders.addEntry().setResource(buildFakeServiceRequest("other", "eReferral"));
        ((ServiceRequest) otherOrder.getEntry().get(1).getResource()).setId("other");
        ((MessageHeader) otherOrder.getEntryFirstRep().getResource())
                .getFocusFirstRep().setReference("ServiceRequest/other");
        Reference conflictingCard = new Reference("Patient/external").setIdentifier(
                new Identifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue("2223334444"));
        return List.of(
                correction(null, null),
                correction(new Reference("Patient/1001"), null),
                correction(new Reference("Patient/2002"), buildFakePatient("1001")),
                correction(conflictingCard, buildFakePatient("external")),
                multiplePatients, multipleOrders, otherOrder);
    }

    @ParameterizedTest
    @MethodSource("unverifiableCorrections")
    void shouldRejectReconciliation_whenCorrectionCannotBindOneOrderAndCard(Bundle correction) {
        assertReconciliationRejected(EReferralMessageBundleBuilder.encode(correction));
    }

    @Test
    void shouldRejectReconciliation_whenOnlyTheOriginalReferralWasStored() {
        Bundle original = orderWithPartnerPatient("https://source.example.test/fhir/r4", "Patient/2002");
        assertReconciliationRejected(EReferralMessageBundleBuilder.encode(original));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "{invalid", "{\"resourceType\":\"Bundle\"}"})
    void shouldRejectReconciliation_whenStoredPayloadIsMissingOrMalformed(String payload) {
        assertReconciliationRejected(payload);
    }

    @ParameterizedTest
    @CsvSource({"ON, 2223334444, AC", "BC, 9991112222, AC", "ON, 9991112222, MERGED"})
    void shouldRejectReconciliation_whenChartNoLongerMatches(String issuer, String hin, String status) {
        chart.setHcType(issuer);
        chart.setHin(hin);
        chart.setPatientStatus(status);
        assertReconciliationRejected(EReferralMessageBundleBuilder.encode(
                correction(new Reference("Patient/external"), buildFakePatient("external"))));
    }

    private void assertReconciliationRejected(String payload) {
        assertThatThrownBy(() -> reconciliationSubject(payload))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class,
                        ex -> assertThat(ex.getHttpStatus()).isEqualTo(422));
    }

    @ParameterizedTest
    @CsvSource({"Task, active", "Routing, active", "Task, on-hold", "Routing, on-hold"})
    void shouldPreservePendingCorrection_whenRelatedStatusChanges(String kind, String status) {
        addReferralForPatient("1001");
        ServiceRequest sr = buildFakeServiceRequest("fake-sr", "eReferral");
        Bundle correction = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.NOTIFY_DATA_CORRECTION, "mh-review",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                sr, null, List.of());
        String payload = EReferralMessageBundleBuilder.encode(correction);
        messagingService.processInboundMessage(payload, "fake-client", "999998", 1001, "corr-review");
        boolean onHold = "on-hold".equals(status);
        if (onHold) {
            sr.setStatus(ServiceRequest.ServiceRequestStatus.ONHOLD);
        }
        Bundle related = "Task".equals(kind) ? childMessage(kind, "Patient/1001")
                : EReferralMessageBundleBuilder.buildServiceRequestBundle(
                        EReferralEventCode.NOTIFY_UPDATE_SERVICE_RECORD, "mh-route",
                        "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                        sr, null, List.of());
        if (onHold && "Task".equals(kind)) {
            ((Task) related.getEntry().get(1).getResource()).setStatus(Task.TaskStatus.ONHOLD);
        }
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(related), "fake-client", "999998", 1001, "corr-related");
        EReferralRequest request = requestStore.get("fake-sr");
        assertThat(request.getStatus()).isEqualTo("data-correction-pending");
        assertThat(request.getPayloadJson()).isEqualTo(payload);
        assertThat(request.workflowStatus()).isEqualTo(status);
        if ("Task".equals(kind)) {
            assertThat(request.getTaskStatus()).isEqualTo(onHold ? "on-hold" : "accepted");
        } else {
            assertThat(request.getCentralIntakeRoutingId()).isEqualTo("fake-sr");
        }
    }

    @Test
    void shouldKeepCorrectionUnderReview_whenSourceHoldsAndResumesServiceRequest() {
        addReferralForPatient("1001");
        String payload = EReferralMessageBundleBuilder.encode(correction(new Reference("Patient/1001"), null));
        messagingService.processInboundMessage(payload, "fake-client", "999998", 1001, "corr-review");
        EReferralRequest request = requestStore.get("fake-sr");

        updateServiceRequest(ServiceRequest.ServiceRequestStatus.ONHOLD);
        assertThat(request.awaitsCorrection()).isTrue();
        assertThat(request.workflowStatus()).isEqualTo("on-hold");
        assertThat(request.getPayloadJson()).isEqualTo(payload);

        updateServiceRequest(ServiceRequest.ServiceRequestStatus.ACTIVE);
        assertThat(request.awaitsCorrection()).isTrue();
        assertThat(request.workflowStatus()).isEqualTo("active");
        assertThat(request.getPayloadJson()).isEqualTo(payload);
    }

    @ParameterizedTest
    @ValueSource(strings = {"QuestionnaireResponse.answer", "ServiceRequest.reasonCode"})
    void shouldRejectClinicalUpdate_whenCorrectionIsUnderReview(String changedField) {
        addReferralForPatient("1001");
        String source = "https://source.example.test/fhir/r4";
        String target = "https://emr.example.test/carlos/fhir/r4";
        ServiceRequest order = buildFakeServiceRequest("fake-sr", "eReferral")
                .setSubject(new Reference("Patient/1001"));
        QuestionnaireResponse answers = buildFakeQr("fake-qr");
        String correction = EReferralMessageBundleBuilder.encode(EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.NOTIFY_DATA_CORRECTION, "mh-correction", source, target,
                order, null, List.of(answers)));
        messagingService.processInboundMessage(correction, "fake-client", "999998", 1001, "corr-review");
        String originalAnswers = qrStore.get("fake-qr").getResponseJson();
        assertThat(originalAnswers).contains(CANARY_QR_ANSWER);

        order.setStatus(ServiceRequest.ServiceRequestStatus.ONHOLD);
        boolean changeAnswer = "QuestionnaireResponse.answer".equals(changedField);
        if (changeAnswer) {
            answers.getItemFirstRep().getAnswerFirstRep().setValue(new StringType("FAKE-CHANGED-ANSWER"));
        } else {
            order.getReasonCodeFirstRep().setText("FAKE-CHANGED-REASON");
        }
        String update = EReferralMessageBundleBuilder.encode(EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-update", source, target,
                order, null, changeAnswer ? List.of(answers) : List.of()));

        assertThatThrownBy(() -> messagingService.processInboundMessage(
                update, "fake-client", "999998", 1001, "corr-update"))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class,
                        error -> assertThat(error.getHttpStatus()).isEqualTo(409));
        EReferralRequest request = requestStore.get("fake-sr");
        assertThat(request.awaitsCorrection()).isTrue();
        assertThat(request.workflowStatus()).isEqualTo("active");
        assertThat(request.getPayloadJson()).isEqualTo(correction);
        assertThat(qrStore.get("fake-qr").getResponseJson()).isEqualTo(originalAnswers);
        assertThat(msgLogStore).doesNotContainKey("mh-update");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Order", "Task", "Routing"})
    void shouldRetireQueuedReconciliation_whenReferralCloses(String event) {
        EReferralRequest request = acceptCorrectionWithCard();
        stageReconciliation(request);
        org.mockito.Mockito.clearInvocations(messageLogDao);
        if ("Order".equals(event)) {
            updateServiceRequest(ServiceRequest.ServiceRequestStatus.COMPLETED);
        } else {
            Bundle message;
            if ("Task".equals(event)) {
                message = childMessage("Task", "Patient/1001");
                ((Task) message.getEntry().get(1).getResource()).setStatus(Task.TaskStatus.REJECTED);
            } else {
                var order = buildFakeServiceRequest("fake-sr", "eReferral")
                        .setStatus(ServiceRequest.ServiceRequestStatus.COMPLETED);
                message = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                        EReferralEventCode.NOTIFY_UPDATE_SERVICE_RECORD, "mh-close-route",
                        "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                        order, null, List.of());
            }
            messagingService.processInboundMessage(
                    EReferralMessageBundleBuilder.encode(message), "fake-client", "999998", 1001, "corr-close");
        }
        assertThat(EReferralRequest.isTerminalStatus(request.getStatus())).isTrue();
        assertThat(request.getReconciliationHcn()).isNull();
        verify(messageLogDao).cancelSupersededReconciliations("fake-sr", "999998", LocalDateTime.now(fixedClock));
    }

    @Test
    void shouldClosePendingCorrection_whenSourceCompletesServiceRequest() {
        addReferralForPatient("1001");
        EReferralRequest request = requestStore.get("fake-sr");
        request.setInPersonVisitRequired(true);
        request.setTaskStatus("accepted");
        String payload = EReferralMessageBundleBuilder.encode(correction(new Reference("Patient/1001"), null));
        messagingService.processInboundMessage(payload, "fake-client", "999998", 1001, "corr-review");

        String completion = updateServiceRequest(ServiceRequest.ServiceRequestStatus.COMPLETED);
        assertThat(request.awaitsCorrection()).isFalse();
        assertThat(request.getStatus()).isEqualTo("completed");
        assertThat(request.getPayloadJson()).isEqualTo(completion);
        assertThat(request.isInPersonVisitRequired()).isFalse();
        assertThat(request.getTaskStatus()).isEqualTo("accepted");
    }

    private String updateServiceRequest(ServiceRequest.ServiceRequestStatus status) {
        ServiceRequest sr = buildFakeServiceRequest("fake-sr", "eReferral").setStatus(status);
        String payload = EReferralMessageBundleBuilder.encode(EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-" + status.toCode(),
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                sr, null, List.of()));
        messagingService.processInboundMessage(payload, "fake-client", "999998", 1001, "corr-update");
        return payload;
    }

    @Test
    void shouldAcceptReplacementTaskOnlyAfterReview_whenLegacyTaskCancellationMarkedReferralRevoked() {
        addReferralForPatient("1001");
        EReferralRequest request = requestStore.get("fake-sr");
        request.setStatus("revoked");
        request.setTaskStatus("cancelled");
        assertThat(request.isRevoked()).isFalse();
        assertThat(request.getRevokedAt()).isNull();
        String replacement = EReferralMessageBundleBuilder.encode(childMessage("Task", "Patient/1001"));

        assertThatThrownBy(() -> messagingService.processInboundMessage(
                replacement, "fake-client", "999998", 1001, "corr-replacement"))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, error -> {
                    assertThat(error.getHttpStatus()).isEqualTo(409);
                    assertThat(error.getErrorCategory()).isEqualTo("SERVICE_REQUEST_TERMINAL");
                });
        assertThat(request.getStatus()).isEqualTo("revoked");
        assertThat(request.getTaskStatus()).isEqualTo("cancelled");
        assertThat(msgLogStore).doesNotContainKey("mh-child");

        // The operator restores only the clinic-confirmed ServiceRequest status during cutover.
        request.setStatus("active");
        messagingService.processInboundMessage(replacement, "fake-client", "999998", 1001, "corr-replacement");
        assertThat(msgLogStore).containsKey("mh-child");
        assertThat(request.getStatus()).isEqualTo("active");
        assertThat(request.getTaskStatus()).isEqualTo("accepted");
    }

    @ParameterizedTest
    @CsvSource({"EREFERRAL, active", "ECONSULT, active", "ECONSULT, on-hold"})
    void shouldAcceptAppointmentOnlyAfterReconciliation_whenLegacyConversionLooksCompleted(
            String storedKind, String confirmedStatus) {
        EReferralRequest request = addEconsult();
        request.setWorkflowKind(storedKind);
        request.setStatus("completed");
        request.setTaskStatus("completed");
        String appointment = EReferralMessageBundleBuilder.encode(childMessage("Appointment", "Patient/1001"));
        assertThatThrownBy(() -> messagingService.processInboundMessage(
                appointment, "fake-client", "999998", 1001, "corr-child"))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class,
                        error -> assertThat(error.getErrorCategory()).isEqualTo("SERVICE_REQUEST_TERMINAL"));
        assertThat(msgLogStore).doesNotContainKey("mh-child");

        // Only a confirmed pending conversion is reopened by the Ontario upgrade procedure.
        request.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        request.setInPersonVisitRequired(true);
        request.setStatus(confirmedStatus);
        messagingService.processInboundMessage(appointment, "fake-client", "999998", 1001, "corr-child");
        assertThat(msgLogStore).containsKey("mh-child");
        assertThat(request.getTaskStatus()).isEqualTo("completed");
    }

    @Test
    void shouldCloseEconsult_whenCompletedWithoutConversion() {
        EReferralRequest request = addEconsult();
        completeEconsult(false);
        assertThat(request.getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_ECONSULT);
        assertThat(request.getStatus()).isEqualTo("completed");
    }

    @ParameterizedTest
    @ValueSource(strings = {"completed", "rejected", "revoked", "entered-in-error"})
    void shouldRejectConversion_whenEconsultAlreadyTerminal(String status) {
        EReferralRequest request = addEconsult();
        request.setStatus(status);
        assertThatThrownBy(() -> completeEconsult(true))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, ex -> {
                    assertThat(ex.getHttpStatus()).isEqualTo(409);
                    assertThat(ex.getErrorCategory()).isEqualTo("SERVICE_REQUEST_TERMINAL");
                });
        assertThat(request.getStatus()).isEqualTo(status);
        assertThat(request.getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_ECONSULT);
        assertThat(msgLogStore).doesNotContainKey("mh-completed");
    }

    @Test
    void shouldRefuseCommunicationWithTwoDifferentParentRequests() {
        Bundle bundle = childMessage("Communication", "Patient/1001");
        ((Communication) bundle.getEntry().get(1).getResource()).addBasedOn(new Reference("ServiceRequest/other"));
        assertChildRejected(bundle, "AMBIGUOUS_SERVICE_REQUEST");
    }

    @Test
    void shouldRefuseTaskWhenHeaderFocusesOnAnotherTask() {
        Bundle bundle = childMessage("Task", "Patient/1001");
        ((MessageHeader) bundle.getEntryFirstRep().getResource()).getFocusFirstRep().setReference("Task/another");
        assertChildRejected(bundle, "MESSAGE_FOCUS_MISMATCH");
    }

    @Test
    void shouldRejectDuplicatePrimaryTask_evenWhenFocusSelectsOne() {
        Bundle bundle = childMessage("Task", "Patient/1001");
        bundle.addEntry().setResource(childMessage("Task", "Patient/2002").getEntry().get(1).getResource());
        assertChildRejected(bundle, "AMBIGUOUS_MESSAGE_FOCUS");
    }

    @Test
    void shouldRejectConflictingParent_inAdditionalServiceRequest() {
        Bundle bundle = childMessage("Task", "Patient/1001");
        bundle.addEntry().setResource(buildFakeServiceRequest("other", "eReferral"));
        assertChildRejected(bundle, "AMBIGUOUS_SERVICE_REQUEST");
    }

    private static Bundle messageFocusingParentEntry(String kind, String parentId) {
        Bundle bundle = childMessage(kind, "Patient/1001");
        String fullUrl = "urn:uuid:8c633cc9-1f66-4258-a820-f17c2416c11a";
        bundle.addEntry().setFullUrl(fullUrl).setResource(buildFakeServiceRequest(parentId, "eReferral"));
        ((MessageHeader) bundle.getEntryFirstRep().getResource()).getFocusFirstRep().setReference(fullUrl);
        return bundle;
    }

    @ParameterizedTest
    @ValueSource(strings = {"Task", "Appointment", "Communication"})
    void shouldResolveLegacyParentFocus_whenHeaderUsesTheEntryFullUrl(String kind) {
        addReferralForPatient("1001");
        var result = messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(messageFocusingParentEntry(kind, "fake-sr")),
                "fake-client", "999998", 1001, "corr-child");
        assertThat(result.serviceRequestId()).isEqualTo("fake-sr");
        assertThat(msgLogStore).containsKey("mh-child");
    }

    @Test
    void shouldRejectConflictingParent_evenWhenHeaderUsesTheEntryFullUrl() {
        assertChildRejected(messageFocusingParentEntry("Task", "other"), "AMBIGUOUS_SERVICE_REQUEST");
    }

    @Test
    void shouldAcceptParentFocusAndVersions_whenReferencesAgree() {
        addReferralForPatient("1001");
        Bundle bundle = childMessage("Task", "Patient/1001");
        ((MessageHeader) bundle.getEntryFirstRep().getResource()).getFocusFirstRep()
                .setReference("https://source.example.test/fhir/r4/ServiceRequest/fake-sr/_history/2");
        messagingService.processInboundMessage(EReferralMessageBundleBuilder.encode(bundle),
                "fake-client", "999998", 1001, "corr-child");
        assertThat(requestStore.get("fake-sr").getTaskStatus()).isEqualTo("accepted");
    }

    @Test
    void shouldRejectConflictingPatientIdentifier_inAppointmentWithoutLiteralReference() {
        Bundle bundle = childMessage("Appointment", "Patient/1001");
        Appointment appt = (Appointment) bundle.getEntry().get(1).getResource();
        appt.getParticipantFirstRep().setActor(new Reference().setIdentifier(
                new Identifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue("2223334444")));
        assertChildRejected(bundle, "PATIENT_HCN_MISMATCH");
    }

    @Test
    void shouldAcceptAppointmentWithPractitionerAndContainedPatient() {
        addReferralForPatient("1001");
        Bundle bundle = childMessage("Appointment", "#1");
        Appointment appt = (Appointment) bundle.getEntry().get(1).getResource();
        appt.addContained(buildFakePatient("1"));
        appt.addParticipant().setActor(new Reference("Practitioner/2002"))
                .setStatus(Appointment.ParticipationStatus.ACCEPTED);
        appt.addParticipant().setActor(new Reference().setType("Practitioner").setIdentifier(
                new Identifier().setSystem("urn:fake:provider").setValue("FAKE-PROVIDER")))
                .setStatus(Appointment.ParticipationStatus.ACCEPTED);
        appt.addParticipant().setActor(new Reference().setDisplay("FAKE scheduler"))
                .setStatus(Appointment.ParticipationStatus.TENTATIVE);
        messagingService.processInboundMessage(EReferralMessageBundleBuilder.encode(bundle),
                "fake-client", "999998", 1001, "corr-child");
        assertThat(msgLogStore).containsKey("mh-child");
    }

    @Test
    void shouldRejectAmbiguousHeaderFocus() {
        Bundle bundle = addMessage(buildFakePatient("1001"));
        ((MessageHeader) bundle.getEntryFirstRep().getResource()).addFocus(new Reference("ServiceRequest/other"));
        assertRejected(bundle, "AMBIGUOUS_SERVICE_REQUEST");
    }

    @Test
    void shouldRejectMissingPatientOrCard_onNewReferral() {
        Patient patient = buildFakePatient("1001");
        patient.getIdentifier().clear();
        Bundle bundle = addMessage(patient);
        assertRejected(bundle, "MISSING_ONTARIO_HCN");
        bundle.getEntry().removeIf(entry -> entry.getResource() instanceof Patient);
        assertRejected(bundle, "MISSING_PATIENT");
    }

    @Test
    void shouldRejectContainedQuestionnairePatient_whenCardConflicts() {
        Bundle bundle = addMessage(buildFakePatient("1001"));
        QuestionnaireResponse qr = buildFakeQr("contained-qr");
        Patient other = buildFakePatient("1");
        other.getIdentifierFirstRep().setValue("2223334444");
        qr.addContained(other);
        qr.setSubject(new Reference("#1"));
        bundle.addEntry().setResource(qr);
        assertRejected(bundle, "PATIENT_SUBJECT_MISMATCH");
    }

    @Test
    void shouldValidateContainedQuestionnairePatient_byCardInsteadOfLocalAnchor() {
        Bundle bundle = addMessage(buildFakePatient("1001"));
        QuestionnaireResponse qr = buildFakeQr("contained-qr");
        qr.addContained(buildFakePatient("1"));
        qr.setSubject(new Reference("#1"));
        bundle.addEntry().setResource(qr);
        submit(bundle);
        assertThat(qrStore).containsKey("contained-qr");
    }

    @Test
    void shouldRejectDanglingSubject_insteadOfUsingLaunchPatient() {
        Bundle bundle = addMessage(buildFakePatient("external"));
        ((ServiceRequest) bundle.getEntry().get(1).getResource())
                .setSubject(new Reference("urn:uuid:4638a72b-2562-45be-8edf-640956dad624"));
        assertRejected(bundle, "PATIENT_SUBJECT_MISMATCH");
    }

    @Test
    void shouldRejectConflictingCards_whenOneMatchesTheLaunchPatient() {
        Patient patient = buildFakePatient("1001");
        patient.addIdentifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue("2223334444");
        assertRejected(addMessage(patient), "PATIENT_SUBJECT_MISMATCH");
    }

    @ParameterizedTest
    @CsvSource({"ON, 9991-112-222", "ON, 9991112222AB", "CA-ON, 9991112222", "Ontario, 9991112222"})
    void shouldRejectAmbiguousCard_whenAnotherEligibleChartUsesLegacyFormatting(String issuer, String legacyHin) {
        Demographic other = new Demographic();
        other.setDemographicNo(2002);
        other.setHcType(issuer);
        other.setHin(legacyHin);
        when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), org.mockito.ArgumentMatchers.eq("2002")))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), org.mockito.ArgumentMatchers.eq(2002)))
                .thenReturn(true);
        when(demographics.findOntarioHealthCardCandidates(CANARY_HIN)).thenReturn(List.of(chart, other));
        // A card version can change on renewal. It must never select one of two charts.
        Patient patient = buildFakePatient("external");
        patient.getIdentifierFirstRep().setValue(CANARY_HIN + "CD");
        chart.setVer("CD");
        assertRejected(addMessage(patient), "AMBIGUOUS_ONTARIO_HCN");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldResolveSinglePatient_byUuidOrRelativeReference(boolean useUuid) {
        Bundle bundle = addMessage(buildFakePatient("external"));
        String target = useUuid ? bundle.getEntry().get(2).getFullUrl() : "Patient/external";
        ((ServiceRequest) bundle.getEntry().get(1).getResource()).setSubject(new Reference(target));
        chart.setHin("9991 112 222 AB");
        Demographic malformed = new Demographic();
        malformed.setDemographicNo(2002);
        malformed.setHcType("ON");
        malformed.setHin("X" + CANARY_HIN);
        when(demographics.findOntarioHealthCardCandidates(CANARY_HIN)).thenReturn(List.of(malformed, chart));
        submit(bundle);
        assertThat(requestStore.get("fake-sr").getDemographicNo()).isEqualTo(1001);
        verify(demographics, never()).getDemographicById(any());
    }

    private static String addMessageWithSubject(String patientId, String versionId, String subject) {
        Patient patient = buildFakePatient(patientId);
        if (versionId != null) {
            patient.getMeta().setVersionId(versionId);
        }
        Bundle bundle = addMessage(patient);
        bundle.getEntry().get(2).setFullUrl("https://source.example.test/fhir/r4/Patient/" + patientId);
        ((ServiceRequest) bundle.getEntry().get(1).getResource()).setSubject(new Reference("Patient/placeholder"));
        // Inject the wire reference after encoding because HAPI strips versions on serialization.
        return EReferralMessageBundleBuilder.encode(bundle).replace("Patient/placeholder", subject);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Patient/external/_history/2",
        "https://source.example.test/fhir/r4/Patient/external/_history/2"
    })
    void shouldResolveVersionedSubject_whenItMatchesTheBundledPatient(String subject) {
        when(demographics.findOntarioHealthCardCandidates(CANARY_HIN)).thenReturn(List.of(chart));
        submit(addMessageWithSubject("external", "2", subject));
        assertThat(requestStore.get("fake-sr").getDemographicNo()).isEqualTo(1001);
        verify(demographics).findOntarioHealthCardCandidates(CANARY_HIN);
    }

    @ParameterizedTest
    @CsvSource({
        "2002, Patient/2002/_history/2",
        "2002, https://source.example.test/fhir/r4/Patient/2002/_history/2",
        "2002, https://SOURCE.example.test:443/fhir/r4/Patient/2002/_history/2",
        "99999999999999, https://source.example.test/fhir/r4/Patient/99999999999999/_history/2"
    })
    void shouldUseHealthCard_whenPartnerUsesNumericPatientIds(String remoteId, String reference) {
        when(demographics.findOntarioHealthCardCandidates(CANARY_HIN)).thenReturn(List.of(chart));
        submit(addMessageWithSubject(remoteId, "2", reference));
        assertThat(requestStore.get("fake-sr").getDemographicNo()).isEqualTo(1001);
        verify(demographics).findOntarioHealthCardCandidates(CANARY_HIN);
        verify(demographics, never()).getDemographicById(any());
    }

    @ParameterizedTest
    @CsvSource({
        "2, Patient/external/_history/3",
        ", Patient/external/_history/2",
        "2, Patient/other/_history/2",
        "2, https://other.example.test/fhir/r4/Patient/external/_history/2",
        "2, https://SOURCE.example.test:443/fhir/r4/Patient/external/_history/3",
        "2, https://source.example.test/fhir/r4/Patient/other/_history/2"
    })
    void shouldRejectVersionedSubject_whenPatientOrVersionDoesNotMatch(String versionId, String subject) {
        assertRejected(addMessageWithSubject("external", versionId, subject), "PATIENT_SUBJECT_MISMATCH");
        verify(demographics, never()).findOntarioHealthCardCandidates(anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://other.example.test/fhir/r4/Patient/1001",
            "https://source.example.test/other/Patient/1001",
            "https://SOURCE.example.test:443/fhir/r4/Patient/1001?x=1",
            "https://SOURCE.example.test:443/fhir/r4/Patient/1001#fragment",
            "https://source.example.test/fhir/r4/Patient/1001/_history/3"
    })
    void shouldRejectUnverifiedAbsoluteSubject_evenWhenChartNumberMatches(String subject) {
        assertRejected(addMessageWithSubject("1001", "2", subject), "PATIENT_SUBJECT_MISMATCH");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://source.example.test/fhir/r4/Patient/1001",
            "https://source.example.test/fhir/r4/Patient/1001/_history/2",
            "https://emr.example.test/carlos/fhir/r4/Patient/1001"
    })
    void shouldResolveAbsoluteChartSubject_againstPatientEntryOrLocalEndpoint(String subject) {
        submit(addMessageWithSubject("1001", "2", subject));
        assertThat(requestStore.get("fake-sr").getDemographicNo()).isEqualTo(1001);
    }

    @Test
    void shouldRejectQuestionnaireFromDifferentServer_withSamePatientNumber() {
        Bundle bundle = addMessage(buildFakePatient("1001"));
        bundle.getEntry().get(2).setFullUrl("https://source.example.test/fhir/r4/Patient/1001");
        QuestionnaireResponse qr = buildFakeQr("wrong-server");
        qr.setSubject(new Reference("https://other.example.test/fhir/r4/Patient/1001"));
        bundle.addEntry().setResource(qr);
        assertRejected(bundle, "PATIENT_SUBJECT_MISMATCH");
        assertThat(qrStore).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Patient/1001/_history/2", "https://emr.example.test/carlos/fhir/r4/Patient/1001/_history/2"})
    void shouldKeepResolvingVersionedNumericSubject_byChartNumber(String reference) {
        submit(addMessageWithSubject("1001", null, reference)
                .replace("https://source.example.test/fhir/r4/Patient/1001", "https://emr.example.test/carlos/fhir/r4/Patient/1001"));
        assertThat(requestStore.get("fake-sr").getDemographicNo()).isEqualTo(1001);
        verify(demographics).getDemographicById(1001);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1001", "external"})
    void shouldAcceptPrefixedOntarioIssuer_forExplicitOrFallbackChart(String patientId) {
        chart.setHcType("CA-ON");
        addReferralForPatient(patientId);
        assertThat(requestStore.get("fake-sr").getDemographicNo()).isEqualTo(1001);
    }

    @ParameterizedTest
    @CsvSource({
        "1001, ON, ''",
        "1001, BC, 9991112222",
        "1001, CA-BC, 9991112222",
        "1001, ON, 99911122223",
        "external, ON,",
        "external, BC, 9991112222",
        "external, , 9991112222"
    })
    void shouldRejectUnverifiedOntarioCard_forExplicitOrFallbackChart(
            String patientId, String issuer, String hin) {
        chart.setHcType(issuer);
        chart.setHin(hin);
        assertThatThrownBy(() -> addReferralForPatient(patientId))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, ex -> {
                    assertThat(ex.getHttpStatus()).isEqualTo(422);
                    assertThat(ex.getErrorCategory()).isEqualTo("PATIENT_HCN_MISMATCH");
                });
        assertThat(requestStore).isEmpty();
        assertThat(msgLogStore).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "2147483648"})
    void shouldRejectInvalidPatientNumber_withoutUsingFallbackChart(String patientId) {
        assertThatThrownBy(() -> addReferralForPatient(patientId))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, ex -> {
                    assertThat(ex.getHttpStatus()).isEqualTo(422);
                    assertThat(ex.getErrorCategory()).isEqualTo("INVALID_PATIENT_ID");
                });
        assertThat(requestStore).isEmpty();
    }

    @Test
    void shouldRefuseUnverifiedReferral_whenPatientLookupIsUnavailable() {
        messagingService.setDemographicDao(null);
        assertThatThrownBy(() -> addReferralForPatient("1001"))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, ex -> {
                    assertThat(ex.getHttpStatus()).isEqualTo(503);
                    assertThat(ex.getErrorCategory()).isEqualTo("PATIENT_LOOKUP_UNAVAILABLE");
                });
        assertThat(requestStore).isEmpty();
    }

    private void addReferralForPatient(String patientId) {
        Bundle add = addMessage(buildFakePatient(patientId));
        messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(add), "fake-client", "999998", 1001, "corr-add");
    }

    @Test
    void shouldRejectDuplicateAdd_whenOnlyTheDatabaseTreatsTheIdsAsEqual() {
        addReferralForPatient("1001");
        EReferralRequest existing = requestStore.get("fake-sr");
        // Model the case-insensitive lookup under Ontario's legacy unique index.
        when(requestDao.findServiceRequestIdCollisionForAdd("FAKE-SR")).thenReturn(Optional.of(existing));
        Bundle add = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "mh-add-other",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                buildFakeServiceRequest("FAKE-SR", "eReferral"), buildFakePatient("1001"), List.of());

        assertThatThrownBy(() -> submit(add))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, error -> {
                    assertThat(error.getHttpStatus()).isEqualTo(409);
                    assertThat(error.getErrorCategory()).isEqualTo("SERVICE_REQUEST_ID_CONFLICT");
                });
        assertThat(requestStore).containsOnlyKeys("fake-sr");
        assertThat(msgLogStore).containsOnlyKeys("mh-add");
    }

    @ParameterizedTest
    @CsvSource({"NOTIFY_ADD_SERVICE_RECORD", "NOTIFY_UPDATE_SERVICE_RECORD"})
    void shouldNotRouteToAnotherReferral_whenExplicitOriginDiffersInCase(EReferralEventCode event) {
        addReferralForPatient("1001");
        EReferralRequest other = new EReferralRequest();
        other.setFhirServiceRequestId("fake-route");
        other.setDemographicNo(1001);
        other.setStatus("active");
        requestStore.put("fake-route", other);
        ServiceRequest routed = buildFakeServiceRequest("fake-route", "eReferral");
        routed.addBasedOn(new Reference("ServiceRequest/FAKE-SR"));
        routed.setStatus(ServiceRequest.ServiceRequestStatus.COMPLETED);
        Bundle routing = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                event, "mh-route", "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                routed, null, List.of());

        assertThatThrownBy(() -> submit(routing))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, error -> {
                    assertThat(error.getHttpStatus()).isEqualTo(404);
                    assertThat(error.getErrorCategory()).isEqualTo("SERVICE_REQUEST_NOT_FOUND");
                });
        assertThat(requestStore.values()).allSatisfy(row -> {
            assertThat(row.getStatus()).isEqualTo("active");
            assertThat(row.getCentralIntakeRoutingId()).isNull();
        });
        assertThat(msgLogStore).containsOnlyKeys("mh-add");
    }

    @ParameterizedTest
    @CsvSource({
        "NOTIFY_ADD_SERVICE_RECORD, Patient/2002, false",
        "NOTIFY_UPDATE_SERVICE_RECORD, Patient/2002, true",
        "REVOKE_SERVICE_REQUEST, Patient/2002, false",
        "NOTIFY_UPDATE_SERVICE_REQUEST, Patient/2002, false",
        "NOTIFY_UPDATE_SERVICE_REQUEST, Patient/2002, true",
        "NOTIFY_DATA_CORRECTION, https://emr.example.test/fhir/r4/Patient/2002, false",
        "NOTIFY_DATA_CORRECTION, Patient/2002/_history/1, true"
    })
    void shouldPreserveReferral_whenSubjectConflictsWithStoredPatient(
            EReferralEventCode event, String subject, boolean includePatient) {
        EReferralRequest existing = new EReferralRequest();
        existing.setFhirServiceRequestId("fake-sr");
        existing.setDemographicNo(1001);
        existing.setStatus("active");
        existing.setPayloadJson("original");
        requestStore.put("fake-sr", existing);
        ServiceRequest sr = buildFakeServiceRequest("fake-sr", "eReferral");
        sr.setSubject(new Reference(subject));
        Bundle update = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                event, "mh-update", "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                sr, includePatient ? buildFakePatient("1001") : null, List.of());

        assertThatThrownBy(() -> messagingService.processInboundMessage(
                EReferralMessageBundleBuilder.encode(update), "fake-client", "999998", 1001, "corr-update"))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, ex -> {
                    assertThat(ex.getHttpStatus()).isEqualTo(422);
                    assertThat(ex.getErrorCategory()).isEqualTo("PATIENT_SUBJECT_MISMATCH");
                });
        assertThat(existing.getPayloadJson()).isEqualTo("original");
        assertThat(existing.getStatus()).isEqualTo("active");
        verify(requestDao, never()).merge(any());
        assertThat(msgLogStore).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRejectLocalAnswerReferences_whenTargetIsStrippedOrMissing(boolean includeTarget) {
        QuestionnaireResponse qr = buildFakeQr("fake-qr-local");
        if (includeTarget) {
            qr.addContained(buildFakePatient("fake-target"));
        }
        qr.getItemFirstRep().getAnswerFirstRep().addItem().setLinkId("follow-up")
                .addItem().setLinkId("contact").addAnswer().setValue(new Reference("#fake-target"));
        String message = buildQuestionnaireMessage(qr);
        assertThatThrownBy(() -> messagingService.processInboundMessage(
                message, "fake-client", "999998", 1001, "corr-local"))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, error -> {
                    assertThat(error.getHttpStatus()).isEqualTo(422);
                    assertThat(error.getErrorCategory()).isEqualTo("QR_LOCAL_REFERENCE");
                    assertThat(error.getMessage()).doesNotContain("fake-target");
                });
        assertThat(qrStore).isEmpty();
        assertThat(msgLogStore).isEmpty();
    }

    @Test
    void shouldRejectAttachmentUrl_whenRemovingContainedBinary() {
        String message = buildQuestionnaireMessage(responseWithContainedScan());
        assertThat(message).contains("#scan");
        assertThatThrownBy(() -> messagingService.processInboundMessage(
                message, "fake-client", "999998", 1001, "corr-scan"))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, error -> {
                    assertThat(error.getHttpStatus()).isEqualTo(422);
                    assertThat(error.getErrorCategory()).isEqualTo("QR_LOCAL_REFERENCE");
                });
        assertThat(qrStore).isEmpty();
        assertThat(msgLogStore).isEmpty();
    }

    @Test
    void shouldReturnEnteredInError_whenLegacyAttachmentUsesContainedBinary() {
        var row = new EReferralQuestionnaireResponse();
        row.setFhirQrId("legacy");
        row.setResponseJson(EReferralMessageBundleBuilder.encode(responseWithContainedScan()));
        var projected = FhirR4RestResourceMapper.toFhirQuestionnaireResponse(row, null);
        assertThat(projected.getStatus()).isEqualTo(QuestionnaireResponse.QuestionnaireResponseStatus.ENTEREDINERROR);
        assertThat(projected.hasItem()).isFalse();
        assertThat(projected.hasContained()).isFalse();
    }

    private static QuestionnaireResponse responseWithContainedScan() {
        var qr = buildFakeQr("fake-qr-scan");
        var scan = new Binary().setContentType("application/pdf").setData(new byte[] {1, 2, 3});
        scan.setId("scan");
        qr.addContained(scan);
        qr.getItemFirstRep().getAnswerFirstRep().addItem().setLinkId("scan")
                .addAnswer().setValue(new Attachment().setUrl("#scan"));
        return qr;
    }

    @Test
    void shouldPreserveExternalAndInlineAttachments_whenStoringAndProjectingAnswers() {
        var qr = buildFakeQr("fake-qr-files");
        String external = "https://partner.example.test/report.pdf#page=2";
        byte[] inline = {1, 2, 3};
        qr.addItem().setLinkId("report").addAnswer().setValue(new Attachment().setUrl(external));
        qr.addItem().setLinkId("scan").addAnswer().setValue(new Attachment().setContentType("application/pdf")
                .setData(inline));
        messagingService.processInboundMessage(buildQuestionnaireMessage(qr), "fake-client", "999998", 1001, "corr-files");

        var projected = FhirR4RestResourceMapper.toFhirQuestionnaireResponse(
                qrStore.get("fake-qr-files"), requestStore.get("fake-sr-qr"));
        assertThat(projected.getItem().get(1).getAnswerFirstRep().getValueAttachment().getUrl()).isEqualTo(external);
        assertThat(projected.getItem().get(2).getAnswerFirstRep().getValueAttachment().getData()).isEqualTo(inline);
    }

    @Test
    void shouldPreserveNonLocalReferences_whenReplacingContainedSubject() {
        QuestionnaireResponse qr = buildFakeQr("fake-qr-valid");
        qr.addContained(buildFakePatient("fake-subject"));
        qr.setSubject(new Reference("#fake-subject"));
        qr.setAuthor(new Reference("Practitioner/fake-author"));
        String external = "https://partner.example.test/fhir/Practitioner/fake-consultant";
        qr.addItem().setLinkId("consultant").addAnswer().setValue(new Reference(external));
        messagingService.processInboundMessage(buildQuestionnaireMessage(qr), "fake-client", "999998", 1001, "corr-valid");

        EReferralQuestionnaireResponse row = qrStore.get("fake-qr-valid");
        assertThat(row.getResponseJson()).doesNotContain("fake-subject", "contained");
        QuestionnaireResponse projected = FhirR4RestResourceMapper.toFhirQuestionnaireResponse(
                row, requestStore.get("fake-sr-qr"));
        assertThat(projected.getSubject().getReference()).isEqualTo("Patient/1001");
        assertThat(projected.getAuthor().getReference()).isEqualTo("Practitioner/fake-author");
        assertThat(projected.getItem().get(1).getAnswerFirstRep().getValueReference().getReference())
                .isEqualTo(external);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRejectLocalCanonical_whenRemovingContainedQuestionnaire(boolean inExtension) {
        QuestionnaireResponse qr = buildFakeQr("fake-qr-contained");
        var definition = new org.hl7.fhir.r4.model.Questionnaire();
        definition.setId("intake");
        qr.addContained(definition);
        if (inExtension) {
            qr.getItemFirstRep().addExtension("https://partner.example.test/definition",
                    new org.hl7.fhir.r4.model.CanonicalType("#intake"));
        } else {
            qr.setQuestionnaire("#intake");
        }
        String message = buildQuestionnaireMessage(qr);
        assertThat(message).contains("#intake");
        assertThatThrownBy(() -> messagingService.processInboundMessage(
                message, "fake-client", "999998", 1001, "corr-canonical"))
                .isInstanceOfSatisfying(EReferralMessageValidationException.class, error -> {
                    assertThat(error.getHttpStatus()).isEqualTo(422);
                    assertThat(error.getErrorCategory()).isEqualTo("QR_LOCAL_REFERENCE");
                });
        assertThat(qrStore).isEmpty();
    }

    @Test
    void shouldOmitLocalCanonical_whenProjectingLegacyQuestionnaire() {
        QuestionnaireResponse qr = buildFakeQr("fake-partner-id");
        qr.setQuestionnaire("#intake");
        var row = new EReferralQuestionnaireResponse();
        row.setFhirQrId("legacy");
        row.setQuestionnaireUrl("#intake");
        row.setResponseJson(EReferralMessageBundleBuilder.encode(qr));
        var projected = FhirR4RestResourceMapper.toFhirQuestionnaireResponse(row, null);
        assertThat(projected.getStatus()).isEqualTo(QuestionnaireResponse.QuestionnaireResponseStatus.ENTEREDINERROR);
        assertThat(projected.hasQuestionnaire()).isFalse();
        assertThat(projected.hasItem()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Patient/2002", "https://emr.example.test/fhir/r4/Patient/2002",
            "Group/1001", "#contained", "Patient/external"})
    void shouldWithholdLegacyAnswers_whenSubjectCannotBeBoundToParent(String subject) {
        var qr = buildFakeQr("legacy");
        qr.setSubject(new Reference(subject));
        var row = new EReferralQuestionnaireResponse();
        row.setFhirQrId("legacy");
        row.setResponseJson(EReferralMessageBundleBuilder.encode(qr));
        var parent = new EReferralRequest();
        parent.setDemographicNo(1001);

        var mapped = FhirR4RestResourceMapper.toFhirQuestionnaireResponse(row, parent);
        assertThat(mapped.getStatus()).isEqualTo(QuestionnaireResponse.QuestionnaireResponseStatus.ENTEREDINERROR);
        assertThat(mapped.hasItem()).isFalse();
        assertThat(mapped.getSubject().getReference()).isEqualTo("Patient/1001");
    }

    @Test
    void shouldReturnEnteredInError_whenLegacyResponseHasLocalAuthor() {
        QuestionnaireResponse qr = buildFakeQr("fake-partner-id");
        qr.setAuthor(new Reference("#fake-author"));
        EReferralQuestionnaireResponse row = new EReferralQuestionnaireResponse();
        row.setFhirQrId("fake-qr-authoritative");
        row.setResponseJson(EReferralMessageBundleBuilder.encode(qr));
        EReferralRequest parent = new EReferralRequest();
        parent.setDemographicNo(1001);
        QuestionnaireResponse projected = FhirR4RestResourceMapper.toFhirQuestionnaireResponse(row, parent);
        assertThat(projected.getStatus()).isEqualTo(QuestionnaireResponse.QuestionnaireResponseStatus.ENTEREDINERROR);
        assertThat(projected.hasAuthor()).isFalse();
        assertThat(projected.hasItem()).isFalse();
        assertThat(projected.getIdElement().getIdPart()).isEqualTo("fake-qr-authoritative");
        assertThat(projected.getSubject().getReference()).isEqualTo("Patient/1001");
    }

    private static String buildQuestionnaireMessage(QuestionnaireResponse qr) {
        return EReferralMessageBundleBuilder.encode(EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "fake-mh-qr",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                buildFakeServiceRequest("fake-sr-qr", "eConsult"), buildFakePatient("1001"), List.of(qr)));
    }

    @Test
    void shouldProcessAllTenPlusEventsAcrossAllFourMessageFamilies_andEnforceIdempotency() {
        String srId = "fake-sr-all-events";
        ServiceRequest sr = buildFakeServiceRequest(srId, "eConsult");
        sr.setSubject(new Reference("Patient/1001"));
        chart.setHin("999-111 2222 AB");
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
        assertThat(requestStore.get(srId).getStatus()).isEqualTo("data-correction-pending");
        assertThat(requestStore.get(srId).getReconciliationHcn()).isEqualTo(CANARY_HIN);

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
        assertThat(tomb.isInPersonVisitRequired()).isFalse();
        assertThat(tomb.getRevokedAt()).isNotNull();
        assertThat(tomb.getPayloadJson()).isNull();
        assertThat(tomb.getReconciliationHcn()).isNull();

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
        EReferralConfigDao freshConfigDao = mock(EReferralConfigDao.class);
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
    void shouldEnforceSmartPatientIsolation3903AuthAnd409RevokedImmutability_andPurgeStagedAttachments() {
        // Phase C M3 & NEW-BLOCKER-2: wire real EReferralStagedAttachmentPurger with EReferAttachmentDataDao
        // and an UNMODIFIABLE attachments list so calling staged.getAttachments().clear() would immediately fail!
        io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao attDao =
                mock(io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao.class);
        io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao attDataDao =
                mock(io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao.class);
        io.github.carlos_emr.carlos.commn.model.EReferAttachment stagedBatch =
                new io.github.carlos_emr.carlos.commn.model.EReferAttachment();
        stagedBatch.setId(505);
        stagedBatch.setDemographicNo(1001);
        stagedBatch.setArchived(false);
        io.github.carlos_emr.carlos.commn.model.EReferAttachmentData childRow =
                new io.github.carlos_emr.carlos.commn.model.EReferAttachmentData(stagedBatch, 777, "DOC");
        stagedBatch.setAttachments(List.of(childRow));
        when(attDao.getRecentByDemographic(org.mockito.ArgumentMatchers.eq(1001), any()))
                .thenReturn(stagedBatch)
                .thenReturn(null);
        when(attDao.find(Integer.valueOf(505))).thenReturn(stagedBatch);
        revocationService.setStagedAttachmentPurger(
                new io.github.carlos_emr.carlos.integration.ereferral.service.EReferralStagedAttachmentPurger(
                        requestDao, attDao, attDataDao));

        // Phase C B3a: patient/* SMART token bound to 1001 MUST NOT create or mutate Patient 2002
        SmartAuthorizationService.SmartPrincipal pat1001Principal = new SmartAuthorizationService.SmartPrincipal(
                "g-pat-1001", "client-1", "999998", 1, 1001, null, null,
                "patient/ServiceRequest.cruds patient/Task.cu patient/Appointment.cu", null, "NATIVE_MFA");
        Bundle addPat2002 = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "mh-cross-2002",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                buildFakeServiceRequest("fake-sr-2002", "eReferral"), buildFakePatient("2002"), List.of());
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

        // Create and revoke a valid referral for Patient 1001 -> child removed via EReferAttachmentDataDao & parent archived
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
        assertThat(stagedBatch.isArchived()).isTrue();
        verify(attDataDao).removeFromPendingQueue(childRow);
        verify(attDao).merge(stagedBatch);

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
        Patient p = new Patient();
        p.setId(id);
        p.addIdentifier(new Identifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(CANARY_HIN));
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
}
