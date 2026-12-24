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

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the dose form of a product says about it: {@code OPHTHALMIC SOLUTION} is a liquid for the eye.
 *
 * <p>A few short words of a direction mean different things for different products. {@code OD} is the
 * right eye on eye drops and once a day on a tablet, {@code AU} is both ears on ear drops, and
 * {@code 1 t} is one tablet only when the product is a tablet. The form also decides what a strength
 * can be turned into: a number of tablets, millilitres or grams.
 *
 * @since 2026-12-22
 */
final class ProductForm {

    /** Something a form says. */
    enum Trait {
        /** Made for the eye. */
        EYE,
        /** Made for the ear. */
        EAR,
        /** Drops, without saying whether they are for the eye, the ear or the mouth. */
        DROPS,
        /** A patch, whose strength is written per hour. */
        PATCH,
        /** A tablet or capsule. */
        ORAL_SOLID,
        /** A tablet that may be cut in halves and quarters. */
        SPLITTABLE,
        /** A suppository, for the rectum or the vagina. */
        SUPPOSITORY,
        /** A cream, gel or the like, which is dispensed by weight. */
        TOPICAL,
        /** A cream, ointment, lotion or foam, which nobody swallows or injects. */
        EXTERNAL,
        /** The form says that it is swallowed, as {@code ORAL SOLUTION} and {@code SYRUP} do. */
        ORAL,
        /** A liquid, or a powder that is made into one. */
        LIQUID,
        /** A powder or granules, dispensed by weight unless a strength is written. */
        POWDER,
        /** An inhaler or a spray. */
        SPRAYED,
        /** A test strip or lancet. */
        TEST_SUPPLY
    }

    /** A direction without a product. */
    static final ProductForm UNKNOWN = new ProductForm(List.of());

    /** The traits that say in what a dose is counted. {@code ORAL} stands for a liquid that is swallowed. */
    private static final Set<Trait> KINDS = Set.of(Trait.EYE, Trait.EAR, Trait.DROPS, Trait.PATCH, Trait.ORAL_SOLID,
            Trait.SUPPOSITORY, Trait.TOPICAL, Trait.LIQUID, Trait.POWDER, Trait.SPRAYED);
    /** For a unit, the kinds of product that may be taken in it. The other units say nothing about the product. */
    private static final Map<DoseUnit, Set<Trait>> TAKEN_FROM = new EnumMap<>(Map.ofEntries(
            Map.entry(DoseUnit.TABLET, Set.of(Trait.ORAL_SOLID)),
            Map.entry(DoseUnit.CAPSULE, Set.of(Trait.ORAL_SOLID)),
            Map.entry(DoseUnit.LOZENGE, Set.of(Trait.ORAL_SOLID)),
            Map.entry(DoseUnit.SUPPOSITORY, Set.of(Trait.SUPPOSITORY)),
            Map.entry(DoseUnit.PATCH, Set.of(Trait.PATCH)),
            Map.entry(DoseUnit.PUFF, Set.of(Trait.SPRAYED, Trait.LIQUID, Trait.POWDER)),
            Map.entry(DoseUnit.SPRAY, Set.of(Trait.SPRAYED, Trait.LIQUID)),
            Map.entry(DoseUnit.DROP, Set.of(Trait.DROPS, Trait.EYE, Trait.EAR, Trait.LIQUID, Trait.ORAL)),
            Map.entry(DoseUnit.MILLILITRE, Set.of(Trait.LIQUID, Trait.ORAL, Trait.DROPS, Trait.EYE, Trait.EAR,
                    Trait.POWDER, Trait.TOPICAL)),
            Map.entry(DoseUnit.VIAL, Set.of(Trait.LIQUID, Trait.ORAL, Trait.POWDER, Trait.DROPS, Trait.EYE,
                    Trait.EAR)),
            Map.entry(DoseUnit.SACHET, Set.of(Trait.POWDER, Trait.ORAL, Trait.TOPICAL)),
            Map.entry(DoseUnit.APPLICATOR, Set.of(Trait.TOPICAL)),
            Map.entry(DoseUnit.APPLICATION, Set.of(Trait.TOPICAL, Trait.LIQUID, Trait.DROPS, Trait.EYE, Trait.EAR,
                    Trait.SPRAYED, Trait.PATCH, Trait.POWDER)),
            Map.entry(DoseUnit.PUMP, Set.of(Trait.TOPICAL, Trait.LIQUID, Trait.SPRAYED)),
            Map.entry(DoseUnit.SCOOP, Set.of(Trait.POWDER))));

