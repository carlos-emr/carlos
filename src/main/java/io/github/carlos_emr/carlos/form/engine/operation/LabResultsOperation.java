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
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.Remark;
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
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Finished laboratory results of the named tests, oldest first. A result that must be looked up in the report has an
 * {@code issue} and no value: {@code unverified} (the report is also in another chart), {@code blocked}, {@code status}
 * (nobody knows whether it is final), {@code date}, {@code value} (not a number although {@code numeric} is asked for),
 * {@code several} (one day has results of different times or with different values), {@code withdrawn} (the laboratory took
 * it back), or {@code replaced} or {@code unclear} because of another report about the same test and time, see
 * {@link ResultVersions}.
 */
@Component
class LabResultsOperation extends ClinicalOperation {
    private static final String REASON = "reason";
    static final Contract CONTRACT = Contract.of(Kind.READ, "lab.results@1").needs("_lab", "r")
            .fixed(ValueType.TEXTS, "codes").optional(ValueType.DATE, "since", "until")
            .option(ValueType.TEXT, "origin").option(ValueType.BOOLEAN, "numeric", "onePerDay").option(ValueType.DECIMAL, "limit")
            .givesNumber(ValueType.TEXT, "code").gives(ValueType.TEXT, "id", "value", "unit", "range", "abnormal", "status", "statusText", "labId", "origin", "issue", REASON, "reported")
            .explaining(_ -> Map.of("reported", REASON))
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

