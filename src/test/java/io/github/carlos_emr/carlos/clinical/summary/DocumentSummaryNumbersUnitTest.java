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
package io.github.carlos_emr.carlos.clinical.summary;

import static io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgentProtocol.JSON;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The numbers check on a draft summary, offline and with FAKE text only: a digit-number a summary writes should
 * be in the document by its value, so a swapped dose cannot pass on one shared word. The rule is REPORT ONLY in
 * the host (a refusal costs the whole summary, and a model may legitimately compute a number); these tests pin
 * what it reads, what it reports, and the cases that a report is expected for (the limits) so nobody is surprised.
 * Nothing calls a model.
 */
@Tag("unit")
class DocumentSummaryNumbersUnitTest {

    private static final String LETTER = "FAKE note. Metformin 500 mg twice daily. Review on 2027-03-04 at 09:10.\n"
            + "Creatinine 88 umol/L. Weight 72.5 kg. Une dose de 2,5 mg le matin. Visit 12.03.2024.";

    @Test
    void shouldReadDecimalsAndThousandsByTheirValue_notAsWholeNumbers() {
        assertThat(DocumentSummaryNumbers.value("2.5")).isEqualTo("2.5");
        assertThat(DocumentSummaryNumbers.value("2,5")).isEqualTo("2.5");
        assertThat(DocumentSummaryNumbers.value("0.50")).isEqualTo("0.5");
        assertThat(DocumentSummaryNumbers.value("1.0")).isEqualTo("1");
        assertThat(DocumentSummaryNumbers.value("05")).isEqualTo("5");
        assertThat(DocumentSummaryNumbers.value("1,000,000")).isEqualTo("1000000");
        assertThat(DocumentSummaryNumbers.value("1,000.5")).isEqualTo("1000.5");
        assertThat(DocumentSummaryNumbers.value("1.000,5")).isEqualTo("1000.5");
        assertThat(DocumentSummaryNumbers.numbers("take .5 tablet").get(0).value()).isEqualTo("0.5");
        assertThat(DocumentSummaryNumbers.numbers("5 mg,10 mg")).extracting("value").containsExactly("5", "10");
    }

    @Test
    void shouldKeepANumberThatReadsTwoWaysOrIsADate_asWritten() {
        assertThat(DocumentSummaryNumbers.value("1,500")).startsWith("~");
        assertThat(DocumentSummaryNumbers.value("1.500")).startsWith("~");
        assertThat(DocumentSummaryNumbers.value("12.03.2024")).startsWith("~");
    }

    @Test
    void shouldAcceptNumbersTheDocumentStates_inEitherDecimalConvention() {
        assertThat(DocumentSummaryNumbers.firstUnsupported("Metformin 500 mg twice daily.", LETTER)).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Weight 72.5 kg, review 2027-03-04 at 09:10.", LETTER)).isNull();
        // The French note writes 2,5; an English summary may write 2.5, and the reverse.
        assertThat(DocumentSummaryNumbers.firstUnsupported("A dose of 2.5 mg each morning.", LETTER)).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Poids 72,5 kg.", LETTER)).isNull();
    }

    @Test
    void shouldFlagASwappedOrInventedNumber_andNameTheNumberTheStatementWrote() {
        assertThat(DocumentSummaryNumbers.firstUnsupported("Metformin 850 mg twice daily.", LETTER)).isEqualTo("850");
        assertThat(DocumentSummaryNumbers.firstUnsupported("Weight 725 kg.", LETTER)).isEqualTo("725");
        // A decimal is never read as a whole number: 72.5 does not allow 725, 72 or 5.
        assertThat(DocumentSummaryNumbers.firstUnsupported("Weight 72 kg.", LETTER)).isEqualTo("72");
        assertThat(DocumentSummaryNumbers.firstUnsupported("Take 25 mg.", LETTER)).isEqualTo("25");
    }

