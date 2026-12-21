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

import io.github.carlos_emr.carlos.prescript.sig.SigClauseSplitter.ClauseKind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

/**
 * Unit tests for {@link SigClauseSplitter}: its sentence rule, the role it gives a sentence
 * ({@link SigClauseSplitter#classifyClause}) and the administration text it isolates.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigClauseSplitter segmentation and classification")
class SigClauseSplitterUnitTest {

    private final SigClauseSplitter splitter = SigClauseSplitter.DEFAULT;

    /** The roles of {@code sentences}, each read with the tokens of one lexer pass over it alone. */
    private List<ClauseKind> kinds(String... sentences) {
        return Arrays.stream(sentences)
                .map(sentence -> splitter.classifyClause(sentence, SigLexer.DEFAULT.tokenize(sentence, LexContext.NONE)))
                .toList();
    }

    /** Whether a sentence of this role stops the suggested quantity on its own: an active hold or dose change. */
    private static boolean blocksAutoCalculation(ClauseKind kind) {
        return kind == ClauseKind.HOLD || kind == ClauseKind.MODIFICATION;
    }

    /** Whether a later sentence of {@code dosing}, read with the tokens of one lexer pass over it, adds a dose. */
    private boolean hasLaterSentenceDose(String dosing) {
        return splitter.laterDoseSentenceBreak(dosing, SigLexer.DEFAULT.tokenize(dosing, LexContext.NONE)) >= 0;
    }

    @Test
    @DisplayName("should read a dotted site without the full stop that ends its sentence")
    void shouldHoldADottedToken_withoutTheFullStopThatEndsItsClause() {
        String text = "Take 1 tab daily. Instill 1 gtt O.U. Take 2 tabs daily";
        SigToken dotted = SigLexer.DEFAULT.tokenize(text, LexContext.NONE).stream()
                .filter(token -> token.text().equals("O.U."))
                .findFirst().orElseThrow();

        assertThat(SigLexer.withoutClosingStop(dotted)).singleElement().satisfies(token -> {
            assertThat(token.text()).isEqualTo("O.U");
            assertThat(token.end()).isEqualTo(text.indexOf(". T"));
        });
        // The second sentence, which ends at the stop after O.U, is read as a dose with O.U held without it.
        assertThat(splitter.laterDoseSentenceBreak(text, SigLexer.DEFAULT.tokenize(text, LexContext.NONE)))
                .isEqualTo(text.indexOf(". I"));
    }

    @Test
    @DisplayName("should end no dosing sentence at a full stop before whitespace that is not ASCII")
    void shouldEndAClauseOnly_atAFullStopBeforeOtherWhitespace() {
        String text = "Take 1 tab BID x 7 days.\u2003Take 2 tabs QHS x 7 days";

        assertThat(splitter.firstSentenceBreak(text, 0, text.length())).isEqualTo(-1);
        assertThat(kinds("Take 1 tab BID x 7 days", "Take 2 tabs QHS x 7 days"))
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.ADMINISTRATION);
        assertThat(hasLaterSentenceDose(text)).isFalse();
    }

    @Test
    void shouldClassifyAdministrationMonitoringAndSupplyClauses_besideATaperEndMarker() {
        assertThat(kinds("Take 2 tabs daily x 5 days", "1 tab daily x 5 days", "Check BP daily", "Dispense 15 tablets"))
                .containsExactly(
                        ClauseKind.ADMINISTRATION,
                        ClauseKind.ADMINISTRATION,
                        ClauseKind.MONITORING_FOLLOWUP,
                        ClauseKind.SUPPLY);
        assertThat(splitter.isTaperEndMarker("stop")).isTrue();
        assertThat(splitter.hasMultipleDosingSteps(
                "Take 2 tabs daily x 5 days, then 1 tab daily x 5 days, then stop. (Check BP daily) Dispense 15 tablets."))
                .isTrue();
    }

    @Test
    void shouldDetectActiveHolds_whileIgnoringNegatedCounselingAndBreathHolds() {
        assertThat(kinds("Take 1 tab daily x 30 days", "Hold dose if SBP < 100"))
                .anyMatch(SigClauseSplitterUnitTest::blocksAutoCalculation);

        assertThat(kinds("Take 1 tab daily x 30 days", "Do not skip doses", "Do not double the dose"))
                .noneMatch(SigClauseSplitterUnitTest::blocksAutoCalculation);

        assertThat(kinds("Inhale 2 puffs BID x 30 days", "Hold breath for 10 seconds, then rinse mouth"))
                .noneMatch(SigClauseSplitterUnitTest::blocksAutoCalculation);
        assertThat(splitter.hasMultipleDosingSteps("Inhale 2 puffs BID x 30 days. Hold breath for 10 seconds, then rinse mouth."))
                .isFalse();
    }

    @Test
    void shouldDetectDoseModifications_butNotNegatedExtraDoseAdvice() {
        assertThat(kinds("Take 1 tab daily x 30 days", "double the dose if symptoms worsen"))
                .contains(ClauseKind.MODIFICATION);

        assertThat(kinds("Take 1 tab daily x 30 days", "Never take an extra tablet"))
                .noneMatch(SigClauseSplitterUnitTest::blocksAutoCalculation);
    }

    @Test
    void shouldStripMonitoringAsidesAndCommaJoinedTestSupplies_fromTheStepText() {
        String admin = splitter.administrationText("Take 1 tab BID (check BP sitting twice daily) x 14 days");
        assertThat(admin).doesNotContain("check BP");
        assertThat(admin).contains("BID").contains("14 days");

        String dosing = splitter.dosingClause("Take 1 tab daily x 30 days, use 1 blood glucose strip QID");
        assertThat(dosing).doesNotContain("QID");

        String stripUse = splitter.administrationText("Use 1 blood glucose test strip to check blood glucose QID x 30 days");
        assertThat(stripUse).contains("QID").contains("30 days");
    }

    @Test
    @DisplayName("should keep a course in the dosing sentence when a dotted schedule abbreviation precedes it")
    void shouldKeepCourseInDosingClause_whenDottedScheduleAbbreviationPrecedesIt() {
        for (String sig : List.of(
                "Take 1 tab b.i.d. for 7 days",
                "Take 1 tab t.i.d. x 7 days",
                "Take 1 tab p.r.n. for pain x 7 days",
                "Instill 1 drop o.u. for 7 days")) {
            assertThat(splitter.firstSentenceBreak(sig, 0, sig.length())).as(sig).isEqualTo(-1);
            assertThat(kinds(sig)).as(sig).containsExactly(ClauseKind.ADMINISTRATION);
        }
    }

    @Test
    @DisplayName("should still end the sentence after a dotted abbreviation when a new instruction follows")
    void shouldSplitSentence_whenNewInstructionFollowsDottedAbbreviation() {
        for (String sig : List.of("Take 1 tab b.i.d. Check BP weekly.", "Take 1 tab b.i.d. Take 2 tabs at bedtime x 7 days",
                "Take 1 tab q.a.m. Take with food.")) {
            assertThat(splitter.firstSentenceBreak(sig, 0, sig.length())).as(sig).isEqualTo(sig.indexOf(". ", 13));
        }
        assertThat(kinds("Take 1 tab b.i.d", "Check BP weekly"))
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.MONITORING_FOLLOWUP);
        assertThat(kinds("Take 1 tab b.i.d", "Take 2 tabs at bedtime x 7 days"))
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.ADMINISTRATION);
        assertThat(kinds("Take 1 tab q.a.m", "Take with food"))
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.COUNSELING);
    }

    @Test
    @DisplayName("should classify a later labelled ceiling, total or strength as a note, not a dose")
    void shouldClassifyLabelledNotes_whenALaterSentenceOpensWithALabel() {
        assertThat(kinds("Take 2 tablets PO QID x 5 days", "Max. 8 tablets/day"))
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.DAILY_LIMIT);
        assertThat(kinds("Take 1 tablet PO BID x 7 days", "Total: 14 tablets"))
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.SUPPLY);
        assertThat(kinds("Take 1 tablet PO BID x 7 days", "Strength: 500 mg"))
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.COUNSELING);
        for (String note : List.of("Max. 8 tablets/day", "Maximum: 2 tablets per 24 hours.", "Total: 14 tablets",
                "Strength: 500 mg")) {
            assertThat(hasLaterSentenceDose("Take 1 tablet PO Q6H x 5 days. " + note)).as(note).isFalse();
        }
        assertThat(hasLaterSentenceDose("Take 1 tab PO BID x 7 days. Take 2 tabs QHS x 7 days")).isTrue();
        assertThat(hasLaterSentenceDose("Take 1 tab PO BID x 7 days. Max. 8 tablets/day. Take 2 tabs QHS"))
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
            assertThat(hasLaterSentenceDose(sig)).as(sig).isTrue();
        }
        String asNeededAtEnd = "Take 1 tab b.i.d. PRN";
        assertThat(splitter.firstSentenceBreak(asNeededAtEnd, 0, asNeededAtEnd.length())).isEqualTo(-1);
    }

    @Test
    @DisplayName("should read a dose after a labelled note's comma only when it starts with an administration verb")
    void shouldFindLaterSentenceDose_whenADoseFollowsALabelledNoteAfterAComma() {
        assertThat(hasLaterSentenceDose("Take 1 tab PO BID x 7 days. Max. 4 tabs/day, take 2 tabs at bedtime"))
                .isTrue();
        assertThat(hasLaterSentenceDose("Take 1 tab PO BID x 7 days. Max. 4,000 mg/day; take 2 tabs at bedtime"))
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
            assertThat(hasLaterSentenceDose(sig)).as(sig).isFalse();
        }
    }

    @Test
    @DisplayName("should recognize the end of a course when stop is followed by an exclamation mark or semicolon")
    void shouldRecognizeTaperEnd_whenStopEndsWithOtherPunctuation() {
        for (String sig : List.of(
                "Take 1 tab daily for 7 days then stop!",
                "Take 1 tab daily for 7 days, then stop;",
                "Take 1 tab daily for 7 days, then stop.")) {
            assertThat(splitter.splitTaperSteps(sig)).as(sig).hasSize(2)
                    .satisfies(steps -> assertThat(splitter.isTaperEndMarker(steps.get(1))).as(sig).isTrue());
            assertThat(splitter.hasMultipleDosingSteps(sig)).as(sig).isFalse();
        }
    }

    @Test
    @DisplayName("should treat every verb of a coordinated list as negated by the one negation before it")
    void shouldNegateEveryCoordinatedVerb_whenOneNegationGovernsTheList() {
        for (String note : List.of(
                "Do not chew or split the dose in half",
                "Do not crush, chew or double the dose",
                "Never crush or chew or split the dose in half")) {
            assertThat(kinds("Take 1 tab daily x 7 days", note)).as(note)
                    .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.COUNSELING);
        }
    }

    @Test
    @DisplayName("should keep a dose modification active when the negation does not reach it")
    void shouldKeepModificationActive_whenNegationDoesNotGovernIt() {
        for (String[] sentences : List.of(
                new String[] {"Take 1 tab daily x 7 days", "Do not chew", "split the dose in half"},
                new String[] {"Take 1 tab daily x 7 days", "Do not chew", "Double the dose"},
                new String[] {"Take 1 tab daily x 7 days", "Chew or split the dose in half"},
                new String[] {"Take 1 tab daily x 7 days", "Or split the dose in half"},
                new String[] {"Take 1 tab daily x 7 days", "Do not take with milk or double the dose"},
                // A list longer than the bounded look-back is left for the prescriber to confirm.
                new String[] {"Take 1 tab daily x 7 days",
                    "Do not crush, chew, break, cut, open, dissolve, suck or split the dose in half"})) {
            assertThat(kinds(sentences)).as(String.join(". ", sentences)).contains(ClauseKind.MODIFICATION);
        }
    }

    @Test
    void shouldSplitLongAdversarialInput_inLinearTime() {
        String longText = "Take 1 tab p.o. daily x 7 days. ".repeat(1500) + ",".repeat(4000);
        int breaks = assertTimeout(Duration.ofSeconds(1), () -> {
            int count = 0;
            for (int at = splitter.firstSentenceBreak(longText, 0, longText.length()); at >= 0;
                    at = splitter.firstSentenceBreak(longText, at + 1, longText.length())) {
                count++;
            }
            return count;
        });
        assertThat(breaks).isEqualTo(1500);
        assertTimeout(Duration.ofSeconds(1), () -> hasLaterSentenceDose(longText));
    }

    @Test
    void shouldClassifyTestSuppliesAndUnlabelledCeilings_asNotesThatAddNoDose() {
        assertThat(kinds("Use 1 test strip daily", "Use test strips daily"))
                .containsExactly(ClauseKind.TEST_SUPPLY, ClauseKind.TEST_SUPPLY);
        assertThat(kinds("Do not exceed 8 tabs per day", "Up to 8 tabs daily", "No more than 8 tabs per day"))
                .containsOnly(ClauseKind.DAILY_LIMIT);
    }
}
