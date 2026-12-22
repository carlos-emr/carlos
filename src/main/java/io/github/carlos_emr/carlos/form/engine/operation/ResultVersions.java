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

import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.Remark;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Which of several results of one test counts after its laboratory has corrected one or taken it back. A report that CARLOS recognises
 * as a version of an earlier one replaces it. Otherwise both results stay, and the first one still looks final.
 */
final class ResultVersions {
    /**
     * One result as one report gives it.
     *
     * @param time when the test was done, or null. Results of other times are other results
     * @param value null when it must not be repeated beside another one
     * @param unit or null when nobody names it
     * @param report number of the report, or null
     */
    record Version(String id, String test, Object time, String value, String unit, ResultStatus status, String report) {
        private boolean isLike(Version other) {
            return value != null && value.equals(other.value) && (unit == null || other.unit == null || MeasurementRead.isSame(unit, other.unit));
        }

        private String reading() {
            return value == null || unit == null ? value : value + ' ' + unit;
        }

        @Override
        public String toString() {
            return "Version[" + id + "]";
        }
    }

    /**
     * Why a result does not count.
     *
     * @param status of the result that speaks against it
     * @param reading value and unit of that result, or null
     * @param isClear false when nobody can tell which one counts
     */
    record Objection(ResultStatus status, String reading, boolean isClear) {
        /** Part of a sentence. */
        Remark reason() {
            if (status.isWithdrawn()) return isClear ? Remark.of("result.laterMarked", status.quoted()) : Remark.of("result.alsoMarked", status.quoted());
            var other = reading == null ? Remark.of("result.another") : Remark.quoted(reading);
            if (!isClear) return status.isCorrected() ? Remark.of("result.unclearCorrected", other) : Remark.of("result.unclear", other);
            if (!status.isCorrected()) return Remark.of("result.later", other);
            return reading == null ? Remark.of("result.corrected") : Remark.of("result.correctedTo", other);
        }

        @Override
        public String toString() {
            return "Objection[" + status.name() + "]";
        }
    }

    private ResultVersions() {
    }

    /**
     * @param sent finds when these reports were sent. It is only asked when that matters. Which report arrived first says nothing
     * @return by identifier, why a result does not count. Those that the laboratory itself withdrew are not among them
     */
    static Map<String, Objection> objections(Collection<Version> results, Function<Set<String>, Map<String, LocalDateTime>> sent) {
        var changed = results.stream().filter(one -> one.time() != null).collect(Collectors.groupingBy(one -> List.of(one.test(), one.time()), LinkedHashMap::new, Collectors.toList()))
                .values().stream().filter(same -> same.size() > 1 && same.stream().anyMatch(one -> one.status().isWithdrawn() || one.status().isCorrected())).toList();
        if (changed.isEmpty()) return Map.of();
        var dates = sent.apply(changed.stream().flatMap(List::stream).map(Version::report).filter(Objects::nonNull).collect(Collectors.toSet()));
        var objections = new HashMap<String, Objection>();
        for (var same : changed) {
            var ordered = ordered(same, dates);
            var counting = ordered.isEmpty() ? List.<Version>of() : last(ordered);
            // No laboratory goes back from a corrected result to one that is only final.
            boolean isClear = !ordered.isEmpty() && (counting.isEmpty() || counting.getFirst().status().isCorrected() || ordered.stream().noneMatch(one -> one.status().isCorrected()));
            for (var one : same) {
                if (one.status().isWithdrawn()) continue;
                var objection = isClear ? objection(one, ordered, counting) : doubt(one, same);
                if (objection != null) objections.put(one.id(), objection);
            }
        }
        return objections;
    }

    /**
     * In the order in which the laboratory sent them, or nothing when that is not known. A result that is sent again counts from its
     * first time, so that a late copy never replaces a correction.
     */
    private static List<Version> ordered(List<Version> same, Map<String, LocalDateTime> sent) {
        var reports = same.stream().map(Version::report).distinct().toList();
        if (reports.size() == 1) return same;
        var times = reports.stream().map(report -> report == null ? null : sent.get(report)).filter(Objects::nonNull).distinct().count();
        if (times < reports.size()) return List.of();
        var known = new HashSet<List<Object>>();
        return same.stream().sorted(Comparator.comparing(one -> sent.get(one.report()))).filter(one -> known.add(Arrays.asList(one.status(), one.reading()))).toList();
    }

    /** What the laboratory said last, or nothing when that was to take the result back. */
    private static List<Version> last(List<Version> ordered) {
        var report = ordered.getLast().report();
        var last = ordered.stream().filter(one -> Objects.equals(one.report(), report) && !one.status().isWithdrawn()).toList();
        var corrected = last.stream().filter(one -> one.status().isCorrected()).toList();
        return corrected.isEmpty() ? last : corrected;
    }

    private static Objection objection(Version one, List<Version> ordered, List<Version> counting) {
        if (counting.isEmpty()) return new Objection(ordered.getLast().status(), null, true);
        if (counting.contains(one) || counting.stream().anyMatch(one::isLike)) return null;
        return new Objection(counting.getFirst().status(), counting.getFirst().reading(), true);
    }

    /** Equal values leave no doubt, whichever report counts. */
    private static Objection doubt(Version one, List<Version> same) {
        return same.stream().filter(other -> other != one && (other.status().isWithdrawn() || !one.isLike(other)))
                .min(Comparator.comparing((Version other) -> !other.status().isWithdrawn()).thenComparing(other -> !other.status().isCorrected()))
                .map(other -> new Objection(other.status(), other.status().isWithdrawn() ? null : other.reading(), false)).orElse(null);
    }
}
