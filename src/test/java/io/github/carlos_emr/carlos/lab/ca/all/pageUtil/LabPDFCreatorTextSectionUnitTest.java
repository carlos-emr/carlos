/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.lab.ca.all.parsers.MEDITECHHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.PATHL7Handler;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Prints Excelleris (and MEDITECH) reports made only of text results and reads every result back from the PDF.
 *
 * <p>OpenPDF leaves an unfinished last table row out without a word, so a result that fills only
 * part of a row disappears from the printed, faxed and referred copy while the screen shows it.</p>
 */
@Tag("unit")
@Tag("lab")
@Tag("pdf")
@DisplayName("Lab PDF of an all-text Excelleris report")
class LabPDFCreatorTextSectionUnitTest extends CarlosUnitTestBase {

    private static String order(int number, String section) {
        return "OBR|" + number + "||ACC4300|" + section + "^FAKE exam " + number + "||20261005100000|20261005100000|||||||20261005100000"
                + "||99999^FAKE-ORDERING^DOC||||||20261005115500||" + section + "|F|||99999^FAKE-ORDERING^DOC";
    }

    private static String text(int number, String subId, String value) {
        return "OBX|" + number + "|TX|FAKE-" + number + "^Remark " + number + "|" + subId + "|" + value + "||||||F|||20261005115500";
    }

    private static List<String> print(String... orders) throws Exception {
        try (PDDocument pdf = pdf(orders)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(pdf).lines().map(String::strip).toList();
        }
    }

    private static PDDocument pdf(String... orders) throws Exception {
        return pdf(excelleris(orders));
    }

    private static PATHL7Handler excelleris(String... orders) throws Exception {
        List<String> segments = new ArrayList<>(List.of(
                "MSH|^~\\&|PATHL7|CW|CARLOS|TEST|20261005120000||ORU^R01|TEST4300|P|2.3|||ER|AL",
                "PID||9999999999|9999999999||FAKE-TEXT^REPORT||19800101|F",
                "ORC|RE||ACC4300|||||||||99999^FAKE-ORDERING^DOC"));
        segments.addAll(List.of(orders));
        PATHL7Handler handler = new PATHL7Handler();
        handler.init(String.join("\r\n", segments));
        assertThat(handler.isReportData()).as("every result is text").isTrue();
        return handler;
    }

    private static MEDITECHHandler meditech(String value) throws Exception {
        MEDITECHHandler handler = new MEDITECHHandler();
        handler.init(String.join("\n",
                "MSH|^~\\&|ITS|FAKE|CARLOS|TEST|20261005120000||ORU^R01|TEST4300|P|2.3|||",
                "PID|1||9999||FAKE-TEXT^REPORT||19800101|F",
                "OBR|1||ACC4300|RAD^FAKE exam||20261005100000|20261005100000|||||||20261005100000"
                        + "||99999^FAKE-ORDERING^DOC||||||20261005115500||ITS|F",
                "OBX|1|FT|RPT^Report||" + value + "||||||F|||20261005115500"));
        assertThat(handler.isReportData()).as("the report is text").isTrue();
        return handler;
    }

