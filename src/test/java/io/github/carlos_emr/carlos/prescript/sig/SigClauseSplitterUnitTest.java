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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.ArrayList;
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

    /** The clauses of {@code text}, read with the tokens of one lexer pass over it. */
    private List<SigClause> clauses(String text) {
        return splitter.splitClauses(text, SigLexer.DEFAULT.tokenize(text, LexContext.NONE));
    }

    /** Whether a later sentence of {@code dosing}, read with the tokens of one lexer pass over it, adds a dose. */
    private boolean hasLaterSentenceDose(String dosing) {
        return splitter.laterDoseSentenceBreak(dosing, SigLexer.DEFAULT.tokenize(dosing, LexContext.NONE)) >= 0;
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Take 1 tab. PO BID x 7 days. Take with food.",
        "Take 2 tablets PO QID x 5 days. Max. 8 tablets/day",
        "Instill 1 gtt O.U. b.i.d. x 7 days; then stop",
        "Take 1 tab BID x 7 days (hold if SBP < 100). Check BP weekly"
    })
    void shouldEndClauses_atEverySentenceBreakTheParserUses(String text) {
        SigClauseSplitter splitter = SigClauseSplitter.DEFAULT;
        List<SigClause> clauses = splitter.splitClauses(text, SigLexer.DEFAULT.tokenize(text, LexContext.NONE));
        for (int at = splitter.firstSentenceBreak(text, 0, text.length()); at >= 0;
                at = splitter.firstSentenceBreak(text, at + 1, text.length())) {
            int breakAt = at;
            assertThat(clauses).as("break at %d", breakAt)
                    .noneMatch(c -> !c.parenthesized() && c.start() < breakAt && c.end() > breakAt + 1);
        }
    }

    @Test
    @DisplayName("should take each clause's words from the tokens it is given, with spans counted from the clause")
    void shouldReadEachClause_withTheTokensItIsGiven() {
        String text = "Take 1 tab BID x 7 days. Instill 1 drop os at bedtime";
        List<SigToken> plain = SigLexer.DEFAULT.tokenize(text, LexContext.NONE);
        List<SigToken> eye = SigLexer.DEFAULT.tokenize(text, new LexContext(true, true, false));

        List<SigClause> asWords = splitter.splitClauses(text, plain);
        List<SigClause> asSites = splitter.splitClauses(text, eye);

        assertThat(asWords.get(1).tokens()).anySatisfy(token -> {
            assertThat(token.text()).isEqualTo("os");
            assertThat(token.kind()).isEqualTo(SigToken.Kind.WORD);
        });
        assertThat(asSites.get(1).tokens()).anySatisfy(token -> {
            assertThat(token.text()).isEqualTo("os");
            assertThat(token.kind()).isEqualTo(SigToken.Kind.EYE_SITE);
        });
        SigClause second = asSites.get(1);
        assertThat(second.tokens()).allSatisfy(token -> assertThat(second.text().substring(token.start(), token.end()))
                .isEqualTo(token.text()));
        assertThat(splitter.splitClauses(text, List.of())).isEmpty();
    }

    @Test
    @DisplayName("should lay out the clause spans it splits, so each clause can be lexed alone")
    void shouldHoldEachClauseExactlyAsLexedAlone_whenGivenTheTokensOfItsSpans() {
        String text = "Check BP per O.S. Take 1 tab daily (2 drops), then stop. HR ou one";
        LexContext blank = new LexContext(false, false, true);
        List<SigToken> perSpan = new ArrayList<>();
        for (SigClauseSplitter.ClauseSpan span : splitter.clauseSpans(text)) {
            for (SigToken token : SigLexer.DEFAULT.tokenize(text.substring(span.start(), span.end()), blank)) {
                perSpan.add(new SigToken(token.kind(), token.text(), token.normalized(),
                        span.start() + token.start(), span.start() + token.end()));
            }
        }

        List<SigClause> clauses = splitter.splitClauses(text, perSpan);

        assertThat(splitter.clauseSpans(text)).extracting(SigClauseSplitter.ClauseSpan::start)
                .containsExactlyElementsOf(clauses.stream().map(SigClause::start).toList());
        assertThat(clauses).extracting(SigClause::parenthesized).containsExactly(false, false, true, false, false);
        assertThat(clauses).allSatisfy(clause -> assertThat(clause.tokens())
                .isEqualTo(SigLexer.DEFAULT.tokenize(clause.text(), blank)));
        assertThat(clauses.get(4).tokens()).filteredOn(token -> token.text().equals("ou"))
                .singleElement().extracting(SigToken::kind).isEqualTo(SigToken.Kind.WORD);
        assertThat(splitter.clauseSpans(" \n ")).isEmpty();
    }

    @Test
    @DisplayName("should hold a dotted site without the full stop that ends its clause")
    void shouldHoldADottedToken_withoutTheFullStopThatEndsItsClause() {
        String text = "Instill 1 gtt O.U. Take 2 tabs daily";

        List<SigClause> clauses = clauses(text);

        assertThat(clauses).extracting(SigClause::text).containsExactly("Instill 1 gtt O.U", "Take 2 tabs daily");
        assertThat(clauses.get(0).tokens()).last().satisfies(token -> {
            assertThat(token.text()).isEqualTo("O.U");
            assertThat(token.end()).isEqualTo(clauses.get(0).text().length());
        });
    }

    @Test
    @DisplayName("should end a clause, but no dosing sentence, at a full stop before whitespace that is not ASCII")
    void shouldEndAClauseOnly_atAFullStopBeforeOtherWhitespace() {
        String text = "Take 1 tab BID x 7 days.\u2003Take 2 tabs QHS x 7 days";

        assertThat(splitter.firstSentenceBreak(text, 0, text.length())).isEqualTo(-1);
        assertThat(clauses(text)).extracting(SigClause::kind)
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.ADMINISTRATION);
        assertThat(hasLaterSentenceDose(text)).isFalse();
    }

    @Test
    void shouldClassifyAdministrationMonitoringSupplyAndTaperEndClauses() {
        List<SigClause> clauses = clauses(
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
        List<SigClause> activeHold = clauses("Take 1 tab daily x 30 days. Hold dose if SBP < 100.");
        assertThat(activeHold).anyMatch(SigClause::blocksAutoCalculation);

        List<SigClause> negatedHold = clauses(
                "Take 1 tab daily x 30 days. Do not skip doses. Do not double the dose.");
        assertThat(negatedHold).noneMatch(SigClause::blocksAutoCalculation);
        assertThat(negatedHold).anyMatch(SigClause::negated);

        List<SigClause> breathHold = clauses(
                "Inhale 2 puffs BID x 30 days. Hold breath for 10 seconds, then rinse mouth.");
        assertThat(breathHold).noneMatch(SigClause::blocksAutoCalculation);
        assertThat(splitter.hasMultipleDosingSteps("Inhale 2 puffs BID x 30 days. Hold breath for 10 seconds, then rinse mouth."))
                .isFalse();
    }

    @Test
    void shouldDetectDoseModificationsAndDistinguishNegatedExtraDoseAdvice() {
        List<SigClause> activeMod = clauses("Take 1 tab daily x 30 days; double the dose if symptoms worsen.");
        assertThat(activeMod).anyMatch(c -> c.kind() == ClauseKind.MODIFICATION && c.blocksAutoCalculation());

        List<SigClause> negatedMod = clauses("Take 1 tab daily x 30 days. Never take an extra tablet.");
        assertThat(negatedMod).noneMatch(SigClause::blocksAutoCalculation);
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
    void shouldReportWhereTheDispensingScheduleStood_whenTheAdministrationTextSetsItAside() {
        String sig = "Take 1 tablet BID x 3 days (dispense 8 tablets for 5 days)";
        assertThat(splitter.administrationText(sig)).isEqualTo("Take 1 tablet BID x 3 days (  for 5 days)");
        assertThat(splitter.dispensedCourseStart(sig)).isEqualTo(28);
        assertThat(splitter.dispensedCourseStart("Take 1 tablet BID x 3 days")).isEqualTo(-1);
        assertThat(splitter.dispensedCourseStart("")).isEqualTo(-1);
    }

    @Test
    @DisplayName("should keep a course in the dosing clause when a dotted schedule abbreviation precedes it")
    void shouldKeepCourseInDosingClause_whenDottedScheduleAbbreviationPrecedesIt() {
        for (String sig : List.of(
                "Take 1 tab b.i.d. for 7 days",
                "Take 1 tab t.i.d. x 7 days",
                "Take 1 tab p.r.n. for pain x 7 days",
                "Instill 1 drop o.u. for 7 days")) {
            assertThat(clauses(sig)).as(sig)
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
        assertThat(clauses("Take 1 tab b.i.d. Check BP weekly."))
                .extracting(SigClause::kind)
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.MONITORING_FOLLOWUP);
        assertThat(clauses("Take 1 tab b.i.d. Take 2 tabs at bedtime x 7 days"))
                .extracting(SigClause::kind)
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.ADMINISTRATION);
        assertThat(clauses("Take 1 tab q.a.m. Take with food."))
                .extracting(SigClause::kind)
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.COUNSELING);
    }

    @Test
    @DisplayName("should classify a later labelled ceiling, total or strength as a note, not a dose")
    void shouldClassifyLabelledNotes_whenALaterSentenceOpensWithALabel() {
        assertThat(clauses("Take 2 tablets PO QID x 5 days. Max. 8 tablets/day"))
                .extracting(SigClause::kind)
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.DAILY_LIMIT);
        assertThat(clauses("Take 1 tablet PO BID x 7 days. Total: 14 tablets"))
                .extracting(SigClause::kind)
                .containsExactly(ClauseKind.ADMINISTRATION, ClauseKind.SUPPLY);
        assertThat(clauses("Take 1 tablet PO BID x 7 days. Strength: 500 mg"))
                .extracting(SigClause::kind)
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
            assertThat(clauses(sig)).as(sig)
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
            List<SigClause> clauses = clauses(sig);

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
            assertThat(clauses(sig)).as(sig)
                    .anyMatch(clause -> clause.kind() == ClauseKind.MODIFICATION && clause.blocksAutoCalculation());
        }
    }

    @Test
    void shouldSplitLongAdversarialInputInLinearTime() {
        String longText = "Take 1 tab p.o. daily x 7 days. ".repeat(1500) + ",".repeat(4000);
        List<SigClause> clauses = assertTimeout(Duration.ofSeconds(1), () -> clauses(longText));
        assertThat(clauses).hasSize(1500);
    }

}
