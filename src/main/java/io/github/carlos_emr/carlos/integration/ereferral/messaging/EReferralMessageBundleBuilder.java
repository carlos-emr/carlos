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
package io.github.carlos_emr.carlos.integration.ereferral.messaging;

import ca.uhn.fhir.context.FhirContext;
import io.github.carlos_emr.carlos.integration.fhir.utils.FhirJsonCompatibility;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.IdType;
import org.hl7.fhir.r4.model.MessageHeader;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.PractitionerRole;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.Task;

/**
 * Clean-room FHIR R4 {@code Bundle (type=MESSAGE)} builder and JSON codec for all four Ontario
 * eReferral–eConsult {@code MessageDefinition} families and all 10+ {@code MessageHeader.eventCoding}
 * events.
 *
 * <p>Serializes exclusively through {@link FhirJsonCompatibility#encode(FhirContext, IBaseResource)}
 * on the locked HAPI FHIR R4 {@code 8.12.1} context.</p>
 *
 * @since 2026-12-21
 */
public final class EReferralMessageBundleBuilder {

    /** Shared thread-safe HAPI FHIR R4 context. */
    public static final FhirContext FHIR_R4 = FhirContext.forR4();

    private static final String TASK_PROFILE =
            "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-eReferral-profile-Task";

    private static final String UUID_ADDRESS = "urn:uuid:";

    /** The people, organizations and places a referral names. */
    private static final Set<String> SENT_WITH_REFERRAL = Set.of(
            "Patient", "PractitionerRole", "Practitioner", "Organization", "Location", "HealthcareService");

    private EReferralMessageBundleBuilder() {
    }

    /**
     * Encodes any FHIR R4 resource to canonical JSON via {@link FhirJsonCompatibility}.
     *
     * @param resource IBaseResource FHIR R4 resource
     * @return String FHIR R4 JSON payload
     */
    public static String encode(IBaseResource resource) {
        return FhirJsonCompatibility.encode(FHIR_R4, Objects.requireNonNull(resource, "resource"));
    }

    /**
     * Parses a FHIR R4 {@code Bundle} from JSON.
     *
     * @param json String raw FHIR JSON
     * @return Bundle parsed HAPI FHIR R4 bundle
     */
    public static Bundle parseBundle(String json) {
        return FHIR_R4.newJsonParser().parseResource(Bundle.class, json);
    }

    /**
     * Builds a ServiceRequest family message bundle ({@code add-service-request},
     * {@code notify-update-service-request}, {@code notify-data-correction},
     * {@code revoke-service-request}, {@code notify-add-service-record},
     * {@code notify-update-service-record}).
     */
    public static Bundle buildServiceRequestBundle(
            EReferralEventCode eventCode,
            String messageHeaderId,
            String sourceEndpoint,
            String destinationEndpoint,
            ServiceRequest serviceRequest,
            Patient patient,
            List<Resource> supportingResources) {
        requireFamily(eventCode, EReferralEventCode.BundleFamily.SERVICE_REQUEST);
        Objects.requireNonNull(serviceRequest, "serviceRequest");
        ensureId(serviceRequest, "sr");
        String srRef = "ServiceRequest/" + serviceRequest.getIdElement().getIdPart();

        Bundle bundle = newBundle(eventCode, messageHeaderId, sourceEndpoint, destinationEndpoint, srRef, null);
        bundle.addEntry().setFullUrl(fullUrl(serviceRequest)).setResource(serviceRequest);
        if (patient != null) {
            ensureId(patient, "pat");
            bundle.addEntry().setFullUrl(fullUrl(patient)).setResource(patient);
        }
        if (supportingResources != null) {
            for (Resource extra : supportingResources) {
                if (extra != null) {
                    ensureId(extra, "res");
                    bundle.addEntry().setFullUrl(fullUrl(extra)).setResource(extra);
                }
            }
        }
        return bundle;
    }

    /**
     * Builds a Task family message bundle ({@code notify-add-process-request} or
     * {@code notify-update-process-request}), optionally responding to an inbound
     * {@code MessageHeader.id} and optionally setting the {@code need-to-be-seen} extension.
     */
    public static Bundle buildTaskBundle(
            EReferralEventCode eventCode,
            String messageHeaderId,
            String inResponseToMessageHeaderId,
            String sourceEndpoint,
            String destinationEndpoint,
            String fhirServiceRequestId,
            Task.TaskStatus taskStatus,
            String workflowKind,
            String statusReasonText,
            boolean needToBeSeen) {
        return buildTaskBundle(
                eventCode, messageHeaderId, inResponseToMessageHeaderId, sourceEndpoint, destinationEndpoint,
                fhirServiceRequestId, taskStatus, workflowKind, statusReasonText,
                needToBeSeen ? EReferralEventCode.NEED_TO_BE_SEEN_EXTENSION_URL : null);
    }

