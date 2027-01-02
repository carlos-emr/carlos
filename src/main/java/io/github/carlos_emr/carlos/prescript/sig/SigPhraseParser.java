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

import io.github.carlos_emr.carlos.prescript.sig.PhraseBuffer.StepMark;
import io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.Entry;
import io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.Phase;
import io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.Rule;
import io.github.carlos_emr.carlos.prescript.sig.ScanState.Mode;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Turns the tokens of a direction into phrases.
 *
 * <p>The reader goes through the tokens once, from left to right. At each position it dispatches
 * through two precomputed {@link PhraseRuleTable}s—one for text that prescribes and one for
 * notes—preserving the exact grammar precedence across named {@link Phase}s while skipping rules
 * whose leading token kind or word cannot match the current token. Each rule's leading triggers
 * are declared once alongside its implementation on the owning {@code *Rules} class. The last rule
 * of each fallback list accepts anything, so every token ends in a phrase, in a remark that says
 * nothing about the amount, or in a {@link SigPhrase.Doubtful}.
 *
 * <p>The order carries meaning. {@code (2 tabs total)} has to be seen as a total before a bracket
 * opens, and {@code max 4 tabs} as a limit before {@code 4 tabs} is a dose.
 *
 * @since 2026-12-22
 */
final class SigPhraseParser {

    /** What says something about a step of its own. A step without one of these was not read. */
    private static final Set<Class<? extends SigPhrase>> SAID_OF_A_STEP = Set.of(Dose.class, Schedule.class,
            Course.class, SigPhrase.StepDown.class, SigPhrase.Doubtful.class,
            SigPhrase.Cycles.class, SigPhrase.Again.class, SigPhrase.DaysOff.class, SigPhrase.DoseCount.class);

