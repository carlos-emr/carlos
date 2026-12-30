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

import java.util.EnumSet;
import java.util.Set;

/**
 * Why a direction that was read is not counted, together with the card-field effects of each doubt in one table (D7).
 *
 * <p>Each value is one way in which a quantity could be wrong. The prescriber sees the shorter
 * {@link NoQuantityReason} it belongs to, and each constant declares which half-read fields must stay blank on the
 * card (P28), whether a manual dose still has a conversion multiplier, and whether an explicit pharmacy count answers
 * the doubt.
 *
 * @since 2026-12-22
 */
enum SigDoubt {
    // ---- something was not read
    /** Which doses are omitted is unresolved. The original frequency alone would overstate use. */
    UNRESOLVED_OMISSION(NoQuantityReason.UNREAD_TEXT, Effect.CLEAR_FREQUENCY),
    /** A relative stop date does not establish the last included dose. */
    RELATIVE_STOP(NoQuantityReason.UNREAD_TEXT, Effect.CLEAR_LENGTH),
    /** The words joining two complete courses do not establish their start dates. */
    BOUNDARY_WORDS(NoQuantityReason.UNREAD_TEXT, Effect.CLEAR_FREQUENCY, Effect.CLEAR_LENGTH),
    /** Adjacent complete courses with no connector. */
    BOUNDARY_UNKNOWN(NoQuantityReason.TWO_READINGS, Effect.CLEAR_FREQUENCY, Effect.CLEAR_LENGTH),
    /** A condition could govern the start of treatment or individual doses. */
    CONDITION_SCOPE(NoQuantityReason.UNREAD_TEXT),
    /** A word in a dosing clause has no known meaning. */
    UNKNOWN_WORD(NoQuantityReason.UNREAD_TEXT),
    /** A number belongs to nothing: {@code Take 1 tab 9 BID}. */
    UNREAD_NUMBER(NoQuantityReason.UNREAD_TEXT),
    /** Digits beside the dose make no number: {@code 1 1/0 tablet}, {@code 1 3/2 tablets}. */
    NOT_A_NUMBER(NoQuantityReason.UNREAD_TEXT, Effect.CLEAR_DOSE),
    /** A count of tablets stands in a remark: {@code ... no more than usual, 2 tablets}. */
    UNREAD_AMOUNT(NoQuantityReason.UNREAD_TEXT),
    /** An amount whose role, unit or allocation has no supporting evidence. */
    UNCONFIRMED_AMOUNT(NoQuantityReason.UNREAD_TEXT, Effect.CLEAR_DOSE, Effect.CLEAR_FREQUENCY),
    /** A word that changes how much is taken was left over: {@code alternate}, {@code divided}. */
    UNREAD_SCHEDULING_WORD(NoQuantityReason.UNREAD_TEXT, SigClarification.FREQUENCY, Effect.CLEAR_FREQUENCY),
    /** The words after {@code then} hold a dose or a schedule that was not read, or there are none. */
    UNREAD_STEP(NoQuantityReason.UNREAD_TEXT, SigClarification.TAPER, Effect.CLEAR_FREQUENCY, Effect.CLEAR_LENGTH),
    /** The direction ends with {@code and} or {@code or}. */
    UNFINISHED(NoQuantityReason.UNREAD_TEXT, SigClarification.TAPER),