    /**
     * Same as above for a reply to a partner: the guide versions publish the need-to-be-seen extension under different
     * addresses, and the partner only recognises its own.
     *
     * @param needToBeSeenExtensionUrl String address to state "needs to be seen" under, or {@code null} to say nothing
     */
    public static Bundle buildTaskBundle(
            EReferralEventCode eventCode,
            String messageHeaderId,
            String inResponseToMessageHeaderId,
            String sourceEndpoint,
            String destinationEndpoint,
            String fhirServiceRequestId,
            Task.TaskStatus taskStatus,
            String workflowKind,
            String statusReasonText,
            String needToBeSeenExtensionUrl) {
        requireFamily(eventCode, EReferralEventCode.BundleFamily.TASK);
        Task task = new Task();
        task.setId("task-" + UUID.randomUUID());
        task.getMeta().addProfile(TASK_PROFILE);
        task.setStatus(taskStatus != null ? taskStatus : Task.TaskStatus.RECEIVED);
        // Fixed to this in guide 1.0.0 and left open in the earlier versions.
        task.setIntent(Task.TaskIntent.PROPOSAL);
        boolean econsult = "ECONSULT".equals(workflowKind);
        // The versions of the guide give the codes different displays, so the name for people to read is the text.
        task.setCode(new CodeableConcept()
                .addCoding(new Coding()
                        .setSystem(EReferralEventCode.TASK_CODE_SYSTEM)
                        .setCode(econsult
                                ? EReferralEventCode.TASK_CODE_ECONSULT : EReferralEventCode.TASK_CODE_EREFERRAL))
                .setText(econsult ? "eConsult" : "eReferral"));
        if (fhirServiceRequestId != null && !fhirServiceRequestId.isBlank()) {
            // The guide has the referral in basedOn; receivers such as CARLOS itself also look for it in focus.
            String referral = "ServiceRequest/" + fhirServiceRequestId;
            task.addBasedOn(new Reference(referral)).setFocus(new Reference(referral));
        }
        if (statusReasonText != null && !statusReasonText.isBlank()) {
            task.setStatusReason(new CodeableConcept().setText(statusReasonText));
        }
        if (needToBeSeenExtensionUrl != null) {
            task.addExtension(new Extension(needToBeSeenExtensionUrl, new BooleanType(true)));
        }
        task.setAuthoredOn(new Date());

        Bundle bundle = newBundle(
                eventCode, messageHeaderId, sourceEndpoint, destinationEndpoint,
                fullUrl(task), inResponseToMessageHeaderId);
        bundle.addEntry().setFullUrl(fullUrl(task)).setResource(task);
        return bundle;
    }

    /**
     * Adds to a Task message the referral it is about, with the patient and the people and places the referral names, as
     * the guide's Task bundle has them. Other entries, for example form answers and files, stay out.
     *
     * <p>The referral itself is sent as it was received, with its notes and with what is contained in it. So pass only
     * a message of the partner this one goes to.</p>
     *
     * <p>In the result every reference leads to an entry of the message or to an address outside it. A {@code urn:}
     * reference to something that is not sent is removed, because nobody could follow it.</p>
     *
     * @param taskMessage     Bundle built by {@code buildTaskBundle}
     * @param referral        ServiceRequest the referral, an entry of {@code referralMessage}
     * @param referralMessage Bundle the message the referral came in; its resources are changed, so pass a copy
     */
    public static void addReferral(Bundle taskMessage, ServiceRequest referral, Bundle referralMessage) {
        List<Bundle.BundleEntryComponent> sent = new ArrayList<>();
        referralMessage.getEntry().stream().filter(entry -> entry.getResource() == referral).forEach(sent::add);
        // The list grows while it is read: a role brings its person and organization.
        for (int i = 0; i < sent.size(); i++) {
            for (Reference reference : referencesIn(sent.get(i).getResource())) {
                Bundle.BundleEntryComponent named = findEntry(referralMessage, reference);
                if (named != null && SENT_WITH_REFERRAL.contains(named.getResource().fhirType())
                        && !sent.contains(named)) {
                    sent.add(named);
                }
            }
        }
        for (Bundle.BundleEntryComponent entry : sent) {
            if (!entry.hasFullUrl()) {
                entry.setFullUrl(fullUrl(entry.getResource()));
            }
        }
        for (Bundle.BundleEntryComponent entry : sent) {
            for (Reference reference : referencesIn(entry.getResource())) {
                Bundle.BundleEntryComponent named = findEntry(referralMessage, reference);
                if (sent.contains(named)) {
                    pointTo(reference, named.getFullUrl());
                } else if (reference.hasReference() && reference.getReference().trim().startsWith("urn:")) {
                    pointTo(reference, null);
                }
            }
            if (entry.getResource() == referral) {
                taskMessage.getEntry().stream().map(Bundle.BundleEntryComponent::getResource)
                        .filter(Task.class::isInstance).map(Task.class::cast)
                        .forEach(task -> {
                            pointTo(task.getBasedOnFirstRep(), entry.getFullUrl());
                            pointTo(task.getFocus(), entry.getFullUrl());
                        });
            }
        }
        sent.forEach(entry -> taskMessage.addEntry().setFullUrl(entry.getFullUrl()).setResource(entry.getResource()));
    }

