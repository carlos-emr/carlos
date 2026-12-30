/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@Tag("prevention")
class DhirReviewDatesUnitTest {
    private static final LocalDate DAY = LocalDate.of(2026, 3, 15);

    @Test
    void shouldUseCalendarDaysAcrossDateTypes_whenCheckingTheFourteenDayBoundary() {
        for (Date message : dates(DAY)) {
            for (Date recent : dates(DAY.minusDays(14))) {
                assertThat(DhirReviewDates.isHistorical(recent, message)).isFalse();
            }
            for (Date older : dates(DAY.minusDays(15))) {
                assertThat(DhirReviewDates.isHistorical(older, message)).isTrue();
            }
        }
    }

    private static List<Date> dates(LocalDate day) {
        return List.of(Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant()),
                java.sql.Date.valueOf(day), Timestamp.valueOf(day.atTime(23, 59)));
    }

    @Test
    void shouldNeverExemptTheDoseFromCurrentRequirements_whenADateIsMissing() {
        Date given = java.sql.Date.valueOf(DAY);
        assertThat(DhirReviewDates.isHistorical(null, given)).isFalse();
        assertThat(DhirReviewDates.isHistorical(given, null)).isFalse();
    }
}
