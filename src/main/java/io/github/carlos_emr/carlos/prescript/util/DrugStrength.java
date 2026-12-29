/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.utility.DoseText;

import org.apache.commons.lang3.Strings;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * The single amount and unit that the legacy medication API can carry.
 *
 * @param amount Float the leading numeric strength amount, or {@code null} when absent or unstructured
 * @param unit String the strength unit text, or {@code null} when absent
 * @since 2026-11-26
 */
public record DrugStrength(Float amount, String unit) {
    /** Verifies each supplied legacy strength field against the product evidence used on read. */
    public void requireMatchingEcho(Float legacyStrength, String legacyUnit) {
        if (legacyStrength != null && !legacyStrength.equals(amount)
                || legacyUnit != null && !legacyUnit.isBlank() && !sameClinicallyCasedText(legacyUnit.strip(), unit)) {
            throw new IllegalArgumentException("Legacy and exact medication strengths disagree");
        }
    }

    private static final List<String> STRENGTH_UNITS = List.of(
            "units", "unit", "miu", "mu", "mmol", "mcg", "meq", "mg", "kg", "µg", "μg", "ug", "ml", "iu", "g", "l", "%");
    private static final List<String> CONCENTRATION_BASES = List.of(
            "actuations", "actuation", "act", "sprays", "spray", "drops", "drop", "doses", "dose",
            "metered doses", "metered dose", "metered actuations", "metered actuation",
            "hours", "hour", "days", "day", "patch", "min", "ml", "dl", "hr", "l", "h", "d");

    /**
     * Normalizes strength tokens in {@code text} for comparison only; never rewrites stored medication names,
     * directions, or dosages.
     *
     * <p>Trims leading/trailing whitespace, normalizes plain ASCII decimal strength amounts via
     * {@link DoseText#ofNumericText(String)}, and removes horizontal whitespace between each matched number and
     * strength unit (such as {@code 250.0 mg/5.0 ml} &rarr; {@code 250mg/5ml}) while leaving fractions, ranges,
     * grouped numbers, ratios, and signed values untouched.</p>
     *
     * @param text String medication name, dosage, or strength text to normalize, or {@code null}
     * @return String normalized comparison text, or {@code null} when {@code text} is {@code null}
     */
    public static String identityText(String text) {
        if (text == null) return null;
        String value = text.strip();
        StringBuilder result = null;
        int copied = 0;
        int at = 0;
        while (at < value.length()) {
            int numberEnd = plainDecimalEnd(value, at);
            if (numberEnd > at) {
                if (isStrengthBoundaryBefore(value, at)) {
                    int unitStart = skipHorizontalSpace(value, numberEnd);
                    int unitEnd = matchStrengthUnit(value, unitStart);
                    if (unitEnd > unitStart) {
                        if (result == null) result = new StringBuilder(value.length());
                        String amount = DoseText.ofNumericText(value.substring(at, numberEnd));
                        result.append(value, copied, at).append(amount).append(value, unitStart, unitEnd);
                        copied = unitEnd;
                        at = unitEnd;
                        continue;
                    }
                }
                at = numberEnd;
                continue;
            }
            at += Character.charCount(value.codePointAt(at));
        }
        return result == null ? value : result.append(value, copied, value.length()).toString();
    }

    private static int plainDecimalEnd(String value, int start) {
        int end = start;
        while (end < value.length() && isAsciiDigit(value.charAt(end))) end++;
        if (end < value.length() && value.charAt(end) == '.'
                && end + 1 < value.length() && isAsciiDigit(value.charAt(end + 1))) {
            end++;
            while (end < value.length() && isAsciiDigit(value.charAt(end))) end++;
        }
        return end;
    }

    private static boolean isStrengthBoundaryBefore(String value, int start) {
        if (start == 0) return true;
        int immediate = value.codePointBefore(start);
        if (Character.isLetterOrDigit(immediate) || immediate == '.') return false;
        int previous = skipWhitespaceBackward(value, start - 1);
        if (previous < 0) return true;
        char prevChar = value.charAt(previous);
        if (Character.isDigit(prevChar) || prevChar == '.') return false;
        if (",/–-:+".indexOf(prevChar) >= 0) {
            int beforeSeparator = skipWhitespaceBackward(value, previous - 1);
            if (beforeSeparator < 0) return false;
            char beforeChar = value.charAt(beforeSeparator);
            return !Character.isDigit(beforeChar) && ",./–-:+".indexOf(beforeChar) < 0;
        }
        return true;
    }

