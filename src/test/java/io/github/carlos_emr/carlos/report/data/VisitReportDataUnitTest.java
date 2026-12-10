/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pins how the visit report turns grouped visit-type rows into its six counters.
 *
 * @since 2026-12-10
 */
@Tag("unit")
@Tag("billing")
@DisplayName("VisitReportData visit counts")
class VisitReportDataUnitTest {

    @Test
    @DisplayName("should skip unusable visit types when counting visits")
    void shouldSkipUnusableVisitTypes_whenCountingVisits() {
        List<Object[]> rows = Arrays.asList(
                new Object[]{null, 3L},
                new Object[]{"", 4L},
                new Object[]{"  ", 8L},
                new Object[]{"02", 5L},
                new Object[]{"0x", 1L},
                new Object[]{"09", 2L},
                new Object[]{"0-", 6L});

        assertThat(VisitReportData.toVisitCounts(rows)).containsExactly("0", "0", "5", "0", "0", "0");
    }

    @Test
    @DisplayName("should use last digit for two character visit type")
    void shouldUseLastDigit_forTwoCharacterVisitType() {
        List<Object[]> rows = Arrays.<Object[]>asList(new Object[]{"05", 7L});

        assertThat(VisitReportData.toVisitCounts(rows)).containsExactly("0", "0", "0", "0", "0", "7");
    }
}
