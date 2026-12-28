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
 * A moment of the day at which a dose is given: a named part of the day or a time on the clock.
 *
 * @since 2026-12-22
 */
sealed interface DayMoment permits DayMoment.Part, DayMoment.Clock {

    /**
     * When the moment usually is, to put moments in the order of the day.
     *
     * @return int minutes after midnight
     */
    int usualMinute();

    /** A part of the day that directions name instead of a time. */
    enum Part implements DayMoment {
        /** Morning, breakfast, {@code qam}. */
        MORNING(4 * 60, 12 * 60 - 1, 8 * 60),
        /** Noon, lunch. */
        NOON(11 * 60, 14 * 60, 12 * 60),
        /** Afternoon. */
        AFTERNOON(12 * 60, 18 * 60, 15 * 60),
        /** Evening, supper, {@code qpm}. */
        EVENING(16 * 60, 23 * 60, 18 * 60),
        /** Bedtime, night, {@code qhs}; the hours after midnight belong to it as well. */
        BEDTIME(19 * 60, 26 * 60, 22 * 60);

        private final int earliest;
        private final int latest;
        private final int usual;

        Part(int earliest, int latest, int usual) {
            this.earliest = earliest;
            this.latest = latest;
            this.usual = usual;
        }

        @Override
        public int usualMinute() {
            return usual;
        }

        /**
         * Whether a time on the clock can be this part of the day, so that
         * {@code at 8 am in the morning} is one time and {@code at 2 pm in the morning} is a mistake.
         *
         * @param clock Clock the time
         * @return boolean {@code true} when the time is plausible for this part of the day
         */
        boolean admits(Clock clock) {
            return clock.minutes() >= earliest && clock.minutes() <= latest
                    || clock.minutes() + 24 * 60 <= latest;
        }
    }

    /**
     * A time on the clock.
     *
     * @param minutes int minutes after midnight, from 0 to 1439
     */
    record Clock(int minutes) implements DayMoment {

        @Override
        public int usualMinute() {
            return minutes;
        }
    }
}
