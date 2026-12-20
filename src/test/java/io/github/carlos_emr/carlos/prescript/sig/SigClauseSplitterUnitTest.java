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

import io.github.carlos_emr.carlos.prescript.sig.SigClause.ClauseKind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

/**
 * Unit tests for {@link SigClauseSplitter} and {@link SigClause}.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigClauseSplitter segmentation and classification")
class SigClauseSplitterUnitTest {

    private final SigClauseSplitter splitter = SigClauseSplitter.DEFAULT;

    @Test
    void shouldClassifyAdministrationMonitoringSupplyAndTaperEndClauses() {
        List<SigClause> clauses = splitter.splitClauses(
                "Take 2 tabs daily x 5 days, then 1 tab daily x 5 days, then stop. (Check BP daily) Dispense 15 tablets.");

        assertThat(clauses).extracting(SigClause::kind)
                .containsExactly(
                        ClauseKind.ADMINISTRATION,
                        ClauseKind.ADMINISTRATION,
                        ClauseKind.TAPER_END_MARKER,
                        ClauseKind.MONITORING_FOLLOWUP,
                        ClauseKind.SUPPLY);
        assertThat(clauses.get(3).parenthesized()).isTrue();
    }

    @Test
    void shouldDetectActiveHoldsWhileIgnoringNegatedCounselingAndBreathHolds() {
        List<SigClause> activeHold = splitter.splitClauses("Take 1 tab daily x 30 days. Hold dose if SBP < 100.");
        assertThat(activeHold).anyMatch(SigClause::blocksAutoCalculation);

        List<SigClause> negatedHold = splitter.splitClauses(
                "Take 1 tab daily x 30 days. Do not skip doses. Do not double the dose.");
        assertThat(negatedHold).noneMatch(SigClause::blocksAutoCalculation);
        assertThat(negatedHold).anyMatch(SigClause::negated);

        List<SigClause> breathHold = splitter.splitClauses(
                "Inhale 2 puffs BID x 30 days. Hold breath for 10 seconds, then rinse mouth.");
        assertThat(breathHold).noneMatch(SigClause::blocksAutoCalculation);
        assertThat(splitter.hasMultipleDosingSteps("Inhale 2 puffs BID x 30 days. Hold breath for 10 seconds, then rinse mouth."))
                .isFalse();
    }

    @Test
    void shouldDetectDoseModificationsAndDistinguishNegatedExtraDoseAdvice() {
        List<SigClause> activeMod = splitter.splitClauses("Take 1 tab daily x 30 days; double the dose if symptoms worsen.");
        assertThat(activeMod).anyMatch(c -> c.kind() == ClauseKind.MODIFICATION && c.blocksAutoCalculation());

        List<SigClause> negatedMod = splitter.splitClauses("Take 1 tab daily x 30 days. Never take an extra tablet.");
        assertThat(negatedMod).noneMatch(SigClause::blocksAutoCalculation);
    }

    @Test
    void shouldRecognizeQualifiedVitalThresholdsWithoutConfusingHoursForHeartRate() {
        assertThat(splitter.findMeasurementCondition("Take 1 tab daily; if SBP sitting < 100 hold")).isNotNull();
        assertThat(splitter.findMeasurementCondition("Take 1 tab daily; if HR < 55 hold")).isNotNull();
        assertThat(splitter.findMeasurementCondition("Wait 4 hr > 2 meals")).isNull();
    }

    @Test
    void shouldStripMonitoringAsidesAndCommaJoinedTestSuppliesCleanly() {
        String admin = splitter.administrationText("Take 1 tab BID (check BP sitting twice daily) x 14 days");
        assertThat(admin).doesNotContain("check BP");
        assertThat(admin).contains("BID").contains("14 days");

        String dosing = splitter.dosingClause("Take 1 tab daily x 30 days, use 1 blood glucose strip QID");
        assertThat(dosing).doesNotContain("QID");

        String stripUse = splitter.administrationText("Use 1 blood glucose test strip to check blood glucose QID x 30 days");
        assertThat(stripUse).contains("QID").contains("30 days");
    }

    @Test
    @DisplayName("should keep a course in the dosing clause when a dotted schedule abbreviation precedes it")
    void shouldKeepCourseInDosingClause_whenDottedScheduleAbbreviationPrecedesIt() {
        for (String sig : List.of(
                "Take 1 tab b.i.d. for 7 days",
                "Take 1 tab t.i.d. x 7 days",
                "Take 1 tab p.r.n. for pain x 7 days",
                "Instill 1 drop o.u. for 7 days")) {
            assertThat(splitter.splitClauses(sig)).as(sig)
                    .singleElement()
                    .satisfies(clause -> {
                        assertThat(clause.kind()).isEqualTo(ClauseKind.ADMINISTRATION);
                        assertThat(clause.text()).isEqualTo(sig);
                    });
        }
    }

    @Test
    @DisplayName("should still end the sentence after a dotted abbreviation when a new instruction follows")
    void shouldSplitSentence_whenNewInstructionFollowsDottedAbbreviation() {
        assertThat(splitter.splitClauses("Take 1 tab b.i.d. Check BP weekly."))
                .extracting(SigClause::kind)
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.MONITORING_FOLLOWUP);
        assertThat(splitter.splitClauses("Take 1 tab b.i.d. Take 2 tabs at bedtime x 7 days"))
                .extracting(SigClause::kind)
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.ADMINISTRATION);
        assertThat(splitter.splitClauses("Take 1 tab q.a.m. Take with food."))
                .extracting(SigClause::kind)
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.COUNSELING);
    }

    @Test
    @DisplayName("should classify a later labelled ceiling, total or strength as a note, not a dose")
    void shouldClassifyLabelledNotes_whenALaterSentenceOpensWithALabel() {
        assertThat(splitter.splitClauses("Take 2 tablets PO QID x 5 days. Max. 8 tablets/day"))
                .extracting(SigClause::kind)
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.DAILY_LIMIT);
        assertThat(splitter.splitClauses("Take 1 tablet PO BID x 7 days. Total: 14 tablets"))
                .extracting(SigClause::kind)
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.SUPPLY);
        assertThat(splitter.splitClauses("Take 1 tablet PO BID x 7 days. Strength: 500 mg"))
                .extracting(SigClause::kind)
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.COUNSELING);
        for (String note : List.of("Max. 8 tablets/day", "Maximum: 2 tablets per 24 hours.", "Total: 14 tablets",
                "Strength: 500 mg")) {
            assertThat(splitter.hasLaterSentenceDose("Take 1 tablet PO Q6H x 5 days. " + note)).as(note).isFalse();
        }
        assertThat(splitter.hasLaterSentenceDose("Take 1 tab PO BID x 7 days. Take 2 tabs QHS x 7 days")).isTrue();
        assertThat(splitter.hasLaterSentenceDose("Take 1 tab PO BID x 7 days. Max. 8 tablets/day. Take 2 tabs QHS"))
                .isTrue();
    }

    @Test
    @DisplayName("should keep as needed in the same sentence after a dotted schedule abbreviation, in any case")
    void shouldContinueSentence_whenAsNeededFollowsDottedAbbreviation() {
        for (String sig : List.of("Take 1 tab b.i.d. PRN x 3 days", "Take 1 tab b.i.d. P.R.N. x 3 days",
                "Take 1 tab b.i.d. prn x 3 days")) {
            assertThat(splitter.firstSentenceBreak(sig, 0, sig.length())).as(sig).isEqualTo(-1);
        }
        String newInstruction = "Take 1 tab b.i.d. Check BP weekly";
        assertThat(splitter.firstSentenceBreak(newInstruction, 0, newInstruction.length()))
                .isEqualTo(newInstruction.indexOf(". C"));
    }

    @Test
    @DisplayName("should end the sentence after a dotted abbreviation when a dose follows the as-needed word")
    void shouldEndSentence_whenADoseFollowsAsNeededAfterADottedAbbreviation() {
        for (String sig : List.of("Take 1 tab b.i.d. PRN Take 2 tabs at bedtime x 7 days",
                "Take 1 tab b.i.d. PRN Instill 2 drops OU at bedtime",
                "Take 1 tab b.i.d. prn take 2 tabs at bedtime x 7 days")) {
            assertThat(splitter.firstSentenceBreak(sig, 0, sig.length())).as(sig).isEqualTo(sig.indexOf(". "));
            assertThat(splitter.hasLaterSentenceDose(sig)).as(sig).isTrue();
        }
        String asNeededAtEnd = "Take 1 tab b.i.d. PRN";
        assertThat(splitter.firstSentenceBreak(asNeededAtEnd, 0, asNeededAtEnd.length())).isEqualTo(-1);
    }

    @Test
    @DisplayName("should read a supply range after a label as a supply, and one amount after a colon as a dose")
    void shouldFindNoAdditionalDose_whenALabelOpensASupplyRange() {
        String range = "Take as directed\nQty:30-60 tablets Repeats:0";
        assertThat(splitter.findAdditionalDose(range, 16, range.length())).isNull();
        String single = "Take daily and record Qty:30 tabs";
        assertThat(splitter.findAdditionalDose(single, 16, single.length())).isNotNull();
    }

    @Test
    @DisplayName("should read a dose after a labelled note's comma only when it starts with an administration verb")
    void shouldFindLaterSentenceDose_whenADoseFollowsALabelledNoteAfterAComma() {
        assertThat(splitter.hasLaterSentenceDose("Take 1 tab PO BID x 7 days. Max. 4 tabs/day, take 2 tabs at bedtime"))
                .isTrue();
        assertThat(splitter.hasLaterSentenceDose("Take 1 tab PO BID x 7 days. Max. 4,000 mg/day; take 2 tabs at bedtime"))
                .isTrue();
        for (String sig : List.of(
                "Take 1 tab PO BID x 7 days. Max. 4 tabs/day, with food",
                "Take 1 tab PO BID x 7 days. Max. 4 tabs/day; with food",
                "Take 1 tab PO BID x 7 days. Max. 4 tabs/day, 1 tab at a time",
                "Take 1 tab PO BID x 7 days. Max. 8 tablets/day, 2 tablets per dose",
                "Take 1 tab PO BID x 7 days. Max. 4 tabs/day, 2 tabs at bedtime",
                "Take 1-2 tabs PO Q6H PRN pain x 5 days. Max. 4,000 mg/day",
                "Take 1-2 tabs PO Q6H PRN pain x 5 days. Max: 4,000 mg per day",
                "Take 1 tab PO BID x 7 days. Total: 1,000 tablets")) {
            assertThat(splitter.hasLaterSentenceDose(sig)).as(sig).isFalse();
        }
    }

    @Test
    @DisplayName("should recognize the end of a course when stop is followed by an exclamation mark or semicolon")
    void shouldRecognizeTaperEnd_whenStopEndsWithOtherPunctuation() {
        for (String sig : List.of(
                "Take 1 tab daily for 7 days then stop!",
                "Take 1 tab daily for 7 days, then stop;",
                "Take 1 tab daily for 7 days, then stop.")) {
            assertThat(splitter.splitClauses(sig)).as(sig)
                    .extracting(SigClause::kind)
                    .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.TAPER_END_MARKER);
            assertThat(splitter.hasMultipleDosingSteps(sig)).as(sig).isFalse();
        }
    }

    @Test
    @DisplayName("should treat every verb of a coordinated list as negated by the one negation before it")
    void shouldNegateEveryCoordinatedVerb_whenOneNegationGovernsTheList() {
        for (String sig : List.of(
                "Take 1 tab daily x 7 days. Do not chew or split the dose in half",
                "Take 1 tab daily x 7 days. Do not crush, chew or double the dose",
                "Take 1 tab daily x 7 days. Never crush or chew or split the dose in half")) {
            List<SigClause> clauses = splitter.splitClauses(sig);

            assertThat(clauses).as(sig).noneMatch(SigClause::blocksAutoCalculation);
            assertThat(clauses.get(1).kind()).as(sig).isEqualTo(ClauseKind.COUNSELING);
            assertThat(clauses.get(1).negated()).as(sig).isTrue();
        }
    }

    @Test
    @DisplayName("should keep a dose modification active when the negation does not reach it")
    void shouldKeepModificationActive_whenNegationDoesNotGovernIt() {
        for (String sig : List.of(
                "Take 1 tab daily x 7 days. Do not chew; split the dose in half",
                "Take 1 tab daily x 7 days. Do not chew. Double the dose",
                "Take 1 tab daily x 7 days. Chew or split the dose in half",
                "Take 1 tab daily x 7 days. Or split the dose in half",
                "Take 1 tab daily x 7 days. Do not take with milk or double the dose",
                // A list longer than the bounded look-back is left for the prescriber to confirm.
                "Take 1 tab daily x 7 days. Do not crush, chew, break, cut, open, dissolve, suck or split the dose in half")) {
            assertThat(splitter.splitClauses(sig)).as(sig)
                    .anyMatch(clause -> clause.kind() == ClauseKind.MODIFICATION && clause.blocksAutoCalculation());
        }
    }

    @Test
    void shouldSplitLongAdversarialInputInLinearTime() {
        String longText = "Take 1 tab p.o. daily x 7 days. ".repeat(1500) + ",".repeat(4000);
        List<SigClause> clauses = assertTimeout(Duration.ofSeconds(1), () -> splitter.splitClauses(longText));
        assertThat(clauses).hasSize(1500);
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
            assertThat(splitter.hasDoseHold(text, 0, text.length())).as(text).isFalse();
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
            assertThat(splitter.hasDoseHold(text, 0, text.length())).as(text).isTrue();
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
            assertThat(splitter.hasDoseHold(text, 0, text.length())).as(text).isFalse();
        }

        // The missed-dose condition covers its own sentence only.
        for (String text : List.of(
                "If you miss a dose, skip it. Hold the next dose.",
                "If you miss a dose call the office; skip it on dialysis days.",
                "Skip the next dose.")) {
            assertThat(splitter.hasDoseHold(text, 0, text.length())).as(text).isTrue();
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
            assertThat(splitter.hasDoseModification(text, 0, text.length())).as(text).isTrue();
            assertThat(splitter.findAdditionalDose(text, 0, text.length())).as(text).isNotNull();
        }

        for (String text : List.of(
                "Take an extra glass of water.",
                "Take an extra 2 glasses of water.",
                "Use an extra method of contraception for 7 days.",
                "Use an extra pillow at night.")) {
            assertThat(splitter.hasDoseModification(text, 0, text.length())).as(text).isFalse();
            assertThat(splitter.findAdditionalDose(text, 0, text.length())).as(text).isNull();
        }
    }

    @Test
    void shouldFindHoldsInLinearTime_whenManyHoldVerbsShareOneSentence() {
        String missedDose = "If you miss a dose " + "skip it and ".repeat(20_000);
        String placed = "hold the tablet under the tongue and ".repeat(20_000) + "hold if dizzy";

        assertTimeout(Duration.ofSeconds(2), () -> {
            // Past the look-back window the missed-dose condition no longer covers a hold verb.
            assertThat(splitter.hasDoseHold(missedDose, 0, missedDose.length())).isTrue();
            assertThat(splitter.hasDoseHold(placed, 0, placed.length())).isTrue();
        });
    }
}