    private static int skipWhitespaceBackward(String value, int index) {
        int i = index;
        while (i >= 0 && (Character.isWhitespace(value.charAt(i)) || Character.isSpaceChar(value.charAt(i)))) {
            i--;
        }
        return i;
    }

    private static int skipHorizontalSpace(String value, int start) {
        int i = start;
        while (i < value.length()) {
            char ch = value.charAt(i);
            if (ch == ' ' || ch == '\t' || Character.getType(ch) == Character.SPACE_SEPARATOR) {
                i++;
            } else {
                break;
            }
        }
        return i;
    }

    private static int matchStrengthUnit(String value, int start) {
        int remaining = value.length() - start;
        for (String unit : STRENGTH_UNITS) {
            int len = unit.length();
            if (remaining >= len && Strings.CI.equals(value.substring(start, start + len), unit)) {
                int end = start + len;
                if (end == value.length() || !Character.isLetterOrDigit(value.codePointAt(end))) {
                    return end;
                }
            }
        }
        return start;
    }

    private static boolean isAsciiDigit(char ch) {
        return ch >= '0' && ch <= '9';
    }

    /**
     * Compares medication identity text while retaining clinically significant unit-prefix case and normalizing plain ASCII decimal strength
     * amounts and removing spaces between matched numbers and strength units via {@link #identityText(String)}.
     *
     * @param a String first medication text to compare, or {@code null}
     * @param b String second medication text to compare, or {@code null}
     * @return boolean {@code true} if both inputs are {@code null} or their normalized text matches while preserving clinically significant unit-prefix case
     */
    public static boolean sameIdentityText(String a, String b) {
        return sameClinicallyCasedText(identityText(a), identityText(b));
    }

    // These SI prefixes have different meanings in upper and lower case (e.g. mIU and MIU).
    // Match complete unit tokens, including a unit following a number or a division sign.
    private static final Pattern PREFIXED_UNIT = Pattern.compile(
            "(?<!\\p{L})([mMpPyYzZrRqQ])(?i:iu|u|mol|bq|gy|sv|hz|eq|pa|w|v)(?!\\p{L})");

    private static boolean sameClinicallyCasedText(String first, String second) {
        if (!Strings.CI.equals(first, second)) return false;
        if (first == null || first.equals(second)) return true;
        Matcher units = PREFIXED_UNIT.matcher(first);
        while (units.find()) {
            int prefix = units.start(1);
            if (first.charAt(prefix) != second.charAt(prefix)) return false;
        }
        return true;
    }

    /** The optional short unit column is a projection. The original dosage text is held separately. */
    public String storageUnit() {
        return unit != null && unit.codePointCount(0, unit.length()) <= 50 ? unit : null;
    }

    private static final DrugStrength UNKNOWN = new DrugStrength(null, null);

