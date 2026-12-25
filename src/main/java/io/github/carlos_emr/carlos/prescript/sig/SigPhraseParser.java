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

import io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.Entry;
import io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.Phase;
import io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.Rule;
import io.github.carlos_emr.carlos.prescript.sig.ScanState.Mode;
import io.github.carlos_emr.carlos.prescript.sig.SigToken.Kind;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.any;
import static io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.on;

/**
 * Turns the tokens of a direction into phrases.
 *
 * <p>The reader goes through the tokens once, from left to right. At each position it dispatches
 * through two precomputed {@link PhraseRuleTable}s—one for text that prescribes and one for
 * notes—preserving the exact grammar precedence across named {@link Phase}s while skipping rules
 * whose token-kind guard cannot match the current token. The last rule of each fallback list
 * accepts anything, so every token ends in a phrase, in a remark that says nothing about the
 * amount, or in a {@link SigPhrase.Doubtful}.
 *
 * <p>The order carries meaning. {@code (2 tabs total)} has to be seen as a total before a bracket
 * opens, and {@code max 4 tabs} as a limit before {@code 4 tabs} is a dose.
 *
 * @since 2026-12-22
 */
final class SigPhraseParser {

    /** What says something about a step of its own. A step without one of these was not read. */
    private static final Set<Class<? extends SigPhrase>> SAID_OF_A_STEP = Set.of(Dose.class, Schedule.class,
            Course.class, SigPhrase.StepDown.class, SigPhrase.Stop.class, SigPhrase.Doubtful.class,
            SigPhrase.Cycles.class, SigPhrase.Again.class, SigPhrase.DaysOff.class, SigPhrase.DoseCount.class);

    /** Phase 1: sentence/list boundaries, non-dosing remarks, structural separators, and pharmacy dispense clauses. */
    private static final List<Entry> DIRECTION_BOUNDARIES_AND_REMARKS = List.of(
            on("SeparatorRules.sentenceEnd", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    SeparatorRules::sentenceEnd, Kind.PUNCTUATION, Kind.LINE_BREAK),
            on("SeparatorRules.listNumber", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    SeparatorRules::listNumber, Kind.NUMBER),
            any("PharmacyRules.registrationNumber", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    PharmacyRules::registrationNumber),
            any("ChangeRules.onAndOff", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    ChangeRules::onAndOff),
            on("SeparatorRules.listInRemark", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    SeparatorRules::listInRemark, Kind.WORD, Kind.PUNCTUATION),
            any("BesideDoseRules.otherIntake", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    BesideDoseRules::otherIntake),
            any("BesideDoseRules.withAnotherProduct", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    BesideDoseRules::withAnotherProduct),
            any("RemarkRules.fact", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, RemarkRules::fact),
            any("RemarkRules.strengthLabel", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, RemarkRules::strengthLabel),
            any("RemarkRules.sickDayRules", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, RemarkRules::sickDayRules),
            any("RemarkRules.history", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, RemarkRules::history),
            any("RemarkRules.previousDose", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, RemarkRules::previousDose),
            any("RemarkRules.changedDose", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, RemarkRules::changedDose),
            any("RemarkRules.describedDose", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, RemarkRules::describedDose),
            any("RemarkRules.sameTime", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, RemarkRules::sameTime),
            any("RemarkRules.choiceByNeed", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, RemarkRules::choiceByNeed),
            any("RemarkRules.dayOfTreatment", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, RemarkRules::dayOfTreatment),
            any("EventRules.seriesOfDoses", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, EventRules::seriesOfDoses),
            on("SeparatorRules.then", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, SeparatorRules::then, Kind.WORD),
            any("PharmacyRules.totalCount", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, PharmacyRules::totalCount),
            any("CourseRules.lengthOfAllSteps", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, CourseRules::lengthOfAllSteps),
            on("SeparatorRules.comma", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, SeparatorRules::comma, Kind.PUNCTUATION),
            on("SeparatorRules.beside", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, SeparatorRules::beside, Kind.WORD),
            on("SeparatorRules.and", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    SeparatorRules::and, Kind.WORD, Kind.PUNCTUATION),
            on("SeparatorRules.countAfterStrength", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    SeparatorRules::countAfterStrength, Kind.PUNCTUATION),
            on("SeparatorRules.dailyTotal", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    SeparatorRules::dailyTotal, Kind.PUNCTUATION, Kind.COMPARISON),
            on("SeparatorRules.sumOfDose", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    SeparatorRules::sumOfDose, Kind.PUNCTUATION, Kind.COMPARISON, Kind.WORD),
            on("SeparatorRules.openingBracket", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    SeparatorRules::openingBracket, Kind.PUNCTUATION),
            on("SeparatorRules.closingBracket", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    SeparatorRules::closingBracket, Kind.PUNCTUATION),
            on("SeparatorRules.slashBetweenDoses", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    SeparatorRules::slashBetweenDoses, Kind.PUNCTUATION),
            on("SeparatorRules.straySymbol", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    SeparatorRules::straySymbol, Kind.PUNCTUATION, Kind.COMPARISON),
            any("PharmacyRules.dispensed", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, PharmacyRules::dispensed),
            any("PharmacyRules.containersAtTheEnd", Phase.DIRECTION_BOUNDARIES_AND_REMARKS,
                    PharmacyRules::containersAtTheEnd),
            any("PharmacyRules.amountAtTheEnd", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, PharmacyRules::amountAtTheEnd),
            any("PharmacyRules.amountOnly", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, PharmacyRules::amountOnly),
            any("PharmacyRules.packing", Phase.DIRECTION_BOUNDARIES_AND_REMARKS, PharmacyRules::packing));

