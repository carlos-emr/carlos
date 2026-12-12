/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import io.github.carlos_emr.carlos.commn.service.FieldNoteDateRange;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Read model for an already authorized population. A page or date-filtered
 * subset can be displayed, but cannot establish recency for the chart.
 */
public final class TemporalObservationHistory {
    public record Observation(int lab, int order, int observation, ClinicalMoment.Status status,
                              ClinicalMoment.Precision precision, Optional<Instant> instant, boolean held) {
        public Observation {
            Objects.requireNonNull(status);
            Objects.requireNonNull(precision);
            if (lab <= 0 || order <= 0 || observation <= 0
                    || (status == ClinicalMoment.Status.RESOLVED) != instant.isPresent()) {
                throw new IllegalArgumentException("Inconsistent observation");
            }
        }

        public String display(ZoneId clinic) {
            if (instant.isEmpty()) return status.name();
            int digits = switch (precision) {
                case SECOND -> 0;
                case FRACTION_1 -> 1;
                case FRACTION_2 -> 2;
                case FRACTION_3 -> 3;
                case FRACTION_4 -> 4;
                default -> throw new IllegalStateException("Resolved observation requires at least seconds");
            };
            var format = new java.time.format.DateTimeFormatterBuilder().appendPattern("uuuu-MM-dd'T'HH:mm:ss");
            if (digits > 0) format.appendFraction(java.time.temporal.ChronoField.NANO_OF_SECOND, digits, digits, true);
            return format.appendOffset("+HH:MM:ss", "+00:00").toFormatter(java.util.Locale.ROOT)
                    .format(instant.orElseThrow().atZone(clinic));
        }

        @Override public String toString() { return "Observation[" + status + "]"; }
    }

    public record Graph(List<Observation> plotted, int undated, int held) {
        public Graph { plotted = List.copyOf(plotted); }
    }

    private static final Comparator<Observation> ORDER = Comparator
            .comparing((Observation row) -> row.instant().orElse(null), Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparingInt(Observation::lab).thenComparingInt(Observation::order)
            .thenComparingInt(Observation::observation);
    private final List<Observation> history;

    public TemporalObservationHistory(List<Observation> history) {
        this.history = history.stream().sorted(ORDER).toList();
    }

    public List<Observation> rows() { return history; }

    /** Display ties together. Stable identifiers are never evidence of clinical priority. */
    public List<Observation> latestKnown() {
        var latest = new java.util.ArrayList<Observation>();
        for (var row : history) {
            if (row.held()) continue;
            if (row.instant().isEmpty()) break;
            if (!latest.isEmpty() && !latest.getFirst().instant().equals(row.instant())) break;
            latest.add(row);
        }
        return List.copyOf(latest);
    }

    /** Consult only after checking the entire authorized history including non-pilot sources. */
    public Optional<Observation> unambiguousLatest(boolean completeHistory) {
        if (!completeHistory || history.stream().anyMatch(row -> row.held() || row.instant().isEmpty())) {
            return Optional.empty();
        }
        var latest = latestKnown();
        return latest.size() == 1 ? Optional.of(latest.getFirst()) : Optional.empty();
    }

    /** Held and undated counts are mutually exclusive. Both are outside the plotted series. */
    public Graph graph(FieldNoteDateRange range) {
        int held = 0;
        int unknown = 0;
        var points = new java.util.ArrayList<Observation>();
        for (var row : history) {
            if (row.held()) {
                held++;
            } else if (row.instant().isEmpty()) {
                unknown++;
            } else {
                var time = row.instant().orElseThrow();
                if (!time.isBefore(range.start()) && time.isBefore(range.endExclusive())) points.add(row);
            }
        }
        return new Graph(points, unknown, held);
    }
}
