/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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

import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.Remark;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Which of several results of one test counts after its laboratory has corrected one, taken one back or finished it. A report that
 * CARLOS recognises as a version of an earlier one replaces it. Otherwise both results stay, and the first one still looks final.
 */
final class ResultVersions {
    /**
     * When a laboratory report was sent, keeping an explicit HL7 {@code MSH-7} timezone offset whenever the message provides one.
     *
     * @param local  wall-clock date and time from the report or database column
     * @param offset explicit UTC offset from {@code MSH-7}, or null when the message or column has none
     */
    record SentTime(LocalDateTime local, ZoneOffset offset) {
        SentTime {
            Objects.requireNonNull(local, "local");
        }

        static SentTime of(LocalDateTime local) {
            return new SentTime(local, null);
        }

        static SentTime of(OffsetDateTime offset) {
            return new SentTime(offset.toLocalDateTime(), offset.getOffset());
        }

        boolean hasOffset() {
            return offset != null;
        }

        int year() {
            return local.getYear();
        }

        /**
         * Conservatively compares two report timestamps in the given clinic timezone. Returns empty when chronological order
         * cannot be guaranteed (mixed explicit-offset and offset-less timestamps whose UTC ranges overlap, impossible
         * spring-forward wall times, or offset-less timestamps whose possible UTC instants overlap across a DST fall-back
         * transition).
         */
        static OptionalInt compare(SentTime first, SentTime second, ZoneId zone) {
            if (first == null || second == null) return OptionalInt.empty();
            if (first.hasOffset() && second.hasOffset()) {
                return OptionalInt.of(first.local.toInstant(first.offset).compareTo(second.local.toInstant(second.offset)));
            }
            if (first.hasOffset() != second.hasOffset()) {
                return compareMixedOffset(first, second);
            }
            var firstValid = validOffsets(first.local, zone);
            var secondValid = validOffsets(second.local, zone);
            if (firstValid.isEmpty() || secondValid.isEmpty()) return OptionalInt.empty();
            if (firstValid.size() == 1 && secondValid.size() == 1) return OptionalInt.of(first.local.compareTo(second.local));
            if (first.year() < 1900 || first.year() > 9999 || second.year() < 1900 || second.year() > 9999) {
                return OptionalInt.of(first.local.compareTo(second.local));
            }
            Instant firstMin = first.local.toInstant(firstValid.getFirst());
            Instant firstMax = first.local.toInstant(firstValid.getLast());
            Instant secondMin = second.local.toInstant(secondValid.getFirst());
            Instant secondMax = second.local.toInstant(secondValid.getLast());
            if (firstMax.isBefore(secondMin)) return OptionalInt.of(-1);
            if (secondMax.isBefore(firstMin)) return OptionalInt.of(1);
            return OptionalInt.empty();
        }

        private static OptionalInt compareMixedOffset(SentTime first, SentTime second) {
            if (first.year() < 1900 || first.year() > 9999 || second.year() < 1900 || second.year() > 9999) {
                return OptionalInt.empty();
            }
            Instant firstMin = first.hasOffset() ? first.local.toInstant(first.offset) : first.local.toInstant(ZoneOffset.MAX);
            Instant firstMax = first.hasOffset() ? first.local.toInstant(first.offset) : first.local.toInstant(ZoneOffset.MIN);
            Instant secondMin = second.hasOffset() ? second.local.toInstant(second.offset) : second.local.toInstant(ZoneOffset.MAX);
            Instant secondMax = second.hasOffset() ? second.local.toInstant(second.offset) : second.local.toInstant(ZoneOffset.MIN);
            if (firstMax.isBefore(secondMin)) return OptionalInt.of(-1);
            if (secondMax.isBefore(firstMin)) return OptionalInt.of(1);
            return OptionalInt.empty();
        }

        private static List<ZoneOffset> validOffsets(LocalDateTime time, ZoneId zone) {
            if (time.getYear() < 1900 || time.getYear() > 9999) return List.of(ZoneOffset.UTC);
            return zone.getRules().getValidOffsets(time);
        }
    }

