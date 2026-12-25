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

/**
 * Reads the written directions of a prescription. The package description explains the stages.
 *
 * @since 2026-12-15
 */
public final class SigParser {

    private SigParser() {
    }

    /**
     * Whether the selected product supplies a strength with a unit, on file or in a typed name.
     *
     * @param product ProductContext the product before or after an edit
     * @return boolean whether an amount and its unit are known
     */
    public static boolean hasKnownStrength(ProductContext product) {
        ProductStrength strength = ProductStrength.of(product);
        return !strength.ingredients().isEmpty() && !strength.isNumberOnly();
    }

    /**
     * A length of treatment as the card shows it: {@code 4} and {@code W}.
     *
     * @param amount String length number
     * @param unit   String length unit ({@code D}, {@code W}, or {@code M})
     */
    public record Length(String amount, String unit) {
    }

    /**
     * How long a quantity lasts at the highest use that the directions allow.
     *
     * @param written  String the directions as typed
     * @param product  ProductContext the product they are for
     * @param quantity BigDecimal units of the product
     * @return Length the whole days, weeks or months, or {@code null} when the directions do not tell
     */
    public static Length lengthCoveredBy(String written, ProductContext product, java.math.BigDecimal quantity) {
        SigText text = SigText.of(written);
        if (text.text().isBlank() || text.tooLong() || quantity == null || quantity.signum() <= 0) {
            return null;
        }
        ProductForm form = ProductForm.of(product);
        ProductStrength strength = ProductStrength.of(product);
        SigTokens tokens = MisspeltWords.mended(CombinedStrengths.joined(
                ProductNames.of(product, strength).removedFrom(SigLexer.tokenize(text.text())), strength));
        SigAnswerComposer.Length length = SigAnswerComposer.lengthCoveredBy(tokens,
                SigStepComposer.compose(SigPhraseParser.parse(tokens, form)),
                product, form, strength, ExactAmount.of(quantity));
        return length == null ? null : new Length(length.amount(), length.unit());
    }