    // ---- the words can be read more than one way
    /** A range is written from high to low: {@code 2-1 tabs}. */
    REVERSED_RANGE(NoQuantityReason.TWO_READINGS),
    /** One of two doses is chosen each time: {@code 1 tab or 5 mL}. */
    ALTERNATIVE_DOSE(NoQuantityReason.TWO_READINGS, SigClarification.SEPARATE_EYES),
    /** One of two schedules is chosen: {@code daily or as needed}. */
    ALTERNATIVE_SCHEDULE(NoQuantityReason.TWO_READINGS, SigClarification.FREQUENCY, Effect.CLEAR_FREQUENCY),
    /** Two doses stand together and nothing says how they relate. */
    TWO_DOSES(NoQuantityReason.TWO_READINGS, SigClarification.SEPARATE_EYES),
    /** An amount is the size of the tube and not the dose: {@code 30 g (thin layer BID)}. */
    PACKAGE_SIZE(NoQuantityReason.TWO_READINGS, SigClarification.SEPARATE_EYES, Effect.CLEAR_DOSE),
    /** Two doses are given on schedules that overlap: {@code 1 tab BID, 2 tabs daily}. */
    TWO_SCHEDULES(NoQuantityReason.TWO_READINGS, SigClarification.TAPER, Effect.CLEAR_FREQUENCY),
    /** Two incompatible frequencies for one dose, such as {@code OD BID} or {@code BID TID}. */
    CONFLICTING_FREQUENCIES(NoQuantityReason.TWO_READINGS, Effect.CLEAR_FREQUENCY),
    /** The schedules cannot be reconciled, e.g. a rate and a pattern of named days. */
    SCHEDULES_DIFFER(NoQuantityReason.TWO_READINGS, SigClarification.FREQUENCY, Effect.CLEAR_FREQUENCY),
    /** The named times are not as many as the schedule: {@code TID at 8 am and 8 pm}. */
    TIMES_DIFFER(NoQuantityReason.TWO_READINGS, SigClarification.FREQUENCY, Effect.CLEAR_FREQUENCY),
    /**
     * How many times a day is not clear. The named times are fewer than the schedule has, or may be on top of it:
     * {@code BID at bedtime}, {@code daily and at bedtime}. {@code 2 tabs, 4 per day} is four times or four tablets.
     */
    TIMES_UNCLEAR(NoQuantityReason.TWO_READINGS, Effect.CLEAR_FREQUENCY),
    /** A range to hand out, with nothing that decides between the two: {@code Mitte 30-60}. */
    COUNT_OPEN(NoQuantityReason.TWO_READINGS),
    /**
     * A number has two possible meanings: a range or the strengths of two ingredients in {@code 100-50 mg}, a result
     * or a dose in {@code INR: 2.5 mg daily}, one dose or the day in {@code BID, decrease by 1 tab every week}.
     */
    NUMBER_UNCLEAR(NoQuantityReason.TWO_READINGS),
    /** Two doses are given at the same time of day. */
    SAME_TIME_TWICE(NoQuantityReason.TWO_READINGS, SigClarification.FREQUENCY, Effect.CLEAR_FREQUENCY),
    /** Two doses are given on the same day of the week. */
    SAME_DAY_TWICE(NoQuantityReason.TWO_READINGS, SigClarification.FREQUENCY, Effect.CLEAR_FREQUENCY),
    /** {@code biweekly} is twice a week or every two weeks. */
    BIWEEKLY(NoQuantityReason.TWO_READINGS, SigClarification.FREQUENCY, Effect.CLEAR_FREQUENCY),
    /** A second schedule follows a finished direction and has no dose. */
    SCHEDULE_WITHOUT_DOSE(NoQuantityReason.TWO_READINGS, SigClarification.TAPER, Effect.CLEAR_FREQUENCY),
    /** {@code other days} without days that were named before. */
    OTHER_DAYS(NoQuantityReason.TWO_READINGS, SigClarification.FREQUENCY, Effect.CLEAR_FREQUENCY),
    /** On an eye product {@code OD} is the right eye or once a day. */
    RIGHT_EYE_OR_DAILY(NoQuantityReason.TWO_READINGS, SigClarification.OD, Effect.CLEAR_FREQUENCY),
    /** One amount has a unit and another beside it has none: {@code 500 mg 2 BID}. */
    UNIT_MISSING(NoQuantityReason.TWO_READINGS, SigClarification.SEPARATE_EYES),

    /** More doses a day than anyone takes, or none at all: {@code 100 times daily}, {@code 0 times weekly}. */
    IMPLAUSIBLE_RATE(NoQuantityReason.IMPLAUSIBLE, SigClarification.FREQUENCY, Effect.CLEAR_FREQUENCY),

    // ---- what is taken can change
    /** Another dose is taken on a condition: {@code 2 tabs if BP is high}. */
    CONDITIONAL_DOSE(NoQuantityReason.MAY_CHANGE, Effect.CLEAR_FREQUENCY, Effect.ALLOW_DISPENSED),
    /** The dose changes in a way that has no fixed size: {@code increase as tolerated}. */
    DOSE_CHANGE(NoQuantityReason.MAY_CHANGE, Effect.ALLOW_DISPENSED),
    /** The change names another frequency: {@code increase to BID after 3 days}. */
    FREQUENCY_CHANGE(NoQuantityReason.MAY_CHANGE, Effect.CLEAR_FREQUENCY, Effect.ALLOW_DISPENSED),
    /** An extra dose may be taken. */
    EXTRA_DOSE(NoQuantityReason.MAY_CHANGE, Effect.ALLOW_DISPENSED),
    /** An extra dose has a time of its own: {@code an extra tablet at bedtime if needed}. */
    EXTRA_DOSE_AT_A_TIME(NoQuantityReason.MAY_CHANGE, Effect.CLEAR_FREQUENCY, Effect.ALLOW_DISPENSED),
    /** A dose may be repeated an unknown number of times. */
    MAY_REPEAT(NoQuantityReason.MAY_CHANGE, Effect.ALLOW_DISPENSED),
    /** The medicine is not taken on all days: {@code no more than 3 nights per week}. */
    LIMITED_USE(NoQuantityReason.MAY_CHANGE, Effect.ALLOW_DISPENSED),
    /** One of the doses of the day is left out: {@code TID, skip the evening dose}. */
    DOSE_LEFT_OUT(NoQuantityReason.MAY_CHANGE, Effect.CLEAR_FREQUENCY, Effect.ALLOW_DISPENSED),
    /** An hourly schedule for a part of the day: {@code every 2 hours while awake}. */
    HOURLY_WHILE_AWAKE(NoQuantityReason.MAY_CHANGE, Effect.CLEAR_FREQUENCY),

