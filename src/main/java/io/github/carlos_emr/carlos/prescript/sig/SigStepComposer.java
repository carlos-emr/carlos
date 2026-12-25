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
                cursor.join(joint.link());
                return;
            }
            // "and take 2 tabs": still "and"
            case SigPhrase.Method verb -> {
                // "1 tab BID x 7 days. Use 2 puffs before exercise": the verb of another dose
                boolean ofNextDose = state.current.dose != null && state.current.schedule != null
                        && cursor.next() instanceof Dose;
                if (cursor.before() instanceof Dose size && state.current.isUntimed()
                        && size.isPackFor(verb.verb())) {
                    state.doubt(SigDoubt.PACKAGE_SIZE);                            // "30 g. Apply BID"
                }
                state.method = state.method == SigPhrase.Method.NONE && !ofNextDose ? verb : state.method;
                cursor.markAfterVerb();
                return;
            }
            case SigPhrase.StartDay start -> {
                if (state.step.startDay != null && state.step.startDay != start.day()
                        || cursor.link() == Link.THEN) {
                    state.doubt(SigDoubt.CALENDAR_UNRESOLVED);
                }
                state.step.startDay = start.day();
                return;
            }
            case SigPhrase.Divided _ -> {
                state.current.divided = true;
                return;
            }
            case SigPhrase.SingleDose single -> {
                state.current.single = true;
                state.current.loading = single.loading();
                return;
            }
            case SigPhrase.ExcludedSite excluded -> {
                state.excludedSites.add(excluded.site());
                return;
            }
            case SigPhrase.WholeDose whole -> {
                doses.expectWholeDose(whole);
                return;
            }
            case SigPhrase.OnBody _ -> {
                state.onBody = true;
                return;
            }
            case SigPhrase.ForSleep _ -> {
                state.current.forSleep = true;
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
            case Doubtful doubtful -> state.doubts.add(doubtful);
            case SigPhrase.DayHeader header -> state.openHeader(header);
            case SigPhrase.Route way -> state.routes.add(way.code());
            case SigPhrase.DoseCount count -> {
                state.dated |= count.dated();
                state.addDoseCount(count.count());
            }
            case SigPhrase.AsNeeded needed -> {
                state.asNeeded = true;
                if (needed.besides() && cursor.next() instanceof Schedule) {
                    return;                                                        // "BID and if needed at bedtime"
                }
                if (needed.besides()) {
                    state.doubt(SigDoubt.MAY_REPEAT);
                }
            }
            case SigPhrase.OnCondition _ -> {
                state.onCondition = true;
                state.onOccasion |= state.current.isUntimed();
            }
            case SigPhrase.OnOccasion _ -> state.onOccasion |= state.current.isUntimed();
            case Maximum maximum -> state.maxima.add(maximum);
            case SigPhrase.Dispensed count -> {
                if (count.beside() && state.step.counted == null) {
                    state.step.counted = count;
                } else {
                    state.addDispensed(count);
                }
            }
            case SigPhrase.Supply handedOut -> {
                state.supply = handedOut.course();
                return;
            }
            case SigPhrase.RepeatedCourse repeated -> state.repeatedCourse = repeated.course();
            case SigPhrase.Cycles count -> state.addCycles(count.count());
            case SigPhrase.DaysOff off -> {
                boolean last = cursor.onlyJointsFollow();
                // "daily x 21 days, 7 days off": one course, and nothing says that it is taken again
                state.daysOff += last && cursor.before() instanceof Course ? 0 : off.days();
            }
            case SigPhrase.Again repeat -> state.addAgain(repeat);
            case SigPhrase.WithMeals meals -> state.current.meals = meals;
            case SigPhrase.StepDown reduction -> {
                state.stepDown = reduction;
                state.reduced = state.step;
            }
            case SigPhrase.WakingHours _ -> {
                state.wakingHours = true;
                state.current.daytime |= cursor.before() instanceof Dose;
            }
            case SigPhrase.Stop _ -> {
                // "then stop" adds nothing: a step without a length is missing one either way.
            }
        }
        cursor.advance(phrase);
    }
}