    /**
     * One result as one report gives it.
     *
     * @param code of the laboratory, where {@code test} is the clinic's own name for several tests, or null
     * @param time when the test was done, or null. Results of other times are other results
     * @param value null when it must not be repeated beside another one
     * @param unit or null when nobody names it
     * @param report number of the report, or null
     */
    record Version(String id, String test, String code, Object time, String value, String unit, ResultStatus status, String report) {
        boolean isLike(Version other) {
            return value != null && value.equals(other.value) && (unit == null || other.unit == null || MeasurementRead.isSame(unit, other.unit));
        }

        private boolean repeats(Version earlier) {
            return status.equals(earlier.status) && (isLike(earlier) || value == null && earlier.value == null);
        }

        /** For a sentence. */
        private Remark named() {
            return value == null ? Remark.of("result.another") : Remark.quoted(unit == null ? value : value + ' ' + unit);
        }

        private String codeKey() {
            return code == null ? "" : code.toUpperCase(Locale.ROOT);
        }

        @Override
        public String toString() {
            return "Version[" + id + "]";
        }
    }

    /**
     * Why a result does not count.
     *
     * @param issue for a package, one of the names below
     * @param reason for the clinician, part of a sentence
     * @param quoted identifiers of the other results that the reason is about
     */
    record Objection(String issue, Remark reason, Set<String> quoted) {
        /** The laboratory took it back. */
        static final String WITHDRAWN = "withdrawn";
        /** Another result counts instead. */
        static final String REPLACED = "replaced";
        /** It was not finished, and there is a finished one. */
        static final String UNFINISHED = "unfinished";
        /** Nobody can tell which one counts. */
        static final String UNCLEAR = "unclear";
        /** Nobody knows when the test was done. */
        static final String DATE = "date";

        Objection(String issue, Remark reason) {
            this(issue, reason, Set.of());
        }

        /** @param same the results of the same test and time. A copy of the other one is quoted with it */
        private static Objection quoting(Version other, Collection<Version> same, String issue, Remark reason) {
            return new Objection(issue, reason, same.stream().filter(one -> one == other || (other.status().isWithdrawn() ? one.status().equals(other.status()) : !one.status().isWithdrawn() && one.isLike(other)))
                    .map(Version::id).collect(Collectors.toSet()));
        }

        @Override
        public String toString() {
            return "Objection[" + issue + "]";
        }
    }

    /**
     * What the laboratory has said after a number of reports.
     *
     * @param counting the results of the last report that said something new, none when it took them back. When that is not clear,
     *                 all those that contradict each other, or none when the order of the reports is not known
     * @param withdrawal the last one that the laboratory took back, or null
     * @param takenBack every result of the reports before that withdrawal
     * @param isClear false when nobody can tell which result counts
     */
    private record LastWord(List<Version> counting, Version withdrawal, List<Version> takenBack, boolean isClear) {
        /** @param said every result of the reports before */
        LastWord followedBy(List<Version> report, List<Version> said) {
            var results = results(report);
            // A report with no valid result (W, D, DNS, or solo X) takes everything earlier back.
            if (results.isEmpty()) return new LastWord(List.of(), report.getLast(), List.copyOf(said), true);
            // An active retraction (W/D/DNS) alongside a replacement result in a later report withdraws earlier reports first,
            // whereas X ("not obtainable") beside a valid result in the same report does not retract earlier results.
            var retraction = report.stream().filter(one -> one.status().isRetraction()).reduce((_, last) -> last).orElse(null);
            if (retraction != null && !said.isEmpty()) {
                return new LastWord(results, retraction, List.copyOf(said), true);
            }
            boolean corrects = results.getFirst().status().isCorrected();
            boolean contradicts = !counting.isEmpty() && results.stream().anyMatch(one -> counting.stream().noneMatch(one::isLike));
            // A final result that comes again while an earlier result still counts is a late copy.
            // After a withdrawal (counting is empty), a strictly later finished report re-issues a valid result even if it matches a withdrawn value.
            boolean isKnown = results.stream().allMatch(one -> said.stream().anyMatch(one::repeats));
            boolean reissued = counting.isEmpty() && results.stream().anyMatch(one -> one.status().isFinished());
            if (reissued || !isKnown && (corrects || counting.isEmpty())) return new LastWord(results, withdrawal, takenBack, true);
            // Without the mark of a correction, another number replaces nothing.
            return contradicts && (corrects || !isKnown) ? new LastWord(Stream.concat(counting.stream(), results.stream()).toList(), withdrawal, takenBack, false) : this;
        }

