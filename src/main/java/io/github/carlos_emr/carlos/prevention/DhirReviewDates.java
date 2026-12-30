/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;

/** Date rules for Ontario's immunization review. */
public final class DhirReviewDates {

    private DhirReviewDates() {
    }

    /** Current doses include the fourteenth calendar day before the message. */
    public static boolean isHistorical(Date administered, Date messageTime) {
        if (administered == null || messageTime == null) return false;
        ZoneId zone = ZoneId.systemDefault();
        return ChronoUnit.DAYS.between(localDate(administered, zone), localDate(messageTime, zone)) > 14;
    }

    private static LocalDate localDate(Date date, ZoneId zone) {
        // JDBC dates have epoch milliseconds but do not implement Date.toInstant().
        return Instant.ofEpochMilli(date.getTime()).atZone(zone).toLocalDate();
    }
}
