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

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.context.support.DefaultProfileValidationSupport;
import ca.uhn.fhir.validation.FhirValidator;
import ca.uhn.fhir.validation.SchemaBaseValidator;
import ca.uhn.fhir.validation.ValidationResult;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequestExt;
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.OceanSetting;
import io.github.carlos_emr.carlos.commn.model.enumerator.ConsultationRequestExtKey;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartDiscoveryDocumentBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.CanonicalType;
import org.hl7.fhir.r4.model.CapabilityStatement;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.MessageHeader;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.PractitionerRole;
import org.hl7.fhir.r4.model.Questionnaire;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.StringType;
import org.hl7.fhir.r4.model.Task;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Clean-room Batch 11c test-scoped HAPI FHIR R4 structural conformance validation across
 * {@code CapabilityStatement}, all four {@code MessageDefinition} {@code $process-message}
 * bundle families, SDC {@code Questionnaire}/{@code QuestionnaireResponse}, and OSCAR 19
 * historical consultation &amp; Ocean toolbar compatibility regression assertions.
 *
 * <p>Uses strictly synthetic {@code FAKE-*} fixtures and locked test-scoped HAPI FHIR R4
 * validators (zero copyrighted vendor artifacts committed).</p>
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("Track 2 Batch 11c — FHIR R4 Structural Conformance & OSCAR 19 Historical Regression")
class FhirR4ConformanceAndO19RegressionUnitTest {

    @Test
    void shouldValidateCapabilityStatementAndAllFourMessageDefinitionFamilies_viaHapiFhirR4Validator() {
        FhirContext r4 = EReferralMessageBundleBuilder.FHIR_R4;
        DefaultProfileValidationSupport defaultSupport = new DefaultProfileValidationSupport(r4);
        assertThat(defaultSupport.fetchStructureDefinition("http://hl7.org/fhir/StructureDefinition/CapabilityStatement"))
                .isNotNull();
        assertThat(defaultSupport.fetchStructureDefinition("http://hl7.org/fhir/StructureDefinition/MessageHeader"))
                .isNotNull();
        assertThat(defaultSupport.fetchStructureDefinition("http://hl7.org/fhir/StructureDefinition/QuestionnaireResponse"))
                .isNotNull();

        FhirValidator validator = r4.newValidator();
        validator.registerValidatorModule(new SchemaBaseValidator(r4));

        // 1. CapabilityStatement from SMART discovery builder — 1:1 parity with FhirR4ResourcePolicy.COMMON (M5)
        String capJson = SmartDiscoveryDocumentBuilder.buildCapabilityStatementJson(
                "https://emr.example.test/carlos/fhir/r4", true, true);
        CapabilityStatement cap = r4.newJsonParser().parseResource(CapabilityStatement.class, capJson);
        assertValid(validator, cap, "CapabilityStatement");
        java.util.Set<String> advertisedTypes = cap.getRestFirstRep().getResource().stream()
                .map(CapabilityStatement.CapabilityStatementRestResourceComponent::getType)
                .collect(java.util.stream.Collectors.toSet());
        assertThat(advertisedTypes).containsExactlyInAnyOrderElementsOf(
                java.util.stream.Stream.concat(
                        io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy.COMMON.stream(),
                        io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy.REFERRAL.stream()).toList());

        // Validate newly added REST resource mappers (Questionnaire, Organization, Location, HealthcareService)
        assertValid(validator,
                io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4RestResourceMapper.toFhirQuestionnaire(
                        "q-fake-1", "https://eforms.example.test/Questionnaire/fake", "FAKE Form"),
                "Mapped Questionnaire");
        var clinic = new io.github.carlos_emr.carlos.commn.model.Clinic();
        clinic.setId(1);
        clinic.setClinicName("FAKE Clinic");
        clinic.setClinicAddress("100 FAKE St");
        clinic.setClinicCity("Toronto");
        clinic.setClinicProvince("ON");
        clinic.setClinicPostal("M5V 1A1");
        assertValid(validator,
                io.github.carlos_emr.carlos.integration.fhir.r4.ClinicalResourceMapper.toFhirOrganization(clinic),
                "Mapped Organization");
        assertValid(validator,
                io.github.carlos_emr.carlos.integration.fhir.r4.ClinicalResourceMapper.toFhirLocation(clinic),
                "Mapped Location");
        assertValid(validator,
                io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4RestResourceMapper.toFhirHealthcareService(clinic),
                "Mapped HealthcareService");

        // 2. MessageDefinition 1: ServiceRequest Bundle + Patient + SDC QuestionnaireResponse
        ServiceRequest sr = new ServiceRequest();
        sr.setId("fake-sr-conf-1");
        sr.setStatus(ServiceRequest.ServiceRequestStatus.ACTIVE);
        sr.setIntent(ServiceRequest.ServiceRequestIntent.ORDER);
        sr.setSubject(new org.hl7.fhir.r4.model.Reference("Patient/fake-pat-conf-1"));

        Patient patient = new Patient();
        patient.setId("fake-pat-conf-1");
        patient.addIdentifier(new Identifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue("9991112222"));
        patient.addName().setFamily("FAKE-Conformance").addGiven("FAKE-Test");

        Questionnaire q = new Questionnaire();
        q.setId("fake-q-conf-1");
        q.setStatus(org.hl7.fhir.r4.model.Enumerations.PublicationStatus.ACTIVE);
        q.addItem().setLinkId("reason").setText("FAKE Clinical Reason")
                .setType(Questionnaire.QuestionnaireItemType.STRING);
        assertValid(validator, q, "Questionnaire");

        QuestionnaireResponse qr = new QuestionnaireResponse();
        qr.setId("fake-qr-conf-1");
        qr.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        qr.addItem().setLinkId("reason").setText("FAKE Clinical Reason")
                .addAnswer().setValue(new StringType("FAKE Symptom details"));
        assertValid(validator, qr, "QuestionnaireResponse");

        Bundle srBundle = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "mh-conf-1",
                "https://source.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                sr, patient, List.of(qr));
        assertValid(validator, srBundle, "ServiceRequest Bundle");

        // 3. MessageDefinition 2: Task Bundle
        Bundle taskBundle = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-conf-2", "mh-conf-1",
                "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                "fake-sr-conf-1", Task.TaskStatus.ACCEPTED, EReferralRequest.WORKFLOW_EREFERRAL,
                "Accepted", false);
        assertValid(validator, taskBundle, "Task Bundle");

