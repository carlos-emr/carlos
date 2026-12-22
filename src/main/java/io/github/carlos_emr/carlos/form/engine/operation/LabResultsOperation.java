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
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Finished laboratory results of the named tests, oldest first. A result that must be looked up in the report has an
 * {@code issue} and no value: {@code unverified} (the report is also in another chart), {@code blocked}, {@code status}
 * (nobody knows whether it is final), {@code date}, {@code value} (not a number although {@code numeric} is asked for),
 * {@code several} (one day has different results), {@code withdrawn} (the laboratory took it back), or {@code replaced} or
 * {@code unclear} because of another report about the same test and time, see {@link ResultVersions}.
 */
@Component
class LabResultsOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "lab.results@1").needs("_lab", "r")
            .fixed(ValueType.TEXTS, "codes").optional(ValueType.DATE, "since", "until")
            .option(ValueType.TEXT, "origin").option(ValueType.BOOLEAN, "numeric", "onePerDay").option(ValueType.DECIMAL, "limit")
            .givesNumber(ValueType.TEXT, "code").gives(ValueType.TEXT, "id", "value", "unit", "range", "abnormal", "status", "statusText", "labId", "origin", "issue", "reason", "reported")
            .explaining(_ -> Map.of("reported", "reason"))
            .gives(ValueType.DATE, "date").gives(ValueType.BOOLEAN, "more").rows();
    private static final Pattern NUMBER = Pattern.compile("[<>]?\\d+(?:\\.\\d+)?");

    private final ReportedLabResults reported;
    private final MeasurementDao measurements;
    private final MeasurementsExtDao details;

    LabResultsOperation(SecurityInfoManager security, ReportedLabResults reported, MeasurementDao measurements, MeasurementsExtDao details) {
        super(CONTRACT, security);
        this.reported = reported;
        this.measurements = measurements;
        this.details = details;
    }

    private record Result(String id, String code, LocalDateTime time, String value, String unit, String range, String abnormal, ResultStatus status,
                          String labId, String origin, String issue, OperationResult.Remark reason) {
        LocalDate day() {
            return time == null ? null : time.toLocalDate();
        }

        List<Object> test() {
            return Arrays.asList(code.toUpperCase(Locale.ROOT), time);
        }

        Result doubtful(String issue) {
            return doubtful(issue, null);
        }

        private Result doubtful(String issue, OperationResult.Remark reason) {
            return new Result(id, code, time, value, unit, range, abnormal, status, labId, origin, issue, reason);
        }

        /** What is known to be doubtful already stays so. */
        Result compared(ResultVersions.Objection other) {
            if (issue != null) return this;
            if (status.isWithdrawn()) return doubtful("withdrawn", status.withdrawal());
            if (other == null) return this;
            return doubtful(!other.isClear() ? "unclear" : other.status().isWithdrawn() ? "withdrawn" : "replaced", other.reason());
        }

        Map<String, Object> row(boolean more) {
            var row = new Row().text("id", id).text("code", code).text("labId", labId).text("origin", origin).text("issue", issue).put("more", more ? true : null);
            // Somebody else's report says nothing about this patient.
            if (!"unverified".equals(issue)) row.put("date", day()).text("status", status.name()).put("statusText", status.words());
            // The number of a withdrawn result can be the one of another patient.
            if (reason != null) row.put("reason", reason).text("reported", status.isWithdrawn() ? null : value);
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
                one.time(), one.value(), one.unit(), one.range(), one.abnormal(), ResultStatus.of(one.status()), one.report(), "reports",
                one.shared() ? "unverified" : Row.blankToNull(one.status()) == null ? "status" : null, null)));
        var all = compared(found, reported::reports);
        if (!"reports".equals(origin)) all.addAll(compared(filed(context.demographicNo(), input.texts("codes")), reported::messages));

        var since = input.date("since");
        var until = input.date("until");
        var checked = all.stream().map(one -> check(one, context.today(), input.flag("numeric", false)))
                .filter(one -> one.day() == null || (since == null || !one.day().isBefore(since)) && (until == null || !one.day().isAfter(until)))
                .sorted(Comparator.comparing(Result::time, Comparator.nullsFirst(Comparator.naturalOrder())).thenComparing(Result::origin)
                        .thenComparing(one -> Long.valueOf(one.id()))).toList();
        var results = input.flag("onePerDay", false) ? onePerDay(checked) : checked;
        boolean more = results.size() > limit;
        return results.subList(more ? results.size() - limit : 0, results.size()).stream().map(one -> one.row(more)).toList();
    }

    /** A value that nobody may see here is also not repeated in the reason of another result. */
    private static List<Result> compared(List<Result> results, Function<Set<String>, Map<String, LocalDateTime>> sent) {
        var objections = ResultVersions.objections(results.stream().map(one -> new ResultVersions.Version(one.id(), one.code().toUpperCase(Locale.ROOT), one.time(),
                "unverified".equals(one.issue()) || "blocked".equals(one.issue()) ? null : Row.blankToNull(one.value()), Row.blankToNull(one.unit()), one.status(), one.labId())).toList(), sent);
        // Beside a result of the same time, a withdrawn one says nothing more: that result has the reason, or its report has both.
        var told = results.stream().filter(one -> one.time() != null && !one.status().isUnfinished() && !one.status().isWithdrawn()).map(Result::test).collect(Collectors.toSet());
        return results.stream().filter(one -> !one.status().isUnfinished() && !(one.status().isWithdrawn() && told.contains(one.test())))
                .map(one -> one.compared(objections.get(one.id()))).collect(Collectors.toCollection(ArrayList::new));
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
                    reading.getDataField(), more.get("unit"), more.get("range"), more.get("abnormal"), ResultStatus.of(more.get(ResultStatus.KEY)), more.get("lab_no"), "measurements",
                    more.getOrDefault("blocked", "").isBlank() ? null : "blocked", null));
        }
        return found;
    }

    private static Result check(Result one, LocalDate today, boolean numeric) {
        if (one.issue() != null) return one;
        // Some laboratories never file a status, so an absent one is only named. One that nobody understands has to be looked up.
        if (one.status().words() != null) return one.doubtful("status");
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
        return days.values().stream().map(day -> {
            // The one that replaced it says enough.
            var kept = day.stream().filter(one -> !"replaced".equals(one.issue())).toList();
            var same = kept.isEmpty() ? day : kept;
            var first = same.getFirst();
            var doubtful = same.stream().filter(one -> one.issue() != null).findFirst();
            if (doubtful.isPresent()) return doubtful.get();
            return same.stream().allMatch(one -> one.value().strip().equals(first.value().strip()) && one.time().equals(first.time())) ? first : first.doubtful("several");
        }).toList();
    }
}