    /** Phase 2: phrases that would otherwise be misread as a dose, schedule, or course length. */
    private static final List<Entry> DIRECTION_DISAMBIGUATING_CLAUSES = List.of(
            any("CourseRules.cycles", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, CourseRules::cycles),
            any("CourseRules.longerCourse", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, CourseRules::longerCourse),
            any("CourseRules.again", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, CourseRules::again),
            any("CourseRules.daysOff", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, CourseRules::daysOff),
            any("ScheduleRules.meals", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, ScheduleRules::meals),
            any("OccasionRules.withOrWithoutFood", Phase.DIRECTION_DISAMBIGUATING_CLAUSES,
                    OccasionRules::withOrWithoutFood),
            any("MixtureRules.diluent", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, MixtureRules::diluent),
            any("PlaceRules.wornEveryDay", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, PlaceRules::wornEveryDay),
            any("ChangeRules.startingDose", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, ChangeRules::startingDose),
            any("ChangeRules.firstDaysOfCourse", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, ChangeRules::firstDaysOfCourse),
            any("PlaceRules.betweenTwoTimes", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, PlaceRules::betweenTwoTimes),
            any("OccasionRules.startingDay", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, OccasionRules::startingDay),
            any("OccasionRules.aside", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, OccasionRules::aside),
            any("ChangeRules.conditionOnDose", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, ChangeRules::conditionOnDose),
            any("ScheduleRules.wakingHours", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, ScheduleRules::wakingHours),
            any("CourseRules.cycle", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, CourseRules::cycle),
            any("ScheduleRules.limitedUse", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, ScheduleRules::limitedUse),
            any("ScheduleRules.longestCourse", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, ScheduleRules::longestCourse),
            any("CourseRules.dosesOf", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, CourseRules::dosesOf),
            any("ChangeRules.goingUpTo", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, ChangeRules::goingUpTo),
            any("ScheduleRules.maximum", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, ScheduleRules::maximum),
            on("SeparatorRules.or", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, SeparatorRules::or, Kind.WORD),
            any("ScheduleRules.wholeDose", Phase.DIRECTION_DISAMBIGUATING_CLAUSES, ScheduleRules::wholeDose));