    // ---- how long
    /** The time between two doses is longer than the course: {@code weekly x 3 days}. */
    COURSE_TOO_SHORT(NoQuantityReason.TOO_SHORT),
    /** Two different lengths are written. */
    LENGTHS_DIFFER(NoQuantityReason.LENGTH_UNCLEAR, SigClarification.TAPER, Effect.CLEAR_LENGTH),
    /**
     * The words leave the length open: {@code 7 days or longer}, {@code to complete a 7 day course},
     * {@code x 90 days, dispense 30 days}.
     */
    LENGTH_OPEN(NoQuantityReason.LENGTH_UNCLEAR, Effect.ALLOW_DISPENSED),
    /** Days without a dose are written and the course cannot be counted. */
    DAYS_OFF(NoQuantityReason.DAYS_OFF, Effect.ALLOW_DISPENSED),
    /** Doses on certain days of each month or cycle: {@code on days 1 to 14 of each month}. */
    DAYS_OF_A_PERIOD(NoQuantityReason.DAYS_OFF, Effect.ALLOW_DISPENSED),
    /** A partial week needs both the days of treatment and the weekday on which the course begins. */
    CALENDAR_UNRESOLVED(NoQuantityReason.DAYS_OFF),
    /** The course is longer than ten years. */
    COURSE_TOO_LONG(NoQuantityReason.IMPLAUSIBLE, Effect.CLEAR_LENGTH),

    // ---- the written maximum
    /** The schedule comes to more than the written maximum. */
    OVER_MAXIMUM(NoQuantityReason.OVER_MAXIMUM),
    /** Even a single administration violates the written limit. A pharmacy count cannot resolve it. */
    DOSE_OVER_MAXIMUM(NoQuantityReason.OVER_MAXIMUM),
    /** The written maximum has no period, or a unit that cannot be compared with the dose. */
    MAXIMUM_NOT_COMPARABLE(NoQuantityReason.MAXIMUM_UNCLEAR, Effect.ALLOW_DISPENSED),

    // ---- where
    /** The amount for all places together is not what the single places come to: {@code 1 drop OU (3 drops total)}. */
    TOTAL_DIFFERS(NoQuantityReason.SITES_UNCLEAR, SigClarification.ALLOCATION),
    /** {@code 1 drop OS x 7 days (14 drops total)}: a total for drops that nothing says how often to use. */
    TOTAL_WITHOUT_SCHEDULE(NoQuantityReason.NO_FREQUENCY, SigClarification.FREQUENCY),
    /** The places written for one dose do not agree. */
    SITES_DIFFER(NoQuantityReason.SITES_UNCLEAR, SigClarification.SEPARATE_EYES),
    /** The words do not say into how many places a dose goes. */
    SITES_UNKNOWN(NoQuantityReason.SITES_UNCLEAR),
    /** A tablet or capsule is written for the eye, ear or nose. */
    SITE_OF_AN_ORAL_PRODUCT(NoQuantityReason.SITES_UNCLEAR),

