/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hl7.fhir.r4.model.Address;
import org.hl7.fhir.r4.model.Annotation;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.ContactPoint;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.HumanName;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.MessageHeader;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.StringType;

/**
 * Reads the message that waits for a clinician's decision and lists what accepting it would change: the present value
 * of the referral next to the proposed one.
 *
 * <p>Parts of a message that have no row of their own are named, so that nothing is taken over unseen.</p>
 *
 * @since 2026-12-24
 */
public final class EReferralCorrectionLoader {

    private static final Logger LOG = LogManager.getLogger(EReferralCorrectionLoader.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String OTHER_PATIENT = "ereferral.correction.otherPatient";
    private static final DateTimeFormatter DAY_AND_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z", Locale.CANADA);

    /** The parts of a message that have a row of their own, or say nothing about the patient or the request. */
    private static final Set<String> SHOWN_OR_TECHNICAL = Set.of(
            "Patient.identifier", "Patient.name", "Patient.birthDate", "Patient.gender", "Patient.telecom",
            "Patient.address", "ServiceRequest.subject", "ServiceRequest.status", "ServiceRequest.code",
            "ServiceRequest.reasonCode", "ServiceRequest.priority", "ServiceRequest.note");
    /** They differ between two messages with the same content. */
    private static final Set<String> TECHNICAL_FIELDS = Set.of("id", "meta", "text", "resourceType");

    /**
     * One value that would change. The caption is a text key, or for the question of a form the question itself.
     * A side without a value is {@code null}.
     */
    public record ChangedValue(String labelKey, String label, String current, String proposed) {

        /** Leaves the values out, so that logging this object cannot reveal them. */
        @Override
        public String toString() {
            return "ChangedValue[" + labelKey + ']';
        }
    }

    /**
     * The waiting message: when it arrived, on the clinic's clock, and what accepting it would change.
     *
     * @param received     String when it arrived
     * @param newerContent String when the present values arrived, if that was later; else {@code null}
     * @param changes      List what accepting it would change
     */
    public record WaitingCorrection(String received, String newerContent, List<ChangedValue> changes) {
    }

    private EReferralCorrectionLoader() {
    }

    /**
     * @param referral EReferralRequest the stored referral
     * @param answers  List the questionnaire responses stored with it
     * @return WaitingCorrection the message that waits, or {@code null} when none does
     */
    public static WaitingCorrection load(EReferralRequest referral, List<EReferralQuestionnaireResponse> answers) {
        LocalDateTime received = referral.getPendingCorrectionAt();
        if (received == null) {
            return null;
        }
        LocalDateTime applied = referral.getContentAppliedAt();
        Bundle current = read(referral.getPayloadJson());
        Bundle proposed = read(referral.getPendingCorrectionJson());
        List<ChangedValue> changes = new ArrayList<>();
        Map<String, String> before = describe(current, referral.getFhirServiceRequestId());
        describe(proposed, referral.getFhirServiceRequestId()).forEach((labelKey, after) -> {
            // Somebody else in a message is a warning, also when the message before it named the same person.
            if (!Objects.equals(before.get(labelKey), after) || OTHER_PATIENT.equals(labelKey) && after != null) {
                changes.add(new ChangedValue(labelKey, null, before.get(labelKey), after));
            }
        });
        String status = statusAfterAccepting(referral);
        if (!Objects.equals(referral.getStatus(), status)) {
            changes.add(new ChangedValue("ereferral.col.status", null, referral.getStatus(), status));
        }
        addChangedAnswers(changes, proposed, requestIn(proposed, referral.getFhirServiceRequestId()), answers);
        String otherParts = otherParts(current, proposed);
        if (!otherParts.isEmpty()) {
            changes.add(new ChangedValue("ereferral.correction.otherParts", null, null, otherParts));
        }
        return new WaitingCorrection(
                onTheClinicsClock(received),
                applied != null && applied.isAfter(received) ? onTheClinicsClock(applied) : null,
                List.copyOf(changes));
    }

    private static String onTheClinicsClock(LocalDateTime utc) {
        return utc.atZone(ZoneOffset.UTC).withZoneSameInstant(ZoneId.systemDefault()).format(DAY_AND_TIME);
    }

    /**
     * The status of the referral once the waiting message is accepted. Only an update reports one, and only one that
     * differs from the message before it counts: another message can have changed the status while this one waited.
     * What the performer reported is the status of the Task, which stays as it is.
     */
    static String statusAfterAccepting(EReferralRequest referral) {
        Bundle proposed = read(referral.getPendingCorrectionJson());
        boolean update = proposed.getEntryFirstRep().getResource() instanceof MessageHeader header
                && EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST.getCode().equals(header.getEventCoding().getCode());
        ServiceRequest.ServiceRequestStatus status = requestIn(proposed, referral.getFhirServiceRequestId()).getStatus();
        boolean reported = update && status != null
                && status != requestIn(read(referral.getPayloadJson()), referral.getFhirServiceRequestId()).getStatus();
        return reported ? status.toCode() : referral.getStatus();
    }

    private static Bundle read(String message) {
        if (message == null || message.isBlank()) {
            return new Bundle();
        }
        try {
            return EReferralMessageBundleBuilder.parseBundle(message);
        } catch (RuntimeException unreadable) {
            LOG.warn("Stored eReferral message cannot be read ({})", unreadable.getClass().getSimpleName());
            return new Bundle();
        }
    }

    /** Every key is present, with {@code null} for a value the message does not give. */
    private static Map<String, String> describe(Bundle message, String serviceRequestId) {
        ServiceRequest request = requestIn(message, serviceRequestId);
        Patient patient = Objects.requireNonNullElseGet(
                EReferralDirectMessagingService.patientOf(request, message), Patient::new);
        Map<String, String> values = new LinkedHashMap<>();
        values.put(OTHER_PATIENT, othersNamed(message, request, patient));
        values.put("ereferral.correction.healthCard", join(patient.getIdentifier().stream()
                .map(EReferralCorrectionLoader::number)));
        values.put("ereferral.correction.name", join(patient.getName().stream().map(EReferralCorrectionLoader::name)));
        values.put("ereferral.col.dob", patient.getBirthDateElement().getValueAsString());
        values.put("ereferral.correction.sex", patient.getGender() == null ? null : patient.getGender().toCode());
        values.put("ereferral.correction.phone", join(patient.getTelecom().stream().map(ContactPoint::getValue)));
        values.put("ereferral.correction.address",
                join(patient.getAddress().stream().map(EReferralCorrectionLoader::address)));
        values.put("ereferral.detail.requestedService", EReferralClinicalDetailLoader.label(request.getCode()));
        values.put("ereferral.detail.reason",
                join(request.getReasonCode().stream().map(EReferralClinicalDetailLoader::label)));
        values.put("ereferral.detail.priority",
                request.getPriority() == null ? null : request.getPriority().toCode());
        values.put("ereferral.detail.notes", join(request.getNote().stream().map(Annotation::getText)));
        return values;
    }

    static ServiceRequest requestIn(Bundle message, String serviceRequestId) {
        return resources(message, ServiceRequest.class)
                .filter(sr -> serviceRequestId.equals(EReferralDirectMessagingService.extractResourceId(sr)))
                .findFirst().orElseGet(ServiceRequest::new);
    }

    /**
     * Everybody a message names beside the patient of the request: another Patient in it, somebody a subject points to
     * who is not in it, and a health card number that a subject gives instead of the one of its Patient.
     */
    private static String othersNamed(Bundle message, ServiceRequest request, Patient patient) {
        List<Subject> subjects = Stream.concat(
                Stream.of(new Subject(request.getSubject(), request)),
                resources(message, QuestionnaireResponse.class).map(form -> new Subject(form.getSubject(), form))).toList();
        // A form can hold the record of its patient itself, so the entries of the message are not all.
        Stream<Patient> patients = Stream.concat(
                resources(message, Patient.class),
                subjects.stream().map(subject -> subject.findIn(message)).filter(Objects::nonNull));
        String itself = person(patient);
        return join(Stream.concat(
                patients.map(EReferralCorrectionLoader::person).filter(other -> !other.equals(itself)),
                subjects.stream().filter(subject -> saysMoreThanItsPatient(subject, message))
                        .map(subject -> subject(subject.reference()))).distinct());
    }

    /** Whom a request or a form calls its patient. The server its entry is on decides what a relative reference means. */
    private record Subject(Reference reference, Resource holder) {

        Patient findIn(Bundle message) {
            return EReferralDirectMessagingService.findPatient(reference, holder, message);
        }
    }

    private static boolean saysMoreThanItsPatient(Subject subject, Bundle message) {
        Patient inMessage = subject.findIn(message);
        if (inMessage == null) {
            return true;
        }
        String number = EReferralDirectMessagingService.normalizeHcn(EReferralDirectMessagingService.findOntarioHcn(
                new Patient().addIdentifier(subject.reference().getIdentifier())));
        return !number.isEmpty() && !number.equals(EReferralDirectMessagingService.normalizeHcn(
                EReferralDirectMessagingService.findOntarioHcn(inMessage)));
    }

    /** Name, birth date and numbers, or the id of a record that gives none of them. */
    private static String person(Patient patient) {
        String known = Stream.of(
                        patient.getName().stream().map(EReferralCorrectionLoader::name),
                        Stream.ofNullable(patient.getBirthDateElement().getValueAsString()),
                        patient.getIdentifier().stream().map(EReferralCorrectionLoader::number))
                .flatMap(parts -> parts)
                .map(EReferralClinicalDetailLoader::trimToNull).filter(Objects::nonNull)
                .collect(Collectors.joining(", "));
        String id = EReferralDirectMessagingService.extractResourceId(patient);
        return !known.isEmpty() ? known : id == null ? "Patient" : "Patient/" + id;
    }

    /** What a reference says about its patient. */
    private static String subject(Reference subject) {
        return Stream.of(subject.getDisplay(), subject.getIdentifier().getValue(), subject.getReference())
                .map(EReferralClinicalDetailLoader::trimToNull).filter(Objects::nonNull)
                .collect(Collectors.joining(", "));
    }

    private static <T> Stream<T> resources(Bundle message, Class<T> type) {
        return message.getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource).filter(type::isInstance).map(type::cast);
    }

