/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Saved-code dispensing arithmetic, single-step legacy quantity preview calculation, and product /
 * dispensing-unit classification helpers shared with {@code RxUtil}.
 *
 * <p>Decodes standalone saved frequency codes directly through {@link ScheduleParser} and
 * {@link ScheduleCombiner} without synthesizing directions text or running the full phrase grammar.
 * Full direction parsing stays in {@link SigParser}.
 *
 * @since 2026-12-25
 */
public final class SigDispense {

    private static final int MAX_FREQUENCY_LENGTH = 256;

    private SigDispense() {
    }

    /**
     * The number of days in a saved unit of length ({@code D}, {@code W}, or {@code M}).
     *
     * @param durationUnit String {@code D}, {@code W} or {@code M}, in any letter case; possibly {@code null}
     * @return double 1, 7 or 30, or 0 for any other text
     */
    public static double daysInDurationUnit(String durationUnit) {
        return Timetable.daysInUnit(durationUnit);
    }

    /**
     * How often a day a saved frequency code means, on average.
     *
     * @param frequency String saved code such as {@code BID} or {@code Q1Week}, possibly {@code null}
     * @return double administrations a day, or 0 when the code cannot be read
     */
    public static double dosesPerDay(String frequency) {
        Schedule schedule = scheduleOf(frequency);
        return schedule == null ? 0 : (double) schedule.times() / schedule.days();
    }

    /**
     * Whether a word in a product's strength means one unit of the product: {@code 500 mg/tablet}.
     *
     * @param word String the word in any letter case, possibly {@code null}
     * @return boolean {@code true} for tablets, puffs, drops and the like
     */
    public static boolean isCountedForm(String word) {
        return word != null && DoseUnit.isFormInAStrength(SigText.asciiLower(word));
    }

    /**
     * How long a quantity lasts when the dose is known exactly.
     *
     * @param quantity     String plain decimal quantity
     * @param dose         ExactAmount units at one time, for all places together
     * @param frequency    String saved frequency code
     * @param durationUnit String unit of the answer: {@code D}, {@code W} or {@code M}
     * @return String whole number of units, rounded down, or {@code null} when it cannot be calculated
     */
    public static String durationCoveredBy(String quantity, ExactAmount dose, String frequency, String durationUnit) {
        Schedule schedule = scheduleOf(frequency);
        int unitDays = Timetable.daysInUnit(durationUnit);
        if (quantity == null || quantity.isBlank() || dose == null || schedule == null
                || dose.compareValueTo(ExactAmount.ZERO) <= 0 || unitDays == 0) {
            return null;
        }
        BigDecimal parsed = ExactAmount.parseNonNegativeDecimal(quantity);
        if (parsed == null) {
            return null;
        }
        BigDecimal administrations = parsed.multiply(dose.denominator())
                .divide(dose.numerator(), 0, RoundingMode.FLOOR);
        return lengthOf(administrations, schedule, unitDays).toPlainString();
    }

    /**
     * How long a quantity lasts when the dose comes from the database, where it was stored as a rounded number.
     *
     * @param quantity     BigDecimal the quantity
     * @param dose         BigDecimal units at one time, for all places together
     * @param frequency    String saved frequency code
     * @param durationUnit String unit of the answer: {@code D}, {@code W} or {@code M}
     * @return String whole number of units, rounded down, or {@code null} when it cannot be calculated
     */
    public static String durationCoveredBy(BigDecimal quantity, BigDecimal dose, String frequency,
                                           String durationUnit) {
        Schedule schedule = scheduleOf(frequency);
        int unitDays = Timetable.daysInUnit(durationUnit);
        if (quantity == null || quantity.signum() < 0 || !ExactAmount.isWithinBounds(quantity)
                || dose == null || dose.signum() <= 0 || !ExactAmount.isWithinBounds(dose)
                || schedule == null || unitDays == 0) {
            return null;
        }
        BigDecimal administrations = wholeWhenNearly(quantity.divide(dose, MathContext.DECIMAL64));
        BigDecimal counted = schedule.days() == 1
                ? administrations : administrations.setScale(0, RoundingMode.FLOOR);
        return lengthOf(counted, schedule, unitDays).toPlainString();
    }

