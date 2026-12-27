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

import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import ca.uhn.fhir.parser.DataFormatException;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.fhir.r4.ClinicalResourceMapper;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralAppointments;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Locale;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.CodeType;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.HealthcareService;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.InstantType;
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
 * <p>A referral is not an appointment. An Appointment may only be built from what a partner sent
 * about one, never from the status of the referral: FHIR R4 allows an Appointment without a start
 * and end only while it is proposed or cancelled (invariant app-3).</p>
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII FHIR status and administrative gender code normalization using Locale.ROOT")
public final class FhirR4RestResourceMapper {

    /** Canonical FHIR HealthcareService id for the local CARLOS eReferral service. */
    public static final String LOCAL_HEALTHCARE_SERVICE_ID = "hs-carlos-ereferral";

    private static final String DATA_ABSENT_REASON = "http://hl7.org/fhir/StructureDefinition/data-absent-reason";


    private FhirR4RestResourceMapper() {
    }

    public static ServiceRequest toFhirServiceRequest(EReferralRequest req) {
        if (req.isRevoked()) {
            throw new IllegalStateException("Revoked ServiceRequest must not be projected");
        }
        ServiceRequest sr = FhirR4ServiceRequestComposer.compose(req);
        sr.setId(req.getFhirServiceRequestId());
        sr.setStatus(FhirR4ReferralStatuses.ofServiceRequest(
                req.getStatus(), req.getPendingCorrectionAt() != null));
        if (req.getPlacerIdentifier() != null && !req.getPlacerIdentifier().isBlank()) {
            sr.addIdentifier(new Identifier().setValue(req.getPlacerIdentifier()));
        }
        return sr;
    }

    public static Task toFhirTask(EReferralRequest req) {
        Task task = new Task();
        task.setId("task-" + req.getFhirServiceRequestId());
        task.setIntent(Task.TaskIntent.ORDER);
        task.setStatus(req.isRevoked()
                ? Task.TaskStatus.CANCELLED : FhirR4ReferralStatuses.ofTask(req.getTaskStatus()));
        task.addBasedOn(new Reference("ServiceRequest/" + req.getFhirServiceRequestId()));
        if (req.isInPersonVisitRequired() && !req.isRevoked()) {
            task.addExtension(EReferralEventCode.NEED_TO_BE_SEEN_EXTENSION_URL, new BooleanType(true));
        }
        task.setFocus(new Reference("ServiceRequest/" + req.getFhirServiceRequestId()));
        if (req.getDemographicNo() != null && req.getDemographicNo() > 0) {
            task.setFor(new Reference("Patient/" + req.getDemographicNo()));
        }
        task.setCode(new CodeableConcept().addCoding(new Coding()
                .setSystem(EReferralEventCode.TASK_CODE_SYSTEM)
                .setCode(EReferralRequest.WORKFLOW_ECONSULT.equals(req.getWorkflowKind())
                        ? EReferralEventCode.TASK_CODE_ECONSULT : EReferralEventCode.TASK_CODE_EREFERRAL)));
        if (req.getLastUpdateDate() != null) {
            task.setLastModified(Date.from(req.getLastUpdateDate().toInstant(ZoneOffset.UTC)));
        }
        return task;
    }

    /**
     * Gives an appointment as the partner reported it. What the partner left out stays out.
     *
     * @param stored Entry an appointment stored with the referral
     * @param req EReferralRequest that referral
     * @return Appointment with an id of this server, because two partners may use the same id
     */
    public static Appointment toFhirAppointment(EReferralAppointments.Entry stored, EReferralRequest req) {
        if (req.isRevoked()) {
            throw new IllegalStateException("Appointment of a revoked referral must not be projected");
        }
        Appointment appt = new Appointment();
        appt.setId("appt-" + req.getId() + "-" + stored.id());
        appt.setStatus(Appointment.AppointmentStatus.fromCode(stored.status()));
        appt.setStartElement(stored.start() == null ? null : new InstantType(stored.start()));
        appt.setEndElement(stored.end() == null ? null : new InstantType(stored.end()));
        appt.setDescription(stored.description());
        appt.setPatientInstruction(stored.instructions());
        appt.setComment(stored.comment());
        appt.addBasedOn(new Reference("ServiceRequest/" + req.getFhirServiceRequestId()));
        addParticipant(appt, new Reference("Patient/" + req.getDemographicNo()));
        if (stored.place() != null) {
            addParticipant(appt, new Reference().setType("Location").setDisplay(stored.place()));
        }
        return appt;
    }

    /** FHIR requires a participation status. It is not stored, so it is marked as unknown and never "accepted". */
    private static void addParticipant(Appointment appt, Reference actor) {
        appt.addParticipant().setActor(actor).getStatusElement()
                .addExtension(DATA_ABSENT_REASON, new CodeType("unknown"));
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
        Integer chart = parent == null ? null : parent.getDemographicNo();
        boolean compatible = parsed == null || SdcQuestionnaireService.hasCompatibleSubject(parsed, chart);
        if (parsed != null && parent != null && parent.getPayloadJson() != null) {
            if (compatible) {
                FhirR4QuestionnaireResponseComposer.resolvePatientReferences(parsed, row, parent);
            } else {
                // Resolve a partner's subject only against the original referral bundle.
                parsed = FhirR4QuestionnaireResponseComposer.forReferralSubject(parsed, row, parent);
                compatible = parsed != null && SdcQuestionnaireService.hasCompatibleSubject(parsed, chart);
            }
        }
        QuestionnaireResponse qr = parsed != null && compatible
                ? SdcQuestionnaireService.stripPartnerContent(parsed).orElse(null) : null;
        if (qr == null) {
            // Do not relabel legacy answers from another subject or expose dangling local references.
            qr = new QuestionnaireResponse();
            if (!SdcQuestionnaireService.isLocalReference(row.getQuestionnaireUrl())) {
                qr.setQuestionnaire(row.getQuestionnaireUrl());
            }
            qr.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.ENTEREDINERROR);
        }
        qr.setId(row.getFhirQrId());
        if (compatible && chart != null && chart > 0) {
            qr.setSubject(new Reference("Patient/" + chart));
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
}