    @Test
    void shouldReadNumbersFusedToTheTextAroundThem_asPdfExtractionLeavesThem() {
        // Agent 3's PDFBox run (1 December 2026, six FAKE text PDFs): extraction fuses a table's unit and its
        // reference range ("x10^9/L4.0-11.0") and a label and its value ("(FAKE)PHN:1234"). The rule must still
        // find each number by its value, so a fused range can never make a true summary number "unsupported".
        assertThat(DocumentSummaryNumbers.numbers("WBC 6.1 x10^9/L4.0-11.0")).extracting("value")
                .containsExactly("6.1", "10", "4", "11"); // the "10" of x10^9 is read; its exponent 9 is not
        assertThat(DocumentSummaryNumbers.numbers("L4.0-11.0")).extracting("value").containsExactly("4", "11");
        assertThat(DocumentSummaryNumbers.firstUnsupported("The normal range is 4.0 to 11.0.", "WBC 6.1 x10^9/L4.0-11.0"))
                .isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("WBC is 6.1.", "WBC 6.1 x10^9/L4.0-11.0")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("PHN 1234.", "(FAKE)PHN:1234")).isNull();
        // Fusing hides nothing: a number the document does not state is still named.
        assertThat(DocumentSummaryNumbers.firstUnsupported("The range is 4.0 to 12.0.", "WBC 6.1 x10^9/L4.0-11.0"))
                .isEqualTo("12.0");
    }

    @Test
    void shouldAcceptANumberTheDocumentGivesAsAWord_inEnglishAndFrench() {
        assertThat(DocumentSummaryNumbers.firstUnsupported("Take 2 tablets.", "Take two tablets.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Prendre 3 comprimés.", "Prendre trois comprimés.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Take 0.5 tablet.", "Take half a tablet.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Take 4 tablets.", "Take two tablets.")).isEqualTo("4");
    }

    @Test
    void shouldNotLetAWordThatIsMostlySomethingElseStandForADigit() {
        // "second" (a unit of time), "both", "cent" (per cent), "od" (the right eye) and the French article "un":
        // each would let a digit pass wherever it appears, which would hide what the report rate is for.
        assertThat(DocumentSummaryNumbers.firstUnsupported("Take 2 tablets.", "Take both tablets.")).isEqualTo("2");
        assertThat(DocumentSummaryNumbers.firstUnsupported("Wait 2 hours.", "Wait a second, then go.")).isEqualTo("2");
        assertThat(DocumentSummaryNumbers.firstUnsupported("Give 100 mg.", "Give 5 per cent.")).isEqualTo("100");
        assertThat(DocumentSummaryNumbers.firstUnsupported("Dosed 1 time a day.", "OD: pressure 12.")).isEqualTo("1");
        assertThat(DocumentSummaryNumbers.firstUnsupported("Prendre 1 comprimé.", "Un patient de 50 ans.")).isEqualTo("1");
    }

    @Test
    void shouldAcceptNumberWordsAboveTwelve_inEnglishAndFrench() {
        assertThat(DocumentSummaryNumbers.firstUnsupported("Stop after 15 days.", "Stop after fifteen days.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Give 20 mL.", "Give twenty mL.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Give 100 mg.", "Give one hundred mg.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Dans 30 jours.", "Dans trente jours.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Dans 15 jours.", "Dans quinze jours.")).isNull();
    }

    @Test
    void shouldAcceptADosingAbbreviationWrittenOut_asTimesADay() {
        assertThat(DocumentSummaryNumbers.firstUnsupported("Metformin 2 times a day.", "Metformin BID.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Take 3 times a day.", "Take TID.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Dosed 3 times a day.", "Dosed q8h.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Dosed 4 times a day.", "Dosed q6h.")).isNull();
        // A different frequency is still reported.
        assertThat(DocumentSummaryNumbers.firstUnsupported("Dosed 4 times a day.", "Dosed q8h.")).isEqualTo("4");
    }

    @Test
    void shouldAcceptAFullWidthDigitAndAThousandsSpace_asThePdfWritesThem() {
        // A full-width digit is the ASCII digit; "1 500" with a no-break or thin space is also 1500.
        assertThat(DocumentSummaryNumbers.firstUnsupported("Give 50 mg.", "Give ５０ mg.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Count 1500 cells.", "Count 1 500 cells.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Count 1500 cells.", "Count 1 500 cells.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Count 12500 cells.", "Count 12 500 cells.")).isNull();
        // The same text with the space still gives its two parts.
        assertThat(DocumentSummaryNumbers.firstUnsupported("Count 1 and 500.", "Count 1 500 cells.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Count 2500 cells.", "Count 1 500 cells.")).isEqualTo("2500");
    }

    @Test
    void shouldReadASuperscriptOrACaretExponentWithoutAskingForItsDigit() {
        // "x10⁹/L" in a lab table (real extractors keep the superscript) and "x10^9/L" in a summary.
        assertThat(DocumentSummaryNumbers.firstUnsupported("WBC 6.2 x10^9/L.", "WBC 6.2 x10⁹/L.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("WBC 6.2 x10⁹/L.", "WBC 6.2 x10⁹/L.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("WBC 6.2 x10^9/L.", "WBC 6.2 x10^9/L.")).isNull();
        // A Unicode minus before a digit changes nothing: the digits are read as they are.
        assertThat(DocumentSummaryNumbers.firstUnsupported("Change -3 mmol/L.", "Change −3 mmol/L.")).isNull();
    }

    @Test
    void shouldReadTheDigitsInNamesLikeTheDocumentDoes_whenTheNameIsThere() {
        assertThat(DocumentSummaryNumbers.firstUnsupported("Vitamin B12 low, HbA1c 7.1%.",
                "Low B12. HbA1c 7.1 %.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("CD4 count 350.", "CD4 350.")).isNull();
        // "HbA1c" against a document that says "A1c" still shares the digit; "B12" for "B-12" does too.
        assertThat(DocumentSummaryNumbers.firstUnsupported("HbA1c is 7.1.", "A1c 7.1.")).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Vitamin B-12.", "Vitamin B12.")).isNull();
        // A name's digit the document does not have is a report: "B6" is not in a note about B12.
        assertThat(DocumentSummaryNumbers.firstUnsupported("Vitamin B6 given.", "Low B12.")).isEqualTo("6");
    }

    @Test
    void shouldReportTheCasesTheRuleCannotKnow_asDocumentedLimits() {
        // These ARE reported (and the rule is report only for that reason): a model that computes a number is
        // not wrong, and a note's own number cannot be told from one the model made up.
        String record = "Date of birth 1960-04-12. Seen 2026-11-30. Amoxicillin 500 mg. Penicillin. Warfarin.\n"
                + "Started 2026-11-09, stopped 2026-11-30. Dose 500 mg.";
        // An age worked out from a date of birth.
        assertThat(DocumentSummaryNumbers.firstUnsupported("A 66-year-old patient.", record)).isEqualTo("66");
        // A count worked out from a list.
        assertThat(DocumentSummaryNumbers.firstUnsupported("Three medicines are listed.", record)).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("3 medicines are listed.", record)).isEqualTo("3");
        // A duration worked out from two dates.
        assertThat(DocumentSummaryNumbers.firstUnsupported("Taken for 21 days.", record)).isEqualTo("21");
        // A unit conversion.
        assertThat(DocumentSummaryNumbers.firstUnsupported("Dose 0.5 g.", record)).isEqualTo("0.5");
        // A number split over a line end reads as two numbers in the document and as one in a summary.
        assertThat(DocumentSummaryNumbers.firstUnsupported("Count 1500.", "Count 1,\n500 cells.")).isEqualTo("1500");
    }

    @Test
    void shouldAcceptTheWholePartsOfADateTheDocumentWrites_butNotThePartsOfADecimal() {
        assertThat(DocumentSummaryNumbers.firstUnsupported("Seen on 12 March 2024.", LETTER)).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("Seen on 13 March 2024.", LETTER)).isEqualTo("13");
        assertThat(DocumentSummaryNumbers.firstUnsupported("A dose of 2 mg.", "A dose of 2.5 mg.")).isEqualTo("2");
    }

    @Test
    void shouldIgnoreAStatement_withNoDigits() {
        assertThat(DocumentSummaryNumbers.firstUnsupported("Metformin is continued.", LETTER)).isNull();
        assertThat(DocumentSummaryNumbers.firstUnsupported("", LETTER)).isNull();
    }

    @Test
    void shouldOnlyReportASwappedDose_notRefuseTheSummary() throws Exception {
        String source = "Metformin 500 mg twice daily.";
        ObjectNode output = point("Metformin 850 mg twice daily.", source);
        try (LogCapture capture = LogCapture.forLogger(DocumentSummaryService.class)) {
            DocumentSummary result = new DocumentSummaryService(new StubAgent(output)).summarize(source);
            assertThat(result.points()).hasSize(1);
            assertThat(capture.messages()).anyMatch(message -> message.contains("number_not_in_source"));
            // Only the rule name is logged: never the number, nor a word of the document or the summary.
            assertThat(capture.messages()).noneMatch(message -> message.contains("850") || message.contains("Metformin"));
        }
    }

    @Test
    void shouldLogOneLinePerSummary_withCountsAndNoNumbersOrText() throws Exception {
        String source = "Metformin 500 mg twice daily. Review on 2027-03-04.";
        ObjectNode output = JSON.createObjectNode().put("overview", "Metformin 900 mg, a review on 2027-03-04.");
        var points = output.putArray("points");
        points.addObject().put("text", "Metformin 850 mg twice daily.").putArray("evidence").add("Metformin 500 mg twice daily.");
        points.addObject().put("text", "Review on 2027-03-04 and 2027-03-09.").putArray("evidence").add("Review on 2027-03-04.");
        try (LogCapture capture = LogCapture.forLogger(DocumentSummaryService.class)) {
            new DocumentSummaryService(new StubAgent(output)).summarize(source);
            var lines = capture.messages().stream().filter(message -> message.contains("rule hits")).toList();
            // One line for the summary: three misses (two points and the overview), over two points.
            assertThat(lines).hasSize(1);
            assertThat(lines.get(0)).contains("number_not_in_source=3").contains("over 2 points");
            assertThat(lines.get(0)).doesNotContain("850").doesNotContain("900").doesNotContain("Metformin");
        }
    }

    @Test
    void shouldOnlyReportAnOverviewNumber_notRefuseTheSummary() throws Exception {
        String source = "Metformin 500 mg twice daily.";
        ObjectNode output = point("Metformin 500 mg twice daily.", source);
        output.put("overview", "Metformin is one of 3 items listed.");
        try (LogCapture capture = LogCapture.forLogger(DocumentSummaryService.class)) {
            DocumentSummary result = new DocumentSummaryService(new StubAgent(output)).summarize(source);
            assertThat(result.points()).hasSize(1);
            assertThat(capture.messages()).anyMatch(message -> message.contains("number_not_in_source"));
        }
    }

    @Test
    void shouldReportNothing_whenEveryNumberIsTheDocumentsOwn() throws Exception {
        String source = "Metformin 500 mg twice daily. Review on 2027-03-04.";
        ObjectNode output = point("Metformin 500 mg twice daily.", "Metformin 500 mg twice daily.");
        output.put("overview", "Metformin 500 mg is recorded, with a review on 2027-03-04.");
        try (LogCapture capture = LogCapture.forLogger(DocumentSummaryService.class)) {
            DocumentSummary result = new DocumentSummaryService(new StubAgent(output)).summarize(source);
            assertThat(result.points()).hasSize(1);
            assertThat(capture.messages()).noneMatch(message -> message.contains("number_not_in_source"));
        }
    }

    private static ObjectNode point(String text, String excerpt) {
        ObjectNode output = JSON.createObjectNode().put("overview", excerpt);
        output.putArray("points").addObject().put("text", text).putArray("evidence").add(excerpt);
        return output;
    }

    private static final class StubAgent implements ClinicalSummaryAgent {
        private final JsonNode output;
        private StubAgent(JsonNode output) { this.output = output; }
        public String displayName() { return "synthetic offline boundary"; }
        public JsonNode generate(JsonNode request) { return output.deepCopy(); }
    }
}
