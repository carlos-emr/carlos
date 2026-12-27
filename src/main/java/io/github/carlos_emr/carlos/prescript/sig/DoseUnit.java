/*
 * SPDX-License-Identifier: AGPL-3.0-or-later AND GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * The list of dosage forms in FORMS_IN_A_STRENGTH adapts COUNTED_FORMS
 * from RxUtil.java.
 * These portions retain GPL-3.0-or-later and the notice below.
 * The remaining original CARLOS code is AGPL-3.0-or-later.
 *
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 */
package io.github.carlos_emr.carlos.prescript.sig;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * What a dose is counted or measured in.
 *
 * <p>A <em>counted</em> unit is handed out by number: tablets, puffs, drops. A <em>strength</em>
 * says how much of the drug is taken and needs the product's strength before it is a number of
 * units: {@code 500 mg} of a 250 mg tablet is two tablets. {@link #MILLILITRE} is the measure of a
 * liquid; spoons are read as millilitres.
 *
 * @since 2026-12-22
 */
enum DoseUnit {
    TABLET, CAPSULE, PATCH, SUPPOSITORY, PUFF, SPRAY, DROP, LOZENGE, SACHET,
    /** A single dose in glass or plastic: vial, ampoule, nebule, syringe, pen. */
    VIAL,
    APPLICATOR,
    /** One use of a cream, a ribbon of ointment or the like, whatever its size. */
    APPLICATION,
    /** Any other thing that is handed out by number: test strip, ring, enema, bottle, can. */
    PIECE,
    /** A press of the pump of a gel or a lotion. */
    PUMP,
    /** A scoop or a capful of powder. */
    SCOOP,
    MILLILITRE, MILLIGRAM, MICROGRAM, GRAM,
    /** {@code units}, {@code IU}: an activity, never converted to a volume here (issue 7335). */
    INTERNATIONAL_UNIT,
    MILLIEQUIVALENT, MILLIMOLE,
    /** {@code dose}, {@code doses}: one administration, whatever its size. */
    DOSE,
    /** The direction gives a number and no unit. */
    UNSTATED;

    /**
     * A unit and how many of it one written word stands for: a teaspoon is five millilitres.
     *
     * @param unit  DoseUnit the unit
     * @param scale int how many of the unit the word means
     */
    record Written(DoseUnit unit, int scale) {
    }

    private static final Map<String, Written> WORDS = buildWords();

    private static Map<String, Written> buildWords() {
        Map<String, Written> map = new HashMap<>();
        words(map, TABLET, 1, "tab tabs tablet tablets tabl table tables pill pills caplet caplets cp cpr cprs");
        words(map, CAPSULE, 1, "cap caps capsule capsules");
        words(map, PATCH, 1, "patch patches");
        words(map, SUPPOSITORY, 1, "supp supps suppository suppositories");
        words(map, PUFF, 1, "puff puffs inhalation inhalations");
        words(map, SPRAY, 1, "spray sprays spr sprs squirt squirts");
        words(map, DROP, 1, "drop drops gtt gtts gtte gttes");
        words(map, LOZENGE, 1, "lozenge lozenges troche troches pastille pastilles");
        words(map, SACHET, 1, "sachet sachets packet packets");
        words(map, VIAL, 1, "vial vials amp amps ampoule ampoules ampule ampules nebule nebules neb nebs syringe syringes"
                + " pen pens");
        words(map, APPLICATOR, 1, "applicator applicators applicatorful");
        words(map, APPLICATION, 1, "application applications");
        words(map, PIECE, 1, "strip strips lancet lancets film films wafer wafers gummy gummies ring rings insert inserts"
                + " pessary pessaries ovule ovules enema enemas fleet tampon tampons bottle bottles tube tubes cans"
                + " piece pieces");
        words(map, PUMP, 1, "pump pumps");
        words(map, SCOOP, 1, "scoop scoops scoopful scoopfuls capful capfuls");
        words(map, MILLILITRE, 1, "ml mls cc milliliter milliliters millilitre millilitres");
        words(map, MILLILITRE, 5, "tsp tsps teaspoon teaspoons teaspoonful teaspoonfuls teaspoonsful");
        words(map, MILLILITRE, 15, "tbsp tbsps tablespoon tablespoons tablespoonful tablespoonfuls");
        words(map, MILLIGRAM, 1, "mg mgs milligram milligrams");
        words(map, MICROGRAM, 1, "mcg mcgs \u00b5g \u03bcg ug microgram micrograms");
        words(map, GRAM, 1, "g gm gms gram grams");
        words(map, INTERNATIONAL_UNIT, 1, "iu unit units");
        words(map, MILLIEQUIVALENT, 1, "meq milliequivalent milliequivalents");
        words(map, MILLIMOLE, 1, "mmol millimole millimoles");
        words(map, DOSE, 1, "dose doses");
        return Map.copyOf(map);
    }

    private static void words(Map<String, Written> target, DoseUnit unit, int scale, String spellings) {
        for (String spelling : spellings.split(" ")) {
            target.put(spelling, new Written(unit, scale));
        }
    }

    /**
     * The unit a written word stands for.
     *
     * @param word String agreed lower-case spelling
     * @return Written the unit and its scale, or {@code null} when the word is not a unit
     */
    static Written of(String word) {
        return WORDS.get(word);
    }

    /**
     * Every written unit word.
     *
     * @return Set of String agreed spellings
     */
    static Set<String> spellings() {
        return WORDS.keySet();
    }

    /** The unit words that are worth recognising when a letter is wrong. */
    private static final Set<String> LONG_WORDS = Set.of("tablet", "tablets", "capsule", "capsules", "caplet",
            "caplets", "puff", "puffs", "spray", "sprays", "squirt", "squirts", "drops", "patch", "patches",
            "inhalation", "inhalations", "teaspoon", "teaspoons", "tablespoon", "tablespoons", "suppository",
            "suppositories", "lozenge", "lozenges", "sachet", "sachets", "packet", "packets", "milligram",
            "milligrams", "microgram", "micrograms");

    /** Words for one unit of a product, as they stand in a strength: {@code 500 mg/tablet}. */
    private static final Set<String> FORMS_IN_A_STRENGTH = Set.of("tab", "tabs", "tablet", "tablets", "cap", "caps",
            "capsule", "capsules", "pill", "pills", "puff", "puffs", "spray", "sprays", "squirt", "squirts", "drop",
            "drops", "gtt", "gtts", "patch", "patches", "supp", "supps", "suppository", "suppositories", "sachet",
            "sachets", "packet", "packets", "lozenge", "lozenges", "vial", "vials", "amp", "amps", "ampoule",
            "ampoules", "inhalation", "inhalations");

    /**
     * Whether an unknown word is a unit word with one or two letters wrong: {@code tabeltt}, {@code capsls}. Such a
     * word is reported to the prescriber.
     *
     * @param word String agreed lower-case spelling
     * @return boolean {@code true} when it is nearly a unit word
     */
    static boolean isNearly(String word) {
        if (Spelling.isNearly(word, LONG_WORDS)) {
            return true;
        }
        // "tabletsdaily": a unit with something run into it.
        for (String unit : new String[] {"tablet", "capsule"}) {
            boolean longer = word.length() > unit.length() && word.charAt(0) == unit.charAt(0);
            if (longer && Spelling.distance(word.substring(0, unit.length()), unit) <= 2) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a word in a product's strength means one unit of the product. A container, such as a tube, does not: its
     * weight is a size, not a strength.
     *
     * @param word String agreed lower-case spelling
     * @return boolean {@code true} for {@code tablet}, {@code puffs} and the like
     */
    static boolean isFormInAStrength(String word) {
        return FORMS_IN_A_STRENGTH.contains(word);
    }

    /**
     * The usual abbreviation of an amount of drug.
     *
     * @return String for example {@code mg}
     * @throws IllegalStateException when called on a non-strength unit
     */
    String symbol() {
        return switch (this) {
            case MILLIGRAM -> "mg";
            case MICROGRAM -> "mcg";
            case GRAM -> "g";
            case INTERNATIONAL_UNIT -> "units";
            case MILLIEQUIVALENT -> "meq";
            case MILLIMOLE -> "mmol";
            default -> throw new IllegalStateException("No strength symbol for " + this);
        };
    }

    /**
     * Whether the unit is handed out by number.
     *
     * @return boolean {@code true} for tablets, puffs, drops and the like
     */
    boolean isCounted() {
        return ordinal() <= SCOOP.ordinal();
    }

    /**
     * Whether the unit says how much drug is taken rather than how many things.
     *
     * @return boolean {@code true} for milligrams, grams, international units and the like
     */
    boolean isStrength() {
        return switch (this) {
            case MILLIGRAM, MICROGRAM, GRAM, INTERNATIONAL_UNIT, MILLIEQUIVALENT, MILLIMOLE -> true;
            default -> false;
        };
    }

    /**
     * Whether doses in this unit and in another one can be added up: 14 puffs and 7 tablets are not 21 of anything.
     * An amount of drug is worked out in units of the product first, so it goes with every unit.
     *
     * @param other DoseUnit the unit of another dose of the same direction
     * @return boolean {@code true} when one number can stand for both
     */
    boolean addsUpWith(DoseUnit other) {
        boolean sprayed = isPuffOrSpray() && other.isPuffOrSpray();
        return this == other || isOpen() || other.isOpen() || sprayed;
    }

    private boolean isOpen() {
        return isStrength() || this == DOSE || this == UNSTATED;
    }

    private boolean isPuffOrSpray() {
        return this == PUFF || this == SPRAY;
    }

    /**
     * Whether the unit is a weight.
     *
     * @return boolean {@code true} for milligrams, micrograms and grams
     */
    boolean isMass() {
        return this == MILLIGRAM || this == MICROGRAM || this == GRAM;
    }

    /**
     * Whether amounts in this unit and another one can be compared.
     *
     * @param other DoseUnit the other unit
     * @return boolean {@code true} for two weights and for the same unit
     */
    boolean measuresSameAs(DoseUnit other) {
        return this == other || isMass() && other.isMass();
    }

    /**
     * An amount in the common unit of its measure, which is the milligram for every weight.
     *
     * @param amount ExactAmount an amount in this unit
     * @return ExactAmount the same amount, comparable with others of its measure
     */
    ExactAmount inBaseUnits(ExactAmount amount) {
        return switch (this) {
            case MICROGRAM -> amount.dividedBy(ExactAmount.of(1000));
            case GRAM -> amount.times(1000);
            default -> amount;
        };
    }

    /**
     * The same amount in another unit of the same measure: {@code 1 g} is {@code 1000 mg}.
     *
     * @param amount ExactAmount an amount in this unit
     * @param other  DoseUnit the other unit
     * @return ExactAmount the amount in the other unit
     * @throws IllegalArgumentException when {@code this} and {@code other} do not share a measure
     */
    ExactAmount inUnitOf(ExactAmount amount, DoseUnit other) {
        if (!measuresSameAs(other)) {
            throw new IllegalArgumentException("Cannot convert " + this + " to " + other);
        }
        return this == other ? amount : inBaseUnits(amount).dividedBy(other.inBaseUnits(ExactAmount.ONE));
    }

    private static final Set<String> VOLUME_DENOMINATORS = Set.of(
            "ml", "mls", "cc", "l", "milliliter", "milliliters", "millilitre", "millilitres");

    private static final Set<String> ACTUATION_DENOMINATORS = Set.of(
            "act", "acts", "actuation", "actuations", "puff", "puffs", "spray", "sprays", "squirt", "squirts",
            "inh", "inhalation", "inhalations", "blister", "blisters", "metered", "dose", "doses");

    private static final Set<String> U_SLASH_DENOMINATORS = Set.of(
            "ml", "mls", "cc", "l", "milliliter", "milliliters", "millilitre", "millilitres",
            "act", "acts", "actuation", "actuations", "puff", "puffs", "spray", "sprays", "squirt", "squirts",
            "inh", "inhalation", "inhalations", "blister", "blisters", "metered", "dose", "doses",
            "g", "gm", "gms", "gram", "grams", "kg",
            "h", "hr", "hrs", "hour", "hours",
            "tab", "tabs", "tablet", "tablets", "cap", "caps", "capsule", "capsules",
            "drop", "drops", "gtt", "gtts", "vial", "vials", "amp", "amps", "ampoule", "ampoules",
            "ampule", "ampules", "syringe", "syringes", "pen", "pens", "patch", "patches");

    private static final Map<String, String> SINGULAR_CONTAINERS = Map.ofEntries(
            Map.entry("inhalers", "inhaler"),
            Map.entry("bottles", "bottle"),
            Map.entry("tubes", "tube"),
            Map.entry("vials", "vial"),
            Map.entry("ampoules", "ampoule"),
            Map.entry("ampules", "ampoule"),
            Map.entry("ampule", "ampoule"),
            Map.entry("amps", "ampoule"),
            Map.entry("amp", "ampoule"),
            Map.entry("nebules", "nebule"),
            Map.entry("nebs", "neb"),
            Map.entry("syringes", "syringe"),
            Map.entry("pens", "pen"),
            Map.entry("packs", "pack"),
            Map.entry("boxes", "box"),
            Map.entry("strips", "strip"),
            Map.entry("lancets", "lancet"),
            Map.entry("films", "film"),
            Map.entry("wafers", "wafer"),
            Map.entry("gummies", "gummy"),
            Map.entry("rings", "ring"),
            Map.entry("inserts", "insert"),
            Map.entry("pessaries", "pessary"),
            Map.entry("ovules", "ovule"),
            Map.entry("enemas", "enema"),
            Map.entry("tampons", "tampon"),
            Map.entry("cans", "can"),
            Map.entry("pieces", "piece"),
            Map.entry("days", "day"),
            Map.entry("weeks", "week"),
            Map.entry("months", "month"));

    /**
     * Whether {@code text} represents a DrugRef or written strength/concentration unit (such as {@code MG},
     * {@code µg}, {@code mg/5mL}, {@code %}, {@code U/mL}, or {@code UNIT/ML}). Folds to lowercase before matching
     * so Unicode micro signs ({@code \u00B5g}, {@code \u03BCg}) are never mangled to uppercase Greek Mu.
     *
     * @param text String unit text, possibly {@code null}
     * @return boolean {@code true} when {@code text} is a recognized strength or concentration unit
     */
    static boolean isStrengthUnitText(String text) {
        String lower = normalizeLower(text);
        if (lower.isEmpty()) {
            return false;
        }
        int slash = lower.indexOf('/');
        String base = (slash >= 0 ? lower.substring(0, slash) : lower).strip();
        if (base.isEmpty()) {
            return false;
        }
        if (base.equals("%") || base.startsWith("% ") || base.equals("micg")) {
            return true;
        }
        if (base.equals("u") && slash >= 0) {
            return isValidUnitDenominator(lower.substring(slash + 1));
        }
        Written written = of(base);
        return written != null && written.unit().isStrength();
    }

    /**
     * Parses a simple, non-concentration strength unit label (such as {@code mg}, {@code µg}, {@code micg},
     * {@code gm}, {@code Units}, {@code mEq}, or {@code mmol}) into its canonical {@link DoseUnit}, or returns
     * {@code null} for concentrations (containing {@code /} or {@code %}), counted units, or unknown text.
     *
     * @param text String unit text, possibly {@code null}
     * @return DoseUnit canonical strength unit, or {@code null}
     */
    static DoseUnit strengthUnitOf(String text) {
        String lower = normalizeLower(text);
        if (lower.isEmpty() || lower.indexOf('/') >= 0 || lower.indexOf('%') >= 0) {
            return null;
        }
        if (lower.equals("micg")) {
            return MICROGRAM;
        }
        Written written = of(lower);
        return written != null && written.unit().isStrength() ? written.unit() : null;
    }

    private static boolean isValidUnitDenominator(String denom) {
        int i = 0;
        int len = denom.length();
        while (i < len && Character.isWhitespace(denom.charAt(i))) {
            i++;
        }
        int digitsStart = i;
        boolean seenDot = false;
        boolean seenDigit = false;
        while (i < len) {
            char c = denom.charAt(i);
            if (c >= '0' && c <= '9') {
                seenDigit = true;
                i++;
            } else if (c == '.' && !seenDot) {
                seenDot = true;
                i++;
            } else {
                break;
            }
        }
        if (i > digitsStart && !seenDigit) {
            return false;
        }
        while (i < len && Character.isWhitespace(denom.charAt(i))) {
            i++;
        }
        int wordStart = i;
        while (i < len && Character.isLetter(denom.charAt(i))) {
            i++;
        }
        if (i == wordStart) {
            return false;
        }
        if (i < len && !Character.isWhitespace(denom.charAt(i)) && denom.charAt(i) != '/') {
            return false;
        }
        return U_SLASH_DENOMINATORS.contains(denom.substring(wordStart, i));
    }

    /**
     * Whether {@code text} contains an activity unit such as {@code IU}, {@code UNIT}, {@code UNITS}, or {@code U/mL}.
     *
     * @param text String dosage or unit text, possibly {@code null}
     * @return boolean {@code true} when an activity unit token is present
     */
    static boolean isActivityUnitText(String text) {
        String lower = normalizeLower(text);
        if (lower.isEmpty()) {
            return false;
        }
        int start = -1;
        for (int i = 0; i <= lower.length(); i++) {
            boolean letter = i < lower.length() && Character.isLetter(lower.charAt(i));
            if (letter && start < 0) {
                start = i;
            } else if (!letter && start >= 0) {
                String token = lower.substring(start, i);
                if (token.equals("iu") || token.equals("unit") || token.equals("units")) {
                    return true;
                }
                if (token.equals("u") && i < lower.length() && lower.charAt(i) == '/') {
                    return true;
                }
                start = -1;
            }
        }
        return false;
    }

    /**
     * Whether {@code text} states a per-volume concentration such as {@code /mL}, {@code /5mL}, or {@code /L}.
     *
     * @param text String dosage or unit text, possibly {@code null}
     * @return boolean {@code true} when a slash denominator names a liquid volume
     */
    static boolean isVolumeConcentrationUnitText(String text) {
        return hasSlashDenominatorIn(text, VOLUME_DENOMINATORS);
    }

    /**
     * Whether {@code text} states a metered actuation denominator such as {@code /act}, {@code /puff}, or {@code /dose}.
     *
     * @param text String dosage or unit text, possibly {@code null}
     * @return boolean {@code true} when a slash denominator names a metered actuation
     */
    static boolean isActuationUnitText(String text) {
        return hasSlashDenominatorIn(text, ACTUATION_DENOMINATORS);
    }

    private static boolean hasSlashDenominatorIn(String text, Set<String> allowed) {
        String lower = normalizeLower(text);
        int pos = lower.indexOf('/');
        while (pos >= 0) {
            int i = pos + 1;
            while (i < lower.length() && (Character.isWhitespace(lower.charAt(i))
                    || Character.isDigit(lower.charAt(i)) || lower.charAt(i) == '.')) {
                i++;
            }
            int wordStart = i;
            while (i < lower.length() && Character.isLetter(lower.charAt(i))) {
                i++;
            }
            if (i > wordStart && allowed.contains(lower.substring(wordStart, i))) {
                return true;
            }
            pos = lower.indexOf('/', pos + 1);
        }
        return false;
    }

    /**
     * Normalizes a dose or dispensing unit label into a canonical singular token, equating clinical synonyms such as
     * {@code squirt}/{@code squirts} with {@code spray}, {@code gm} with {@code g}, {@code supp} with
     * {@code suppository}, and {@code inhalations} with {@code puff}.
     *
     * @param text String unit text, possibly {@code null}
     * @return String canonical comparable unit key
     */
    static String comparableDispensingUnit(String text) {
        String lower = normalizeLower(text);
        if (lower.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(lower.length());
        int i = 0;
        while (i < lower.length()) {
            while (i < lower.length() && (lower.charAt(i) == ' ' || lower.charAt(i) == '\t')) {
                i++;
            }
            if (i >= lower.length()) {
                break;
            }
            int start = i;
            while (i < lower.length() && lower.charAt(i) != ' ' && lower.charAt(i) != '\t') {
                i++;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(canonicalDispensingToken(lower.substring(start, i)));
        }
        return out.toString();
    }

    /**
     * Whether two dispensing or administration unit labels represent the same unit.
     *
     * @param first  String first unit label, possibly {@code null}
     * @param second String second unit label, possibly {@code null}
     * @return boolean {@code true} when both normalize to the same canonical unit
     */
    static boolean isSameDispensingUnit(String first, String second) {
        return comparableDispensingUnit(first).equals(comparableDispensingUnit(second));
    }

    private static String canonicalDispensingToken(String token) {
        String container = SINGULAR_CONTAINERS.get(token);
        if (container != null) {
            return container;
        }
        Written written = of(token);
        if (written == null) {
            return token;
        }
        return switch (written.unit()) {
            case TABLET -> "tablet";
            case CAPSULE -> "capsule";
            case PATCH -> "patch";
            case SUPPOSITORY -> "suppository";
            case PUFF -> "puff";
            case SPRAY -> "spray";
            case DROP -> "drop";
            case LOZENGE -> "lozenge";
            case SACHET -> "sachet";
            case APPLICATOR -> "applicator";
            case APPLICATION -> "application";
            case PUMP -> "pump";
            case SCOOP -> "scoop";
            case MILLILITRE -> written.scale() == 1 ? "ml" : written.scale() == 5 ? "tsp" : "tbsp";
            case MILLIGRAM -> "mg";
            case MICROGRAM -> "mcg";
            case GRAM -> "g";
            case INTERNATIONAL_UNIT -> "unit";
            case MILLIEQUIVALENT -> "meq";
            case MILLIMOLE -> "mmol";
            case DOSE -> "dose";
            default -> token;
        };
    }

    private static String normalizeLower(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        return SigText.lowerLetters(SigText.composeLatinAccents(text.strip()));
    }
}