    private static final int UNIT_FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS;
    private static final String ACTIVITY_UNIT = "(?:international\\h++units?|iu|u|units?)\\b";
    private static final String TITRE_UNIT = "(?:pfu|(?:ccid|tcid)50)\\b";
    // Match qualified units before their single-word prefixes. Each pattern consumes just the unit.
    private static final Pattern UNIT_START = Pattern.compile("\\S", UNIT_FLAGS);
    private static final List<Pattern> PRIMARY_UNITS = List.of(
            Pattern.compile("anti[\\p{Pd}\\h]?xa\\b(?:\\h++" + ACTIVITY_UNIT + ")?+", UNIT_FLAGS),
            Pattern.compile("(?:thousand|million|billion)\\h++" + ACTIVITY_UNIT, UNIT_FLAGS),
            Pattern.compile("log10\\h++" + TITRE_UNIT, UNIT_FLAGS),
            Pattern.compile("(?:ccid|tcid)50\\b", UNIT_FLAGS),
            Pattern.compile("(?:international|USP)\\h++units?\\b", UNIT_FLAGS),
            Pattern.compile("%(?:\\h*+[wv]\\h*+/\\h*+[wv]\\b)?+", UNIT_FLAGS),
            // The next component starts with an ASCII number, optionally after Unicode whitespace.
            Pattern.compile("\\p{L}++\\+(?!\\p{IsWhite_Space}*+\\.?\\d)"),
            Pattern.compile("\\p{L}++"));
    private static final Pattern INGREDIENT_SEPARATOR = Pattern.compile("([+/&])\\p{javaWhitespace}*+(\\p{L}++)");
    // A concentration, delivery-rate, or per-dosage-form denominator can have spaces around '/' or 'per',
    // while a second active ingredient such as "875mg/125mg" or "875 mg / 125 mg" stops at the first unit.
    private static final Pattern PER_DENOMINATOR = Pattern.compile("\\s*+(/|per\\b|par\\b|in\\b(?=\\h++[.\\d\\p{No}(]))\\s*+", UNIT_FLAGS);
    private static final Pattern DENOMINATOR_TOKEN = Pattern.compile(
            "\\s*+(metered\\h++(?:doses?|sprays?)\\b|sq\\h++cm\\b|[\\p{L}\\u00B22]++)(?!\\p{Nd})", UNIT_FLAGS);
    private static final Set<String> GRAM_UNITS = Set.of("g", "gm", "gram", "grams");
    private static final Set<String> KILOGRAM_UNITS = Set.of("kg", "kilogram", "kilograms");
    private static final Set<String> SMALL_MASS_UNITS = Set.of(
            "mg", "milligram", "milligrams", "mcg", "ug", "\u00B5g", "\u03BCg",
            "microgram", "micrograms", "ng", "nanogram", "nanograms");
    private static final Set<String> ACTIVITY_COMPONENT_UNITS = Set.of(
            "u", "iu", "kiu", "miu", "unit", "units", "international unit", "international units", "usp unit", "usp units", "pfu", "ffu", "cfu");
    private static final Pattern BASIS_WORD = Pattern.compile("(?:per|in|of|for|par|pour|dans|equivalent)(?=\\h|$)", UNIT_FLAGS);
    private static final String COMPONENT_JOIN = " / "; // RxChooseDrugController.stageFromMonograph
    private static final Pattern INGREDIENT_LIST = Pattern.compile("(?:\\band\\b|,)\\s*+(\\p{L}++)", UNIT_FLAGS);
    private static final Set<String> NAME_QUALIFIERS = Set.of(
            "usp", "nf", "bp", "ep", "ph", "topical", "ophthalmic", "otic", "nasal", "oral", "rectal", "vaginal",
            "intravenous", "intramuscular", "subcutaneous", "inhalation", "transdermal", "sterile", "anhydrous",
            "hydrous", "micronized", "light", "heavy");
    private static final Set<String> BULK_FORMS = Set.of("solution", "suspension", "powder");
    private static final Set<String> CONCENTRATION_FORMS = Set.of(
            "cream", "creme", "cr\u00E8me",
            "ointment", "onguent", "pommade", "ung", "unguent",
            "gel", "lotion", "paste", "p\u00E2te", "pate",
            "foam", "balm", "liniment", "emulsion", "jelly", "salve");
    private static final Set<String> DISCRETE_FORMS = Set.of(
            "patch", "patches",
            "tablet", "tablets", "tab", "tabs",
            "capsule", "capsules", "cap", "caps",
            "caplet", "caplets", "pill", "pills",
            "loz", "lozenge", "lozenges", "troche", "troches",
            "sup", "suppository", "suppositories", "supp", "supps",
            "pellet", "pellets", "granule", "granules",
            "film", "films", "strip", "strips", "wafer", "wafers", "gum", "gums",
            "insert", "inserts", "implant", "implants", "disk", "disks", "ring", "rings", "sponge", "sponges");
    private static final Set<String> DENOMINATOR_UNITS = Set.of(
            "l", "dl", "ml", "mcl", "ul", "\u00B5l", "\u03BCl", "nl", "liter", "liters", "litre", "litres",
            "milliliter", "milliliters", "millilitre", "millilitres",
            "microliter", "microliters", "microlitre", "microlitres", "cc",
            "h", "hr", "hrs", "hour", "hours", "min", "mins", "minute", "minutes",
            "sec", "secs", "day", "days", "wk", "wks", "week", "weeks",
            "m", "cm", "mm", "m2", "m\u00B2", "cm2", "cm\u00B2", "sq cm",
            "act", "actuation", "actuations", "dose", "doses", "metered dose", "metered doses", "puff", "puffs",
            "spray", "sprays", "metered spray", "metered sprays", "pump", "pumps", "inh", "inhalation", "inhalations",
            "drop", "drops", "gtt",
            "vial", "vials", "amp", "amps", "ampoule", "ampoules", "ampule", "ampules",
            "syr", "syringe", "syringes", "sachet", "sachets", "packet", "packets",
            "blister", "blisters", "cartridge", "cartridges", "pen", "pens",
            "bottle", "bottles", "tube", "tubes", "pouch", "pouches",
            "kit", "kits", "bag", "bags", "jar", "jars", "pad", "pads", "pck", "pack", "packs",
            "package", "packages", "container", "containers",
            "scoop", "scoops", "applicator", "applicators",
            "tsp", "tbsp", "teaspoon", "teaspoons", "tablespoon", "tablespoons");

