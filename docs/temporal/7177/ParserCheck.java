/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
import io.github.carlos_emr.carlos.temporal.ClinicalMoment;
import io.github.carlos_emr.carlos.temporal.EpsilonTimestampParser;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;

/**
 * In-memory parser comparison only. Never emit a simulated post-filing TSV.
 * The independent reference and its expected answers do not use the parser.
 */
public final class ParserCheck {
    private static final DateTimeFormatter OFFSET = DateTimeFormatter.ofPattern("xxx", Locale.ROOT);

    private ParserCheck() { }

    public static void main(String[] args) {
        for (var sample : TemporalReview.CASES) {
            String[] fields = sample.input().split("\t", -1);
            Optional<ZoneId> sender = "-".equals(fields[6]) ? Optional.empty() : Optional.of(ZoneId.of(fields[6]));
            var result = EpsilonTimestampParser.parse("-".equals(fields[5]) ? null : fields[5], sender);
            if (!answer(result).equals(sample.answer())) {
                throw new AssertionError("Parser contract failed for synthetic case " + fields[0]);
            }
        }
        System.out.println("PASS EPSILON parser only. Independent cases checked: " + TemporalReview.CASES.size());
    }

    private static TemporalReview.Answer answer(ClinicalMoment value) {
        String precision = value.precision().name();
        String offset = value.suppliedOffset().map(OFFSET::format).orElse("-");
        if (value.status() == ClinicalMoment.Status.RESOLVED) {
            return new TemporalReview.Resolved(precision, offset, value.resolvedInstant().orElseThrow(),
                    value.calendarDateIn(TemporalReview.CLINIC).orElseThrow());
        }
        if (value.resolvedInstant().isPresent() || value.calendarDateIn(TemporalReview.CLINIC).isPresent()) {
            throw new AssertionError("Unresolved clock acquired a derived value");
        }
        return new TemporalReview.Unresolved(value.status().name(), precision, offset);
    }
}
