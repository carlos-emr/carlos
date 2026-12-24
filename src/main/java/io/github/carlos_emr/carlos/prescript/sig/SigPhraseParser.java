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

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Turns the tokens of a direction into phrases.
 *
 * <p>The reader goes through the tokens once, from left to right. At each position it asks the rules
 * in the order of the two lists below, one for text that prescribes and one for notes, and the first
 * rule that knows the text reads it. The last rule of each list accepts anything, so every token ends
 * in a phrase, in a remark that says nothing about the amount, or in a {@link SigPhrase.Doubtful}.
 *
 * <p>The order carries meaning. {@code (2 tabs total)} has to be seen as a total before a bracket
 * opens, and {@code max 4 tabs} as a limit before {@code 4 tabs} is a dose.
 *
 * @since 2026-12-22
 */
final class SigPhraseParser {

    /** One rule of the grammar. */
    @FunctionalInterface
    private interface Rule {
        /** Reads the text at a position and answers the position after it, or {@link SigPhraseScan#NOT_MINE}. */
        int read(SigPhraseScan scan, int i);
    }

    /** What says something about a step of its own. A step without one of these was not read. */
    private static final Set<Class<? extends SigPhrase>> SAID_OF_A_STEP = Set.of(Dose.class, Schedule.class,
            Course.class, SigPhrase.StepDown.class, SigPhrase.Stop.class, SigPhrase.Doubtful.class,
            SigPhrase.Cycles.class, SigPhrase.Again.class, SigPhrase.DaysOff.class, SigPhrase.DoseCount.class);

    /** Phase 1: sentence/list boundaries, non-dosing remarks, structural separators, and pharmacy dispense clauses. */
    private static final List<Rule> DIRECTION_BOUNDARIES_AND_REMARKS = List.of(
            SeparatorRules::sentenceEnd, SeparatorRules::listNumber, PharmacyRules::registrationNumber,
            ChangeRules::onAndOff, SeparatorRules::listInRemark, BesideDoseRules::otherIntake,
            BesideDoseRules::withAnotherProduct, RemarkRules::fact, RemarkRules::strengthLabel,
            RemarkRules::sickDayRules, RemarkRules::history, RemarkRules::previousDose, RemarkRules::changedDose,
            RemarkRules::describedDose, RemarkRules::sameTime, RemarkRules::choiceByNeed, RemarkRules::dayOfTreatment,
            EventRules::seriesOfDoses, SeparatorRules::then, PharmacyRules::totalCount, CourseRules::lengthOfAllSteps,
            SeparatorRules::comma, SeparatorRules::beside, SeparatorRules::and, SeparatorRules::countAfterStrength,
            SeparatorRules::dailyTotal, SeparatorRules::sumOfDose, SeparatorRules::openingBracket,
            SeparatorRules::closingBracket, SeparatorRules::slashBetweenDoses, SeparatorRules::straySymbol,
            PharmacyRules::dispensed, PharmacyRules::containersAtTheEnd, PharmacyRules::amountAtTheEnd,
            PharmacyRules::amountOnly, PharmacyRules::packing);

    /** Phase 2: phrases that would otherwise be misread as a dose, schedule, or course length. */
    private static final List<Rule> DIRECTION_DISAMBIGUATING_CLAUSES = List.of(
            CourseRules::cycles, CourseRules::longerCourse, CourseRules::again, CourseRules::daysOff,
            ScheduleRules::meals, OccasionRules::withOrWithoutFood, MixtureRules::diluent, PlaceRules::wornEveryDay,
            ChangeRules::startingDose, ChangeRules::firstDaysOfCourse, PlaceRules::betweenTwoTimes,
            OccasionRules::startingDay, OccasionRules::aside, ChangeRules::conditionOnDose, ScheduleRules::wakingHours,
            CourseRules::cycle, ScheduleRules::limitedUse, ScheduleRules::longestCourse, CourseRules::dosesOf,
            ChangeRules::goingUpTo, ScheduleRules::maximum, SeparatorRules::or, ScheduleRules::wholeDose);