    /**
     * A saved weekly rate omits the actual weekdays. Only a supply of complete periods has an exact week count.
     *
     * @param quantity  BigDecimal number of units supplied
     * @param dose      ExactAmount units per administration, for all places together
     * @param frequency String saved weekly frequency code
     * @return String exact whole weeks, or {@code null} for a partial or unknown period
     */
    public static String wholeWeeksCoveredBy(BigDecimal quantity, ExactAmount dose, String frequency) {
        Schedule schedule = scheduleOf(frequency);
        if (schedule == null || schedule.days() % 7 != 0
                || quantity == null || quantity.signum() <= 0 || !ExactAmount.isWithinBounds(quantity)
                || dose == null || dose.compareValueTo(ExactAmount.ZERO) <= 0) {
            return null;
        }
        BigDecimal[] periods = quantity.multiply(dose.denominator())
                .divideAndRemainder(dose.numerator().multiply(BigDecimal.valueOf(schedule.times())));
        if (periods[1].signum() != 0) {
            return null;
        }
        BigDecimal weeks = periods[0].multiply(BigDecimal.valueOf(schedule.days() / 7));
        return weeks.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0
                ? null : weeks.toBigIntegerExact().toString();
    }

    /**
     * Maps a product's dosage form and strength context to the canonical administration unit used when redrawing
     * structured directions ({@code Tabs}, {@code Caps}, {@code Drops}, {@code mL}, {@code Patch}, {@code Puffs},
     * {@code Sprays}, {@code Supp}, {@code gm}), or empty string when no safe administration unit is known.
     *
     * @param product ProductContext the product, possibly {@code null}
     * @return String canonical administration unit label, or empty string (fail closed)
     */
    public static String administrationUnit(ProductContext product) {
        if (product == null) {
            return "";
        }
        ProductForm form = ProductForm.of(product);
        ProductStrength strength = ProductStrength.of(product);
        boolean hasVolume = strength.volume() != null
                || DoseUnit.isVolumeConcentrationUnitText(product.dosage())
                || DoseUnit.isVolumeConcentrationUnitText(product.unit());
        boolean hasActivity = DoseUnit.isActivityUnitText(product.dosage())
                || DoseUnit.isActivityUnitText(product.unit())
                || strength.ingredients().stream().anyMatch(part -> part.unit() == DoseUnit.INTERNATIONAL_UNIT);
        boolean meteredActuation = DoseUnit.isActuationUnitText(product.dosage())
                || DoseUnit.isActuationUnitText(product.unit());
        return form.administrationUnit(hasVolume, hasActivity, meteredActuation);
    }

    /**
     * Whether a DrugRef or written unit token represents a drug strength or concentration rather than an
     * administration count.
     *
     * @param unit String unit label, possibly {@code null}
     * @return boolean {@code true} for strength/concentration units such as {@code mg}, {@code µg}, {@code mg/5mL}
     */
    public static boolean isStrengthUnit(String unit) {
        return DoseUnit.isStrengthUnitText(unit);
    }

    /**
     * Whether {@code doseUnit} matches a simple (non-concentration, non-hourly) strength unit recorded on a
     * catalog product's {@code dosage} string (such as {@code "500.0mg"}, {@code "500 mg"}, {@code "1.0g"}, or
     * {@code "875.0mg 125.0mg"}), or on {@code catalogUnit} when {@code dosage} is blank.
     *
     * <p>Concentrations per volume (e.g. {@code "250.0mg/5.0ml"}, {@code "250 mg / 5 mL"}, {@code "100 units/mL"}),
     * percentage concentrations ({@code "1%"}), and hourly patch rates ({@code "25.0mcg/hr"}) return {@code false}.
     *
     * @param dosage      String catalog dosage strength text, possibly {@code null}
     * @param catalogUnit String catalog unit fallback used only when {@code dosage} is blank, possibly {@code null}
     * @param doseUnit    String candidate dose unit label to match, possibly {@code null}
     * @return boolean {@code true} when {@code doseUnit} matches a simple catalog strength unit
     */
    public static boolean matchesSimpleCatalogStrengthUnit(String dosage, String catalogUnit, String doseUnit) {
        DoseUnit target = DoseUnit.strengthUnitOf(doseUnit);
        if (target == null) {
            return false;
        }
        if (dosage != null && !dosage.isBlank()) {
            SigText text = SigText.of(dosage);
            if (text.tooLong()) {
                return false;
            }
            ProductStrength strength = ProductStrength.of(text.text());
            if (strength.volume() != null || strength.hourly()
                    || strength.ingredients().isEmpty() || strength.isNumberOnly()) {
                return false;
            }
            return strength.ingredients().stream().anyMatch(part -> part.unit() == target);
        }
        return DoseUnit.strengthUnitOf(catalogUnit) == target;
    }

