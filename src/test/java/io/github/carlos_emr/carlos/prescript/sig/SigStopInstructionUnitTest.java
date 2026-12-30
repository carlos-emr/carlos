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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** Checks that a stop instruction cannot silently contradict the prescribed duration. */
@Tag("unit")
@Tag("prescription")
@DisplayName("Stopping a course of treatment")
class SigStopInstructionUnitTest {

    private static final ProductContext TABLET = ProductContext.ofForm("TABLET");
    private static final String FOUR_WEEKS = "Take 1 tablet daily x 4 weeks. ";

    @ParameterizedTest
    @ValueSource(strings = {
            "Skip every other dose", "Omit every second dose", "Withhold every 3rd dose",
            "Hold the first week", "Hold the last week", "Skip the first two weeks", "Omit the final 7 days",
            "Skip alternate doses", "Hold for the 1st week"
    })
    void shouldQuoteUnresolvedOmission_withoutAssumingAFullOrShortenedSchedule(String omission) {
        ParsedSig answer = SigParser.parse(FOUR_WEEKS + omission + ".", TABLET);

        assertUnresolved(answer, omission);
        assertThat(answer.frequencyCode()).isEmpty();
        assertThat(answer.duration()).isEqualTo("4");
        assertThat(answer.durationUnit()).isEqualTo("W");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Stop tomorrow", "Discontinue today", "Stop tonight", "Stop taking it tomorrow", "Stop now"})
    void shouldQuoteRelativeStop_withoutAssumingAnEndDate(String stop) {
        ParsedSig answer = SigParser.parse(FOUR_WEEKS + stop + ".", TABLET);

        assertUnresolved(answer, stop);
        assertThat(answer.durationSpecifiedByUser()).isFalse();
        assertThat(answer.frequencyCode()).isEqualTo("OD");
    }

    private static void assertUnresolved(ParsedSig answer, String words) {
        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.UNREAD_TEXT);
        assertThat(answer.unreadText()).isEqualTo(words);
        assertThat(answer.suggestionSites()).isZero();
        assertThat(answer.prn()).isFalse();
        assertThat(answer.atMost()).isFalse();
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Take 1 tab daily with or without food x 4 weeks, stop tomorrow",
            "Take 1 tab daily (do not crush) x 4 weeks, stop tomorrow",
            "Take 1 tab daily if needed x 4 weeks, stop today",
            "Take 1 tablet daily x 4 weeks if HR > 60, stop tomorrow",
            "Take 1 tab daily x 4 weeks, store in fridge, hold the last week",
            "Take 1 tab daily x 4 weeks, avoid alcohol, stop tomorrow",
            "Take 1 tab daily x 4 weeks. Remember to skip every other dose.",
            "Take 1 tab daily x 4 weeks with food discontinue immediately",
            "Take 1 tab daily x 4 weeks. Stop stat",
            "Take 1 tab daily x 4 weeks. Stop right now",
            "Take 1 tab daily x 4 weeks. Stop after today",
            "Take 1 tab daily x 4 weeks. Hold the last 1-2 weeks",
            "Take 1 tab daily x 4 weeks. Skip every other tablet",
            "Take 1 tab daily x 4 weeks. Skip alternate tablets",
            "Take 1 tab daily x 4 weeks. Hold the second week",
            "Prendre 1 comprimé par jour pendant 4 semaines. Arrêter immédiatement.",
            "Take 1 tab daily x 4 weeks (skip every other dose)",
            "Take 1 tab daily x 4 weeks. Skip every other dose and call if dizzy.",
            "Take 1 tab daily x 4 weeks, skip every other dose and call if dizzy.",
            "Take 1 tab daily x 4 weeks. Stop tomorrow, then call if dizzy.",
            "Take 1 tab daily x 4 weeks. Stop tomorrow, please call if dizzy.",
            "Take 1 tab daily x 4 weeks. Stop tomorrow, also call if dizzy.",
            "Take 1 tab daily x 4 weeks PRN stop tomorrow",
            "Take 1 tab daily x 4 weeks for pain discontinue today",
            "Take 1 tab daily x 4 weeks. Remember to stop tomorrow.",
            "Take 1 tab BID x 28 doses, discontinue today",
            "Take 1 tab daily x 4 weeks; hold the last week",
            "Take 1 tab daily, stop tomorrow, x 4 weeks",
            "Hold the last week. Take 1 tab daily x 4 weeks.",
            "Stop tomorrow. Take 1 tab daily x 4 weeks.",
            "Prendre 1 comprimé par jour pendant 4 semaines. Arrêter aujourd’hui."
    })
    void shouldWithholdDespitePunctuationOrPosition(String directions) {
        ParsedSig answer = SigParser.parse(directions, TABLET);

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.unreadText()).isNotBlank();
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Skip every other dose. Take 1 tab daily x 4 weeks.",
            "Hold the first week. Take 1 tab daily x 4 weeks.",
            "Take 1 tablet daily x 4 weeks. Discontinue today at bedtime.",
            "Take 1 tablet daily x 4 weeks. Stop tomorrow on Monday."
    })
    void shouldKeepTheWrittenRegimenAndCheckIndependentCounts_whenTheCourseChanges(String directions) {
        assertThat(SigParser.chartRegimen(directions)).isNotNull();
        assertThat(SigParser.parse(directions + " Dispense 28 tablets.", TABLET, BigDecimal.TEN).saveBlocker())
                .isEqualTo(SigClarification.DISPENSING);
        assertThat(SigParser.parse(directions + " Dispense 30 tablets.", TABLET).saveBlocker())
                .isEqualTo(SigClarification.DISPENSING);
    }

    @Test
    void shouldKeepPrnButWithholdBound_whenStopIsRequired() {
        ParsedSig answer = SigParser.parse("Take 1 tab daily PRN x 4 weeks, stop today", TABLET);

        assertThat(answer.prn()).isTrue();
        assertThat(answer.atMost()).isFalse();
        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.durationSpecifiedByUser()).isFalse();
    }

    @Test
    void shouldCheckIndependentEyeCount_whenTheOmissionPrecedesTheCourse() {
        ParsedSig answer = SigParser.parse("Skip every other dose. 1 drop OU daily x 4 weeks (100 drops total).",
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));
        assertThat(answer.saveBlocker()).isEqualTo(SigClarification.COURSE);
    }

    @Test
    void shouldKeepEyeTaperBlocker_whenAnOmissionFollowsAnUnresolvedStep() {
        ParsedSig answer = SigParser.parse("1 drop OU daily x 4 weeks then skip every other dose",
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.saveBlocker()).isEqualTo(SigClarification.TAPER);
    }

    @Test
    void shouldDistinguishUnanchoredEyeStopFromConflictingLengths() {
        ParsedSig answer = SigParser.parse("1 drop OU daily x 4 weeks. Stop tomorrow.",
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertUnresolved(answer, "Stop tomorrow");
        assertThat(answer.durationSpecifiedByUser()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Skip every other dose", "Hold the first week", "Stop tomorrow"})
    void shouldPreserveDispensingChecks_withoutUsingTheWrittenCountAsASuggestion(String change) {
        String directions = FOUR_WEEKS + change + ". Dispense 28 tablets.";

        assertUnresolved(SigParser.parse(directions, TABLET), change);
        assertThat(SigParser.parse(directions, TABLET, BigDecimal.TEN).saveBlocker())
                .isEqualTo(SigClarification.DISPENSING);
        assertThat(SigParser.parse(FOUR_WEEKS + change + ". Dispense 30 tablets.", TABLET).saveBlocker())
                .isEqualTo(SigClarification.DISPENSING);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Do not skip every other dose", "May omit every second dose", "If dizzy, hold the first week",
            "Hold the last week if dizzy", "Stop tomorrow if dizzy", "Do not discontinue today",
            "May stop tonight", "Hold the next dose before surgery",
            "Skip every other dose as needed for diarrhea", "Skip every other dose PRN for diarrhea",
            "Hold the first week as required", "Stop tomorrow as necessary", "May also stop tomorrow",
            "Skip every other dose for diarrhea PRN", "Skip every other dose for diarrhea as needed",
            "If BP is low, hold the last week and call if dizzy"
    })
    void shouldKeepPlannedCourse_whenTheChangeIsNotRequiredForThisDrug(String advice) {
        ParsedSig answer = SigParser.parse(FOUR_WEEKS + advice + ".", TABLET);

        assertThat(answer.suggestedQuantityText()).isEqualTo("28");
        assertThat(answer.frequencyCode()).isEqualTo("OD");
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Take 1 tab daily x 7 days. Stop after 1 dose",
            "Take 1 tab daily x 7 days. Discontinue after 1 day",
            "Take 1 tab daily x 4 weeks. Stop after the first week",
            "Take 1 tab daily x 4 weeks. Stop after the first 7 days",
            "Take 1 tab daily x 4 weeks. Discontinue after the 7th day",
            "Take 1 tab daily x 7 days. Stop after the first dose",
            "Take 1 tab daily x 7 days (stop after the first dose)",
            "Take 1 tab daily x 7 days (discontinue after 3 days)",
            "Take 1 tab daily x 7 days (stop for 3 days then take 1 tab daily x 7 days)",
            "Take 1 tab daily x 7 days. Stop after the first 2 doses",
            "Take 1 tab daily x 7 days. Stop after the 3rd dose",
            "Take 1 tab daily x 7 days. Stop after the next dose",
            "Take 1 tab daily x 7 days. Stop after 1-2 doses",
            "Take 1 tab daily x 7 days. Stop after 1/2 dose",
            "Take 1 tab daily x 7 days then 1 tab BID x 7 days. Stop after 2 doses",
            "Take 1 tab daily x 7 doses then 2 tabs daily x 4 doses. Stop after 3 doses",
            "Take 1 tab on Mondays x 8 days. Stop after 4 doses",
            "Take 1 tab x 7 days. Stop after 2 doses",
            "Take 1 tab daily x 7 days. Stop after 24 hours",
            "Take 1 tab BID for a week then stop after 7 doses",
            "Take 1 tab BID x 7 days. Stop taking it in 3 days",
            "Take 1 tab daily x 7 doses. Stop after 3 doses",
            "Take 1 tab daily x 7 doses. Stop after 3 days",
            "Take 1 tab daily x 7 days. Stop after 3 days. Dispense 7 tablets"
    })
    void shouldWithholdQuantityAndDuration_whenStopContradictsCourse(String directions) {
        ParsedSig answer = SigParser.parse(directions, TABLET);

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.LENGTH_UNCLEAR);
        assertThat(answer.durationSpecifiedByUser()).isFalse();
        assertThat(answer.suggestionSites()).isZero();
    }

    @Test
    void shouldBlockEyePrescription_whenParenthesizedStopContradictsCourse() {
        ParsedSig answer = SigParser.parse("1 drop OU BID x 7 days (stop after the first dose)",
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.LENGTH_UNCLEAR);
        assertThat(answer.durationSpecifiedByUser()).isFalse();
        assertThat(answer.saveBlocker()).isEqualTo(SigClarification.TAPER);
    }

    @Test
    void shouldBlockEyePrescription_whenOrdinalStopContradictsCourse() {
        ParsedSig answer = SigParser.parse("1 drop OU daily x 4 weeks. Stop after the first week.",
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.durationSpecifiedByUser()).isFalse();
        assertThat(answer.saveBlocker()).isEqualTo(SigClarification.TAPER);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Take 1 tablet daily x 4 weeks. If symptoms improve, skip weekends.",
            "Take 1 tablet daily x 4 weeks, if symptoms improve, skip weekends.",
            "Take 1 tablet daily x 4 weeks. If BP is low, hold on Sundays. Dispense 28 tablets.",
            "Take 1 tablet daily x 4 weeks. Skip weekends if symptoms improve."
    })
    void shouldKeepDailySchedule_whenOnlyTheHoldIsConditional(String directions) {
        ParsedSig answer = SigParser.parse(directions, TABLET);

        assertThat(answer.suggestedQuantityText()).isEqualTo("28");
        assertThat(answer.frequencyCode()).isEqualTo("OD");
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Take 1 tablet daily x 4 weeks. Skip weekends.",
            "Take 1 tablet daily x 4 weeks. Skip weekends and call if dizzy.",
            "Take 1 tablet daily x 4 weeks if HR > 60 and BP > 100, hold on weekends."
    })
    void shouldExcludeWeekends_whenTheHoldIsUnconditional(String directions) {
        ParsedSig answer = SigParser.parse(directions, TABLET);

        assertThat(answer.suggestedQuantityText()).isEqualTo("20");
        assertThat(answer.frequencyCode()).isEqualTo("5 days weekly");
    }

    @ParameterizedTest
    @CsvSource({
            "Take 1 tab BID x 7 days. Stop after 14 doses, 14",
            "Take 1 tab daily x 1 day. Stop after the next dose, 1",
            "Take 1 tab daily x 7 days. Stop after the last dose, 7",
            "Take 1 tab daily x 7 doses. Stop after 7 doses, 7",
            "Take 1 tab daily x 7 days. Stop after the seventh dose, 7",
            "Take 1 tab daily x 7 days. Stop after the seventh day, 7",
            "Take 1 tab daily x 7 days. Stop after the 1st week, 7",
            "Take 1 tab daily x 4 weeks. Stop after the first week if dizzy, 28",
            "Take 1 tab daily x 7 days. Stop after 1 week, 7",
            "Take 1 tab BID x 2 days. Stop after 48 hours, 4",
            "Take 1 tab daily x 7 days. Stop after 3 days if dizzy, 7",
            "Take 1 tab daily x 7 days. May stop after 3 days, 7",
            "Take 1 tab daily x 7 days. Do not stop after 3 days, 7",
            "Take 1 tab daily x 7 days (stop after 7 doses), 7",
            "Take 1 tab daily x 7 days (discontinue after 1 week), 7",
            "Take 1 tab daily x 7 days (stop after the first dose if dizzy), 7",
            "Take 1 tab daily x 7 days (stop for 3 days before surgery), 7",
            "Take 1 tab daily x 7 days then stop, 7"
    })
    void shouldKeepQuantity_whenStopMatchesOrIsConditional(String directions, int expected) {
        assertThat(SigParser.parse(directions, TABLET).suggestedQuantity()).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Take 1 tab BID. Stop after 7 days", "Take 1 tab BID. Stop after 1 dose"})
    void shouldNotInferLength_whenOnlyTheStopIsTimed(String directions) {
        ParsedSig answer = SigParser.parse(directions, TABLET);

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.NO_LENGTH);
    }
}
