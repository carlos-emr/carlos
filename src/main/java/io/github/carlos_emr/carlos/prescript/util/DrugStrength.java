/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.DoseText;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

/**
 * The single amount and unit that the legacy medication API can carry.
 *
 * @since 2026-11-26
 */
public record DrugStrength(Float amount, String unit) {

    private static final DrugStrength UNKNOWN = new DrugStrength(null, null);
    private static final int UNIT_FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS;
    private static final String ACTIVITY_UNIT = "(?:international\\h++units?|iu|u|units?)\\b";
    private static final String TITRE_UNIT = "(?:pfu|(?:ccid|tcid)50)\\b";
    // Qualifiers and assay notation are part of the primary unit, before a concentration denominator.
    private static final Pattern UNIT_AFTER_NUMBER = Pattern.compile(
            "\\s*+(anti[\\p{Pd}\\h]?xa\\b(?:\\h++" + ACTIVITY_UNIT + ")?+"
                    + "|(?:thousand|million|billion)\\h++" + ACTIVITY_UNIT
                    + "|log10\\h++" + TITRE_UNIT + "|(?:ccid|tcid)50\\b"
                    + "|international\\h++units?\\b|%(?:\\h*+[wv]\\h*+/\\h*+[wv]\\b)?+"
                    + "|\\p{L}++(?:\\+(?!\\s*+(?:[0-9]|\\.[0-9])))?+)", UNIT_FLAGS);
    // A concentration, delivery-rate, or per-dosage-form denominator can have spaces around '/' or 'per',
    // while a second active ingredient such as "875mg/125mg" or "875 mg / 125 mg" stops at the first unit.
    private static final Pattern PER_DENOMINATOR = Pattern.compile("\\s*+(/|per\\b)\\s*+", UNIT_FLAGS);
    private static final Pattern DENOMINATOR_TOKEN = Pattern.compile(
            "\\s*+(metered\\h++(?:doses?|sprays?)\\b|sq\\h++cm\\b|[\\p{L}\\u00B22]++)(?!\\p{Nd})", UNIT_FLAGS);
    private static final Set<String> GRAM_UNITS = Set.of("g", "gm", "gram", "grams");
    private static final Set<String> KILOGRAM_UNITS = Set.of("kg", "kilogram", "kilograms");
    private static final Set<String> SMALL_MASS_UNITS = Set.of(
            "mg", "milligram", "milligrams", "mcg", "ug", "\u00B5g", "\u03BCg",
            "microgram", "micrograms", "ng", "nanogram", "nanograms");
    private static final Set<String> ACTIVITY_COMPONENT_UNITS = Set.of(
            "u", "iu", "kiu", "miu", "unit", "units", "pfu", "ffu", "cfu");
    private static final Set<String> CONCENTRATION_FORMS = Set.of(
            "cream", "creme", "cr\u00E8me",
            "ointment", "onguent", "pommade", "ung", "unguent",
            "gel", "lotion", "paste", "p\u00E2te", "pate",
            "foam", "balm", "liniment", "emulsion", "jelly", "salve");
    private static final Set<String> DENOMINATOR_UNITS = Set.of(
            "l", "dl", "ml", "mcl", "ul", "\u00B5l", "\u03BCl", "nl", "liter", "liters", "litre", "litres",
            "milliliter", "milliliters", "millilitre", "millilitres",
            "microliter", "microliters", "microlitre", "microlitres", "cc",
            "h", "hr", "hrs", "hour", "hours", "min", "mins", "minute", "minutes",
            "sec", "secs", "day", "days", "wk", "wks", "week", "weeks",
            "m", "cm", "mm", "m2", "m\u00B2", "cm2", "cm\u00B2", "sq cm",
            "act", "actuation", "actuations", "dose", "doses", "metered dose", "metered doses", "puff", "puffs",
            "spray", "sprays", "metered spray", "metered sprays", "pump", "pumps", "inh", "inhalation", "inhalations",
            "patch", "patches", "drop", "drops", "gtt",
            "tablet", "tablets", "tab", "tabs",
            "capsule", "capsules", "cap", "caps",
            "caplet", "caplets", "pill", "pills",
            "loz", "lozenge", "lozenges", "troche", "troches",
            "sup", "suppository", "suppositories", "supp", "supps",
            "pellet", "pellets", "granule", "granules",
            "film", "films", "strip", "strips", "wafer", "wafers", "gum", "gums",
            "insert", "inserts", "implant", "implants", "disk", "disks", "ring", "rings", "sponge", "sponges",
            "vial", "vials", "amp", "amps", "ampoule", "ampoules", "ampule", "ampules",
            "syr", "syringe", "syringes", "sachet", "sachets", "packet", "packets",
            "blister", "blisters", "cartridge", "cartridges", "pen", "pens",
            "bottle", "bottles", "tube", "tubes", "pouch", "pouches",
            "kit", "kits", "bag", "bags", "jar", "jars", "pad", "pads", "pck", "pack", "packs",
            "package", "packages", "container", "containers",
            "scoop", "scoops", "applicator", "applicators",
            "tsp", "tbsp", "teaspoon", "teaspoons", "tablespoon", "tablespoons");

