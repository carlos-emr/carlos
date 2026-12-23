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
 * {@code 100 mg} is one such tablet by the second ingredient and would be four by the first; an amount that
 * one unit holds names that unit. {@code 25 mg} of a 50 mg/25 mg tablet may be half of it or all of it, and
 * {@code 2 mg} of an 8 mg/2 mg tablet a quarter or all of it: they have no answer.
 *
 * @since 2026-12-23
 */
final class CombinationDoseResolver {

    /** Nobody writes a dose of more units of such a product by its strength. */
    private static final ExactAmount MOST_UNITS = ExactAmount.of(4);

    /** The parts of a tablet that people take. */
    private static final int PARTS = 4;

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
     *         fits, or two fit differently
     */
    UnitCount resolve(Dose dose) {
        List<ProductStrength> parts = strength.parts(dose.unit());
        List<UnitCount> found = new ArrayList<>();
        boolean part = false;
        for (int i = 0; i < parts.size(); i++) {
            UnitCount units = new UnitCount(parts.get(i).holding(dose.min(), dose.unit()),
                    parts.get(i).holding(dose.max(), dose.unit()));
            if (dose.second() != null && !isHeldByAnother(parts, i, dose, units.max())) {
                continue;
            }
            part = part || isPartOfATablet(units.min());
            if (isPlausible(units) && found.stream().noneMatch(units::isSameAs)) {
                found.add(units);
            }
        }
        UnitCount one = new UnitCount(whole, whole);
        if (found.stream().anyMatch(one::isSameAs)) {
            return part ? null : one;
        }
        return found.size() == 1 ? found.getFirst() : null;
    }

    private boolean isPartOfATablet(ExactAmount units) {
        return splittable && strength.volume() == null && ExactAmount.ONE.isAbove(units)
                && units.times(PARTS).wholeValue() > 0;
    }

    private boolean isPlausible(UnitCount units) {
        return strength.volume() != null ? units.isMeasurableVolume()
                : isTakenAtOnce(units.min()) && isTakenAtOnce(units.max());
    }

    private boolean isTakenAtOnce(ExactAmount units) {
        int halves = splittable ? units.times(2).wholeValue() : -1;
        return units.wholeValue() > 0 && !units.isAbove(MOST_UNITS) || halves == 1 || halves == 3;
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