    /** Phase 3: clauses that hold, modify, condition, repeat, or advise around the dose. */
    private static final List<Rule> DIRECTION_MODIFIERS_AND_CONDITIONS = List.of(
            PlaceRules::patchChanged, PlaceRules::onePatch, CourseRules::stepDown, NoteRules::purpose,
            NoteRules::restBetweenDoses, NoteRules::technique, RepeatRules::adviceOnExtraDoses,
            ChangeRules::skippedDays, ChangeRules::nextDose, ChangeRules::hold, ChangeRules::moreOrLess,
            ChangeRules::change, ScheduleRules::asNeeded, NoteRules::prohibition, NoteRules::conditionOpens,
            RepeatRules::extraDose, NoteRules::otherInstruction, BesideDoseRules::withAnotherDrug,
            RepeatRules::moreAllowed, NoteRules::evenThough, BesideDoseRules::givenWith, OccasionRules::adverbOfTime,
            NoteRules::handling);

    /** Phase 4: core dosing phrases (method, step markers, days, events, course length, site/route, schedule, dose). */
    private static final List<Rule> DIRECTION_CORE_DOSING = List.of(
            PlaceRules::method, RepeatRules::numberedUnit, CourseRules::stepNumber, CourseRules::stepName,
            CourseRules::daysOfMonth, CourseRules::firstDay, CourseRules::listedDays, CourseRules::uncountedDays,
            CourseRules::numberedDays, PlaceRules::preparation, BesideDoseRules::testing, CourseRules::lengthToLast,
            CourseRules::lengthToComplete, NoteRules::advice, PlaceRules::nextStepAfter, PlaceRules::takingTurns,
            PlaceRules::alternatingSites, ScheduleRules::countsThroughTheDay, DoseRules::countsAtTimes,
            DoseRules::roughAmount, ScheduleRules::hoursBetween, CourseRules::singleDose, OccasionRules::namedDose,
            OccasionRules::startsNow, RepeatRules::laterDose, EventRules::dosesForAnEvent, OccasionRules::timing,
            EventRules::dayBesideAnEvent, CourseRules::dividedThroughTheDay, CourseRules::dividedDoses,
            NoteRules::lengthOfState, CourseRules::timesOne, CourseRules::countOfDoses, CourseRules::doseCount,
            CourseRules::lengthOfAllDoses, CourseRules::course, PlaceRules::rightEye, BesideDoseRules::scheduledCheck,
            BesideDoseRules::checksBesideDose, ScheduleRules::mealInPartOfDay, ScheduleRules::schedule,
            PlaceRules::placeOfComplaint, PlaceRules::site, PlaceRules::otherSide, PlaceRules::bodyPart,
            PlaceRules::route, BesideDoseRules::testStripsBesideDrug, DoseRules::doseAfterTime,
            DoseRules::countBesideStrength, DoseRules::dose);

    /** Phase 5: trailing product names and leftover numbers, ratios, or scheduling words. */
    private static final List<Rule> DIRECTION_LEFTOVERS = List.of(
            DoseRules::productName, LeftoverRules::leftoverNumber, LeftoverRules::extraWithoutAmount,
            BesideDoseRules::monitoring, LeftoverRules::leftoverRatio, LeftoverRules::leftoverSchedulingWord,
            LeftoverRules::unknownTime);

    private static final List<Rule> IN_A_DIRECTION = concat(
            DIRECTION_BOUNDARIES_AND_REMARKS,
            DIRECTION_DISAMBIGUATING_CLAUSES,
            DIRECTION_MODIFIERS_AND_CONDITIONS,
            DIRECTION_CORE_DOSING,
            DIRECTION_LEFTOVERS);

    /** These pass over a word without reading it. {@link PassedText} looks at it again. */
    private static final List<Rule> PASSED_IN_A_DIRECTION = List.of(OccasionRules::preposition,
            LeftoverRules::linkingWord, LeftoverRules::anyOtherWord);

