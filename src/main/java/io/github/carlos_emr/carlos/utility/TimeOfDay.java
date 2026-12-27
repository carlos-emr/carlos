/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import java.sql.Time;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;

/**
 * The clock time of a {@link Date}, in the form in which a {@code TIME} column stores it.
 *
 * <p>Give every value of a {@code @Temporal(TemporalType.TIME)} field, and every query parameter
 * compared with one, to {@link #of(Date)} first. Hibernate otherwise takes the clock time from the
 * milliseconds with the zone's offset of 1 January 1970, not with the offset of the value's own
 * date. 13:30 on a day in daylight saving time is then stored as 12:30, and every later save of the
 * time that the form showed takes off another hour.</p>
 *
 * @since 2026-12-24
 */
public final class TimeOfDay {

    private TimeOfDay() {
    }

    /**
     * @param moment a date and time, or a bare time of day; may be {@code null}
     * @return the time that a clock at the clinic shows at that moment, to the second, or
     *         {@code null} for {@code null}
     */
    public static Time of(Date moment) {
        // Not moment.toInstant(): java.sql.Date and java.sql.Time refuse that call.
        return moment == null ? null
                : Time.valueOf(Instant.ofEpochMilli(moment.getTime()).atZone(ZoneId.systemDefault()).toLocalTime());
    }
}
