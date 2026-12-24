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

/**
 * One dose in units of the product: tablets, puffs or patches, or millilitres of a liquid.
 *
 * @param min ExactAmount smallest number of units
 * @param max ExactAmount largest number of units
 * @since 2026-12-23
 */
record UnitCount(ExactAmount min, ExactAmount max) {

    /** One tablet, one patch. */
    static final UnitCount ONE = new UnitCount(ExactAmount.ONE, ExactAmount.ONE);

    /** Nobody writes a dose of more units by its strength. */
    private static final ExactAmount MOST_BY_STRENGTH = ExactAmount.of(4);
    /** Less of a liquid than anyone can measure. */
    private static final ExactAmount LEAST_MILLILITRES = ExactAmount.fraction(1, 20);
    /** More of a liquid than one dose of a drug, when it was worked out from the strength. */
    private static final ExactAmount MOST_MILLILITRES = ExactAmount.of(100);

    /**
     * Compares two numbers of units by value.
     *
     * @param other UnitCount another number of units
     * @return boolean {@code true} for 1/2 and 2/4
     */
    boolean isSameAs(UnitCount other) {
        return min.sameValue(other.min) && max.sameValue(other.max);
    }

    /**
     * Whether the smallest and largest unit counts are equal.
     *
     * @return boolean {@code true} when not a range
     */
    boolean isFixed() {
        return min.sameValue(max);
    }

    /**
     * Whether an amount of drug that comes to so many units is a usual dose.
     *
     * @param units      ExactAmount how many units hold the amount
     * @param splittable boolean whether the product may be cut in halves
     * @return boolean {@code true} for one to four units and, if they may be cut, for a half and for one and a half
     */
    static boolean isTakenAtOnce(ExactAmount units, boolean splittable) {
        int halves = splittable ? units.times(2).wholeValue() : -1;
        return units.wholeValue() > 0 && !units.isAbove(MOST_BY_STRENGTH) || halves == 1 || halves == 3;
    }

    /**
     * Whether anyone can measure so many millilitres and take them at once.
     *
     * @return boolean {@code false} for 0.01 mL and for 500 mL
     */
    boolean isMeasurableVolume() {
        return !max.isAbove(MOST_MILLILITRES) && !LEAST_MILLILITRES.isAbove(min);
    }
}