    private static String join(Stream<String> parts) {
        String joined = parts.map(EReferralClinicalDetailLoader::trimToNull).filter(Objects::nonNull)
                .collect(Collectors.joining("\n"));
        return joined.isEmpty() ? null : joined;
    }

    /** A number with what its extensions add, such as the version code of a health card. */
    private static String number(Identifier identifier) {
        return Stream.concat(
                        Stream.of(identifier.getValue() == null ? "" : identifier.getValue()),
                        identifier.getExtension().stream().map(Extension::getValue)
                                .map(value -> value instanceof CodeableConcept concept
                                        ? EReferralClinicalDetailLoader.label(concept)
                                        : value == null ? null : value.primitiveValue()))
                .map(EReferralClinicalDetailLoader::trimToNull).filter(Objects::nonNull)
                .collect(Collectors.joining(" "));
    }

    private static String name(HumanName name) {
        String given = name.getGivenAsSingleString();
        if (!name.hasFamily()) {
            return given.isBlank() ? name.getText() : given;
        }
        return given.isBlank() ? name.getFamily() : name.getFamily() + ", " + given;
    }

    private static String address(Address address) {
        String parts = Stream.concat(
                        address.getLine().stream().map(StringType::getValue),
                        Stream.of(address.getCity(), address.getState(), address.getPostalCode(), address.getCountry()))
                .map(EReferralClinicalDetailLoader::trimToNull).filter(Objects::nonNull)
                .collect(Collectors.joining(", "));
        return parts.isEmpty() ? address.getText() : parts;
    }