    /** Phase 3: clauses that hold, modify, condition, repeat, or advise around the dose. */
    private static final List<Entry> DIRECTION_MODIFIERS_AND_CONDITIONS = List.of(
            any("PlaceRules.patchChanged", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, PlaceRules::patchChanged),
            any("PlaceRules.onePatch", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, PlaceRules::onePatch),
            any("CourseRules.stepDown", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, CourseRules::stepDown),
            any("NoteRules.purpose", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, NoteRules::purpose),
            any("NoteRules.restBetweenDoses", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, NoteRules::restBetweenDoses),
            any("NoteRules.technique", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, NoteRules::technique),
            any("RepeatRules.adviceOnExtraDoses", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS,
                    RepeatRules::adviceOnExtraDoses),
            any("ChangeRules.skippedDays", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, ChangeRules::skippedDays),
            any("ChangeRules.nextDose", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, ChangeRules::nextDose),
            any("ChangeRules.hold", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, ChangeRules::hold),
            any("ChangeRules.moreOrLess", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, ChangeRules::moreOrLess),
            any("ChangeRules.change", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, ChangeRules::change),
            any("ScheduleRules.asNeeded", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, ScheduleRules::asNeeded),
            any("NoteRules.prohibition", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, NoteRules::prohibition),
            any("NoteRules.conditionOpens", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, NoteRules::conditionOpens),
            any("RepeatRules.extraDose", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, RepeatRules::extraDose),
            any("NoteRules.otherInstruction", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, NoteRules::otherInstruction),
            any("BesideDoseRules.withAnotherDrug", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS,
                    BesideDoseRules::withAnotherDrug),
            any("RepeatRules.moreAllowed", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, RepeatRules::moreAllowed),
            any("NoteRules.evenThough", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, NoteRules::evenThough),
            any("BesideDoseRules.givenWith", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, BesideDoseRules::givenWith),
            any("OccasionRules.adverbOfTime", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, OccasionRules::adverbOfTime),
            any("NoteRules.handling", Phase.DIRECTION_MODIFIERS_AND_CONDITIONS, NoteRules::handling));