        private boolean isTakenBack() {
            return isClear && counting.isEmpty();
        }
    }

    private ResultVersions() {
    }

    /**
     * @param sent finds when these reports were sent. It is only asked when that matters. Which report arrived first says nothing
     * @param zone clinic timezone used to conservatively compare offset-less report timestamps across DST transitions
     * @return by identifier, why a result does not count. Those that the laboratory itself withdrew are not among them
     */
    static Map<String, Objection> objections(Collection<Version> results, Function<Set<String>, Map<String, SentTime>> sent, ZoneId zone) {
        Objects.requireNonNull(zone, "zone");
        var several = results.stream().filter(one -> one.time() != null).collect(Collectors.groupingBy(one -> List.of(one.test(), one.time()), LinkedHashMap::new, Collectors.toList()))
                .values().stream().filter(ResultVersions::needComparison).toList();
        if (several.isEmpty()) return Map.of();
        var dates = sent.apply(several.stream().flatMap(List::stream).map(Version::report).filter(Objects::nonNull).collect(Collectors.toSet()));
        var objections = new HashMap<String, Objection>();
        for (var same : several) {
            var tests = List.copyOf(same.stream().collect(Collectors.groupingBy(Version::codeKey, LinkedHashMap::new, Collectors.toList())).values());
            for (var test : tests) compare(test, dates, zone, objections);
            if (tests.size() > 1) compareTests(tests, objections);
        }
        return objections;
    }

    /** Several final results of one time are given as they are, also beside an unobtainable (X) row in the same report. */
    private static boolean needComparison(List<Version> same) {
        return same.size() > 1 && (same.stream().anyMatch(one -> one.status().isWithdrawn() ? isTakenBack(one, same) : one.status().isCorrected())
                || same.stream().anyMatch(one -> one.status().isUnfinished()) && same.stream().anyMatch(one -> one.status().isFinished()));
    }

    private static void compare(List<Version> same, Map<String, SentTime> sent, ZoneId zone, Map<String, Objection> objections) {
        if (!needComparison(same)) return;
        // Filtering out unfinished rows must not turn a non-retracting sibling X ("not obtainable") into a solo withdrawal.
        var finished = same.stream().filter(one -> !one.status().isUnfinished()
                && !(one.status().isUnobtainable() && !isTakenBack(one, same))).toList();
        var last = lastWord(inOrder(finished, sent, zone));
        // A result that is not finished gives way to a finished one, whenever it was sent. After a withdrawal it counts again.
        var instead = last.isTakenBack() ? null : (last.isClear() ? last.counting() : finished).stream().filter(one -> one.status().isFinished())
                .min(Comparator.comparing(one -> !one.status().isCorrected())).orElse(null);
        var compared = instead == null ? same : finished;
        var word = instead == null ? lastWord(inOrder(same, sent, zone)) : last;
        for (var one : same) {
            Objection objection;
            if (one.status().isWithdrawn()) objection = null;
            else if (one.status().isUnfinished() && instead != null) objection = Objection.quoting(instead, same, Objection.UNFINISHED, finished(instead));
            else if (!needComparison(compared)) objection = null;
            else objection = word.isClear() ? objection(one, word, last.isTakenBack(), same) : doubt(one, word.counting().isEmpty() ? compared : word.counting(), same);
            if (objection != null) objections.put(one.id(), objection);
        }
    }