    /** Note phase 1: sentence boundaries, embedded doses/changes/sites inside notes, and separators. */
    private static final List<Rule> NOTE_BOUNDARIES_AND_EMBEDDED = List.of(
            SeparatorRules::sentenceEnd, RemarkRules::strengthLabel, CourseRules::stepNumber,
            RemarkRules::previousDose, NoteRules::doseAfterCondition, NoteRules::doseInsideNote,
            NoteRules::changeInsideNote, RepeatRules::repeatInsideNote, RemarkRules::changedDose,
            RemarkRules::dayOfTreatment, NoteRules::excludedSite, NoteRules::lateSite, ChangeRules::skippedDays,
            PharmacyRules::registrationNumber, ChangeRules::onAndOff, SeparatorRules::then, PharmacyRules::totalCount,
            SeparatorRules::comma, SeparatorRules::and, SeparatorRules::countAfterStrength,
            SeparatorRules::openingBracket, SeparatorRules::closingBracket, SeparatorRules::slashBetweenDoses,
            SeparatorRules::straySymbol);

    /** Note phase 2: pharmacy counts, cycles, course limits, and maximum clauses inside notes. */
    private static final List<Rule> NOTE_PHARMACY_AND_LIMITS = List.of(
            PharmacyRules::dispensed, PharmacyRules::amountAtTheEnd, PharmacyRules::amountOnly,
            PharmacyRules::packing, CourseRules::cycles, CourseRules::longerCourse, CourseRules::again,
            CourseRules::cycle, ScheduleRules::limitedUse, ScheduleRules::longestCourse, ChangeRules::goingUpTo,
            ScheduleRules::maximum, SeparatorRules::or);

    /** Note phase 3: lengths and dosing phrases that resume after a note clause. */
    private static final List<Rule> NOTE_POST_RESUMPTION = List.of(
            NoteRules::lengthOfState, NoteRules::lateLength, NoteRules::lengthInCondition,
            NoteRules::instructionAfterNote, NoteRules::doseAfterNote, RepeatRules::numberedUnit,
            NoteRules::firstDoseAfterNote, NoteRules::scheduleAfterName);

    private static final List<Rule> IN_A_NOTE = concat(
            NOTE_BOUNDARIES_AND_EMBEDDED,
            NOTE_PHARMACY_AND_LIMITS,
            NOTE_POST_RESUMPTION);
    private static final List<Rule> PASSED_IN_A_NOTE = List.of(NoteRules::restOfNote);

    @SafeVarargs
    private static List<Rule> concat(List<Rule>... phases) {
        return Stream.of(phases).flatMap(List::stream).toList();
    }

    /** Words after {@code then} that refer to a dose without stating it: {@code then as before}. */
    private static final String[] REFERS_TO_A_DOSE = {"directed", "discussed", "before", "usual", "needed",
            "instructed", "tolerated", "advised", "prescribed", "previously", "normal", "regular", "same", "continue",
            "maintenance", "resume", "schedule", "protocol", "taper", "tapering", "wean", "weaning", "ongoing",
            "indefinitely", "lifelong"};

    /** Words after {@code then} that end the treatment or name what comes after it. */
    private static final String[] ENDS_TREATMENT = {"done", "finished", "off", "nothing", "none", "no", "end", "ends",
            "over", "if", "when", "unless", "until", "surgery", "bloodwork", "bloods", "labs", "lipid", "lipids",
            "panel", "x-ray", "ultrasound", "imaging", "echo", "ecg", "ekg", "ct", "mri", "scan", "scope",
            "colonoscopy", "endoscopy", "come", "return", "reassess", "assess", "reevaluate", "evaluate", "recheck",
            "check", "review", "visit", "book", "follow", "followup", "follow-up", "appointment", "rtc"};

    private SigPhraseParser() {
    }