    /** Phase 4: core dosing phrases (method, step markers, days, events, course length, site/route, schedule, dose). */
    private static final List<Entry> DIRECTION_CORE_DOSING = List.of(
            any("PlaceRules.method", Phase.DIRECTION_CORE_DOSING, PlaceRules::method),
            any("RepeatRules.numberedUnit", Phase.DIRECTION_CORE_DOSING, RepeatRules::numberedUnit),
            any("CourseRules.stepNumber", Phase.DIRECTION_CORE_DOSING, CourseRules::stepNumber),
            any("CourseRules.stepName", Phase.DIRECTION_CORE_DOSING, CourseRules::stepName),
            any("CourseRules.daysOfMonth", Phase.DIRECTION_CORE_DOSING, CourseRules::daysOfMonth),
            any("CourseRules.firstDay", Phase.DIRECTION_CORE_DOSING, CourseRules::firstDay),
            any("CourseRules.listedDays", Phase.DIRECTION_CORE_DOSING, CourseRules::listedDays),
            any("CourseRules.uncountedDays", Phase.DIRECTION_CORE_DOSING, CourseRules::uncountedDays),
            any("CourseRules.numberedDays", Phase.DIRECTION_CORE_DOSING, CourseRules::numberedDays),
            any("PlaceRules.preparation", Phase.DIRECTION_CORE_DOSING, PlaceRules::preparation),
            any("BesideDoseRules.testing", Phase.DIRECTION_CORE_DOSING, BesideDoseRules::testing),
            any("CourseRules.lengthToLast", Phase.DIRECTION_CORE_DOSING, CourseRules::lengthToLast),
            any("CourseRules.lengthToComplete", Phase.DIRECTION_CORE_DOSING, CourseRules::lengthToComplete),
            any("NoteRules.advice", Phase.DIRECTION_CORE_DOSING, NoteRules::advice),
            any("PlaceRules.nextStepAfter", Phase.DIRECTION_CORE_DOSING, PlaceRules::nextStepAfter),
            any("PlaceRules.takingTurns", Phase.DIRECTION_CORE_DOSING, PlaceRules::takingTurns),
            any("PlaceRules.alternatingSites", Phase.DIRECTION_CORE_DOSING, PlaceRules::alternatingSites),
            any("ScheduleRules.countsThroughTheDay", Phase.DIRECTION_CORE_DOSING, ScheduleRules::countsThroughTheDay),
            any("DoseRules.countsAtTimes", Phase.DIRECTION_CORE_DOSING, DoseRules::countsAtTimes),
            any("DoseRules.roughAmount", Phase.DIRECTION_CORE_DOSING, DoseRules::roughAmount),
            any("ScheduleRules.hoursBetween", Phase.DIRECTION_CORE_DOSING, ScheduleRules::hoursBetween),
            any("CourseRules.singleDose", Phase.DIRECTION_CORE_DOSING, CourseRules::singleDose),
            any("OccasionRules.namedDose", Phase.DIRECTION_CORE_DOSING, OccasionRules::namedDose),
            any("OccasionRules.startsNow", Phase.DIRECTION_CORE_DOSING, OccasionRules::startsNow),
            any("RepeatRules.laterDose", Phase.DIRECTION_CORE_DOSING, RepeatRules::laterDose),
            any("EventRules.dosesForAnEvent", Phase.DIRECTION_CORE_DOSING, EventRules::dosesForAnEvent),
            any("OccasionRules.timing", Phase.DIRECTION_CORE_DOSING, OccasionRules::timing),
            any("EventRules.dayBesideAnEvent", Phase.DIRECTION_CORE_DOSING, EventRules::dayBesideAnEvent),
            any("CourseRules.dividedThroughTheDay", Phase.DIRECTION_CORE_DOSING, CourseRules::dividedThroughTheDay),
            any("CourseRules.dividedDoses", Phase.DIRECTION_CORE_DOSING, CourseRules::dividedDoses),
            any("NoteRules.lengthOfState", Phase.DIRECTION_CORE_DOSING, NoteRules::lengthOfState),
            any("CourseRules.timesOne", Phase.DIRECTION_CORE_DOSING, CourseRules::timesOne),
            any("CourseRules.countOfDoses", Phase.DIRECTION_CORE_DOSING, CourseRules::countOfDoses),
            any("CourseRules.doseCount", Phase.DIRECTION_CORE_DOSING, CourseRules::doseCount),
            any("CourseRules.lengthOfAllDoses", Phase.DIRECTION_CORE_DOSING, CourseRules::lengthOfAllDoses),
            any("CourseRules.course", Phase.DIRECTION_CORE_DOSING, CourseRules::course),
            any("PlaceRules.rightEye", Phase.DIRECTION_CORE_DOSING, PlaceRules::rightEye),
            any("BesideDoseRules.scheduledCheck", Phase.DIRECTION_CORE_DOSING, BesideDoseRules::scheduledCheck),
            any("BesideDoseRules.checksBesideDose", Phase.DIRECTION_CORE_DOSING, BesideDoseRules::checksBesideDose),
            any("ScheduleRules.mealInPartOfDay", Phase.DIRECTION_CORE_DOSING, ScheduleRules::mealInPartOfDay),
            any("ScheduleRules.schedule", Phase.DIRECTION_CORE_DOSING, ScheduleRules::schedule),
            any("PlaceRules.placeOfComplaint", Phase.DIRECTION_CORE_DOSING, PlaceRules::placeOfComplaint),
            any("PlaceRules.site", Phase.DIRECTION_CORE_DOSING, PlaceRules::site),
            any("PlaceRules.otherSide", Phase.DIRECTION_CORE_DOSING, PlaceRules::otherSide),
            any("PlaceRules.bodyPart", Phase.DIRECTION_CORE_DOSING, PlaceRules::bodyPart),
            any("PlaceRules.route", Phase.DIRECTION_CORE_DOSING, PlaceRules::route),
            any("BesideDoseRules.testStripsBesideDrug", Phase.DIRECTION_CORE_DOSING,
                    BesideDoseRules::testStripsBesideDrug),
            any("DoseRules.doseAfterTime", Phase.DIRECTION_CORE_DOSING, DoseRules::doseAfterTime),
            any("DoseRules.countBesideStrength", Phase.DIRECTION_CORE_DOSING, DoseRules::countBesideStrength),
            any("DoseRules.dose", Phase.DIRECTION_CORE_DOSING, DoseRules::dose));

