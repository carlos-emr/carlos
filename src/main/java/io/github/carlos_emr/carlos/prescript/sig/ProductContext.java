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
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Immutable snapshot of medication product metadata used during SIG parsing and dispense
 * calculation, decoupling the {@code prescript.sig} parser from stateful prescription beans.
 *
 * @param drugForm   String dosage form of the selected product (e.g. {@code "TABLET"}, {@code "OPHTHALMIC SOLUTION"})
 * @param dosage     String staged product strength text (e.g. {@code "500.0mg"}, {@code "250.0mg/5.0ml"})
 * @param unit       String stored administered-dose unit (e.g. {@code "gm"})
 * @param unitName   String dispensing unit typed on the quantity field (e.g. {@code "bottles"}, {@code "mL"})
 * @param quantity   String currently recorded quantity text, used to infer duration when omitted
 * @param route      String existing recorded route on the prescription
 * @param customNote boolean {@code true} when the prescription is a free-text custom note
 * @since 2026-12-15
 */
public record ProductContext(
        String drugForm,
        String dosage,
        String unit,
        String unitName,
        String quantity,
        String route,
        boolean customNote) {

    /** Empty product context with no drug metadata. */
    public static final ProductContext EMPTY = new ProductContext("", "", "", "", "", "", false);

    /** Maximum units per administration allowed when converting strength to dispensable units. */
    public static final BigDecimal MAX_UNITS_PER_DOSE = BigDecimal.valueOf(20);

    private static final Pattern WHITESPACE_RUN = Pattern.compile("\\s++");
    private static final Pattern NUMERIC_COMMA = Pattern.compile("[0-9],[0-9]");
    private static final Pattern TABLET_FORM = Pattern.compile("tab", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNSPLITTABLE_TABLET = Pattern.compile(
            "release|enteric|disintegrat|sublingual|buccal|effervescent|\\b(?:XR|XL|ER|SR|CR|MR|DR|EC)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TABLET_OR_CAPSULE_FORM = Pattern.compile("tab|cap", Pattern.CASE_INSENSITIVE);
    private static final Pattern TOPICAL_FORM = Pattern.compile(
            "\\b(?:cream|ointment|gel|lotion|paste|foam)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern LIQUID_FORM = Pattern.compile(
            "\\b(?:solution|suspension|syrup|elixir|liquid|emulsion|tincture)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern VOLUME_OR_RATE = Pattern.compile(
            "(?:/|per\\b)\\s*+(?:(?:[0-9]++(?:\\.[0-9]++)?+|\\.[0-9]++)\\s*+)?(?:ml|millilit(?:re|er)s?|lit(?:re|er)s?|l|h|hrs?|hours?|days?)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PRODUCT_STRENGTH = Pattern.compile(
            "(?<![\\d.,])(\\d++(?:\\.\\d++)?+|\\.\\d++)\\s*+(international\\s++units?+|[a-z\u00b5\u03bc]++)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Set<String> GRAM_WORDS = Set.of("g", "gm", "gms", "gram", "grams");
    private static final Set<String> METERED_UNITS = Set.of(
            "act", "actuation", "actuations", "dose", "doses", "puff", "puffs", "spray", "sprays",
            "inh", "inhalation", "inhalations", "blister", "blisters", "metered dose");

    /**
     * Normalizes {@code null} string components to empty strings.
     */
    public ProductContext {
        drugForm = drugForm == null ? "" : drugForm;
        dosage = dosage == null ? "" : dosage;
        unit = unit == null ? "" : unit;
        unitName = unitName == null ? "" : unitName;
        quantity = quantity == null ? "" : quantity;
        route = route == null ? "" : route;
    }

    /**
     * Convenience factory for contexts where only the dosage form is known (such as eye clarification checks).
     *
     * @param drugForm String dosage form, possibly {@code null}
     * @return ProductContext context populated only with {@code drugForm}
     */
    public static ProductContext ofForm(String drugForm) {
        return new ProductContext(drugForm, "", "", "", "", "", false);
    }

    /**
     * Returns {@code true} when a dispensing unit was explicitly recorded on the quantity field
     * (excluding blank or literal {@code "null"}).
     *
     * @return boolean {@code true} when a non-empty dispensing unit is set
     */
    public boolean hasQuantityUnit() {
        String trimmed = unitName.trim();
        return !trimmed.isEmpty() && !"null".equalsIgnoreCase(trimmed);
    }

    /**
     * Returns {@code true} when the product is a cream, ointment, gel, lotion, paste, or foam
     * (and not a tablet or capsule), so gram amounts represent administered doses.
     *
     * @return boolean {@code true} for topical semi-solid products
     */
    public boolean isTopicalProduct() {
        return !drugForm.isEmpty()
                && TOPICAL_FORM.matcher(drugForm).find()
                && !TABLET_OR_CAPSULE_FORM.matcher(drugForm).find();
    }

    /**
     * Returns {@code true} when the product is a tablet or capsule with a single strength in
     * international units (such as vitamin D tablets).
     *
     * @return boolean {@code true} for oral solid IU products
     */
    public boolean isSolidProductInInternationalUnits() {
        if (dosage.isEmpty() || drugForm.isEmpty() || dosage.indexOf('/') >= 0
                || !TABLET_OR_CAPSULE_FORM.matcher(drugForm).find()
                || LIQUID_FORM.matcher(drugForm).find()) {
            return false;
        }
        ProductStrength product = singleStrength();
        return product != null && "iu".equals(product.measure().measure());
    }

    /**
     * Returns {@code true} for liquid or rate products ({@code 250.0mg/5.0ml}, {@code 25.0mcg/hr},
     * liquid dosage forms) whose strength cannot be divided into whole units without an explicit volume.
     *
     * @return boolean {@code true} when the product is a liquid or rate formulation
     */
    public boolean isLiquidOrRate() {
        return (!dosage.isEmpty() && (VOLUME_OR_RATE.matcher(dosage).find() || hasConcentrationSlash(dosage)))
                || (!drugForm.isEmpty() && LIQUID_FORM.matcher(drugForm).find());
    }

    /**
     * Returns the single comparable strength of this product, or {@code null} when absent or
     * multi-ingredient.
     *
     * @return ProductStrength single strength, or {@code null}
     */
    public ProductStrength singleStrength() {
        return ProductStrength.single(dosage);
    }

    /**
     * Returns {@code 4} (quarters/halves allowed) for splittable tablet forms, or {@code 1}
     * (whole units only) for capsules, liquids, or unsplittable modified-release/enteric tablets.
     *
     * @return int number of permissible sub-unit steps per dispensable unit ({@code 1} or {@code 4})
     */
    public int stepsPerUnit() {
        return TABLET_FORM.matcher(drugForm).find() && !UNSPLITTABLE_TABLET.matcher(drugForm).find() ? 4 : 1;
    }

    /**
     * Returns {@code true} when a prescription without product strength stores an explicit gram
     * unit and the instruction states a gram amount.
     *
     * @param productUnit String parsed unit from the SIG text, possibly {@code null}
     * @return boolean {@code true} when the typed gram amount should be preserved verbatim
     */
    public boolean keepsTypedGramAmount(String productUnit) {
        return isGramUnit(unit) && isGramUnit(productUnit) && dosage.isBlank();
    }

    /**
     * Converts a stated product strength or strength range into dispensable units per administration.
     * Without a product strength in the same measure the lower bound is taken as one unit, as the
     * base parser read a mass after Take, Apply, Rub well in or Instill
     * ({@link #unitsPerDoseByStrength} does not).
     *
     * @param minText     String lower bound strength text
     * @param maxText     String upper bound strength text
     * @param productUnit String strength unit text (e.g. {@code "mg"}, {@code "mcg"})
     * @return String[] two-element array {@code {minUnits, maxUnits}}, or {@code {"0", "0"}} when unconvertible
     */
    public String[] unitsPerDose(String minText, String maxText, String productUnit) {
        return unitsPerDose(minText, maxText, productUnit, true);
    }

    /**
     * Converts a stated strength or strength range into dispensable units per administration by the
     * product's own strength only. Without a product strength in the same measure the amount cannot
     * be counted: a mass is not a count, so {@code "1 mg"} is never one unit.
     *
     * @param minText     String lower bound strength text
     * @param maxText     String upper bound strength text
     * @param productUnit String strength unit text (e.g. {@code "mg"}, {@code "mcg"})
     * @return String[] two-element array {@code {minUnits, maxUnits}}, or {@code {"0", "0"}} when unconvertible
     */
    public String[] unitsPerDoseByStrength(String minText, String maxText, String productUnit) {
        return unitsPerDose(minText, maxText, productUnit, false);
    }

    private String[] unitsPerDose(String minText, String maxText, String productUnit, boolean oneUnitWithoutStrength) {
        ExactAmount statedMin = ExactAmount.parse(minText);
        ExactAmount statedMax = ExactAmount.parse(maxText);
        if (statedMax.compareValueTo(statedMin) < 0) {
            ExactAmount lower = statedMax;
            statedMax = statedMin;
            statedMin = lower;
        }
        StrengthMeasure statedUnit = productUnit == null ? null : StrengthMeasure.of(productUnit);
        if (statedMin.isZero() || statedMax.isZero() || statedUnit == null) {
            return new String[] {"0", "0"};
        }
        if (isLiquidOrRate() || NUMERIC_COMMA.matcher(dosage).find()) {
            return new String[] {"0", "0"};
        }
        ProductStrength product = singleStrength();
        if (product == null || !product.measure().measure().equals(statedUnit.measure())
                || product.amount().signum() <= 0) {
            return oneUnitWithoutStrength
                    ? unitsWithoutProductStrength(statedMin, statedMax, Math.min(2, stepsPerUnit()))
                    : new String[] {"0", "0"};
        }
        int steps = stepsPerUnit();
        BigDecimal productSize = product.amount().multiply(product.measure().size());
        String minimum = unitsOf(
                statedMin.numerator().multiply(statedUnit.size()),
                statedMin.denominator().multiply(productSize),
                steps);
        String maximum = unitsOf(
                statedMax.numerator().multiply(statedUnit.size()),
                statedMax.denominator().multiply(productSize),
                steps);
        return minimum == null || maximum == null ? new String[] {"0", "0"} : new String[] {minimum, maximum};
    }

    /**
     * Returns {@code true} when the given unit string denotes grams in any supported spelling.
     *
     * @param unitText String unit spelling, possibly {@code null}
     * @return boolean {@code true} for {@code g}, {@code gm}, {@code gms}, {@code gram}, {@code grams}
     */
    public static boolean isGramUnit(String unitText) {
        return unitText != null && GRAM_WORDS.contains(unitText.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * Reads a strength range against an unknown product strength: the lower bound is one unit and
     * the upper bound its multiple. A splittable tablet may land on a half ({@code 100-150 mg} is
     * one to one and a half); a form taken whole ({@code stepsPerUnit} of one) is refused there.
     */
    private static String[] unitsWithoutProductStrength(ExactAmount statedMin, ExactAmount statedMax, int stepsPerUnit) {
        String upper = unitsOf(
                statedMax.numerator().multiply(statedMin.denominator()),
                statedMax.denominator().multiply(statedMin.numerator()),
                stepsPerUnit);
        return upper == null ? new String[] {"0", "0"} : new String[] {"1", upper};
    }

    private static String unitsOf(BigDecimal numerator, BigDecimal denominator, int stepsPerUnit) {
        BigDecimal steps = numerator.multiply(BigDecimal.valueOf(stepsPerUnit));
        if (denominator.signum() <= 0 || numerator.signum() <= 0 || steps.remainder(denominator).signum() != 0) {
            return null;
        }
        BigDecimal units = steps.divide(denominator, 0, RoundingMode.UNNECESSARY)
                .divide(BigDecimal.valueOf(stepsPerUnit), 2, RoundingMode.UNNECESSARY);
        return units.compareTo(MAX_UNITS_PER_DOSE) > 0 ? null : units.stripTrailingZeros().toPlainString();
    }

    private static boolean hasConcentrationSlash(String text) {
        for (int slash = text.indexOf('/'); slash >= 0; slash = text.indexOf('/', slash + 1)) {
            boolean separator = slash > 0 && slash + 1 < text.length()
                    && text.charAt(slash - 1) == ' ' && text.charAt(slash + 1) == ' ';
            if (!separator && !METERED_UNITS.contains(denominatorWords(text, slash + 1))) {
                return true;
            }
        }
        return false;
    }

    private static String denominatorWords(String text, int start) {
        int wordStart = skipWhitespace(text, start);
        int wordEnd = letterRunEnd(text, wordStart);
        String word = text.substring(wordStart, wordEnd).toLowerCase(Locale.ROOT);
        int nextStart = skipWhitespace(text, wordEnd);
        int nextEnd = letterRunEnd(text, nextStart);
        String twoWords = word + " " + text.substring(nextStart, nextEnd).toLowerCase(Locale.ROOT);
        return METERED_UNITS.contains(twoWords) ? twoWords : word;
    }

    private static int skipWhitespace(String text, int start) {
        int i = Math.max(0, start);
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        return i;
    }

    private static int letterRunEnd(String text, int start) {
        int i = start;
        while (i < text.length() && Character.isLetter(text.charAt(i))) {
            i++;
        }
        return i;
    }

    /**
     * Physical dimension of a strength unit ({@code mass}, {@code iu}, {@code meq}, {@code mmol})
     * and its conversion factor into the dimension's base unit ({@code mg}, {@code IU}, {@code mEq}, {@code mmol}).
     *
     * @param measure String canonical dimension identifier
     * @param size    BigDecimal scale factor relative to the base unit
     * @since 2026-12-15
     */
    public record StrengthMeasure(String measure, BigDecimal size) {

        private static final BigDecimal MICROGRAM = new BigDecimal("0.001");
        private static final BigDecimal GRAM = BigDecimal.valueOf(1000);

        /**
         * Resolves a strength unit spelling into its dimension and scale factor.
         *
         * @param unitText String unit spelling (e.g. {@code "mg"}, {@code "mcg"}, {@code "international units"})
         * @return StrengthMeasure resolved measure, or {@code null} when unrecognized
         */
        public static StrengthMeasure of(String unitText) {
            if (unitText == null || unitText.isBlank()) {
                return null;
            }
            String normalized = WHITESPACE_RUN.matcher(unitText.trim().toLowerCase(Locale.ROOT)).replaceAll(" ");
            return switch (normalized) {
                case "mg", "mgs", "milligram", "milligrams" -> new StrengthMeasure("mass", BigDecimal.ONE);
                case "mcg", "mcgs", "\u00b5g", "\u03bcg", "ug", "microgram", "micrograms" ->
                        new StrengthMeasure("mass", MICROGRAM);
                case "g", "gm", "gms", "gram", "grams" -> new StrengthMeasure("mass", GRAM);
                case "iu", "unit", "units", "international unit", "international units" ->
                        new StrengthMeasure("iu", BigDecimal.ONE);
                case "meq", "milliequivalent", "milliequivalents" -> new StrengthMeasure("meq", BigDecimal.ONE);
                case "mmol", "millimole", "millimoles" -> new StrengthMeasure("mmol", BigDecimal.ONE);
                default -> null;
            };
        }
    }

    /**
     * Single-ingredient strength parsed from a product's staged dosage string.
     *
     * @param amount  BigDecimal numeric strength
     * @param measure StrengthMeasure strength dimension and scale
     * @since 2026-12-15
     */
    public record ProductStrength(BigDecimal amount, StrengthMeasure measure) {

        /**
         * Extracts a single strength from {@code dosageText}, returning {@code null} when no
         * strength is present or multiple strengths indicate a combination product.
         *
         * @param dosageText String staged product dosage string, possibly {@code null}
         * @return ProductStrength single strength, or {@code null}
         */
        public static ProductStrength single(String dosageText) {
            if (dosageText == null || dosageText.isEmpty()) {
                return null;
            }
            Matcher matcher = PRODUCT_STRENGTH.matcher(dosageText);
            ProductStrength found = null;
            while (matcher.find()) {
                StrengthMeasure measure = StrengthMeasure.of(matcher.group(2));
                if (measure != null) {
                    if (found != null) {
                        return null;
                    }
                    found = new ProductStrength(new BigDecimal(matcher.group(1)), measure);
                }
            }
            return found;
        }
    }
}
