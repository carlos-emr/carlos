/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.hl7.fhir.r4.model.Address;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Location;
import org.hl7.fhir.r4.model.Practitioner;
import org.hl7.fhir.r4.model.PractitionerRole;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.StringType;

/**
 * The appointments a partner reported for a referral, in the form kept in {@code ereferral_request.appointments_json}.
 *
 * @since 2026-12-24
 */
public final class EReferralAppointments {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<Entry>> ENTRIES = new TypeReference<>() { };

    private static final DateTimeFormatter DAY_AND_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CANADA);
    private static final DateTimeFormatter TIME_IN_ZONE = DateTimeFormatter.ofPattern("HH:mm z", Locale.CANADA);
    private static final DateTimeFormatter DAY_AND_TIME_IN_ZONE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z", Locale.CANADA);

    /**
     * One appointment as the partner last reported it. {@code start}, {@code end} and {@code reportedAt}, the time of
     * the message, are UTC instants.
     */
    public record Entry(
            String id,
            String status,
            String start,
            String end,
            String description,
            String place,
            String instructions,
            String comment,
            String reportedAt) {

        /** @return String the time on the clinic's clock, or {@code null} when the partner gave none */
        public String when() {
            if (start == null) {
                return null;
            }
            ZonedDateTime from = Instant.parse(start).atZone(ZoneId.systemDefault());
            if (end == null) {
                return from.format(DAY_AND_TIME_IN_ZONE);
            }
            ZonedDateTime to = Instant.parse(end).atZone(ZoneId.systemDefault());
            boolean sameDay = from.toLocalDate().equals(to.toLocalDate());
            return from.format(DAY_AND_TIME) + " - " + to.format(sameDay ? TIME_IN_ZONE : DAY_AND_TIME_IN_ZONE);
        }

        private Entry withReportedAt(String time) {
            return new Entry(id, status, start, end, description, place, instructions, comment, time);
        }

        private boolean isReportedAfter(Instant time) {
            return reportedAt != null && Instant.parse(reportedAt).isAfter(time);
        }

        /** Leaves the texts out, so that logging this object cannot reveal them. */
        @Override
        public String toString() {
            return "Entry[status=" + status + ']';
        }
    }

    private EReferralAppointments() {
    }

    /**
     * @param stored String the content of the column, or {@code null}
     * @return List the appointments in the order in which they take place
     */
    public static List<Entry> read(String stored) {
        if (stored == null) {
            return List.of();
        }
        try {
            return JSON.readValue(stored, ENTRIES).stream()
                    .sorted(Comparator.comparing(Entry::start, Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList();
        } catch (JsonProcessingException unreadable) {
            // The cause is left out because its text can quote the stored content.
            throw new IllegalStateException("Stored eReferral appointments cannot be read");
        }
    }

    /** Whether a message says something else about an appointment that is stored already. */
    static boolean changesAny(String stored, List<Entry> reported) {
        List<Entry> known = read(stored);
        return reported.stream().anyMatch(entry -> known.stream()
                .anyMatch(last -> last.id().equals(entry.id()) && !last.equals(entry.withReportedAt(last.reportedAt()))));
    }

    /** Whether a newer report of the same appointment is stored. */
    static boolean isOvertaken(String stored, Entry reported) {
        return reported.reportedAt() != null && read(stored).stream().anyMatch(last ->
                last.id().equals(reported.id()) && last.isReportedAfter(Instant.parse(reported.reportedAt())));
    }

    /** Whether any stored appointment comes from a message newer than the given UTC time. */
    static boolean holdsNewerThan(String stored, LocalDateTime time) {
        return time != null && read(stored).stream()
                .anyMatch(last -> last.isReportedAfter(time.toInstant(ZoneOffset.UTC)));
    }

    /** Adds what a message reports to the stored content, in place of the earlier report of the same appointment. */
    static String merge(String stored, List<Entry> reported) {
        Map<String, Entry> newest = new LinkedHashMap<>();
        // A report without a time does not make the appointment open to older ones again.
        Stream.of(read(stored), reported).flatMap(Collection::stream).forEach(entry -> newest.merge(entry.id(), entry,
                (last, next) -> next.reportedAt() == null ? next.withReportedAt(last.reportedAt()) : next));
        try {
            return JSON.writeValueAsString(newest.values());
        } catch (JsonProcessingException unwritable) {
            throw new IllegalStateException("eReferral appointments cannot be stored");
        }
    }

    static Entry describe(Appointment appointment, Bundle message, LocalDateTime reportedAt) {
        String description = EReferralClinicalDetailLoader.trimToNull(appointment.getDescription());
        return new Entry(
                EReferralDirectMessagingService.extractResourceId(appointment),
                appointment.getStatus().toCode(),
                toInstant(appointment.getStart()),
                toInstant(appointment.getEnd()),
                description != null
                        ? description : EReferralClinicalDetailLoader.label(appointment.getAppointmentType()),
                findPlace(appointment, message),
                EReferralClinicalDetailLoader.trimToNull(appointment.getPatientInstruction()),
                EReferralClinicalDetailLoader.trimToNull(appointment.getComment()),
                reportedAt == null ? null : reportedAt.toInstant(ZoneOffset.UTC).toString());
    }

    private static String toInstant(Date time) {
        return time == null ? null : time.toInstant().toString();
    }

    /**
     * An appointment has no field for its place: a participating Location gives it. Without one, as in the samples of
     * the Ontario guide, only the offices of the participating practitioners are known. Each is followed by the name
     * of its practitioner, because it is not certain that the patient is seen there, and the offices of the referring
     * practitioner and of those who are only kept informed are left out.
     */
    private static String findPlace(Appointment appointment, Bundle message) {
        List<PractitionerRole> referrers = appointment.getBasedOn().stream()
                .flatMap(basis -> findAll(basis, message, ServiceRequest.class).stream())
                .flatMap(referral -> findAll(referral.getRequester(), message, PractitionerRole.class).stream())
                .toList();
        Set<String> places = new LinkedHashSet<>();
        Set<String> offices = new LinkedHashSet<>();
        for (Appointment.AppointmentParticipantComponent participant : appointment.getParticipant()) {
            Reference actor = participant.getActor();
            PractitionerRole role = findOnly(actor, message, PractitionerRole.class);
            if ("Location".equals(actor.getType())
                    || "Location".equals(actor.getReferenceElement().getResourceType())
                    || !findAll(actor, message, Location.class).isEmpty()) {
                places.add(describePlace(actor, message));
            } else if (role != null && !referrers.contains(role)
                    && participant.getRequired() != Appointment.ParticipantRequired.INFORMATIONONLY) {
                offices.addAll(describeOffices(role, actor.getDisplay(), message));
            }
        }
        places.remove(null);
        Set<String> found = places.isEmpty() ? offices : places;
        return found.isEmpty() ? null : String.join("; ", found);
    }

    private static List<String> describeOffices(PractitionerRole role, String display, Bundle message) {
        Practitioner person = findOnly(role.getPractitioner(), message, Practitioner.class);
        String name = Stream.of(
                        display,
                        role.getPractitioner().getDisplay(),
                        person == null ? null : person.getNameFirstRep().getNameAsSingleString())
                .map(EReferralClinicalDetailLoader::trimToNull).filter(Objects::nonNull).findFirst().orElse(null);
        return role.getLocation().stream()
                .map(location -> describePlace(location, message))
                .filter(Objects::nonNull)
                .map(office -> name == null ? office : office + " (" + name + ")")
                .toList();
    }

    private static String describePlace(Reference reference, Bundle message) {
        List<String> parts = new ArrayList<>();
        Location location = findOnly(reference, message, Location.class);
        if (location != null) {
            Address address = location.getAddress();
            List<String> street = address.getLine().stream().map(StringType::getValue)
                    .map(EReferralClinicalDetailLoader::trimToNull).filter(Objects::nonNull).toList();
            parts.add(location.getName());
            if (street.isEmpty() && EReferralClinicalDetailLoader.trimToNull(address.getText()) != null) {
                // The text is the whole address. Partners also send it with a separate city but no separate street.
                parts.add(address.getText());
            } else {
                parts.addAll(street);
                parts.add(address.getCity());
                parts.add(address.getState());
                parts.add(address.getPostalCode());
            }
        }
        String text = String.join(", ", parts.stream()
                .map(EReferralClinicalDetailLoader::trimToNull).filter(Objects::nonNull).toList());
        return text.isEmpty() ? EReferralClinicalDetailLoader.trimToNull(reference.getDisplay()) : text;
    }

    /** Returns nothing when several resources answer to the reference: a guess could name the wrong office. */
    private static <T extends Resource> T findOnly(Reference reference, Bundle message, Class<T> type) {
        List<T> found = findAll(reference, message, type);
        return found.size() == 1 ? found.get(0) : null;
    }

    /** Looks for the full address first and then for the bare id, which partners also use. */
    private static <T extends Resource> List<T> findAll(Reference reference, Bundle message, Class<T> type) {
        List<Bundle.BundleEntryComponent> entries = message.getEntry().stream()
                .filter(entry -> type.isInstance(entry.getResource())).toList();
        String address = reference.getReference();
        List<T> found = entries.stream()
                .filter(entry -> address != null && address.equals(entry.getFullUrl()))
                .map(entry -> type.cast(entry.getResource())).toList();
        if (!found.isEmpty()) {
            return found;
        }
        // A patient and an office can have the same number, so a type that is named has to agree.
        String namedType = reference.getReferenceElement().getResourceType();
        String id = EReferralDirectMessagingService.extractIdPart(reference.getReferenceElement());
        if (id != null && (namedType == null || namedType.equals(type.getSimpleName()))) {
            found = entries.stream().map(entry -> type.cast(entry.getResource()))
                    .filter(resource -> id.equals(EReferralDirectMessagingService.extractResourceId(resource)))
                    .toList();
        }
        return found.isEmpty() && type.isInstance(reference.getResource())
                ? List.of(type.cast(reference.getResource())) : found;
    }
}
