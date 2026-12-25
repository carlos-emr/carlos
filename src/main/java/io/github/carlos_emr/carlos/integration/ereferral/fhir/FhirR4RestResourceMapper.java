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

import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsHealthCardAuthority;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralAppointments;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralStoredRequest;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Locale;
import java.util.Optional;
import org.hl7.fhir.r4.model.Address;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.CodeType;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.DocumentReference;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.HealthcareService;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.InstantType;
import org.hl7.fhir.r4.model.Location;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Practitioner;
import org.hl7.fhir.r4.model.PractitionerRole;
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

    /** Canonical FHIR Organization id for the local CARLOS clinic. */
    public static final String LOCAL_ORGANIZATION_ID = "org-carlos-clinic";

    /** Canonical FHIR Location id for the local CARLOS clinic. */
    public static final String LOCAL_LOCATION_ID = "loc-carlos-clinic";

    /** Canonical FHIR HealthcareService id for the local CARLOS eReferral service. */
    public static final String LOCAL_HEALTHCARE_SERVICE_ID = "hs-carlos-ereferral";

    /** Code system of the Ontario eReferral guide that tells the two workflows apart, in {@code Task.code}. */
    static final String TASK_CODE_SYSTEM = "https://ehealthontario.ca/fhir/CodeSystem/task-code";

    static final String TASK_CODE_EREFERRAL = "process-request";
    static final String TASK_CODE_ECONSULT = "process-request-consult";

    private static final String DATA_ABSENT_REASON = "http://hl7.org/fhir/StructureDefinition/data-absent-reason";

    /** Extension of the Ontario eReferral guide for the two letters printed behind the health card number. */
    private static final String HEALTH_CARD_VERSION_CODE =
            "http://ehealthontario.ca/fhir/StructureDefinition/ext-id-health-card-version-code";

    private FhirR4RestResourceMapper() {
    }

    public static Patient toFhirPatient(Demographic demo) {
        Patient patient = new Patient();
        patient.setId(String.valueOf(demo.getDemographicNo()));
        if (demo.getHin() != null && !demo.getHin().isBlank()) {
            patient.addIdentifier(toHealthNumber(demo));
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

    private static Identifier toHealthNumber(Demographic demo) {
        Identifier number = new Identifier()
                .setType(new CodeableConcept()
                        .addCoding(new Coding().setSystem("http://terminology.hl7.org/CodeSystem/v2-0203").setCode("JHN"))
                        .setText("Health card number"))
                .setValue(demo.getHin().replaceAll("[^0-9A-Za-z]", ""));
        String system = healthNumberSystem(demo.getHcType());
        number.setSystem(system);
        if (EReferralEventCode.ONTARIO_HCN_SYSTEM.equals(system)
                && demo.getVer() != null && !demo.getVer().isBlank()) {
            number.addExtension(HEALTH_CARD_VERSION_CODE, new StringType(demo.getVer().trim()));
        }
        return number;
    }

    /**
     * Names the register that issued a health card number, as the Canadian URI Registry lists it.
     * Ten digits of another province look like an Ontario number, so a card type that names no
     * province gives no system. It is never taken for Ontario.
     */
    private static String healthNumberSystem(String cardType) {
        String type = cardType == null ? "" : cardType.trim().toUpperCase(Locale.ROOT);
        // Older charts can hold "NF", the former code of Newfoundland and Labrador.
        String issuer = CdsHealthCardAuthority.normalize("NF".equals(type) ? "NL" : type);
        if (!CdsHealthCardAuthority.CANADIAN.contains(issuer)) {
            return null;
        }
        return "ON".equals(issuer)
                ? EReferralEventCode.ONTARIO_HCN_SYSTEM
                : "https://fhir.infoway-inforoute.ca/NamingSystem/ca-" + issuer.toLowerCase(Locale.ROOT)
                        + "-patient-healthcare-id";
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
        EReferralStoredRequest.read(req).request().getCategory().forEach(category -> sr.addCategory(category.copy()));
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
        task.setCode(new CodeableConcept().addCoding(new Coding()
                .setSystem(TASK_CODE_SYSTEM)
                .setCode(EReferralRequest.WORKFLOW_ECONSULT.equals(req.getWorkflowKind())
                        ? TASK_CODE_ECONSULT : TASK_CODE_EREFERRAL)));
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

    public static Organization toFhirOrganization(Clinic clinic) {
        Organization org = new Organization();
        org.setId(LOCAL_ORGANIZATION_ID);
        org.setActive(true);
        String name = (clinic != null && clinic.getClinicName() != null && !clinic.getClinicName().isBlank())
                ? clinic.getClinicName().trim()
                : "CARLOS EMR Clinic";
        org.setName(name);
        if (clinic != null) {
            Address addr = buildClinicAddress(clinic);
            if (addr != null) {
                org.addAddress(addr);
            }
        }
        return org;
    }

    public static Location toFhirLocation(Clinic clinic) {
        Location loc = new Location();
        loc.setId(LOCAL_LOCATION_ID);
        loc.setStatus(Location.LocationStatus.ACTIVE);
        String name = (clinic != null && clinic.getClinicName() != null && !clinic.getClinicName().isBlank())
                ? clinic.getClinicName().trim()
                : "CARLOS EMR Clinic";
        loc.setName(name);
        loc.setManagingOrganization(new Reference("Organization/" + LOCAL_ORGANIZATION_ID));
        if (clinic != null) {
            Address addr = buildClinicAddress(clinic);
            if (addr != null) {
                loc.setAddress(addr);
            }
        }
        return loc;
    }

    public static HealthcareService toFhirHealthcareService(Clinic clinic) {
        HealthcareService hs = new HealthcareService();
        hs.setId(LOCAL_HEALTHCARE_SERVICE_ID);
        hs.setActive(true);
        hs.setProvidedBy(new Reference("Organization/" + LOCAL_ORGANIZATION_ID));
        hs.addLocation(new Reference("Location/" + LOCAL_LOCATION_ID));
        String name = (clinic != null && clinic.getClinicName() != null && !clinic.getClinicName().isBlank())
                ? clinic.getClinicName().trim() + " eReferral Service"
                : "CARLOS EMR eReferral Service";
        hs.setName(name);
        return hs;
    }

    private static Address buildClinicAddress(Clinic clinic) {
        Address addr = new Address();
        boolean populated = false;
        if (clinic.getClinicAddress() != null && !clinic.getClinicAddress().isBlank()) {
            addr.addLine(clinic.getClinicAddress().trim());
            populated = true;
        }
        if (clinic.getClinicCity() != null && !clinic.getClinicCity().isBlank()) {
            addr.setCity(clinic.getClinicCity().trim());
            populated = true;
        }
        if (clinic.getClinicProvince() != null && !clinic.getClinicProvince().isBlank()) {
            addr.setState(clinic.getClinicProvince().trim());
            populated = true;
        }
        if (clinic.getClinicPostal() != null && !clinic.getClinicPostal().isBlank()) {
            addr.setPostalCode(clinic.getClinicPostal().trim());
            populated = true;
        }
        return populated ? addr : null;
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