    private static final Set<String> HEADING_STRENGTH_UNITS = Set.of(
            "mg", "mcg", "ug", "\u00b5g", "\u03bcg", "g", "ml", "l", "iu", "u", "unit", "units", "%");

    /** Whether the entire suffix after a medication name is a strength, with no trailing instructions. */
    public static boolean isProductHeadingStrength(String suffix) {
        if (StringUtils.isBlank(suffix)) return false;
        int end = DoseText.numberEnd(suffix, 0);
        if (end == 0) return false;
        String units = unitKey(suffix.substring(skipHorizontalSpace(suffix, end)).strip());
        int primaryEnd = scanUnitToken(units, 0);
        if (!HEADING_STRENGTH_UNITS.contains(units.substring(0, primaryEnd))) return false;
        if (primaryEnd == units.length()) return true;
        int separator = skipHorizontalSpace(units, primaryEnd);
        int amountStart;
        if (units.startsWith("/", separator)) {
            amountStart = skipHorizontalSpace(units, separator + 1);
        } else if (units.startsWith("per", separator)) {
            amountStart = skipHorizontalSpace(units, separator + 3);
            if (amountStart == separator + 3) return false;
        } else {
            return false;
        }
        int denominatorStart = skipHorizontalSpace(units, plainDecimalEnd(units, amountStart));
        String denominator = StringUtils.normalizeSpace(units.substring(denominatorStart));
        return isDenominatorUnit(denominator) || CONCENTRATION_BASES.contains(denominator);
    }

    private record NamedDosage(String dosage, String ingredient) {
    }

    private enum DenominatorUse { INCLUDE, STOP, AMBIGUOUS, INVALID }

    /**
     * Reads the leading strength from stored dosage text. For a combination it returns the first
     * component, and for a concentration it keeps both compact ({@code mg/5mL}, {@code mg/mL}) and
     * spaced or worded ({@code mg / mL}, {@code mg per 5 mL}, {@code mcg/2 metered doses}) denominator units intact without merging separate
     * ingredient strengths. A leading number followed by another number before the unit is ambiguous,
     * for example {@code 1,000 mg}, {@code 1½ mg}, or {@code 5-10 mg}. A unit with no amount is kept
     * whole when it starts the text, as in {@code mg/5mL}.
     *
     * @param dosage String stored dosage or strength text, or {@code null}
     * @return DrugStrength the extracted leading amount and unit, or a {@code (null, null)} instance when unstructured
     */
    public static DrugStrength fromDosage(String dosage) {
        return fromDosage(dosage, null);
    }

    /**
     * Reads the leading strength from stored dosage text, using {@code componentCount} when known to
     * distinguish single-ingredient mass-in-mass concentrations (such as {@code 1 g/100 g}) from
     * multi-ingredient gram combinations (such as {@code 2 g / 1 g}). When both sides of a numeric
     * ratio use mass concentration units and {@code componentCount} is not known, returns
     * {@code (null, null)} instead of emitting a lossy standalone strength.
     *
     * @param dosage String stored dosage or strength text, or {@code null}
     * @param componentCount Integer recorded number of active ingredients, or {@code null} when unknown
     * @return DrugStrength the extracted leading amount and unit, or a {@code (null, null)} instance when unstructured or ambiguous
     */
    public static DrugStrength fromDosage(String dosage, Integer componentCount) {
        return fromDosage(dosage, componentCount, null);
    }

