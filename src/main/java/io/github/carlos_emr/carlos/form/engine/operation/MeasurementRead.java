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

import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;

/**
 * Reads measurements of named types. The unit of a value is in its measuring instruction, so a package says for each type which
 * instruction it expects, or that it takes any and in which unit its question is. When the chart has a type only with another
 * instruction, the clinician is told so. The number of a reading in another unit than the question never leaves here as a value,
 * so that no list, button or suggestion can take it over. The same is true of a result that its laboratory has corrected or
 * taken back.
 */
abstract class MeasurementRead extends ClinicalOperation {
    static final String INSTRUCTIONS = "instructions";
    /** Other instructions of clinics that mean the same as the one of the form. */
    static final String WORDINGS = "wordings";
    /** For types that are read with any instruction, the unit of the question that shows or takes the value. */
    static final String UNITS = "units";
    /** The units that a reading names, when they are not the one of the question. */
    static final String OTHER_UNIT = "otherUnit";
    /** Value and unit as they were filed, only to be shown. */
    static final String READING = "reading";
    /** What the laboratory says about its own result, see {@link ResultStatus}. */
    static final String STATUS = "status";
    /** What the clinician has to know beside the reading. */
    static final String REMARK = "remark";
    /** Accepts every instruction. */
    static final String ANY = "any";
    /** Accepts every instruction, because the values have no unit, for example a blood group. */
    private static final String UNITLESS = "unitless";
    /** So many types, so many instructions of one type, and so many remarks are named to the clinician. */
    static final int MOST_TOLD = 5;

    private final MeasurementManager measurements;
    private final MeasurementsExtDao details;
    private final ReportedLabResults laboratory;

    MeasurementRead(Contract contract, SecurityInfoManager security, MeasurementManager measurements, MeasurementsExtDao details, ReportedLabResults laboratory) {
        super(contract, security);
        this.measurements = measurements;
        this.details = details;
        this.laboratory = laboratory;
    }

    /** @throws IllegalArgumentException when not every type has its instruction */
    static void requireInstructions(Map<String, Object> values) {
        if (values.get("types") instanceof List<?> types && values.get(INSTRUCTIONS) instanceof List<?> instructions && types.size() != instructions.size()) {
            throw new IllegalArgumentException(INSTRUCTIONS + " needs one entry for each of the types");
        }
        requireWordings(values);
    }

    /** @throws IllegalArgumentException when a type is read with any instruction and nobody says in which unit the question is */
    static void requireUnits(Map<String, Object> values) {
        if (!(values.get(UNITS) instanceof List<?> units)) {
            if (values.get(INSTRUCTIONS) instanceof List<?> instructions && instructions.contains(ANY)) {
                throw new IllegalArgumentException(UNITS + " has to give the unit of the question for each of the types, because one is read with \"" + ANY + '"');
            }
            return;
        }
        if (values.get("types") instanceof List<?> types && types.size() != units.size()) throw new IllegalArgumentException(UNITS + " needs one entry for each of the types");
        for (var unit : units) {
            if (!String.valueOf(unit).isEmpty() && !MeasurementUnits.isKnown(String.valueOf(unit))) {
                throw new IllegalArgumentException(UNITS + " has \"" + unit + "\", which CARLOS cannot compare. An empty text leaves it open");
            }
        }
    }

    /** @throws IllegalArgumentException when an entry does not name a type and an instruction */
    static void requireWordings(Map<String, Object> values) {
        for (var row : wordings(values)) {
            if (!(row.get("type") instanceof String type) || type.isBlank() || !(row.get("instruction") instanceof String instruction) || row.size() > 2) {
                throw new IllegalArgumentException(WORDINGS + " needs a type and an instruction in each entry");
            }
            if (ANY.equals(instruction) || UNITLESS.equals(instruction)) throw new IllegalArgumentException(WORDINGS + " needs instructions of clinics");
        }
    }

    private static List<Map<?, ?>> wordings(Map<String, Object> values) {
        return values.get(WORDINGS) instanceof List<?> rows ? rows.stream().<Map<?, ?>>map(row -> (Map<?, ?>) row).toList() : List.of();
    }

    /** Whether readings with another unit than the package expects can be among the result. */
    static boolean leavesUnitOpen(Map<String, Object> fixed) {
        return !(fixed.get(INSTRUCTIONS) instanceof List<?> instructions) || instructions.contains(ANY);
    }

    /** Without a unit to compare, a value has to be shown as it was filed. */
    static Map<String, String> explanations(Map<String, Object> fixed) {
        return leavesUnitOpen(fixed) && unitsOfAny(fixed).anyMatch(String::isEmpty) ? Map.of("value", READING) : Map.of();
    }

