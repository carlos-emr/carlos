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

import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Link;

/**
 * Merges incoming {@link Dose} phrases into {@link ComposerState}: pairs count and strength
 * restatements, handles bilateral site-share totals ({@code 2 drops total, 1 each eye}), detects
 * trailing bulk/dispense numbers, and splits steps when a new dose follows a completed step.
 *
 * @since 2026-12-25
 */
final class DoseMerger {

    private final ComposerState state;
    private final ComposerCursor cursor;
    /** The amount that follows is for all places together: {@code a total of}. */
    private boolean totalAhead;

    DoseMerger(ComposerState state, ComposerCursor cursor) {
        this.state = state;
        this.cursor = cursor;
    }

    void expectWholeDose(SigPhrase.WholeDose whole) {
        totalAhead = whole.ofNext() && state.current().dose != null;
        state.current().wholeDose |= !totalAhead && state.step().total == null;
    }

    void add(Dose stated) {
        if (stated.reversed() && !stated.isPairOrRange()) {
            state.doubt(SigDoubt.REVERSED_RANGE);
        }
        Dose known = state.current().dose;
        if (known != null && isAmountForAllPlaces(known, stated)) {
            return;
        }
        Link link = cursor.link();
        if (known == null) {
            addFirstDose(stated, link);
            return;
        }
        if (handleLinkedSecondDose(known, stated, link)) {
            return;
        }
        addUnlinkedSecondDose(known, stated, link);
    }

    private void addFirstDose(Dose stated, Link link) {
        // "Every other day for a week, then 2 tablets daily": the later dose cannot fill the missing first dose.
        Schedule schedule = state.current().schedule;
        if (schedule != null && schedule.basis() == Schedule.Basis.DAYS && (link == Link.THEN || link == Link.OR
                || state.step().course != null && cursor.beforeNextDose(Course.class) != null)) {
            state.doubt(SigDoubt.STEP_INCOMPLETE);
            state.openStepWithDose(link, stated);
            return;
        }
        if (maySayTotal(stated)) {
            state.doubt(SigDoubt.NUMBER_UNCLEAR);
            return;                                                            // "BID x 2 weeks, 60 mL": the bottle
        }
        if (state.current().schedule != null && link == Link.STOP
                && cursor.beforeNextDose(Schedule.class) instanceof Schedule later
                && !ScheduleCombiner.namesTimesOf(state.current().schedule, later)) {
            state.doubt(SigDoubt.TIMES_UNCLEAR);                               // "30 min before breakfast. 2 tabs QHS"
        }
        state.attachFirstDose(stated);
    }

    private boolean handleLinkedSecondDose(Dose known, Dose stated, Link link) {
        if (link == Link.OR) {
            state.doubt(SigDoubt.ALTERNATIVE_DOSE);
            if (state.step().isComplete()) {                                   // "... or 1 tab TID x 5 days"
                state.openStepWithDose(Link.OR, stated);
            }
            return true;
        }
        if (link == Link.BRACKET && state.current().schedule != null) {
            if (known.unit().isCounted() && stated.unit().isStrength() && !(cursor.next() instanceof Schedule)) {
                state.current().dose = together(known, stated);                // "1 tab in the morning (50 mg)"
            } else {
                state.addDose(stated, Link.BRACKET);
            }
            return true;
        }
        if (link == Link.THEN) {
            if (cursor.beforeNextDose(Schedule.class) instanceof Schedule later && state.isLaterThatDay(later)) {
                state.addDose(stated, Link.AND);
            } else {
                state.openStep();
                state.addDose(stated, Link.NONE);
            }
            return true;
        }
        return false;
    }

    private void addUnlinkedSecondDose(Dose known, Dose stated, Link link) {
        // "1 tab for sleep (5 mg)"
        boolean untimed = state.current().isUntimed()
                || state.current().forSleep && state.current().schedule == null && link == Link.BRACKET;
        boolean combinesIntoCurrent = untimed && state.current().site == null
                && (state.isUnderHeader() || !state.step().isComplete() || link == Link.BRACKET
                        || link == Link.COMMA && known.unit().isCounted() && stated.unit().isStrength());
        if (combinesIntoCurrent) {
            state.current().dose = together(known, stated);                    // "1 tab x 5 days (500 mg)"
        } else if (state.step().isComplete() && !state.isUnderHeader()) {
            state.openStepWithDose(link, stated);
            state.step().boundary = cursor.boundary();
            state.step().directlyAfterCourse = link == Link.NONE && cursor.before() instanceof Course;
        } else {
            state.addDose(stated, link);
        }
    }

    /**
     * {@code Apply BID x 28 days, 60 g}, {@code BID x 7 days, 14 tabs}: an amount after the schedule and its length may
     * be what is handed out. {@code TID x 10 days, 500 mg} and {@code BID x 7 days, 1 tab} can only be the dose.
     */
    private boolean maySayTotal(Dose stated) {
        boolean late = state.current().schedule != null && state.step().course != null
                && !cursor.isAfterVerb() && !state.isUnderHeader()
                && cursor.beforeNextDose(Schedule.class) == null;
        if (!late) {
            return false;
        }
        boolean bulk = (stated.unit() == DoseUnit.GRAM || stated.unit() == DoseUnit.MILLILITRE)
                && stated.max().isAbove(ExactAmount.of(2));
        ExactAmount times = state.step().course.administrations(state.current().schedule, state.step().startDay);
        return bulk || stated.unit().isCounted() && times != null && !times.isAbove(stated.max());
    }