    /** A form replaces the stored one with the same id and leaves the others alone, so only those are compared. */
    private static void addChangedAnswers(
            List<ChangedValue> changes, Bundle proposed, ServiceRequest request,
            List<EReferralQuestionnaireResponse> stored) {
        Map<String, String> storedById = new LinkedHashMap<>();
        for (EReferralQuestionnaireResponse form : stored) {
            storedById.put(form.getFhirQrId(), form.getResponseJson());
        }
        resources(proposed, QuestionnaireResponse.class).forEach(form -> {
            Map<String, String> before = new LinkedHashMap<>();
            Map<String, String> questions = new LinkedHashMap<>();
            String storedForm = storedById.get(EReferralDirectMessagingService.extractResourceId(form));
            if (storedForm != null) {
                readAnswers(EReferralMessageBundleBuilder.FHIR_R4.newJsonParser()
                        .parseResource(QuestionnaireResponse.class, storedForm), before, questions);
            }
            Map<String, String> after = new LinkedHashMap<>();
            readAnswers(EReferralDirectMessagingService.formToStore(form, request, proposed), after, questions);
            questions.forEach((question, text) -> {
                if (!Objects.equals(before.get(question), after.get(question))) {
                    changes.add(new ChangedValue(null, text, before.get(question), after.get(question)));
                }
            });
        });
    }

