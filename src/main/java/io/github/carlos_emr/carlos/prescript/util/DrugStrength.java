/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.DoseText;

import java.util.List;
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
    // Match qualified units before their single-word prefixes. Each pattern consumes just the unit.
    private static final Pattern UNIT_START = Pattern.compile("\\S", UNIT_FLAGS);
    private static final List<Pattern> PRIMARY_UNITS = List.of(
            Pattern.compile("anti[\\p{Pd}\\h]?xa\\b(?:\\h++" + ACTIVITY_UNIT + ")?+", UNIT_FLAGS),
            Pattern.compile("(?:thousand|million|billion)\\h++" + ACTIVITY_UNIT, UNIT_FLAGS),
            Pattern.compile("log10\\h++" + TITRE_UNIT, UNIT_FLAGS),
            Pattern.compile("(?:ccid|tcid)50\\b", UNIT_FLAGS),
            Pattern.compile("international\\h++units?\\b", UNIT_FLAGS),
            Pattern.compile("%(?:\\h*+[wv]\\h*+/\\h*+[wv]\\b)?+", UNIT_FLAGS),
            // The next component starts with an ASCII number, optionally after Unicode whitespace.
            Pattern.compile("\\p{L}++\\+(?!\\p{IsWhite_Space}*+\\.?\\d)"),
            Pattern.compile("\\p{L}++"));
    private static final Pattern INGREDIENT_SEPARATOR = Pattern.compile("([+/&])\\p{javaWhitespace}*+(\\p{L}++)");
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
    private static final Pattern BASIS_WORD = Pattern.compile("(?:per|in|of|for|par|pour|dans|equivalent)(?=\\h|$)", UNIT_FLAGS);
    private static final String COMPONENT_JOIN = " / "; // RxChooseDrug2Action.stageFromMonograph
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

    private record NamedDosage(String dosage, String ingredient) {
    }

    private enum DenominatorUse { INCLUDE, STOP, AMBIGUOUS, INVALID }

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
            case INVALID -> UNKNOWN;
            case AMBIGUOUS -> new DrugStrength(null, text);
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
        if (!start.find()) return null;
        for (Pattern pattern : PRIMARY_UNITS) {
            Matcher unit = pattern.matcher(text).region(start.start(), text.length());
            if (unit.lookingAt()) return unit;
        }
        return null;
    }

    private static DenominatorUse classifyDenominator(boolean slash, Matcher token, String number, DrugStrength primary,
            boolean chained, String drugForm, String genericName) {
        if (!token.lookingAt()) return slash ? DenominatorUse.STOP : DenominatorUse.AMBIGUOUS;
        String unit = StringUtils.normalizeSpace(token.group(1)).toLowerCase(Locale.ROOT);
        if (!isMassUnit(unit)) {
            if (isDenominatorUnit(unit)) return DenominatorUse.INCLUDE;
            return unknownDenominator(slash, number, unit, genericName);
        }
        if (!slash || number.isEmpty()) return DenominatorUse.INCLUDE;
        if (chained) return DenominatorUse.STOP;
        if (!isMassUnit(primary.unit())) return isBulkMassUnit(unit) ? DenominatorUse.INCLUDE : DenominatorUse.STOP;
        return resolveMassSlash(primary.amount(), primary.unit(), unit, number, drugForm, genericName);
    }

    private static DenominatorUse unknownDenominator(boolean slash, String number, String unit, String genericName) {
        // "per protocol" introduces an instruction after the strength.
        if (!slash) return number.isEmpty() && "protocol".equals(unit) ? DenominatorUse.STOP : DenominatorUse.AMBIGUOUS;
        if (!number.isEmpty() && (ACTIVITY_COMPONENT_UNITS.contains(unit) || isMultiIngredientName(genericName, false))) {
            return DenominatorUse.STOP;
        }
        return DenominatorUse.AMBIGUOUS;
    }

    private static DenominatorUse resolveMassSlash(float strength, String baseUnit, String denomUnit,
            String denomNumber, String drugForm, String genericName) {
        float denomAmount = Float.parseFloat(denomNumber);
        if (!Float.isFinite(denomAmount) || denomAmount == 0f) {
            return DenominatorUse.INVALID;
        }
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
        if (strength >= denominator) return DenominatorUse.STOP;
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
        int next = end;
        while (next < text.length()) {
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
