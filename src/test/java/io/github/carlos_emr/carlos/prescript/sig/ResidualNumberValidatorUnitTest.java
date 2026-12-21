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

import io.github.carlos_emr.carlos.prescript.sig.EyeSiteResolver.EyeDoseClause;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig.QuantityEligibility;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ResidualNumberValidator} and its consequence in {@link SigParser} (rule R8):
 * while a number in the dosing clause is read by no parser, no quantity is suggested.
 *
 * <p>The cases that the removed text audit ({@code SigParser#auditResidualNumericTokens}) carried
 * moved here, restated against the spans the parsers report.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("ResidualNumberValidator unread numbers")
class ResidualNumberValidatorUnitTest {

    private static final ProductContext TABLET = ProductContext.ofForm("TABLET");

    private final SigParser parser = SigParser.DEFAULT;
    private final ResidualNumberValidator validator = ResidualNumberValidator.DEFAULT;

    private static List<String> unread(ParsedSig parsed) {
        return parsed.residualNumericTokens().stream().map(SigToken::text).toList();
    }

    /** Rule R8 as the parse answers it: a number read by no parser withholds the quantity. */
    @Nested
    @DisplayName("withholding the quantity")
    class Withholding {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
            "Take 1 tablet by mouth three times daily for 10 days",
            "Take 1 tablet 4 times per day x 7 days",
            "1 OU 2 times daily x 7 days",
            "Take 1-2 tabs PO Q4-6H prn x 5 days",
            "Take 1 and 1/2 tabs BID x 7 days"
        })
        void shouldExplainEveryNumber_whenAParserReadIt(String sig) {
            assertThat(parser.parse(sig, TABLET).residualNumericTokens()).isEmpty();
        }

        @ParameterizedTest(name = "{0} leaves {1} unread")
        @CsvSource(delimiter = '|', value = {
            "Take 1 tab BID x 7 days 3 | 3",
            "Take 1 tab 2 BID x 7 days | 1"
        })
        void shouldWithholdTheQuantity_whenANumberIsUnread(String sig, String number) {
            ParsedSig parsed = parser.parse(sig, TABLET);

            assertThat(unread(parsed)).containsExactly(number);
            assertThat(parsed.frequencyCode()).isEqualTo("BID");
            assertThat(parsed.suggestedQuantity()).isNull();
            assertThat(parsed.eligibility()).isEqualTo(QuantityEligibility.MANUAL_ONLY);
            assertThat(parsed.suggestionSites()).isZero();
            assertThat(parsed.clarifications()).isEmpty();
        }

        @Test
        void shouldKeepEveryParsedField_whenTheQuantityIsWithheld() {
            ParsedSig read = parser.parse("Take 1 tab BID x 7 days", TABLET);
            ParsedSig withheld = parser.parse("Take 1 tab BID x 7 days 3", TABLET);

            assertThat(withheld.minDose()).isEqualTo(read.minDose());
            assertThat(withheld.maxDose()).isEqualTo(read.maxDose());
            assertThat(withheld.method()).isEqualTo(read.method());
            assertThat(withheld.route()).isEqualTo(read.route());
            assertThat(withheld.duration()).isEqualTo(read.duration());
            assertThat(withheld.durationUnit()).isEqualTo(read.durationUnit());
            assertThat(withheld.dispensingSites()).isEqualTo(read.dispensingSites());
            assertThat(withheld.courseTotal()).isEqualTo(read.courseTotal());
            assertThat(withheld.saveBlocker()).isEqualTo(read.saveBlocker());
            assertThat(read.suggestedQuantity()).isEqualTo(14);
        }

        @Test
        void shouldWithholdNoCorpusQuantity_forTheValidationCorpus() throws IOException {
            List<String> withheld = new ArrayList<>();
            SigValidationCorpusUnitTest.corpusRows().filter(row -> row.expectedQty() > 0).forEach(row -> {
                ProductContext ctx = new ProductContext(row.drugForm(), row.dosage(), row.unit(), row.unitName(),
                        "0", "", false);
                ParsedSig parsed = parser.parse(row.sig(), ctx);
                if (!parsed.residualNumericTokens().isEmpty()
                        || !Integer.valueOf(row.expectedQty()).equals(parsed.suggestedQuantity())) {
                    withheld.add(row.sig() + " " + unread(parsed));
                }
            });

            assertThat(withheld).isEmpty();
        }

        @Test
        void shouldWithholdTheTaperQuantity_whenAStepLeavesANumberUnread() {
            ParsedSig read = parser.parse("Take 2 tabs BID x 3 days then 1 tab BID x 3 days", ProductContext.EMPTY);
            ParsedSig withheld = parser.parse("Take 2 tabs BID x 3 days then 1 tab 2 BID x 3 days", ProductContext.EMPTY);

            assertThat(read.suggestedQuantity()).isEqualTo(18);
            assertThat(unread(withheld)).containsExactly("1");
            // The offset indexes the second step's own text, "1 tab 2 BID x 3 days" read after "Take".
            assertThat(withheld.residualNumericTokens().get(0).start()).isEqualTo(5);
            assertThat(withheld.suggestedQuantity()).isNull();
            assertThat(withheld.eligibility()).isEqualTo(QuantityEligibility.MANUAL_ONLY);
        }
    }

    /** What each parser reports it read, through the whole parse. */
    @Nested
    @DisplayName("the spans the parsers report")
    class ParserSpans {

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "250 mg/5 mL: take 7.5 mL PO TID x 10 days                        | ORAL SUSPENSION",
            "Take 2 x 500 mg tabs PO BID x 7 days                             | TABLET",
            "Take 1 875/125 tab BID x 7 days                                  | TABLET",
            "Take 30 min before breakfast 1 tablet PO daily x 30 days         | TABLET",
            "Take 1 sachet in 125 mL water daily x 14 days                    | POWDER",
            "Take 1 tab BID x 7 days #30                                      | TABLET",
            "Take 1 tab BID x 7 days starting 3-15                            | TABLET",
            "Take 1 tab if SBP > 140 BID x 7 days                             | TABLET",
            "Take 1 tab if A1C = 7 BID x 7 days                               | TABLET",
            "Take 1 tab BID x 7 days, max 8 tablets per day                   | TABLET",
            "Instill 4 drops total, 2 drops each eye, 2 drops OU BID x 7 days | OPHTHALMIC SOLUTION",
            "Take 1 tab daily 3 days a week x 4 weeks                         | TABLET",
            "Take 1 tab PO BID x 30 days for type 2 diabetes                  | ''",
            "Take 1 tablet BID if BP 120-140 for 7 days                       | TABLET",
            "Take 1 tablet daily if INR 2.0-3.0 for 7 days                    | TABLET",
            "Take 1 tab x 3/7 BID x 3 days                                    | TABLET",
            "Take 6 tabs po 1/7 weekly x 12 weeks                             | TABLET",
            "Take 1 tab PO BID x 7 days. Max. 4 tabs/day, 1 tab at a time     | TABLET",
            "Take 1 tab PO BID x 7 days. Max. 8 tablets/day, 2 tablets per dose | TABLET",
            "Take 1 tablet daily x 2 days then 1 tablet BID x 3 days (dispense 8 tablets for 5 days) | TABLET"
        })
        void shouldReadEveryNumber_whenAParserSetItAsideOrUsedIt(String sig, String form) {
            ParsedSig parsed = parser.parse(sig, ProductContext.ofForm(form));

            assertThat(parsed.residualNumericTokens()).isEmpty();
            assertThat(parsed.suggestedQuantity()).isNotNull();
        }

        // The cases the removed eye-site audit pinned: each clause reads its eye site.
        @ParameterizedTest(name = "{0} on {1} flags no residual number")
        @CsvSource(delimiter = '|', value = {
            "1 OU BID x 7 days | OPHTHALMIC SOLUTION | 28",
            "1 OS QID x 7 days | OPHTHALMIC SOLUTION | ''",
            "2 O.U. daily      | EYE DROPS           | ''",
            "1 OU BID x 7 days | ''                  | ''"
        })
        void shouldFlagNoResidualNumber_whenTheClauseReadsTheEyeSite(String sig, String form, String quantity) {
            ParsedSig parsed = parser.parse(sig, new ProductContext(form, "", "", "", quantity, "", false));

            assertThat(parsed.residualNumericTokens()).isEmpty();
        }

        // The removed audit read each clause alone so that a site in one clause did not make the
        // "ou" of another a site. The "one" of the later sentence is now set aside with its note
        // sentence, which no parser reads from, so the answer is unchanged.
        @ParameterizedTest
        @ValueSource(strings = {"Check BP per O.S. Take 1 tab daily. HR ou one", "per O.S., check rate. one. HR ou ou one\n2"})
        void shouldFlagNoNumber_whenItStandsInALaterNoteSentence(String sig) {
            assertThat(parser.parse(sig, ProductContext.EMPTY).residualNumericTokens()).isEmpty();
            assertThat(parser.parse(sig, new ProductContext("", "", "", "", "", "", true)).residualNumericTokens())
                    .isEmpty();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
            "Take 1 tab daily x 30 days. Hold the tablet in your mouth for 30 seconds before swallowing.",
            "Inhale 2 puffs BID x 30 days. Hold breath for 10 seconds, then rinse mouth.",
            "Take 1 tab daily x 30 days. Use an extra method of contraception for 7 days."
        })
        void shouldReadNoNumber_inALaterSentenceNoParserReadFrom(String sig) {
            ParsedSig parsed = parser.parse(sig, TABLET);

            assertThat(parsed.residualNumericTokens()).isEmpty();
            assertThat(parsed.suggestedQuantity()).isNotNull();
        }

        @Test
        void shouldStillReadALaterSentence_whenItOpensWithANumber() {
            assertThat(unread(parser.parse("Take 1 tab BID x 7 days. 3", TABLET))).containsExactly("3");
        }

        @Test
        void shouldReadNoNumber_inANoteTheDosingClauseEndsBefore() {
            ParsedSig parsed = parser.parse("Take 1 tab BID x 7 days, check BP 2 times daily", TABLET);

            assertThat(parsed.residualNumericTokens()).isEmpty();
            assertThat(parsed.suggestedQuantity()).isEqualTo(14);
        }

        @Test
        void shouldFlagAnUnreadRate_whenItIsWrittenAfterEvery() {
            assertThat(unread(parser.parse("Take 1 tab every 30 minutes x 7 days", TABLET))).containsExactly("30");
        }

        @Test
        void shouldFlagTheFirstAmount_whenOnlyTheSecondOfTwoIsRead() {
            // "OD" is read as the frequency, so "every 4 to 6 hours" is read by no parser.
            ParsedSig parsed = parser.parse("Rub well in 1-2 OD every 4 to 6 hours for 28 days for pain",
                    ProductContext.EMPTY);

            assertThat(unread(parsed)).containsExactly("4", "6");
            assertThat(parsed.suggestedQuantity()).isNull();
        }
    }

    /**
     * Every span indexes the administration text of the document being read; each derived text
     * maps onto it as written here.
     */
    @Nested
    @DisplayName("span mapping")
    class SpanMapping {

        @Test
        void shouldIndexTheRewrittenFraction_whenAFractionIsWrittenInWords() {
            // "one and a half" is read as "1 1/2" in the administration text; the dose span covers it
            // there and the stray "3" is reported at its offset in that text.
            assertThat(parser.parse("Take one and a half tabs BID x 7 days", TABLET).residualNumericTokens()).isEmpty();
            ParsedSig parsed = parser.parse("Take one and a half tabs BID x 7 days 3", TABLET);

            assertThat(unread(parsed)).containsExactly("3");
            assertThat(parsed.suggestedQuantity()).isNull();
        }

        @Test
        void shouldIndexTheWrittenOr_whenAFrenchOuJoinsTwoAmounts() {
            // The lexer's "ou" is written "or" in place, so every offset after it is unchanged.
            assertThat(parser.parse("Take 1 ou 2 tabs BID x 7 days", ProductContext.EMPTY).residualNumericTokens())
                    .isEmpty();
            ParsedSig parsed = parser.parse("Take 1 ou 2 tabs BID x 7 days 3", ProductContext.EMPTY);

            assertThat(unread(parsed)).containsExactly("3");
            assertThat(parsed.residualNumericTokens().get(0).start()).isEqualTo(30);
        }

        @Test
        void shouldIndexTheComposedStep_whenATaperStepInheritsItsMethod() {
            ParsedSig parsed = parser.parse("Take 1 tablet BID x 7 days then 1 tab 2 daily x 7 days", ProductContext.EMPTY);

            assertThat(unread(parsed)).containsExactly("1");
            assertThat(parsed.residualNumericTokens().get(0).start()).isEqualTo(5);
        }

        @Test
        void shouldIndexTheDosingClause_whenItIsReadFromTheFrequency() {
            // The dosing clause is read on from the end of the frequency and ends before the note; a
            // number after its end is never given to the validator.
            ParsedSig parsed = parser.parse("Take 1 tab BID x 7 days, check BP 2 times daily", TABLET);

            assertThat(parsed.residualNumericTokens()).isEmpty();
        }
    }

    /** The validator itself, over a document built by hand. */
    @Nested
    @DisplayName("the validator")
    class Validator {

        private SigDocument document(String text) {
            List<SigToken> tokens = SigLexer.DEFAULT.tokenize(text, LexContext.NONE);
            SigStep step = new SigStep(0, text, text, new EyeDoseClause(text, null, List.of()), false, -1, -1, List.of());
            return new SigDocument(SigText.of(text), text, tokens, false, List.of(step), step, step, LexContext.NONE,
                    List.of());
        }

        private List<String> unexplained(String text, String dosing, TextSpan... consumed) {
            return validator.unexplainedNumbers(document(text), dosing, Arrays.asList(consumed)).stream()
                    .map(SigToken::text).toList();
        }

        @Test
        void shouldReportEveryNumber_whenNothingWasConsumed() {
            String text = "Take 1 tab 2 BID";

            assertThat(unexplained(text, text)).containsExactly("1", "2");
        }

        @Test
        void shouldExplainANumber_whenASpanOverlapsIt() {
            String text = "Take 1 tab 2 BID";

            assertThat(unexplained(text, text, new TextSpan(4, 6))).containsExactly("2");
            assertThat(unexplained(text, text, new TextSpan(0, 16))).isEmpty();
        }

        @Test
        void shouldSweepTheSpans_whenTheyAreGivenOutOfOrderOrNull() {
            String text = "Take 1 tab 2 BID x 7 days 3";

            assertThat(unexplained(text, text, new TextSpan(17, 25), null, new TextSpan(5, 6), new TextSpan(9, 9)))
                    .containsExactly("2", "3");
        }

        @Test
        void shouldExplainEveryNumberALongSpanCovers_whenShorterSpansStartInsideIt() {
            String text = "Take 1 tab 2 BID x 7 days 3";

            assertThat(unexplained(text, text, new TextSpan(0, 27), new TextSpan(5, 6))).isEmpty();
        }

        @Test
        void shouldReportNoNumber_outsideTheDosingClauseOrInARegionSetAside() {
            String text = "Take 1 tab BID (dispense 30) x 7 days 3";
            String dosing = "Take 1 tab BID " + " ".repeat("(dispense 30)".length()) + " x 7 days";

            assertThat(unexplained(text, dosing, new TextSpan(5, 6))).containsExactly("7");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
            "for type 2 diabetes",
            "stage 3 disease",
            "for 10 years",
            "LU Code 123",
            "Repeats 2",
            "check A1C",
            "dose per m2",
            "hold for 30 seconds",
            "stay upright for 30 minutes",
            "30 minutes before breakfast",
            "2 hours after meals",
            "at 8 AM",
            "on a 28 day cycle",
            "4 cycles"
        })
        void shouldExplainANumber_whenItIsProse(String text) {
            assertThat(unexplained(text, text)).isEmpty();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"every 30 minutes before meals", "q 2 hours after meals", "x7 days", "take 30 minutes"})
        void shouldReportANumber_whenItIsARateOrACountRatherThanProse(String text) {
            assertThat(unexplained(text, text)).isNotEmpty();
        }
    }
}