    private static final Set<String> TOPICAL_WORDS =
            Set.of("cream", "ointment", "gel", "jelly", "lotion", "paste", "foam", "shampoo", "toothpaste");
    /** A gel or a paste may be for the mouth. */
    private static final Set<String> EXTERNAL_WORDS = Set.of("cream", "ointment", "lotion", "foam", "shampoo");
    private static final Set<String> LIQUID_WORDS = Set.of("solution", "suspension", "syrup", "elixir", "liquid",
            "emulsion", "tincture", "mouthwash", "gargle", "enema", "douche", "oil", "lotion");
    private static final Set<String> ORAL_WORDS = Set.of("oral", "syrup", "elixir", "mouthwash", "gargle");
    private static final Set<String> SPRAYED_WORDS = Set.of("spray", "aerosol", "inhaler", "puffer");
    /** Tablets that lose their effect or their release when they are cut. */
    private static final Set<String> UNCUT_WORDS = Set.of("release", "xr", "xl", "er", "sr", "cr", "mr",
            "dr", "ec", "sublingual",
            "buccal", "effervescent");
    private static final List<String> UNCUT_STEMS = List.of("enteric", "disintegrat");
    private static final Map<String, String> SHORT_FORMS = Map.of("susp", "suspension", "soln", "solution", "oint",
            "ointment");
    private static final Set<String> FORMS_IN_A_NAME = Set.of("tab", "tabs", "tablet", "tablets", "cap", "caps",
            "capsule", "capsules", "suspension", "solution", "syrup", "elixir", "liquid", "mouthwash", "enema", "drops",
            "eye", "ear", "ophthalmic", "otic", "cream", "ointment", "gel", "lotion", "foam", "shampoo", "patch",
            "patches", "supp", "suppository", "suppositories", "powder", "spray", "inhaler", "oral", "vaginal", "xr",
            "xl", "er", "sr", "cr", "ec");

    private final Set<Trait> traits = EnumSet.noneOf(Trait.class);
    private final boolean unnamed;

    private ProductForm(List<String> words) {
        unnamed = words.isEmpty();
        for (String word : words) {
            addTraitsOf(word);
        }
        boolean tablet = words.stream().anyMatch(word -> word.startsWith("tab"));
        if (tablet && words.stream().noneMatch(ProductForm::isUncut)) {
            traits.add(Trait.SPLITTABLE);
        }
        if (is(Trait.EYE) || is(Trait.EAR)) {
            traits.remove(Trait.DROPS);
        }
        if (is(Trait.ORAL_SOLID) && words.contains("vaginal")) {
            traits.add(Trait.SUPPOSITORY);                                        // "insert 1 supp" of a vaginal tablet
        }
        if (is(Trait.ORAL_SOLID)) {
            traits.remove(Trait.TOPICAL);                                          // a gel capsule
            traits.remove(Trait.LIQUID);                                           // a tablet for oral suspension
        }
        if (words.contains("injection") || words.contains("injectable") || words.contains("infusion")) {
            traits.remove(Trait.POWDER);                                           // powder for injection / infusion
        }
    }

    /**
     * Reads a dose form.
     *
     * @param form String form as the drug database writes it, such as {@code TABLET (EXTENDED-RELEASE)}; may be {@code
     *             null}
     * @return ProductForm what it says
     */
    static ProductForm of(String form) {
        List<String> words = wordsOf(form == null ? "" : SigText.lowerLetters(form));
        return words.isEmpty() ? UNKNOWN : new ProductForm(words);
    }

