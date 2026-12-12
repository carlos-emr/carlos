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
 */
public record ScheduledTime(LocalDate localDate, LocalTime localTime, ZoneId bookingZone) {

    public ScheduledTime {
        Objects.requireNonNull(localDate);
        Objects.requireNonNull(localTime);
        ClinicZone.requireNamed(bookingZone);
    }

    /** A gap has no valid offsets. An overlap has multiple choices for the caller to confirm. */
    public List<ZoneOffset> validOffsets() {
        return List.copyOf(bookingZone.getRules().getValidOffsets(localDate.atTime(localTime)));
    }

    /** Resolve only a unique local clock. A gap cannot be shifted to the next valid time. */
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

    /** Apply a confirmed choice for this occurrence, rechecking it against the booking zone. */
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