    private static List<Reference> referencesIn(Resource resource) {
        return FHIR_R4.newTerser().getAllPopulatedChildElementsOfType(resource, Reference.class);
    }

    /** @param address String the new address, or null to keep only what else the reference says, for example a name */
    private static void pointTo(Reference reference, String address) {
        // The library writes the address of a resource it linked while reading, so that link has to go first.
        reference.setResource(null);
        reference.setReference(address);
    }

    /** The entry a reference leads to, or null. As in the guide, a UUID may be in either case. */
    private static Bundle.BundleEntryComponent findEntry(Bundle message, Reference reference) {
        if (!reference.hasReference()) {
            return null;
        }
        String address = reference.getReference().trim();
        for (Bundle.BundleEntryComponent entry : message.getEntry()) {
            if (entry.hasResource() && address.equalsIgnoreCase(entry.getFullUrl())) {
                return entry;
            }
        }
        // Some senders name the id of the resource instead, as Type/id or, in the samples of guide 1.0.0, as a UUID.
        boolean uuid = address.regionMatches(true, 0, UUID_ADDRESS, 0, UUID_ADDRESS.length());
        IdType id = new IdType(uuid ? address.substring(UUID_ADDRESS.length()) : address);
        if (!id.hasIdPart() || !uuid && (id.isAbsolute() || !id.hasResourceType())) {
            return null;
        }
        for (Bundle.BundleEntryComponent entry : message.getEntry()) {
            if (entry.hasResource() && id.getIdPart().equalsIgnoreCase(entry.getResource().getIdElement().getIdPart())
                    && (uuid ? SENT_WITH_REFERRAL.contains(entry.getResource().fhirType())
                            : id.getResourceType().equals(entry.getResource().fhirType()))) {
                return entry;
            }
        }
        return null;
    }

    /**
     * Builds an Appointment family message bundle ({@code notify-add-appointment}).
     */
    public static Bundle buildAppointmentBundle(
            String messageHeaderId,
            String sourceEndpoint,
            String destinationEndpoint,
            String fhirServiceRequestId,
            Appointment appointment) {
        Objects.requireNonNull(appointment, "appointment");
        ensureId(appointment, "appt");
        if (fhirServiceRequestId != null && !fhirServiceRequestId.isBlank() && appointment.getBasedOn().isEmpty()) {
            appointment.addBasedOn(new Reference("ServiceRequest/" + fhirServiceRequestId));
        }
        String apptRef = "Appointment/" + appointment.getIdElement().getIdPart();
        Bundle bundle = newBundle(
                EReferralEventCode.NOTIFY_ADD_APPOINTMENT, messageHeaderId,
                sourceEndpoint, destinationEndpoint, apptRef, null);
        bundle.addEntry().setFullUrl(fullUrl(appointment)).setResource(appointment);
        return bundle;
    }

    /**
     * Builds a Communication family message bundle ({@code send-communication-from-requester} or
     * {@code send-communication-from-provider}).
     */
    public static Bundle buildCommunicationBundle(
            EReferralEventCode eventCode,
            String messageHeaderId,
            String sourceEndpoint,
            String destinationEndpoint,
            String fhirServiceRequestId,
            Communication communication,
            PractitionerRole senderRoleResource) {
        requireFamily(eventCode, EReferralEventCode.BundleFamily.COMMUNICATION);
        Objects.requireNonNull(communication, "communication");
        ensureId(communication, "comm");
        if (fhirServiceRequestId != null && !fhirServiceRequestId.isBlank() && communication.getBasedOn().isEmpty()) {
            communication.addBasedOn(new Reference("ServiceRequest/" + fhirServiceRequestId));
        }
        if (senderRoleResource != null) {
            ensureId(senderRoleResource, "pr");
            if (!communication.hasSender()) {
                communication.setSender(new Reference("PractitionerRole/" + senderRoleResource.getIdElement().getIdPart()));
            }
        }
        String commRef = "Communication/" + communication.getIdElement().getIdPart();
        Bundle bundle = newBundle(
                eventCode, messageHeaderId, sourceEndpoint, destinationEndpoint, commRef, null);
        bundle.addEntry().setFullUrl(fullUrl(communication)).setResource(communication);
        if (senderRoleResource != null) {
            bundle.addEntry().setFullUrl(fullUrl(senderRoleResource)).setResource(senderRoleResource);
        }
        return bundle;
    }