    private static Remark finished(Version instead) {
        boolean isCorrected = instead.status().isCorrected();
        if (instead.value() == null) return isCorrected ? Remark.of("result.correctedNowUnnamed") : Remark.of("result.finalNowUnnamed");
        return isCorrected ? Remark.of("result.correctedNow", instead.named()) : Remark.of("result.finalNow", instead.named());
    }

    /**
     * For a form that can show only one result of a type and a time. Several tests that the clinic files under one name are all valid,
     * and of several numbers for one test none is marked as a correction, so nobody can tell which one the form means. Equal values
     * leave nothing to choose. A finished one counts instead of one that is not.
     *
     * @param counting the results that no report speaks against
     * @return by identifier, why a result is not the one
     */
    static Map<String, Objection> choices(Collection<Version> counting) {
        var objections = new HashMap<String, Objection>();
        for (var same : counting.stream().filter(one -> one.time() != null).collect(Collectors.groupingBy(one -> List.of(one.test(), one.time()))).values()) {
            for (var one : same) {
                same.stream().filter(other -> !one.isLike(other) && !(one.status().isFinished() && other.status().isUnfinished()))
                        .min(Comparator.comparing(other -> !other.status().isFinished()))
                        .ifPresent(other -> objections.put(one.id(), one.status().isUnfinished() && other.status().isFinished() ? Objection.quoting(other, same, Objection.UNCLEAR, finished(other)) : unclear(other, same)));
            }
        }
        return objections;
    }

    /** By the time at which the laboratory sent each report. Empty when a strict chronological order cannot be established for every pair. */
    private static List<List<Version>> inOrder(List<Version> same, Map<String, SentTime> sent, ZoneId zone) {
        var reports = same.stream().collect(Collectors.groupingBy(one -> Objects.toString(one.report(), ""), LinkedHashMap::new, Collectors.toList()));
        if (reports.size() < 2) return List.copyOf(reports.values());
        var entries = new ArrayList<>(reports.entrySet());
        for (int i = 0; i < entries.size(); i++) {
            SentTime first = sent.get(entries.get(i).getKey());
            if (first == null) return List.of();
            for (int j = i + 1; j < entries.size(); j++) {
                SentTime second = sent.get(entries.get(j).getKey());
                var order = SentTime.compare(first, second, zone);
                if (order.isEmpty() || order.getAsInt() == 0) return List.of();
            }
        }
        entries.sort((first, second) -> SentTime.compare(sent.get(first.getKey()), sent.get(second.getKey()), zone).orElseThrow());
        return entries.stream().map(Map.Entry::getValue).toList();
    }

    private static LastWord lastWord(List<List<Version>> reports) {
        var word = new LastWord(List.of(), null, List.of(), !reports.isEmpty());
        var said = new ArrayList<Version>();
        for (var report : reports) {
            word = word.followedBy(report, said);
            said.addAll(report);
        }
        return word;
    }

    /** The results of one report: a corrected one counts instead of the others, and a finished one instead of those that are not. */
    private static List<Version> results(List<Version> report) {
        var results = report.stream().filter(one -> !one.status().isWithdrawn()).toList();
        var corrected = results.stream().filter(one -> one.status().isCorrected()).toList();
        if (!corrected.isEmpty()) return corrected;
        return results.stream().anyMatch(one -> one.status().isFinished()) ? results.stream().filter(one -> !one.status().isUnfinished()).toList() : results;
    }