    /**
     * Phrases read from a direction together with any dosing or numeric fragments set aside by {@link PassedText}.
     *
     * @param phrases List of SigPhrase in written order
     * @param skipped List of String passed fragments containing dosing or numeric words
     */
    record Result(List<SigPhrase> phrases, List<String> skipped) {
    }

    /**
     * Reads the phrases of a direction.
     *
     * @param tokens  SigTokens the direction
     * @param product ProductForm the product's form
     * @return List of SigPhrase in written order
     */
    static List<SigPhrase> parse(SigTokens tokens, ProductForm product) {
        return parseWithSkipped(tokens, product).phrases();
    }

    /**
     * Reads the phrases and skipped dosing fragments of a direction.
     *
     * @param tokens  SigTokens the direction
     * @param product ProductForm the product's form
     * @return Result phrases and filtered skipped fragments
     */
    static Result parseWithSkipped(SigTokens tokens, ProductForm product) {
        SigPhraseScan scan = new SigPhraseScan(tokens, product);
        PassedText passed = new PassedText(scan);
        PhraseBorders borders = new PhraseBorders(scan);
        int i = 0;
        int started = tokens.size();
        while (!tokens.isEnd(i)) {
            scan.moveTo(i);
            started = scan.hasStarted() ? Math.min(started, i) : started;
            int known = scan.phrases().size();
            boolean inNote = scan.mode() == Mode.NOTE;
            int next = readAt(scan, i, passed);
            borders.check(i, next, inNote, known);
            i = next;
        }
        int last = tokens.size() - 1;
        if (tokens.is(last, "then", "and", "or")) {
            scan.doubt(tokens.is(last, "then") ? SigDoubt.UNREAD_STEP : SigDoubt.UNFINISHED, last);
        }
        if (tokens.text().contains("...") || tokens.text().indexOf('\u2026') >= 0) {
            scan.doubt(SigDoubt.UNFINISHED, Math.max(0, last));
        }
        addUnreadSteps(scan);
        passed.settle();
        passed.settleFront(started);
        if (tokens.isFrench()) {
            addUnknownWord(scan, started);
        }
        return new Result(scan.phrases(), passed.skipped());
    }

    private static int readAt(SigPhraseScan scan, int i, PassedText passed) {
        boolean note = scan.mode() == Mode.NOTE;
        boolean scheduled = scan.isScheduled();
        int read = scan.phrases().size();
        for (Rule rule : note ? IN_A_NOTE : IN_A_DIRECTION) {
            int next = rule.read(scan, i);
            if (next != SigPhraseScan.NOT_MINE) {
                if (scheduled && scan.phrases().size() > read && scan.last() instanceof Schedule days
                        && days.isDayPattern() && days.days() == 7) {
                    passed.narrow(i);
                }
                boolean opened = !note && scan.mode() == Mode.NOTE || scan.tokens.is(i, "(") && next > i + 1;
                if (opened && scan.phrases().size() == read) {
                    passed.open(i, next);                                          // "double during illness", "(tapering)"
                } else if (scan.phrases().size() > read && scan.last() instanceof SigPhrase.Doubtful) {
                    passed.doubted(i);
                }
                return next;
            }
        }
        for (Rule rule : note ? PASSED_IN_A_NOTE : PASSED_IN_A_DIRECTION) {
            int next = rule.read(scan, i);
            if (next != SigPhraseScan.NOT_MINE) {
                passed.pass(i, next);
                return next;
            }
        }
        throw new IllegalStateException("No rule for a token of kind " + scan.tokens.at(i).kind());
    }

    // ---- what was not read