    /** Phase 5: trailing product names and leftover numbers, ratios, or scheduling words. */
    private static final List<Entry> DIRECTION_LEFTOVERS = List.of(
            any("DoseRules.productName", Phase.DIRECTION_LEFTOVERS, DoseRules::productName),
            on("LeftoverRules.leftoverNumber", Phase.DIRECTION_LEFTOVERS,
                    LeftoverRules::leftoverNumber, Kind.NUMBER, Kind.RATIO, Kind.UNREADABLE_NUMBER, Kind.CLOCK_TIME),
            on("LeftoverRules.extraWithoutAmount", Phase.DIRECTION_LEFTOVERS,
                    LeftoverRules::extraWithoutAmount, Kind.WORD),
            any("BesideDoseRules.monitoring", Phase.DIRECTION_LEFTOVERS, BesideDoseRules::monitoring),
            on("LeftoverRules.leftoverRatio", Phase.DIRECTION_LEFTOVERS, LeftoverRules::leftoverRatio, Kind.WORD),
            on("LeftoverRules.leftoverSchedulingWord", Phase.DIRECTION_LEFTOVERS,
                    LeftoverRules::leftoverSchedulingWord, Kind.WORD),
            on("LeftoverRules.unknownTime", Phase.DIRECTION_LEFTOVERS,
                    LeftoverRules::unknownTime, Kind.WORD, Kind.MEASUREMENT));

    private static final PhraseRuleTable IN_A_DIRECTION = new PhraseRuleTable(concat(
            DIRECTION_BOUNDARIES_AND_REMARKS,
            DIRECTION_DISAMBIGUATING_CLAUSES,
            DIRECTION_MODIFIERS_AND_CONDITIONS,
            DIRECTION_CORE_DOSING,
            DIRECTION_LEFTOVERS));

    /** These pass over a word without reading it. {@link PassedText} looks at it again. */
    private static final List<Rule> PASSED_IN_A_DIRECTION = List.of(OccasionRules::preposition,
            LeftoverRules::linkingWord, LeftoverRules::anyOtherWord);