    /**
     * Projects a legacy strength from dosage text using recorded ingredient evidence when available.
     * Use this overload for a row with component metadata. The form/name overload uses catalogue
     * context when component evidence is unavailable. For example, with two recorded ingredients,
     * {@code 1 g/100 g} and no first-component unit project as {@code 1 g}. A recorded first
     * unit of {@code g/100 g} identifies a concentration and the result retains that whole unit.
     *
     * @param dosage String recorded strength text, possibly null
     * @param componentCount Integer recorded ingredient count, or null when the count is unknown
     * @param firstComponentUnit String recorded first ingredient unit, or null when its basis is unknown
     * @return DrugStrength with the leading amount and unit when established, a unit alone when the
     *     text begins with a unit, or two null fields when the strength is ambiguous or absent
     */
    public static DrugStrength fromDosage(String dosage, Integer componentCount, String firstComponentUnit) {
        if (dosage == null) {
            return UNKNOWN;
        }
        String text = dosage.strip();
        int end = DoseText.numberEnd(text, 0);
        if (end == 0) {
            return startsWithUnitChar(text, 0) ? new DrugStrength(null, text) : UNKNOWN;
        }
        if (anotherNumberFollows(text, end)) {
            return UNKNOWN;
        }
        float strength = Float.parseFloat(text.substring(0, end));
        if (!Float.isFinite(strength) || strength == 0f && hasNonzeroSignificand(text.substring(0, end))) {
            return UNKNOWN;
        }
        String unitText = text.substring(skipHorizontalSpace(text, end));
        Matcher primary = primaryUnitAt(unitText, 0);
        if (primary == null) {
            return new DrugStrength(strength, null);
        }
        int unitEnd = Math.max(scanUnitToken(unitText, 0), primary.end());
        String unit = leadingUnit(unitText, unitEnd, componentCount, firstComponentUnit);
        return unit == null ? UNKNOWN : new DrugStrength(strength, unit);
    }

    private static String leadingUnit(String text, int unitEnd, Integer componentCount, String firstComponentUnit) {
        String numerator = text.substring(0, unitEnd);
        Matcher separator = PER_DENOMINATOR.matcher(text).region(unitEnd, text.length());
        if (!separator.lookingAt()) return numerator;
        boolean per = !"/".equals(separator.group(1));
        int denominator = separator.end();
        int numberEnd = DoseText.numberEnd(text, denominator);
        int basisStart = skipHorizontalSpace(text, numberEnd);
        if (!startsWithUnitChar(text, basisStart)) return null;
        int componentEnd = basisEnd(text, basisStart);
        String ratio = text.substring(0, componentEnd).stripTrailing();
        String basis = text.substring(basisStart, componentEnd).stripTrailing();
        boolean hasAmount = numberEnd > denominator;
        if (hasAmount) {
            float value = Float.parseFloat(text.substring(denominator, numberEnd));
            if (!Float.isFinite(value) || value <= 0f) return null;
        }
        String basisUnit = unitKey(basis);
        if (sameIdentityText(firstComponentUnit, ratio) || isDenominatorUnit(basisUnit)
                || RxUtil.isCountedForm(basis)
                || singleComponentRate(basis, componentCount)
                || isConcentrationBase(numerator, basis, componentCount) || per && isMassConcentrationBase(basis)
                || !hasAmount && basis.length() == scanUnitToken(basis, 0)) {
            return ratio;
        }
        // Slashes also separate active ingredients. Only a recognized second strength can stand on its own.
        if (per || !hasAmount) return null;
        if (isMassConcentrationBase(basis)) {
            boolean separateIngredient = componentCount != null && componentCount > 1
                    && (componentEnd == text.length() || sameIdentityText(firstComponentUnit, numerator))
                    && (firstComponentUnit == null || sameIdentityText(firstComponentUnit, numerator));
            return separateIngredient ? numerator : null;
        }
        return isMassUnit(basisUnit) || ACTIVITY_COMPONENT_UNITS.contains(basisUnit)
                || STRENGTH_UNITS.contains(basisUnit) ? numerator : null;
    }

    /** Recognized unit spellings are ASCII except for the micro sign and the Greek letter mu. */
    private static String unitKey(String unit) {
        return Ascii.toLowerCase(unit).replace('\u039C', '\u03BC');
    }

