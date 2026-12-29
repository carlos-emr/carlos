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

import java.util.Objects;

/**
 * Where a dose goes, and into how many places.
 *
 * @param organ  Organ part of the body
 * @param places int how many places get the dose, or {@link #UNKNOWN} when the words leave it open
 * @param side   Side which of a pair
 * @param fromOd boolean whether this site was read from the abbreviation {@code OD}
 * @since 2026-12-22
 */
record Site(Organ organ, int places, Side side, boolean fromOd) implements SigPhrase {

    /** The words do not say how many places: {@code eye(s)}, {@code affected ears}. */
    static final int UNKNOWN = 0;

    Site(Organ organ, int places, Side side) {
        this(organ, places, side, false);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof Site site
                && organ == site.organ && places == site.places && side == site.side;
    }

    @Override
    public int hashCode() {
        return Objects.hash(organ, places, side);
    }

    /** Part of the body a dose can be counted for. */
    enum Organ {
        EYE, EAR, NOSTRIL,
        /** Any other place, such as a knee; one that no product is counted for. */
        ELSEWHERE,
        /** Two different organs in one direction. */
        MIXED;

        /**
         * The word for one of a pair, as the card writes it: {@code in each eye}.
         *
         * @return String such as {@code eye}; not meant for {@link #ELSEWHERE} and {@link #MIXED}
         */
        String word() {
            return SigText.asciiLower(name());
        }
    }

    /** Which of a pair. */
    enum Side {
        LEFT, RIGHT, BOTH, EACH, ONE, EITHER, AFFECTED, UNSTATED;

        /**
         * Whether the word names one certain side.
         *
         * @return boolean {@code true} for left and right
         */
        boolean isCertain() {
            return this == LEFT || this == RIGHT;
        }

        /**
         * Whether the word means both of a pair.
         *
         * @return boolean {@code true} for both and each
         */
        boolean isPair() {
            return this == BOTH || this == EACH;
        }
    }

    /**
     * This place together with another one: {@code right eye and left eye} is both eyes.
     *
     * @param other Site the other place
     * @return Site both places as one; without a known number when the words do not add up
     */
    Site and(Site other) {
        if (equals(other)) {
            return this;
        }
        if (organ != other.organ) {
            return new Site(Organ.MIXED, UNKNOWN, Side.UNSTATED);
        }
        if (side.isCertain() && other.side.isCertain() && places == 1 && other.places == 1) {
            return new Site(organ, 2, Side.BOTH);
        }
        boolean one = places != UNKNOWN && other.places != UNKNOWN && (side == Side.ONE || other.side == Side.ONE);
        return new Site(organ, one ? 1 : UNKNOWN, one ? Side.ONE : Side.UNSTATED);
    }

    /**
     * This place as an alternative to another one: {@code left eye or right eye} leaves the site unresolved.
     *
     * @param other Site the alternative place
     * @return Site unresolved site preserving eye organ when either side is an eye
     */
    Site or(Site other) {
        if (equals(other)) {
            return this;
        }
        Organ combined = organ == other.organ ? organ
                : (organ == Organ.EYE || other.organ == Organ.EYE ? Organ.EYE : Organ.MIXED);
        return new Site(combined, UNKNOWN, Side.EITHER);
    }

    /**
     * Whether another place is the other one of the pair.
     *
     * @param other Site the other place
     * @return boolean {@code true} for the left and the right eye
     */
    boolean isOtherSideOf(Site other) {
        return organ == other.organ && side.isCertain() && other.side.isCertain() && side != other.side;
    }

    /**
     * Whether two doses can go into both places at the same time.
     *
     * @param other Site the other place
     * @return boolean {@code true} for two organs and for the left and the right of a pair
     */
    boolean isApartFrom(Site other) {
        return organ != other.organ || isOtherSideOf(other);
    }

    /**
     * Whether another wording means the same places: {@code OU} and {@code each eye}.
     *
     * @param other Site the other wording
     * @return boolean {@code true} when both name the same places
     */
    boolean isSamePlaces(Site other) {
        return equals(other) || organ == other.organ && places == other.places && isBoth() && other.isBoth();
    }

    /**
     * Whether only one of two wordings names both of a pair: {@code OU} and {@code OD}.
     *
     * @param other Site the other place
     * @return boolean {@code true} when a dose in each would go into one of the two twice
     */
    boolean isPartOf(Site other) {
        return organ == other.organ && isBoth() != other.isBoth();
    }

    /** {@code each eye}, {@code both eyes}, and {@code eyes}. */
    private boolean isBoth() {
        return side.isPair() || side == Side.UNSTATED && places == 2;
    }

    /**
     * Whether the dose goes into a place that only an eye, ear or nose product is made for.
     *
     * @return boolean {@code true} for eyes, ears and nostrils
     */
    boolean isDropOrSpraySite() {
        return organ != Organ.ELSEWHERE;
    }
}