    /** Note phase 1: sentence boundaries, embedded doses/changes/sites inside notes, and separators. */
    private static final List<Entry> NOTE_BOUNDARIES_AND_EMBEDDED = List.of(
            on("SeparatorRules.sentenceEnd", Phase.NOTE_BOUNDARIES_AND_EMBEDDED,
                    SeparatorRules::sentenceEnd, Kind.PUNCTUATION, Kind.LINE_BREAK),
            any("RemarkRules.strengthLabel", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, RemarkRules::strengthLabel),
            any("CourseRules.stepNumber", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, CourseRules::stepNumber),
            any("RemarkRules.previousDose", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, RemarkRules::previousDose),
            any("NoteRules.doseAfterCondition", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, NoteRules::doseAfterCondition),
            any("NoteRules.doseInsideNote", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, NoteRules::doseInsideNote),
            any("NoteRules.changeInsideNote", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, NoteRules::changeInsideNote),
            any("RepeatRules.repeatInsideNote", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, RepeatRules::repeatInsideNote),
            any("RemarkRules.changedDose", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, RemarkRules::changedDose),
            any("RemarkRules.dayOfTreatment", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, RemarkRules::dayOfTreatment),
            any("NoteRules.excludedSite", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, NoteRules::excludedSite),
            any("NoteRules.lateSite", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, NoteRules::lateSite),
            any("ChangeRules.skippedDays", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, ChangeRules::skippedDays),
            any("PharmacyRules.registrationNumber", Phase.NOTE_BOUNDARIES_AND_EMBEDDED,
                    PharmacyRules::registrationNumber),
            any("ChangeRules.onAndOff", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, ChangeRules::onAndOff),
            on("SeparatorRules.then", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, SeparatorRules::then, Kind.WORD),
            any("PharmacyRules.totalCount", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, PharmacyRules::totalCount),
            on("SeparatorRules.comma", Phase.NOTE_BOUNDARIES_AND_EMBEDDED, SeparatorRules::comma, Kind.PUNCTUATION),
            on("SeparatorRules.and", Phase.NOTE_BOUNDARIES_AND_EMBEDDED,
                    SeparatorRules::and, Kind.WORD, Kind.PUNCTUATION),
            on("SeparatorRules.countAfterStrength", Phase.NOTE_BOUNDARIES_AND_EMBEDDED,
                    SeparatorRules::countAfterStrength, Kind.PUNCTUATION),
            on("SeparatorRules.openingBracket", Phase.NOTE_BOUNDARIES_AND_EMBEDDED,
                    SeparatorRules::openingBracket, Kind.PUNCTUATION),
            on("SeparatorRules.closingBracket", Phase.NOTE_BOUNDARIES_AND_EMBEDDED,
                    SeparatorRules::closingBracket, Kind.PUNCTUATION),
            on("SeparatorRules.slashBetweenDoses", Phase.NOTE_BOUNDARIES_AND_EMBEDDED,
                    SeparatorRules::slashBetweenDoses, Kind.PUNCTUATION),
            on("SeparatorRules.straySymbol", Phase.NOTE_BOUNDARIES_AND_EMBEDDED,
                    SeparatorRules::straySymbol, Kind.PUNCTUATION, Kind.COMPARISON));

    /** Note phase 2: pharmacy counts, cycles, course limits, and maximum clauses inside notes. */
    private static final List<Entry> NOTE_PHARMACY_AND_LIMITS = List.of(
            any("PharmacyRules.dispensed", Phase.NOTE_PHARMACY_AND_LIMITS, PharmacyRules::dispensed),
            any("PharmacyRules.amountAtTheEnd", Phase.NOTE_PHARMACY_AND_LIMITS, PharmacyRules::amountAtTheEnd),
            any("PharmacyRules.amountOnly", Phase.NOTE_PHARMACY_AND_LIMITS, PharmacyRules::amountOnly),
            any("PharmacyRules.packing", Phase.NOTE_PHARMACY_AND_LIMITS, PharmacyRules::packing),
            any("CourseRules.cycles", Phase.NOTE_PHARMACY_AND_LIMITS, CourseRules::cycles),
            any("CourseRules.longerCourse", Phase.NOTE_PHARMACY_AND_LIMITS, CourseRules::longerCourse),
            any("CourseRules.again", Phase.NOTE_PHARMACY_AND_LIMITS, CourseRules::again),
            any("CourseRules.cycle", Phase.NOTE_PHARMACY_AND_LIMITS, CourseRules::cycle),
            any("ScheduleRules.limitedUse", Phase.NOTE_PHARMACY_AND_LIMITS, ScheduleRules::limitedUse),
            any("ScheduleRules.longestCourse", Phase.NOTE_PHARMACY_AND_LIMITS, ScheduleRules::longestCourse),
            any("ChangeRules.goingUpTo", Phase.NOTE_PHARMACY_AND_LIMITS, ChangeRules::goingUpTo),
            any("ScheduleRules.maximum", Phase.NOTE_PHARMACY_AND_LIMITS, ScheduleRules::maximum),
            on("SeparatorRules.or", Phase.NOTE_PHARMACY_AND_LIMITS, SeparatorRules::or, Kind.WORD));