    // ---- the product
    /** The dose cannot be turned into a number of units of this product. */
    STRENGTH_NOT_CONVERTIBLE(NoQuantityReason.STRENGTH, Effect.KEEP_PLACES),
    /** An IU cannot be compared with a weight without verified ingredient-specific information. */
    ACTIVITY_MASS_MISMATCH(NoQuantityReason.STRENGTH),
    /** The dose is written for another kind of product: {@code 1 puff} of a tablet, {@code 1 tab} of a cream. */
    UNIT_OF_ANOTHER_FORM(NoQuantityReason.DOSE_FORM),
    /** An amount of drug cannot be counted, because the product has no strength. */
    STRENGTH_UNKNOWN(NoQuantityReason.STRENGTH_UNKNOWN, Effect.KEEP_PLACES),
    /** Two amounts stand before one schedule: {@code 1 tab, 2 tabs at bedtime}. */
    TWO_AMOUNTS(NoQuantityReason.TWO_READINGS, SigClarification.SEPARATE_EYES, Effect.CLEAR_DOSE,
            Effect.CLEAR_FREQUENCY),
    /** The strength and the count beside it do not agree with the product. */
    STRENGTH_CONTRADICTS_COUNT(NoQuantityReason.STRENGTH),
    /** Two doses are in units that do not add up: {@code 1 tab BID x 7 days, then 1 puff daily x 7 days}. */
    UNITS_DIFFER(NoQuantityReason.UNITS_DIFFER),
    /** A dose in units of activity (issue 7335). */
    DOSE_IN_UNITS(NoQuantityReason.DOSE_IN_UNITS, Effect.KEEP_PLACES),
    /** More units at one time than anyone takes. */
    IMPLAUSIBLE_COUNT(NoQuantityReason.IMPLAUSIBLE),

    // ---- a course of several steps
    /** One of several steps has no dose, no schedule or no length. */
    STEP_INCOMPLETE(NoQuantityReason.STEP_INCOMPLETE, SigClarification.TAPER, Effect.CLEAR_FREQUENCY),
    /** Only the length of the last step is missing: {@code 1 tab daily x 7 days then 1 tab BID}. */
    LAST_STEP_OPEN(NoQuantityReason.STEP_INCOMPLETE, Effect.CLEAR_FREQUENCY, Effect.CLEAR_LENGTH,
            Effect.ALLOW_DISPENSED),

    // ---- the pharmacy count
    /** The count written for the pharmacy differs from the course. */
    DISPENSED_DIFFERS(NoQuantityReason.DISPENSED_DIFFERS);

    /** Card-field effects declared by each doubt in this single table. */
    private enum Effect {
        /** Leave the saved dose blank on the card. */
        CLEAR_DOSE,
        /** Leave the saved frequency blank on the card. */
        CLEAR_FREQUENCY,
        /** Leave the saved duration blank on the card. */
        CLEAR_LENGTH,
        /** Keep the card's site multiplier so a prescriber can enter the dose manually. */
        KEEP_PLACES,
        /** Allow an explicit pharmacy count ({@code Mitte 12}) to supply a quantity despite this doubt. */
        ALLOW_DISPENSED
    }

    private final NoQuantityReason reason;
    private final SigClarification eyeQuestion;
    private final Set<Effect> effects;

    SigDoubt(NoQuantityReason reason, Effect... effects) {
        this(reason, null, effects);
    }

    SigDoubt(NoQuantityReason reason, SigClarification eyeQuestion, Effect... effects) {
        this.reason = reason;
        this.eyeQuestion = eyeQuestion;
        this.effects = effects.length == 0 ? Set.of() : Set.copyOf(EnumSet.of(effects[0], effects));
    }

    /**
     * What the prescriber is told.
     *
     * @return NoQuantityReason the reason shown on the prescription card
     */
    NoQuantityReason reason() {
        return reason;
    }

    /**
     * What the prescriber is asked when the direction is for the eyes, where a wrong eye or number of drops matters
     * more than a missing quantity.
     *
     * @return SigClarification the question, or {@code null} when the reason alone is enough
     */
    SigClarification eyeQuestion() {
        return eyeQuestion;
    }

    /** A modifier to review separately from the written course and any explicit dispensing count. */
    boolean isUnresolvedCourseChange() {
        return this == UNRESOLVED_OMISSION || this == RELATIVE_STOP;
    }

    /** Whether this doubt leaves the saved dose blank on the card. */
    boolean clearsDose() {
        return effects.contains(Effect.CLEAR_DOSE);
    }

    /** Whether this doubt leaves the saved frequency blank on the card. */
    boolean clearsFrequency() {
        return effects.contains(Effect.CLEAR_FREQUENCY);
    }

    /** Whether this doubt leaves the saved duration blank on the card. */
    boolean clearsLength() {
        return effects.contains(Effect.CLEAR_LENGTH);
    }

    /** Whether only the product dose conversion is in doubt, so the card keeps its site multiplier. */
    boolean keepsPlaces() {
        return effects.contains(Effect.KEEP_PLACES);
    }

    /** Whether an explicit pharmacy dispense count still supplies a quantity despite this doubt. */
    boolean allowsDispensed() {
        return effects.contains(Effect.ALLOW_DISPENSED);
    }
}