    /** @param laboratoryCode where {@code code} is the clinic's own name for several tests of the laboratory, or null */
    private record Result(String id, String code, String laboratoryCode, LocalDateTime time, String value, String unit, String range, String abnormal, ResultStatus status,
                          String labId, String origin, String issue, Remark reason) {
        LocalDate day() {
            return time == null ? null : time.toLocalDate();
        }

        List<Object> test() {
            return Arrays.asList(code.toUpperCase(Locale.ROOT), laboratoryCode == null ? "" : laboratoryCode.toUpperCase(Locale.ROOT), time);
        }

        /** A value that nobody may see here is also not repeated in the reason of another result. */
        ResultVersions.Version version() {
            return new ResultVersions.Version(id, code.toUpperCase(Locale.ROOT), laboratoryCode, time, "unverified".equals(issue) || "blocked".equals(issue) ? null : Row.blankToNull(value),
                    Row.blankToNull(unit), status, labId);
        }

        Result doubtful(String issue) {
            return doubtful(issue, null);
        }

        private Result doubtful(String issue, Remark reason) {
            return new Result(id, code, laboratoryCode, time, value, unit, range, abnormal, status, labId, origin, issue, reason);
        }

        boolean isWithdrawn() {
            return ResultVersions.Objection.WITHDRAWN.equals(issue);
        }

        /** @param withdrawn results of the same day that the laboratory took back */
        Result beside(List<Result> withdrawn) {
            if (withdrawn.isEmpty()) return this;
            var others = Remark.of("result.sameDay", withdrawn.stream().map(Result::reason).distinct().toList());
            return doubtful(issue, reason == null ? others : Remark.of("result.bothReasons", reason, others));
        }

        /** Whether another result speaks against this one. Then the reason makes sense only with the number that does not count. */
        private boolean isReported() {
            return !status.isWithdrawn() && (isWithdrawn() || ResultVersions.Objection.REPLACED.equals(issue) || ResultVersions.Objection.UNCLEAR.equals(issue));
        }

        /** One of a shared or blocked report stays so: it has to be looked up there. */
        Result compared(ResultVersions.Objection other) {
            if (issue != null) return this;
            if (status.isWithdrawn()) return doubtful(ResultVersions.Objection.WITHDRAWN, status.withdrawal());
            return other == null ? this : doubtful(other.issue(), other.reason());
        }

        Map<String, Object> row(boolean more) {
            var row = new Row().text("id", id).text("code", code).text("labId", labId).text("origin", origin).text("issue", issue).put("more", more ? true : null);
            // Somebody else's report says nothing about this patient.
            if (!"unverified".equals(issue)) row.put("date", day()).text("status", status.name()).put("statusText", status.words());
            // The number of a withdrawn result can be the one of another patient.
            if (reason != null) row.put(REASON, reason).text("reported", isReported() ? value : null);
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
        if (!"measurements".equals(origin)) reported.read(context.demographicNo(), input.texts("codes")).forEach(one -> found.add(new Result(one.id(), one.code(), null,
                one.time(), one.value(), one.unit(), one.range(), one.abnormal(), ResultStatus.of(one.status()), one.report(), "reports",
                one.shared() ? "unverified" : null, null)));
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

    private static List<Result> compared(List<Result> results, Function<Set<String>, Map<String, ResultVersions.SentTime>> sent) {
        var objections = ResultVersions.objections(results.stream().map(Result::version).toList(), sent);
        var given = results.stream().filter(one -> one.time() != null && !one.status().isUnfinished() && !one.status().isWithdrawn()).collect(Collectors.groupingBy(Result::test));
        return results.stream().filter(one -> !one.status().isUnfinished() && !(one.status().isWithdrawn() && isToldBy(given.getOrDefault(one.test(), List.of()), one)))
                .map(one -> one.compared(objections.get(one.id()))).collect(Collectors.toCollection(ArrayList::new));
    }

    /**
     * Whether a withdrawn result needs no row of its own, because its report also has a result or the others have the reason. One that
     * must be looked up anyway does not say that the laboratory took it back.
     *
     * @param given the results of the same test and time that have a row
     */
    private static boolean isToldBy(List<Result> given, Result withdrawn) {
        return given.stream().anyMatch(one -> Objects.equals(one.labId(), withdrawn.labId())) || !given.isEmpty() && given.stream().allMatch(one -> one.issue() == null);
    }

    /** Results that CARLOS filed as measurements when the report arrived. */
    private List<Result> filed(int demographicNo, List<String> types) {
        if (types.isEmpty()) return List.of();
        var readings = measurements.findByType(demographicNo, types);
        if (readings.isEmpty()) return List.of();
        var more = ReadingDetails.of(details, readings);
        var found = new ArrayList<Result>();
        for (var reading : readings) {
            if (!more.isReported(reading)) continue;
            var time = more.observed(reading);
            found.add(new Result(reading.getId().toString(), reading.getType(), more.text(reading, ReadingDetails.CODE), time == null ? null : LocalDateTime.ofInstant(time.toInstant(), ZoneId.systemDefault()),
                    reading.getDataField(), more.text(reading, ReadingDetails.UNIT), more.text(reading, "range"), more.text(reading, "abnormal"), ResultStatus.of(more.text(reading, ResultStatus.KEY)),
                    more.text(reading, ReadingDetails.REPORT), "measurements", more.text(reading, "blocked") == null ? null : "blocked", null));
        }
        return found;
    }

    private static Result check(Result one, LocalDate today, boolean numeric) {
        if (one.issue() != null) return one;
        // Some laboratories never file a status beside a measurement, so there an absent one is only named. In a report it has to be
        // looked up, like one that nobody understands.
        if (one.status().words() != null || "reports".equals(one.origin()) && ResultStatus.UNKNOWN.equals(one.status().name())) return one.doubtful("status");
        if (one.day() == null || one.day().getYear() < 1900 || one.day().isAfter(today)) return one.doubtful("date");
        var value = Row.blankToNull(one.value());
        return value == null || numeric && !NUMBER.matcher(value).matches() ? one.doubtful("value") : one;
    }

    /** One row for a test and a day. Which of several different results counts is for a clinician to decide. */
    private static List<Result> onePerDay(List<Result> all) {
        var days = new LinkedHashMap<List<Object>, List<Result>>();
        for (var one : all) {
            boolean dated = one.day() != null && !Set.of("unverified", "blocked", "date").contains(Objects.requireNonNullElse(one.issue(), ""));
            days.computeIfAbsent(dated ? List.of(one.code().toUpperCase(Locale.ROOT), one.day()) : List.of(one.origin(), one.id()), _ -> new ArrayList<>()).add(one);
        }
        return days.values().stream().map(LabResultsOperation::ofOneDay).toList();
    }

    /** The one that replaced a result says enough. A withdrawn one never hides another result of the day, which then names it. */
    private static Result ofOneDay(List<Result> day) {
        var kept = day.stream().filter(one -> !ResultVersions.Objection.REPLACED.equals(one.issue())).toList();
        var same = kept.isEmpty() ? day : kept;
        var withdrawn = same.stream().filter(Result::isWithdrawn).toList();
        if (withdrawn.size() == same.size()) return withdrawn.getFirst();
        var others = same.stream().filter(one -> !one.isWithdrawn()).toList();
        var first = others.getFirst();
        // A doubtful result speaks for its own time only. One of another time is another result, also when it is valid.
        if (!others.stream().allMatch(one -> Objects.equals(one.time(), first.time()))) return first.doubtful("several").beside(withdrawn);
        var shown = others.stream().filter(one -> one.issue() != null).findFirst()
                .orElseGet(() -> others.stream().allMatch(one -> others.stream().allMatch(other -> one.version().isLike(other.version()))) ? first : first.doubtful("several"));
        return shown.beside(withdrawn);
    }

    /** A form can show or take over no more than the value, so what is said beside one is told here as well. */
    @Override
    List<Remark> unshown(OperationContext context, Input input, List<Map<String, Object>> rows) {
        var told = rows.stream().filter(row -> row.containsKey(REASON) && !row.containsKey("issue")).toList();
        var notes = told.stream().limit(MeasurementRead.MOST_TOLD).map(row -> Remark.of("readingNote", Remark.of("readingDay", row.get("code"), row.get("date")), row.get(REASON)));
        return told.size() <= MeasurementRead.MOST_TOLD ? notes.toList() : Stream.concat(notes, Stream.of(Remark.of("measurementOtherMore", told.size() - MeasurementRead.MOST_TOLD))).toList();
    }
}
