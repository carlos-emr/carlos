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

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Locale;
import java.util.Optional;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.DocumentReference;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Practitioner;
import org.hl7.fhir.r4.model.PractitionerRole;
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
public final class FhirR4RestResourceMapper {

    private FhirR4RestResourceMapper() {
    }

    public static Patient toFhirPatient(Demographic demo) {
        Patient patient = new Patient();
        patient.setId(String.valueOf(demo.getDemographicNo()));
        if (demo.getHin() != null && !demo.getHin().isBlank()) {
            patient.addIdentifier(new Identifier()
                    .setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM)
                    .setValue(demo.getHin().replaceAll("[^0-9A-Za-z]", "")));
        }
        var name = patient.addName();
        if (demo.getLastName() != null && !demo.getLastName().isBlank()) {
            name.setFamily(demo.getLastName().trim());
        }
        if (demo.getFirstName() != null && !demo.getFirstName().isBlank()) {
            name.addGiven(demo.getFirstName().trim());
        }
        if (demo.getSex() != null) {
            String sex = demo.getSex().trim().toUpperCase(Locale.ROOT);
            switch (sex) {
                case "M" -> patient.setGender(Enumerations.AdministrativeGender.MALE);
                case "F" -> patient.setGender(Enumerations.AdministrativeGender.FEMALE);
                case "O", "X" -> patient.setGender(Enumerations.AdministrativeGender.OTHER);
                default -> patient.setGender(Enumerations.AdministrativeGender.UNKNOWN);
            }
        }
        if (demo.getBirthDay() != null) {
            patient.setBirthDate(demo.getBirthDay().getTime());
        }
        return patient;
    }

    public static Practitioner toFhirPractitioner(Provider provider) {
        Practitioner p = new Practitioner();
        p.setId(provider.getProviderNo());
        Optional<String> systemOpt = ContextualLaunchService.resolvePractitionerIdentifierSystem(provider);
        if (systemOpt.isPresent() && provider.getPractitionerNo() != null) {
            p.addIdentifier(new Identifier()
                    .setSystem(systemOpt.get())
                    .setValue(provider.getPractitionerNo().trim()));
        }
        var name = p.addName();
        if (provider.getLastName() != null && !provider.getLastName().isBlank()) {
            name.setFamily(provider.getLastName().trim());
        }
        if (provider.getFirstName() != null && !provider.getFirstName().isBlank()) {
            name.addGiven(provider.getFirstName().trim());
        }
        return p;
    }

    public static PractitionerRole toFhirPractitionerRole(Provider provider) {
        PractitionerRole role = new PractitionerRole();
        role.setId("pr-" + provider.getProviderNo());
        role.setActive(true);
        role.setPractitioner(new Reference("Practitioner/" + provider.getProviderNo()));
        if (provider.getProviderType() != null && !provider.getProviderType().isBlank()) {
            role.addCode(new CodeableConcept().setText(provider.getProviderType().trim()));
        }
        return role;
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

    public static QuestionnaireResponse toFhirQuestionnaireResponse(
            EReferralQuestionnaireResponse row, EReferralRequest parent) {
        if (row.getResponseJson() != null && !row.getResponseJson().isBlank()) {
            return EReferralMessageBundleBuilder.FHIR_R4.newJsonParser()
                    .parseResource(QuestionnaireResponse.class, row.getResponseJson());
        }
        QuestionnaireResponse qr = new QuestionnaireResponse();
        qr.setId(row.getFhirQrId());
        qr.setQuestionnaire(row.getQuestionnaireUrl());
        qr.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.ENTEREDINERROR);
        if (parent != null && parent.getDemographicNo() != null && parent.getDemographicNo() > 0) {
            qr.setSubject(new Reference("Patient/" + parent.getDemographicNo()));
        }
        return qr;
    }

    public static DocumentReference toFhirDocumentReference(Document doc, int demographicNo) {
        DocumentReference dr = new DocumentReference();
        dr.setId(String.valueOf(doc.getDocumentNo()));
        dr.setStatus(Enumerations.DocumentReferenceStatus.CURRENT);
        dr.setSubject(new Reference("Patient/" + demographicNo));
        if (doc.getDoctype() != null && !doc.getDoctype().isBlank()) {
            dr.setType(new CodeableConcept().setText(doc.getDoctype()));
        }
        if (doc.getDocdesc() != null && !doc.getDocdesc().isBlank()) {
            dr.setDescription(doc.getDocdesc());
        }
        if (doc.getObservationdate() != null) {
            dr.setDate(doc.getObservationdate());
        }
        var content = dr.addContent();
        content.getAttachment().setContentType(
                doc.getContenttype() != null ? doc.getContenttype() : "application/pdf");
        if (doc.getDocfilename() != null) {
            content.getAttachment().setTitle(doc.getDocfilename());
        }
        return dr;
    }

    private static ServiceRequest.ServiceRequestStatus parseServiceRequestStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return ServiceRequest.ServiceRequestStatus.ACTIVE;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "draft" -> ServiceRequest.ServiceRequestStatus.DRAFT;
            case "on-hold", "data-correction-pending" -> ServiceRequest.ServiceRequestStatus.ONHOLD;
            case "revoked" -> ServiceRequest.ServiceRequestStatus.REVOKED;
            case "completed" -> ServiceRequest.ServiceRequestStatus.COMPLETED;
            case "entered-in-error" -> ServiceRequest.ServiceRequestStatus.ENTEREDINERROR;
            default -> ServiceRequest.ServiceRequestStatus.ACTIVE;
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