    private static boolean singleComponentRate(String basis, Integer componentCount) {
        if (!Integer.valueOf(1).equals(componentCount)) return false;
        String[] parts = unitKey(basis).split("/", -1);
        if (parts.length == 1) return ACTIVITY_COMPONENT_UNITS.contains(parts[0].strip());
        for (String part : parts) {
            String unit = part.strip();
            if (!isMassUnit(unit) && !isDenominatorUnit(unit)) return false;
        }
        return true;
    }

    /** A second ingredient or known dosage form ends the basis; arbitrary words remain ambiguous. */
    private static int basisEnd(String text, int start) {
        int end = scanUnitToken(text, start);
        int next = skipHorizontalSpace(text, end);
        if (Strings.CI.equals(text.substring(start, end), "metered") && next > end) {
            end = scanUnitToken(text, next);
            next = skipHorizontalSpace(text, end);
        }
        if (next == text.length()) return end;
        char separator = text.charAt(next);
        int amountStart = separator == '+' || separator == '/' ? skipHorizontalSpace(text, next + 1) : next;
        int amountEnd = DoseText.numberEnd(text, amountStart);
        if (amountEnd > amountStart && startsWithUnitChar(text, skipHorizontalSpace(text, amountEnd))) return end;
        String suffix = text.substring(next);
        if (RxUtil.isCountedForm(suffix) || Strings.CI.equalsAny(suffix, "suspension", "solution", "cream", "ointment", "gel")) return end;
        return text.length();
    }

    /** Whether the text at this offset starts with a complete recognized strength unit, e.g. mg in 500mg. */
    public static boolean startsWithStrengthUnit(String text, int offset) {
        return matchStrengthUnit(text, offset) > offset;
    }

    private static boolean startsWithUnitChar(String text, int index) {
        if (index >= text.length()) return false;
        int codePoint = text.codePointAt(index);
        return Character.isLetter(codePoint) || codePoint == '%';
    }

