/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
    void shouldDisplayOnlyEligibleTiesAndWithholdRecencyWhenANewerObservationIsHeld() {
        var first = at(1, Instant.EPOCH, false);
        var second = at(2, Instant.EPOCH, false);
        var held = at(3, Instant.EPOCH.plusSeconds(1), true);
        var older = at(4, Instant.EPOCH.minusSeconds(1), false);
        var history = new TemporalObservationHistory(List.of(older, held, second, first));
        assertThat(history.rows()).containsExactly(held, first, second, older);
        assertThat(history.latestKnown()).containsExactly(first, second);
        assertThat(new TemporalObservationHistory(List.of(held)).latestKnown()).isEmpty();
        assertThat(new TemporalObservationHistory(List.of(first, held)).unambiguousLatest(true)).isEmpty();
    }

    @Test
    void shouldRoundTripHistoricalOffsetsIncludingTheirSeconds() {
        var instant = Instant.parse("1800-01-01T12:00:00Z");
        String rendered = at(1, instant, false).display(CLINIC);
        assertThat(java.time.OffsetDateTime.parse(rendered).toInstant()).isEqualTo(instant);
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

    @Test
    void shouldPreserveFractionalScaleAndRefuseInconsistentCoordinatesOrStatus() {
        var time = Optional.of(Instant.parse("2025-06-01T12:00:00.100Z"));
        int digits = 0;
        for (var precision : List.of(Precision.FRACTION_1, Precision.FRACTION_2,
                Precision.FRACTION_3, Precision.FRACTION_4)) {
            var row = new Observation(41, 1, 1, Status.RESOLVED, precision, time, false);
            assertThat(row.display(CLINIC)).endsWith(".1" + "0".repeat(digits++) + "-04:00");
            assertThat(row.toString()).isEqualTo("Observation[RESOLVED]");
        }
        for (int[] id : List.of(new int[]{0, 1, 1}, new int[]{1, 0, 1}, new int[]{1, 1, 0})) {
            assertThatThrownBy(() -> new Observation(id[0], id[1], id[2], Status.RESOLVED,
                    Precision.SECOND, time, false)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> new Observation(1, 1, 1, Status.MISSING, Precision.UNKNOWN, time, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Observation(1, 1, 1, Status.RESOLVED, Precision.SECOND, Optional.empty(), false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Observation(1, 1, 1, Status.RESOLVED, Precision.UNKNOWN, time, false).display(CLINIC))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldHaveNoLatestForMissingClocksAndExcludeTheDayBeforeTheWindow() {
        var missing = new Observation(1, 1, 1, Status.MISSING, Precision.UNKNOWN, Optional.empty(), true);
        assertThat(missing.display(CLINIC)).isEqualTo("MISSING");
        assertThat(new TemporalObservationHistory(List.of()).latestKnown()).isEmpty();
        assertThat(new TemporalObservationHistory(List.of(missing)).latestKnown()).isEmpty();
        var range = FieldNoteDateRange.parse("2025-03-09", "2025-03-09", CLINIC);
        var history = new TemporalObservationHistory(List.of(at(2, range.start().minusNanos(1), false), missing));
        assertThat(history.graph(range).plotted()).isEmpty();
        assertThat(history.graph(range).held()).isOne();
    }
}
