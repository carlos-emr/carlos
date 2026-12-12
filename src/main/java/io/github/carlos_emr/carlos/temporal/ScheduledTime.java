/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Objects;

/**
 * A booked local clock in its named zone. Resolve each recurrence on its own
 * calendar day so an offset change cannot silently move the appointment.
 * @param localDate booked calendar day
 * @param localTime wall time on that day
 * @param bookingZone named zone in which the appointment was made
 */
public record ScheduledTime(LocalDate localDate, LocalTime localTime, ZoneId bookingZone) {

    /**
     * Keep the booked clock intact until the caller resolves this occurrence.
     * @param localDate booked calendar day
     * @param localTime wall time on that day
     * @param bookingZone named zone in which the appointment was made
     * @throws NullPointerException if any component is null
     * @throws IllegalArgumentException if the zone ID is absent from the named zone database
     */
    public ScheduledTime {
        Objects.requireNonNull(localDate);
        Objects.requireNonNull(localTime);
        ClinicZone.requireNamed(bookingZone);
    }

    /** {@return an immutable list of valid offsets, empty in a gap and multiple in an overlap} */
    public List<ZoneOffset> validOffsets() {
        return List.copyOf(bookingZone.getRules().getValidOffsets(localDate.atTime(localTime)));
    }

    /**
     * Resolve a booking only when a single offset fits the local clock.
     * @return the unique occurrence at the booked local time
     * @throws DateTimeException when the local time falls in a gap or an overlap
     */
    public ZonedDateTime resolve() {
        var offsets = validOffsets();
        if (offsets.isEmpty()) {
            throw new DateTimeException("Scheduled time falls in a gap");
        }
        if (offsets.size() != 1) {
            throw new DateTimeException("Scheduled time needs a confirmed offset");
        }
        return ZonedDateTime.ofStrict(localDate.atTime(localTime), offsets.getFirst(), bookingZone);
    }

    /**
     * Recheck the chosen offset against the zone rules for this occurrence.
     * @param confirmedOffset offset chosen for this occurrence
     * @return the occurrence at the confirmed offset in the booking zone
     * @throws NullPointerException if the offset is null
     * @throws DateTimeException if the offset is invalid for this clock in the booking zone
     */
    public ZonedDateTime resolve(ZoneOffset confirmedOffset) {
        Objects.requireNonNull(confirmedOffset);
        LocalDateTime clock = localDate.atTime(localTime);
        if (!bookingZone.getRules().isValidOffset(clock, confirmedOffset)) {
            throw new DateTimeException("Confirmed offset is invalid for this scheduled time");
        }
        return ZonedDateTime.ofStrict(clock, confirmedOffset, bookingZone);
    }

    @Override
    public String toString() {
        return "ScheduledTime[protected]";
    }
}