    /**
     * Normalizes a dose or dispensing unit label into a canonical comparable token.
     *
     * @param unit String unit label, possibly {@code null}
     * @return String canonical comparable unit token
     */
    public static String comparableDispensingUnit(String unit) {
        return DoseUnit.comparableDispensingUnit(unit);
    }

    /**
     * Whether two dispensing or administration unit labels represent the same unit (including {@code squirt} and
     * {@code spray}, {@code gm} and {@code g}, {@code supp} and {@code suppository}, and {@code inhalations} and
     * {@code puff}).
     *
     * @param first  String first unit label, possibly {@code null}
     * @param second String second unit label, possibly {@code null}
     * @return boolean {@code true} when both represent the same unit
     */
    public static boolean isSameDispensingUnit(String first, String second) {
        return DoseUnit.isSameDispensingUnit(first, second);
    }

    /**
     * Single-step legacy preview inputs for {@link #dispenseAmount(DispenseRequest)}.
     *
     * @param dose              ExactAmount dose per administration at one site; must be positive
     * @param sites             int administration site multiplier ({@code 1} or {@code 2})
     * @param frequency         String frequency code or wording (e.g. {@code BID}, {@code Q4-6H}, {@code QOD})
     * @param dailyRateOverride ExactAmount optional clinic {@code ctl_frequency} daily rate (used for custom clinic
     *                          codes or the lower end of a ranged frequency such as {@code Q4-6H})
     * @param duration          ExactAmount course length value; must be positive
     * @param durationUnit      String duration unit ({@code D}, {@code W}, or {@code M})
     * @param storedDirections  String optional stored directions to preserve schedule basis (such as {@code Q24H}
     *                          stored under code {@code OD})
     * @param product           ProductContext optional product context for parsing {@code storedDirections}
     * @since 2026-12-25
     */
    public record DispenseRequest(
            ExactAmount dose,
            int sites,
            String frequency,
            ExactAmount dailyRateOverride,
            ExactAmount duration,
            String durationUnit,
            String storedDirections,
            ProductContext product) {
    }

    /**
     * Computes the exact unrounded rational dispensing amount for a single-step legacy editor preview using the
     * parser's own {@link Schedule}, {@link Course}, and {@link ExactAmount} arithmetic.
     *
     * @param request DispenseRequest dose, site, schedule, course, and optional stored-directions context
     * @return ExactAmount exact unrounded dispense amount, or {@code null} when incalculable or calendar-dependent
     */
    public static ExactAmount dispenseAmount(DispenseRequest request) {
        if (request == null || request.dose() == null || request.dose().compareValueTo(ExactAmount.ZERO) <= 0
                || (request.sites() != 1 && request.sites() != 2)
                || request.duration() == null || request.duration().compareValueTo(ExactAmount.ZERO) <= 0) {
            return null;
        }
        int unitDays = Timetable.daysInUnit(request.durationUnit());
        if (unitDays == 0) {
            return null;
        }
        Course course = Course.of(request.duration(), unitDays);
        if (course.days().isAbove(Timetable.LONGEST)) {
            return null;
        }
        String trimmedFreq = request.frequency() == null ? "" : request.frequency().strip();
        SigReading.Step stored = trimmedFreq.isEmpty() ? null : storedStep(request.storedDirections(), request.product());
        Schedule schedule = stored == null ? null : stored.schedule();
        if (schedule == null || !schedule.isConvertible() || !SigText.sameAscii(schedule.code(), trimmedFreq)) {
            schedule = scheduleOf(trimmedFreq);
        } else if (stored.course() != null && stored.course().days().sameValue(course.days())) {
            // Both "1 year" and "365 days" are stored as 365 D. Weekly dosing counts 52 or 53 doses respectively.
            course = stored.course();
        }
        ExactAmount administrations = administrationsForPreview(
                course, schedule, trimmedFreq, request.dailyRateOverride());
        if (administrations == null || administrations.compareValueTo(ExactAmount.ZERO) <= 0) {
            return null;
        }
        return request.dose().times(request.sites()).times(administrations);
    }

    private static final BigDecimal MAX_ROUNDING_TOLERANCE = new BigDecimal("0.01");

    private static BigDecimal wholeWhenNearly(BigDecimal administrations) {
        BigDecimal whole = administrations.setScale(0, RoundingMode.HALF_UP);
        BigDecimal rounding = administrations.movePointLeft(6).min(MAX_ROUNDING_TOLERANCE);
        return whole.subtract(administrations).abs().compareTo(rounding) <= 0 ? whole : administrations;
    }

