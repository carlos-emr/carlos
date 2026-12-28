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

import io.github.carlos_emr.carlos.prescript.sig.ProductForm.Trait;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Works out how many units of the product one dose is: {@code 500 mg} of a 250 mg tablet is two
 * tablets, and {@code 250 mg} of a liquid with 250 mg in 5 mL is 5 mL.
 *
 * <p>A dose that does not fit the product gives no number and a {@link SigDoubt}. A drug typed in by hand
 * has no strength on record, but its name often says it: {@code Prednisone 5 mg}. Per Decision D5, a bare strength
 * dose with no recorded or named strength is withheld ({@link SigDoubt#STRENGTH_UNKNOWN}); only a bare-numbered
 * typed name matching the dose ({@code Lipitor 20} with {@code 20 mg}) may count as one unit, and a product edit
 * that loses a known strength disables that fallback as well.
 *
 * @since 2026-12-22
 */
final class ProductDoseResolver {

    /** More tablets, puffs or patches than anyone takes at one time. */
    private static final ExactAmount MOST_UNITS = ExactAmount.of(20);
    /** More than anyone takes at one time, even when it says how much each holds: {@code 25 x 50 mg tabs}. */
    private static final ExactAmount MOST_CHECKED_UNITS = ExactAmount.of(40);
    /** Maximum single-administration drops, mL, or unstated eye/ear units (corpus max 5; preserves eye flushes). */
    private static final ExactAmount MOST_EYE_OR_EAR_UNITS = ExactAmount.of(20);
    /** Maximum oral or topical drops per administration (preserves oral psychiatric drops such as 100 gouttes). */
    private static final ExactAmount MOST_ORAL_DROPS = ExactAmount.of(100);
    /** A bare number above this is no volume that anyone takes at once. */
    private static final ExactAmount MOST_MILLILITRES = ExactAmount.of(100);
    /** Maximum explicit millilitres per administration outside eye/ear (preserves PEG boluses and bowel preps). */
    private static final ExactAmount MOST_EXPLICIT_MILLILITRES = ExactAmount.of(1000);
    /** Maximum direct grams per administration for topical or vaginal formulations. */
    private static final ExactAmount MOST_GRAMS_TOPICAL = ExactAmount.of(100);
    /** Maximum direct grams per administration for bulk oral powders (preserves 68 g and 238 g PEG cleanouts). */
    private static final ExactAmount MOST_GRAMS_BULK_POWDER = ExactAmount.of(250);
    /** Maximum single-administration sprays, pumps, vials, sachets, scoops, or applications. */
    private static final ExactAmount MOST_SPRAYED_OR_PACKED = ExactAmount.of(10);
    /** More cream than a pump or an applicator holds: {@code 1 pump (30 g)} names the tube. */
    private static final ExactAmount MOST_GRAMS_OF_CREAM = ExactAmount.of(10);
    /** More powder than a scoop holds. */
    private static final ExactAmount MOST_GRAMS_OF_POWDER = ExactAmount.of(50);
    /** What a tablet with vitamins holds at least; fewer units of activity may be insulin. */
    private static final ExactAmount LEAST_UNITS_IN_A_TABLET = ExactAmount.of(200);
    /** No tablet holds more: 2 g is several tablets, and 17 g a powder. */
    private static final ExactAmount MOST_GRAMS_IN_A_TABLET = ExactAmount.fraction(3, 2);
    /** A larger number without a unit may be millilitres: {@code 60 PR at bedtime}. */
    private static final ExactAmount MOST_ENEMAS = ExactAmount.of(2);
    /** The largest vials for one dose, of piperacillin with tazobactam. An enema holds up to 4 g. */
    private static final ExactAmount MOST_GRAMS_IN_A_VIAL = ExactAmount.fraction(9, 2);
    /** Amounts of drug between 5 and 20 mg are mostly multiples of this. */
    private static final ExactAmount USUAL_STEP = ExactAmount.of(5);
    /** A number without a unit is counted from the strength up to this many units. */
    private static final ExactAmount MOST_NAMED_UNITS = ExactAmount.of(4);
    /** What a sachet holds at least. A bottle of powder holds milligrams in each spoonful. */
    private static final ExactAmount LEAST_GRAMS_IN_A_SACHET = ExactAmount.ONE;

    private static final Set<String> APPLYING = Set.of("apply", "rub", "rub well in", "massage", "instill", "spray");
    private static final Set<String> ON_THE_BODY = Set.of("TOP.", "PV");
    private static final Set<String> INJECTING_ROUTES = Set.of("SC", "IM", "IV");
    private static final Set<String> INHALING = Set.of("inhale", "nebulize", "puff");
    private static final Set<DoseUnit> NEVER_INJECTED = Set.of(DoseUnit.PUFF, DoseUnit.SPRAY, DoseUnit.PUMP,
            DoseUnit.APPLICATION);
    private static final Set<DoseUnit> NEVER_PER_VOLUME = Set.of(DoseUnit.TABLET, DoseUnit.CAPSULE,
            DoseUnit.LOZENGE, DoseUnit.SUPPOSITORY, DoseUnit.PATCH);
    /** After one of these verbs an amount of drug may be any number of puffs or vials, so none is guessed. */
    private static final Set<String> NEVER_ONE_UNIT = Set.of("inhale", "inject", "insert", "use");

    private final ProductForm form;
    /** The strength on record or, for a drug that was typed in by hand, the one in its name. */
    private final ProductStrength strength;
    private final boolean weighed;
    private final boolean applied;
    private final boolean injected;
    private final boolean swallowed;
    private final boolean inhaled;
    private final boolean rectal;
    private final boolean eyeOrEar;
    /** A liquid, a powder or a cream, of which a bare number says nothing. Drops for a named eye or ear are counted. */
    private final boolean isPoured;
    /** One amount of drug is prescribed, and its verb does not speak of puffs or vials. */
    private final boolean mayBeOneUnit;
    private final boolean hasAmountsOfDrug;
    private final Consumer<SigDoubt> doubts;

    /**
     * Resolves the doses of one direction.
     *
     * @param product  ProductContext the product
     * @param form     ProductForm its form
     * @param strength ProductStrength its strength, on record or in a name
     * @param reading  SigReading the direction, whose verb and routes say how the product is used
     * @param doubts   Consumer of SigDoubt receives what stands in the way of a quantity
     */
    ProductDoseResolver(ProductContext product, ProductForm form, ProductStrength strength, SigReading reading,
            Consumer<SigDoubt> doubts) {
        this.form = form;
        this.injected = reading.method().verb().equals("inject")
                || reading.routes().stream().anyMatch(INJECTING_ROUTES::contains);
        boolean tabletTaken = form.is(Trait.ORAL_SOLID) && reading.routes().contains("PO");
        this.applied = APPLYING.contains(reading.method().verb())
                || reading.routes().stream().anyMatch(ON_THE_BODY::contains)
                || !injected && !tabletTaken && isPutOnTheBody(reading);
        this.rectal = reading.routes().contains("PR");
        this.inhaled = reading.routes().contains("INH") || INHALING.contains(reading.method().verb());
        this.eyeOrEar = form.is(Trait.EYE) || form.is(Trait.EAR)
                || reading.steps().stream().flatMap(step -> step.doses().stream())
                        .anyMatch(dose -> dose.site() != null
                                && (dose.site().organ() == Site.Organ.EYE || dose.site().organ() == Site.Organ.EAR));
        this.mayBeOneUnit = !product.requireKnownStrength() && !NEVER_ONE_UNIT.contains(reading.method().verb())
                && hasOneAmountOfDrug(reading);
        this.hasAmountsOfDrug = reading.steps().stream().flatMap(step -> step.doses().stream())
                .map(SigReading.TimedDose::dose).filter(Objects::nonNull)
                .anyMatch(dose -> dose.unit().isStrength() && !dose.saysWhatEachUnitHolds());
        this.isPoured = isPoured(form, strength, reading);
        this.swallowed = reading.routes().contains("PO") || form.is(Trait.ORAL_SOLID);
        boolean unrecorded = product.dosage().isBlank() || !strength.written();
        this.weighed = form.is(Trait.TOPICAL) || form.is(Trait.POWDER) && (applied || strength.isPure())
                || unrecorded && !form.is(Trait.ORAL_SOLID)
                && (applied || form.is(Trait.POWDER) || product.isMeasuredInGrams());
        // "Voltaren gel 100 g": the size of the tube
        boolean tube = weighed && unrecorded && strength.isOnlyIn(DoseUnit.GRAM);
        boolean drawnUp = injected && strength.volume() != null && ProductStrength.of(product.dosage()).volume() == null;
        this.strength = tube ? ProductStrength.NONE : drawnUp ? ProductStrength.UNREADABLE : strength;
        this.doubts = doubts;
    }

    /**
     * Whether the product is injected. A vial of powder is dissolved in any volume.
     *
     * @return boolean {@code true} when the direction says so
     */
    boolean isInjected() {
        return injected;
    }

    /**
     * Whether a dose resolves to millilitres or grams rather than whole counted units.
     *
     * @param dose Dose a dose in the direction, or {@code null}
     * @return String {@code "mL"}, {@code "g"}, or empty for counted units
     */
    String quantityUnit(Dose dose) {
        if (dose == null) {
            return "";
        }
        DoseUnit unit = dose.unit();
        if (unit == DoseUnit.GRAM && weighed && !injected) {
            return "g";
        }
        if (unit.isStrength()) {
            return strength.volume() != null && !rectal && !(dose.isFixed() && isWholeEnema(dose.max(), unit))
                    ? "mL" : "";
        }
        Dose.Strength beside = dose.strength();
        if (beside != null && beside.unit().isStrength() && usesBesideWeight(dose, beside)) {
            return "g";
        }
        // ofCount withholds bare volumes. Accepted implicit counts such as "1 PR" are never millilitres.
        return unit == DoseUnit.MILLILITRE ? "mL" : "";
    }

    /** {@code 2 g to the affected area}, {@code 2 g to the left knee}. */
    private static boolean isPutOnTheBody(SigReading reading) {
        return reading.onBody() || reading.steps().stream().flatMap(step -> step.doses().stream())
                .anyMatch(dose -> dose.site() != null && dose.site().organ() == Site.Organ.ELSEWHERE);
    }

    private static boolean isPoured(ProductForm form, ProductStrength strength, SigReading reading) {
        boolean poured = form.is(Trait.LIQUID) || form.is(Trait.TOPICAL) || form.is(Trait.POWDER)
                || form.isUnknown() && strength.volume() != null;
        // Ophthalmic ointments and gels are non-liquid semi-solids, so bare unitless numbers must be withheld.
        boolean semiSolid = form.is(Trait.TOPICAL) && !form.is(Trait.LIQUID);
        boolean dropped = !semiSolid && (form.is(Trait.EYE) || form.is(Trait.EAR) || form.is(Trait.DROPS)
                || form.is(Trait.SPRAYED)
                || reading.steps().stream().flatMap(step -> step.doses().stream())
                        .anyMatch(dose -> dose.site() != null));
        boolean inhaled = form.is(Trait.POWDER) && !form.is(Trait.LIQUID) && reading.routes().contains("INH");
        return poured && !dropped && !inhaled;                                     // "1 inh BID" of an inhaled powder
    }

    /** {@code 1 tab BID, then 500 mg daily}: nothing says that the tablet holds 500 mg. */
    private static boolean hasOneAmountOfDrug(SigReading reading) {
        List<Dose> doses = reading.steps().stream().flatMap(step -> step.doses().stream())
                .map(SigReading.TimedDose::dose).filter(Objects::nonNull).toList();
        List<Dose> amounts = doses.stream()
                .filter(dose -> dose.unit().isStrength() && !dose.saysWhatEachUnitHolds()).toList();
        return doses.stream().noneMatch(dose -> dose.unit().isCounted() && dose.strength() == null)
                && amounts.stream().allMatch(dose -> dose.sameAmount(amounts.getFirst())
                || dose.holdsAsMuchAs(amounts.getFirst()));
    }

    /**
     * Works out one dose.
     *
     * @param dose Dose the dose, or {@code null}
     * @return UnitCount units of the product, or {@code null} when the dose cannot be counted
     */
    UnitCount resolve(Dose dose) {
        if (dose == null) {
            return null;
        }
        // A per-volume strength cannot establish a solid dose count, even with a missing catalog form.
        boolean solidWithVolume = strength.volume() != null && (form.is(Trait.ORAL_SOLID)
                || form.is(Trait.PATCH) || form.is(Trait.SUPPOSITORY) || NEVER_PER_VOLUME.contains(dose.unit()));
        if (solidWithVolume || form.is(Trait.EXTERNAL) && (injected || swallowed) || form.is(Trait.ORAL_SOLID) && injected
                || form.is(Trait.SPLITTABLE) && inhaled) {
            return doubt(SigDoubt.UNIT_OF_ANOTHER_FORM);                           // "inject" a tablet
        }
        Dose.Strength beside = dose.strength();
        if (beside != null && beside.scope() == Dose.Scope.BESIDE) {
            // "100 mcg with 25 mcg tab" of a 25 mcg tablet: that tablet is the one prescribed here
            boolean one = !dose.unit().isStrength() && dose.isFixed() && dose.max().sameValue(ExactAmount.ONE);
            boolean own = !one && strength.isHeldBy(beside.amount(), beside.unit(), ExactAmount.ONE);
            return own ? doubt(SigDoubt.TWO_DOSES) : resolve(dose.alone());
        }
        // A count beside an amount ("1000 IU (2 tabs)") still needs to agree with the selected product.
        if (strength.requiresActivityConversion(dose.unit())
                || beside != null && strength.requiresActivityConversion(beside.unit())) {
            return doubt(SigDoubt.ACTIVITY_MASS_MISMATCH);
        }
        return dose.unit().isStrength() ? ofStrength(dose) : ofCount(dose);
    }

    private UnitCount doubt(SigDoubt why) {
        doubts.accept(why);
        return null;
    }

    // ---- an amount of drug

    private UnitCount ofStrength(Dose dose) {
        if (dose.isPairOrRange() && strength.ingredients().size() < 2) {
            return doubt(SigDoubt.NUMBER_UNCLEAR);                                 // "100-50 mg" of a 50 mg tablet
        }
        DoseUnit unit = dose.unit();
        if (unit == DoseUnit.GRAM && weighed && !injected) {
            return ofWeighedGrams(dose);
        }
        if (unit == DoseUnit.INTERNATIONAL_UNIT && (isActivityOfALiquid(dose) || isCountOrActivity(dose))) {
            return doubt(SigDoubt.DOSE_IN_UNITS);
        }
        if (form.is(Trait.TOPICAL) || form.is(Trait.ORAL_SOLID) && (applied || injected)) {
            return doubt(SigDoubt.STRENGTH_NOT_CONVERTIBLE);
        }
        if (!strength.written() && (rectal || !form.is(Trait.LIQUID) || injected && form.is(Trait.POWDER))) {
            return explicitUnits(dose);
        }
        return convertStrengthToProductUnits(dose, unit);
    }

    private UnitCount ofWeighedGrams(Dose dose) {
        ExactAmount maxGrams = form.is(Trait.POWDER) || !form.is(Trait.TOPICAL) && !applied
                ? MOST_GRAMS_BULK_POWDER : MOST_GRAMS_TOPICAL;
        return dose.max().isAbove(maxGrams)
                ? doubt(SigDoubt.IMPLAUSIBLE_COUNT) : new UnitCount(dose.min(), dose.max());
    }

    private UnitCount convertStrengthToProductUnits(Dose dose, DoseUnit unit) {
        if (strength.isNumberOnly()) {
            // "20 mg" of "Lipitor 20" is one tablet; for "40 mg" the name would have to say 20 of what
            boolean same = strength.ingredients().getFirst().amount().sameValue(dose.min());
            return same && !isVolumeMissing() ? asOneUnit(dose) : doubt(SigDoubt.STRENGTH_NOT_CONVERTIBLE);
        }
        if (!strength.isComparableWith(unit)) {
            return doubt(strength.written() ? SigDoubt.STRENGTH_NOT_CONVERTIBLE : SigDoubt.STRENGTH_UNKNOWN);
        }
        if (isVolumeMissing()) {
            return doubt(SigDoubt.STRENGTH_UNKNOWN);
        }
        if (contradictsUnitStrength(dose)) {
            return doubt(SigDoubt.STRENGTH_CONTRADICTS_COUNT);                     // "2 x 500 mg" of a 250 mg tablet
        }
        if (strength.hourly() && dose.strength() == null && !strength.isHeldBy(dose.max(), unit, ExactAmount.ONE)) {
            return doubt(SigDoubt.STRENGTH_NOT_CONVERTIBLE);
        }
        if (isWrittenAsBothIngredients(dose) || dose.isFixed() && isWholeEnema(dose.max(), unit)) {
            return UnitCount.ONE;
        }
        UnitCount held = unitsHolding(dose);
        if (held == null) {
            return doubt(SigDoubt.STRENGTH_NOT_CONVERTIBLE);
        }
        return strength.volume() == null ? asUnits(held) : asVolume(held);
    }

    private boolean contradictsUnitStrength(Dose dose) {
        return dose.saysWhatEachUnitHolds() && strength.volume() == null
                && !strength.isHeldBy(dose.strength().amount(), dose.strength().unit(), ExactAmount.ONE);
    }

    private UnitCount unitsHolding(Dose dose) {
        if (strength.ingredients().size() > 1) {
            return new CombinationDoseResolver(strength, form.is(Trait.SPLITTABLE)).resolve(dose);
        }
        return dose.second() != null ? null                                        // "875/125 mg" of an 875 mg tablet
                : new UnitCount(strength.holding(dose.min(), dose.unit()), strength.holding(dose.max(), dose.unit()));
    }

    /** {@code 125 mg} of a suspension with 125 mg in an unknown volume. A vial and a sachet are counted. */
    private boolean isVolumeMissing() {
        boolean counted = form.is(Trait.POWDER)
                && (injected || strength.isAtLeast(LEAST_GRAMS_IN_A_SACHET, DoseUnit.GRAM));
        return form.is(Trait.LIQUID) && strength.volume() == null && !counted;
    }

    /** {@code 5 mg-10 mg} looks like a range, but is the name of a tablet with 5 mg and 10 mg. */
    private boolean isWrittenAsBothIngredients(Dose dose) {
        if (!dose.hyphenated() || dose.second() != null || dose.isFixed() || strength.ingredients().size() != 2) {
            return false;
        }
        return strength.isHeldBy(dose.min(), dose.unit(), ExactAmount.ONE)
                && strength.isHeldBy(dose.max(), dose.unit(), ExactAmount.ONE);
    }

    /** Units of activity of a liquid, such as insulin, are not counted until issue 7335 is settled. */
    private boolean isActivityOfALiquid(Dose dose) {
        boolean tablet = swallowed || form.isUnknown() && !applied && !LEAST_UNITS_IN_A_TABLET.isAbove(dose.min());
        return injected || form.is(Trait.LIQUID) || strength.volume() != null || !strength.written() && !tablet;
    }

    /** {@code 10 units} of a tablet without a strength may be ten tablets or ten units of activity. */
    private boolean isCountOrActivity(Dose dose) {
        boolean one = dose.isFixed() && dose.max().sameValue(ExactAmount.ONE);
        return !strength.written() && !one && !dose.min().isAbove(MOST_UNITS);
    }

    /**
     * Without a recorded product strength, only an explicit unit multiplier ({@code 2 x 500 mg}) says how many units
     * are taken; a bare strength dose is withheld with {@link SigDoubt#STRENGTH_UNKNOWN} (decision 5).
     */
    private UnitCount explicitUnits(Dose dose) {
        boolean drawnUp = injected && (dose.unit() == DoseUnit.MILLIEQUIVALENT || dose.unit() == DoseUnit.MILLIMOLE);
        if (!drawnUp && !dose.min().isZero() && dose.saysWhatEachUnitHolds()) {
            ExactAmount each = dose.strength().amount();
            if (!each.isZero()) {
                return ofCount(Dose.of(dose.min().dividedBy(each), dose.max().dividedBy(each),
                        DoseUnit.UNSTATED, false));
            }
        }
        return doubt(SigDoubt.STRENGTH_UNKNOWN);
    }

    /**
     * When the product name gives a bare number matching the written dose ({@code Lipitor 20} and {@code 20 mg}),
     * counts it as one unit when one unit can hold as much.
     */
    private UnitCount asOneUnit(Dose dose) {
        // "20 mEq IV" is drawn up from any number of vials
        boolean drawnUp = injected && (dose.unit() == DoseUnit.MILLIEQUIVALENT || dose.unit() == DoseUnit.MILLIMOLE);
        if (!drawnUp && !dose.min().isZero() && dose.saysWhatEachUnitHolds()) {
            ExactAmount each = dose.strength().amount();
            if (!each.isZero()) {
                return ofCount(Dose.of(dose.min().dividedBy(each), dose.max().dividedBy(each),
                        DoseUnit.UNSTATED, false));
            }
        }
        // "500 mg" of a powder and "apply 5 mg" of an unknown product say nothing about how much is handed out;
        // "1 g IV" of a powder is a vial, and "250 mcg/dose" of an inhaled one an inhalation
        boolean vial = injected
                && !dose.unit().inBaseUnits(dose.max()).isAbove(DoseUnit.GRAM.inBaseUnits(ExactAmount.ONE));
        boolean loose = form.is(Trait.POWDER) && (injected || !form.is(Trait.LIQUID)) && !vial && !inhaled
                && dose.unit().measuresSameAs(DoseUnit.GRAM);
        boolean open = loose || applied && form.isUnknown();
        boolean one = mayBeOneUnit && dose.isFixed() && !dose.min().isZero() && !drawnUp && !open
                && fitsInOneUnit(dose);
        return one ? UnitCount.ONE : doubt(SigDoubt.STRENGTH_UNKNOWN);
    }

    private boolean fitsInOneUnit(Dose dose) {
        boolean anySize = !form.isUnknown() && !form.is(Trait.ORAL_SOLID) && !rectal;  // a sachet or a kit
        ExactAmount most = injected || rectal ? MOST_GRAMS_IN_A_VIAL : MOST_GRAMS_IN_A_TABLET;
        return anySize || !dose.unit().measuresSameAs(DoseUnit.GRAM)
                || !dose.unit().inBaseUnits(dose.max()).isAbove(DoseUnit.GRAM.inBaseUnits(most));
    }

    private UnitCount asUnits(UnitCount units) {
        int parts = form.is(Trait.SPLITTABLE) ? 4 : 1;
        boolean divides = units.min().times(parts).wholeValue() > 0 && units.max().times(parts).wholeValue() > 0;
        // "17 g" of a powder with 3.4 g in a spoonful is an amount of the powder, not five spoonfuls
        boolean ofPowder = form.is(Trait.POWDER) && !injected && units.max().isAbove(MOST_NAMED_UNITS)
                && strength.isAtLeast(LEAST_GRAMS_IN_A_SACHET, DoseUnit.GRAM);
        if (!divides || ofPowder) {
            return doubt(SigDoubt.STRENGTH_NOT_CONVERTIBLE);
        }
        return units.max().isAbove(MOST_UNITS) ? doubt(SigDoubt.IMPLAUSIBLE_COUNT) : units;
    }

    /** {@code 4 g PR} of enemas of 4 g / 60 mL: enemas are counted, not poured. */
    private boolean isWholeEnema(ExactAmount amount, DoseUnit unit) {
        return rectal && strength.volume() != null && strength.isHeldBy(amount, unit, strength.volume());
    }

    private UnitCount asVolume(UnitCount volume) {
        if (rectal) {
            return doubt(SigDoubt.STRENGTH_NOT_CONVERTIBLE);
        }
        return applied || !volume.isMeasurableVolume() ? doubt(SigDoubt.IMPLAUSIBLE_COUNT) : volume;
    }

    // ---- a number of units

    private UnitCount ofCount(Dose dose) {
        if (!form.isTakenIn(dose.unit()) || isInjection() && NEVER_INJECTED.contains(dose.unit())) {
            return doubt(SigDoubt.UNIT_OF_ANOTHER_FORM);
        }
        if (isUnstatedPouredOrInjected(dose)) {
            return doubt(SigDoubt.UNIT_MISSING);                           // "1 BID" of a syrup, "10 BID" of insulin
        }
        Dose.Strength beside = dose.strength();
        if (beside == null && isWeighedSpoonOfPowder(dose)) {
            return doubt(SigDoubt.STRENGTH_NOT_CONVERTIBLE);               // "4 tsp" of a powder that is weighed
        }
        if (beside != null && beside.unit().isStrength()) {
            if (usesBesideWeight(dose, beside)) {
                return weightOf(dose, beside);
            }
            SigDoubt besideDoubt = checkBesideStrength(dose, beside);
            if (besideDoubt != null) {
                return doubt(besideDoubt);
            }
        }
        return resolveCountAfterBesideCheck(dose, beside);
    }

    private boolean isUnstatedPouredOrInjected(Dose dose) {
        if (dose.unit() != DoseUnit.UNSTATED) {
            return false;
        }
        boolean activity = isInjection() && !(dose.isFixed() && dose.max().sameValue(ExactAmount.ONE));
        boolean poured = isPoured && !(rectal && !dose.max().isAbove(MOST_ENEMAS));        // "1 PR": one enema
        return poured || activity;
    }

    private boolean isWeighedSpoonOfPowder(Dose dose) {
        return strength.isPure() && form.is(Trait.POWDER) && !injected && dose.unit() == DoseUnit.MILLILITRE;
    }

    private boolean usesBesideWeight(Dose dose, Dose.Strength beside) {
        boolean spoons = form.is(Trait.POWDER) && beside.unit() == DoseUnit.GRAM
                && (dose.unit() == DoseUnit.SCOOP || strength.isPure() && dose.unit() == DoseUnit.MILLILITRE)
                && !(strength.isComparableWith(beside.unit()) && !strength.isPure() && agrees(dose, beside));
        return spoons || form.is(Trait.TOPICAL) && dose.unit() != DoseUnit.MILLILITRE;
    }

    private SigDoubt checkBesideStrength(Dose dose, Dose.Strength beside) {
        // "10 mL (500 mg)" of a liquid with 250 mg in an unknown volume cannot be checked, and neither can
        // "1 vial (5 mg)" of a solution of 2 mg/mL
        boolean unchecked = strength.volume() == null
                ? dose.unit() == DoseUnit.MILLILITRE || dose.unit() == DoseUnit.VIAL && form.is(Trait.LIQUID)
                : dose.unit() == DoseUnit.VIAL && strength.volume().sameValue(ExactAmount.ONE);
        if (!unchecked && strength.isComparableWith(beside.unit()) && !agrees(dose, beside)) {
            return SigDoubt.STRENGTH_CONTRADICTS_COUNT;
        }
        if (!strength.isComparableWith(beside.unit()) && beside.scope() == Dose.Scope.RESTATED) {
            return SigDoubt.STRENGTH_UNKNOWN;
        }
        return null;
    }

    private UnitCount resolveCountAfterBesideCheck(Dose dose, Dose.Strength beside) {
        boolean confirmed = beside != null && beside.unit().isStrength()           // "2.5 (12.5 mg) daily"
                && (beside.scope() != Dose.Scope.IN_ALL || isHeldBy(beside, dose.max()));
        if (dose.unit() == DoseUnit.UNSTATED && !confirmed
                && (mayBeAnAmountOfDrug(dose.min()) || mayBeAnAmountOfDrug(dose.max())
                        || hasAmountsOfDrug && mayBeOneMoreAmount(dose.max()))) {
            return doubt(SigDoubt.UNIT_MISSING);                                   // "0.125 daily" of a 0.125 mg tablet
        }
        ExactAmount named = unitsNamedByStrength(dose);
        if (named != null) {
            // "Take 500 BID" of a 500 mg tablet is one tablet; "Take 10 daily" of a 5 mg tablet is ten or two
            return dose.max().isAbove(MOST_UNITS) ? new UnitCount(named, named) : doubt(SigDoubt.UNIT_MISSING);
        }
        ExactAmount most = maxPlausibleCount(dose, beside);
        return most != null && dose.max().isAbove(most)
                ? doubt(SigDoubt.IMPLAUSIBLE_COUNT) : new UnitCount(dose.min(), dose.max());
    }

    private ExactAmount maxPlausibleCount(Dose dose, Dose.Strength beside) {
        boolean measured = form.is(Trait.LIQUID) || form.is(Trait.TOPICAL) || strength.volume() != null;
        boolean checked = beside != null && beside.unit().isStrength() && strength.isComparableWith(beside.unit());
        return switch (dose.unit()) {
            case PATCH, SUPPOSITORY, APPLICATOR -> MOST_NAMED_UNITS;
            case SPRAY, PUMP, VIAL, SACHET, SCOOP, APPLICATION -> MOST_SPRAYED_OR_PACKED;
            case DROP -> eyeOrEar ? MOST_EYE_OR_EAR_UNITS : MOST_ORAL_DROPS;
            case MILLILITRE -> eyeOrEar ? MOST_EYE_OR_EAR_UNITS : MOST_EXPLICIT_MILLILITRES;
            case UNSTATED -> eyeOrEar ? MOST_EYE_OR_EAR_UNITS : (measured ? MOST_MILLILITRES : MOST_UNITS);
            default -> checked ? MOST_CHECKED_UNITS : MOST_UNITS;
        };
    }

    /** A solution with units in each millilitre, such as insulin, is injected. */
    private boolean isInjection() {
        boolean activity = strength.volume() != null && strength.ingredients().stream()
                .allMatch(each -> each.unit() == DoseUnit.INTERNATIONAL_UNIT);
        return activity && !form.is(Trait.ORAL) && !form.is(Trait.TOPICAL);
    }

    /**
     * Whether a number without a unit may be an amount of drug. Up to four whole tablets are written like that every
     * day, and {@code 1/2 daily} is half a tablet, whatever it holds. {@code 0.125}, {@code 1/5} and {@code 12.5} are
     * no parts of a tablet that anyone takes. {@code 2.5 daily} of a 5 mg tablet may be half a tablet or two and a
     * half.
     */
    private boolean mayBeAnAmountOfDrug(ExactAmount number) {
        if (number.wholeValue() >= 0) {
            return number.isAbove(MOST_NAMED_UNITS) && !number.isAbove(MOST_UNITS) && mayBeMilligrams(number);
        }
        boolean part = number.times(4).wholeValue() > 0 || number.times(3).wholeValue() > 0;
        boolean decimal = !number.isFraction();
        return !part || number.isAbove(MOST_NAMED_UNITS)
                || decimal && strength.ingredients().stream().anyMatch(each -> isDose(number, each));
    }

    /** {@code 4 mg daily x 7 days, then 2 daily x 7 days} of a 4 mg tablet: two tablets, or half of one. */
    private boolean mayBeOneMoreAmount(ExactAmount number) {
        return strength.ingredients().isEmpty()
                || strength.ingredients().stream().anyMatch(each -> isDose(number, each));
    }

    /**
     * Whether a whole number above four may be milligrams: {@code 10 daily} is half of a 20 mg tablet, or ten of them.
     * 5, 10, 15 and 20 are usual amounts of drug, whatever the tablet holds. Of a 1 mg tablet both readings are the
     * same.
     */
    private boolean mayBeMilligrams(ExactAmount number) {
        boolean dropped = form.is(Trait.LIQUID) || strength.volume() != null;      // "10 BID in the left ear"
        List<ExactAmount> units = strength.ingredients().stream().map(each -> number.dividedBy(each.amount())).toList();
        if (dropped || units.isEmpty() && applied || !units.isEmpty() && units.stream().allMatch(number::sameValue)) {
            return false;
        }
        return number.dividedBy(USUAL_STEP).wholeValue() > 0
                || units.stream().anyMatch(held -> number.isAbove(held) && held.times(4).wholeValue() > 0);
    }

    /** Whether so many milligrams, or so much in the unit of the strength, come to another number of units. */
    private boolean isDose(ExactAmount number, ProductStrength.Ingredient each) {
        ExactAmount units = number.dividedBy(each.amount());
        ExactAmount inMilligrams = each.unit() == DoseUnit.MICROGRAM ? units.times(1000) : units;
        return !units.sameValue(number) && (UnitCount.isTakenAtOnce(units, form.is(Trait.SPLITTABLE))
                || UnitCount.isTakenAtOnce(inMilligrams, form.is(Trait.SPLITTABLE)));
    }

    /** How many units hold a number without a unit, when it may be an amount of drug, or {@code null}. */
    private ExactAmount unitsNamedByStrength(Dose dose) {
        boolean large = dose.unit() == DoseUnit.UNSTATED && dose.isFixed() && dose.strength() == null
                && dose.max().isAbove(MOST_NAMED_UNITS);
        boolean solid = form.is(Trait.ORAL_SOLID) || form.isUnknown() && !dose.max().isAbove(MOST_UNITS);
        if (!large || !solid || strength.volume() != null || strength.ingredients().isEmpty()) {
            return null;
        }
        if (strength.ingredients().size() > 1) {                                   // "875 BID" of 875 mg/125 mg
            return comboUnitNamedByStrength(dose);
        }
        ExactAmount units = dose.max().dividedBy(strength.ingredients().getFirst().amount());
        return units.wholeValue() > 0 && !units.isAbove(MOST_UNITS) && !units.isAbove(MOST_NAMED_UNITS) ? units : null;
    }

    private ExactAmount comboUnitNamedByStrength(Dose dose) {
        if (!dose.max().isAbove(MOST_UNITS) || strength.isNumberOnly()) {
            return null;
        }
        List<ProductStrength.Ingredient> matched = strength.ingredients().stream()
                .filter(each -> each.amount().sameValue(dose.max())).toList();
        if (matched.size() != 1) {
            return null;
        }
        ProductStrength.Ingredient candidate = matched.getFirst();
        if (!candidate.unit().isStrength() || candidate.unit() == DoseUnit.INTERNATIONAL_UNIT
                || !strength.ingredients().stream().allMatch(each -> candidate.unit().measuresSameAs(each.unit()))) {
            return null;
        }
        ExactAmount candidateBase = candidate.unit().inBaseUnits(candidate.amount());
        if (strength.ingredients().stream()
                .anyMatch(each -> each.unit().inBaseUnits(each.amount()).isAbove(candidateBase))) {
            return null;
        }
        UnitCount resolved = new CombinationDoseResolver(strength, form.is(Trait.SPLITTABLE))
                .resolve(Dose.of(dose.max(), dose.max(), candidate.unit(), false));
        return resolved != null && resolved.min().sameValue(ExactAmount.ONE)
                && resolved.max().sameValue(ExactAmount.ONE) ? ExactAmount.ONE : null;
    }

    /** {@code 2 pumps (2.5 g)}, {@code 1 capful (17 g)}: a cream or a powder is dispensed by weight. */
    private UnitCount weightOf(Dose dose, Dose.Strength beside) {
        boolean weight = beside.unit() == DoseUnit.GRAM && beside.scope() != Dose.Scope.EACH && !dose.max().isZero();
        if (!weight) {
            return doubt(SigDoubt.STRENGTH_NOT_CONVERTIBLE);
        }
        ExactAmount most = form.is(Trait.POWDER) ? MOST_GRAMS_OF_POWDER : MOST_GRAMS_OF_CREAM;
        if (beside.amount().dividedBy(dose.max()).isAbove(most)) {
            return doubt(SigDoubt.IMPLAUSIBLE_COUNT);                              // "1 pump (30 g)"
        }
        return new UnitCount(beside.amount().times(dose.min()).dividedBy(dose.max()), beside.amount());
    }

    /** Whether a strength beside a count is the product's own, or what the whole count of this product holds. */
    private boolean agrees(Dose dose, Dose.Strength beside) {
        // "1 enema (4 g)" of 4 g/60 mL, "1 syringe (40 mg)" of 40 mg/0.4 mL
        boolean whole = strength.volume() != null
                && (rectal && dose.unit() != DoseUnit.MILLILITRE || dose.unit() == DoseUnit.VIAL);
        ExactAmount one = whole ? strength.volume() : ExactAmount.ONE;
        boolean each = (whole || strength.volume() == null) && isHeldBy(beside, one);
        boolean total = isHeldBy(beside, dose.max().times(one));
        return switch (beside.scope()) {
            case EACH -> each;
            case TOTAL, RESTATED -> total;
            case UNSAID -> each || total;
            case BESIDE -> true;
            // "1 tab (total dose 75 mg)" of a 25 mg tablet: the rest comes from another one
            case IN_ALL -> total || isAtMost(beside, dose.max().times(one));
        };
    }

    private boolean isAtMost(Dose.Strength beside, ExactAmount units) {
        return matchesIngredients(beside, held -> !units.isAbove(held));
    }

    private boolean isHeldBy(Dose.Strength written, ExactAmount units) {
        return matchesIngredients(written, units::sameValue);
    }

    /** Each written amount must match a distinct ingredient, even when both amounts are equal. */
    private boolean matchesIngredients(Dose.Strength written, Predicate<ExactAmount> fits) {
        boolean foundFirst = false;
        boolean foundSecond = false;
        for (ProductStrength part : strength.parts(written.unit())) {
            boolean first = fits.test(part.holding(written.amount(), written.unit()));
            boolean second = written.second() != null && fits.test(part.holding(written.second(), written.unit()));
            if (first && (written.second() == null || foundSecond) || second && foundFirst) {
                return true;
            }
            foundFirst |= first;
            foundSecond |= second;
        }
        return false;
    }

    /**
     * Whether the product may be split into parts (such as an immediate-release tablet).
     *
     * @return boolean {@code true} when fractional units are physically achievable
     */
    boolean isSplittable() {
        return form.is(Trait.SPLITTABLE);
    }

    /**
     * Whether a strength-written dose resolves to counted units compatible with {@code unit}.
     *
     * @param dose Dose the dose
     * @param unit DoseUnit unit of a written maximum
     * @return boolean {@code true} when the resolved units are counted and match the product form
     */
    boolean isCountedIn(Dose dose, DoseUnit unit) {
        return quantityUnit(dose).isEmpty() && unit.isCounted() && form.isTakenIn(unit);
    }

    /**
     * Converts a written maximum's per-period allowance into the dispensing unit produced by {@link #resolve(Dose)},
     * or returns {@code null} when the limit cannot be converted unambiguously.
     *
     * @param dose     Dose the written dose
     * @param resolved UnitCount the resolved dispensing units for one administration
     * @param limit    SigPhrase.Maximum the written maximum
     * @return ExactAmount per-period allowance in resolved dispensing units, or {@code null}
     */
    ExactAmount capInResolvedUnits(Dose dose, UnitCount resolved, SigPhrase.Maximum limit) {
        String dispenseUnit = quantityUnit(dose);
        DoseUnit limitUnit = limit.unit();
        if (limitUnit == DoseUnit.GRAM && dispenseUnit.equals("g")) {
            return limit.amount();
        }
        if (limitUnit.isStrength()) {
            if (dispenseUnit.equals("g") || strength.isNumberOnly() || strength.hourly() || isVolumeMissing()
                    || rectal && strength.volume() != null
                    || !strength.isComparableWith(limitUnit) || ingredientsIn(limitUnit) != 1) {
                return null;
            }
            ExactAmount held = strength.parts(limitUnit).getFirst().holding(limit.amount(), limitUnit);
            if (strength.volume() != null && dispenseUnit.isEmpty()) {
                // A concentration gives mL, not drops or containers. Only a whole vial
                // with an established volume can turn that into a count (as in drugInCountedProduct).
                return dose.unit() == DoseUnit.VIAL && !strength.volume().sameValue(ExactAmount.ONE)
                        ? held.dividedBy(strength.volume()) : null;
            }
            return held;
        }
        if (limitUnit == DoseUnit.MILLILITRE) {
            return dispenseUnit.equals("mL") ? limit.amount() : null;
        }
        if (limitUnit.isCounted()) {
            if (dispenseUnit.equals("g")) {
                return limitUnit == dose.unit() && dose.isFixed() && !dose.max().isZero()
                        ? limit.amount().times(resolved.max()).dividedBy(dose.max()) : null;
            }
            if (!dispenseUnit.isEmpty()) {
                return null;
            }
            boolean sameCounted = limitUnit == dose.unit()
                    || dose.unit().isCounted() && dose.unit().addsUpWith(limitUnit);
            boolean converted = (dose.unit().isStrength() || dose.unit() == DoseUnit.UNSTATED)
                    && form.isTakenIn(limitUnit);
            return sameCounted || converted ? limit.amount() : null;
        }
        if (limitUnit == DoseUnit.UNSTATED) {
            boolean oneUnit = dispenseUnit.isEmpty() && dose.isFixed() && resolved.isFixed()
                    && resolved.max().sameValue(ExactAmount.ONE);
            return oneUnit ? limit.amount() : null;
        }
        return null;
    }

    /**
     * How many ingredients an amount of drug can be of: {@code max 4 g per day} of 5 mg/325 mg tablets.
     *
     * @param unit DoseUnit unit of the amount
     * @return int number of ingredients measured in the same way, at least 1
     */
    int ingredientsIn(DoseUnit unit) {
        return Math.max(1, strength.parts(unit).size());
    }

    /**
     * How much drug one dose holds, to compare it with a written maximum.
     *
     * @param dose       Dose the dose
     * @param units      UnitCount resolved dispensing units for the dose, or {@code null} when not known
     * @param unit       DoseUnit unit of the maximum, an amount of drug
     * @param ingredient int which of the {@link #ingredientsIn(DoseUnit) ingredients}, from 0
     * @return ExactAmount the largest amount in the common unit of its measure, or {@code null} when it is not known
     */
    ExactAmount drugIn(Dose dose, UnitCount units, DoseUnit unit, int ingredient) {
        if (dose.unit().isStrength()) {
            return drugInStrengthDose(dose, units, unit, ingredient);
        }
        ExactAmount fromProduct = drugInCountedProduct(dose, units, unit, ingredient);
        if (fromProduct != null) {
            return fromProduct;
        }
        return drugInBesideStrength(dose, unit, ingredient);
    }

    private ExactAmount drugInStrengthDose(Dose dose, UnitCount units, DoseUnit unit, int ingredient) {
        List<ProductStrength> parts = strength.isComparableWith(unit) && !strength.hourly()
                ? strength.parts(unit) : List.of();
        ExactAmount resolvedPart = drugInResolvedIngredient(dose, units, unit, parts, ingredient);
        if (resolvedPart != null) {
            return resolvedPart;
        }
        if (dose.second() != null && ingredient == 1) {
            return dose.unit().measuresSameAs(unit) ? dose.unit().inBaseUnits(dose.second()) : null;
        }
        if (parts.size() > 1 && ingredient > 0) {
            return null;
        }
        return dose.unit().measuresSameAs(unit) ? dose.unit().inBaseUnits(dose.max()) : null;
    }

    private ExactAmount drugInResolvedIngredient(Dose dose, UnitCount units, DoseUnit unit,
                                                 List<ProductStrength> parts, int ingredient) {
        if (units == null || parts.size() <= ingredient
                || (parts.size() <= 1 && dose.unit().measuresSameAs(unit)
                        && dose.second() == null && !isWrittenAsBothIngredients(dose))) {
            return null;
        }
        ProductStrength.Ingredient part = parts.get(ingredient).ingredients().getFirst();
        ExactAmount scaled = part.unit().inBaseUnits(part.amount()).times(units.max());
        String qUnit = quantityUnit(dose);
        if (strength.volume() == null && qUnit.isEmpty()) {
            return scaled;
        }
        if (strength.volume() != null && qUnit.equals("mL")) {
            return scaled.dividedBy(strength.volume());
        }
        if (strength.volume() != null && qUnit.isEmpty() && rectal && !strength.volume().sameValue(ExactAmount.ONE)) {
            return scaled;
        }
        return null;
    }

    private ExactAmount drugInCountedProduct(Dose dose, UnitCount units, DoseUnit unit, int ingredient) {
        if (!strength.isComparableWith(unit) || strength.hourly()) {
            return null;
        }
        List<ProductStrength> parts = strength.parts(unit);
        if (parts.size() <= ingredient) {
            return null;
        }
        ProductStrength.Ingredient part = parts.get(ingredient).ingredients().getFirst();
        ExactAmount amount = units != null ? units.max() : dose.max();
        ExactAmount held = part.unit().inBaseUnits(part.amount()).times(amount);
        if (strength.volume() == null) {
            return held;
        }
        boolean discreteContainer = dose.unit() == DoseUnit.VIAL || rectal && dose.unit() != DoseUnit.MILLILITRE;
        if (discreteContainer) {
            // Per-1-mL concentration says nothing about container size; fall through to beside strength.
            return strength.volume().sameValue(ExactAmount.ONE) ? null : held;
        }
        return quantityUnit(dose).equals("mL") ? held.dividedBy(strength.volume()) : null;
    }

    private static ExactAmount drugInBesideStrength(Dose dose, DoseUnit unit, int ingredient) {
        Dose.Strength beside = dose.strength();
        if (beside == null || !beside.unit().measuresSameAs(unit)) {
            return null;
        }
        ExactAmount raw = beside.second() != null && ingredient == 1 ? beside.second() : beside.amount();
        ExactAmount amount = beside.unit().inBaseUnits(raw);
        boolean each = beside.scope() == Dose.Scope.EACH || beside.scope() == Dose.Scope.UNSAID;
        return each ? amount.times(dose.max()) : amount;
    }
}
