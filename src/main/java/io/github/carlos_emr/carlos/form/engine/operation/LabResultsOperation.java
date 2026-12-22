/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Finished laboratory results of the named tests, oldest first. A result that must be looked up in the report has an
 * {@code issue} and no value: {@code unverified} (the report is also in another chart), {@code blocked}, {@code status}
 * (nobody knows whether it is final), {@code date}, {@code value} (not a number although {@code numeric} is asked for) or
 * {@code several} (one day has different results).
 */
@Component
class LabResultsOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "lab.results@1").needs("_lab", "r")
            .fixed(ValueType.TEXTS, "codes").optional(ValueType.DATE, "since", "until")
            .option(ValueType.TEXT, "origin").option(ValueType.BOOLEAN, "numeric", "onePerDay").option(ValueType.DECIMAL, "limit")
            .givesNumber(ValueType.TEXT, "code").gives(ValueType.TEXT, "id", "value", "unit", "range", "abnormal", "status", "statusText", "labId", "origin", "issue")
            .gives(ValueType.DATE, "date").gives(ValueType.BOOLEAN, "more").rows();
    private static final Pattern NUMBER = Pattern.compile("[<>]?\\d+(?:\\.\\d+)?");
    private static final String UNKNOWN = "unknown";
    private static final String UNFINISHED = "unfinished";
    /**
     * The codes of HL7 table 0085, and the words that several message handlers store instead. A code that is missing here is
     * unknown: {@code A} is a partial result in one laboratory, and {@code N} no result status in another.
     */
    private static final Map<String, String> STATUS = Map.ofEntries(Map.entry("F", "final"), Map.entry("FINAL", "final"), Map.entry("U", "final"),
            Map.entry("CHANGED TO FINAL", "final"), Map.entry("C", "corrected"), Map.entry("CORRECTED", "corrected"), Map.entry("EDITED", "corrected"),
            Map.entry("I", UNFINISHED), Map.entry("PENDING", UNFINISHED), Map.entry("P", UNFINISHED), Map.entry("PRELIMINARY", UNFINISHED),
            Map.entry("R", UNFINISHED), Map.entry("ENTERED - NOT VERIFIED", UNFINISHED), Map.entry("S", UNFINISHED), Map.entry("PARTIAL", UNFINISHED),
            // Deleted, wrong, not obtainable, or only a detail of the order.
            Map.entry("D", UNFINISHED), Map.entry("W", UNFINISHED), Map.entry("X", UNFINISHED), Map.entry("DNS", UNFINISHED), Map.entry("O", UNFINISHED));

    private final ReportedLabResults reported;
    private final MeasurementDao measurements;
    private final MeasurementsExtDao details;

    LabResultsOperation(SecurityInfoManager security, ReportedLabResults reported, MeasurementDao measurements, MeasurementsExtDao details) {
        super(CONTRACT, security);
        this.reported = reported;
        this.measurements = measurements;
        this.details = details;
    }

    private record Result(String id, String code, LocalDateTime time, String value, String unit, String range, String abnormal, String status,
                          String statusText, String labId, String origin, String issue) {
        LocalDate day() {
            return time == null ? null : time.toLocalDate();
        }

        Result doubtful(String reason) {
            return new Result(id, code, time, value, unit, range, abnormal, status, statusText, labId, origin, reason);
        }

        Map<String, Object> row(boolean more) {
            var row = new Row().text("id", id).text("code", code).text("labId", labId).text("origin", origin).text("issue", issue).put("more", more ? true : null);
            // Somebody else's report says nothing about this patient.
            if (!"unverified".equals(issue)) row.put("date", day()).text("status", status).text("statusText", UNKNOWN.equals(status) ? statusText : null);
            return issue != null ? row.map() : row.text("value", value).text("unit", unit).text("range", range).text("abnormal", abnormal).map();
        }

        @Override
        public String toString() {
            return "Result[" + id + "]";
        }
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var origin = input.word("origin", null, "reports", "measurements");
        int limit = input.whole("limit", 1, 1000, 200);
        var found = new ArrayList<Result>();
        if (!"measurements".equals(origin)) reported.read(context.demographicNo(), input.texts("codes")).forEach(one -> found.add(new Result(one.id(), one.code(),
                one.time(), one.value(), one.unit(), one.range(), one.abnormal(), status(one.status()), one.status(), one.report(), "reports",
                one.shared() ? "unverified" : Row.blankToNull(one.status()) == null ? "status" : null)));
        if (!"reports".equals(origin)) found.addAll(filed(context.demographicNo(), input.texts("codes")));

        var since = input.date("since");
        var until = input.date("until");
        var checked = found.stream().filter(one -> !UNFINISHED.equals(one.status())).map(one -> check(one, context.today(), input.flag("numeric", false)))
                .filter(one -> one.day() == null || (since == null || !one.day().isBefore(since)) && (until == null || !one.day().isAfter(until)))
                .sorted(Comparator.comparing(Result::time, Comparator.nullsFirst(Comparator.naturalOrder())).thenComparing(Result::origin)
                        .thenComparing(one -> Long.valueOf(one.id()))).toList();
        var results = input.flag("onePerDay", false) ? onePerDay(checked) : checked;
        boolean more = results.size() > limit;
        return results.subList(more ? results.size() - limit : 0, results.size()).stream().map(one -> one.row(more)).toList();
    }

    /** Results that CARLOS filed as measurements when the report arrived. */
    private List<Result> filed(int demographicNo, List<String> types) {
        if (types.isEmpty()) return List.of();
        var readings = measurements.findByType(demographicNo, types);
        if (readings.isEmpty()) return List.of();
        var extensions = details.getMeasurementsExtListByMeasurementIdList(readings.stream().map(Measurement::getId).toList()).stream()
                .collect(Collectors.groupingBy(MeasurementsExt::getMeasurementId,
                        Collectors.toMap(MeasurementsExt::getKeyVal, one -> Objects.toString(one.getVal(), ""), (first, _) -> first)));
        var found = new ArrayList<Result>();
        for (var reading : readings) {
            var more = extensions.getOrDefault(reading.getId(), Map.of());
            if (!more.containsKey("lab_no")) continue;
            // A report without a readable time is filed as observed on the day it arrived.
            var time = more.containsKey("datetime") ? ObservationTime.parse(more.get("datetime")) : reading.getDateObserved();
            found.add(new Result(reading.getId().toString(), reading.getType(), time == null ? null : LocalDateTime.ofInstant(time.toInstant(), ZoneId.systemDefault()),
                    reading.getDataField(), more.get("unit"), more.get("range"), more.get("abnormal"), status(more.get("olis_status")), more.get("olis_status"), more.get("lab_no"), "measurements",
                    more.getOrDefault("blocked", "").isBlank() ? null : "blocked"));
        }
        return found;
    }

    private static String status(String stored) {
        var text = Row.blankToNull(stored);
        return text == null ? UNKNOWN : STATUS.getOrDefault(text.toUpperCase(Locale.ROOT), UNKNOWN);
    }

    private static Result check(Result one, LocalDate today, boolean numeric) {
        if (one.issue() != null) return one;
        // Some laboratories never file a status, so an absent one is only named. One that nobody understands has to be looked up.
        if (UNKNOWN.equals(one.status()) && Row.blankToNull(one.statusText()) != null) return one.doubtful("status");
        if (one.day() == null || one.day().getYear() < 1900 || one.day().isAfter(today)) return one.doubtful("date");
        var value = Row.blankToNull(one.value());
        return value == null || numeric && !NUMBER.matcher(value).matches() ? one.doubtful("value") : one;
    }

    /** One row for a test and a day. Which of several different results counts is for a clinician to decide. */
    private static List<Result> onePerDay(List<Result> all) {
        var days = new LinkedHashMap<List<Object>, List<Result>>();
        for (var one : all) {
            boolean dated = one.day() != null && !Set.of("unverified", "blocked", "date").contains(Objects.requireNonNullElse(one.issue(), ""));
            days.computeIfAbsent(dated ? List.of(one.code(), one.day()) : List.of(one.origin(), one.id()), _ -> new ArrayList<>()).add(one);
        }
        return days.values().stream().map(same -> {
            var first = same.getFirst();
            var doubtful = same.stream().filter(one -> one.issue() != null).findFirst();
            if (doubtful.isPresent()) return doubtful.get();
            return same.stream().allMatch(one -> one.value().strip().equals(first.value().strip()) && one.time().equals(first.time())) ? first : first.doubtful("several");
        }).toList();
    }
}