    private static BigDecimal lengthOf(BigDecimal administrations, Schedule schedule, int unitDays) {
        return administrations.multiply(BigDecimal.valueOf(schedule.days()))
                .divide(BigDecimal.valueOf(schedule.times() * (long) unitDays), 0, RoundingMode.FLOOR)
                .min(BigDecimal.valueOf(Integer.MAX_VALUE));
    }

    private static ExactAmount administrationsForPreview(Course course, Schedule schedule, String frequency,
                                                         ExactAmount dailyRateOverride) {
        boolean hasOverride = dailyRateOverride != null && dailyRateOverride.compareValueTo(ExactAmount.ZERO) > 0;
        if (schedule == null) {
            return hasOverride ? course.days().times(dailyRateOverride) : null;
        }
        if (schedule.calendarDependent()) {
            return null;
        }
        if (hasOverride && isRangeFrequencyCode(frequency)) {
            ExactAmount scheduleRate = ExactAmount.fraction(schedule.times(), schedule.days());
            if (scheduleRate.isAbove(dailyRateOverride)) {
                ExactAmount raw = course.days().times(dailyRateOverride);
                if (schedule.isHourly()) {
                    BigDecimal ceil = raw.numerator().divide(raw.denominator(), 0, RoundingMode.CEILING);
                    return ExactAmount.of(ceil);
                }
                if (schedule.days() == 1) {
                    return raw;
                }
            }
        }
        return course.administrations(schedule);
    }

    private static boolean isRangeFrequencyCode(String frequency) {
        return frequency != null && (frequency.indexOf('-') >= 0 || frequency.indexOf('\u2013') >= 0);
    }

    private static SigReading.Step storedStep(String storedDirections, ProductContext product) {
        if (storedDirections == null || storedDirections.isBlank()) {
            return null;
        }
        SigText text = SigText.of(storedDirections);
        if (text.text().isBlank() || text.tooLong()) {
            return null;
        }
        ProductContext ctx = product == null ? ProductContext.ofForm("") : product;
        ProductForm form = ProductForm.of(ctx);
        ProductStrength strength = ProductStrength.of(ctx);
        SigTokens tokens = SigParser.tokenize(text.text(), ctx, strength);
        SigReading reading = SigStepComposer.compose(SigPhraseParser.parse(tokens, form));
        if (!reading.doubts().isEmpty() || reading.steps().size() != 1) {
            return null;
        }
        return reading.steps().getFirst();
    }

    /**
     * Decodes a standalone saved frequency code directly via {@link CycleParser}, {@link ScheduleParser}, and (for
     * two-part codes such as {@code BID 3 days weekly}, {@code twice weekly alternate weeks}, or
     * {@code Q1Week 21 days of 28}) {@link ScheduleCombiner#with}.
     */
    static Schedule scheduleOf(String frequency) {
        if (frequency == null) {
            return null;
        }
        String trimmed = frequency.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_FREQUENCY_LENGTH) {
            return null;
        }
        SigText normalized = SigText.of(trimmed);
        if (normalized.text().isBlank() || normalized.tooLong()) {
            return null;
        }
        SigTokens tokens = SigLexer.tokenize(normalized.text());
        if (tokens.size() == 0) {
            return null;
        }
        AmountParser amounts = new AmountParser(tokens, ProductForm.UNKNOWN);
        ScheduleParser schedules = new ScheduleParser(tokens, amounts);
        CycleParser cycles = new CycleParser(tokens, amounts, schedules);
        PhraseMatch<Schedule> first = readSchedulePart(cycles, schedules, 0);
        if (first == null || first.phrase().doubt() != null) {
            return null;
        }
        Schedule schedule;
        if (first.next() == tokens.size()) {
            schedule = first.phrase();
        } else {
            PhraseMatch<Schedule> second = readSchedulePart(cycles, schedules, first.next());
            if (second == null || second.next() != tokens.size() || second.phrase().doubt() != null) {
                return null;
            }
            schedule = ScheduleCombiner.with(first.phrase(), second.phrase());
        }
        return schedule == null || !schedule.isConvertible() ? null : schedule;
    }

    private static PhraseMatch<Schedule> readSchedulePart(CycleParser cycles, ScheduleParser schedules, int at) {
        PhraseMatch<Schedule> cycle = cycles.cycle(at);
        return cycle != null ? cycle : schedules.schedule(at);
    }
}