    private static int scanUnitToken(String text, int start) {
        int index = start;
        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)
                    || "/,;+".indexOf(codePoint) >= 0) {
                break;
            }
            index += Character.charCount(codePoint);
        }
        return index;
    }

    private static final List<String> MASS_CONCENTRATION_BASES = List.of("g", "gm", "gram", "grams", "kg");

    private static boolean isConcentrationBase(String numeratorUnit, String unitToken, Integer componentCount) {
        if (CONCENTRATION_BASES.contains(unitKey(unitToken))) return true;
        if (!isMassConcentrationBase(unitToken)) {
            return false;
        }
        if (componentCount != null && componentCount > 1) {
            return false;
        }
        return !isMassConcentrationBase(numeratorUnit) || Integer.valueOf(1).equals(componentCount);
    }

    private static boolean isMassConcentrationBase(String unitToken) {
        return MASS_CONCENTRATION_BASES.contains(unitKey(unitToken));
    }

    /**
     * Reads the leading strength from stored dosage text. For a combination it returns the first
     * component, and for a concentration, delivery rate, or per-dosage-form strength it keeps units
     * such as {@code mg/5 mL}, {@code mg / 5 g}, {@code g per 100 g}, {@code mcg / hr},
     * {@code mg/capsule}, or {@code mcg/Metered Dose} intact. Explicit {@code per} keeps the
     * denominator. When a slash separates two masses, the drug form and ingredient names help
     * distinguish a concentration from two ingredients, even if their units differ. A combination
     * in a concentration form can use both meanings, so the ambiguous text is carried whole.
     * A staged monograph with named component strengths identifies the first ingredient directly.
     * A numbered mass after an existing concentration or delivery denominator starts another component.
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
        NamedDosage component = leadingComponent(dosage.strip(), genericName);
        String text = component.dosage();
        int end = DoseText.numberEnd(text, 0);
        if (end == 0) {
            return primaryUnit(text, 0) != null ? new DrugStrength(null, text) : UNKNOWN;
        }
        if (anotherNumberFollows(text, end)) {
            return UNKNOWN;
        }
        String number = text.substring(0, end);
        float strength = Float.parseFloat(number);
        if (!Float.isFinite(strength) || (strength == 0f && hasNonzeroSignificand(number))) {
            return UNKNOWN;
        }
        Matcher unit = primaryUnit(text, end);
        if (unit == null) return new DrugStrength(strength, null);
        DrugStrength primary = new DrugStrength(strength, unit.group().toLowerCase(Locale.ROOT));
        int unitEnd = unit.end();
        DenominatorUse use = DenominatorUse.INCLUDE;
        Matcher separator = PER_DENOMINATOR.matcher(text);
        while (separator.region(unitEnd, text.length()).lookingAt()) {
            int amountStart = separator.end();
            int amountEnd = DoseText.numberEnd(text, amountStart);
            Matcher token = DENOMINATOR_TOKEN.matcher(text).region(amountEnd, text.length());
            use = classifyDenominator("/".equals(separator.group(1)), token,
                    text.substring(amountStart, amountEnd), primary, unitEnd != unit.end(), drugForm, component.ingredient());
            if (use != DenominatorUse.INCLUDE) break;
            unitEnd = token.end();
        }
        return switch (use) {
            case INVALID, AMBIGUOUS -> new DrugStrength(null, text);
            case INCLUDE, STOP -> new DrugStrength(strength, text.substring(unit.start(), unitEnd));
        };
    }

    // A staged monograph repeats each component's exact strength after its ingredient name. Use
    // that boundary even when the saved form is absent or the combined dosage resembles a ratio.
    private static NamedDosage leadingComponent(String dosage, String genericName) {
        int separator = dosage.indexOf(COMPONENT_JOIN);
        if (separator < 0 || genericName == null) return new NamedDosage(dosage, genericName);
        String name = genericName + " ";
        while (separator >= 0) {
            int next = separator + COMPONENT_JOIN.length();
            int following = dosage.indexOf(COMPONENT_JOIN, next);
            String first = dosage.substring(0, separator);
            String second = dosage.substring(next, following < 0 ? dosage.length() : following);
            String firstIngredient = separateIngredientName(name, first, second);
            if (firstIngredient != null) return new NamedDosage(first, firstIngredient);
            separator = following;
        }
        return new NamedDosage(dosage, genericName);
    }

    private static String separateIngredientName(String name, String first, String second) {
        int firstStart = name.indexOf(" " + first + " ");
        if (firstStart < 0) return null;
        int ingredient = firstStart + first.length() + 2;
        int secondStart = name.indexOf(" " + second + " ", ingredient);
        if (secondStart <= ingredient || !Character.isLetterOrDigit(name.codePointAt(ingredient))) return null;
        return BASIS_WORD.matcher(name).region(ingredient, secondStart).lookingAt() ? null : name.substring(0, firstStart);
    }

    private static Matcher primaryUnit(String text, int offset) {
        Matcher start = UNIT_START.matcher(text).region(offset, text.length());
        return start.find() ? primaryUnitAt(text, start.start()) : null;
    }

    private static Matcher primaryUnitAt(String text, int start) {
        for (Pattern pattern : PRIMARY_UNITS) {
            Matcher unit = pattern.matcher(text).region(start, text.length());
            if (unit.lookingAt()) return unit;
        }
        return null;
    }

    private static DenominatorUse classifyDenominator(boolean slash, Matcher token, String number, DrugStrength primary,
            boolean chained, String drugForm, String genericName) {
        if (!token.lookingAt()) return DenominatorUse.AMBIGUOUS;
        float denominator = number.isEmpty() ? 1f : Float.parseFloat(number);
        if (!Float.isFinite(denominator) || denominator <= 0f) return DenominatorUse.INVALID;
        String unit = StringUtils.normalizeSpace(token.group(1)).toLowerCase(Locale.ROOT);
        if (!isMassUnit(unit)) {
            if (isDenominatorUnit(unit)) return DenominatorUse.INCLUDE;
            return unknownDenominator(slash, number, unit, genericName);
        }
        if (!slash || number.isEmpty()) return DenominatorUse.INCLUDE;
        if (chained) return DenominatorUse.STOP;
        if (!isMassUnit(primary.unit())) return isBulkMassUnit(unit) ? DenominatorUse.INCLUDE : DenominatorUse.STOP;
        return resolveMassSlash(primary.amount(), primary.unit(), unit, denominator, drugForm, genericName);
    }

    private static DenominatorUse unknownDenominator(boolean slash, String number, String unit, String genericName) {
        // "per protocol" introduces an instruction after the strength.
        if (!slash) return number.isEmpty() && "protocol".equals(unit) ? DenominatorUse.STOP : DenominatorUse.AMBIGUOUS;
        if (!number.isEmpty() && (ACTIVITY_COMPONENT_UNITS.contains(unit) || STRENGTH_UNITS.contains(unit) || isMultiIngredientName(genericName, false))) {
            return DenominatorUse.STOP;
        }
        return DenominatorUse.AMBIGUOUS;
    }

    private static DenominatorUse resolveMassSlash(float strength, String baseUnit, String denomUnit,
            float denomAmount, String drugForm, String genericName) {
        boolean concentration = hasFormWord(drugForm, CONCENTRATION_FORMS) || hasFormWord(genericName, CONCENTRATION_FORMS);
        boolean discrete = hasFormWord(drugForm, DISCRETE_FORMS);
        if (isMultiIngredientName(genericName, true)) {
            // A comma can introduce a qualifier on a bulk product. Preserve both amounts when
            // the name alone cannot distinguish that qualifier from a second ingredient.
            return concentration || (genericName.contains(",") && !discrete) ? DenominatorUse.AMBIGUOUS : DenominatorUse.STOP;
        }
        if (sameBulkMassUnit(baseUnit, denomUnit)) {
            return sameUnitRatio(strength, denomAmount, concentration, drugForm);
        }
        if (discrete && isBulkMassUnit(denomUnit)) return DenominatorUse.AMBIGUOUS;
        // A different mass unit can be a concentration without a form on the legacy record,
        // for example 250 mg/5 g. Smaller denominator units need concentration context.
        return concentration || isBulkMassUnit(denomUnit) ? DenominatorUse.INCLUDE : DenominatorUse.STOP;
    }

    private static DenominatorUse sameUnitRatio(float strength, float denominator, boolean concentration, String drugForm) {
        if (strength > denominator) return DenominatorUse.STOP;
        return concentration || hasFormWord(drugForm, BULK_FORMS) ? DenominatorUse.INCLUDE : DenominatorUse.AMBIGUOUS;
    }

    private static boolean hasFormWord(String drugForm, Set<String> forms) {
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
                    && forms.contains(drugForm.substring(wordStart, index).toLowerCase(Locale.ROOT))) {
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
    private static boolean isMultiIngredientName(String genericName, boolean includeLists) {
        if (genericName == null) {
            return false;
        }
        if (includeLists && hasListedIngredients(genericName)) return true;
        Matcher separator = INGREDIENT_SEPARATOR.matcher(genericName);
        while (separator.find()) {
            String token = separator.group(2).toLowerCase(Locale.ROOT);
            if (!"/".equals(separator.group(1)) || (token.length() > 1 && !isMassUnit(token) && !isDenominatorUnit(token))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasListedIngredients(String name) {
        Matcher list = INGREDIENT_LIST.matcher(name);
        while (list.find()) {
            // A trailing form or pharmacopoeia (e.g. "HYDROCORTISONE, USP") describes one ingredient.
            String next = list.group(1).toLowerCase(Locale.ROOT);
            if (!isNameQualifier(next)) return true;
        }
        return false;
    }

    private static boolean isNameQualifier(String word) {
        return NAME_QUALIFIERS.contains(word) || CONCENTRATION_FORMS.contains(word)
                || BULK_FORMS.contains(word) || DISCRETE_FORMS.contains(word);
    }

    private static boolean isDenominatorUnit(String unit) {
        return DENOMINATOR_UNITS.contains(unit) || DISCRETE_FORMS.contains(unit);
    }

    private static boolean sameBulkMassUnit(String first, String second) {
        return (GRAM_UNITS.contains(first) && GRAM_UNITS.contains(second))
                || (KILOGRAM_UNITS.contains(first) && KILOGRAM_UNITS.contains(second));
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
     * Formats the supplied fields for storage, omitting whichever field is missing or empty.
     *
     * @return String plain decimal amount and unit joined by a space, the present field alone, or {@code ""} if both are absent
     */
    public String dosageText() {
        if (amount == null) {
            return unit == null ? "" : unit;
        }
        String number = DoseText.of(amount.floatValue());
        return unit == null || unit.isEmpty() ? number : number + " " + unit;
    }
}