    private static PDDocument pdf(MessageHandler handler) throws Exception {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            LabPDFCreator creator = new LabPDFCreator();
            creator.setOs(out);
            creator.setHandler(handler);
            creator.printPdf();
            return Loader.loadPDF(out.toByteArray());
        }
    }

    /** The words of a report as far as they are on the paper; the text of a PDF also holds what runs off it. */
    private static List<String> wordsOnThePaper(String... orders) throws Exception {
        try (PDDocument pdf = pdf(orders)) {
            PDFTextStripper stripper = new PDFTextStripper() {
                @Override
                protected void processTextPosition(TextPosition glyph) {
                    if (glyph.getXDirAdj() + glyph.getWidthDirAdj() <= glyph.getPageWidth()) {
                        super.processTextPosition(glyph);
                    }
                }
            };
            stripper.setSortByPosition(true);
            return List.of(stripper.getText(pdf).split("\\s+"));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    void shouldPrintEveryTextResultOnItsOwnLine_whenResultsAreNotNumbered(int results) throws Exception {
        List<String> segments = new ArrayList<>(List.of(order(1, "PATH")));
        List<String> values = IntStream.rangeClosed(1, results).mapToObj(n -> "FAKE finding " + n).toList();
        for (int n = 1; n <= results; n++) {
            segments.add(text(n, "", values.get(n - 1)));
        }

        List<String> lines = print(segments.toArray(String[]::new));

        assertThat(lines).containsSubsequence(values);
        assertThat(lines).contains("Remark " + results, "END OF REPORT");
    }

    @Test
    void shouldPrintBothResults_whenEachSectionHasOnlyOne() throws Exception {
        assertThat(print(
                order(1, "PATH"), text(1, "", "FAKE first section finding"),
                order(2, "TRAN"), text(1, "", "FAKE second section finding")))
                .containsSubsequence("FAKE first section finding", "FAKE second section finding", "END OF REPORT");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "1"})
    void shouldPrintEachLineBelowTheOther_whenOneResultHasSeveralLines(String subId) throws Exception {
        assertThat(print(order(1, "PATH"),
                text(1, subId, "FAKE low sodium~FAKE repeat within 24 h~FAKE call the laboratory")))
                .containsSubsequence("FAKE repeat within 24 h", "FAKE call the laboratory")
                .anyMatch(line -> line.contains("FAKE low sodium") && !line.contains("FAKE repeat"));
    }

    @Test
    void shouldPrintUnnumberedComment_afterNumberedLines() throws Exception {
        assertThat(print(order(1, "TRAN"), text(1, "1", "FAKE dictated line"), text(2, "2", "FAKE second line"),
                text(3, "", "FAKE closing comment"), text(4, "4", "FAKE line after the comment")))
                .contains("FAKE second line")
                .containsSubsequence("FAKE closing comment", "FAKE line after the comment");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "2"})
    void shouldKeepLongTextOnThePaper_afterOneNumberedLine(String subId) throws Exception {
        List<String> words = IntStream.rangeClosed(1, 120).mapToObj(n -> "word" + n).toList();

        assertThat(wordsOnThePaper(order(1, "TRAN"), text(1, "1", "FAKE dictated line"),
                text(2, subId, String.join(" ", words)))).containsSubsequence(words);
    }

    @Test
    void shouldKeepLongTextOnThePaper_whenItIsTheFirstNumberedLine() throws Exception {
        List<String> words = IntStream.rangeClosed(1, 120).mapToObj(n -> "word" + n).toList();

        assertThat(wordsOnThePaper(order(1, "TRAN"), text(1, "1", String.join(" ", words)),
                text(2, "2", "FAKE second line"))).containsSubsequence(words);
    }

    @Test
    void shouldPrintTheDateBesideTheFirstLine_whenLinesAreNumbered() throws Exception {
        assertThat(print(order(1, "TRAN"), text(1, "1", "FAKE dictated line"), text(2, "2", "FAKE second line")))
                .anyMatch(line -> line.startsWith("FAKE dictated line") && line.endsWith("2026-10-05 11:55:00"));
    }

    @Test
    void shouldPrintWholeResult_whenItIsLongerThanOnePage() throws Exception {
        List<String> words = IntStream.rangeClosed(1, 4000).mapToObj(n -> "word" + n).toList();

        List<String> printed = print(order(1, "PATH"), text(1, "", String.join(" ", words)));

        assertThat(String.join(" ", printed).split("\\s+")).contains("word1", "word2000", "word4000");
        assertThat(List.of(String.join(" ", printed).split("\\s+"))).containsAll(words);
    }

    /** A first line that leaves room for the date, above lines that need the width of the page. */
    private static List<String> sheet(int lines) {
        return IntStream.rangeClosed(1, lines).mapToObj(n -> "FAKE line " + n
                + " of a dictated report that is as wide as an eighty column sheet is"
                + (n == 1 ? "" : " or a few words wider")).toList();
    }

    private static Stream<MessageHandler> reportsInOneBlock(int lines) throws Exception {
        String block = String.join("\\.br\\", sheet(lines));
        return Stream.of(excelleris(order(1, "TRAN"), text(1, "", block)),
                excelleris(order(1, "TRAN"), text(1, "1", block)), meditech(block));
    }

    static Stream<MessageHandler> reportsOfOneSheet() throws Exception {
        return reportsInOneBlock(40);
    }

    static Stream<MessageHandler> reportsOfSeveralSheets() throws Exception {
        return reportsInOneBlock(150);
    }

    @ParameterizedTest
    @MethodSource("reportsOfOneSheet")
    void shouldKeepTheLinesOfTheReport_whenItIsSentAsOneBlock(MessageHandler report) throws Exception {
        try (PDDocument pdf = pdf(report)) {
            assertThat(withoutDates(linesOf(pdf, 1))).containsSubsequence(sheet(40)).contains("END OF REPORT");
            assertThat(pdf.getNumberOfPages()).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @MethodSource("reportsOfSeveralSheets")
    void shouldStartTheTextOnTheFirstPage_whenOneBlockNeedsSeveral(MessageHandler report) throws Exception {
        try (PDDocument pdf = pdf(report)) {
            List<String> lines = new ArrayList<>();
            for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                List<String> printed = linesOf(pdf, page);
                assertThat(printed).as("page " + page).anyMatch(line -> line.startsWith("FAKE line "));
                lines.addAll(printed);
            }
            assertThat(withoutDates(lines)).containsSubsequence(sheet(150));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {19, 20, 21, 22})
    void shouldKeepTheNameOfAResultWithItsText_whenThePageEnds(int linesAbove) throws Exception {
        List<String> segments = new ArrayList<>(List.of(order(1, "PATH"),
                text(1, "", String.join("\\.br\\", sheet(linesAbove)))));
        IntStream.rangeClosed(2, 60).forEach(n -> segments.add(text(n, "", "FAKE finding " + n)));

        try (PDDocument pdf = pdf(segments.toArray(String[]::new))) {
            assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
            for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                assertThat(linesOf(pdf, page).stream().filter(line -> line.matches("(Remark|FAKE finding) \\d+")).toList())
                        .last().asString().as("last result on page " + page).startsWith("FAKE finding");
            }
        }
    }

    private static List<String> withoutDates(List<String> lines) {
        return lines.stream().map(line -> line.replaceFirst(" +2026-10-05 1.:..:00$", "")).toList();
    }

    private static List<String> linesOf(PDDocument pdf, int page) throws Exception {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setSortByPosition(true);
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        return stripper.getText(pdf).lines().map(String::strip).toList();
    }
}