    /**
     * Builds a strictly PHI-free FHIR R4 {@code OperationOutcome} carrying fixed diagnostic code
     * and correlation ID.
     */
    public static OperationOutcome buildOperationOutcome(
            OperationOutcome.IssueSeverity severity,
            String issueCode,
            String safeDiagnostics,
            String correlationId) {
        OperationOutcome outcome = new OperationOutcome();
        OperationOutcome.OperationOutcomeIssueComponent issue = outcome.addIssue();
        issue.setSeverity(severity != null ? severity : OperationOutcome.IssueSeverity.ERROR);
        OperationOutcome.IssueType parsedType;
        try {
            parsedType = OperationOutcome.IssueType.fromCode(issueCode);
        } catch (RuntimeException ignored) {
            parsedType = OperationOutcome.IssueType.PROCESSING;
        }
        issue.setCode(parsedType);
        String diag = (safeDiagnostics == null || safeDiagnostics.isBlank()) ? "Request rejected" : safeDiagnostics;
        if (correlationId != null && !correlationId.isBlank()) {
            diag = diag + " [correlationId=" + correlationId + "]";
        }
        issue.setDiagnostics(diag);
        return outcome;
    }

    private static Bundle newBundle(
            EReferralEventCode eventCode,
            String messageHeaderId,
            String sourceEndpoint,
            String destinationEndpoint,
            String focusReference,
            String inResponseToMessageHeaderId) {
        Bundle bundle = new Bundle();
        bundle.setId("msg-" + UUID.randomUUID());
        bundle.setType(Bundle.BundleType.MESSAGE);
        bundle.setTimestamp(new Date());

        MessageHeader header = new MessageHeader();
        String mhId = (messageHeaderId != null && !messageHeaderId.isBlank())
                ? messageHeaderId.trim()
                : "mh-" + UUID.randomUUID();
        header.setId(mhId);
        header.setEvent(new Coding(
                EReferralEventCode.EVENT_CODE_SYSTEM,
                eventCode.getCode(),
                eventCode.getDisplay()));
        header.getSource().setEndpoint(sourceEndpoint != null ? sourceEndpoint : "https://carlos.local/fhir/r4");
        if (destinationEndpoint != null && !destinationEndpoint.isBlank()) {
            header.addDestination().setEndpoint(destinationEndpoint);
        }
        if (focusReference != null && !focusReference.isBlank()) {
            header.addFocus(new Reference(focusReference));
        }
        if (inResponseToMessageHeaderId != null && !inResponseToMessageHeaderId.isBlank()) {
            MessageHeader.MessageHeaderResponseComponent resp = new MessageHeader.MessageHeaderResponseComponent();
            resp.setIdentifier(inResponseToMessageHeaderId);
            resp.setCode(MessageHeader.ResponseType.OK);
            header.setResponse(resp);
        }
        bundle.addEntry().setFullUrl(toUrnUuid("MessageHeader", mhId)).setResource(header);
        return bundle;
    }

    private static void requireFamily(EReferralEventCode eventCode, EReferralEventCode.BundleFamily expected) {
        Objects.requireNonNull(eventCode, "eventCode");
        if (eventCode.getBundleFamily() != expected) {
            throw new IllegalArgumentException(
                    "Event " + eventCode.getCode() + " does not belong to bundle family " + expected);
        }
    }

    private static void ensureId(Resource resource, String prefix) {
        if (resource.getIdElement() == null || resource.getIdElement().isEmpty()) {
            resource.setId(prefix + "-" + UUID.randomUUID());
        }
    }

    private static String fullUrl(Resource resource) {
        return toUrnUuid(resource.fhirType(), resource.getIdElement().getIdPart());
    }

    private static String toUrnUuid(String resourceType, String rawId) {
        String id = rawId != null ? rawId.trim() : "";
        if (!id.isEmpty()) {
            try {
                return UUID_ADDRESS + UUID.fromString(id);
            } catch (IllegalArgumentException ignored) {
                // Non-UUID resource id: derive deterministic RFC 4122 UUID v3.
            }
        }
        String seed = (resourceType != null ? resourceType : "Resource") + "/" + (id.isEmpty() ? UUID.randomUUID() : id);
        return UUID_ADDRESS + UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }
}
