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
import java.util.Collections;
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

    /** The traits that say in what a dose is counted. {@code ORAL} stands for a liquid that is swallowed. */
    private static final Set<Trait> KINDS = Set.of(Trait.EYE, Trait.EAR, Trait.DROPS, Trait.PATCH, Trait.ORAL_SOLID,
            Trait.SUPPOSITORY, Trait.TOPICAL, Trait.LIQUID, Trait.POWDER, Trait.SPRAYED);
    /** For a unit, the kinds of product that may be taken in it. The other units say nothing about the product. */
    private static final Map<DoseUnit, Set<Trait>> TAKEN_FROM = Collections.unmodifiableMap(new EnumMap<>(Map.ofEntries(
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
            Map.entry(DoseUnit.SCOOP, Set.of(Trait.POWDER)))));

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
            "capsule", "capsules", "lozenge", "lozenges", "wafer", "wafers", "troche", "troches", "pastille",
            "pastilles", "suspension", "solution", "syrup", "elixir", "liquid", "mouthwash", "enema", "drops",
            "eye", "ear", "ophthalmic", "otic", "cream", "ointment", "gel", "lotion", "foam", "shampoo", "patch",
            "patches", "supp", "suppository", "suppositories", "powder", "spray", "inhaler", "oral", "vaginal", "xr",
            "xl", "er", "sr", "cr", "ec");

    private static final Set<String> NON_EYE_EAR_FORMS = Set.of("injectable", "infusion", "syringe",
            "intravitreal", "implant", "inhaler", "puffer", "aerosol", "shampoo", "toothpaste", "mouthwash",
            "gargle", "enema", "douche", "inhalant", "nebulization");
    /** Forms without a counting trait that cannot supply a drop. */
    private static final Set<String> NON_DROP_FORMS = Set.of("gum", "sachet", "pen", "autoinjector", "ring",
            "ovule", "pessary");
    private static final Set<String> EYE_NAME_WORDS = Set.of("ophthalmic", "ophth", "eye");
    private static final Set<String> EAR_NAME_WORDS = Set.of("otic", "ear");
    private static final Set<String> OTHER_ROUTES = Set.of("oral", "nasal", "intranasal", "sublingual",
            "buccal", "inhalation", "injection", "rectal", "vaginal", "transdermal", "cutaneous", "dermal");

    /** A direction without a product. */
    static final ProductForm UNKNOWN = new ProductForm(List.of());

    private final Set<Trait> traits = EnumSet.noneOf(Trait.class);
    private final boolean unnamed;
    private final boolean excludesDrops;
    private final boolean excludesEyeAndEar;
    private final boolean insert;
    private final boolean tabletWord;
    private final boolean capsuleWord;
    private final boolean dropsWord;
    private final boolean inhalationWord;
    private final boolean meteredWord;
    private final boolean injectionWord;
    private final boolean sprayWord;
    private final boolean aerosolWord;
    private final boolean vaginalWord;
    private final boolean topicalModifier;
    private final boolean lotionOrFoamWord;
    private final boolean semiSolidWord;
    private final boolean stripWord;

    private ProductForm(List<String> words) {
        this(words, List.of());
    }

    private ProductForm(List<String> words, List<String> nameWords) {
        unnamed = words.isEmpty();
        insert = words.contains("insert") || words.contains("inserts");
        tabletWord = words.stream().anyMatch(ProductForm::isTabletWord);
        capsuleWord = words.stream().anyMatch(ProductForm::isCapsuleWord);
        dropsWord = words.contains("drop") || words.contains("drops");
        inhalationWord = words.contains("inhalation") || words.contains("inhaler") || words.contains("puffer")
                || words.contains("inhalant") || words.contains("nebulization");
        meteredWord = words.contains("metered");
        injectionWord = words.contains("injection") || words.contains("injectable") || words.contains("infusion")
                || words.contains("syringe") || words.contains("intravitreal") || words.contains("implant");
        sprayWord = words.contains("spray");
        aerosolWord = words.contains("aerosol");
        vaginalWord = words.contains("vaginal");
        topicalModifier = words.contains("topical") || words.contains("cutaneous") || words.contains("dermal");
        lotionOrFoamWord = words.contains("lotion") || words.contains("shampoo") || words.contains("foam");
        semiSolidWord = words.contains("cream") || words.contains("ointment") || words.contains("gel")
                || words.contains("jelly") || words.contains("paste");
        stripWord = words.contains("strip") || words.contains("strips");
        for (String word : words) {
            addTraitsOf(word);
        }
        excludesDrops = injectionWord || inhalationWord || words.stream().anyMatch(NON_DROP_FORMS::contains);
        excludesEyeAndEar = excludesDrops || is(Trait.ORAL) || is(Trait.ORAL_SOLID) || is(Trait.PATCH)
                || is(Trait.SUPPOSITORY) || is(Trait.TEST_SUPPLY)
                || words.stream().anyMatch(word -> NON_EYE_EAR_FORMS.contains(word) || OTHER_ROUTES.contains(word));
        boolean tablet = words.stream().anyMatch(word -> word.startsWith("tab"));
        // A generic TABLET form can have a release or coating restriction only in the product name.
        if (tablet && words.stream().noneMatch(ProductForm::isUncut)
                && nameWords.stream().noneMatch(ProductForm::isUncut)) {
            traits.add(Trait.SPLITTABLE);
        }
        if (is(Trait.LIQUID) && words.contains("forming")) {
            traits.remove(Trait.TOPICAL);                                          // gel-forming ophthalmic solution
        }
        if (is(Trait.EYE) || is(Trait.EAR)) {
            traits.remove(Trait.DROPS);
        }
        if (is(Trait.ORAL_SOLID) && vaginalWord) {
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

    private static boolean isTabletWord(String word) {
        return word.equals("tab") || word.equals("tabs") || word.startsWith("tablet")
                || word.startsWith("caplet") || word.startsWith("lozenge")
                || word.startsWith("wafer") || word.startsWith("troche") || word.startsWith("pastille");
    }

    private static boolean isCapsuleWord(String word) {
        return word.equals("cap") || word.equals("caps") || word.startsWith("capsule") || word.startsWith("softgel");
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
     * @return ProductForm the form on record (enriched with route hints from product names, catalog
     *         route, or WHO ATC {@code S01*}/{@code S02*}/{@code S03*} when the drug database splits form and route)
     *         or, for a drug that was typed in, the one in its name: {@code Amoxicillin suspension}. Only whole words
     *         count there: captopril is no capsule.
     */
    static ProductForm of(ProductContext product) {
        if (product == null) {
            return UNKNOWN;
        }
        List<String> nameWords = wordsOf(SigText.lowerLetters(product.names()));
        if (!product.drugForm().isBlank()) {
            List<String> formWords = wordsOf(SigText.lowerLetters(product.drugForm()));
            if (formWords.isEmpty()) {
                return UNKNOWN;
            }
            ProductForm base = new ProductForm(formWords, nameWords);
            List<String> hints = base.canEnrichRoute() ? routeHints(product, nameWords) : List.of();
            if (hints.isEmpty()) {
                return base;
            }
            List<String> merged = new ArrayList<>(formWords.size() + hints.size());
            merged.addAll(formWords);
            merged.addAll(hints);
            return new ProductForm(merged, nameWords);
        }
        List<String> words = new ArrayList<>(nameWords.stream()
                .map(word -> SHORT_FORMS.getOrDefault(word, word))
                .filter(word -> FORMS_IN_A_NAME.contains(word) || OTHER_ROUTES.contains(word)
                        || NON_DROP_FORMS.contains(word)).toList());
        ProductForm fromNames = words.isEmpty() ? UNKNOWN : new ProductForm(words, nameWords);
        if (fromNames.canEnrichRoute()) {
            List<String> routeHints = catalogHints(product.routeHint());
            if (!routeHints.isEmpty()) {
                words.addAll(routeHints);
                return new ProductForm(words, nameWords);
            }
        }
        return fromNames;
    }

    /** An incompatible route excludes even applications such as a ribbon of ointment. */
    boolean excludesEyeAndEar() {
        return excludesEyeAndEar;
    }

    private boolean canEnrichRoute() {
        return !excludesEyeAndEar && !is(Trait.EYE) && !is(Trait.EAR);
    }

    /** Whether eye wording can apply to this product. An unknown form still needs clues in the direction. */
    boolean canBeForEye() {
        if (excludesEyeAndEar) {
            return false;
        }
        // A combined eye/ear product (S03) is still usable in the eye.
        return is(Trait.EYE) || !is(Trait.EAR) && !is(Trait.SPRAYED) && !is(Trait.POWDER)
                && !insert && !topicalModifier && !lotionOrFoamWord && !is(Trait.EXTERNAL);
    }

    /** Whole route words in names can qualify a generic form, e.g. "oral drops" or "ophthalmic gel". */
    private static List<String> routeHints(ProductContext product, List<String> nameWords) {
        List<String> hints = new ArrayList<>(catalogHints(product.routeHint()));
        for (String word : nameWords) {
            if (EYE_NAME_WORDS.contains(word) || EAR_NAME_WORDS.contains(word) || OTHER_ROUTES.contains(word)) {
                hints.add(word);
            }
        }
        return hints;
    }

    private static List<String> catalogHints(String routeHint) {
        if (routeHint == null || routeHint.isBlank()) {
            return List.of();
        }
        boolean eye = false;
        boolean ear = false;
        String lower = SigText.lowerLetters(routeHint);
        int start = -1;
        for (int i = 0; i <= lower.length(); i++) {
            boolean alnum = i < lower.length() && Character.isLetterOrDigit(lower.charAt(i));
            if (alnum && start < 0) {
                start = i;
            } else if (!alnum && start >= 0) {
                String token = lower.substring(start, i);
                if (OTHER_ROUTES.contains(token)) {
                    return List.of(token);
                }
                if (EYE_NAME_WORDS.contains(token) || token.startsWith("s01")) {
                    eye = true;
                } else if (EAR_NAME_WORDS.contains(token) || token.startsWith("s02")) {
                    ear = true;
                } else if (token.startsWith("s03")) {
                    eye = true;
                    ear = true;
                }
                start = -1;
            }
        }
        if (!eye && !ear) {
            return List.of();
        }
        List<String> hints = new ArrayList<>(2);
        if (eye) {
            hints.add("ophthalmic");
        }
        if (ear) {
            hints.add("otic");
        }
        return hints;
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
        } else if (word.startsWith("tab") || word.startsWith("cap") || word.startsWith("softgel")
                || word.startsWith("lozenge") || word.startsWith("wafer")
                || word.startsWith("troche") || word.startsWith("pastille")) {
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
        if (unit == DoseUnit.DROP && excludesDrops) {
            return false;
        }
        if ((unit == DoseUnit.DROP || unit == DoseUnit.VIAL)
                && (is(Trait.EXTERNAL) && !is(Trait.LIQUID) || is(Trait.TEST_SUPPLY) || insert)) {
            return false;
        }
        Set<Trait> from = TAKEN_FROM.get(unit);
        boolean swallowed = is(Trait.LIQUID) && is(Trait.ORAL);
        return from == null || traits.stream().noneMatch(KINDS::contains)
                || traits.stream().filter(KINDS::contains)
                        .map(kind -> swallowed && kind == Trait.LIQUID ? Trait.ORAL : kind).anyMatch(from::contains);
    }

    /**
     * Maps this dosage form and product-strength characteristics to the canonical administration unit used when
     * redrawing single-step structured directions ({@code Tabs}, {@code Caps}, {@code Drops}, {@code mL},
     * {@code Patch}, {@code Puffs}, {@code Sprays}, {@code Supp}, {@code gm}), failing closed with an empty string
     * whenever the administration unit is ambiguous or unsafe.
     *
     * @param hasVolume        boolean whether the product has a per-volume concentration (e.g. {@code mg/5 mL})
     * @param hasActivity      boolean whether the product is measured in activity units (e.g. {@code 100 UNIT/mL})
     * @param meteredActuation boolean whether the product strength is expressed per actuation/puff/dose
     * @return String canonical administration unit label, or empty string
     */
    String administrationUnit(boolean hasVolume, boolean hasActivity, boolean meteredActuation) {
        if (isNonCountableForm()) {
            return "";
        }
        String solidUnit = solidOrOrganUnit(hasVolume, hasActivity);
        if (solidUnit != null) {
            return solidUnit;
        }
        String sprayOrInhaled = sprayOrInhalationUnit(meteredActuation);
        if (sprayOrInhaled != null) {
            return sprayOrInhaled;
        }
        return liquidPowderOrSemiSolidUnit(hasVolume, hasActivity);
    }

    private boolean isNonCountableForm() {
        return unnamed || injectionWord || insert || stripWord || is(Trait.TEST_SUPPLY)
                || (capsuleWord && inhalationWord);                                // capsule for inhalation != puff
    }

    private String solidOrOrganUnit(boolean hasVolume, boolean hasActivity) {
        if (tabletWord) {
            return vaginalWord ? "" : "Tabs";
        }
        if (capsuleWord) {
            return "Caps";
        }
        if (is(Trait.EYE) || is(Trait.EAR)) {
            if (sprayWord) {
                return "Sprays";
            }
            // Ophthalmic/otic solutions, suspensions, emulsions, gel-forming solutions, and drops -> Drops.
            // Ophthalmic gels (bimodal drop vs ribbon) and ointments/creams fail closed.
            return (is(Trait.LIQUID) || dropsWord) && !is(Trait.TOPICAL) ? "Drops" : "";
        }
        if (dropsWord) {
            // Pediatric oral/concentrated drops (e.g. 80 mg/mL, 400 IU/mL) fail closed; plain drops -> Drops.
            return hasVolume || hasActivity ? "" : "Drops";
        }
        if (is(Trait.PATCH)) {
            return "Patch";
        }
        return is(Trait.SUPPOSITORY) ? "Supp" : null;
    }

    private String sprayOrInhalationUnit(boolean meteredActuation) {
        if (topicalModifier && (sprayWord || aerosolWord)) {
            return "";                                                             // topical spray/aerosol
        }
        if (sprayWord) {
            return "Sprays";
        }
        if (inhalationWord || aerosolWord || (is(Trait.POWDER) && (meteredWord || meteredActuation))) {
            return "Puffs";
        }
        return null;
    }

    private String liquidPowderOrSemiSolidUnit(boolean hasVolume, boolean hasActivity) {
        if (is(Trait.POWDER)) {
            // Reconstituted powder for solution/suspension needs a per-volume strength; plain powder fails closed.
            return is(Trait.LIQUID) && hasVolume && !hasActivity ? "mL" : "";
        }
        if (is(Trait.LIQUID) && !is(Trait.TOPICAL) && !lotionOrFoamWord) {
            return hasActivity ? "" : "mL";
        }
        if (semiSolidWord && !vaginalWord && !lotionOrFoamWord) {
            return "gm";
        }
        return "";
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