        // 4. MessageDefinition 3: Appointment Bundle
        Appointment appt = new Appointment();
        appt.setId("fake-appt-conf-1");
        appt.setStatus(Appointment.AppointmentStatus.BOOKED);
        appt.setStart(Date.from(Instant.parse("2027-02-01T15:00:00Z")));
        appt.setEnd(Date.from(Instant.parse("2027-02-01T15:30:00Z")));
        appt.addParticipant().setStatus(Appointment.ParticipationStatus.ACCEPTED);
        Bundle apptBundle = EReferralMessageBundleBuilder.buildAppointmentBundle(
                "mh-conf-3", "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                "fake-sr-conf-1", appt);
        assertValid(validator, apptBundle, "Appointment Bundle");

        // 5. MessageDefinition 4: Communication Bundle
        Communication comm = new Communication();
        comm.setId("fake-comm-conf-1");
        comm.setStatus(Communication.CommunicationStatus.COMPLETED);
        comm.addPayload().setContent(new StringType("FAKE Clarification message"));
        PractitionerRole pr = new PractitionerRole();
        pr.setId("fake-pr-conf-1");
        Bundle commBundle = EReferralMessageBundleBuilder.buildCommunicationBundle(
                EReferralEventCode.SEND_COMMUNICATION_FROM_PROVIDER, "mh-conf-4",
                "https://target.example.test/fhir/r4", "https://emr.example.test/carlos/fhir/r4",
                "fake-sr-conf-1", comm, pr);
        assertValid(validator, commBundle, "Communication Bundle");
    }

