/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("form")
class RourkeGrowthPagesUnitTest {
    @ParameterizedTest
    @CsvSource({
            "2020-01-15, 2020-01-14, -1",
            "2020-01-15, 2020-01-15, 0",
            "2020-01-15, 2022-01-14, 0",
            "2020-01-15, 2022-01-15, 0",
            "2020-01-15, 2022-01-16, 1",
            "2020-01-15, 2039-01-14, 1",
            "2020-01-15, 2039-01-15, 1",
            "2020-01-15, 2039-01-16, -1",
            "2020-02-29, 2022-02-28, 0",
            "2020-02-29, 2022-03-01, 1",
            "2020-02-29, 2039-02-28, 1",
            "2020-02-29, 2039-03-01, -1"
    })
    void shouldSelectInclusiveCivilBirthdayPages_forDateOnlyMeasurements(String birth, String observed, int expected) {
        var pages = new RourkeGrowthPages(Date.valueOf(birth), ZoneId.of("America/Vancouver"));
        assertThat(pages.page(Date.valueOf(observed)).orElse(-1)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "America/Toronto, 2022-03-10, 2024-03-10T06:59:59Z, 0",
            "America/Toronto, 2022-03-10, 2024-03-10T07:00:00Z, 0",
            "America/Toronto, 2022-03-10, 2024-03-11T03:59:59Z, 0",
            "America/Toronto, 2022-03-10, 2024-03-11T04:00:00Z, 1",
            "America/Vancouver, 2022-11-03, 2024-11-03T08:30:00Z, 0",
            "America/Vancouver, 2022-11-03, 2024-11-03T09:30:00Z, 0",
            "America/Vancouver, 2022-11-03, 2024-11-04T07:59:59Z, 0",
            "America/Vancouver, 2022-11-03, 2024-11-04T08:00:00Z, 1"
    })
    void shouldUseClinicDayAcrossDstChanges_whenEvaluatingTimestamps(String zone, String birth, String observed, int expected) {
        var pages = new RourkeGrowthPages(Date.valueOf(birth), ZoneId.of(zone));
        assertThat(pages.page(Timestamp.from(Instant.parse(observed)))).isEqualTo(OptionalInt.of(expected));
    }

    @Test
    void shouldUseSameClinicZone_forCalendarBirthDatesAndChartTimestamps() {
        var pages = new RourkeGrowthPages(java.util.Date.from(Instant.parse("2005-11-04T02:00:00Z")),
                ZoneId.of("America/Vancouver"));
        assertThat(pages.page(java.util.Date.from(Instant.parse("2024-11-04T07:59:59Z")))).hasValue(1);
        assertThat(pages.page(java.util.Date.from(Instant.parse("2024-11-04T08:00:00Z")))).isEmpty();
        assertThatThrownBy(() -> pages.page(null)).isInstanceOf(IllegalStateException.class);
    }
}
