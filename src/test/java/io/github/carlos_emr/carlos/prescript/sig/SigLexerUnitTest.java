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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeout;

/**
 * Unit tests for {@link SigLexer}, {@link ExactAmount}, {@link ProductContext}, and {@link ParsedSig}.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigLexer and core prescript.sig domain model")
class SigLexerUnitTest {

    private final SigLexer lexer = SigLexer.DEFAULT;

    /** Directions with eye wording ({@code instill}, {@code drop}) on a product that is not named. */
    private static final LexContext EYE_WORDING = new LexContext(false, true, true);

    /**
     * The one rule for {@code ou}, {@code os}, {@code o.u.} and {@code o.s.}: the undotted letters
     * {@code ou} between two amounts are the French "or" when written in lower case, or when nothing
     * makes the direction an eye direction and the second amount does not count administrations;
     * otherwise the abbreviation is an eye site on an eye product, beside eye wording, or not in lower
     * case or dotted on a blank drug form; anything else is a plain word.
     */
    @ParameterizedTest(name = "{0} / eyeForm={1} eyeWording={2} blankForm={3} gives {4}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 ou 2 tabs daily     | false | false | false | CONNECTOR",
        "1 OU 2 TABS                | false | false | true  | CONNECTOR",
        "1 OU 2 times daily         | false | false | true  | EYE_SITE",
        "1 OU BID x 7 days          | false | false | true  | EYE_SITE",
        "1 ou BID x 7 days          | false | false | true  | WORD",
        "Instill 1 drop ou bid      | true  | false | false | EYE_SITE",
        "Take 1 tab BID ou TID      | false | false | false | WORD",
        "matin ou soir              | false | false | false | WORD",
        "1 ou 2 times daily         | true  | false | false | CONNECTOR",
        "1 Ou BID x 7 days          | false | false | true  | EYE_SITE",
        "1 OS BID x 7 days ou as directed | false | false | true | EYE_SITE"
    })
    void shouldClassifyOu_byProductAndSpelling(String text, boolean eyeForm, boolean eyeWording, boolean blankForm,
            SigToken.Kind kind) {
        List<SigToken> tokens = SigLexer.DEFAULT.tokenize(text, new LexContext(eyeForm, eyeWording, blankForm));
        assertThat(tokens).filteredOn(t -> t.lower().equals("ou")).extracting(SigToken::kind).containsExactly(kind);
    }

    /**
     * What "between two amounts" means: spaces on both sides, an amount before (a number that is not
     * the tail of a word such as {@code B12}, unless the spelling is lower case) and after. Only the
     * undotted letters {@code ou} are ever the French "or"; a lower-case {@code ou} is "or" whatever
     * follows, and any other capitalization only where the second amount is not a count of
     * administrations ({@code 2 times}, {@code 2x daily}) though it may start a course
     * ({@code 2 x 10 days}).
     */
    @ParameterizedTest(name = "{0} reads ou as or: {1}")
    @CsvSource(delimiter = '|', value = {
        "1 ou 2 tabs                 | true",
        "1 OU 2 TABS                 | true",
        "1 Ou 2 tabs                 | true",
        "1 O.U. 2 tabs               | false",
        "1 os 2 tabs                 | false",
        "1 OS 2 tabs                 | false",
        "1 o.s. 2 tabs               | false",
        "Take 1 tab 1 ou 2 times daily x 7 days | true",
        "1 ou 2x daily               | true",
        "one OU two tabs             | true",
        "\u00bd OU 1 tab            | true",
        "1 OU .5 tab                 | true",
        "1 OU 2 x 10 days            | true",
        "B12 ou 2 tabs               | true",
        "B12 OU 2 tabs               | false",
        "1 OU 2 times daily          | false",
        "1 OU 2x daily               | false",
        "1 OU two times daily        | false",
        "ou 2 tabs daily             | false",
        "1 gtt OU daily              | false",
        "1OU 2 tabs                  | false",
        "1 OU 2tabs                  | true",
        "1 OU twice daily            | false",
        "1 OU 2.55 times daily       | false",
        "1 OU 2 xr tabs              | true"
    })
    void shouldReadOuAsOr_onlyBetweenTwoAmounts(String text, boolean frenchOr) {
        List<SigToken> tokens = SigLexer.DEFAULT.tokenize(text, LexContext.NONE);

        assertThat(tokens.stream().anyMatch(t -> t.kind() == SigToken.Kind.CONNECTOR && t.normalized().equals("or")))
                .as(text).isEqualTo(frenchOr);
    }

    @Test
    void shouldKeepTheCapitalSiteBetweenAmounts_whenTheDirectionHasEyeEvidence() {
        LexContext eyeProduct = new LexContext(true, false, false);

        assertThat(SigLexer.DEFAULT.tokenize("1 OU 2 drops daily", eyeProduct))
                .filteredOn(t -> t.lower().equals("ou")).extracting(SigToken::kind).containsExactly(SigToken.Kind.EYE_SITE);
        assertThat(SigLexer.DEFAULT.tokenize("1 ou 2 drops daily", eyeProduct))
                .filteredOn(t -> t.lower().equals("ou")).extracting(SigToken::kind).containsExactly(SigToken.Kind.CONNECTOR);
        // "os" is never the French "or": on an eye product it is the left eye, as the lexer before
        // Task 11 read it; elsewhere it is a word.
        assertThat(SigLexer.DEFAULT.tokenize("Take 1 os 2 tabs daily", eyeProduct))
                .filteredOn(t -> t.lower().equals("os")).extracting(SigToken::kind, SigToken::normalized)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(SigToken.Kind.EYE_SITE, "OS"));
        assertThat(SigLexer.DEFAULT.tokenize("Take 1 os 2 tabs daily", LexContext.NONE))
                .filteredOn(t -> t.lower().equals("os")).extracting(SigToken::kind).containsExactly(SigToken.Kind.WORD);
        // A lower-case "ou" between amounts is "or" on every product, before a count too.
        assertThat(SigLexer.DEFAULT.tokenize("1 ou 2 times daily x 7 days", eyeProduct))
                .filteredOn(t -> t.lower().equals("ou")).extracting(SigToken::kind).containsExactly(SigToken.Kind.CONNECTOR);
    }

    @Nested
    @DisplayName("Lexical disambiguation")
    class LexicalDisambiguation {

        @Test
        void shouldEmitMixedNumber_whenSpacesOrAndJoinWholeAndFraction() {
            List<SigToken> spaceMixed = lexer.tokenize("Take 1 1/2 tabs BID");
            assertThat(spaceMixed).extracting(SigToken::kind, SigToken::normalized)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.METHOD_VERB, "take"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.MIXED_NUMBER, "3/2"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.DOSE_UNIT, "tabs"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.FREQUENCY_CODE, "BID"));

            List<SigToken> andMixed = lexer.tokenize("Take 2 and 1/2 tablets daily");
            assertThat(andMixed).anySatisfy(tok -> {
                assertThat(tok.kind()).isEqualTo(SigToken.Kind.MIXED_NUMBER);
                assertThat(tok.normalized()).isEqualTo("5/2");
            });

            List<SigToken> wordHalf = lexer.tokenize("Take one and a half tabs");
            assertThat(wordHalf).anySatisfy(tok -> {
                assertThat(tok.kind()).isEqualTo(SigToken.Kind.MIXED_NUMBER);
                assertThat(tok.normalized()).isEqualTo("3/2");
            });

            List<SigToken> unicodeMixed = lexer.tokenize("Take 1\u00bd tabs");
            assertThat(unicodeMixed).anySatisfy(tok -> {
                assertThat(tok.kind()).isEqualTo(SigToken.Kind.MIXED_NUMBER);
                assertThat(tok.normalized()).isEqualTo("3/2");
            });
        }

        @Test
        void shouldDistinguishHrTimeUnitFromHrVitalMeasurement() {
            List<SigToken> durationTokens = lexer.tokenize("Wait 4 hr before lying down");
            assertThat(durationTokens).filteredOn(t -> t.lower().equals("hr"))
                    .singleElement()
                    .extracting(SigToken::kind, SigToken::normalized)
                    .containsExactly(SigToken.Kind.TIME_UNIT, "hr");

            List<SigToken> vitalTokens = lexer.tokenize("Hold if HR < 55");
            assertThat(vitalTokens).filteredOn(t -> t.lower().equals("hr"))
                    .singleElement()
                    .extracting(SigToken::kind, SigToken::normalized)
                    .containsExactly(SigToken.Kind.MEASUREMENT, "HR");
        }

        @Test
        void shouldDistinguishPerOsRouteFromOsEyeSite() {
            List<SigToken> perOs = lexer.tokenize("Take 1 tab per os BID");
            assertThat(perOs).noneMatch(t -> t.kind() == SigToken.Kind.EYE_SITE);
            assertThat(perOs).anySatisfy(t -> {
                assertThat(t.kind()).isEqualTo(SigToken.Kind.ROUTE_CODE);
                assertThat(t.normalized()).isEqualTo("PO");
            });

            List<SigToken> leftEye = lexer.tokenize("Instill 1 drop OS BID", EYE_WORDING);
            assertThat(leftEye).anySatisfy(t -> {
                assertThat(t.kind()).isEqualTo(SigToken.Kind.EYE_SITE);
                assertThat(t.normalized()).isEqualTo("OS");
            });
        }

        @Test
        void shouldDistinguishFrenchNumericOuFromOphthalmicOu() {
            List<SigToken> french = lexer.tokenize("Prendre 1 ou 2 comprimes par jour");
            assertThat(french).noneMatch(t -> t.kind() == SigToken.Kind.EYE_SITE);
            assertThat(french).anySatisfy(t -> {
                assertThat(t.kind()).isEqualTo(SigToken.Kind.CONNECTOR);
                assertThat(t.normalized()).isEqualTo("or");
            });

            List<SigToken> ophthalmic = lexer.tokenize("Instill 1 drop OU BID", EYE_WORDING);
            assertThat(ophthalmic).anySatisfy(t -> {
                assertThat(t.kind()).isEqualTo(SigToken.Kind.EYE_SITE);
                assertThat(t.normalized()).isEqualTo("OU");
            });
        }

        @Test
        @DisplayName("should read lowercase ou as or when the second amount is a decimal or a written number")
        void shouldReadLowercaseOuAsOr_whenSecondAmountIsDecimalOrWrittenNumber() {
            for (String sig : List.of(
                    "Prendre 1 ou .5 comprime",
                    "Prendre .25 ou .5 comprime",
                    "Prendre 1 ou two comprimes",
                    "Prendre one ou 2 comprimes")) {
                List<SigToken> tokens = lexer.tokenize(sig);

                assertThat(tokens).as(sig).noneMatch(t -> t.kind() == SigToken.Kind.EYE_SITE);
                assertThat(tokens).as(sig).anySatisfy(t -> {
                    assertThat(t.kind()).isEqualTo(SigToken.Kind.CONNECTOR);
                    assertThat(t.normalized()).isEqualTo("or");
                });
            }

            // "twice" is not an amount, so nothing here says the two letters are a conjunction.
            assertThat(lexer.tokenize("Instill 1 ou twice daily", EYE_WORDING)).anySatisfy(t -> {
                assertThat(t.kind()).isEqualTo(SigToken.Kind.EYE_SITE);
                assertThat(t.normalized()).isEqualTo("OU");
            });
        }

        @Test
        void shouldKeepDottedAbbreviationsIntactWithoutSentenceBreaks() {
            List<SigToken> tokens = lexer.tokenize("Take 1 tab. p.o. b.i.d. p.r.n.");
            // Every dot stays inside its abbreviation: no full stop, or other sentence punctuation, is a token of its own.
            assertThat(tokens).noneMatch(t -> t.kind() == SigToken.Kind.PUNCTUATION
                    && Set.of(";", "!", "?", "\n", ".").contains(t.normalized()));
            assertThat(tokens).extracting(SigToken::kind, SigToken::normalized)
                    .contains(
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.DOSE_UNIT, "tab"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.ROUTE_CODE, "PO"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.FREQUENCY_CODE, "BID"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.WORD, "prn"));
        }

        @Test
        void shouldTokenizeQIntervalCodesAndMultiWordClinicalPhrases() {
            List<SigToken> tokens = lexer.tokenize(
                    "Take 1 tab Q4-6H, check blood pressure, followed by 1 tab Q1Week; rub well in");
            assertThat(tokens).extracting(SigToken::kind, SigToken::normalized)
                    .contains(
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.FREQUENCY_CODE, "Q4-6H"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.MEASUREMENT, "blood pressure"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.CONNECTOR, "followed by"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.FREQUENCY_CODE, "Q1Week"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.METHOD_VERB, "rub well in"));
        }

        @Test
        void shouldNormalizeUnicodeSymbolsAndComparisons() {
            List<SigToken> tokens = lexer.tokenize("Hold if SBP \u2264 90 or HR \u2265 110; \u00bd tab \u00d7 7d");
            assertThat(tokens).extracting(SigToken::kind, SigToken::normalized)
                    .contains(
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.MEASUREMENT, "sbp"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.COMPARISON, "<="),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.COMPARISON, ">="),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.FRACTION, "1/2"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.CONNECTOR, "x"));
        }

        @Test
        void shouldTokenizeSpecialClinicalTokensNewlinesAndMixedVulgarFractions() {
            List<SigToken> tokens = lexer.tokenize(
                    "Check SpO2 and O2 sat or O2 sats\r\nHold if heart rate < 50; f/u 2 weeks then d/c. Take 1 and \u00bd tabs, 1000 international units, 1 Q2Week, 1 Q3Month.");
            assertThat(tokens).anyMatch(t -> t.kind() == SigToken.Kind.PUNCTUATION && t.normalized().equals("\n"));
            assertThat(tokens).allSatisfy(t -> assertThat(t.length()).isGreaterThan(0));
            assertThat(tokens).extracting(SigToken::kind, SigToken::normalized)
                    .contains(
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.MEASUREMENT, "SpO2"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.MEASUREMENT, "O2 sat"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.MEASUREMENT, "O2 sats"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.MEASUREMENT, "heart rate"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.WORD, "f/u"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.WORD, "d/c"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.MIXED_NUMBER, "3/2"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.DOSE_UNIT, "international units"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.FREQUENCY_CODE, "Q2Week"),
                            org.assertj.core.groups.Tuple.tuple(SigToken.Kind.FREQUENCY_CODE, "Q3Month"));
            assertThat(lexer.tokenize(null)).isEmpty();
            assertThat(lexer.tokenize("")).isEmpty();
        }

        @Test
        void shouldTokenizeLongAdversarialInputInLinearTime() {
            String adversarial = "Take 1 tab daily ".repeat(3500) + ", ".repeat(5000);
            List<SigToken> tokens = assertTimeout(Duration.ofSeconds(1), () -> lexer.tokenize(adversarial));
            assertThat(tokens).hasSizeGreaterThan(18_000);
        }

        @Test
        @DisplayName("should tokenize a long run of unrecognized dot-separated words within the time budget")
        void shouldTokenizeWithinTimeBudget_whenDottedRunIsNotAnAbbreviation() {
            // No spaces: every word starts a failed abbreviation lookup. A lookup that read on to the
            // end of the run made this input take seconds; the spaced fixture above never showed it.
            int words = 40_000;
            String dottedRun = "aa.bb.cc.ee.".repeat(words / 4);
            lexer.tokenize("Take 1 tab b.i.d.");

            List<SigToken> tokens = assertTimeout(Duration.ofSeconds(1), () -> lexer.tokenize(dottedRun));

            assertThat(tokens).hasSize(2 * words);
            assertThat(tokens).filteredOn(t -> t.kind() == SigToken.Kind.WORD).hasSize(words);
            assertThat(tokens).filteredOn(t -> t.kind() == SigToken.Kind.PUNCTUATION).hasSize(words);
            assertThat(tokens.get(0).normalized()).isEqualTo("aa");

            // A real abbreviation is still one token, also at the end of an unrecognized run.
            assertThat(lexer.tokenize("aa.bb.cc. b.i.d.")).extracting(SigToken::kind, SigToken::normalized)
                    .contains(org.assertj.core.groups.Tuple.tuple(SigToken.Kind.FREQUENCY_CODE, "BID"));
        }
    }

    @Nested
    @DisplayName("ExactAmount and ProductContext")
    class DomainValueObjects {

        @Test
        void shouldPreserveExactRationalArithmeticUntilFinalCeiling() {
            ExactAmount fiveSixths = ExactAmount.parse("5/6");
            ExactAmount sixDays = fiveSixths.times(6);
            assertThat(sixDays.ceilingUnits()).isEqualTo(5);
            assertThat(fiveSixths.times(BigDecimal.valueOf(6)).ceilingUnits()).isEqualTo(5);
            assertThat(ExactAmount.of(BigDecimal.TEN)).isEqualTo(ExactAmount.parse("10"));
            assertThat(ExactAmount.of(null)).isEqualTo(ExactAmount.ZERO);
            assertThat(ExactAmount.parse(null)).isEqualTo(ExactAmount.ZERO);
            assertThat(ExactAmount.parse("   ")).isEqualTo(ExactAmount.ZERO);

            ExactAmount step1 = ExactAmount.parse("3/2").times(3); // 9/2 = 4.5
            ExactAmount step2 = ExactAmount.parse("1/2").times(3); // 3/2 = 1.5
            assertThat(step1.plus(step2).ceilingUnits()).isEqualTo(6);

            assertThat(ExactAmount.parse("bad")).isEqualTo(ExactAmount.ZERO);
            assertThat(ExactAmount.parse("1/0")).isEqualTo(ExactAmount.ZERO);
            assertThatThrownBy(() -> new ExactAmount(BigDecimal.ONE, BigDecimal.ZERO))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("should cover nothing for a negative amount and cap a huge one")
        void shouldReturnZeroUnits_whenAmountIsNegative() {
            assertThat(ExactAmount.parse("-2147483649").ceilingUnits()).isZero();
            assertThat(ExactAmount.parse("-1/2").ceilingUnits()).isZero();
            assertThat(ExactAmount.parse("-3").ceilingUnits()).isZero();
            assertThat(ExactAmount.parse("2147483648").ceilingUnits()).isEqualTo(Integer.MAX_VALUE);
            assertThat(ExactAmount.parse("5/2").ceilingUnits()).isEqualTo(3);
            assertThat(ExactAmount.ZERO.ceilingUnits()).isZero();
        }

        @Test
        void shouldConvertProductStrengthRespectingTabletSplittability() {
            ProductContext scoredTab = new ProductContext("TABLET", "500.0mg", "", "", "", "", false);
            assertThat(scoredTab.unitsPerDose("1000", "1000", "mg")).containsExactly("2", "2");
            assertThat(scoredTab.unitsPerDose("250", "250", "mg")).containsExactly("0.5", "0.5");

            ProductContext erTab = new ProductContext("TABLET (EXTENDED-RELEASE)", "500.0mg", "", "", "", "", false);
            assertThat(erTab.unitsPerDose("250", "250", "mg")).containsExactly("0", "0");
            assertThat(erTab.unitsPerDose("1000", "1000", "mg")).containsExactly("2", "2");

            ProductContext liquid = new ProductContext("ORAL SUSPENSION", "250.0mg/5.0ml", "", "", "", "", false);
            assertThat(liquid.isLiquidOrRate()).isTrue();
            assertThat(liquid.unitsPerDose("250", "250", "mg")).containsExactly("0", "0");
        }
    }

    /**
     * A dotted or capital {@code ou}/{@code os} anywhere in the directions says, on a blank form, that
     * the abbreviations are not plain words, also where it stands outside the text being read; a plain
     * lower-case one, a spelling inside a word, and {@code per os} say nothing.
     */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Qty: 30 then O.S. 2 times os | true",
        "Qty: 30 daily o.S. 2 1/2 ou  | true",
        "1 Ou BID                     | true",
        "1 tab os daily x 7 days      | false",
        "1 tab ou 2 tabs              | false",
        "Take 1 tab PER OS daily      | false",
        "Take 1 tab per os daily      | false",
        "COUS and OUST                | false"
    })
    void shouldFindASiteSpelling_onlyWhenDottedOrCapital(String text, boolean expected) {
        assertThat(SigLexer.hasSiteSpelling(text)).isEqualTo(expected);
    }

    @Test
    void shouldReadALowerCaseOsAsASite_whenTheDirectionWritesACapitalCodeElsewhere() {
        LexContext elsewhere = new LexContext(false, false, true, true);

        assertThat(lexer.tokenize("2 times os", elsewhere)).anySatisfy(token -> {
            assertThat(token.kind()).isEqualTo(SigToken.Kind.EYE_SITE);
            assertThat(token.text()).isEqualTo("os");
        });
        assertThat(lexer.tokenize("2 times os", new LexContext(false, false, true)))
                .noneMatch(token -> token.kind() == SigToken.Kind.EYE_SITE);
    }

    /**
     * The blank-form site rule reads a whole input: an eye site anywhere in it ({@code per O.S.},
     * which the direction does not count as a site spelling) makes a plain {@code ou} elsewhere in
     * it a site, while the same words read alone stay a word. A reader that must not let one clause
     * decide another's words lexes each clause alone.
     */
    @Test
    void shouldReadAPlainOuAsASite_onlyWhenItsOwnInputHoldsASite() {
        LexContext blank = new LexContext(false, false, true);
        String whole = "Check BP per O.S. Take 1 tab daily. HR ou one";

        assertThat(SigLexer.hasSiteSpelling(whole)).isFalse();
        assertThat(lexer.tokenize(whole, blank)).filteredOn(token -> token.text().equals("ou"))
                .singleElement().extracting(SigToken::kind).isEqualTo(SigToken.Kind.EYE_SITE);
        assertThat(lexer.tokenize("HR ou one", blank)).filteredOn(token -> token.text().equals("ou"))
                .singleElement().extracting(SigToken::kind).isEqualTo(SigToken.Kind.WORD);
    }

    /**
     * The two decisions ask different eye evidence. Whether a capital {@code OU} between two amounts
     * is the French "or" asks the text being read: eye wording that stands only outside it (a supply
     * note, a label) leaves the "or". Whether a spelling is a site or a word asks the whole
     * direction: the same wording makes a lower-case {@code os} a site.
     */
    @Test
    void shouldAskEachDecisionItsOwnEyeEvidence_whenEyeWordingStandsOnlyOutsideTheTextRead() {
        LexContext elsewhere = new LexContext(false, false, true, false, true);
        LexContext elsewhereOnATablet = new LexContext(false, false, false, false, true);
        LexContext inTheTextRead = new LexContext(false, true, true);

        for (LexContext context : List.of(elsewhere, elsewhereOnATablet)) {
            assertThat(lexer.tokenize("Take 1 OU 2 tabs BID x 7 days", context))
                    .filteredOn(token -> token.text().equals("OU"))
                    .extracting(SigToken::kind, SigToken::normalized)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple(SigToken.Kind.CONNECTOR, "or"));
            assertThat(lexer.tokenize("Take 1 tab os BID x 7 days", context))
                    .filteredOn(token -> token.text().equals("os")).extracting(SigToken::kind)
                    .containsExactly(SigToken.Kind.EYE_SITE);
            // Before a count of administrations the capital OU is a site, as it is with no eye wording.
            assertThat(lexer.tokenize("Apply 1 OU 2 times daily", context))
                    .filteredOn(token -> token.text().equals("OU")).extracting(SigToken::kind)
                    .containsExactly(SigToken.Kind.EYE_SITE);
        }
        assertThat(lexer.tokenize("Instill 1 OU 2 drops BID x 7 days", inTheTextRead))
                .filteredOn(token -> token.text().equals("OU")).extracting(SigToken::kind)
                .containsExactly(SigToken.Kind.EYE_SITE);
        assertThat(elsewhere.ophthalmic()).isFalse();
        assertThat(elsewhere.eyeEvidence()).isTrue();
        assertThat(elsewhere.directionEyeWording()).isTrue();
        assertThat(inTheTextRead.ophthalmic()).isTrue();
        assertThat(elsewhere.withEyeEvidence().ophthalmic()).isTrue();
    }

    /** The route reading takes a lower-case {@code ou} between two amounts as "or" once brackets are blanked. */
    @Test
    void shouldReadOuAsOrForTheRoute_whenTheBlankedBracketLeavesItBetweenAmounts() {
        String dosing = "Instill 1 drop os QID x 7 days 1/2 ou (28)";
        LexContext eye = new LexContext(true, true, false);
        SigToken ou = lexer.tokenize(dosing, eye).stream().filter(token -> token.text().equals("ou")).findFirst()
                .orElseThrow();
        String blanked = dosing.replace('(', ' ').replace(')', ' ');

        assertThat(ou.kind()).isEqualTo(SigToken.Kind.EYE_SITE);
        assertThat(SigLexer.isFrenchOrInRouteText(blanked, ou, true)).isTrue();
        assertThat(SigLexer.isFrenchOrInRouteText(dosing, ou, true)).isFalse();
    }

    /**
     * A whole number is joined to what follows only when a fraction or a half follows it:
     * {@code 1 and} at the end and {@code 1 1/} with no denominator stay separate tokens.
     */
    @Test
    void shouldReadAMixedNumber_onlyWhenAFractionOrHalfFollows() {
        assertThat(lexer.tokenize("1 and one half tab", LexContext.NONE)).first().satisfies(token -> {
            assertThat(token.kind()).isEqualTo(SigToken.Kind.MIXED_NUMBER);
            assertThat(token.text()).isEqualTo("1 and one half");
            assertThat(token.normalized()).isEqualTo("3/2");
        });
        assertThat(lexer.tokenize("1 and", LexContext.NONE)).extracting(SigToken::kind)
                .containsExactly(SigToken.Kind.NUMBER, SigToken.Kind.CONNECTOR);
        assertThat(lexer.tokenize("1 1/ tab", LexContext.NONE)).extracting(SigToken::kind)
                .containsExactly(SigToken.Kind.NUMBER, SigToken.Kind.NUMBER, SigToken.Kind.PUNCTUATION,
                        SigToken.Kind.DOSE_UNIT);
    }

    /** A {@code q} code is a frequency only with a known interval and unit, and nothing written against it. */
    @ParameterizedTest(name = "{0} is no frequency code")
    @CsvSource({"q2d", "q3week", "q4h2"})
    void shouldReadNoFrequencyCode_forAnUnknownQCode(String text) {
        List<SigToken> tokens = lexer.tokenize("Take 1 tab " + text + " x 7 days", LexContext.NONE);

        assertThat(tokens).noneMatch(token -> token.kind() == SigToken.Kind.FREQUENCY_CODE);
        assertThat(tokens).anySatisfy(token -> {
            assertThat(token.kind()).isEqualTo(SigToken.Kind.WORD);
            assertThat(token.text()).isEqualTo("q");
        });
    }

    @Test
    void shouldFindNoSiteSpelling_forNullText() {
        assertThat(SigLexer.hasSiteSpelling(null)).isFalse();
        assertThat(SigLexer.hasSiteSpelling("1 OU daily")).isTrue();
    }

    /** The number helpers {@code RxUtil} shares with the parsers read null, blank and non-numeric text as no number. */
    @Test
    void shouldReadNoNumber_forNullBlankOrNonNumericText() {
        assertThat(SigVocabulary.isPlainInteger(null)).isFalse();
        assertThat(SigVocabulary.isPlainInteger("")).isFalse();
        assertThat(SigVocabulary.isPlainInteger("12a")).isFalse();
        assertThat(SigVocabulary.isPlainInteger("12")).isTrue();
        assertThat(SigVocabulary.convertWordToNumerical(null)).isEqualTo("0");
        assertThat(SigVocabulary.convertWordToNumerical(" null ")).isEqualTo("0");
        assertThat(SigVocabulary.convertWordToNumerical("two")).isEqualTo("2");
        assertThat(SigVocabulary.isStringToNumber(null)).isFalse();
        assertThat(SigVocabulary.isStringToNumber("  ")).isFalse();
        assertThat(SigVocabulary.isStringToNumber("2.5")).isTrue();
    }
}
