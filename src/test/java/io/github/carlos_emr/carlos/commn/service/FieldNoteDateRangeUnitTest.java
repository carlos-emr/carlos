/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.commn.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.*;

@Tag("unit")
class FieldNoteDateRangeUnitTest {
    @ParameterizedTest
    @CsvSource({"2026-02-30,2026-03-02", "2026-03-02,2026-03-01",
            "2026-03-01junk,2026-03-02", "2026-13-01,2026-12-01",
            ",2026-03-02", "2026-03-01,"})
    void shouldRejectInvalidRanges_beforeQueryingReports(String start, String end) {
        assertThatIllegalArgumentException().isThrownBy(() -> FieldNoteDateRange.parse(start, end));
    }

    @ParameterizedTest
    @CsvSource({"2025-03-09,2025-03-09T05:00:00Z,2025-03-10T04:00:00Z",
            "2025-11-02,2025-11-02T04:00:00Z,2025-11-03T05:00:00Z"})
    void shouldBindBothMidnights_inTheSuppliedClinicZone(String day, String start, String end) {
        var range = FieldNoteDateRange.parse(day, day, ZoneId.of("America/Toronto"));
        assertThat(range.start()).isEqualTo(Instant.parse(start));
        assertThat(range.endExclusive()).isEqualTo(Instant.parse(end));
    }

    @Test
    void shouldRejectFixedOffsets_onlyForExplicitClinicRanges() {
        for (String id : new String[]{"-05:00", "GMT-05:00", "Etc/GMT+5"}) {
            var fixed = ZoneId.of(id);
            assertThatIllegalArgumentException().isThrownBy(
                    () -> FieldNoteDateRange.parse("2025-03-09", "2025-03-09", fixed));
        }
    }

    @Test
    void shouldIncludeEntireEndDay_whenRangeIsOneLeapDay() {
        var range = FieldNoteDateRange.parse("2024-02-29", "2024-02-29");
        var zone = ZoneId.systemDefault();
        assertThat(range.startDate().toInstant()).isEqualTo(LocalDate.of(2024, 2, 29).atStartOfDay(zone).toInstant());
        assertThat(range.endExclusiveDate().toInstant()).isEqualTo(LocalDate.of(2024, 3, 1).atStartOfDay(zone).toInstant());
    }
}