    /** @param isTakenBack whether nothing is left without the results that are not finished */
    private static Objection objection(Version one, LastWord word, boolean isTakenBack, List<Version> same) {
        if (word.counting().contains(one)) return null;
        // Something that is not finished only counts after a withdrawal. That withdrawal is what speaks against the results before it, with or
        // without a status, and against a late copy of them. An earlier withdrawn result matching a later re-issued value also stays withdrawn.
        if (word.counting().isEmpty()
                || word.takenBack().contains(one) && word.counting().stream().anyMatch(one::isLike)
                || isTakenBack && !one.status().isUnfinished() && word.takenBack().stream().anyMatch(one::repeats)
                && word.counting().stream().anyMatch(counting -> counting.status().isUnfinished())) {
            return Objection.quoting(word.withdrawal(), same, Objection.WITHDRAWN, Remark.of("result.laterMarked", word.withdrawal().status().quoted()));
        }
        if (word.counting().stream().anyMatch(one::isLike)) return null;
        var other = word.counting().stream().min(Comparator.comparing(counting -> counting.status().isUnfinished())).orElseThrow();
        if (!other.status().isCorrected()) return Objection.quoting(other, same, Objection.REPLACED, Remark.of("result.later", other.named()));
        return Objection.quoting(other, same, Objection.REPLACED, other.value() == null ? Remark.of("result.corrected") : Remark.of("result.correctedTo", other.named()));
    }

    /** Equal values leave no doubt, whichever report counts. A sibling withdrawal in the same report does not taint its own result. */
    private static Objection doubt(Version one, List<Version> possible, List<Version> same) {
        return possible.stream().filter(other -> other != one && (other.status().isWithdrawn()
                ? isTakenBack(other, possible) && !Objects.equals(other.report(), one.report())
                : !one.isLike(other)))
                .min(Comparator.comparing((Version other) -> !other.status().isWithdrawn()).thenComparing(other -> !other.status().isCorrected())).map(other -> unclear(other, same)).orElse(null);
    }

    /**
     * An unobtainable ({@code X}) row beside a valid result for the same laboratory code in the same report
     * says nothing about other reports. The initial comparison may still contain several codes for one clinic type.
     * An active retraction ({@code W}, {@code D}, {@code DNS}) still takes back results in other reports even when its own
     * report also carries a replacement result.
     */
    private static boolean isTakenBack(Version withdrawn, List<Version> same) {
        if (withdrawn.status().isRetraction()) {
            return same.stream().anyMatch(other -> !other.status().isWithdrawn() && !Objects.equals(other.report(), withdrawn.report()))
                    || same.stream().noneMatch(other -> !other.status().isWithdrawn() && Objects.equals(other.report(), withdrawn.report()));
        }
        return same.stream().noneMatch(other -> !other.status().isWithdrawn() && Objects.equals(other.report(), withdrawn.report())
                && other.codeKey().equals(withdrawn.codeKey()));
    }

    private static Objection unclear(Version other, Collection<Version> same) {
        if (other.status().isWithdrawn()) return Objection.quoting(other, same, Objection.UNCLEAR, Remark.of("result.alsoMarked", other.status().quoted()));
        return Objection.quoting(other, same, Objection.UNCLEAR, other.status().isCorrected() ? Remark.of("result.unclearCorrected", other.named()) : Remark.of("result.unclear", other.named()));
    }

    /**
     * Tests of a laboratory that the clinic files under one name are not versions of each other. Only when no report has both can the
     * laboratory have given its test another code, so nobody can tell whether a correction belongs to the other one.
     */
    private static void compareTests(List<List<Version>> tests, Map<String, Objection> objections) {
        var counting = tests.stream().map(test -> test.stream().filter(one -> !one.status().isWithdrawn() && !objections.containsKey(one.id())).toList()).toList();
        for (int i = 0; i < tests.size(); i++) {
            for (int j = 0; j < tests.size(); j++) {
                var test = tests.get(j);
                if (i == j || !Collections.disjoint(reports(tests.get(i)), reports(test))) continue;
                for (var one : counting.get(i)) {
                    counting.get(j).stream().filter(other -> (one.status().isCorrected() || other.status().isCorrected()) && !other.status().isUnfinished() && !one.isLike(other)).findFirst()
                            .ifPresent(other -> objections.putIfAbsent(one.id(), unclear(other, test)));
                }
            }
        }
    }

    private static Set<String> reports(List<Version> test) {
        return test.stream().map(one -> Objects.toString(one.report(), "")).collect(Collectors.toSet());
    }
}
