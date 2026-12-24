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

    private static final Map<String, Written> WORDS = new HashMap<>();

    static {
        words(TABLET, 1, "tab tabs tablet tablets tabl table tables pill pills caplet caplets cp cpr cprs");
        words(CAPSULE, 1, "cap caps capsule capsules");
        words(PATCH, 1, "patch patches");
        words(SUPPOSITORY, 1, "supp supps suppository suppositories");
        words(PUFF, 1, "puff puffs inhalation inhalations");
        words(SPRAY, 1, "spray sprays spr sprs");
        words(DROP, 1, "drop drops gtt gtts gtte gttes");
        words(LOZENGE, 1, "lozenge lozenges troche troches pastille pastilles");
        words(SACHET, 1, "sachet sachets packet packets");
        words(VIAL, 1, "vial vials amp amps ampoule ampoules ampule ampules nebule nebules neb nebs syringe syringes"
                + " pen pens");
        words(APPLICATOR, 1, "applicator applicators applicatorful");
        words(APPLICATION, 1, "application applications");
        words(PIECE, 1, "strip strips lancet lancets film films wafer wafers gummy gummies ring rings insert inserts"
                + " pessary pessaries ovule ovules enema enemas fleet tampon tampons bottle bottles tube tubes cans"
                + " piece pieces");
        words(PUMP, 1, "pump pumps");
        words(SCOOP, 1, "scoop scoops scoopful scoopfuls capful capfuls");
        words(MILLILITRE, 1, "ml mls cc milliliter milliliters millilitre millilitres");
        words(MILLILITRE, 5, "tsp tsps teaspoon teaspoons teaspoonful teaspoonfuls teaspoonsful");
        words(MILLILITRE, 15, "tbsp tbsps tablespoon tablespoons tablespoonful tablespoonfuls");
        words(MILLIGRAM, 1, "mg mgs milligram milligrams");
        words(MICROGRAM, 1, "mcg mcgs \u00b5g \u03bcg ug microgram micrograms");
        words(GRAM, 1, "g gm gms gram grams");
        words(INTERNATIONAL_UNIT, 1, "iu unit units");
        words(MILLIEQUIVALENT, 1, "meq milliequivalent milliequivalents");
        words(MILLIMOLE, 1, "mmol millimole millimoles");
        words(DOSE, 1, "dose doses");
    }

    private static void words(DoseUnit unit, int scale, String spellings) {
        for (String spelling : spellings.split(" ")) {
            WORDS.put(spelling, new Written(unit, scale));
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
     * @return Iterable of String agreed spellings
     */
    static Iterable<String> spellings() {
        return WORDS.keySet();
    }

    /** The unit words that are worth recognising when a letter is wrong. */
    private static final Set<String> LONG_WORDS = Set.of("tablet", "tablets", "capsule", "capsules", "caplet",
            "caplets", "puff", "puffs", "spray", "sprays", "drops", "patch", "patches", "inhalation", "inhalations",
            "teaspoon", "teaspoons", "tablespoon", "tablespoons", "suppository", "suppositories", "lozenge", "lozenges",
            "sachet", "sachets", "packet", "packets", "milligram", "milligrams", "microgram", "micrograms");

    /** Words for one unit of a product, as they stand in a strength: {@code 500 mg/tablet}. */
    private static final Set<String> FORMS_IN_A_STRENGTH = Set.of("tab", "tabs", "tablet", "tablets", "cap", "caps",
            "capsule", "capsules", "pill", "pills", "puff", "puffs", "spray", "sprays", "drop", "drops", "gtt", "gtts",
            "patch", "patches", "supp", "supps", "suppository", "suppositories", "sachet", "sachets", "packet",
            "packets", "lozenge", "lozenges", "vial", "vials", "amp", "amps", "ampoule", "ampoules", "inhalation",
            "inhalations");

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
     */
    String symbol() {
        return switch (this) {
            case MICROGRAM -> "mcg";
            case GRAM -> "g";
            case INTERNATIONAL_UNIT -> "units";
            case MILLIEQUIVALENT -> "meq";
            case MILLIMOLE -> "mmol";
            default -> "mg";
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
     */
    ExactAmount inUnitOf(ExactAmount amount, DoseUnit other) {
        return this == other ? amount : inBaseUnits(amount).dividedBy(other.inBaseUnits(ExactAmount.ONE));
    }
}