    private enum MassSlash { CONCENTRATION, COMBINATION, AMBIGUOUS, INVALID }

    /**
     * Reads the leading strength from stored dosage text without dosage-form or generic-name context.
     *
     * @param dosage String stored strength text, which may be {@code null}
     * @return DrugStrength parsed strength where {@code (null, null)} represents an unknown
     *     strength and {@code (null, unit)} preserves text without assigning an amount
     */
    public static DrugStrength fromDosage(String dosage) {
        return fromDosage(dosage, null, null);
    }

    /**
     * Reads the leading strength from stored dosage text. For a combination it returns the first
     * component, and for a concentration, delivery rate, or per-dosage-form strength it keeps units
     * such as {@code mg/5 mL}, {@code mg / 5 g}, {@code g per 100 g}, {@code mcg / hr},
     * {@code mg/capsule}, or {@code mcg/Metered Dose} intact. Explicit {@code per} keeps the
     * denominator. When a slash separates two masses, the drug form and ingredient names help
     * distinguish a concentration from two ingredients, even if their units differ. A combination
     * in a concentration form can use both meanings, so the ambiguous text is carried whole.
     * An unrecognized slash unit is also carried whole when it may be part of a concentration.
     * A leading number followed by another number before the unit is ambiguous, for example
     * {@code 1,000 mg}, {@code 1½ mg}, or {@code 5-10 mg}, and returns {@code (null, null)}.
     * Unit-only text that begins with a unit (such as {@code mg/5mL}) is preserved as
     * {@code (null, unit)} rather than {@code (null, null)}.
     *
     * @param dosage String stored strength text, which may be {@code null}
     * @param drugForm String dosage form context (such as {@code CREAM} or {@code OINTMENT}), or {@code null}
     * @param genericName String generic/ingredient name context used to detect multi-ingredient products, or {@code null}
     * @return DrugStrength parsed strength where {@code (null, null)} represents an unknown
     *     strength and {@code (null, unit)} preserves text without assigning an amount
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static DrugStrength fromDosage(String dosage, String drugForm, String genericName) {
        if (dosage == null) {
            return UNKNOWN;
        }
        String text = dosage.strip();
        int end = DoseText.numberEnd(text, 0);
        if (end == 0) {
            return UNIT_AFTER_NUMBER.matcher(text).lookingAt() ? new DrugStrength(null, text) : UNKNOWN;
        }
        if (anotherNumberFollows(text, end)) {
            return UNKNOWN;
        }
        String number = text.substring(0, end);
        float strength = Float.parseFloat(number);
        if (!Float.isFinite(strength) || (strength == 0f && hasNonzeroSignificand(number))) {
            return UNKNOWN;
        }
        Matcher unitMatch = UNIT_AFTER_NUMBER.matcher(text).region(end, text.length());
        if (!unitMatch.lookingAt()) {
            return new DrugStrength(strength, null);
        }
        int unitStart = unitMatch.start(1);
        int unitEnd = unitMatch.end(1);
        String baseUnit = text.substring(unitStart, unitEnd).toLowerCase(Locale.ROOT);
        while (unitEnd < text.length()) {
            Matcher separator = PER_DENOMINATOR.matcher(text).region(unitEnd, text.length());
            if (!separator.lookingAt()) {
                break;
            }
            int amountStart = separator.end();
            int amountEnd = DoseText.numberEnd(text, amountStart);
            Matcher denominator = DENOMINATOR_TOKEN.matcher(text).region(amountEnd, text.length());
            boolean slash = "/".equals(separator.group(1));
            if (!denominator.lookingAt()) {
                if (!slash) return new DrugStrength(null, text);
                break;
            }
            String denomUnit = StringUtils.normalizeSpace(denominator.group(1)).toLowerCase(Locale.ROOT);
            boolean massDenominator = isMassUnit(denomUnit);
            if (!massDenominator && !DENOMINATOR_UNITS.contains(denomUnit)) {
                // "per protocol" introduces an instruction after the strength.
                if (!slash && amountEnd == amountStart && "protocol".equals(denomUnit)) break;
                if (!slash || amountEnd == amountStart
                        || (!ACTIVITY_COMPONENT_UNITS.contains(denomUnit) && !isMultiIngredientName(genericName))) {
                    return new DrugStrength(null, text);
                }
                break;
            }
            if (slash && amountEnd > amountStart && massDenominator) {
                if (isMassUnit(baseUnit)) {
                    MassSlash resolution = resolveMassSlash(strength, baseUnit, denomUnit,
                            text.substring(amountStart, amountEnd), drugForm, genericName);
                    if (resolution == MassSlash.AMBIGUOUS) {
                        return new DrugStrength(null, text);
                    }
                    if (resolution == MassSlash.INVALID) {
                        return UNKNOWN;
                    }
                    if (resolution == MassSlash.COMBINATION) {
                        break;
                    }
                } else if (!isBulkMassUnit(denomUnit)) {
                    break;
                }
            }
            unitEnd = denominator.end();
        }
        return new DrugStrength(strength, text.substring(unitStart, unitEnd));
    }

    private static MassSlash resolveMassSlash(float strength, String baseUnit, String denomUnit,
            String denomNumber, String drugForm, String genericName) {
        float denomAmount = Float.parseFloat(denomNumber);
        if (!Float.isFinite(denomAmount) || denomAmount == 0f) {
            return MassSlash.INVALID;
        }
        boolean concentration = isConcentrationForm(drugForm) || isConcentrationForm(genericName);
        boolean combination = isMultiIngredientName(genericName);
        if (combination) {
            return concentration ? MassSlash.AMBIGUOUS : MassSlash.COMBINATION;
        }
        if ((GRAM_UNITS.contains(baseUnit) && GRAM_UNITS.contains(denomUnit))
                || (KILOGRAM_UNITS.contains(baseUnit) && KILOGRAM_UNITS.contains(denomUnit))) {
            if (strength >= denomAmount) {
                return MassSlash.COMBINATION;
            }
            return concentration ? MassSlash.CONCENTRATION : MassSlash.AMBIGUOUS;
        }
        // A different mass unit can be a concentration without a form on the legacy record,
        // for example 250 mg/5 g. Smaller denominator units need concentration context.
        return concentration || isBulkMassUnit(denomUnit) ? MassSlash.CONCENTRATION : MassSlash.COMBINATION;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static boolean isConcentrationForm(String drugForm) {
        if (drugForm == null) {
            return false;
        }
        int index = 0;
        while (index < drugForm.length()) {
            int wordStart = index;
            while (index < drugForm.length() && Character.isLetter(drugForm.codePointAt(index))) {
                index += Character.charCount(drugForm.codePointAt(index));
            }
            if (index > wordStart
                    && CONCENTRATION_FORMS.contains(drugForm.substring(wordStart, index).toLowerCase(Locale.ROOT))) {
                return true;
            }
            if (index < drugForm.length()) {
                index += Character.charCount(drugForm.codePointAt(index));
            }
        }
        return false;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static boolean isMultiIngredientName(String genericName) {
        if (genericName == null) {
            return false;
        }
        for (int index = 0; index < genericName.length(); index++) {
            char ch = genericName.charAt(index);
            if (ch != '+' && ch != '/' && ch != '&') {
                continue;
            }
            int next = index + 1;
            while (next < genericName.length() && Character.isWhitespace(genericName.charAt(next))) {
                next++;
            }
            int wordEnd = next;
            while (wordEnd < genericName.length() && Character.isLetter(genericName.codePointAt(wordEnd))) {
                wordEnd += Character.charCount(genericName.codePointAt(wordEnd));
            }
            if (wordEnd == next) {
                continue;
            }
            String token = genericName.substring(next, wordEnd).toLowerCase(Locale.ROOT);
            if (ch != '/' || (token.length() > 1 && !isMassUnit(token) && !DENOMINATOR_UNITS.contains(token))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMassUnit(String unit) {
        return isBulkMassUnit(unit) || SMALL_MASS_UNITS.contains(unit);
    }

    private static boolean isBulkMassUnit(String unit) {
        return GRAM_UNITS.contains(unit) || KILOGRAM_UNITS.contains(unit);
    }

    /** Distinguishes underflow from a written zero in a number already recognized by DoseText. */
    private static boolean hasNonzeroSignificand(String number) {
        for (int index = 0; index < number.length(); index++) {
            char digit = number.charAt(index);
            if (digit == 'e' || digit == 'E') {
                return false;
            }
            if (digit != '0' && digit != '.') {
                return true;
            }
        }
        return false;
    }

    private static boolean anotherNumberFollows(String text, int end) {
        for (int next = end; next < text.length();) {
            int codePoint = text.codePointAt(next);
            int type = Character.getType(codePoint);
            if (type == Character.DECIMAL_DIGIT_NUMBER || type == Character.LETTER_NUMBER
                    || type == Character.OTHER_NUMBER) {
                return true;
            }
            if (Character.isLetter(codePoint) || codePoint == '%') {
                return false;
            }
            next += Character.charCount(codePoint);
        }
        return false;
    }

    /**
     * Formats the supplied strength fields for storage, omitting whichever field is missing:
     * returns {@code ""} for {@code (null, null)}, the unit text for {@code (null, unit)},
     * the plain decimal for {@code (amount, null)} or an empty unit, and {@code "<amount> <unit>"}
     * when both are present.
     *
     * @return String formatted dosage text, never {@code null}
     */
    public String dosageText() {
        if (amount == null) {
            return unit == null ? "" : unit;
        }
        String number = DoseText.of(amount.floatValue());
        return unit == null || unit.isEmpty() ? number : number + " " + unit;
    }
}
