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
import java.util.List;

/**
 * Works out how many units of a product with several ingredients hold an amount of one or two of them.
 *
 * <p>The drug reference lists the ingredients in any order: a tablet with 100 mg of levodopa and 25 mg of
 * carbidopa is on record as {@code 25mg 100mg}. An amount is therefore compared with every ingredient.
 * {@code 100 mg} is one such tablet by the second ingredient and would be four by the first; the largest
 * ingredient names the tablet. {@code 25 mg} of a 50 mg/25 mg tablet may be half of it or all of it, and
 * {@code 500 mg} of an 875 mg/125 mg tablet is four of them by the second ingredient, but the dose of a
 * smaller tablet by the first: they have no answer.
 *
 * @since 2026-12-23
 */
final class CombinationDoseResolver {

    /** Nobody names an ingredient of which the amount is more units, or a smaller part of one. */
    private static final int MOST_UNITS = 4;
    /** Millilitres that a dose of one ingredient may come to. */
    private static final ExactAmount MOST_MILLILITRES = ExactAmount.of(20);
    private static final ExactAmount LEAST_MILLILITRES = ExactAmount.fraction(1, 2);

    private final ProductStrength strength;
    private final boolean splittable;
    /** What the recorded amounts are in: one unit, or a volume. */
    private final ExactAmount whole;

    /**
     * Creates a resolver for one product.
     *
     * @param strength   ProductStrength the strength, with at least two ingredients
     * @param splittable boolean whether the product may be cut in halves
     */
    CombinationDoseResolver(ProductStrength strength, boolean splittable) {
        this.strength = strength;
        this.splittable = splittable;
        this.whole = strength.volume() == null ? ExactAmount.ONE : strength.volume();
    }

    /**
     * Converts an amount of drug.
     *
     * @param dose Dose an amount of one ingredient, or of two as in {@code 100/25 mg}
     * @return UnitCount how many units, or millilitres when the strength is per volume; {@code null} when no ingredient
     *         fits, or it may be that of another ingredient as well
     */
    UnitCount resolve(Dose dose) {
        List<ProductStrength> parts = strength.parts(dose.unit());
        parts = parts.stream().sorted((a, b) -> concentrationOf(b).compareValueTo(concentrationOf(a))).toList();
        List<UnitCount> found = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            UnitCount units = new UnitCount(parts.get(i).holding(dose.min(), dose.unit()),
                    parts.get(i).holding(dose.max(), dose.unit()));
            if (dose.second() != null && !isHeldByAnother(parts, i, dose, units.max())) {
                continue;
            }
            if (isUsual(units)) {
                found.add(units);
            } else if (found.isEmpty() && dose.second() == null && isNear(units) && !isAboutOne(units)) {
                return null;                              // 500 mg of 875 mg/125 mg: the dose of a smaller tablet
            }
        }
        // For solid single-unit products, the largest ingredient names the tablet: 8 mg of an 8 mg/2 mg tablet is that
        // tablet, not four. Liquids must be invariant to how the concentration volume is written (/1 mL, /5 mL, /10 mL),
        // so liquids resolve only when every plausible ingredient yields the same volume.
        boolean solidUnitLabel = strength.volume() == null;
        boolean named = !found.isEmpty()
                && (solidUnitLabel && found.getFirst().isSameAs(new UnitCount(whole, whole))
                || found.stream().allMatch(found.getFirst()::isSameAs));
        return named ? found.getFirst() : null;
    }

    private ExactAmount concentrationOf(ProductStrength part) {
        return strength.volume() == null ? part.held() : part.held().dividedBy(strength.volume());
    }

    /** Whether the direction may name this ingredient, even if the amount does not come out in whole tablets. */
    private boolean isNear(UnitCount units) {
        if (strength.volume() != null) {                                           // whatever volume the label is for
            return !units.max().isAbove(MOST_MILLILITRES) && !LEAST_MILLILITRES.isAbove(units.min());
        }
        return !units.max().isAbove(whole.times(MOST_UNITS)) && !whole.isAbove(units.min().times(MOST_UNITS));
    }

    /** 49 mg of 49 mg/51 mg is that tablet by the first ingredient, and not the dose of a smaller one by the second. */
    private boolean isAboutOne(UnitCount units) {
        return strength.volume() == null
                && units.max().isAbove(whole.times(ExactAmount.fraction(9, 10)))
                && whole.times(ExactAmount.fraction(11, 10)).isAbove(units.max());
    }

    private boolean isUsual(UnitCount units) {
        return strength.volume() != null ? isNear(units) && units.isMeasurableVolume()
                : UnitCount.isTakenAtOnce(units.min(), splittable) && UnitCount.isTakenAtOnce(units.max(), splittable);
    }

    /** {@code 400/80 mg} of an 800 mg/160 mg tablet: both ingredients have to come to the same number of tablets. */
    private static boolean isHeldByAnother(List<ProductStrength> parts, int first, Dose dose, ExactAmount units) {
        for (int i = 0; i < parts.size(); i++) {
            if (i != first && parts.get(i).holding(dose.second(), dose.unit()).sameValue(units)) {
                return true;
            }
        }
        return false;
    }
}