    private static void readAnswers(
            QuestionnaireResponse form, Map<String, String> answers, Map<String, String> questions) {
        for (SdcQuestionnaireService.ExtractedAnswer row : new SdcQuestionnaireService().extractAnswers(form)) {
            String text = EReferralClinicalDetailLoader.trimToNull(row.questionText());
            questions.putIfAbsent(row.linkId(), text == null ? row.linkId() : text);
            // A group that repeats gives several rows with the same link.
            String answer = join(row.answers().stream());
            if (answer != null) {
                answers.merge(row.linkId(), answer, (first, next) -> first + "\n" + next);
            }
        }
    }

    /** Names the differing parts that have no row, for example {@code ServiceRequest.occurrenceDateTime}. */
    private static String otherParts(Bundle current, Bundle proposed) {
        Map<String, List<JsonNode>> before = fields(current);
        Map<String, List<JsonNode>> after = fields(proposed);
        Set<String> names = new TreeSet<>(before.keySet());
        names.addAll(after.keySet());
        return names.stream()
                .filter(name -> !SHOWN_OR_TECHNICAL.contains(name))
                .filter(name -> !Objects.equals(before.get(name), after.get(name)))
                .collect(Collectors.joining(", "));
    }

    private static Map<String, List<JsonNode>> fields(Bundle message) {
        Map<String, List<JsonNode>> fields = new TreeMap<>();
        for (Bundle.BundleEntryComponent entry : message.getEntry()) {
            String type = entry.getResource() == null ? "MessageHeader" : entry.getResource().fhirType();
            if ("MessageHeader".equals(type) || "QuestionnaireResponse".equals(type)) {
                continue;
            }
            contentOf(entry.getResource()).properties().forEach(field ->
                    fields.computeIfAbsent(type + "." + field.getKey(), key -> new ArrayList<>())
                            .add(field.getValue()));
        }
        return fields;
    }

    /** What a resource says, without the ids and addresses that differ between two messages of the same content. */
    static ObjectNode contentOf(Resource resource) {
        ObjectNode content;
        try {
            content = (ObjectNode) JSON.readTree(EReferralMessageBundleBuilder.encode(resource));
        } catch (JsonProcessingException unreadable) {
            // The cause is left out because its text can quote the message.
            throw new IllegalStateException("eReferral message cannot be compared");
        }
        content.findParents("reference").forEach(parent -> ((ObjectNode) parent).remove("reference"));
        content.remove(TECHNICAL_FIELDS);
        content.properties().removeIf(field -> field.getValue().isEmpty() && field.getValue().isContainerNode());
        return content;
    }
}