    @Test
    void shouldNameTheEventSystemOfTheGuide_inEveryMessageFamily() {
        String from = "https://emr.example.test/carlos/fhir/r4";
        String to = "https://target.example.test/fhir/r4";
        List<Bundle> messages = List.of(
                EReferralMessageBundleBuilder.buildServiceRequestBundle(
                        EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", from, to, new ServiceRequest(), null, null),
                EReferralMessageBundleBuilder.buildTaskBundle(
                        EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-2", null, from, to, "fake-sr",
                        Task.TaskStatus.ACCEPTED, EReferralRequest.WORKFLOW_EREFERRAL, null, false),
                EReferralMessageBundleBuilder.buildAppointmentBundle("mh-3", from, to, "fake-sr", new Appointment()),
                EReferralMessageBundleBuilder.buildCommunicationBundle(
                        EReferralEventCode.SEND_COMMUNICATION_FROM_PROVIDER, "mh-4", from, to, "fake-sr",
                        new Communication(), null));

        // The guide binds MessageHeader.event to this code system in every published version. A value set of the same
        // name does start with http.
        assertThat(messages)
                .extracting(message -> ((MessageHeader) message.getEntryFirstRep().getResource())
                        .getEventCoding().getSystem())
                .hasSize(4)
                .containsOnly("https://ehealthontario.ca/fhir/CodeSystem/message-event-code");
    }

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({"EREFERRAL, process-request", "ECONSULT, process-request-consult"})
    void shouldNameTheWorkflowInTheCodeSystemOfTheGuide_inTaskMessages(String workflow, String code) {
        assertThat(taskIn(statusMessage(workflow)).getCode().getCoding()).singleElement().satisfies(coding -> {
            assertThat(coding.getSystem()).isEqualTo("https://ehealthontario.ca/fhir/CodeSystem/task-code");
            assertThat(coding.getCode()).isEqualTo(code);
        });
    }

    @Test
    void shouldLinkTheTaskToItsReferral_asTheGuideRequires() {
        Bundle message = statusMessage(EReferralRequest.WORKFLOW_EREFERRAL);

        Task task = taskIn(message);
        assertThat(task.getBasedOn()).extracting(Reference::getReference).containsExactly("ServiceRequest/fake-sr");
        assertThat(task.getFocus().getReference()).as("read by CARLOS and by the Task search")
                .isEqualTo("ServiceRequest/fake-sr");
        assertThat(task.getIntent()).as("fixed in guide 1.0.0, allowed in the earlier ones")
                .isEqualTo(Task.TaskIntent.PROPOSAL);
        MessageHeader header = (MessageHeader) message.getEntryFirstRep().getResource();
        assertThat(header.getFocus()).extracting(Reference::getReference)
                .containsExactly(message.getEntry().get(1).getFullUrl());
    }

    @Test
    void shouldNameTheProfileOfTheGuide_inTaskMessages() {
        assertThat(taskIn(statusMessage(EReferralRequest.WORKFLOW_EREFERRAL)).getMeta().getProfile())
                .extracting(CanonicalType::getValue)
                .containsExactly("http://ehealthontario.ca/fhir/StructureDefinition/ca-on-eReferral-profile-Task");
    }

    private static Bundle statusMessage(String workflow) {
        return EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, "mh-status", null,
                "https://emr.example.test/carlos/fhir/r4", "https://target.example.test/fhir/r4", "fake-sr",
                Task.TaskStatus.ACCEPTED, workflow, null, false);
    }

    private static Task taskIn(Bundle message) {
        return (Task) message.getEntry().get(1).getResource();
    }

    @Test
    void shouldPreserveOscar19HistoricalConsultationAndOceanCompatibility() throws Exception {
        // Historical OSCAR 19 entities remain intact & usable
        ConsultationRequest cr = new ConsultationRequest();
        cr.setDemographicId(1001);
        cr.setStatus("1");
        cr.setReasonForReferral("FAKE Historical Consult");
        assertThat(cr.getDemographicId()).isEqualTo(1001);

        ConsultationRequestExt ext = new ConsultationRequestExt();
        ext.setKey(ConsultationRequestExtKey.EREFERRAL_REF.getKey());
        ext.setValue("FAKE-OCEAN-REF-99");
        assertThat(ext.getKey()).isEqualTo("ereferral_ref");

        EReferAttachment attachment = new EReferAttachment();
        attachment.setDemographicNo(1001);
        assertThat(attachment.getDemographicNo()).isEqualTo(1001);

        OceanSetting setting = new OceanSetting();
        assertThat(setting).isNotNull();

        // Clean-room Ocean toolbar JS files exist with AGPL-3.0-or-later and zero CleanRoomPendingAction remains
        for (String jsFile : List.of(
                "src/main/webapp/js/custom/ocean/global.js",
                "src/main/webapp/js/custom/ocean/cme.js",
                "src/main/webapp/js/custom/ocean/conreq.js")) {
            Path p = Path.of(jsFile);
            assertThat(p).exists();
            // REUSE-IgnoreStart
            assertThat(Files.readString(p)).contains("SPDX-License-Identifier: AGPL-3.0-or-later");
            // REUSE-IgnoreEnd
        }
        assertThat(Path.of("src/main/java/io/github/carlos_emr/carlos/cleanroom/CleanRoomPendingAction.java"))
                .doesNotExist();
    }

    private static void assertValid(FhirValidator validator, org.hl7.fhir.instance.model.api.IBaseResource res, String label) {
        ValidationResult result = validator.validateWithResult(res);
        assertThat(result.isSuccessful()).as("%s validation: %s", label, result).isTrue();
    }
}
