/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static org.assertj.core.api.Assertions.assertThat;
import io.github.carlos_emr.carlos.commn.service.FieldNoteDateRange;
import io.github.carlos_emr.carlos.temporal.ClinicalMoment.Precision;
import io.github.carlos_emr.carlos.temporal.ClinicalMoment.Status;
import io.github.carlos_emr.carlos.temporal.TemporalObservationHistory.Observation;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TemporalObservationHistoryUnitTest {
    private static final ZoneId CLINIC = ZoneId.of("America/Toronto");

    private Observation at(int lab, Instant instant, boolean held) {
        return new Observation(lab, 1, 1, Status.RESOLVED, Precision.SECOND, Optional.of(instant), held);
    }

    @Test
    void shouldKeepTiesAndSuppressAutomaticDecisionsWhenHistoryIsIncompleteOrUncertain() {
        var first = at(1, Instant.EPOCH.minusSeconds(1), false);
        var second = at(2, Instant.EPOCH.minusSeconds(1), false);
        var unknown = new Observation(3, 1, 1, Status.MISSING, Precision.UNKNOWN, Optional.empty(), false);
        var history = new TemporalObservationHistory(List.of(unknown, second, first));
        assertThat(history.latestKnown()).containsExactly(first, second);
        assertThat(history.rows()).containsExactly(first, second, unknown);
        assertThat(history.unambiguousLatest(true)).isEmpty();
        assertThat(new TemporalObservationHistory(List.of(first, second)).unambiguousLatest(true)).isEmpty();
        assertThat(new TemporalObservationHistory(List.of(first, unknown)).unambiguousLatest(true)).isEmpty();
        assertThat(new TemporalObservationHistory(List.of(first)).unambiguousLatest(false)).isEmpty();
        assertThat(new TemporalObservationHistory(List.of(first)).unambiguousLatest(true)).contains(first);
    }

    @Test
    void shouldDisplayBothOffsetsAndApplyBothIndependentClinicDayBounds() {
        var day = FieldNoteDateRange.parse("2025-11-02", "2025-11-02", CLINIC);
        var first = at(1, Instant.parse("2025-11-02T05:30:00Z"), false);
        var second = at(2, Instant.parse("2025-11-02T06:30:00Z"), false);
        var start = at(3, day.start(), false);
        assertThat(first.display(CLINIC)).isEqualTo("2025-11-02T01:30:00-04:00");
        var fractional = new Observation(7, 1, 1, Status.RESOLVED, Precision.FRACTION_4,
                Optional.of(Instant.parse("2025-11-02T05:30:00.120Z")), false);
        assertThat(fractional.display(CLINIC)).isEqualTo("2025-11-02T01:30:00.1200-04:00");
        assertThat(second.display(CLINIC)).endsWith("-05:00");
        var history = new TemporalObservationHistory(List.of(start, first, second, at(4, day.endExclusive(), false),
                at(5, day.start(), true), new Observation(6, 1, 1, Status.GAP, Precision.SECOND, Optional.empty(), false)));
        assertThat(history.graph(day).plotted()).containsExactly(second, first, start);
        assertThat(history.graph(day).held()).isEqualTo(1);
        assertThat(history.graph(day).undated()).isEqualTo(1);
        assertThat(history.unambiguousLatest(true)).isEmpty();
    }
}
