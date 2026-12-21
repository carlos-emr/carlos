/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

/**
 * Unit tests for {@link DoseConditionParser}: holds, dose changes, extra doses, thresholds and
 * conditional rates, each read from a region of one text.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("DoseConditionParser holds, dose changes and thresholds")
class DoseConditionParserUnitTest {

    private final DoseConditionParser conditions = DoseConditionParser.DEFAULT;

    @Test
    void shouldRecognizeQualifiedVitalThresholds_withoutConfusingHoursForHeartRate() {
        assertThat(conditions.findMeasurementCondition("Take 1 tab daily; if SBP sitting < 100 hold")).isNotNull();
        assertThat(conditions.findMeasurementCondition("Take 1 tab daily; if HR < 55 hold")).isNotNull();
        assertThat(conditions.findMeasurementCondition("Wait 4 hr > 2 meals")).isNull();
    }

    @Test
    void shouldReportTheThresholdWithTheCondition_whenAValueOrRangeFollowsIt() {
        String range = "Take 1 tablet BID if BP 120-140 for 7 days";
        assertThat(conditions.findMeasurementConditionWithThreshold(range)).isEqualTo(new TextSpan(18, 31));
        String decimal = "Take 1 tablet daily if INR 2.0 to 3.0 for 7 days";
        assertThat(conditions.findMeasurementConditionWithThreshold(decimal)).isEqualTo(new TextSpan(20, 37));
        String compared = "Take 1 tab daily; if SBP < 100 hold";
        assertThat(conditions.findMeasurementConditionWithThreshold(compared)).isEqualTo(new TextSpan(18, 30));
        String bare = "Take 1 tab daily if BP high";
        assertThat(conditions.findMeasurementConditionWithThreshold(bare))
                .isEqualTo(conditions.findMeasurementCondition(bare));
        assertThat(conditions.findMeasurementConditionWithThreshold("Take 1 tab daily x 7 days")).isNull();
    }

    @Test
    @DisplayName("should read a supply range after a label as a supply, and one amount after a colon as a dose")
    void shouldFindNoAdditionalDose_whenALabelOpensASupplyRange() {
        String range = "Take as directed\nQty:30-60 tablets Repeats:0";
        assertThat(conditions.findAdditionalDose(range, 16, range.length())).isNull();
        String single = "Take daily and record Qty:30 tabs";
        assertThat(conditions.findAdditionalDose(single, 16, single.length())).isNotNull();
    }

    @Test
    void shouldNotReportHold_whenDoseFormIsKeptInPlace() {
        for (String text : List.of(
                "Hold tablet under the tongue until dissolved.",
                "Hold the tablet under your tongue until it dissolves.",
                "Hold until it has dissolved.",
                "Hold the tablet in your mouth for 30 seconds before swallowing.",
                "Hold tablet between cheek and gum.",
                "Hold the drop in the eye by closing it for 1 minute.",
                "Hold the drop in the eye for 1 minute after instilling.",
                "Hold the puff for 10 seconds.",
                "Hold it in place for 10 seconds.")) {
            assertThat(conditions.hasDoseHold(text, 0, text.length())).as(text).isFalse();
        }
    }

    @Test
    void shouldReportHold_whenNamedDoseIsWithheld() {
        // A place does not make a hold physical when a withholding condition, a threshold or a
        // period of hours or longer follows it.
        for (String text : List.of(
                "Hold drops in the affected eye until review.",
                "Hold drops in both eyes if redness occurs.",
                "Hold drops in the eye for 2 days.",
                "Hold tablet under the tongue until seen by the doctor.",
                "Hold tablets in the mouth if dizzy.",
                "Hold the dose under 60 bpm.",
                "Hold dose between 10 pm and 6 am.",
                "Hold the dose in the morning.",
                "Hold tablets on Monday.",
                "Hold it for 2 days.",
                "Hold tablet until INR is checked.",
                "Hold for SBP < 90",
                "Hold for DBP < 50",
                "Hold for systolic BP < 90",
                "Hold for diastolic BP < 50")) {
            assertThat(conditions.hasDoseHold(text, 0, text.length())).as(text).isTrue();
        }
    }

    @Test
    void shouldNotReportHold_whenSentenceCounselsOnMissedDose() {
        for (String text : List.of(
                "If you miss a dose, skip it and take the next dose at the usual time.",
                "If a dose is missed, skip the missed dose and resume the usual schedule.",
                "If you forget to take a dose, skip it.",
                "If the patient misses a tablet, omit it.",
                "Skip the missed dose if it is almost time for the next one.")) {
            assertThat(conditions.hasDoseHold(text, 0, text.length())).as(text).isFalse();
        }

        // The missed-dose condition covers its own sentence only.
        for (String text : List.of(
                "If you miss a dose, skip it. Hold the next dose.",
                "If you miss a dose call the office; skip it on dialysis days.",
                "Skip the next dose.")) {
            assertThat(conditions.hasDoseHold(text, 0, text.length())).as(text).isTrue();
        }
    }

    @Test
    void shouldReportModification_onlyWhenExtraNamesDose() {
        for (String text : List.of(
                "Take an extra tablet at bedtime if needed.",
                "Take an extra half tablet at bedtime.",
                "Take an extra 5 mg before exercise.",
                "Use an extra puff before sports.",
                "Take an extra one at bedtime.",
                "Take an extra if pain persists.",
                "Take an extra.")) {
            assertThat(conditions.hasDoseModification(text, 0, text.length())).as(text).isTrue();
            assertThat(conditions.findAdditionalDose(text, 0, text.length())).as(text).isNotNull();
        }

        for (String text : List.of(
                "Take an extra glass of water.",
                "Take an extra 2 glasses of water.",
                "Use an extra method of contraception for 7 days.",
                "Use an extra pillow at night.")) {
            assertThat(conditions.hasDoseModification(text, 0, text.length())).as(text).isFalse();
            assertThat(conditions.findAdditionalDose(text, 0, text.length())).as(text).isNull();
        }
    }

    @Test
    void shouldFindHoldsInLinearTime_whenManyHoldVerbsShareOneSentence() {
        String missedDose = "If you miss a dose " + "skip it and ".repeat(20_000);
        String placed = "hold the tablet under the tongue and ".repeat(20_000) + "hold if dizzy";

        assertTimeout(Duration.ofSeconds(2), () -> {
            // Past the look-back window the missed-dose condition no longer covers a hold verb.
            assertThat(conditions.hasDoseHold(missedDose, 0, missedDose.length())).isTrue();
            assertThat(conditions.hasDoseHold(placed, 0, placed.length())).isTrue();
        });
    }

    @Test
    void shouldReadConditionalRate_whenAScheduleFollowsAThreshold() {
        String conditional = "Take 1 tab daily; if BP > 140 take 1 tab BID";
        String advice = "Take 1 tab daily; if BP > 140 call the clinic";

        assertThat(conditions.hasConditionalRate(conditional, 0, conditional.length())).isTrue();
        assertThat(conditions.hasConditionalRate(advice, 0, advice.length())).isFalse();
    }

    @Test
    void shouldReportNegatedHoldOrModification_onlyWhenANegationGovernsIt() {
        for (String counselling : List.of("Do not skip doses.", "Never take an extra tablet.", "Do not chew or split the dose in half")) {
            assertThat(conditions.hasNegatedHoldOrModification(counselling)).as(counselling).isTrue();
        }
        for (String active : List.of("Skip the next dose.", "Double the dose if symptoms worsen.", "Take 1 tab daily")) {
            assertThat(conditions.hasNegatedHoldOrModification(active)).as(active).isFalse();
        }
    }
}
