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

import java.time.DayOfWeek;
import java.util.Set;

/**
 * One part of a direction that has one meaning.
 *
 * <p>{@link SigPhraseParser} turns the tokens of a direction into these, in written order, and
 * {@link SigStepComposer} puts them together. Text that says nothing about how much is taken leaves
 * no phrase; text that might, and was not understood, leaves a {@link Doubtful}.
 *
 * @since 2026-12-22
 */
sealed interface SigPhrase permits Dose, Schedule, Site, Course, SigPhrase.Method, SigPhrase.Route, SigPhrase.DoseCount,
        SigPhrase.AsNeeded, SigPhrase.OnCondition, SigPhrase.OnOccasion, SigPhrase.Maximum, SigPhrase.Dispensed,
        SigPhrase.Joint,
        SigPhrase.Doubtful, SigPhrase.Stop,
        SigPhrase.WithMeals, SigPhrase.DaysOff, SigPhrase.RepeatedCourse, SigPhrase.Cycles, SigPhrase.DayHeader,
        SigPhrase.Again, SigPhrase.StepDown, SigPhrase.StartDay,
        SigPhrase.ExcludedFrequency, SigPhrase.ExcludedSite, SigPhrase.WholeDose, SigPhrase.WakingHours,
        SigPhrase.Divided, SigPhrase.SingleDose, SigPhrase.OnBody, SigPhrase.ForSleep, SigPhrase.Supply {

    /** A rate ruled out by the writer. "Not daily" excludes every day, "not once daily" a specific rate. */
    record ExcludedFrequency(int times, int days, boolean everyDay, Set<DayMoment> moments) implements SigPhrase {
        public ExcludedFrequency {
            moments = Set.copyOf(moments);
        }
    }

    /**
     * The first day of a course, independent of the weekdays on which a dose is given.
     *
     * @param day DayOfWeek day one, as in {@code starting Monday}
     */
    record StartDay(DayOfWeek day) implements SigPhrase {
    }

    /**
     * What is done with a dose.
     *
     * @param verb String the verb in its agreed spelling: {@code take}, {@code apply}
     * @param text String the verb as typed, for the prescription; empty for {@code took}, which reports and does not
     *             direct
     */
    record Method(String verb, String text) implements SigPhrase {

        /** A direction without a verb. */
        static final Method NONE = new Method("", "");

        /**
         * Makes the phrase from a verb in the directions.
         *
         * @param verb SigToken the verb
         * @return Method the phrase
         */
        static Method of(SigToken verb) {
            return new Method(verb.word(), verb.is("takes", "taking", "took", "giving") ? "" : verb.text());
        }
    }

    /**
     * The way into the body.
     *
     * @param code String code saved with the prescription: {@code PO}, {@code SC}
     */
    record Route(String code) implements SigPhrase {
    }

    /**
     * A length written as a number of doses: {@code x 2 doses}.
     *
     * @param count int number of doses
     */
    record DoseCount(int count, boolean dated) implements SigPhrase {
        DoseCount(int count) {
            this(count, false);
        }
    }

    /**
     * {@code PRN}, {@code as needed}.
     *
     * @param besides boolean whether more doses are taken when needed, besides those of the schedule:
     *                {@code BID and PRN}
     */
    record AsNeeded(boolean besides) implements SigPhrase {
    }

    /** {@code if SBP > 140}, {@code if in pain}: the dose is not taken every time. It is not saved as "as needed". */
    record OnCondition(Target target, SigText.Span source) implements SigPhrase {
        enum Target { INITIATION, ADMINISTRATION, OMISSION, UNRESOLVED }

        OnCondition() {
            this(Target.ADMINISTRATION, null);
        }
    }

    /** {@code after each loose stool}, {@code when craving}: one dose each time, and nobody can tell how often. */
    record OnOccasion() implements SigPhrase {
    }

    /**
     * The most that may be taken: {@code max 4 tabs per day}.
     *
     * @param amount ExactAmount the largest amount
     * @param unit   DoseUnit its unit; {@link DoseUnit#DOSE} when it counts doses
     * @param days   int length in days of the period it applies to, 0 when none is written, or {@link #ONE_DOSE}
     * @param perCourse boolean whether the prescriber explicitly wrote “per course”
     * @param rolling24Hours whether the window moves with the clock
     * @param scope explicit site or phase restriction, or null for an overall limit
     */
    record Maximum(ExactAmount amount, DoseUnit unit, int days, boolean perCourse,
                   boolean rolling24Hours, Scope scope) implements SigPhrase {

        /** The original wording is needed when a limit cannot be assigned to a site or phase. */
        record Scope(Site.Organ site, boolean perPhase, SigText.Span source) {
        }

        Maximum(ExactAmount amount, DoseUnit unit, int days, boolean perCourse, boolean rolling24Hours) {
            this(amount, unit, days, perCourse, rolling24Hours, null);
        }

        boolean perPhase() {
            return scope != null && scope.perPhase();
        }

        Site.Organ perSite() {
            return scope == null ? null : scope.site();
        }

        Maximum forPeriod(int period) {
            return new Maximum(amount, unit, period, false, false, scope);
        }

        Maximum(ExactAmount amount, DoseUnit unit, int days, boolean perCourse) {
            this(amount, unit, days, perCourse, false);
        }

        Maximum(ExactAmount amount, DoseUnit unit, int days) {
            this(amount, unit, days, false);
        }

        /** The limit is for each single dose: {@code max 2 tabs per dose}. */
        static final int ONE_DOSE = -1;
    }

    /**
     * A count written for the pharmacy: {@code mitte 30}.
     *
     * @param least  ExactAmount the smaller number of a range such as {@code 30-60}, otherwise the count itself
     * @param amount ExactAmount the written count
     * @param unit   DoseUnit what is counted; {@link DoseUnit#UNSTATED} when the direction does not say
     * @param beside boolean whether it stands beside a step, as in {@code x 3 days (6 drops total)}, and may count only
     *               that step
     */
    record Dispensed(ExactAmount least, ExactAmount amount, DoseUnit unit, boolean beside) implements SigPhrase {

        /**
         * The same count, written beside a step.
         *
         * @return Dispensed the count
         */
        Dispensed besideAStep() {
            return new Dispensed(least, amount, unit, true);
        }

        /**
         * Whether the count is of the same things as a dose, so that the two can be compared. Tablets and capsules are
         * one thing here, because the two words are often mixed.
         *
         * @param dose DoseUnit what the dose is counted in
         * @return boolean {@code false} for {@code 1 tab BID (28 drops)}
         */
        boolean countsSameAs(DoseUnit dose) {
            boolean solid = isSolid(unit) && isSolid(dose);
            boolean bothKnown = isHandedOut(unit) && isHandedOut(dose);
            return solid || !bothKnown || unit == dose;
        }

        private static boolean isSolid(DoseUnit unit) {
            return unit == DoseUnit.TABLET || unit == DoseUnit.CAPSULE;
        }

        private static boolean isHandedOut(DoseUnit unit) {
            return unit.isCounted() || unit == DoseUnit.MILLILITRE;
        }
    }

    /**
     * What stands between two parts of a direction.
     *
     * @param link Link the connection
     * @param boundary SigText.Span possible new step after a written course, or null
     */
    record Joint(Link link, SigText.Span boundary) implements SigPhrase {
        Joint(Link link) {
            this(link, null);
        }
    }

    /** How two parts of a direction are connected, from the weakest to the strongest connection. */
    enum Link {
        /** Nothing stands between them. */
        NONE,
        /** An opening bracket: what follows usually repeats what came before. */
        BRACKET,
        /** A comma. */
        COMMA,
        /** {@code and}: both apply. */
        AND,
        /** {@code or}: only one applies. */
        OR,
        /** The end of a sentence. */
        STOP,
        /** {@code then}: one follows the other in time. */
        THEN;

        /**
         * The stronger of two connections that stand together: {@code , and} is {@code and}.
         *
         * @param other Link the other connection
         * @return Link the stronger one
         */
        Link and(Link other) {
            return compareTo(other) >= 0 ? this : other;
        }
    }

    /**
     * Text that may change how much is taken and was not understood.
     *
     * @param why  SigDoubt the reason no quantity is calculated
     * @param text String the words in question as typed, shown to the prescriber; empty when they say nothing
     */
    record Doubtful(SigDoubt why, String text) implements SigPhrase {
    }

    /** {@code then stop}: nothing more is taken. */
    record Stop() implements SigPhrase {
    }

    /**
     * Doses timed by meals.
     *
     * @param each boolean whether every meal is meant, so that three doses a day are stated
     */
    record WithMeals(boolean each) implements SigPhrase {
    }

    /**
     * Days without a dose after a course: {@code off 7 days}.
     *
     * @param days int number of days
     */
    record DaysOff(int days) implements SigPhrase {
    }

    /**
     * The length in {@code x 21 days q28d}: a course that is taken again in every period. It is the whole length when
     * no other is written.
     *
     * @param course Course the length
     */
    record RepeatedCourse(Course course) implements SigPhrase {
    }

    /**
     * How often a whole course is taken: {@code x 3 cycles}.
     *
     * @param count int number of cycles
     */
    record Cycles(int count) implements SigPhrase {
    }

    /**
     * The days a step is for, written before it: {@code Days 2-5:}.
     *
     * @param course Course the length of the step
     */
    record DayHeader(Course course) implements SigPhrase {
    }

    /**
     * {@code repeat in 7 days}: the course is taken once more.
     *
     * @param after ExactAmount delay in days before the repeat starts, or {@code null} when unspecified
     */
    record Again(ExactAmount after) implements SigPhrase {
        Again() {
            this(null);
        }
    }

    /**
     * An even reduction until nothing is left: {@code decrease by 5 mg every 3 days until off}.
     *
     * @param by        ExactAmount the size of each reduction
     * @param unit      DoseUnit its unit
     * @param everyDays int days between reductions
     */
    record StepDown(ExactAmount by, DoseUnit unit, int everyDays) implements SigPhrase {
    }

    /**
     * A place that must not be treated: {@code not the left eye}.
     *
     * @param site Site the place
     * @param source original words consumed by the exclusion rule
     */
    record ExcludedSite(Site site, SigText.Span source) implements SigPhrase {
    }

    /**
     * {@code total}, {@code divided between}: the amount beside it is for all places together.
     *
     * @param ofNext boolean whether that amount follows: {@code 1 drop in each eye (a total of 2 drops)}
     */
    record WholeDose(boolean ofNext) implements SigPhrase {
    }

    /** {@code in 2 divided doses}: the amount beside it is for the whole day. */
    record Divided(ParsedSig.Division division) implements SigPhrase {
    }

    /**
     * {@code as a single dose}: the amount beside it is taken at one time, and once only when no schedule is written.
     *
     * @param loading boolean whether it is a loading dose, which a length of treatment does not make a daily one
     */
    record SingleDose(boolean loading) implements SigPhrase {
    }

    /** {@code to the affected area}, {@code to both knees}: a gram is then a gram of cream. */
    record OnBody() implements SigPhrase {
    }

    /**
     * How long one supply lasts, beside the length of the treatment: {@code x 90 days. Dispense 30 days with 2
     * refills}.
     *
     * @param course Course the length of the supply
     */
    record Supply(Course course) implements SigPhrase {
    }

    /** {@code for sleep}: a dose at bedtime, unless the direction says when it is taken. */
    record ForSleep() implements SigPhrase {
    }

    /** {@code while awake}, {@code during the day}: an hourly interval no longer has a fixed daily count. */
    record WakingHours() implements SigPhrase {
    }
}