    /**
     * Reads directions for a product.
     *
     * @param written String the directions as typed; may be {@code null}
     * @param product ProductContext the product they are for
     * @return ParsedSig what they come to
     */
    public static ParsedSig parse(String written, ProductContext product) {
        SigText text = SigText.of(written);
        if (text.text().isBlank()) {
            return ParsedSig.EMPTY;
        }
        if (text.tooLong()) {
            return ParsedSig.TOO_LONG;
        }
        ProductForm form = ProductForm.of(product);
        ProductStrength strength = ProductStrength.of(product);
        SigTokens tokens = MisspeltWords.mended(CombinedStrengths.joined(
                ProductNames.of(product, strength).removedFrom(SigLexer.tokenize(text.text())), strength));
        SigPhraseParser.Result parsed = SigPhraseParser.parseWithSkipped(tokens, form);
        SigReading reading = SigStepComposer.compose(parsed.phrases());
        return SigAnswerComposer.compose(tokens, reading, product, form, strength, parsed.skipped());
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
        java.math.BigDecimal parsed;
        try {
            parsed = new java.math.BigDecimal(quantity.strip());
        } catch (NumberFormatException _) {
            return null;
        }
        if (parsed.signum() < 0) {
            return null;
        }
        java.math.BigDecimal administrations = parsed.multiply(dose.denominator())
                .divide(dose.numerator(), 0, java.math.RoundingMode.FLOOR);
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
    public static String durationCoveredBy(java.math.BigDecimal quantity, java.math.BigDecimal dose, String frequency,
            String durationUnit) {
        Schedule schedule = scheduleOf(frequency);
        int unitDays = Timetable.daysInUnit(durationUnit);
        if (quantity == null || quantity.signum() < 0 || dose == null || schedule == null
                || dose.signum() <= 0 || unitDays == 0) {
            return null;
        }
        java.math.BigDecimal administrations = wholeWhenNearly(quantity.divide(dose, java.math.MathContext.DECIMAL64));
        java.math.BigDecimal counted = schedule.days() == 1
                ? administrations : administrations.setScale(0, java.math.RoundingMode.FLOOR);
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
    public static String wholeWeeksCoveredBy(java.math.BigDecimal quantity, ExactAmount dose, String frequency) {
        Schedule schedule = scheduleOf(frequency);
        if (schedule == null || schedule.days() % 7 != 0 || quantity == null || quantity.signum() <= 0
                || dose == null || dose.compareValueTo(ExactAmount.ZERO) <= 0) {
            return null;
        }
        java.math.BigDecimal[] periods = quantity.multiply(dose.denominator())
                .divideAndRemainder(dose.numerator().multiply(java.math.BigDecimal.valueOf(schedule.times())));
        if (periods[1].signum() != 0) {
            return null;
        }
        java.math.BigDecimal weeks = periods[0].multiply(java.math.BigDecimal.valueOf(schedule.days() / 7));
        return weeks.compareTo(java.math.BigDecimal.valueOf(Integer.MAX_VALUE)) > 0
                ? null : weeks.toBigIntegerExact().toString();
    }

    private static java.math.BigDecimal wholeWhenNearly(java.math.BigDecimal administrations) {
        java.math.BigDecimal whole = administrations.setScale(0, java.math.RoundingMode.HALF_UP);
        java.math.BigDecimal rounding = administrations.movePointLeft(6);
        return whole.subtract(administrations).abs().compareTo(rounding) <= 0 ? whole : administrations;
    }

    private static java.math.BigDecimal lengthOf(java.math.BigDecimal administrations, Schedule schedule, int unitDays) {
        return administrations.multiply(java.math.BigDecimal.valueOf(schedule.days()))
                .divide(java.math.BigDecimal.valueOf(schedule.times() * (long) unitDays), 0,
                        java.math.RoundingMode.FLOOR)
                .min(java.math.BigDecimal.valueOf(Integer.MAX_VALUE));
    }

    private static final int MAX_FREQUENCY_LENGTH = 256;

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
     * Computes the exact unrounded rational dispensing amount for a single-step legacy editor preview using the
     * parser's own {@link Schedule}, {@link Course}, and {@link ExactAmount} arithmetic.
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
     * @return ExactAmount exact unrounded dispense amount, or {@code null} when incalculable or calendar-dependent
     */
    public static ExactAmount dispenseAmount(ExactAmount dose, int sites, String frequency,
                                             ExactAmount dailyRateOverride, ExactAmount duration, String durationUnit,
                                             String storedDirections, ProductContext product) {
        if (dose == null || dose.compareValueTo(ExactAmount.ZERO) <= 0
                || (sites != 1 && sites != 2)
                || duration == null || duration.compareValueTo(ExactAmount.ZERO) <= 0) {
            return null;
        }
        int unitDays = Timetable.daysInUnit(durationUnit);
        if (unitDays == 0) {
            return null;
        }
        Course course = Course.of(duration, unitDays);
        if (course.days().isAbove(Timetable.LONGEST)) {
            return null;
        }
        String trimmedFreq = frequency == null ? "" : frequency.strip();
        Schedule schedule = storedScheduleMatching(storedDirections, trimmedFreq, product);
        if (schedule == null && !trimmedFreq.isEmpty()) {
            schedule = scheduleOf(trimmedFreq);
        }
        ExactAmount administrations = administrationsForPreview(course, schedule, trimmedFreq, dailyRateOverride);
        if (administrations == null || administrations.compareValueTo(ExactAmount.ZERO) <= 0) {
            return null;
        }
        return dose.times(sites).times(administrations);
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
                    java.math.BigDecimal ceil = raw.numerator().divide(raw.denominator(), 0,
                            java.math.RoundingMode.CEILING);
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

    private static Schedule storedScheduleMatching(String storedDirections, String frequency, ProductContext product) {
        if (storedDirections == null || storedDirections.isBlank() || frequency.isEmpty()) {
            return null;
        }
        SigText text = SigText.of(storedDirections);
        if (text.text().isBlank() || text.tooLong()) {
            return null;
        }
        ProductContext ctx = product == null ? ProductContext.ofForm("") : product;
        ProductForm form = ProductForm.of(ctx);
        ProductStrength strength = ProductStrength.of(ctx);
        SigTokens tokens = MisspeltWords.mended(CombinedStrengths.joined(
                ProductNames.of(ctx, strength).removedFrom(SigLexer.tokenize(text.text())), strength));
        SigReading reading = SigStepComposer.compose(SigPhraseParser.parse(tokens, form));
        if (reading.steps().size() != 1) {
            return null;
        }
        Schedule stored = reading.steps().getFirst().schedule();
        if (stored == null || !stored.isConvertible() || !SigText.sameAscii(stored.code(), frequency)) {
            return null;
        }
        return stored;
    }

    private static Schedule scheduleOf(String frequency) {
        if (frequency == null) {
            return null;
        }
        String trimmed = frequency.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_FREQUENCY_LENGTH) {
            return null;
        }
        SigTokens tokens = SigLexer.tokenize("1 tab " + trimmed);
        SigReading reading = SigStepComposer.compose(SigPhraseParser.parse(tokens, ProductForm.of("")));
        SigReading.Step only = reading.steps().getFirst();
        Schedule schedule = reading.doubts().isEmpty() && reading.steps().size() == 1 && only.course() == null
                ? only.schedule() : null;
        return schedule == null || !schedule.isConvertible() ? null : schedule;
    }
}