    static Map<String, String> otherUnits(Map<String, Object> fixed) {
        return leavesUnitOpen(fixed) && unitsOfAny(fixed).anyMatch(unit -> !unit.isEmpty()) ? Map.of("value", OTHER_UNIT) : Map.of();
    }

    /** What a package does not say is open. */
    private static Stream<String> unitsOfAny(Map<String, Object> fixed) {
        if (!(fixed.get(UNITS) instanceof List<?> units)) return Stream.of("");
        return IntStream.range(0, units.size()).filter(at -> !(fixed.get(INSTRUCTIONS) instanceof List<?> instructions) || ANY.equals(instructions.get(at)))
                .mapToObj(at -> (String) units.get(at));
    }

    /** Small and capital letters, blanks and a full stop at the end make no other instruction. Nothing else is taken for the same. */
    static boolean isSame(String instruction, String other) {
        return plain(instruction).equalsIgnoreCase(plain(other));
    }

    private static String plain(String stored) {
        var text = instruction(stored).replaceAll("\\s+", " ");
        return text.endsWith(".") ? text.substring(0, text.length() - 1).strip() : text;
    }

    /** As the tables compare it: capital letters, accents and blanks at the end make no other type. */
    static boolean isSameType(String type, String other) {
        return typeKey(type).equals(typeKey(other));
    }

    private static String typeKey(String type) {
        return StringUtils.stripAccents(type).stripTrailing().toUpperCase(Locale.ROOT);
    }

    /** For the clinician, as an argument of a sentence. */
    static OperationResult.Remark quoted(String stored) {
        var text = instruction(stored);
        return text.isEmpty() ? OperationResult.Remark.of("noUnit") : OperationResult.Remark.quoted(text);
    }

    /** Without an instruction the text is empty, as the tables of measurements have it. */
    static String instruction(String stored) {
        return Objects.requireNonNullElse(Row.blankToNull(stored), "");
    }

    /** Newest first, and those without a time last. Equal times are told apart by the time of entry and the identifier. */
    static Comparator<ChartReading> newestBy(Function<ChartReading, Date> time) {
        var latestFirst = Comparator.nullsLast(Comparator.<Date>reverseOrder());
        return Comparator.comparing(time, latestFirst).thenComparing(MeasurementRead::entered, latestFirst).thenComparing(reading -> reading.measurement().getId(), Comparator.reverseOrder());
    }

    static Date entered(ChartReading reading) {
        return reading.measurement().getCreateDate();
    }

    /**
     * One type, and the instructions it can be measured with.
     *
     * @param instructions the one of the form first, then its other wordings. An empty text stands for those without one
     * @param unit the one of the question: what the package says, otherwise what the instruction of the form names. Empty when nobody says it
     */
    record Wanted(String type, List<String> instructions, String unit) {
        static Wanted of(String type, String instruction, Input input) {
            return of(type, instruction, "", input);
        }

        private static Wanted of(String type, String instruction, String unit, Input input) {
            return new Wanted(type, Stream.concat(Stream.of(instruction(instruction)), wordings(input.values()).stream()
                    .filter(row -> isSameType(type, String.valueOf(row.get("type")).strip())).map(row -> (String) row.get("instruction"))).toList(),
                    unit.isEmpty() ? MeasurementUnits.named(instruction(instruction)) : unit);
        }

        boolean takesAny() {
            return instructions.contains(ANY);
        }

        boolean names(String stored) {
            return instructions.stream().anyMatch(one -> isSame(one, stored));
        }

        boolean fits(String stored) {
            return takesAny() || instructions.contains(UNITLESS) || names(stored);
        }

        boolean fits(Measurement reading) {
            return reading.getType() != null && isSameType(type, reading.getType()) && fits(reading.getMeasuringInstruction());
        }

        /** @return the unit of the laboratory or those that the reading names, or null when its value is one for the question */
        String otherUnit(ChartReading reading) {
            if (unit.isEmpty()) return null;
            var stored = instruction(reading.measurement().getMeasuringInstruction());
            if (reading.unit() == null) return takesAny() ? MeasurementUnits.other(unit, stored) : null;
            if (MeasurementUnits.isOther(unit, reading.unit())) return reading.unit();
            return takesAny() ? MeasurementUnits.other(unit, stored + ' ' + reading.unit()) : null;
        }