    /** Note phase 3: lengths and dosing phrases that resume after a note clause. */
    private static final List<Entry> NOTE_POST_RESUMPTION = List.of(
            any("NoteRules.lengthOfState", Phase.NOTE_POST_RESUMPTION, NoteRules::lengthOfState),
            any("NoteRules.lateLength", Phase.NOTE_POST_RESUMPTION, NoteRules::lateLength),
            any("NoteRules.lengthInCondition", Phase.NOTE_POST_RESUMPTION, NoteRules::lengthInCondition),
            any("NoteRules.instructionAfterNote", Phase.NOTE_POST_RESUMPTION, NoteRules::instructionAfterNote),
            any("NoteRules.doseAfterNote", Phase.NOTE_POST_RESUMPTION, NoteRules::doseAfterNote),
            any("RepeatRules.numberedUnit", Phase.NOTE_POST_RESUMPTION, RepeatRules::numberedUnit),
            any("NoteRules.firstDoseAfterNote", Phase.NOTE_POST_RESUMPTION, NoteRules::firstDoseAfterNote),
            any("NoteRules.scheduleAfterName", Phase.NOTE_POST_RESUMPTION, NoteRules::scheduleAfterName));

    private static final PhraseRuleTable IN_A_NOTE = new PhraseRuleTable(concat(
            NOTE_BOUNDARIES_AND_EMBEDDED,
            NOTE_PHARMACY_AND_LIMITS,
            NOTE_POST_RESUMPTION));
    private static final List<Rule> PASSED_IN_A_NOTE = List.of(NoteRules::restOfNote);

    @SafeVarargs
    private static List<Entry> concat(List<Entry>... phases) {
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

    static PhraseRuleTable directionTable() {
        return IN_A_DIRECTION;
    }

    static PhraseRuleTable noteTable() {
        return IN_A_NOTE;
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
        return parseInternal(tokens, product, true);
    }

    /** Unindexed linear scan over every registered rule, used by unit tests to prove dispatch equivalence. */
    static Result parseLinearForVerification(SigTokens tokens, ProductForm product) {
        return parseInternal(tokens, product, false);
    }

    private static Result parseInternal(SigTokens tokens, ProductForm product, boolean indexed) {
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
            int next = readAt(scan, i, passed, indexed);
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

    private static int readAt(SigPhraseScan scan, int i, PassedText passed, boolean indexed) {
        boolean note = scan.mode() == Mode.NOTE;
        boolean scheduled = scan.isScheduled();
        int read = scan.phrases().size();
        PhraseRuleTable table = note ? IN_A_NOTE : IN_A_DIRECTION;
        int matched = indexed
                ? matchIndexed(table.entriesFor(scan.tokens.at(i).kind()), scan, i)
                : matchLinear(table.allEntries(), scan, i);
        if (matched != SigPhraseScan.NOT_MINE) {
            if (scheduled && scan.phrases().size() > read && scan.last() instanceof Schedule days
                    && days.isDayPattern() && days.days() == 7) {
                passed.narrow(i);
            }
            boolean opened = !note && scan.mode() == Mode.NOTE || scan.tokens.is(i, "(") && matched > i + 1;
            if (opened && scan.phrases().size() == read) {
                passed.open(i, matched);                                           // "double during illness", "(tapering)"
            } else if (scan.phrases().size() > read && scan.last() instanceof SigPhrase.Doubtful) {
                passed.doubted(i);
            }
            return matched;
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

    private static int matchIndexed(Entry[] candidates, SigPhraseScan scan, int i) {
        for (Entry entry : candidates) {
            int next = entry.rule().read(scan, i);
            if (next != SigPhraseScan.NOT_MINE) {
                return next;
            }
        }
        return SigPhraseScan.NOT_MINE;
    }

    private static int matchLinear(List<Entry> entries, SigPhraseScan scan, int i) {
        for (Entry entry : entries) {
            int next = entry.rule().read(scan, i);
            if (next != SigPhraseScan.NOT_MINE) {
                return next;
            }
        }
        return SigPhraseScan.NOT_MINE;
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
