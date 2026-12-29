/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.model;

import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.Optional;

/** Shared by the chart, measurement manager and lab batch writer for local DATETIME values. */
public final class MeasurementOffsets {
    public static final String OBSERVED_OFFSET = "carlos.obsOffset";

    private MeasurementOffsets() {
    }

    // DATETIME stores a wall clock. Only a repeated local time needs an offset to round-trip
    // the exact instant. Both values are written with the immutable reading in the same transaction.
    public static boolean isOverlap(Date date, ZoneId zone) {
        return date != null && zone.getRules().getValidOffsets(date.toInstant().atZone(zone).toLocalDateTime()).size() == 2;
    }

    /** The extension a batch writer must file with a reading when its database clock repeats an hour. */
    public static Optional<MeasurementsExt> observationOffset(Measurement reading, ZoneId databaseZone) {
        return overlapOffset(reading, reading.getDateObserved(), OBSERVED_OFFSET, databaseZone);
    }

    public static Optional<MeasurementsExt> overlapOffset(Measurement reading, Date date, String key, ZoneId zone) {
        if (reading.getId() == null || !isOverlap(date, zone)) {
            return Optional.empty();
        }
        MeasurementsExt extension = new MeasurementsExt(reading.getId());
        extension.setKeyVal(key);
        extension.setVal(date.toInstant().atZone(zone).getOffset().getId());
        return Optional.of(extension);
    }

    public static Date restoreOffset(Date date, ZoneOffset offset, ZoneId zone) {
        if (offset == null) {
            return date;
        }
        // An invalid extension must never silently shift a reading to a different wall clock.
        return Date.from(ZonedDateTime.ofStrict(date.toInstant().atZone(zone).toLocalDateTime(), offset, zone).toInstant());
    }
}
