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

import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Doubtful;
import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Link;
import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Maximum;

import java.util.List;

/**
 * Coordinates putting the phrases of a direction together into a {@link SigReading}: delegates
 * lookahead tracking to {@link ComposerCursor}, dose pairing and site-share totals to
 * {@link DoseMerger}, schedule merging to {@link ScheduleMerger}, and site/course attachment and
 * finalization to {@link CourseStepFinalizer}.
 *
 * <p>The phrases are taken in written order. A dose opens a new step after {@code then} and after a
 * step that already has its length; a schedule belongs to the dose before it. Two statements about
 * one dose have to agree. Where they do not, the reading keeps the first and gets a {@link SigDoubt}.
 *
 * @since 2026-12-22
 */
final class SigStepComposer {

    private final ComposerState state = new ComposerState();
    private final ComposerCursor cursor = new ComposerCursor();
    private final DoseMerger doses = new DoseMerger(state, cursor);
    private final ScheduleMerger schedules = new ScheduleMerger(state, cursor);
    private final CourseStepFinalizer finalizer = new CourseStepFinalizer(state, cursor);

    private SigStepComposer() {
    }

    /**
     * Puts phrases together.
     *
     * @param phrases List of SigPhrase the phrases in written order
     * @return SigReading what they say
     */
    static SigReading compose(List<SigPhrase> phrases) {
        SigStepComposer composer = new SigStepComposer();
        for (int i = 0; i < phrases.size(); i++) {
            composer.cursor.moveTo(phrases, i);
            composer.add(phrases.get(i));
        }
        return composer.finalizer.finish();
    }

    private void add(SigPhrase phrase) {
        switch (phrase) {
            case SigPhrase.Joint joint -> {
                cursor.join(joint);
                return;
            }
            // "and take 2 tabs": still "and"
            case SigPhrase.Method verb -> {
                // "1 tab BID x 7 days. Use 2 puffs before exercise": the verb of another dose
                boolean ofNextDose = state.current().dose != null && state.current().schedule != null
                        && cursor.next() instanceof Dose;
                if (cursor.before() instanceof Dose size && state.current().isUntimed()
                        && size.isPackFor(verb.verb())) {
                    state.doubt(SigDoubt.PACKAGE_SIZE);                            // "30 g. Apply BID"
                }
                state.recordMethod(verb, ofNextDose);
                cursor.markAfterVerb();
                return;
            }
            case SigPhrase.StartDay start -> {
                state.recordStartDay(start.day(), cursor.link() == Link.THEN);
                return;
            }
            case SigPhrase.Divided divided -> {
                state.markDivided(divided);
                return;
            }
            case SigPhrase.SingleDose single -> {
                state.markSingleDose(single.loading());
                return;
            }
            case SigPhrase.ExcludedFrequency excluded -> {
                state.excludeFrequency(excluded);
                return;
            }
            case SigPhrase.ExcludedSite excluded -> {
                state.addExcludedSite(excluded.site());
                return;
            }
            case SigPhrase.WholeDose whole -> {
                doses.expectWholeDose(whole);
                return;
            }
            case SigPhrase.OnBody _ -> {
                state.markOnBody();
                return;
            }
            case SigPhrase.ForSleep _ -> {
                state.markForSleep();
                return;
            }
            case Dose dose -> doses.add(dose);
            case Schedule schedule -> {
                if (schedules.isRateOfNextTime(schedule)) {
                    return;
                }
                schedules.add(schedule);
            }
            case Site site -> finalizer.addSite(site);
            case Course course -> finalizer.addCourse(course);
            case Doubtful doubtful -> state.addDoubt(doubtful);
            case SigPhrase.DayHeader header -> state.openHeader(header);
            case SigPhrase.Route way -> state.addRoute(way.code());
            case SigPhrase.DoseCount count -> state.recordDoseCount(count);
            case SigPhrase.AsNeeded needed -> {
                state.markAsNeeded();
                if (needed.besides() && cursor.next() instanceof Schedule) {
                    return;                                                        // "BID and if needed at bedtime"
                }
                if (needed.besides()) {
                    state.doubt(SigDoubt.MAY_REPEAT);
                }
            }
            case SigPhrase.OnCondition condition -> state.markOnCondition(condition);
            case SigPhrase.OnOccasion _ -> state.markOnOccasion();
            case Maximum maximum -> state.addMaximum(maximum);
            case SigPhrase.Dispensed count -> state.recordDispensed(count);
            case SigPhrase.Supply handedOut -> {
                state.recordSupply(handedOut.course());
                return;
            }
            case SigPhrase.RepeatedCourse repeated -> state.recordRepeatedCourse(repeated.course());
            case SigPhrase.Cycles count -> {
                // A repetition left here is course-wide. A later treatment phase needs an explicit boundary.
                if (state.step().course != null && cursor.following().stream().anyMatch(p -> p instanceof Dose
                        || p instanceof Course || p instanceof SigPhrase.DayHeader || p instanceof Schedule)) {
                    state.doubt(SigDoubt.LENGTH_OPEN);
                }
                state.addCycles(count.count());
            }
            case SigPhrase.DaysOff off -> {
                boolean last = cursor.onlyJointsFollow();
                // "daily x 21 days, 7 days off": one course, and nothing says that it is taken again
                if (!last || !(cursor.before() instanceof Course)) {
                    state.addDaysOff(off.days());
                }
            }
            case SigPhrase.Again repeat -> state.addAgain(repeat);
            case SigPhrase.WithMeals meals -> state.recordMeals(meals);
            case SigPhrase.StepDown reduction -> state.recordStepDown(reduction);
            case SigPhrase.WakingHours _ -> state.markWakingHours(cursor.before() instanceof Dose);
            case SigPhrase.Stop _ -> {
                // "then stop" adds nothing: a step without a length is missing one either way.
            }
        }
        cursor.advance(phrase);
    }
}
