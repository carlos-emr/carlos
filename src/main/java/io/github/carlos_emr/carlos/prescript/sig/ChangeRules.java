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

import static io.github.carlos_emr.carlos.prescript.sig.SigPhraseScan.NOT_MINE;

import io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.Spec;
import io.github.carlos_emr.carlos.prescript.sig.ScanState.Mode;

import java.util.Set;

/**
 * Rules for a dose that changes, pauses or begins smaller: {@code start with 1 tab}, {@code may increase to 2 tabs},
 * {@code hold if dizzy}.
 *
 * <p>When the directions do not say how much is taken in the end, a {@link SigDoubt} leaves the question to the
 * prescriber.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class ChangeRules {

    private static final Set<String> NEXT_DOSE_LEADERS = Set.of("go", "return", "stay", "remain", "keep", "hold",
            "maintain", "come");

    static final Spec ON_AND_OFF_SPEC = PhraseRuleTable.specWords("ChangeRules.onAndOff", ChangeRules::onAndOff, "on");
    static final Spec STARTING_DOSE_SPEC = PhraseRuleTable.specWords("ChangeRules.startingDose",
            ChangeRules::startingDose, AsideAmountParser.FIRST_DOSE_LEADERS);
    static final Spec FIRST_DAYS_OF_COURSE_SPEC = PhraseRuleTable.specGuard("ChangeRules.firstDaysOfCourse",
            ChangeRules::firstDaysOfCourse);
    static final Spec CONDITION_ON_DOSE_SPEC = PhraseRuleTable.specAny("ChangeRules.conditionOnDose",
            ChangeRules::conditionOnDose);
    static final Spec GOING_UP_TO_SPEC = PhraseRuleTable.specWords("ChangeRules.goingUpTo",
            ChangeRules::goingUpTo, "up");
    static final Spec SKIPPED_DAYS_SPEC = PhraseRuleTable.specAny("ChangeRules.skippedDays", ChangeRules::skippedDays);
    static final Spec SKIPPED_DAYS_IN_NOTE_SPEC = SKIPPED_DAYS_SPEC.onlyWords(ConditionParser.HOLD_VERBS);
    static final Spec NEXT_DOSE_SPEC = PhraseRuleTable.specWords("ChangeRules.nextDose",
            ChangeRules::nextDose, NEXT_DOSE_LEADERS);
    static final Spec HOLD_SPEC = PhraseRuleTable.specWords("ChangeRules.hold",
            ChangeRules::hold, ConditionParser.HOLD_VERBS);
    static final Spec MORE_OR_LESS_SPEC = PhraseRuleTable.specWords("ChangeRules.moreOrLess",
            ChangeRules::moreOrLess, PhraseRuleTable.union(SigVocabulary.METHODS, "more", "up"));
    static final Spec CHANGE_SPEC = PhraseRuleTable.specWords("ChangeRules.change",
            ChangeRules::change, PhraseRuleTable.union(SigVocabulary.CHANGES, ConditionParser.LOWERED_TO_LEADERS,
                    "tapering", "weaning"));

    private ChangeRules() {
    }

    /** {@code 1 tab daily on/off}: no one can count this. */
    static int onAndOff(SigPhraseScan scan, int i) {
        if (!scan.tokens.is(i, "on") || !scan.tokens.is(i + 1, "/") || !scan.tokens.is(i + 2, "off")) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.DAYS_OFF, i);
        return i + 3;
    }

    /**
     * {@code 1-2 tabs daily x 30 days, start with 1 tab}: advice, when it is not more than what is written. In
     * {@code 2 tabs daily x 30 days, start with 1 tab daily x 7 days} nobody can tell whether the first days are a part
     * of the length that is written.
     */
    static int startingDose(SigPhraseScan scan, int i) {
        Schedule usual = scan.last(Schedule.class);
        Dose known = scan.last(Dose.class);
        int at = usual == null || usual.isOnce() || known == null || scan.isAfterThen()
                ? NOT_MINE : scan.asides.leadToFirstDose(i);
        PhraseMatch<Schedule> time = at < 0 ? null : scan.schedules.schedule(at);
        if (at < 0 || time != null && (time.phrase().isMoments() || time.phrase().isOnce())) {
            return NOT_MINE;                                                       // "starting with lunch", "at 8 am"
        }
        PhraseMatch<Dose> dose = time == null ? doseToStartWith(scan, at) : null;
        PhraseMatch<Schedule> often = dose == null ? time : scan.schedules.schedule(dose.next());
        boolean hour = dose != null && scan.tokens.is(i + 1, "at") && dose.phrase().unit() == DoseUnit.UNSTATED
                && !isWithin(dose.phrase(), known);                                // "BID starting at 8"
        if (dose == null && often == null || hour) {
            return NOT_MINE;
        }
        int next = often == null ? dose.next() : often.next();
        boolean less = dose != null && isWithin(dose.phrase(), known)
                && (often == null || often.phrase().isOnce() || often.phrase().sameRate(usual));
        if (!less || scan.courses.course(next, false) != null || scan.courses.dayHeader(next) != null) {
            scan.doubtAndOpenNegatedNote(SigDoubt.LENGTH_OPEN, i);
            return next;
        }
        int increase = scan.tokens.skip(next, ",", "and", "&", "then", "may", "can");
        boolean more = known.max().isAbove(dose.phrase().max()) && scan.tokens.is(increase, "increase", "increasing")
                && !scan.tokens.is(increase + 1, "by");
        PhraseMatch<Dose> most = more
                ? doseToStartWith(scan, scan.tokens.skip(increase + 1, "dose", "up", "to")) : null;
        if (!more || most != null && !isWithin(most.phrase(), known)) {
            return next;
        }
        int after = most == null ? increase + 1 : most.next();
        int needed = scan.doses.asNeeded(after);
        if (needed > 0) {
            return needed;                                                         // "and increase to 2 if needed"
        }
        if (most != null) {
            return after;
        }
        scan.openNegatedNote();
        return after;
    }

    /** {@code 1 tab}, {@code 1 daily}, {@code 1)}. */
    private static PhraseMatch<Dose> doseToStartWith(SigPhraseScan scan, int i) {
        AmountParser.Range number = scan.amounts.range(i);
        if (number != null && scan.tokens.is(number.next(), ")", "if")) {
            return new PhraseMatch<>(Dose.of(number.min(), number.max(), DoseUnit.UNSTATED, false), number.next());
        }
        PhraseMatch<Dose> dose = scan.doses.dose(i);
        return dose == null ? scan.doses.bareDose(i) : dose;
    }

    private static boolean isWithin(Dose dose, Dose known) {
        return !dose.max().isAbove(known.max()) && (dose.unit() == known.unit() || dose.unit() == DoseUnit.UNSTATED);
    }

    /**
     * {@code 1 tab daily x 7 days, 2 tabs on day 1}, {@code 2 tabs daily x 30 days, 1 tab daily for the first week}:
     * these days may be a part of the length that is written before, or come before it.
     */
    static void firstDaysOfCourse(SigPhraseScan scan, int i) {
        Course course = scan.courseBeforeDose();
        if (course == null) {
            return;
        }
        int at = scan.tokens.skip(i, "x", "for", "on", "during", "the");
        boolean first = scan.tokens.is(at, "first") && !scan.tokens.is(at + 1, "thing")
                || scan.tokens.is(at, "today", "tonight", "initially") || scan.cycles.isDayWithin(at, course.days());
        if (first) {
            scan.doubt(SigDoubt.LENGTH_OPEN, i);
        }
    }

    /** {@code 1 tab BID if SBP > 140}: the dose is counted as if the condition always held. */
    static int conditionOnDose(SigPhraseScan scan, int i) {
        int next = scan.isIn(Mode.DOSING, Mode.REMARK) ? scan.conditions.condition(i) : NOT_MINE;
        if (next > 0) {
            scan.add(new SigPhrase.OnCondition(SigPhrase.OnCondition.Target.ADMINISTRATION, scan.tokens.span(i, next)));
        }
        return next;
    }

    /** {@code skip on Sundays}: the dose is taken on the other days. */
    static int skippedDays(SigPhraseScan scan, int i) {
        // "call us, not on weekends": inside a note only a verb that holds a dose is about the dose.
        boolean verb = scan.mode() != Mode.NOTE || scan.tokens.in(i, ConditionParser.HOLD_VERBS);
        PhraseMatch<Schedule> others = scan.isScheduled() && verb ? scan.conditions.daysWithAnotherDose(i) : null;
        if (others != null) {
            scan.add(others.phrase());                                             // "1 tab daily except 2 on Sundays"
            scan.join(SigPhrase.Link.AND);
            scan.enter(Mode.CONTINUING);
            return others.next();
        }
        PhraseMatch<Schedule> days = scan.hasStarted() && verb ? scan.conditions.skippedDays(i) : null;
        // "If dizzy, skip weekends" leaves the full course possible. A condition on the preceding
        // dose ("take 1 tab if BP > 100, skip weekends") does not qualify the hold.
        if (days != null && scan.tokens.in(i, ConditionParser.HOLD_VERBS)
                && (scan.isConditional() && (scan.conditions.opensWithCondition(i)
                        || scan.tokens.is(scan.noteStart() - 1, ","))
                || scan.tokens.is(days.next(), "if", "when", "unless"))) {
            scan.add(new SigPhrase.OnCondition(SigPhrase.OnCondition.Target.OMISSION,
                    scan.tokens.span(i, days.next())));
            return days.next();
        }
        days = days == null && scan.isScheduled() && verb ? scan.conditions.dayOfWeeklyDrug(i) : days;
        if (days == null || scan.conditions.isDenied(i)) {
            return NOT_MINE;
        }
        Schedule often = scan.last(Schedule.class);
        if (isAfterCheck(scan, i)) {
            scan.doubt(SigDoubt.DOSE_LEFT_OUT, i);
        } else if (often == null || often.weekdays().isEmpty()
                || !days.phrase().weekdays().containsAll(often.weekdays())) {
            scan.add(days.phrase());                                          // not after "Mon to Fri, none on Sundays"
        }
        return days.next();
    }

    /** {@code BP every morning. Skip on weekends.}: the check or the dose is skipped. */
    private static boolean isAfterCheck(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = i - 1;
        while (tokens.is(at, ".", ";", "\n")) {
            at--;
        }
        boolean check = false;
        while (at < i - 1 && at >= 0 && !tokens.is(at, ".", ";", "\n")) {
            check |= tokens.in(at, SigVocabulary.MEASUREMENTS);
            at--;
        }
        return check;
    }

    /**
     * {@code hold if HR < 60}: a safety instruction. The course is supplied as written. {@code Skip the evening dose}
     * leaves out a dose every day and {@code skip on dialysis days} some days of each week, so then it is not.
     */
    static int hold(SigPhraseScan scan, int i) {
        if (!scan.tokens.in(i, ConditionParser.HOLD_VERBS)) {
            return NOT_MINE;
        }
        int end = scan.conditions.omissionEnd(i);
        if (end > 0) {
            scan.doubt(SigDoubt.UNRESOLVED_OMISSION, i, end);
        } else if (isTimedPause(scan, i)) {
            scan.doubt(SigDoubt.LENGTHS_DIFFER, i);
        } else if (scan.hasStarted() && (scan.conditions.leavesOutPartOfTheDay(i)
                || scan.conditions.leavesOutSpecificDose(i))) {
            scan.doubt(SigDoubt.DOSE_LEFT_OUT, i);
        } else if (scan.cycles.namesEventDays(i)) {
            scan.doubt(SigDoubt.DAYS_OFF, i);
        }
        return scan.note(i);
    }

    /** A timed pause following treatment cannot be discarded as an ordinary stop or monitoring note. */
    static boolean isTimedPause(SigPhraseScan scan, int verb) {
        if (!scan.has(Course.class) || scan.conditions.isDenied(verb) || scan.conditions.isConditionalClause(verb)) {
            return false;
        }
        int at = scan.tokens.skip(verb + 1, "it", "the", "drug", "dose", "medication");
        if (!scan.tokens.is(at, "for", "x")) {
            return false;
        }
        PhraseMatch<Course> pause = scan.courses.course(at, false);
        if (pause == null) {
            return false;
        }
        // A terminal hold, e.g. before a procedure, does not add a second treatment phase.
        int next = scan.tokens.skip(pause.next(), ",", ".", ";", "\n", "and", "then", "to");
        return scan.tokens.is(next, "repeat", "restart", "resume", "continue", "again")
                || scan.tokens.in(next, SigVocabulary.METHODS) || scan.doses.opensDose(next);
    }

    /** {@code then go to 1 tab daily}, {@code then stay on 1 tab daily}: the dose of the next step. */
    static int nextDose(SigPhraseScan scan, int i) {
        int dose = scan.hasStarted() && scan.isAfterThen() ? goesOnAt(scan, i) : NOT_MINE;
        if (dose > 0) {
            scan.resumeDosingAfterThen();
        }
        return dose;
    }

    /** The position of the dose in {@code go to 1 tab daily}, {@code keep taking 1 tab daily}, or -1. */
    static int goesOnAt(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.in(i, NEXT_DOSE_LEADERS)
                ? tokens.skip(i + 1, "back", "down", "up", "to", "on", "at", "with", "taking", "using") : i;
        return at > i && (scan.doses.dose(at) != null || scan.doses.bareDose(at) != null) ? at : NOT_MINE;
    }

    /** {@code more or less as needed}, {@code up or down}, {@code use more if constipated}: nobody knows how much. */
    static int moreOrLess(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean either = tokens.is(i, "more", "up") && tokens.is(i + 1, "or", "/", "and")
                && tokens.is(i + 2, "less", "down") && !tokens.is(i + 3, "than");
        boolean more = tokens.in(i, SigVocabulary.METHODS) && tokens.is(i + 1, "more")
                && (tokens.isEnd(i + 2) || tokens.is(i + 2, "if", "when", "as", "prn", "often", "frequently", "."));
        if (!scan.hasStarted() || !either && !more || scan.conditions.isDenied(i)) {
            return NOT_MINE;
        }
        scan.doubtChange(i);
        scan.openNegatedNote();
        return either ? i + 3 : i + 2;
    }

    /** {@code , taper} or {@code , wean as able} after one step: the steps down are not written. */
    private static boolean isTaperToCome(SigPhraseScan scan, int i) {
        int at = scan.tokens.skip(i + 1, "slowly", "gradually", "dose", "down");
        boolean open = scan.tokens.isEnd(at) || scan.tokens.endsSentence(at)
                || scan.tokens.is(at, "as", "off", "per", "over", "after", "when", "if", ",");
        return scan.hasStarted() && scan.tokens.is(i, "taper", "tapering", "wean", "weaning") && open
                && scan.hasOneDose();
    }

    /** {@code increase as tolerated}, {@code then increase to 2 tabs daily}, {@code then down to 1 tab daily}. */
    static int change(SigPhraseScan scan, int i) {
        boolean lowered = scan.conditions.isLoweredTo(i);
        boolean down = !lowered && scan.tokens.is(i, "go", "step", "drop") && scan.tokens.is(i + 1, "down", "back")
                && scan.tokens.is(i + 2, "to", "by", "in") && scan.hasStarted();
        if (isTaperToCome(scan, i) || down) {
            scan.doubtChange(i);
            return scan.note(i);
        }
        if (!lowered && !scan.tokens.in(i, SigVocabulary.CHANGES)) {
            return NOT_MINE;
        }
        ConditionParser.Change change = scan.conditions.change(i, scan.isAfterThen(), scan.hasStarted());
        if (change == ConditionParser.Change.STEP) {
            scan.resumeDosingAfterThen();
            return scan.tokens.skip(i + 1, lowered ? new String[] {"down", "back", "to"}
                    : new String[] {"to", "dose", "the"});
        }
        if (change == ConditionParser.Change.OPEN) {
            scan.doubtChange(i);
        }
        int less = change == ConditionParser.Change.REMARK ? smallerDoseOnCondition(scan, i) : NOT_MINE;
        return less == NOT_MINE ? scan.note(i) : less;
    }

    /** {@code reduce to 1/2 tab BID if drowsy}: what is written before is the most that is used. */
    private static int smallerDoseOnCondition(SigPhraseScan scan, int i) {
        PhraseMatch<Dose> less = scan.conditions.isDownwards(i)
                ? scan.doses.dose(scan.tokens.skip(i + 1, "the", "your", "dose", "dosage", "back", "down", "to", "by"))
                : null;
        if (less == null) {
            return NOT_MINE;
        }
        scan.openNegatedNote();
        return less.next();
    }

    /** {@code may go up to 2 tabs daily}, {@code work up to 2 tabs}: a higher dose, not a limit. */
    static int goingUpTo(SigPhraseScan scan, int i) {
        boolean going = scan.hasStarted() && scan.tokens.is(i, "up") && scan.tokens.is(i + 1, "to")
                && scan.tokens.is(i - 1, "go", "going", "work", "working", "move", "step", "bump", "build", "increase",
                        "titrate", "push");
        if (!going) {
            return NOT_MINE;
        }
        scan.doubtChange(i);
        scan.openNegatedNote();
        return i + 2;
    }
}
