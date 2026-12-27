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
package io.github.carlos_emr.carlos.integration.ereferral.fhir;

import ca.uhn.fhir.parser.DataFormatException;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.fhir.r4.ClinicalResourceMapper;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Locale;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.HealthcareService;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Questionnaire;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.StringType;
import org.hl7.fhir.r4.model.Task;

/**
 * Clean-room mapper projecting CARLOS domain entities into FHIR R4 resources conforming to
 * Ontario eReferral–eConsult and SMART-on-FHIR v2.0 contracts.
 *
 * <p>Revoked {@link EReferralRequest} entities are NEVER projected with clinical content.</p>
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII FHIR status and administrative gender code normalization using Locale.ROOT")
public final class FhirR4RestResourceMapper {

    /** Canonical FHIR HealthcareService id for the local CARLOS eReferral service. */
    public static final String LOCAL_HEALTHCARE_SERVICE_ID = "hs-carlos-ereferral";

    private FhirR4RestResourceMapper() {
    }

    public static ServiceRequest toFhirServiceRequest(EReferralRequest req) {
        if (req.isRevoked()) {
            throw new IllegalStateException("Revoked ServiceRequest must not be projected");
        }
        ServiceRequest sr = new ServiceRequest();
        sr.setId(req.getFhirServiceRequestId());
        sr.setIntent(ServiceRequest.ServiceRequestIntent.ORDER);
        sr.setStatus(parseServiceRequestStatus(req.getStatus()));
        if (req.getPlacerIdentifier() != null && !req.getPlacerIdentifier().isBlank()) {
            sr.addIdentifier(new Identifier().setValue(req.getPlacerIdentifier()));
        }
        sr.addCategory(new CodeableConcept().addCoding(new Coding(
                "http://ehealthontario.ca/fhir/CodeSystem/process-request-code",
                req.getWorkflowKind(),
                req.getWorkflowKind())));
        if (req.getDemographicNo() != null && req.getDemographicNo() > 0) {
            sr.setSubject(new Reference("Patient/" + req.getDemographicNo()));
        }
        if (req.getProviderNo() != null && !req.getProviderNo().isBlank()) {
            sr.setRequester(new Reference("Practitioner/" + req.getProviderNo()));
        }
        if (req.getCreatedAt() != null) {
            sr.setAuthoredOn(Date.from(req.getCreatedAt().toInstant(ZoneOffset.UTC)));
        }
        return sr;
    }

    public static Task toFhirTask(EReferralRequest req) {
        Task task = new Task();
        task.setId("task-" + req.getFhirServiceRequestId());
        task.setIntent(Task.TaskIntent.ORDER);
        task.setStatus(parseTaskStatus(req.getTaskStatus(), req.isRevoked()));
        if (req.isInPersonVisitRequired() && !req.isRevoked()) {
            task.addExtension(EReferralEventCode.NEED_TO_BE_SEEN_EXTENSION_URL, new BooleanType(true));
        }
        task.setFocus(new Reference("ServiceRequest/" + req.getFhirServiceRequestId()));
        if (req.getDemographicNo() != null && req.getDemographicNo() > 0) {
            task.setFor(new Reference("Patient/" + req.getDemographicNo()));
        }
        String codeVal = EReferralRequest.WORKFLOW_ECONSULT.equals(req.getWorkflowKind()) ? "eConsult" : "eReferral";
        task.setCode(new CodeableConcept().addCoding(new Coding(
                "http://ehealthontario.ca/fhir/CodeSystem/process-request-code", codeVal, codeVal)));
        if (req.getLastUpdateDate() != null) {
            task.setLastModified(Date.from(req.getLastUpdateDate().toInstant(ZoneOffset.UTC)));
        }
        return task;
    }

    public static Appointment toFhirAppointment(EReferralRequest req) {
        if (req.isRevoked()) {
            throw new IllegalStateException("Revoked referral Appointment must not be projected");
        }
        Appointment appt = new Appointment();
        appt.setId("appt-" + req.getFhirServiceRequestId());
        appt.setStatus(parseAppointmentStatus(req.getStatus()));
        appt.addBasedOn(new Reference("ServiceRequest/" + req.getFhirServiceRequestId()));
        var participant = appt.addParticipant();
        if (req.getDemographicNo() != null && req.getDemographicNo() > 0) {
            participant.setActor(new Reference("Patient/" + req.getDemographicNo()));
        }
        participant.setStatus(Appointment.ParticipationStatus.ACCEPTED);
        return appt;
    }

    public static Communication toFhirCommunication(EReferralCommunication comm, EReferralRequest parent) {
        Communication c = new Communication();
        c.setId(comm.getFhirCommunicationId());
        c.setStatus(comm.isPayloadRedacted()
                ? Communication.CommunicationStatus.ENTEREDINERROR
                : Communication.CommunicationStatus.COMPLETED);
        if (parent != null) {
            c.addBasedOn(new Reference("ServiceRequest/" + parent.getFhirServiceRequestId()));
            if (parent.getDemographicNo() != null && parent.getDemographicNo() > 0) {
                c.setSubject(new Reference("Patient/" + parent.getDemographicNo()));
            }
        }
        if (comm.getSentAt() != null) {
            c.setSent(Date.from(comm.getSentAt().toInstant(ZoneOffset.UTC)));
        }
        if (!comm.isPayloadRedacted() && comm.getMessageText() != null && !comm.getMessageText().isBlank()) {
            c.addPayload().setContent(new StringType(comm.getMessageText()));
        }
        return c;
    }

    public static Questionnaire toFhirQuestionnaire(String id, String canonicalUrl, String title) {
        Questionnaire q = new Questionnaire();
        q.setId(id);
        if (canonicalUrl != null && !canonicalUrl.isBlank()) {
            q.setUrl(canonicalUrl);
        }
        q.setTitle((title != null && !title.isBlank()) ? title : "Ontario eReferral SDC Questionnaire");
        q.setStatus(Enumerations.PublicationStatus.ACTIVE);
        return q;
    }

    public static QuestionnaireResponse toFhirQuestionnaireResponse(
            EReferralQuestionnaireResponse row, EReferralRequest parent) {
        QuestionnaireResponse parsed = parseStoredResponse(row.getResponseJson());
        QuestionnaireResponse qr = null;
        if (parsed != null && SdcQuestionnaireService.hasCompatibleSubject(
                parsed, parent == null ? null : parent.getDemographicNo())) {
            qr = SdcQuestionnaireService.stripPartnerContent(parsed).orElse(null);
        }
        if (qr == null) {
            // Do not relabel legacy answers from another subject or expose dangling local references.
            qr = new QuestionnaireResponse();
            if (!SdcQuestionnaireService.isLocalReference(row.getQuestionnaireUrl())) {
                qr.setQuestionnaire(row.getQuestionnaireUrl());
            }
            qr.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.ENTEREDINERROR);
        }
        qr.setId(row.getFhirQrId());
        if (parent != null && parent.getDemographicNo() != null && parent.getDemographicNo() > 0) {
            qr.setSubject(new Reference("Patient/" + parent.getDemographicNo()));
        } else {
            qr.setSubject(null);
        }
        return qr;
    }

    private static QuestionnaireResponse parseStoredResponse(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return EReferralMessageBundleBuilder.FHIR_R4.newJsonParser()
                    .parseResource(QuestionnaireResponse.class, json);
        } catch (DataFormatException malformed) {
            // Project only the row metadata so one unreadable legacy response cannot abort a search.
            return null;
        }
    }

    public static HealthcareService toFhirHealthcareService(Clinic clinic) {
        HealthcareService hs = new HealthcareService();
        hs.setId(LOCAL_HEALTHCARE_SERVICE_ID);
        hs.setActive(true);
        hs.setProvidedBy(new Reference("Organization/" + ClinicalResourceMapper.LOCAL_ORGANIZATION_ID));
        hs.addLocation(new Reference("Location/" + ClinicalResourceMapper.LOCAL_LOCATION_ID));
        String name = (clinic != null && clinic.getClinicName() != null && !clinic.getClinicName().isBlank())
                ? clinic.getClinicName().trim() + " eReferral Service"
                : "CARLOS EMR eReferral Service";
        hs.setName(name);
        hs.addCategory(new CodeableConcept().addCoding(new Coding(
                "http://ehealthontario.ca/fhir/CodeSystem/process-request-code",
                "eReferral",
                "Ontario eReferral")));
        return hs;
    }

    /** Maps a stored referral status to its FHIR code for reads and direct status notifications. */
    public static ServiceRequest.ServiceRequestStatus parseServiceRequestStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return ServiceRequest.ServiceRequestStatus.ACTIVE;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "draft" -> ServiceRequest.ServiceRequestStatus.DRAFT;
            case "unknown" -> ServiceRequest.ServiceRequestStatus.UNKNOWN;
            case "on-hold", "data-correction-pending" -> ServiceRequest.ServiceRequestStatus.ONHOLD;
            // R4 uses revoked for an order terminated before fulfillment. A Task rejection
            // closes this order without setting CARLOS's separate revocation/erasure flag.
            case "rejected", "revoked" -> ServiceRequest.ServiceRequestStatus.REVOKED;
            case "completed" -> ServiceRequest.ServiceRequestStatus.COMPLETED;
            case "entered-in-error" -> ServiceRequest.ServiceRequestStatus.ENTEREDINERROR;
            default -> ServiceRequest.ServiceRequestStatus.ACTIVE;
        };
    }

    private static Appointment.AppointmentStatus parseAppointmentStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return Appointment.AppointmentStatus.BOOKED;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "proposed" -> Appointment.AppointmentStatus.PROPOSED;
            case "pending" -> Appointment.AppointmentStatus.PENDING;
            case "arrived" -> Appointment.AppointmentStatus.ARRIVED;
            case "fulfilled", "completed" -> Appointment.AppointmentStatus.FULFILLED;
            case "cancelled", "rejected", "revoked" -> Appointment.AppointmentStatus.CANCELLED;
            case "entered-in-error" -> Appointment.AppointmentStatus.ENTEREDINERROR;
            case "noshow" -> Appointment.AppointmentStatus.NOSHOW;
            default -> Appointment.AppointmentStatus.BOOKED;
        };
    }

    private static Task.TaskStatus parseTaskStatus(String raw, boolean revoked) {
        if (revoked) {
            return Task.TaskStatus.CANCELLED;
        }
        if (raw == null || raw.isBlank()) {
            return Task.TaskStatus.REQUESTED;
        }
        try {
            return Task.TaskStatus.fromCode(raw.trim().toLowerCase(Locale.ROOT));
        } catch (RuntimeException ignored) {
            return Task.TaskStatus.INPROGRESS;
        }
    }
}