    /**
     * {@code 1 co die x 30 jours, augmenter selon tol\u00e9rance}: only part of the French vocabulary is known, so in a
     * French direction a word without a meaning is never taken for a remark. In front of the first dose it is the name
     * of the drug, unless it is known to be about the dose, as in {@code commencer par 1 co die}.
     */
    private static void addUnknownWord(SigPhraseScan scan, int started) {
        for (int i = 0; !scan.tokens.isEnd(i); i++) {
            String word = scan.tokens.at(i).word();
            boolean translated = !word.equals(SigText.lowerLetters(scan.tokens.at(i).text()));
            if (scan.tokens.isWord(i) && !translated && (i >= started || FrenchWords.isDosing(word))
                    && scan.isUnknownWord(i) && !ComplaintWords.contains(word)) {
                scan.doubt(SigDoubt.UNKNOWN_WORD, i);
                return;
            }
        }
    }

    /** {@code 2 tabs daily x 1 week then as before}: a step that mentions dosing and gave no phrase. */
    private static void addUnreadSteps(SigPhraseScan scan) {
        if (!scan.hasStarted()) {
            return;
        }
        List<int[]> steps = scan.steps();
        List<SigPhrase> phrases = scan.phrases();
        int size = phrases.size();
        for (int s = 0; s < steps.size(); s++) {
            int end = s + 1 < steps.size() ? steps.get(s + 1)[1] : size;
            int start = scan.tokens.skip(steps.get(s)[0] + 1, ",", ":");
            boolean refers = scan.tokens.is(start, "as") && scan.tokens.is(start + 1, REFERS_TO_A_DOSE);
            boolean read = phrases.subList(steps.get(s)[1], end).stream()
                    .anyMatch(phrase -> SAID_OF_A_STEP.contains(phrase.getClass())
                            && !(refers && phrase instanceof Course));
            if (!read && mentionsDosing(scan, steps.get(s)[0])) {
                scan.doubt(SigDoubt.UNREAD_STEP, steps.get(s)[0]);
            }
        }
    }

    /** {@code then switch to Tylenol}: the treatment with this drug ends. With a number it may be this drug. */
    private static boolean isAnotherDrug(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int name = tokens.skip(i + 2, "to", "regular", "plain");
        boolean named = tokens.is(i, "switch", "change", "switched", "changed") && tokens.is(i + 1, "to", "over")
                && scan.isUnknownWord(name) && !SigVocabulary.isNearlyDosing(tokens.at(name).word());
        for (int at = name; named && !tokens.isEnd(at) && !tokens.endsSentence(at); at++) {
            if (tokens.isNumber(at) || tokens.is(at, REFERS_TO_A_DOSE)) {
                return false;
            }
        }
        return named;
    }

    /** Whether the words after {@code then} say something about a dose that was not read: {@code then slow wean}. */
    private static boolean mentionsDosing(SigPhraseScan scan, int then) {
        SigTokens tokens = scan.tokens;
        int start = tokens.skip(then + 1, ",", ":");
        if (tokens.in(start, SigVocabulary.ADVICE) || tokens.in(start, SigVocabulary.TECHNIQUES)
                || tokens.at(start).kind() == SigToken.Kind.MEASUREMENT || isAnotherDrug(scan, start)) {
            return ChangeRules.goesOnAt(scan, start) > 0;                          // "then stay on 1 tab daily"
        }
        // "1 ring x 21 days, out 7 days, then insert a new ring"
        int next = tokens.skip(start, "insert", "apply", "put", "start", "use", "in", "on", "a", "the");
        if (tokens.is(next, "new") && tokens.is(next + 1, "ring", "patch", "pack", "package")) {
            return false;
        }
        // "then re-evaluate"
        int verb = tokens.is(start, "re") && tokens.is(start + 1, "-") ? start + 2 : start;
        if (scan.isUnknownWord(start) && !tokens.is(verb, ENDS_TREATMENT)) {
            return true;                                                           // "then ibuprofen", "then slow wean"
        }
        for (int i = start; !tokens.isEnd(i) && !tokens.endsSentence(i) && !tokens.is(i, "then"); i++) {
            if (tokens.is(i, REFERS_TO_A_DOSE) || scan.amounts.unit(i) != null || scan.schedules.schedule(i) != null
                    || scan.doses.asNeeded(i) > 0) {
                return true;
            }
        }
        return false;
    }
}
