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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link SigPhraseParser}: which phrases a direction is made of, before anything is calculated.
 *
 * <p>{@link SigPhraseText} writes the phrases. A direction whose words all have a meaning ends without a doubt, which
 * is written in capitals with the words in question.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigPhraseParser: the parts of a direction")
class SigPhraseParserUnitTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab PO BID x 7 days                | take; 1 tablet; route PO; BID; 7 days",
        "Take 1-2 tabs q4-6h PRN                   | take; 1-2 tablet; q4-6h; as needed",
        "Take 2 to 1 tabs BID                      | take; 1-2 tablet reversed; BID",
        "Take 500 mg (1 tab) TID x 10 days         | take; 1 tablet of 500 milligram (total); TID; 10 days",
        "Take 2 x 500 mg tabs BID                  | take; 2 tablet of 500 milligram (each); BID",
        "Take 2 tabs (500 mg) BID                  | take; 2 tablet of 500 milligram (unsaid); BID",
        "Take 875/125 mg BID                       | take; 875/125 milligram; BID",
        "Take 5 mL (1 tsp) TID                     | take; 5 millilitre; TID",
        "Take 1500 mg daily in 3 divided doses     | take; 1500 milligram; OD; divided 1500 mg into 3",
        "Take 1500 mg daily divided into 3 doses   | take; 1500 milligram; OD; divided 1500 mg into 3",
        "Take 1500 mg/day divided TID              | take; 500 milligram; TID; divided 1500 mg into 3 TID",
        "Take 1500 mg/day ÷ TID                    | take; 500 milligram; TID; divided 1500 mg into 3 TID",
        "Take 6 tabs daily in divided doses BID    | take; 3 tablet; BID; divided 6 TABLET into 2 BID",
        "Take 5 tabs daily divided BID   | take; 5 tablet; OD; divided 5 TABLET into 2 BID",
        "Inject 1 shot IM monthly x 3 months       | inject; 1 vial; route IM; Q1Month; 90 days",
        "1 auto-injector SC weekly x 4 weeks       | 1 vial; route SC; Q1Week; 28 days",
        "Apply to affected area BID                | apply; on the body; BID",
        "2 puffs INH q4h PRN                       | 2 puff; route INH; q4h; as needed",
        "10 units SC at bedtime                    | 10 international unit; route SC; QHS",
        "Mix 17 g in 250 mL of water and drink daily | mix; 17 gram; route PO; OD",
        "Take 1 comprimé 3 fois par jour pendant 10 jours | take; 1 tablet; TID; 10 days"
    })
    void shouldReadDoseScheduleAndLength_inWrittenOrder(String written, String expected) {
        assertThat(SigPhraseText.of(written, "")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "every 12 hours             | Q12H",
        "twice weekly x 4 weeks     | twice weekly; 28 days",
        "every other day at bedtime | every 2 days; QHS",
        "Mon, Wed and Fri           | 3 days weekly",
        "weekly on Sunday           | Q1Week; Q1Week",
        "BID 5 days per week        | BID; 5 days weekly",
        "every other week           | Q2Week",
        "at 8 am and 8 pm           | BID",
        "BID or TID                 | BID-TID",
        "biweekly                   | Q1Week BIWEEKLY",
        "stat                       | once",
        "every 5 minutes x 3 doses  | every 5 minutes; 3 doses",
        "weekly x 3 injections      | Q1Week; 3 doses",
        "q1.5-3h                    | q1.5-3h",
        "every 1 1/2 hours          | Q1.5H",
        "once within 72 hours       | once",
        "every single day           | OD",
        "q Mon and Thu              | 2 days weekly",
        "BID with food every day    | BID",
        "BID with a spacer each day | BID",
        "x 5 days starting on day 3 | 5 days",
        "TID with meals             | TID; with meals",
        "with each meal             | at every meal",
        "daily x 2/52               | OD; 14 days",
        "daily for 2 to 3 weeks     | OD; 21 days",
        "daily x 7 nights           | OD; 7 nights",
        "BID for a total of 10 days | BID; 10 days",
        "BID x 21 days q28d         | BID; 21 days of 28; 21 days in every period",
        "BID until finished         | BID",
        "daily for the next 4 days  | OD; 4 days",
        "BID, QS 30 days            | BID; comma; 30 days",
        "BID, treatment duration 10 days | BID; comma; 10 days",
        "every day of the week      | OD",
        "daily except weekends      | OD; 5 days weekly",
        "on Mon and Tue for 10 days starting Monday | 2 days weekly; 10 days; starting monday",
        "at waking                  | QAM",
        "daily at a fixed time      | OD",
        "every Monday and every Thursday | 2 days weekly",
        "weekly, same day each week | Q1Week; comma",
        "q2h for the day            | q2h; while awake"
    })
    void shouldReadHowOftenAndHowLong_inEveryWording(String written, String expected) {
        assertThat(SigPhraseText.of("Take 1 tab " + written, "TABLET")).isEqualTo("take; 1 tablet; " + expected);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "1 drop OD BID                              | 1 drop; right eye x1; BID",
        "1 drop OU BID                              | 1 drop; both eye x2; BID",
        "1 drop in each eye QID x 7 days            | 1 drop; each eye x2; QID; 7 days",
        "1 drop to the affected eye BID             | 1 drop; affected eye x1; BID",
        "1 drop OS BID, do not use in the right eye | 1 drop; left eye x1; BID; comma; not right eye x1",
        "2 drops total (1 in each eye) BID          | 2 drop; in total; bracket; 1; each eye x2; BID",
        "1 drop every 2 hours while awake           | 1 drop; Q2H; while awake",
        "1 spray in each nostril daily              | 1 spray; each nostril x2; OD"
    })
    void shouldReadThePlaces_ofDropsAndSprays(String written, String expected) {
        assertThat(SigPhraseText.of(written, "DROPS")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "2 tabs daily x 5 days, then 1 tab daily x 5 days | 2 tablet; OD; 5 days; comma; then; 1 tablet; OD; 5 days",
        "2 tabs as a loading dose, then 1 tab daily       | 2 tablet; loading dose; comma; then; 1 tablet; OD",
        "1 tab BID x 7 days then stop                     | 1 tablet; BID; 7 days; then; stop here",
        "1 tab BID x 7 days, then as directed | 1 tablet; BID; 7 days; comma; then; UNREAD_STEP \"then\"",
        "1 tab daily, 21 days on, 7 days off, x 3 cycles  | 1 tablet; OD; comma; 21 days of 28; comma; 3 cycles",
        "1 tab daily x 7 days, repeat in 14 days          | 1 tablet; OD; 7 days; comma; once more",
        "40 mg daily, decrease by 5 mg every 3 days until off | 40 milligram; OD; comma; less 5 milligram every 3 days",
        "1 tab BID and 2 tabs at bedtime                  | 1 tablet; BID; and; 2 tablet; QHS",
        "2 tabs BID or 1 tab QID                          | 2 tablet; BID; or; 1 tablet; QID",
        "Days 1-5: 2 tabs daily                           | for 5 days each; 2 tablet; OD"
    })
    void shouldSayHowStepsAreConnected_betweenTheirPhrases(String written, String expected) {
        assertThat(SigPhraseText.of(written, "TABLET")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "1 tab BID{0} -> {1}")
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {
        " x 10 doses|; 10 doses",
        ", max 4 tabs per day|; comma; max 4 tablet a day",
        ", max 2 tabs per dose|; comma; max 2 tablet a dose",
        " (max 3 g/day)|; bracket; max 3 gram a day",
        ", mitte 30|; comma; dispense 30 unstated",
        ". Dispense 60 tablets|; stop; dispense 60 tablet",
        " refills 3|",
        " if BP > 140|; on a condition"
    })
    void shouldReadLimitsAndCounts_besideTheDose(String written, String expected) {
        assertThat(SigPhraseText.of("1 tab BID" + written, "TABLET"))
                .isEqualTo("1 tablet; BID" + (expected == null ? "" : expected));
    }

    /** Advice, history, purposes and checks hold numbers and schedules that are not the dose's. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab BID for back pain x 14 days             | take; 1 tablet; BID; 14 days",
        "Take 1 tab BID (with food) x 14 days               | take; 1 tablet; BID; bracket; 14 days",
        "Take 1 tab BID with or without food                | take; 1 tablet; BID",
        "Take 1 tab BID, do not crush or chew               | take; 1 tablet; BID; comma",
        "Take 1 tab BID, avoid alcohol for 7 days           | take; 1 tablet; BID; comma",
        "Take 1 tab BID, skip 1 dose if dizzy               | take; 1 tablet; BID; comma",
        "Take 1 tab BID (was 2 tabs BID)                    | take; 1 tablet; BID; bracket",
        "Take 1 tab BID x 14 days. Check BP 3 times a week. | take; 1 tablet; BID; 14 days; stop",
        "Previously 2 tabs daily. Take 1 tab BID            | stop; take; 1 tablet; BID",
        "DIN 02123456. Take 1 tab BID                       | stop; take; 1 tablet; BID"
    })
    void shouldLeaveNoPhrase_forARemark(String written, String expected) {
        assertThat(SigPhraseText.of(written, "TABLET")).isEqualTo(expected);
    }

    /** The number of a file, a telephone or a step is not the number of tablets to hand out. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "1 tab BID. Rx #445566                     | 1 tablet; BID; stop",
        "1 tab BID Rx #4455                        | 1 tablet; BID",
        "Rx# 123456 1 tab BID                      | 1 tablet; BID",
        "1 tab BID. Call the pharmacy at #555-1234 | 1 tablet; BID; stop",
        "Step #1: 1 tab BID                        | 1 tablet; BID",
        "1 tab BID #60                             | 1 tablet; BID; dispense 60 unstated",
        "1 tab BID. #60                            | 1 tablet; BID; stop; dispense 60 unstated",
        "1 tab BID for sleep #60                   | 1 tablet; BID; dispense 60 unstated",
        "1 tab BID. For sleep #60                  | 1 tablet; BID; stop; dispense 60 unstated"
    })
    void shouldTellTheCountToDispense_fromOtherNumbers(String written, String expected) {
        assertThat(SigPhraseText.of(written, "TABLET")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab 9 BID x 7 days               | take; 1 tablet; UNREAD_NUMBER \"9\"; BID; 7 days",
        "Take 1,5 tabs BID                       | take; NOT_A_NUMBER \"1,5\"; UNKNOWN_WORD \"tabs\"; BID",
        "Take 1 tab BID, increase as tolerated   | take; 1 tablet; BID; comma; DOSE_CHANGE \"increase\"",
        "Take 1 tab BID; may repeat once         | take; 1 tablet; BID; stop; MAY_REPEAT \"may\"",
        "Take 1 tab daily for at least 30 days   | take; 1 tablet; OD; LENGTH_OPEN \"for\"; 30 days",
        "Take 1 tab daily x 30 days minimum      | take; 1 tablet; OD; LENGTH_OPEN \"x\"; 30 days",
        "Take 1 tab daily x 30+ days             | take; 1 tablet; OD; LENGTH_OPEN \"x\"; 30 days",
        "Take 1 tab daily, same day each week    | take; 1 tablet; OD; comma; SCHEDULES_DIFFER \"same\"",
        "Take 1 tab BID and                      | take; 1 tablet; BID; and; UNFINISHED \"and\""
    })
    void shouldNameTheWords_thatStandInTheWay(String written, String expected) {
        assertThat(SigPhraseText.of(written, "TABLET")).isEqualTo(expected);
    }

    @Test
    void shouldReadOdByTheProduct_whenNothingElseSaysWhatItMeans() {
        assertThat(SigPhraseText.of("1 OD x 7 days", "TABLET")).isEqualTo("1; OD; 7 days");
        assertThat(SigPhraseText.of("1 drop OD BID x 7 days", "")).isEqualTo("1 drop; right eye x1; BID; 7 days");
    }

    @Test
    void shouldPreservePhasePrecedence_forTotalsLimitsAndRemarksBeforeDoses() {
        assertThat(SigPhraseText.of("1 tab BID (2 tabs total)", "TABLET"))
                .contains("2 tablet").doesNotContain("bracket; 2 tablet");
        assertThat(SigPhraseText.of("1 tab q4h prn max 4 tabs/day", "TABLET"))
                .isEqualTo("1 tablet; q4h; as needed; max 4 tablet a day");
        assertThat(SigPhraseText.of("1 tab daily. Check BP twice weekly.", "TABLET"))
                .isEqualTo("1 tablet; OD; stop");
    }

    @Test
    void shouldAssignUniqueNamesAndOrderPreservingKindBuckets_inRuleTables() {
        for (PhraseRuleTable table : java.util.List.of(SigPhraseParser.directionTable(), SigPhraseParser.noteTable())) {
            var all = table.allEntries();
            assertThat(all).isNotEmpty();
            assertThat(all).extracting(PhraseRuleTable.Entry::name).doesNotHaveDuplicates();
            assertThat(all).allSatisfy(entry -> {
                assertThat(entry.name()).isNotBlank();
                assertThat(entry.phase()).isNotNull();
                assertThat(entry.kinds()).isNotEmpty();
            });
            for (SigToken.Kind kind : SigToken.Kind.values()) {
                java.util.List<PhraseRuleTable.Entry> bucket = table.entriesFor(kind);
                int prevIdx = -1;
                for (PhraseRuleTable.Entry entry : bucket) {
                    int idx = all.indexOf(entry);
                    assertThat(idx).isGreaterThan(prevIdx);
                    assertThat(entry.kinds()).contains(kind);
                    prevIdx = idx;
                }
            }
            // Verify word-indexed Kind.WORD buckets preserve exact precedence order and shrink wildcard probing.
            assertThat(table.indexedWords()).isNotEmpty();
            assertThat(table.wildcardWordEntries().size())
                    .isLessThan(table.entriesFor(SigToken.Kind.WORD).size() / 2);
            for (String word : table.indexedWords()) {
                java.util.List<PhraseRuleTable.Entry> bucket = table.entriesForWord(word);
                int prevIdx = -1;
                for (PhraseRuleTable.Entry entry : bucket) {
                    int idx = all.indexOf(entry);
                    assertThat(idx).isGreaterThan(prevIdx);
                    assertThat(entry.kinds()).contains(SigToken.Kind.WORD);
                    assertThat(entry.words().isEmpty() || entry.words().contains(word)).isTrue();
                    prevIdx = idx;
                }
            }
        }
    }

    @Test
    void shouldMatchLinearRuleDispatchBitForBit_acrossRepresentativeDirections() {
        String[] samples = {
            "Take 1-2 tabs PO q4-6h PRN pain max 6 tabs/day x 7 days. Mitte 42.",
            "1 tab BID (2 tabs total) x 10 days. Check BP twice weekly.",
            "Take 2 tabs daily x 3 days then 1 tab daily x 4 days then stop",
            "1 drop OD BID, do not use in left eye, x 30 days",
            "Hold the morning dose before surgery. Take 1 tab PO daily x 30 days.",
            "1 comprim\u00e9 3 fois par jour pendant 10 jours",
            "1 tab BID ((with food) and water) x 7 days",
            "Take 1 tab 9 BID x 7 days, 1,5 tabs, /day, = 100 mg/day"
        };
        ProductForm form = ProductForm.of("TABLET");
        for (String sample : samples) {
            SigTokens tokens = SigLexer.tokenize(SigText.of(sample).text());
            SigPhraseParser.Result indexed = SigPhraseParser.parseWithSkipped(tokens, form);
            SigPhraseParser.Result linear = SigPhraseParser.parseLinearForVerification(tokens, form);
            assertThat(indexed).as(sample).isEqualTo(linear);
        }
    }

    @Test
    void shouldMatchLinearRuleDispatchBitForBit_acrossEntireAnswerKey() throws java.io.IOException {
        int checked = 0;
        for (java.nio.file.Path file : SigAnswerTable.files("answer-key")) {
            for (SigAnswerTable.Row row : SigAnswerTable.rows(file)) {
                SigText text = SigText.of(row.directions());
                if (text.text().isBlank() || text.tooLong()) {
                    continue;
                }
                ProductContext product = row.product();
                ProductForm form = ProductForm.of(product);
                ProductStrength strength = ProductStrength.of(product);
                SigTokens tokens = SigParser.tokenize(text.text(), product, strength);
                SigPhraseParser.Result indexed = SigPhraseParser.parseWithSkipped(tokens, form);
                SigPhraseParser.Result linear = SigPhraseParser.parseLinearForVerification(tokens, form);
                assertThat(indexed).as("%s \"%s\"", row.place(), row.directions()).isEqualTo(linear);
                checked++;
            }
        }
        assertThat(checked).isGreaterThan(8_000);
    }

    @Test
    void shouldMatchLinearRuleDispatchBitForBit_acrossGateDirectionsPxCorpusAndSyntheticProbes()
            throws java.io.IOException {
        int gateChecked = verifyLinearParity(SigAnswerTable.ROOT.resolve("gate-directions.tsv"));
        assertThat(gateChecked).isGreaterThan(8_000);

        int pxChecked = verifyLinearParity(SigAnswerTable.ROOT.resolve("recorded/pxcorpus.tsv"));
        assertThat(pxChecked).isGreaterThan(1_500);

        // Probe every word indexed in either table across dosing, note, bracket, and separator modes.
        java.util.Set<String> allIndexed = new java.util.TreeSet<>();
        allIndexed.addAll(SigPhraseParser.directionTable().indexedWords());
        allIndexed.addAll(SigPhraseParser.noteTable().indexedWords());
        ProductForm tablet = ProductForm.of("TABLET");
        ProductForm drops = ProductForm.of("DROPS");
        for (String word : allIndexed) {
            for (String probe : new String[] {
                    word + " 1 tab BID x 7 days",
                    "Take 1 tab BID " + word + " 2 days",
                    "Take 1 tab BID, do not " + word + " 2 tabs",
                    "Take 1 tab BID (" + word + " 1 tab)"
            }) {
                SigTokens tokens = SigLexer.tokenize(SigText.of(probe).text());
                assertThat(SigPhraseParser.parseWithSkipped(tokens, tablet))
                        .as("tablet probe: %s", probe)
                        .isEqualTo(SigPhraseParser.parseLinearForVerification(tokens, tablet));
                assertThat(SigPhraseParser.parseWithSkipped(tokens, drops))
                        .as("drops probe: %s", probe)
                        .isEqualTo(SigPhraseParser.parseLinearForVerification(tokens, drops));
            }
        }
    }

    private static int verifyLinearParity(java.nio.file.Path file) throws java.io.IOException {
        int checked = 0;
        for (SigAnswerTable.Row row : SigAnswerTable.rows(file)) {
            SigText text = SigText.of(row.directions());
            if (text.text().isBlank() || text.tooLong()) {
                continue;
            }
            ProductContext product = row.product();
            ProductForm form = ProductForm.of(product);
            ProductStrength strength = ProductStrength.of(product);
            SigTokens tokens = SigParser.tokenize(text.text(), product, strength);
            SigPhraseParser.Result indexed = SigPhraseParser.parseWithSkipped(tokens, form);
            SigPhraseParser.Result linear = SigPhraseParser.parseLinearForVerification(tokens, form);
            assertThat(indexed).as("%s \"%s\"", row.place(), row.directions()).isEqualTo(linear);
            checked++;
        }
        return checked;
    }

    @Test
    void shouldEnforceUnmodifiableViewsAndKeepIndexInSync_whenWithholdingText() {
        PhraseBuffer buffer = new PhraseBuffer();
        buffer.append(new SigPhrase.Route("PO"));
        buffer.openStep(0);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> buffer.phrases().add(new SigPhrase.Stop()))
                .isInstanceOf(UnsupportedOperationException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> buffer.steps().clear())
                .isInstanceOf(UnsupportedOperationException.class);

        SigTokens tokens = SigLexer.tokenize(SigText.of("Take 1 tab BID xyzzy").text());
        SigPhraseScan scan = new SigPhraseScan(tokens, ProductForm.of("TABLET"));
        scan.recordWithheld(SigDoubt.UNKNOWN_WORD, "xyzzy");
        assertThat(scan.has(SigPhrase.Doubtful.class)).isTrue();
        assertThat(scan.countOf(SigPhrase.Doubtful.class)).isEqualTo(1);
        assertThat(scan.last(SigPhrase.Doubtful.class))
                .isEqualTo(new SigPhrase.Doubtful(SigDoubt.UNKNOWN_WORD, "xyzzy"));
    }

    @Test
    void shouldRestoreOuterClauseState_acrossNestedBrackets() {
        ScanState state = new ScanState();
        state.openConditionalNote();
        state.openNegatedNotePreservingCondition();
        assertThat(state.mode()).isEqualTo(ScanState.Mode.NOTE);
        assertThat(state.isConditional()).isTrue();
        assertThat(state.isNegated()).isTrue();
        assertThat(state.isInBracket()).isFalse();

        // Outer bracket interrupts NOTE(conditional=true, negated=true)
        state.openBracket(true);
        state.enter(ScanState.Mode.CONTINUING);
        assertThat(state.isInBracket()).isTrue();
        assertThat(state.isRestating()).isTrue();

        // Inner bracket interrupts CONTINUING
        state.openBracket(false);
        state.enter(ScanState.Mode.DOSING);
        assertThat(state.isInBracket()).isTrue();
        assertThat(state.isRestating()).isFalse();

        // Closing inner bracket restores outer bracket context and stays inside outer bracket
        state.closeBracket();
        assertThat(state.isInBracket()).isTrue();
        assertThat(state.isRestating()).isTrue();

        // Closing outer bracket restores NOTE(conditional=true, negated=true)
        state.closeBracket();
        assertThat(state.isInBracket()).isFalse();
        assertThat(state.mode()).isEqualTo(ScanState.Mode.NOTE);
        assertThat(state.isConditional()).isTrue();
        assertThat(state.isNegated()).isTrue();

        // Unmatched closing bracket fails safely to DOSING without throwing
        state.closeBracket();
        assertThat(state.isInBracket()).isFalse();
        assertThat(state.mode()).isEqualTo(ScanState.Mode.DOSING);
        assertThat(state.isConditional()).isFalse();
        assertThat(state.isNegated()).isFalse();
    }

    @Test
    void shouldDetectEventHoldsInLinearTime_withoutQuadraticRescan() {
        SigTokens positive = SigLexer.tokenize(SigText.of("Hold the morning dose before surgery").text());
        assertThat(HoldClauseDetector.isOneDayEventHold(positive, 0)).isTrue();
        assertThat(HoldClauseDetector.isEventHoldSentence(positive, 0, positive.size())).isTrue();

        SigTokens visitOnly = SigLexer.tokenize(SigText.of("Hold the morning dose before appointment").text());
        assertThat(HoldClauseDetector.isOneDayEventHold(visitOnly, 0)).isTrue();

        // Adversarial repeated "before" tokens with no event target must finish linearly without quadratic blowup.
        String repeatedCues = "Hold " + "before ".repeat(800) + "bedtime";
        SigTokens adversarial = SigLexer.tokenize(SigText.of(repeatedCues).text());
        assertThat(HoldClauseDetector.isOneDayEventHold(adversarial, 0)).isFalse();
        assertThat(HoldClauseDetector.isEventHoldSentence(adversarial, 0, adversarial.size())).isFalse();
    }

    @Test
    void shouldDistinguishOneAdministrationFromARecurringTime() {
        assertThat(readers("x 1 time only").courses.doses(0, false))
                .isEqualTo(new PhraseMatch<>(new SigPhrase.DoseCount(1), 4));
        assertThat(readers("x 1 time daily").courses.doses(0, false)).isNull();
    }

    @Test
    void shouldCountUnitsInsidePackages_withoutCountingAProductStrengthOrSchedule() {
        ExactAmount total = ExactAmount.of(60);
        assertThat(readers("disp 2 boxes of 30 tablets").supplies.dispensed(0).phrase())
                .isEqualTo(new SigPhrase.Dispensed(total, total, DoseUnit.TABLET, false));
        assertThat(readers("disp 2 boxes of 30").supplies.dispensed(0).phrase())
                .isEqualTo(new SigPhrase.Dispensed(total, total, DoseUnit.UNSTATED, false));
        assertThat(readers("2 tubes of 30 g").supplies.amountInAll(0).phrase())
                .isEqualTo(new SigPhrase.Dispensed(total, total, DoseUnit.GRAM, false));
        assertThat(readers("disp 2 boxes of 30 mg").supplies.dispensed(0)).isNull();
        assertThat(readers("disp 2 boxes of 30 tablets daily").supplies.dispensed(0)).isNull();
    }

    @Test
    void shouldAssociateAMeasurementHeadingWithTheScheduleOnTheNextLine() {
        assertThat(readers("Monitor BP\ntwice daily").notes.isMeasurementHeading(2)).isTrue();
        assertThat(readers("Monitor BP\n1 tablet twice daily").notes.isMeasurementHeading(2)).isFalse();
        assertThat(readers("Monitor BP daily\ntwice daily").notes.isMeasurementHeading(3)).isFalse();
    }

    @Test
    void shouldKeepAdministrationAndFollowUpConditionsSeparate() {
        assertThat(readers("if fever persists, call the clinic").notes.isFollowUpCondition(0)).isTrue();
        assertThat(readers("if pain lasts 3 hours take 1 tablet").notes.isFollowUpCondition(0)).isFalse();
        assertThat(readers("if pain lasts 3 doses call the clinic").notes.isFollowUpCondition(0)).isFalse();
    }

    @Test
    void shouldKeepAnExplicitDailyLimit_whenTheCourseAloneWouldAllowMore() {
        ParsedSig result = SigParser.parse("1 tab BID x 30 days. Daily dose must not be more than 1 tablet",
                ProductContext.ofForm("TABLET"));
        assertThat(result.suggestedQuantityText()).isEmpty();
        assertThat(result.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
    }

    @Test
    void shouldRequireTheReplacementTimeToAgreeWithThePatchSchedule() {
        ProductContext patch = ProductContext.ofForm("PATCH");
        ParsedSig same = SigParser.parse("Apply 1 patch every day, change patch daily x 7 days", patch);
        ParsedSig different = SigParser.parse("Apply 1 patch at bedtime, change in the morning x 7 days", patch);
        assertThat(same.suggestedQuantityText()).isEqualTo("7");
        assertThat(different.noQuantityReason()).isEqualTo(NoQuantityReason.TWO_READINGS);
        assertThat(different.suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldCountBothEyes_whenTheDirectionNamesThemBeforeTheComplaint() {
        ParsedSig result = SigParser.parse("Instill 1 drop OU BID for dry eyes x 7 days",
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));
        assertThat(result.suggestedQuantityText()).isEqualTo("28");
        assertThat(result.suggestionSites()).isEqualTo(2);
    }

    private static SigReaders readers(String text) {
        return new SigReaders(SigLexer.tokenize(text), ProductForm.UNKNOWN);
    }
}