    /**
     * The form of a product.
     *
     * @param product ProductContext the product
     * @return ProductForm the form on record or, for a drug that was typed in, the one in its name: {@code Amoxicillin
     *         suspension}. Only whole words count there: captopril is no capsule.
     */
    static ProductForm of(ProductContext product) {
        if (!product.drugForm().isBlank()) {
            return of(product.drugForm());
        }
        List<String> words = wordsOf(SigText.lowerLetters(product.names())).stream()
                .map(word -> SHORT_FORMS.getOrDefault(word, word)).filter(FORMS_IN_A_NAME::contains).toList();
        return words.isEmpty() ? UNKNOWN : new ProductForm(words);
    }

    private static List<String> wordsOf(String text) {
        List<String> words = new ArrayList<>();
        int start = -1;
        for (int i = 0; i <= text.length(); i++) {
            boolean letter = i < text.length() && Character.isLetter(text.charAt(i));
            if (letter && start < 0) {
                start = i;
            } else if (!letter && start >= 0) {
                words.add(text.substring(start, i));
                start = -1;
            }
        }
        return words;
    }

    private void addTraitsOf(String word) {
        if (ORAL_WORDS.contains(word)) {
            traits.add(Trait.ORAL);
        }
        if (word.startsWith("ophth") || word.equals("eye")) {
            traits.add(Trait.EYE);
        } else if (word.equals("otic") || word.equals("ear")) {
            traits.add(Trait.EAR);
        } else if (word.equals("drops") || word.equals("drop")) {
            traits.add(Trait.DROPS);
        } else if (word.startsWith("patch")) {
            traits.add(Trait.PATCH);
        } else if (word.startsWith("supp")) {
            traits.add(Trait.SUPPOSITORY);
        } else if (word.startsWith("tab") || word.startsWith("cap") || word.startsWith("softgel")) {
            traits.add(Trait.ORAL_SOLID);
        } else if (word.startsWith("strip") || word.startsWith("lancet")) {
            traits.add(Trait.TEST_SUPPLY);
        } else if (TOPICAL_WORDS.contains(word)) {
            traits.add(Trait.TOPICAL);
            if (EXTERNAL_WORDS.contains(word)) {
                traits.add(Trait.EXTERNAL);
            }
            if (LIQUID_WORDS.contains(word)) {
                traits.add(Trait.LIQUID);                                       // a lotion for the scalp comes in drops
            }
        } else if (LIQUID_WORDS.contains(word)) {
            traits.add(Trait.LIQUID);
        } else if (word.startsWith("powder") || word.startsWith("granule")) {
            traits.add(Trait.POWDER);
        } else if (SPRAYED_WORDS.contains(word)) {
            traits.add(Trait.SPRAYED);
        }
    }

    private static boolean isUncut(String word) {
        return UNCUT_WORDS.contains(word) || UNCUT_STEMS.stream().anyMatch(word::startsWith);
    }

    /**
     * Whether the form says something.
     *
     * @param trait Trait what is asked
     * @return boolean {@code true} when it does
     */
    boolean is(Trait trait) {
        return traits.contains(trait);
    }

    /**
     * Whether a dose of the product can be written in a unit. Only a unit that is wrong for every product of the form
     * is refused: a {@code SOLUTION} may be drops, an injection or an inhaler, but it is never tablets.
     *
     * @param unit DoseUnit what a dose is counted or measured in
     * @return boolean {@code false} for {@code 5 mL} of a tablet or {@code 1 tab} of a cream
     */
    boolean isTakenIn(DoseUnit unit) {
        Set<Trait> from = TAKEN_FROM.get(unit);
        boolean swallowed = is(Trait.LIQUID) && is(Trait.ORAL);
        return from == null || traits.stream().noneMatch(KINDS::contains)
                || traits.stream().filter(KINDS::contains)
                        .map(kind -> swallowed && kind == Trait.LIQUID ? Trait.ORAL : kind).anyMatch(from::contains);
    }

    /**
     * Whether the product has no form, as a drug the prescriber typed in has none.
     *
     * @return boolean {@code true} when nothing is known
     */
    boolean isUnknown() {
        return unnamed;
    }
}