        /** Whether nobody can tell that the unit of the laboratory is the one of the question. A package can leave that open. */
        boolean isUnsettled(String laboratory) {
            if (laboratory == null || !unit.isEmpty() && MeasurementUnits.isKnown(laboratory)) return false;
            if (takesAny()) return !unit.isEmpty();
            var own = instructions.getFirst();
            // The mmol of mmol/L is another unit.
            return !own.isEmpty() && !own.equals(UNITLESS) && !Pattern.compile("(?<![\\p{L}/])" + Pattern.quote(plain(laboratory)) + "(?![\\p{L}/])", Pattern.CASE_INSENSITIVE).matcher(plain(own)).find();
        }
    }

    /** A type can be asked for with several instructions. */
    static Set<Wanted> wanted(Input input) {
        var types = input.column("types");
        var instructions = input.column(INSTRUCTIONS);
        var units = input.column(UNITS);
        var wanted = new LinkedHashSet<Wanted>();
        for (int i = 0; i < types.size(); i++) {
            if (Row.blankToNull(types.get(i)) != null) wanted.add(Wanted.of(types.get(i).strip(), instructions.get(i), units.isEmpty() ? "" : units.get(i), input));
        }
        return wanted;
    }

    /**
     * All readings of the types are compared, because a result with another instruction can correct one of these.
     *
     * @param choosesOne whether the form gets only one result of a type, so that nothing may be left to chance
     */
    List<ChartReading> readings(OperationContext context, Set<Wanted> wanted, boolean choosesOne) {
        var all = ofTypes(context, wanted);
        if (all.isEmpty()) return List.of();
        var details = ReadingDetails.of(this.details, all);
        var fitting = all.stream().filter(reading -> wanted.stream().anyMatch(one -> one.fits(reading)))
                .collect(Collectors.toMap(reading -> reading.getId().toString(), Function.identity(), (first, _) -> first, LinkedHashMap::new));
        // No laboratory can correct what the clinic measured itself.
        var results = all.stream().filter(reading -> details.isReported(reading) || details.text(reading, ResultStatus.KEY) != null).map(reading -> {
            var time = details.observed(reading);
            return new ResultVersions.Version(reading.getId().toString(), typeKey(reading.getType()), details.text(reading, ReadingDetails.CODE), time == null ? null : time.getTime(),
                    Row.blankToNull(reading.getDataField()), details.text(reading, ReadingDetails.UNIT), ResultStatus.of(details.text(reading, ResultStatus.KEY)), details.text(reading, ReadingDetails.REPORT));
        }).toList();
        var objections = new HashMap<>(ResultVersions.objections(results, laboratory::messages, context.zone()));
        if (choosesOne) objections.putAll(ResultVersions.choices(results.stream()
                .filter(one -> fitting.containsKey(one.id()) && !one.status().isWithdrawn() && !objections.containsKey(one.id())).toList()));
        return fitting.entrySet().stream().map(one -> ChartReading.of(one.getValue(), details, objections.get(one.getKey()))).toList();
    }

    /** How many readings of these types have no date. */
    long undated(OperationContext context, Set<Wanted> wanted) {
        var fitting = ofTypes(context, wanted).stream().filter(reading -> wanted.stream().anyMatch(one -> one.fits(reading))).toList();
        var found = ReadingDetails.of(details, fitting);
        return fitting.stream().filter(reading -> found.observed(reading) == null).count();
    }

    /** @param undated how many are left out, because nobody knows whether they belong to the days that were asked for */
    static List<OperationResult.Remark> withUndated(List<OperationResult.Remark> told, long undated) {
        if (undated == 0) return told;
        return Stream.concat(told.stream(), Stream.of(undated == 1 ? OperationResult.Remark.of("readingUndated") : OperationResult.Remark.of("readingsUndated", undated))).toList();
    }

    List<Measurement> ofTypes(OperationContext context, Collection<Wanted> wanted) {
        return wanted.isEmpty() ? List.of() : measurements.getMeasurementByType(context.user(), context.demographicNo(), wanted.stream().map(Wanted::type).distinct().toList());
    }

    /** A form can show or take over no more than the value, so the remarks are told here as well. */
    @Override
    List<OperationResult.Remark> unshown(OperationContext context, Input input, List<Map<String, Object>> rows) throws OperationFailure {
        var told = new ArrayList<>(withOtherInstructions(context, input, rows));
        var remarks = rows.stream().filter(row -> row.containsKey(REMARK)).map(MeasurementRead::remark).toList();
        remarks.stream().limit(MOST_TOLD).forEach(told::add);
        if (remarks.size() > MOST_TOLD) told.add(OperationResult.Remark.of("result.more", remarks.size() - MOST_TOLD));
        return told;
    }