    /**
     * {@code 2 drops total, 1 drop each eye} and {@code 1 drop each eye, 2 drops total}: the amount for all places is
     * checked against the amount for each. {@code 2 drops each eye, 2 drops OU} says the same dose again.
     */
    private boolean isAmountForAllPlaces(Dose known, Dose stated) {
        boolean ofAll = totalAhead || cursor.next() instanceof SigPhrase.WholeDose && state.current().site != null;
        totalAhead = false;
        if (!known.unit().isCounted()) {
            return false;
        }
        if (isShareOf(known, stated)) {
            state.step().total = known;
            state.current().wholeDose = false;
            state.current().dose = Dose.of(stated.min(), stated.max(), known.unit(), stated.reversed());
            return true;
        }
        if (!state.current().isUntimed() || known.unit() != stated.unit()) {
            return false;
        }
        if (state.current().wholeDose && state.current().site == null) {
            state.step().total = known;
            state.current().wholeDose = false;
            state.current().dose = stated;
            return true;
        }
        if (ofAll) {
            recordTotalForAllPlaces(stated);
            return true;
        }
        return isRestatedTotalOrSite(known, stated);
    }

    private void recordTotalForAllPlaces(Dose stated) {
        boolean same = state.step().total == null || state.step().total.sameAmount(stated);
        state.step().total = same ? stated : state.step().total;
        if (!same) {
            state.doubt(SigDoubt.TOTAL_DIFFERS);
        }
    }

    private boolean isRestatedTotalOrSite(Dose known, Dose stated) {
        Link link = cursor.link();
        if (state.step().total != null && link != Link.AND && cursor.next() instanceof Schedule
                && (stated.sameAmount(state.step().total) || stated.sameAmount(known))) {
            return true;                                                           // "2 drops total, 1 each eye, 2 BID"
        }
        // A shared total and a per-site amount with the same number still need an allocation check.
        return state.current().site != null && !state.current().wholeDose
                && link != Link.AND && link != Link.THEN && state.step().course == null
                && known.sameAmount(stated) && cursor.next() instanceof Site again
                && again.isSamePlaces(state.current().site);
    }

    /**
     * {@code 2 drops (1 per eye)}, {@code 2 drops, one in each eye}: the second amount is what
     * each place gets of the first.
     */
    private boolean isShareOf(Dose known, Dose stated) {
        boolean unit = stated.unit() == DoseUnit.UNSTATED || stated.unit() == known.unit();
        // "2 drops BID, 1 in each eye", but not "2 drops BID, 1 in each eye at bedtime".
        boolean timed = cursor.following().size() > 1 && cursor.following().get(1) instanceof Schedule;
        Link link = cursor.link();
        boolean restated = (link == Link.COMMA || link == Link.STOP) && !timed;
        boolean beside = link == Link.BRACKET || state.current().isUntimed() && link != Link.AND && link != Link.OR
                && link != Link.THEN || restated;
        if (!unit || !beside || !(cursor.next() instanceof Site each) || each.places() < 2) {
            return false;
        }
        boolean samePlace = state.current().site == null || state.current().site.isSamePlaces(each)
                && (link == Link.BRACKET || each.side() == Site.Side.EACH);
        boolean share = samePlace && stated.max().times(each.places()).sameValue(known.max())
                && stated.min().times(each.places()).sameValue(known.min());
        // "2 drops each eye" is already per site. A later "1 per eye" cannot turn that into
        // a shared two-drop total unless the first amount was explicitly split.
        if (share && state.current().site != null && !state.current().wholeDose) {
            state.doubt(SigDoubt.SITES_DIFFER);
            return false;
        }
        return share;
    }

    /** Two amounts before any schedule: {@code 500 mg, 2 tabs BID} is one dose said twice. */
    private Dose together(Dose first, Dose second) {
        boolean strengthFirst = first.unit().isStrength();
        if (strengthFirst && second.unit() == DoseUnit.UNSTATED && !cursor.isAfterVerb()) { // "10 mg, 1 BID"
            state.doubt(SigDoubt.UNIT_MISSING);
            return first;
        }
        Dose equivalent = mergeEquivalentOrSplit(first, second);
        if (equivalent != null) {
            return equivalent;
        }
        if (!first.awaitsCount() && first.strength() != null || strengthFirst == second.unit().isStrength()) {
            state.doubt(SigDoubt.TWO_AMOUNTS);
            return first;
        }
        return mergeCountWithStrength(first, second, strengthFirst);
    }

    private static Dose mergeEquivalentOrSplit(Dose first, Dose second) {
        if (first.holdsAsMuchAs(second)) {
            return first.strength() == null ? second : first;                      // "1000 mg PO (2 x 500 mg)"
        }
        if (second.isSplitOf(first) || first.isSplitOf(second)) {
            return second.isSplitOf(first) ? first : second;                       // "100 mg, (49/51 mg)"
        }
        if (second.isNamedBy(first) || first.isNamedBy(second)) {
            return second.isNamedBy(first) ? second : first;                       // "49 mg (49/51 mg)"
        }
        return null;
    }

    private Dose mergeCountWithStrength(Dose first, Dose second, boolean strengthFirst) {
        Dose count = strengthFirst ? second : first;
        Dose strength = strengthFirst ? first : second;
        if (strength.unit() == DoseUnit.GRAM && count.unit() == DoseUnit.PUMP) {
            state.doubt(SigDoubt.TWO_AMOUNTS);                                     // "Apply 15 g (2 pumps BID)"
            return first;
        }
        boolean whole = strengthFirst && cursor.link() == Link.BRACKET;            // "500 mg (1 BID)"
        return count.withStrengthOf(strength, whole ? Dose.Scope.TOTAL : Dose.Scope.UNSAID);
    }
}
