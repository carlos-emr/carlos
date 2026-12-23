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

import io.github.carlos_emr.carlos.prescript.sig.SigPhraseScan.Mode;

import java.util.Set;

/**
 * Rules for the parts of a direction that are not a dose: advice, conditions, holds, changes and
 * remarks.
 *
 * <p>A note opens with a word that says so and lasts to the end of its sentence, or until a new
 * instruction clearly begins. What a note says never adds to the quantity. A note that makes another
 * dose depend on a condition, or that changes the dose, leaves a {@link SigDoubt} instead, so that
 * the prescriber decides.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or
 * {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class NoteRules {

    private static final int NOT_MINE = SigPhraseScan.NOT_MINE;

    /** Words after {@code take with} that belong to a meal or a drink, not to another drug. */
    private static final Set<String> WITH_A_MEAL = Set.of("a", "the", "your", "full", "meals",
            "each", "every", "breakfast",
            "lunch", "supper", "dinner", "milk", "juice", "plenty", "or", "lots", "at");

    /** Words after {@code other} for what else the patient takes. Another tablet may be part of this dose. */
    private static final Set<String> OTHER_MEDICINES = Set.of("med", "meds", "medication", "medications", "medicine",
            "medicines", "drugs", "vitamins", "supplements", "prescriptions");
    private static final int LONGEST_LIST_OF_FOOD = 8;
    /** A menstrual cycle, a month and many cycles of chemotherapy last four weeks. */
    private static final ExactAmount USUAL_CYCLE = ExactAmount.of(28);

    /** Verbs that say how to take a dose and, without an amount, open a remark. */
    private static final Set<String> HANDLING = Set.of("drink", "swallow", "suck", "chew", "dissolve", "place",
            "put", "massage", "rub");

    private NoteRules() {
    }

    // ---- inside a note

    /**
     * {@code if BP is high then take 2 tabs}: the dose depends on the condition. {@code (check BP, then 2 tabs BID)} is
     * the next step.
     */
    static int doseAfterCondition(SigPhraseScan scan, int i) {
        boolean leads = scan.hasStarted() && scan.tokens.is(i, "then") && scan.conditions.isConditionalClause(i)
                && scan.conditions.opensWithCondition(i)
                && (scan.schedules.schedule(i + 1) != null || scan.doses.opensDose(i + 1)
                        || scan.tokens.in(i + 1, SigVocabulary.METHODS));
        if (!leads) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.CONDITIONAL_DOSE, i + 1);
        return i + 1;
    }

    /**
     * {@code if in pain take 2 tabs}, {@code BID if severe, otherwise daily}: another dose or
     * schedule inside a condition.
     */
    static int doseInsideNote(SigPhraseScan scan, int i) {
        boolean advice = scan.notes.isInAdviceBracket(i);
        if (!scan.hasStarted() || !advice && !scan.conditions.isConditionalClause(i) || scan.conditions.isDenied(i)) {
            return NOT_MINE;
        }
        SigTokens tokens = scan.tokens;
        PhraseMatch<Schedule> schedule = scan.schedules.schedule(i);
        PhraseMatch<Dose> bare = scan.doses.bareDose(i);
        boolean afterVerb = tokens.in(i - 1, SigVocabulary.METHODS)
                && (scan.doses.opensDose(i) || tokens.isNumber(i) && tokens.is(i + 1, "extra", "additional", "more"));
        boolean condition = !advice || scan.conditions.isConditionalClause(i);     // "(BP > 160, BID)"
        boolean newPart = tokens.is(i - 1, ",", "and", "then", "&", "or") && condition
                && (schedule != null || scan.doses.dose(i) != null
                        || bare != null && scan.schedules.schedule(bare.next()) != null);
        boolean conditionFollows = schedule != null
                && (tokens.isNumber(i - 1) && tokens.is(schedule.next(), "if", "when")
                        || tokens.is(schedule.next(), "otherwise", "instead"));
        if (!afterVerb && !newPart && !conditionFollows && !isTimedDose(scan, i)) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.CONDITIONAL_DOSE, i);
        return i + 1;
    }

    /**
     * {@code if tolerated 2 tabs HS}, {@code if BP > 160 2 tabs BID}, but not {@code if using more than 2 tabs daily}
     * or {@code if using 6 puffs per day}.
     */
    private static boolean isTimedDose(SigPhraseScan scan, int i) {
        PhraseMatch<Dose> dose = scan.doses.dose(i);
        boolean limit = scan.tokens.at(i - 1).kind() == SigToken.Kind.COMPARISON
                || scan.tokens.is(i - 1, "than", "over", "above", "under", "below", "exceed", "exceeds", "exceeding",
                        "using", "taking", "need", "needing", "missed", "miss")
                || scan.tokens.is(i - 1, "on") && !scan.tokens.is(i - 2, "carry", "go");
        return dose != null && !limit && (scan.schedules.schedule(dose.next()) != null
                || scan.courses.course(dose.next(), false) != null);
    }

    /**
     * {@code if tolerated increase to 2 tabs}, {@code may increase as tolerated}: a change of dose inside a note.
     * {@code See doctor to titrate} comes later, and after {@code may reduce} what is written is the most that is used.
     */
    static int changeInsideNote(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean ofTheDose = tokens.is(i + 1, "to", "by", "dose") || tokens.is(i + 1, "the")
                && tokens.is(i + 2, "dose", "dosage") || scan.doses.dose(i + 1) != null;
        boolean open = !tokens.is(i, "decrease", "reduce") && scan.conditions.isOpenChange(i);
        boolean change = scan.hasStarted() && !scan.conditions.isDenied(i)
                && !scan.conditions.isLeftToThePrescriber(i)
                && (tokens.is(i, "increase", "double") && ofTheDose || open
                        || tokens.is(i, "titrate", "uptitrate") && !tokens.is(i + 1, "at") && !tokens.is(i - 1, "to"));
        if (!change) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.DOSE_CHANGE, i);
        return i + 1;
    }

    /** {@code if vomits repeat dose}, {@code if no better in 2 hours may repeat}: another dose may be taken. */
    static int repeatInsideNote(SigPhraseScan scan, int i) {
        boolean repeat = scan.hasStarted() && scan.tokens.is(i, "repeat", "repeated") && !scan.conditions.isDenied(i)
                && scan.conditions.isConditionalClause(i)
                && isRepeatOfDose(scan, i, scan.tokens.is(i - 1, "may", "can"));
        if (!repeat) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.MAY_REPEAT, i);
        return i + 1;
    }

    /** {@code not in the left eye}. */
    static int excludedSite(SigPhraseScan scan, int i) {
        PhraseMatch<Site> site = scan.hasStarted() && scan.isNegated() && scan.conditions.isDenied(i)
                ? scan.sites.site(i) : null;
        if (site == null || !site.phrase().side().isCertain() && !site.phrase().side().isPair()) {
            return NOT_MINE;
        }
        scan.add(new SigPhrase.ExcludedSite(site.phrase()));
        return site.next();
    }

    /** {@code until afebrile x 48 hours}: how long the fever has to be gone, not how long the drug is taken. */
    static int lengthOfState(SigPhraseScan scan, int i) {
        return scan.eventLengths.lengthOfState(i);
    }

    /**
     * {@code see doctor in 2 weeks x 7 days}: a length with {@code x} is the length of the course wherever it stands,
     * unless the note itself lasts so long. {@code rinse mouth after use for 30 days} says how each dose is handled, so
     * there {@code for} is the length of the course as well.
     */
    static int lateLength(SigPhraseScan scan, int i) {
        int opened = scan.noteStart();
        boolean length = scan.hasStarted() && scan.tokens.is(i, "x") && !scan.notes.isLengthOfHold(opened, i)
                && !scan.notes.isLengthOfCheck(opened, i) && !scan.notes.isLengthOfComplaint(opened)
                && !scan.notes.isLengthOfAdvice(opened, i)
                && afterTestStrips(scan, scan.tokens.in(opened, SigVocabulary.METHODS) ? opened + 1 : opened) < 0;
        length |= scan.hasStarted() && scan.tokens.is(i, "for") && scan.notes.isAboutHandling(opened)
                && !scan.has(Course.class);
        PhraseMatch<Course> late = length ? scan.courses.course(i, false) : null;
        if (late == null) {
            return NOT_MINE;
        }
        if (scan.eventLengths.isOnePartAroundAnEvent(late.next())) {
            scan.doubt(SigDoubt.LENGTH_OPEN, i);
        }
        scan.add(late.phrase());
        return late.next();
    }

    /** {@code x 7 days, if no better 14 days}: a condition decides how long the course is. */
    static int lengthInCondition(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        Course known = scan.last(Course.class);
        boolean inside = known != null && scan.conditions.isConditionalClause(i) && !scan.conditions.isDenied(i)
                && !tokens.in(i - 1, SigVocabulary.BEFORE_A_MOMENT) && !tokens.is(i - 1, "for", "than", "over", "under")
                && tokens.at(i - 1).kind() != SigToken.Kind.COMPARISON;
        PhraseMatch<Course> length = inside ? scan.courses.course(i, true) : null;
        boolean longer = length != null && length.phrase().days().isAbove(known.days())
                && (tokens.isEnd(length.next()) || tokens.endsSentence(length.next())
                        || tokens.is(length.next(), ",", ")"));
        if (!longer) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.LENGTH_OPEN, i);
        return length.next();
    }

    /** {@code do not crush, take BID}: a new instruction ends the note. */
    static int instructionAfterNote(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean verb = !scan.isConditional() && scan.hasStarted() && scan.isAfterJoint()
                && tokens.in(i, SigVocabulary.METHODS)
                && !tokens.is(i, "dose", "use") && tokens.is(i - 1, ",", "and", "&", "then", ";", ".", "\n");
        if (!verb || scan.schedules.schedule(i + 1) == null
                && (scan.sites.route(i + 1) == null || tokens.is(i + 1, "oral"))) {
            return NOT_MINE;
        }
        scan.endNegation();
        return i;
    }

    /** {@code If in pain take 1 tab BID}: a verb and an amount open a dose. */
    static int doseAfterNote(SigPhraseScan scan, int i) {
        if (scan.isNegated() || !opensNewDose(scan, i)) {
            return NOT_MINE;
        }
        if (scan.isConditional() && scan.hasStarted()) {
            scan.doubt(SigDoubt.CONDITIONAL_DOSE, i);
            return i + 1;
        }
        if (scan.isConditional()) {
            scan.add(new SigPhrase.OnCondition());
        }
        scan.endCondition();
        return i;
    }

    /** {@code Metformin 500 mg BID}: an amount opens the first dose even without a verb. */
    static int firstDoseAfterNote(SigPhraseScan scan, int i) {
        boolean first = !scan.hasStarted() && !scan.isConditional() && !scan.isNegated() && scan.doses.dose(i) != null
                && !scan.tokens.in(i + 1, SigVocabulary.OTHER_MEASURES);
        if (!first) {
            return NOT_MINE;
        }
        scan.enter(Mode.DOSING);
        return i;
    }

    /** {@code For pain BID}: a purpose and how often, without a dose, are the whole direction. */
    static int scheduleAfterPurpose(SigPhraseScan scan, int i) {
        PhraseMatch<Schedule> often = scan.isInName() && scan.tokens.is(scan.noteStart() - 1, "for")
                ? scan.schedules.schedule(i) : null;
        if (often == null) {
            return NOT_MINE;
        }
        PhraseMatch<Course> length = scan.courses.course(often.next(), false);
        int end = length == null ? often.next() : length.next();
        if (!scan.tokens.isEnd(end) && !(scan.tokens.is(end, ".") && scan.tokens.isEnd(end + 1))) {
            return NOT_MINE;
        }
        scan.enter(Mode.DOSING);
        return i;
    }

    /**
     * Everything else in a note is passed over, but not a count of tablets outside a condition,
     * or a number before the dose.
     */
    static int restOfNote(SigPhraseScan scan, int i) {
        AmountParser.Range range = scan.amounts.range(i);
        if (range == null) {
            return i + 1;
        }
        int aside = scan.isInName() ? scan.notes.aside(i) : NOT_MINE;              // "Haldol 2 mg/mL 70 drops TID"
        if (aside > 0) {
            return aside;
        }
        boolean plain = scan.hasStarted() && !scan.isNegated() && !scan.isConditional()
                && !scan.tokens.is(i - 1, "from");
        // "Type 2 diabetes:", "INR 2.5, take 1 tab daily"
        boolean explained = ComplaintWords.isNumbered(scan.tokens.at(i - 1).word())
                || scan.tokens.in(range.next(), SigVocabulary.OTHER_MEASURES)
                || scan.notes.isMeasurementNamed(scan.noteStart(), i);
        if (scan.isInName() && !explained) {
            scan.leaveNumberInName(i);
        }
        if (plain && scan.amounts.isCountedUnit(range.next())) {
            scan.doubt(SigDoubt.UNREAD_AMOUNT, i);
        }
        // "Reassess xyzzy 3 daily": a dose of something, unless it says how often to check
        boolean unknownDose = scan.hasStarted() && scan.isUnknownWord(i - 1) && scan.schedules.schedule(i) == null
                && scan.schedules.schedule(range.next()) != null
                && !scan.tokens.is(scan.noteStart(), "check", "monitor", "test", "measure", "record", "weigh");
        if (unknownDose) {
            scan.doubt(SigDoubt.UNREAD_NUMBER, i);
        }
        return range.next();
    }

    // ---- what opens a note

    /** {@code 1 tab daily on/off}: no one can count this. */
    static int onAndOff(SigPhraseScan scan, int i) {
        if (!scan.tokens.is(i, "on") || !scan.tokens.is(i + 1, "/") || !scan.tokens.is(i + 2, "off")) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.DAYS_OFF, i);
        return i + 3;
    }

    /** {@code 250 mg/5 mL}, {@code with a glass of water}, {@code starting tomorrow}. */
    static int aside(SigPhraseScan scan, int i) {
        int dateOrCount = scan.untimedDose() == null ? NOT_MINE : scan.notes.dateOrCount(i);
        if (dateOrCount > 0) {
            scan.doubt(SigDoubt.UNREAD_NUMBER, i + 1);
            return dateOrCount;
        }
        int next = startingTime(scan, i);
        next = next < 0 ? scan.notes.aside(i) : next;
        DoseUnit.Written measure = next > 0 && next == scan.doses.concentration(i)
                ? DoseUnit.of(scan.tokens.at(next - 1).word()) : null;
        if (measure != null && measure.unit() == DoseUnit.MILLILITRE) {
            scan.nameLiquid();
        }
        // "10 mg BID with 10 mg on Mon": a schedule of its own makes it a second dose.
        boolean second = next > 0 && scan.tokens.is(i, "with", "alongside")
                && (scan.schedules.schedule(next) != null && scan.has(Schedule.class)
                        || scan.sites.site(next) != null);
        return second ? NOT_MINE : next;
    }

    /**
     * {@code BID starting in the morning}, {@code daily, start tomorrow at 8 am}, {@code x 5 days starting on day 3 of
     * the cycle}: when the first dose is taken.
     */
    private static int startingTime(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean starts = tokens.is(i, "starting", "start", "beginning", "begin", "commencing", "commence");
        if (!scan.isScheduled() || !starts && !tokens.is(i, "from")) {
            return NOT_MINE;
        }
        boolean brief = scan.lastBeforeJoint() instanceof Course course && USUAL_CYCLE.isAbove(course.days());
        int day = scan.cycles.firstDay(tokens.skip(i + 1, "on", "from"), brief);
        int at = tokens.skip(i + 1, "on", "from", "date", ":", "tomorrow", "today", "tonight");
        return day > 0 ? day : starts ? oneTime(scan, at) : NOT_MINE;
    }

    /** The position after a single time of day, or {@link SigPhraseScan#NOT_MINE}. */
    private static int oneTime(SigPhraseScan scan, int i) {
        PhraseMatch<Schedule> time = scan.schedules.dayTimes.timesOfDay(i);
        return time != null && time.phrase().times() == 1 ? time.next() : NOT_MINE;
    }

    /** {@code 1 tab BID if SBP > 140}: the dose is counted as if the condition always held. */
    static int conditionOnDose(SigPhraseScan scan, int i) {
        int next = scan.isIn(Mode.DOSING, Mode.REMARK) ? scan.conditions.condition(i) : NOT_MINE;
        if (next > 0) {
            scan.add(new SigPhrase.OnCondition());
        }
        return next;
    }

    /** {@code to increase appetite}: a purpose, not a change of dose. */
    static int purpose(SigPhraseScan scan, int i) {
        boolean purpose = scan.tokens.is(i - 1, "to") && scan.isAfterPreposition()
                && scan.tokens.is(i, "increase", "decrease", "reduce", "adjust");
        return purpose ? i + 1 : NOT_MINE;
    }

    /** {@code , rinse and spit}: what is done after the dose. */
    static int technique(SigPhraseScan scan, int i) {
        boolean dressing = scan.tokens.is(i, "change", "replace") && scan.tokens.is(
                scan.tokens.skip(i + 1, "the", "your"), "dressing", "dressings", "bandage", "bandages", "gauze");
        boolean technique = scan.hasStarted() && scan.mode() == Mode.CONTINUING
                && (dressing || scan.tokens.in(i, SigVocabulary.TECHNIQUES))
                && !scan.tokens.is(i, "hold") && !scan.doses.opensDose(i + 1);
        if (!technique) {
            return NOT_MINE;
        }
        if (dressing && scan.isScheduled()) {
            return scan.note(i);                                                   // "1 tab BID, change dressing daily"
        }
        if (scan.tokens.is(i - 1, "and", "&", "+")) {
            scan.dropJoint();                                                      // "Swish 15 mL and spit, BID"
        }
        if (scan.tokens.is(i, "drink")) {
            scan.add(new SigPhrase.Route("PO"));                                   // "mix 17 g in water and drink"
        }
        scan.enter(Mode.REMARK);
        scan.openRemark();
        return i + 1;
    }

    /** {@code Extra doses may cause drowsiness}. */
    static int adviceOnExtraDoses(SigPhraseScan scan, int i) {
        boolean advice = scan.mode() == Mode.OPENING && scan.tokens.is(i, "extra", "additional")
                && scan.tokens.is(i + 1, "dose", "doses")
                && scan.tokens.is(i + 2, "will", "may", "can", "do", "are", "is", "should", "could", "cause");
        return advice ? scan.note(i) : NOT_MINE;
    }

    /** {@code skip on Sundays}: the dose is taken on the other days. */
    static int skippedDays(SigPhraseScan scan, int i) {
        // "call us, not on weekends": inside a note only a verb that holds a dose is about the dose.
        boolean verb = scan.mode() != Mode.NOTE || scan.tokens.is(i, "hold", "skip", "omit", "withhold");
        PhraseMatch<Schedule> others = scan.isScheduled() && verb ? scan.conditions.daysWithAnotherDose(i) : null;
        if (others != null) {
            scan.add(others.phrase());                                             // "1 tab daily except 2 on Sundays"
            scan.join(SigPhrase.Link.AND);
            scan.enter(Mode.CONTINUING);
            return others.next();
        }
        PhraseMatch<Schedule> days = scan.hasStarted() && verb ? scan.conditions.skippedDays(i) : null;
        days = days == null && scan.isScheduled() && verb ? scan.conditions.dayOfWeeklyDrug(i) : days;
        if (days == null || scan.conditions.isDenied(i)) {
            return NOT_MINE;
        }
        Schedule often = scan.last(Schedule.class);
        if (isAfterCheck(scan, i)) {
            scan.doubt(SigDoubt.LIMITED_USE, i);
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

    /** {@code rest a day after each dose}: unless the schedule leaves that much time, it is not the real one. */
    static int restBetweenDoses(SigPhraseScan scan, int i) {
        PhraseMatch<SigPhrase.DaysOff> rest = scan.cycles.restBetweenDoses(i);
        if (rest == null) {
            return NOT_MINE;
        }
        Schedule often = scan.last(Schedule.class);
        boolean fits = often != null && often.days() > 1 && rest.phrase().days() * often.times() <= often.days();
        if (!fits) {
            scan.doubt(SigDoubt.DAYS_OFF, i);
        }
        scan.openNote(false, scan.hasStarted());
        return rest.next();
    }

    /**
     * {@code hold if HR < 60}: a safety instruction. The course is supplied as written. {@code Skip the evening dose}
     * leaves out a dose every day and {@code skip on dialysis days} some days of each week, so then it is not.
     */
    static int hold(SigPhraseScan scan, int i) {
        if (!scan.tokens.is(i, "hold", "withhold", "skip", "omit")) {
            return NOT_MINE;
        }
        Schedule often = scan.last(Schedule.class);
        boolean several = often != null && (often.times() > 1 || often.isHourly());
        if (several && scan.conditions.leavesOutPartOfTheDay(i)) {
            scan.doubt(SigDoubt.LIMITED_USE, i);
        } else if (scan.cycles.namesEventDays(i)) {
            scan.doubt(SigDoubt.DAYS_OFF, i);
        }
        return scan.note(i);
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
        scan.doubt(SigDoubt.DOSE_CHANGE, i);
        scan.openNote(false, true);
        return either ? i + 3 : i + 2;
    }

    /** {@code , taper} or {@code , wean as able} after one step: the steps down are not written. */
    private static boolean isTaperToCome(SigPhraseScan scan, int i) {
        int at = scan.tokens.skip(i + 1, "slowly", "gradually", "dose", "down");
        boolean open = scan.tokens.isEnd(at) || scan.tokens.endsSentence(at)
                || scan.tokens.is(at, "as", "off", "per", "over", "after", "when", "if", ",");
        return scan.hasStarted() && scan.tokens.is(i, "taper", "tapering", "wean", "weaning") && open
                && scan.phrases().stream().filter(Dose.class::isInstance).count() == 1;
    }

    /** {@code increase as tolerated}, {@code then increase to 2 tabs daily}. */
    static int change(SigPhraseScan scan, int i) {
        boolean down = scan.tokens.is(i, "go", "step", "drop") && scan.tokens.is(i + 1, "down", "back")
                && scan.tokens.is(i + 2, "to", "by", "in") && scan.hasStarted();
        if (isTaperToCome(scan, i) || down) {
            scan.doubt(SigDoubt.DOSE_CHANGE, i);
            return scan.note(i);
        }
        if (!scan.tokens.in(i, SigVocabulary.CHANGES)) {
            return NOT_MINE;
        }
        ConditionParser.Change change = scan.conditions.change(i, scan.isAfterThen(), scan.hasStarted());
        if (change == ConditionParser.Change.STEP) {
            scan.enter(Mode.DOSING);
            scan.endThen();
            return scan.tokens.skip(i + 1, "to", "dose", "the");
        }
        if (change == ConditionParser.Change.OPEN) {
            scan.doubt(SigDoubt.DOSE_CHANGE, i);
        }
        int less = change == ConditionParser.Change.REMARK ? smallerDoseOnCondition(scan, i) : NOT_MINE;
        return less == NOT_MINE ? scan.note(i) : less;
    }

    /** {@code reduce to 1/2 tab BID if drowsy}: what is written before is the most that is used. */
    private static int smallerDoseOnCondition(SigPhraseScan scan, int i) {
        PhraseMatch<Dose> less = scan.tokens.in(i, ConditionParser.CHANGES_DOWN)
                ? scan.doses.dose(scan.tokens.skip(i + 1, "the", "your", "dose", "dosage", "back", "down", "to", "by"))
                : null;
        if (less == null) {
            return NOT_MINE;
        }
        scan.openNote(false, true);
        return less.next();
    }

    /** {@code with or without food}, {@code regardless of meals}, {@code without food}: not a warning, only when. */
    static int withOrWithoutFood(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean either = tokens.is(i, "with") && tokens.is(i + 1, "or", "and", "/") && tokens.is(i + 2, "without");
        if (!either && !tokens.is(i, "without", "regardless", "irrespective")) {
            return NOT_MINE;
        }
        int at = tokens.skip(either ? i + 3 : i + 1, "of", "any", "regard", "regards", "respect", "to", "for", "the");
        if (!tokens.is(at, "food", "foods", "meal", "meals", "eating", "milk")) {
            return NOT_MINE;
        }
        scan.enter(Mode.REMARK);
        return at + 1;
    }

    /** {@code do not crush}, {@code avoid alcohol}, but {@code do not take on dialysis days} leaves out doses. */
    static int prohibition(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.is(i, "do", "don't", "dont", "never", "avoid", "no", "not", "cannot", "can't", "without")) {
            return NOT_MINE;
        }
        int rest = tokens.skip(i, "do", "don't", "dont", "never", "no", "not", "take", "give", "use", "apply", "it",
                "this", "dose", "doses");
        if (scan.hasStarted() && scan.cycles.isRest(rest)) {
            scan.doubt(SigDoubt.DAYS_OFF, i);
        }
        return scan.note(i);
    }

    /** {@code in pain}, {@code you have pain}, and {@code pain} alone, but not {@code pain persists}. */
    private static boolean isComplaint(SigTokens tokens, int i) {
        int complaint = tokens.skip(i, "in", "you", "have", "having");
        int end = complaint + 1;
        boolean alone = tokens.isEnd(end) || tokens.is(end, ",", "x", "for", ")", ".", "\n");
        return ComplaintWords.contains(tokens.at(complaint).word()) && (complaint > i || alone);
    }

    /** {@code if pain persists}, {@code when you feel dizzy}. */
    static int conditionOpens(SigPhraseScan scan, int i) {
        boolean once = scan.tokens.is(i, "once") && scan.tokens.is(i + 1, "you", "symptoms", "a", "opened")
                && scan.schedules.schedule(i) == null;
        if (!once && !scan.tokens.is(i, "if", "unless", "when", "should", "while")) {
            return NOT_MINE;
        }
        if (scan.tokens.is(i, "if", "when") && isAddedToSchedule(scan, i) && isComplaint(scan.tokens, i + 1)) {
            scan.doubt(SigDoubt.MAY_REPEAT, i);                                    // "1 tab BID and when in pain"
        }
        int step = scan.hasStarted() && scan.tokens.is(i, "if", "when") && scan.tokens.is(i + 1, "tolerated")
                ? scan.tokens.skip(i + 2, ",") : NOT_MINE;
        if (step > 0 && scan.doses.dose(step) != null) {
            scan.enter(Mode.CONTINUING);                                          // "x 4 weeks, if tolerated 2 tabs HS"
            return step;
        }
        if (scan.tokens.is(i, "if", "when") && scan.isAwaitingSchedule()) {
            scan.add(new SigPhrase.OnOccasion());
        }
        scan.openNote(true, false);
        return i + 1;
    }

    /** {@code using the syringe}, {@code in a prefilled pen}, {@code via spacer}: what the dose is given with. */
    static int givenWith(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!scan.hasStarted() || !tokens.is(i, "in", "by", "via", "from", "using", "through", "with")) {
            return NOT_MINE;
        }
        int at = tokens.skip(i + 1, "a", "an", "the", "your", "oral", "dosing", "measuring", "medicine", "same", "new");
        while (tokens.in(at, SigVocabulary.LOOKS)) {
            at++;
        }
        // "1 nebule with a vial of saline"
        boolean content = tokens.is(i, "with")
                && tokens.is(at, "vial", "vials", "ampoule", "ampoules", "tube", "bottle");
        if (!tokens.in(at, SigVocabulary.HOLDERS) || content || tokens.is(at + 1, "of")) {
            return NOT_MINE;
        }
        scan.openRemark();
        return at + 1;
    }

    /** {@code right after meals}, {@code daily, usually at bedtime}: a word that adds nothing to the time after it. */
    static int adverbOfTime(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean side = tokens.is(i - 1, "and", "&", "or", "/", "+", "the", "to", "in")
                || tokens.is(i - 1, ",") && scan.has(Site.class);
        boolean right = tokens.is(i, "right", "just", "shortly", "immediately") && !side
                && tokens.is(i + 1, "before", "after");
        boolean usually = tokens.is(i, "usually", "normally", "typically") && scan.isScheduled()
                && (tokens.is(i + 1, "at", "in", "with", "before", "after")
                || SigVocabulary.DAY_PARTS.containsKey(tokens.at(i + 1).word()));
        return scan.hasStarted() && (right || usually) ? i + 1 : NOT_MINE;
    }

    /** {@code even when well}, {@code even if you feel better}: the drug is taken whatever happens. */
    static int evenThough(SigPhraseScan scan, int i) {
        boolean always = scan.hasStarted() && scan.tokens.is(i, "even")
                && scan.tokens.is(i + 1, "if", "when", "though", "after");
        return always ? scan.note(i) : NOT_MINE;
    }

    /** {@code Take care when driving}, {@code use sunscreen}: a verb of dosing without anything to dose. */
    static int otherInstruction(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean opens = scan.mode() == Mode.OPENING
                || scan.mode() == Mode.CONTINUING && tokens.is(i - 1, ",", "-", ";", "(")
                || isAfterSchedule(scan) && tokens.isWord(i + 1) && !tokens.in(i + 1, SigVocabulary.PREPOSITIONS)
                        && !tokens.in(i + 1, SigVocabulary.REMARKS);
        if (!opens || !scan.hasStarted() || scan.isAfterThen() || !tokens.in(i, SigVocabulary.METHODS)) {
            return NOT_MINE;
        }
        boolean dosing = scan.doses.opensDose(i + 1) || scan.schedules.schedule(i + 1) != null
                || scan.sites.route(i + 1) != null
                || scan.sites.site(i + 1) != null || scan.courses.course(i + 1, false) != null
                || scan.cycles.cycle(i + 1) != null
                || tokens.is(i + 1, "up", "an", "a", "extra", "additional")
                || tokens.is(i + 2, "extra", "additional", "more");
        if (dosing) {
            return NOT_MINE;
        }
        return scan.note(i);
    }

    /**
     * {@code with a 25 mg tab to equal 75 mg}, {@code with metformin 500 mg}, {@code + 37.5 mg cap = 112.5 mg}: another
     * product is taken with this one. Which of the two is prescribed here is checked with the product's strength.
     */
    static int withAnotherProduct(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean with = tokens.is(i, "with", "alongside");
        Dose dose = (with || tokens.is(i, "+", "plus")) && scan.hasOneDose() && !scan.isAfterThen()
                ? scan.last(Dose.class) : null;
        int at = tokens.skip(i + 1, "a", "the", "your", "another");
        boolean named = dose != null && tokens.isNumber(at + 1) && scan.isUnknownWord(at)
                && !SigVocabulary.isNearlyDosing(tokens.at(at).word());
        boolean scheduled = scan.isScheduled();
        DoseSumParser.Sum sum = dose == null ? null : scan.sums.withOther(dose, named ? at + 1 : at, scheduled);
        // "10 mg BID with 10 mg on Mon" is a second dose, and "1 tab + 25 mg" may be one
        boolean second = sum == null || !with && !sum.total() || scan.sites.site(sum.next()) != null
                || !sum.total() && scheduled && scan.schedules.schedule(sum.next()) != null;
        if (second) {
            return NOT_MINE;
        }
        if (sum.dose() == null) {
            scan.doubt(SigDoubt.TWO_DOSES, i);
        } else if (!named || sum.total()) {
            scan.replace(dose, sum.dose());
        }
        ScheduleParser.Period period = sum.total() && scheduled ? scan.schedules.period(sum.next()) : null;
        int name = tokens.skip(sum.next(), "of");                                  // "with 1000 mg acetaminophen"
        boolean behind = !named && !sum.total() && scan.isUnknownWord(name)
                && !SigVocabulary.isNearlyDosing(tokens.at(name).word());
        return period != null ? period.next() : behind ? name + 1 : sum.next();
    }

    /** {@code take with metformin}, {@code on top of your insulin}, {@code with the other 3 tablets}: another drug. */
    static int withAnotherDrug(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean onTop = tokens.is(i, "on") && tokens.is(i + 1, "top") && tokens.is(i + 2, "of");
        boolean withRest = tokens.is(i, "with", "alongside")
                && tokens.is(tokens.skip(i + 1, "the", "your", "all"), "other", "rest");
        boolean besides = scan.isScheduled() && (onTop || withRest);
        if (besides) {
            return scan.note(i);
        }
        if (tokens.is(i, "witnessed", "supervised", "observed")
                        && tokens.is(i + 1, "dose", "doses", "ingestion", "dosing")
                || tokens.is(i, "dose", "ingestion") && tokens.is(i + 1, "witnessed", "supervised", "observed")) {
            return scan.has(Schedule.class) ? scan.note(i) : NOT_MINE;
        }
        int beside = scan.isScheduled() && tokens.is(i, "with", "alongside") ? afterOtherDrug(scan, i + 1) : NOT_MINE;
        if (beside > 0) {
            return beside;
        }
        boolean other = tokens.in(i, SigVocabulary.METHODS) && tokens.is(i + 1, "with", "alongside")
                && !tokens.isEnd(i + 2)
                && !tokens.in(i + 2, SigVocabulary.REMARKS) && !tokens.isNumber(i + 2)
                && !tokens.in(i + 2, WITH_A_MEAL);
        return other ? scan.note(i) : NOT_MINE;
    }

    /**
     * {@code before breakfast and other medications}, {@code before the first food, drink or other medication of the
     * day}, {@code other meds 4 h after}: what else is taken, at another time.
     */
    static int otherIntake(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.skip(i, ",", "/", "and", "&", "or");
        int named = tokens.skip(at, "any", "all", "the", "your", "other");
        boolean other = tokens.is(named - 1, "other") && named > at;
        boolean listed = at > i && isAfterMealTime(tokens, i);
        boolean medicine = other
                && (tokens.in(named, OTHER_MEDICINES) || listed && tokens.is(named, "pills", "tablets"));
        boolean eaten = listed && (tokens.in(named, SigVocabulary.DRINKS)
                || tokens.is(named, "food", "drink", "drinks", "beverages"));
        if (!scan.hasStarted() || !medicine && !eaten) {
            return NOT_MINE;
        }
        scan.enter(Mode.REMARK);
        boolean day = tokens.is(named + 1, "of") && tokens.is(named + 2, "the") && tokens.is(named + 3, "day");
        return day ? named + 4 : named + 1;
    }

    /** Whether {@code before breakfast} or {@code with food} stands right before a position, or a list after it. */
    private static boolean isAfterMealTime(SigTokens tokens, int i) {
        for (int at = i - 1; at >= Math.max(tokens.clauseStart(i), i - LONGEST_LIST_OF_FOOD); at--) {
            if (tokens.is(at, "before", "after", "with", "ac")) {
                return true;
            }
        }
        return false;
    }

    /** {@code with vitamin B6 25 mg}, {@code with metformin 500 mg BID} after the schedule of this drug. */
    private static int afterOtherDrug(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int name = tokens.skip(i, "the", "your", "a");
        boolean vitamin = tokens.is(name, "vitamin", "vit") && tokens.isWord(name + 1) && !tokens.isNumber(name + 1);
        boolean named = vitamin || scan.isUnknownWord(name) && !SigVocabulary.isNearlyDosing(tokens.at(name).word());
        AmountParser.Range amount = named ? scan.amounts.range(vitamin ? name + 2 : name + 1) : null;
        AmountParser.Unit unit = amount == null ? null : scan.amounts.unit(amount.next());
        if (unit == null || !unit.unit().isStrength()) {
            return NOT_MINE;
        }
        PhraseMatch<Schedule> often = scan.schedules.schedule(unit.next());
        return often == null ? unit.next() : often.next();
    }

    /** {@code take an extra dose before exercise}. */
    static int extraDose(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean more = scan.hasStarted() && tokens.isNumber(i) && tokens.is(i + 1, "extra", "additional")
                && scan.amounts.unit(i + 2) != null;
        if (more) {
            scan.doubt(SigDoubt.EXTRA_DOSE, i + 1);
            scan.openNote(false, true);
            return i + 3;
        }
        if (!tokens.in(i, SigVocabulary.METHODS)) {
            return NOT_MINE;
        }
        boolean counted = tokens.is(i + 1, "an") || tokens.isNumber(i + 1);
        int extra = counted ? i + 2 : i + 1;
        if (!tokens.is(extra, "extra", "additional") || !isDoseAfterExtra(scan, extra + 1)) {
            return NOT_MINE;
        }
        AmountParser.Amount amount = scan.amounts.amount(extra + 1);
        if (amount != null && tokens.in(amount.next(), SigVocabulary.OTHER_MEASURES)) {
            return scan.note(i);                                                   // "an extra 2 glasses of water"
        }
        scan.doubt(SigDoubt.EXTRA_DOSE, extra);
        scan.openNote(false, true);
        return i + 2;
    }

    private static boolean isDoseAfterExtra(SigPhraseScan scan, int i) {
        return scan.tokens.isEnd(i)
                || scan.tokens.is(i, "dose", "doses", "if", "when", "as", "for", "prn", "at", ".", ",")
                || scan.amounts.amount(i) != null || scan.amounts.unit(i) != null || scan.schedules.schedule(i) != null;
    }

    /** {@code dissolve under the tongue}, {@code rub gently}: a verb of handling without an amount. */
    static int handling(SigPhraseScan scan, int i) {
        if (scan.hasStarted() && scan.tokens.is(i, "pump") && scan.tokens.is(
                scan.tokens.skip(i + 1, "the", "your"), "tragus", "ear")) {
            return scan.note(i);                                                   // "pump tragus 5 times"
        }
        if (scan.product.is(ProductForm.Trait.PATCH) && scan.has(Schedule.class) && scan.tokens.is(i, "off")
                && scan.tokens.is(i + 1, "at", "in", "overnight")) {
            return scan.note(i);                                              // "1 patch every morning, off at bedtime"
        }
        boolean drinking = scan.tokens.is(i, "drink") && !scan.hasStarted();
        if (!scan.tokens.in(i, HANDLING) || drinking || scan.doses.opensDose(i + 1)) {
            return NOT_MINE;
        }
        if (scan.mode() == Mode.OPENING) {
            scan.openNote(false, true);
        } else {
            scan.enter(Mode.REMARK);
        }
        return i + 1;
    }

    /** {@code 1 strip to test blood glucose TID}: the schedule after it is the schedule of the strips. */
    static int testing(SigPhraseScan scan, int i) {
        if (!scan.tokens.is(i, "check", "test", "monitor", "measure") || !hasStripsAwaitingSchedule(scan, i)) {
            return NOT_MINE;
        }
        int next = i + 1;
        while (scan.tokens.at(next).kind() == SigToken.Kind.MEASUREMENT
                || scan.tokens.is(next, "your", "blood", "glucose", "sugar", "sugars", "bg", "ketones")) {
            next++;
        }
        scan.enter(Mode.REMARK);
        return next;
    }

    private static boolean hasStripsAwaitingSchedule(SigPhraseScan scan, int i) {
        if (!scan.has(Dose.class) || scan.has(Schedule.class)) {
            return false;
        }
        for (int at = scan.tokens.clauseStart(i); at < i; at++) {
            if (isTestSupply(scan.tokens, at)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTestSupply(SigTokens tokens, int i) {
        return tokens.is(i, "strip", "strips", "lancet", "lancets");
    }

    /** {@code see your doctor}, {@code may repeat in 2 hours}, {@code stop}: a new part that opens with advice. */
    static int advice(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean repeat = tokens.is(i, "repeat", "repeated");
        boolean afterCount = scan.last() instanceof Course || scan.last() instanceof SigPhrase.Dispensed;
        // "BID call if worse"
        boolean runOn = isAfterSchedule(scan) && !repeat && !tokens.is(i, "rest", "limit", "space");
        // "#60 repeat x 3"
        boolean opens = scan.isIn(Mode.OPENING, Mode.CONTINUING) || repeat && afterCount || runOn;
        if (!opens || !tokens.in(i, SigVocabulary.ADVICE)) {
            return NOT_MINE;
        }
        boolean may = tokens.is(i, "may", "can");
        int again = may ? i + 1 : i;
        int later = tokens.is(again, "repeat") ? laterDose(scan, again) : NOT_MINE;
        if (later > 0) {
            return later;                                                          // "1 tab in am, may repeat in 6 h"
        }
        boolean stop = tokens.is(i, "stop", "discontinue");
        if (stop) {
            scan.add(new SigPhrase.Stop());
        }
        if (scan.hasStarted() && (isRepeatOfDose(scan, may ? i + 1 : i, may)
                || may && tokens.is(i + 1, "take") && !hasRegularSchedule(scan))) {
            scan.doubt(SigDoubt.MAY_REPEAT, i);
        }
        boolean nothingPrescribed = !may && (scan.hasStarted() || stop) || tokens.is(i, "repeat")
                || may && tokens.is(i + 1, "repeat");
        scan.openNote(false, nothingPrescribed);
        return i + 1;
    }

    /**
     * {@code may repeat in 2 hours}, {@code repeat if needed}: another dose may be taken. {@code repeat x 3} is about
     * refills, and so is {@code may repeat x 3} after a length or a count for the pharmacy; {@code repeat BW} is a
     * test.
     */
    private static boolean isRepeatOfDose(SigPhraseScan scan, int i, boolean may) {
        SigTokens tokens = scan.tokens;
        int next = tokens.skip(i + 1, "the", "this", "same", "dose", "doses", "once", "one", "1", "time");
        boolean ofDose = tokens.is(i, "repeat", "repeated") && (next > i + 1 || tokens.isEnd(next)
                || tokens.at(next).kind() == SigToken.Kind.PUNCTUATION || tokens.isNumber(next)
                || tokens.is(next, "x", "in", "after", "within", "every", "if", "as", "when", "prn", "until", "up"));
        if (!ofDose) {
            return false;
        }
        SigPhrase before = scan.lastBeforeJoint();
        boolean refills = before instanceof Course || before instanceof SigPhrase.Dispensed
                || !may && !(before instanceof SigPhrase.DaysOff) && (tokens.is(i + 1, "x") || tokens.isNumber(i + 1));
        return !refills || scan.notes.isWithinHours(tokens.skip(i + 1, "x", "once", "1", "one", "the", "dose"));
    }

    private static boolean hasRegularSchedule(SigPhraseScan scan) {
        Schedule known = scan.last(Schedule.class);
        return known != null && !known.isOnce() && !scan.has(SigPhrase.AsNeeded.class)
                && !scan.has(SigPhrase.OnCondition.class);
    }

    /**
     * {@code may take an extra tablet if needed}, {@code can use it more often}, {@code may take TID}: more than the
     * dose that is written may be used, and nobody can tell how much.
     */
    static int moreAllowed(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.is(i, "may", "can") || !scan.hasStarted()) {
            return NOT_MINE;
        }
        if (tokens.in(i + 1, ConditionParser.CHANGES_DOWN)) {
            // "may reduce to 1 tab": what is written is the most that is used
            PhraseMatch<Dose> less = scan.doses.dose(tokens.skip(i + 2, "the", "your", "dose", "dosage", "to", "by"));
            scan.openNote(false, true);
            return less == null ? i + 2 : less.next();
        }
        boolean verb = tokens.in(i + 1, SigVocabulary.METHODS) || tokens.is(i + 1, "add", "have", "need", "require");
        int at = tokens.skip(verb ? i + 2 : i + 1, "it", "this", "them", "up", "to");
        int second = tokens.is(at, "a", "an") || tokens.isNumber(at) ? at + 1 : at;
        boolean extra = verb && tokens.is(second, "extra", "additional", "another", "more", "second", "third", "fourth")
                && isDoseAfterExtra(scan, second + 1);
        boolean oftener = tokens.is(at, "more") && tokens.is(at + 1, "often", "frequently");
        boolean twice = tokens.is(i + 1, "double") && tokens.is(tokens.skip(i + 2, "the", "dose", "up"), "if", "when",
                "as", "prn", ".", ",", ")", "x", "for");
        PhraseMatch<Schedule> schedule = verb ? scan.schedules.schedule(at) : null;
        boolean asOften = schedule == null || !isMoreOften(schedule.phrase(), scan.last(Schedule.class));
        boolean added = tokens.is(i + 1, "add") && (scan.doses.dose(second) != null
                || scan.schedules.schedule(second) != null && tokens.is(second + 1, "dose"));
        if (!extra && !oftener && !twice && !added && asOften) {
            PhraseMatch<Dose> less = verb ? smallerDose(scan, at) : null;
            if (less != null) {
                scan.openNote(false, true);
            }
            return less == null ? NOT_MINE : less.next();
        }
        scan.doubt(asOften && !twice ? SigDoubt.EXTRA_DOSE : SigDoubt.DOSE_CHANGE, i + 1);
        scan.openNote(false, true);
        return i + 1;
    }

    /** {@code may go up to 2 tabs daily}, {@code work up to 2 tabs}: a higher dose, not a limit. */
    static int goingUpTo(SigPhraseScan scan, int i) {
        boolean going = scan.hasStarted() && scan.tokens.is(i, "up") && scan.tokens.is(i + 1, "to")
                && scan.tokens.is(i - 1, "go", "going", "work", "working", "move", "step", "bump", "build", "increase",
                        "titrate", "push");
        if (!going) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.DOSE_CHANGE, i);
        scan.openNote(false, true);
        return i + 2;
    }

    private static boolean isMoreOften(Schedule other, Schedule known) {
        return known != null && !known.isOnce() && !other.isOnce()
                && other.times() * (long) known.days() > known.times() * (long) other.days();
    }

    /** {@code may take 1/2 tab if drowsy}: the written dose is the largest that is used. */
    private static PhraseMatch<Dose> smallerDose(SigPhraseScan scan, int i) {
        PhraseMatch<Dose> other = scan.doses.dose(i);
        Dose known = scan.last(Dose.class);
        boolean less = other != null && known != null && known.unit() == other.phrase().unit()
                && known.max().isAbove(other.phrase().max());
        PhraseMatch<Schedule> often = less ? scan.schedules.schedule(other.next()) : null;
        return less && (often == null || !isMoreOften(often.phrase(), scan.last(Schedule.class))) ? other : null;
    }

    /** Whether a schedule, a length or a count for the pharmacy was read last, so that new words may open a remark. */
    private static boolean isAfterSchedule(SigPhraseScan scan) {
        return scan.mode() == Mode.DOSING && (scan.last() instanceof Schedule || scan.last() instanceof Course
                || scan.last() instanceof SigPhrase.Dispensed || scan.last() instanceof SigPhrase.WithMeals);
    }

    /** {@code 30 minutes before breakfast}: when, not how much. */
    static int timing(SigPhraseScan scan, int i) {
        int next = scan.notes.timing(i);
        // "1 tab 8 hours x 7 days" lacks a word that may be "every"; a patch is worn for so many hours.
        boolean bareHours = next > 0 && scan.mode() == Mode.DOSING && scan.tokens.isNumber(i)
                && scan.tokens.in(next - 1, SigVocabulary.HOUR_WORDS)
                && !scan.tokens.is(next, "before", "after", "ac", "pc")
                && !scan.product.is(ProductForm.Trait.PATCH);
        if (next < 0 || bareHours) {
            return NOT_MINE;
        }
        if (scan.notes.isBeforeOneEvent(i) && (scan.last() instanceof Dose || scan.last() instanceof SigPhrase.Route)) {
            scan.add(Schedule.onceForAnEvent());
        } else if (scan.tokens.is(i - 1, "and", "&", "+", "plus") && scan.has(Schedule.class)
                && scan.notes.isBesideAnEvent(i)) {
            scan.doubt(SigDoubt.MAY_REPEAT, i);                                    // "BID and 1 hour before exercise"
        }
        int named = scan.tokens.skip(next, "the", "your", "dose", "of");
        boolean event = scan.tokens.is(next - 1, "before", "after", "to", "each", "any")
                && (isUnknownWord(scan.tokens, named) || scan.tokens.in(named, SigVocabulary.EVENTS));
        if (event || scan.isIn(Mode.OPENING, Mode.CONTINUING)) {
            scan.enter(Mode.REMARK);
        }
        if (event) {
            // "30 minutes before each dose of chemo"
            scan.openRemark();
        }
        return next;
    }

    /**
     * Whether {@code and}, {@code also} or {@code as well as} stands between a schedule and this position, so that one
     * more dose may follow. After {@code or} it is another way to take the same dose, which leaves the use as open.
     *
     * @param scan SigPhraseScan the reader
     * @param i    int position
     * @return boolean {@code true} for the {@code for} in {@code BID and for pain}
     */
    static boolean isAddedToSchedule(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.is(i - 1, "also") ? i - 1 : tokens.is(i - 1, "as") && tokens.is(i - 2, "well")
                && tokens.is(i - 3, "as") ? i - 3 : i;
        boolean or = tokens.is(at - 1, "or") && !scan.has(SigPhrase.AsNeeded.class);
        int joint = or || tokens.is(at - 1, "and", "&", "+", "plus") ? at - 1 : at;
        int end = tokens.is(joint - 1, ",") ? joint - 1 : joint;
        return joint < i && scan.isRightAfterDosing(end) && scan.has(Dose.class)
                && (scan.lastBeforeJoint() instanceof Schedule || scan.lastBeforeJoint() instanceof Course);
    }

    /** {@code BID and after each BM}, {@code BID and before sports}, {@code BID x 7 days, also for pain}. */
    private static boolean isOccasionAdded(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean event = tokens.is(i, "for", "after", "before", "during", "upon", "following")
                || tokens.is(i, "with", "at") && tokens.is(i + 1, "each", "every", "any", "onset");
        int next = tokens.skip(i + 1, "each", "every", "any", "the", "your", "a");
        boolean food = !tokens.is(i, "for") && next == i + 1 && tokens.is(next, "food", "eating", "meals", "meal");
        return event && !food && !tokens.is(next, "that", "this", "which", "completing", "finishing", "use", "using",
                "opening", "x") && !tokens.isNumber(next) && isAddedToSchedule(scan, i);
    }

    private static boolean isUnknownWord(SigTokens tokens, int i) {
        return tokens.isWord(i) && !SigVocabulary.hasMeaning(tokens.at(i).word());
    }

    /**
     * {@code BID x 7 days, stat}, {@code daily starting today}, {@code now take 2 tabs BID}: when a regular dose
     * begins. It adds no dose. {@code 2 tabs BID today, then} is a step of one day.
     */
    static int startsNow(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.is(i, "stat", "now", "immediately", "today", "tonight") || scan.isAfterThen()) {
            return NOT_MINE;
        }
        if (scan.isScheduled()) {
            if (tokens.is(i, "today") && tokens.is(tokens.skip(i + 1, ",", "and"), "then")
                    && !(scan.last() instanceof Course)) {
                scan.add(Course.of(ExactAmount.ONE, 1));
            }
            return i + 1;
        }
        int at = tokens.is(i + 1, ",", ".", ":", "-") ? i + 2 : i + 1;
        at = tokens.in(at, SigVocabulary.METHODS) ? at + 1 : at;
        PhraseMatch<Dose> dose = scan.isAfterJoint() ? scan.doses.dose(at) : null;
        PhraseMatch<Schedule> often = dose == null ? null : scan.schedules.schedule(dose.next());
        return often != null && !often.phrase().isOnce() ? i + 1 : NOT_MINE;
    }

    /**
     * {@code 1 tab now and 1 tab in 12 hours}, {@code 2 tabs today, 1 tab tomorrow}, {@code 1 tab today and tomorrow}:
     * one more dose at a later moment.
     */
    static int laterDose(SigPhraseScan scan, int i) {
        Schedule first = scan.last(Schedule.class);
        if (first != null && first.isMoments() && first.times() == 1) {
            return secondTime(scan, first, i);
        }
        PhraseMatch<Schedule> later = first != null && first.isOnce() ? scan.notes.laterMoment(i) : null;
        if (later == null) {
            return first == null ? NOT_MINE : minutesLater(scan, i);
        }
        if (scan.last() instanceof Dose) {
            scan.add(later.phrase());
        } else if (scan.last() instanceof SigPhrase.Joint) {
            if (scan.phrases().stream().filter(Dose.class::isInstance).count() == 1) {
                scan.add(new SigPhrase.Again());
            } else {
                scan.doubt(SigDoubt.MAY_REPEAT, i);
            }
        }
        scan.enter(Mode.DOSING);
        return later.next();
    }

    /** {@code 1 drop at bedtime and again 5 minutes later}: a second dose that no frequency describes. */
    private static int minutesLater(SigPhraseScan scan, int i) {
        boolean joined = scan.last() instanceof SigPhrase.Joint joint && (scan.tokens.is(i, "again")
                || joint.link() == SigPhrase.Link.AND || joint.link() == SigPhrase.Link.THEN);
        int next = joined ? scan.notes.minutesLater(i) : -1;
        if (next < 0) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.MAY_REPEAT, i);
        return next;
    }

    /** {@code 1 tab in the morning and 6 hours later}, {@code 2 tabs at 8 am and 1 tab 6 hours later}. */
    private static int secondTime(SigPhraseScan scan, Schedule first, int i) {
        boolean joined = scan.last() instanceof SigPhrase.Joint joint && (scan.tokens.is(i, "repeat")
                || joint.link() == SigPhrase.Link.AND || joint.link() == SigPhrase.Link.THEN);
        PhraseMatch<Schedule> second = joined || scan.last() instanceof Dose
                ? scan.notes.hoursLater(i, first.moments().iterator().next()) : null;
        if (second == null) {
            return minutesLater(scan, i);
        }
        if (joined) {
            scan.replace(first, Schedule.rate(2, 1));
        } else {
            scan.add(second.phrase());
        }
        scan.enter(Mode.DOSING);
        return second.next();
    }

    /**
     * {@code (loading dose)}, {@code first dose tonight}, {@code the last one at bedtime}, {@code last at bedtime}:
     * about one of the doses already counted.
     */
    static int namedDose(SigPhraseScan scan, int i) {
        boolean time = scan.isScheduled() && scan.tokens.is(i, "first", "last")
                && scan.tokens.is(i + 1, "at", "in", "with", "before");
        int afterTime = time ? oneTime(scan, i + 1) : NOT_MINE;
        if (afterTime > 0) {
            return afterTime;
        }
        boolean about = scan.hasStarted() || scan.mode() == Mode.OPENING
                && scan.doses.dose(scan.tokens.skip(i + 2, "of", ":", "=", "is")) == null;
        boolean one = scan.tokens.is(i, "first", "last", "next") && scan.tokens.at(i + 1).isWordOne();
        boolean named = about && !scan.tokens.is(i - 1, "for") && (one || scan.tokens.is(i + 1, "dose", "doses")
                && scan.tokens.is(i, "first", "last", "next", "missed", "loading", "initial", "starting",
                        "maintenance", "treatment"));
        if (!named) {
            return NOT_MINE;
        }
        if (scan.tokens.is(i, "first") && leadsToRest(scan, i + 2)) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);                                 // "first dose tonight, then daily"
        }
        scan.openNote(false, false);
        return i + 2;
    }

    /** Whether {@code then} and a dose or schedule follow in the same sentence. */
    private static boolean leadsToRest(SigPhraseScan scan, int i) {
        int at = i;
        while (!scan.tokens.isEnd(at) && !scan.tokens.endsSentence(at)) {
            if (scan.tokens.is(at, "then")) {
                return scan.schedules.schedule(at + 1) != null || scan.doses.opensDose(at + 1);
            }
            at++;
        }
        return false;
    }

    /**
     * {@code once weekly, the day after methotrexate}: which day, for a schedule that is already known.
     * {@code 1 tab BID the day before the injection} is not taken every day, and {@code starting the day before
     * surgery} it is.
     */
    static int dayBesideAnEvent(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.skip(i, "on", "the");
        boolean beside = tokens.is(at, "day", "days", "week", "night", "morning", "evening")
                && tokens.is(at + 1, "after", "before", "following", "prior") && scan.has(Schedule.class);
        // "in the morning and evening after meals", "morning and evening before bed": a time of its own.
        boolean everyDay = tokens.is(at, "night", "morning", "evening")
                && (at == i && scan.isAfterJoint() || SigVocabulary.DAY_PARTS.containsKey(tokens.at(at + 2).word())
                || tokens.is(at + 2, "meal", "meals", "food", "eating", "each", "every"));
        if (!beside || everyDay) {
            return NOT_MINE;
        }
        Schedule often = scan.last(Schedule.class);
        Course length = scan.last(Course.class);
        boolean someDays = tokens.is(at, "day", "days") && often.days() == 1 && !often.isOnce()
                && (length == null || length.days().isAbove(ExactAmount.ONE))
                && !tokens.is(i - 1, "starting", "start", "begin", "beginning", "from", "until", "till", "stop",
                        "last");
        if (someDays) {
            scan.doubt(SigDoubt.DAYS_OFF, i);
        }
        scan.enter(Mode.REMARK);
        scan.openRemark();
        return at + 2;
    }

    /** {@code use test strips daily}, beside a drug: the strips are not the product. */
    static int testStripsBesideDrug(SigPhraseScan scan, int i) {
        boolean beside = scan.hasStarted() && !scan.product.is(ProductForm.Trait.TEST_SUPPLY);
        int next = beside ? afterTestStrips(scan, i) : NOT_MINE;
        if (next > 0) {
            scan.openNote(false, true);
        }
        return next;
    }

    /** The position after {@code 2 blood glucose test strips}, or {@link SigPhraseScan#NOT_MINE}. */
    private static int afterTestStrips(SigPhraseScan scan, int i) {
        AmountParser.Range count = scan.amounts.range(i);
        int at = scan.tokens.skip(count == null ? i : count.next(), "blood", "glucose", "blood glucose", "blood sugar",
                "test", "ketone", "urine");
        return isTestSupply(scan.tokens, at) ? at + 1 : NOT_MINE;
    }

    /** {@code BID with glucose checks 4 times daily}: how often something is measured. */
    static int checksBesideDose(SigPhraseScan scan, int i) {
        int what = scan.tokens.skip(i + 1, "your", "regular", "home", "frequent");
        boolean checks = scan.hasStarted() && scan.tokens.is(i, "with")
                && scan.tokens.at(what).kind() == SigToken.Kind.MEASUREMENT
                && scan.tokens.is(what + 1, "check", "checks", "test", "tests", "testing", "monitoring", "readings",
                        "measurements");
        return checks ? scan.note(i) : NOT_MINE;
    }

    /** {@code ... x 7 days BP daily}, {@code BID, BP check weekly}: monitoring written after the direction. */
    static int monitoring(SigPhraseScan scan, int i) {
        boolean measured = scan.tokens.at(i).kind() == SigToken.Kind.MEASUREMENT
                || scan.tokens.is(i, "blood", "bloodwork", "lab", "labs", "lytes", "ecg", "ekg",
                        "monitoring", "testing");
        if (measured && scan.tokens.is(i - 1, "for") && scan.schedules.schedule(i + 1) == null
                && !scan.tokens.is(i + 1, "check", "checks", "test", "tests", "testing", "monitoring", "readings")) {
            return i + 1;                                                          // "for BP", "for blood clot"
        }
        boolean complete = scan.hasStarted() && !scan.product.is(ProductForm.Trait.TEST_SUPPLY)
                && scan.has(Schedule.class)
                && (scan.isAfterJoint() || scan.has(Course.class));
        return measured && (complete || isAfterSchedule(scan)) ? scan.note(i) : NOT_MINE;
    }

    /**
     * {@code BID x 7 days, daily weights}, {@code with weekly INR}, {@code , weekly blister packs}: how often something
     * is checked or handed out, not how often it is taken.
     */
    static int scheduledCheck(SigPhraseScan scan, int i) {
        boolean after = scan.has(Schedule.class)
                && (scan.isAfterJoint() || scan.isAfterPreposition() || scan.has(Course.class));
        boolean beside = !scan.product.is(ProductForm.Trait.TEST_SUPPLY)
                && (after || !scan.hasStarted() && scan.isAfterJoint());
        PhraseMatch<Schedule> often = beside ? scan.schedules.schedule(i) : null;
        if (often == null) {
            return NOT_MINE;
        }
        boolean packed = scan.tokens.in(often.next(), SigVocabulary.PACKING_WORDS)
                && scan.supplies.dispensed(often.next()) == null;
        boolean checked = scan.tokens.is(often.next(), "pregnancy", "urine", "dressing", "dressings", "visit", "visits",
                "counselling", "counseling", "assessment", "assessments");
        return packed || checked || scan.notes.isMeasured(i) ? scan.note(often.next() - 1) : NOT_MINE;
    }

    /** {@code for pain}, {@code to the scalp}: a preposition opens a remark. */
    static int preposition(SigPhraseScan scan, int i) {
        boolean occasion = namesOccasion(scan, i);
        if (scan.mode() == Mode.OPENING || !occasion && !scan.tokens.in(i, SigVocabulary.PREPOSITIONS)) {
            return NOT_MINE;
        }
        if (isOccasionAdded(scan, i)) {
            scan.doubt(SigDoubt.MAY_REPEAT, i);                                    // "1 tab BID and for pain"
        }
        if (occasion) {
            // "4 tabs at first tingle and 4 tabs 12 hours later": two doses each time it happens
            scan.add(isOnset(scan.tokens, i) && hasLaterDose(scan.tokens, i) ? Schedule.onceForAnEvent()
                    : new SigPhrase.OnOccasion());
        }
        scan.openRemark();
        return i + 1;
    }

    /** {@code after each loose stool}, {@code at onset}, {@code for pain} after a dose that has no schedule. */
    private static boolean namesOccasion(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.is(i, "after", "before", "with", "during", "upon", "at", "for") || !scan.isAwaitingSchedule()) {
            return false;
        }
        int at = tokens.skip(i + 1, "the", "a", "severe", "moderate", "mild", "acute", "breakthrough");
        return isOnset(tokens, i) || tokens.is(at, "each", "every", "any") && tokens.isWord(at + 1)
                || tokens.is(i, "for") && ComplaintWords.contains(tokens.at(at).word());
    }

    /** {@code at onset}, {@code at the first sign of a cold sore}. */
    private static boolean isOnset(SigTokens tokens, int i) {
        int at = tokens.skip(i + 1, "the");
        return tokens.is(at, "onset") || tokens.is(at, "first") && tokens.is(at + 1, "sign", "signs", "symptom",
                "symptoms", "onset", "tingle", "tingling", "itch", "aura");
    }

    /** {@code 12 hours later}, {@code repeat in 12 hours} in the same sentence. */
    private static boolean hasLaterDose(SigTokens tokens, int i) {
        for (int at = i; !tokens.isEnd(at) && !tokens.endsSentence(at); at++) {
            if (tokens.is(at, "later") || tokens.is(at, "repeat", "again") && tokens.is(at + 1, "in", "after")) {
                return true;
            }
        }
        return false;
    }

    // ---- shared

    /**
     * Whether a verb with an amount stands at a position: {@code please take 2 tabs}.
     *
     * @param scan SigPhraseScan the reader
     * @param i    int position
     * @return boolean {@code true} when a dose clearly opens there
     */
    static boolean opensNewDose(SigPhraseScan scan, int i) {
        int verb = scan.tokens.skip(i, "please", "and", "then");
        return scan.tokens.in(verb, SigVocabulary.METHODS) && !scan.tokens.is(verb, "dose")
                && scan.doses.opensDose(verb + 1);
    }
}