    /** The number of a withdrawn result is not repeated: it can be the one of another patient. */
    private static OperationResult.Remark remark(Map<String, Object> row) {
        var reading = Stream.of(row.get("type"), ResultStatus.WITHDRAWN.equals(row.get(STATUS)) ? null : row.get(READING)).filter(Objects::nonNull).map(Object::toString)
                .collect(Collectors.joining(" "));
        return OperationResult.Remark.of("readingRemark", row.containsKey("date") ? OperationResult.Remark.of("readingDay", reading, row.get("date")) : reading, row.get(REMARK));
    }

    /** No row must not look like no reading in the chart, when there is one with another instruction. */
    private List<OperationResult.Remark> withOtherInstructions(OperationContext context, Input input, List<Map<String, Object>> rows) throws OperationFailure {
        var shown = rows.stream().map(row -> typeKey((String) row.get("type"))).collect(Collectors.toSet());
        var types = new LinkedHashMap<String, List<Wanted>>();
        for (var one : wanted(input)) types.computeIfAbsent(typeKey(one.type()), _ -> new ArrayList<>()).add(one);
        int asked = types.size();
        types.keySet().removeAll(shown);
        var stored = ofTypes(context, types.values().stream().flatMap(List::stream).toList()).stream().collect(Collectors.groupingBy(reading -> typeKey(reading.getType())));
        var told = types.entrySet().stream().map(type -> otherInstructions(type.getValue(), stored.getOrDefault(type.getKey(), List.of()))).filter(Objects::nonNull).toList();
        // Nothing else was asked for, so the value exists and is not available.
        if (asked == 1 && !told.isEmpty()) throw new OperationFailure(told.getFirst());
        if (told.size() <= MOST_TOLD) return told;
        return Stream.concat(told.stream().limit(MOST_TOLD), Stream.of(OperationResult.Remark.of("measurementOtherMore", told.size() - MOST_TOLD))).toList();
    }

    /** Null when the chart has no reading of the type, or one that fits and was left out for another reason, such as its day. */
    private static OperationResult.Remark otherInstructions(List<Wanted> wanted, List<Measurement> readings) {
        if (readings.isEmpty() || readings.stream().anyMatch(reading -> wanted.stream().anyMatch(one -> one.fits(reading)))) return null;
        return OperationResult.Remark.of("measurementOther", wanted.getFirst().type(), quoted(readings.stream().map(Measurement::getMeasuringInstruction)),
                quoted(wanted.getFirst().instructions().getFirst()));
    }

    static List<OperationResult.Remark> quoted(Stream<String> instructions) {
        return instructions.map(MeasurementRead::instruction).distinct().sorted(Comparator.comparing(String::isEmpty).thenComparing(Comparator.naturalOrder())).limit(MOST_TOLD)
                .map(MeasurementRead::quoted).toList();
    }

    /**
     * The unit stands with results that a laboratory sent. For others the measuring instruction tells it. The type is the
     * one of the package, so that it finds a reading that an earlier program filed as {@code Wt} beside those with {@code WT}.
     */
    List<Map<String, Object>> rows(Set<Wanted> wanted, List<ChartReading> readings, boolean more) {
        if (readings.isEmpty()) return List.of();
        return readings.stream().map(one -> {
            var reading = one.measurement();
            var asked = wanted.stream().filter(type -> type.fits(reading)).findFirst().orElseThrow();
            var other = asked.otherUnit(one);
            boolean isOffered = one.objection() == null;
            return new Row().text("type", asked.type()).text("value", other == null && isOffered ? reading.getDataField() : null).text(OTHER_UNIT, other).text(READING, one.reading())
                    .text("unit", one.unit()).text("instruction", Row.blankToNull(reading.getMeasuringInstruction())).text(STATUS, one.status() == null ? null : one.status().name())
                    .put(REMARK, ChartReading.both(isOffered ? aboutUnit(asked, one.unit(), other) : null, one.remark()))
                    .date("date", one.observed()).text("time", Row.time(one.observed()))
                    .date("entered", reading.getCreateDate()).text("comments", reading.getComments()).text("id", reading.getId().toString()).put("more", more ? true : null).map();
        }).toList();
    }

    /** A package that takes any instruction reads the other unit itself, see {@link #OTHER_UNIT}. */
    private static OperationResult.Remark aboutUnit(Wanted asked, String laboratory, String other) {
        if (other != null) return asked.takesAny() ? null : ChartReading.notOffered(OperationResult.Remark.of("result.otherUnit", other, asked.unit()));
        return asked.isUnsettled(laboratory) ? OperationResult.Remark.of("result.unitNotCompared", OperationResult.Remark.quoted(laboratory)) : null;
    }
}