    /** Phase 1: sentence/list boundaries, non-dosing remarks, structural separators, and pharmacy dispense clauses. */
    private static final List<Entry> DIRECTION_BOUNDARIES_AND_REMARKS = List.of(
            SeparatorRules.SENTENCE_END_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            SeparatorRules.LIST_NUMBER_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            PharmacyRules.PACKAGE_LABEL_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            PharmacyRules.RENEWAL_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            PharmacyRules.REGISTRATION_NUMBER_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            ChangeRules.ON_AND_OFF_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            SeparatorRules.LIST_IN_REMARK_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            BesideDoseRules.HYDRATION_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            BesideDoseRules.OTHER_INTAKE_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            BesideDoseRules.WITH_ANOTHER_PRODUCT_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            RemarkRules.COMPLAINT_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            RemarkRules.FACT_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            RemarkRules.STRENGTH_LABEL_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            RemarkRules.SICK_DAY_RULES_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            RemarkRules.HISTORY_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            RemarkRules.PREVIOUS_DOSE_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            RemarkRules.CHANGED_DOSE_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            RemarkRules.DESCRIBED_DOSE_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            RemarkRules.SAME_TIME_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            RemarkRules.CHOICE_BY_NEED_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            RemarkRules.DAY_OF_TREATMENT_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            EventRules.SERIES_OF_DOSES_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            SeparatorRules.THEN_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            PharmacyRules.TOTAL_COUNT_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            CourseRules.REST_DAY_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            CourseRules.ORDINAL_DAY_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            CourseRules.LENGTH_OF_ALL_STEPS_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            SeparatorRules.COMMA_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            SeparatorRules.BESIDE_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            SeparatorRules.AND_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            SeparatorRules.COUNT_AFTER_STRENGTH_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            SeparatorRules.DAILY_TOTAL_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            SeparatorRules.SUM_OF_DOSE_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            SeparatorRules.OPENING_BRACKET_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            SeparatorRules.CLOSING_BRACKET_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            SeparatorRules.SLASH_BETWEEN_DOSES_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            SeparatorRules.STRAY_SYMBOL_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            PharmacyRules.DISPENSED_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            PharmacyRules.CONTAINERS_AT_THE_END_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            PharmacyRules.AMOUNT_AT_THE_END_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            PharmacyRules.AMOUNT_ONLY_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS),
            PharmacyRules.PACKING_SPEC.in(Phase.DIRECTION_BOUNDARIES_AND_REMARKS));

    /** Phase 2: phrases that would otherwise be misread as a dose, schedule, or course length. */
    private static final List<Entry> DIRECTION_DISAMBIGUATING_CLAUSES = List.of(
            CourseRules.CYCLES_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            CourseRules.LONGER_COURSE_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            CourseRules.AGAIN_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            CourseRules.DAYS_OFF_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            ScheduleRules.MEALS_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            OccasionRules.WITH_OR_WITHOUT_FOOD_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            MixtureRules.DILUENT_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            PlaceRules.WORN_EVERY_DAY_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            ChangeRules.STARTING_DOSE_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            ChangeRules.FIRST_DAYS_OF_COURSE_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            PlaceRules.BETWEEN_TWO_TIMES_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            OccasionRules.STARTING_DAY_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            OccasionRules.ASIDE_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            ChangeRules.CONDITION_ON_DOSE_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            ScheduleRules.WAKING_HOURS_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            CourseRules.CYCLE_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            ScheduleRules.LIMITED_USE_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            ScheduleRules.LONGEST_COURSE_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            CourseRules.DOSES_OF_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            ChangeRules.GOING_UP_TO_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            ScheduleRules.MAXIMUM_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            SeparatorRules.OR_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES),
            ScheduleRules.WHOLE_DOSE_SPEC.in(Phase.DIRECTION_DISAMBIGUATING_CLAUSES));

    /** Phase 3: clauses that hold, modify, condition, repeat, or advise around the dose. */
    private static final List<Entry> DIRECTION_MODIFIERS_AND_CONDITIONS = List.of(
            PlaceRules.PATCH_CHANGED_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            PlaceRules.ONE_PATCH_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            CourseRules.STEP_DOWN_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            NoteRules.PURPOSE_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            NoteRules.REST_BETWEEN_DOSES_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            NoteRules.TECHNIQUE_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            RepeatRules.ADVICE_ON_EXTRA_DOSES_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            NoteRules.DIRECT_SITE_EXCLUSION_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            ChangeRules.SKIPPED_DAYS_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            ChangeRules.NEXT_DOSE_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            ChangeRules.HOLD_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            ChangeRules.MORE_OR_LESS_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            ChangeRules.CHANGE_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            ScheduleRules.AS_NEEDED_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            NoteRules.PROHIBITION_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            NoteRules.CONDITION_OPENS_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            RepeatRules.EXTRA_DOSE_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            NoteRules.OTHER_INSTRUCTION_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            BesideDoseRules.WITH_ANOTHER_DRUG_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            RepeatRules.MORE_ALLOWED_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            NoteRules.EVEN_THOUGH_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            BesideDoseRules.GIVEN_WITH_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            OccasionRules.ADVERB_OF_TIME_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS),
            NoteRules.HANDLING_SPEC.in(Phase.DIRECTION_MODIFIERS_AND_CONDITIONS));

    /** Phase 4: core dosing phrases (method, step markers, days, events, course length, site/route, schedule, dose). */
    private static final List<Entry> DIRECTION_CORE_DOSING = List.of(
            PlaceRules.METHOD_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            RepeatRules.NUMBERED_UNIT_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.STEP_NUMBER_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.STEP_NAME_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.DAYS_OF_MONTH_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.FIRST_DAY_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.LISTED_DAYS_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.UNCOUNTED_DAYS_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.NUMBERED_DAYS_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            PlaceRules.PREPARATION_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            BesideDoseRules.TESTING_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.LENGTH_TO_LAST_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.LENGTH_TO_COMPLETE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            NoteRules.ADVICE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            PlaceRules.NEXT_STEP_AFTER_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            PlaceRules.TAKING_TURNS_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            PlaceRules.ALTERNATING_SITES_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            ScheduleRules.COUNTS_THROUGH_THE_DAY_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            DoseRules.COUNTS_AT_TIMES_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            DoseRules.ROUGH_AMOUNT_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            ScheduleRules.HOURS_BETWEEN_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.SINGLE_DOSE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            OccasionRules.NAMED_DOSE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            OccasionRules.STARTS_NOW_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            RepeatRules.LATER_DOSE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            EventRules.DOSES_FOR_AN_EVENT_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            OccasionRules.TIMING_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            EventRules.DAY_BESIDE_AN_EVENT_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.DIVIDED_THROUGH_THE_DAY_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.DIVIDED_DOSES_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            NoteRules.LENGTH_OF_STATE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.TIMES_ONE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.COUNT_OF_DOSES_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.DOSE_COUNT_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.LENGTH_OF_ALL_DOSES_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            CourseRules.COURSE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            PlaceRules.RIGHT_EYE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            BesideDoseRules.SCHEDULED_CHECK_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            BesideDoseRules.CHECKS_BESIDE_DOSE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            ScheduleRules.MEAL_IN_PART_OF_DAY_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            ScheduleRules.SCHEDULE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            PlaceRules.PLACE_OF_COMPLAINT_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            PlaceRules.SITE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            PlaceRules.OTHER_SIDE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            PlaceRules.BODY_PART_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            PlaceRules.ROUTE_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            BesideDoseRules.TEST_STRIPS_BESIDE_DRUG_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            DoseRules.DOSE_AFTER_TIME_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            DoseRules.COUNT_BESIDE_STRENGTH_SPEC.in(Phase.DIRECTION_CORE_DOSING),
            DoseRules.DOSE_SPEC.in(Phase.DIRECTION_CORE_DOSING));

    /** Phase 5: trailing product names and leftover numbers, ratios, or scheduling words. */
    private static final List<Entry> DIRECTION_LEFTOVERS = List.of(
            DoseRules.PRODUCT_NAME_SPEC.in(Phase.DIRECTION_LEFTOVERS),
            LeftoverRules.LEFTOVER_NUMBER_SPEC.in(Phase.DIRECTION_LEFTOVERS),
            LeftoverRules.EXTRA_WITHOUT_AMOUNT_SPEC.in(Phase.DIRECTION_LEFTOVERS),
            BesideDoseRules.MONITORING_SPEC.in(Phase.DIRECTION_LEFTOVERS),
            LeftoverRules.LEFTOVER_RATIO_SPEC.in(Phase.DIRECTION_LEFTOVERS),
            LeftoverRules.LEFTOVER_SCHEDULING_WORD_SPEC.in(Phase.DIRECTION_LEFTOVERS),
            LeftoverRules.UNKNOWN_TIME_SPEC.in(Phase.DIRECTION_LEFTOVERS));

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
            SeparatorRules.SENTENCE_END_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            RemarkRules.STRENGTH_LABEL_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            CourseRules.STEP_NUMBER_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            RemarkRules.PREVIOUS_DOSE_IN_NOTE_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            NoteRules.DOSE_AFTER_CONDITION_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            NoteRules.DOSE_INSIDE_NOTE_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            NoteRules.CHANGE_INSIDE_NOTE_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            RepeatRules.REPEAT_INSIDE_NOTE_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            RemarkRules.CHANGED_DOSE_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            RemarkRules.DAY_OF_TREATMENT_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            NoteRules.EXCLUDED_SITE_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            NoteRules.LATE_SITE_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            ChangeRules.SKIPPED_DAYS_IN_NOTE_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            PharmacyRules.REGISTRATION_NUMBER_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            ChangeRules.ON_AND_OFF_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            SeparatorRules.THEN_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            PharmacyRules.TOTAL_COUNT_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            SeparatorRules.COMMA_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            SeparatorRules.AND_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            SeparatorRules.COUNT_AFTER_STRENGTH_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            SeparatorRules.OPENING_BRACKET_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            SeparatorRules.CLOSING_BRACKET_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            SeparatorRules.SLASH_BETWEEN_DOSES_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED),
            SeparatorRules.STRAY_SYMBOL_SPEC.in(Phase.NOTE_BOUNDARIES_AND_EMBEDDED));

    /** Note phase 2: pharmacy counts, cycles, course limits, and maximum clauses inside notes. */
    private static final List<Entry> NOTE_PHARMACY_AND_LIMITS = List.of(
            PharmacyRules.DISPENSED_SPEC.in(Phase.NOTE_PHARMACY_AND_LIMITS),
            PharmacyRules.AMOUNT_AT_THE_END_SPEC.in(Phase.NOTE_PHARMACY_AND_LIMITS),
            PharmacyRules.AMOUNT_ONLY_SPEC.in(Phase.NOTE_PHARMACY_AND_LIMITS),
            PharmacyRules.PACKING_SPEC.in(Phase.NOTE_PHARMACY_AND_LIMITS),
            CourseRules.CYCLES_SPEC.in(Phase.NOTE_PHARMACY_AND_LIMITS),
            CourseRules.LONGER_COURSE_SPEC.in(Phase.NOTE_PHARMACY_AND_LIMITS),
            CourseRules.AGAIN_SPEC.in(Phase.NOTE_PHARMACY_AND_LIMITS),
            CourseRules.CYCLE_SPEC.in(Phase.NOTE_PHARMACY_AND_LIMITS),
            ScheduleRules.LIMITED_USE_SPEC.in(Phase.NOTE_PHARMACY_AND_LIMITS),
            ScheduleRules.LONGEST_COURSE_SPEC.in(Phase.NOTE_PHARMACY_AND_LIMITS),
            ChangeRules.GOING_UP_TO_SPEC.in(Phase.NOTE_PHARMACY_AND_LIMITS),
            ScheduleRules.MAXIMUM_SPEC.in(Phase.NOTE_PHARMACY_AND_LIMITS),
            SeparatorRules.OR_SPEC.in(Phase.NOTE_PHARMACY_AND_LIMITS));

    /** Note phase 3: lengths and dosing phrases that resume after a note clause. */
    private static final List<Entry> NOTE_POST_RESUMPTION = List.of(
            NoteRules.LENGTH_OF_STATE_SPEC.in(Phase.NOTE_POST_RESUMPTION),
            NoteRules.LATE_LENGTH_SPEC.in(Phase.NOTE_POST_RESUMPTION),
            NoteRules.LENGTH_IN_CONDITION_SPEC.in(Phase.NOTE_POST_RESUMPTION),
            NoteRules.INSTRUCTION_AFTER_NOTE_SPEC.in(Phase.NOTE_POST_RESUMPTION),
            NoteRules.DOSE_AFTER_NOTE_SPEC.in(Phase.NOTE_POST_RESUMPTION),
            RepeatRules.NUMBERED_UNIT_SPEC.in(Phase.NOTE_POST_RESUMPTION),
            NoteRules.FIRST_DOSE_AFTER_NOTE_SPEC.in(Phase.NOTE_POST_RESUMPTION),
            NoteRules.SCHEDULE_AFTER_NAME_SPEC.in(Phase.NOTE_POST_RESUMPTION));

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
        if (!tokens.productConflict().isEmpty()) {
            scan.recordWithheld(SigDoubt.UNCONFIRMED_AMOUNT, tokens.productConflict());
        }
        int started = tokens.size();
        boolean rescueLimit = false;
        while (!tokens.isEnd(i)) {
            scan.moveTo(i);
            int omission = NoteRules.qualifiedSiteOmissionEnd(scan, i);
            // “En cas de besoin” is already a single PRN token. Preserve a symptom condition
            // even in the leading product text, where a trailing-only check would miss it.
            if (tokens.is(i, "in") && tokens.is(i + 1, "cas", "case") && omission <= i) {
                int symptom = tokens.skip(i + 2, "of");
                int end = Math.min(tokens.sentenceEnd(i), symptom + 1);
                if (end > symptom && tokens.isWord(symptom) && !tokens.is(symptom, "overdose", "emergency")) {
                    if (i == 0 && scan.conditions.initiatesCourse(end)) {
                        scan.add(new SigPhrase.OnCondition(SigPhrase.OnCondition.Target.INITIATION,
                                tokens.span(i, end + 3)));
                        i = end + 4;
                        continue;
                    }
                    rescueLimit |= scan.lastBeforeJoint() instanceof SigPhrase.Maximum && tokens.is(symptom, "pain");
                    scan.add(new SigPhrase.OnCondition(SigPhrase.OnCondition.Target.UNRESOLVED, tokens.span(i, end)));
                }
            }
            started = scan.hasStarted() ? Math.min(started, i) : started;
            int known = scan.phraseCount();
            boolean inNote = scan.mode() == Mode.NOTE;
            int next = omission;
            if (omission > i) {
                scan.doubt(SigDoubt.UNRESOLVED_OMISSION, i, omission);
                scan.openNegatedNote();
                passed.doubted(i);
            } else {
                next = readAt(scan, i, passed, indexed);
            }
            borders.check(i, next, inNote, known);
            i = next;
        }
        int last = tokens.size() - 1;
        borders.endSentence(last);
        if (tokens.text().contains("...") || tokens.text().indexOf('\u2026') >= 0) {
            scan.doubt(SigDoubt.UNFINISHED, Math.max(0, last));
        }
        // A ceiling for pain alone describes optional use. It supplies neither a dose nor an interval.
        if (rescueLimit && !scan.has(Dose.class) && !scan.has(Schedule.class)) {
            scan.add(new SigPhrase.AsNeeded(false));
        }
        addUnreadSteps(scan);
        passed.settle();
        passed.settleFront(started);
        if (tokens.isFrench()) {
            addUnknownWord(scan, started);
        }
        return new Result(scan.phraseSnapshot(), passed.skipped());
    }

    private static int readAt(SigPhraseScan scan, int i, PassedText passed, boolean indexed) {
        // A mandatory change can follow advice, a food remark or a reminder. Consume the
        // complete phrase in every mode so the same words cannot also become an unread amount.
        if (scan.tokens.in(i, ConditionParser.HOLD_VERBS) && !scan.hasSteps() && scan.hasOneDose()) {
            int next = scan.conditions.conditionalDayOmission(i, scan.last(Course.class), scan.last(Schedule.class));
            if (next > i) {
                scan.add(new SigPhrase.OnCondition(SigPhrase.OnCondition.Target.OMISSION, scan.tokens.span(i, next)));
                return next;
            }
        }
        boolean stop = scan.tokens.is(i, "stop", "discontinue");
        int end = stop ? scan.conditions.relativeStopEnd(i)
                : scan.tokens.in(i, ConditionParser.HOLD_VERBS) ? scan.conditions.omissionEnd(i) : -1;
        if (end > i) {
            if (stop) {
                scan.add(new SigPhrase.Stop());
            }
            scan.doubt(stop ? SigDoubt.RELATIVE_STOP : SigDoubt.UNRESOLVED_OMISSION, i, end);
            scan.openNegatedNote();
            passed.doubted(i);
            return end;
        }
        boolean note = scan.mode() == Mode.NOTE;
        boolean scheduled = scan.isScheduled();
        int read = scan.phraseCount();
        PhraseRuleTable table = note ? IN_A_NOTE : IN_A_DIRECTION;
        int matched = indexed ? table.matchIndexed(scan, i) : table.matchLinear(scan, i);
        if (matched != SigPhraseScan.NOT_MINE) {
            if (scheduled && scan.phraseCount() > read && scan.last() instanceof Schedule days
                    && days.isDayPattern() && days.days() == 7) {
                passed.narrow(i);
            }
            boolean opened = !note && scan.mode() == Mode.NOTE || scan.tokens.is(i, "(") && matched > i + 1;
            if (opened && scan.phraseCount() == read) {
                passed.open(i, matched);                                           // "double during illness", "(tapering)"
            } else if (scan.phraseCount() > read && scan.last() instanceof SigPhrase.Doubtful) {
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
                    && scan.isUnknownWord(i) && !ComplaintWords.contains(word) && !insideScope(scan, i)) {
                scan.doubt(SigDoubt.UNKNOWN_WORD, i);
                return;
            }
        }
    }

    /** A phase label or exclusion verb is understood only where the corresponding rule consumed it. */
    private static boolean insideScope(SigPhraseScan scan, int i) {
        int start = scan.tokens.span(i, i + 1).start();
        for (SigPhrase phrase : scan.phrases()) {
            if (phrase instanceof SigPhrase.ExcludedSite excluded && excluded.source().start() == start) {
                return true;
            }
            if (phrase instanceof SigPhrase.Maximum limit && limit.perPhase() && scan.tokens.is(i, "phase")) {
                SigText.Span source = limit.scope().source();
                if (source.start() <= start && start < source.end()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** {@code 2 tabs daily x 1 week then as before}: a step that mentions dosing and gave no phrase. */
    private static void addUnreadSteps(SigPhraseScan scan) {
        if (!scan.hasStarted()) {
            return;
        }
        List<StepMark> steps = scan.steps();
        List<SigPhrase> phrases = scan.phrases();
        int size = phrases.size();
        for (int s = 0; s < steps.size(); s++) {
            StepMark mark = steps.get(s);
            int end = s + 1 < steps.size() ? steps.get(s + 1).phraseCount() : size;
            int start = scan.tokens.skip(mark.tokenIndex() + 1, ",", ":");
            boolean refers = scan.tokens.is(start, "as") && scan.tokens.is(start + 1, REFERS_TO_A_DOSE);
            // "then stop" is advice, but a later "Stop if rash" cannot complete "then as discussed".
            // An unresolved change to an earlier course does not supply a missing step.
            boolean read = phrases.subList(mark.phraseCount(), end).stream()
                    .anyMatch(phrase -> SAID_OF_A_STEP.contains(phrase.getClass())
                            && !(phrase instanceof SigPhrase.Doubtful doubt && doubt.why().isUnresolvedCourseChange())
                            && !(refers && phrase instanceof Course));
            if (!read && mentionsDosing(scan, mark.tokenIndex())) {
                scan.doubt(SigDoubt.UNREAD_STEP, mark.tokenIndex());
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
