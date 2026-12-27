/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.report;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;
import static org.assertj.core.api.InstanceOfAssertFactories.FLOAT;
import static org.assertj.core.api.InstanceOfAssertFactories.STRING;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderRequest;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfRenderService;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.form.engine.report.PrintedPdf.Run;
import io.github.carlos_emr.carlos.form.engine.report.ReportRequest.Cell;
import io.github.carlos_emr.carlos.form.engine.report.ReportRequest.Kept;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import java.awt.Color;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.Raster;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@DisplayName("Printing the reports of a package")
class PdfReportRendererUnitTest {
    private static final String QUESTIONS = """
            {name: {text: 'Name'}, note: {type: 'text', text: 'Note'}, weight: {type: 'decimal', text: 'Weight'}, seen: {type: 'date', text: 'Seen on'},
             well: {type: 'boolean', text: 'Well'}, smokes: {type: 'boolean', text: 'Smokes', control: 'yesno'},
             level: {type: 'choice', text: 'Level', options: {'1': 'Low', '2': 'High'}},
             drug: {text: 'Drug', group: 'drugs'}, dose: {type: 'decimal', text: 'Dose', group: 'drugs'}, rate: {type: 'decimal', text: 'Rate'}}""";
    @TempDir
    private Path folder;
    private static final String FOOT = "Page 1 of 1 \u00b7 printed 2026-12-22";
    private String statement;
    private final PdfReportRenderer renderer = new PdfReportRenderer(HtmlPdfTestServices.newService(), () -> statement, Clock.fixed(Instant.parse("2026-12-22T17:00:00Z"), ZoneOffset.UTC));

    private ReportFixture sheet(String marks) {
        return report("sheets: [{id: 'a', size: [600, 800], marks: [" + marks + "]}]");
    }

    private ReportFixture report(String body) {
        return report(body, Map.of());
    }

    private ReportFixture report(String body, Map<String, byte[]> media) {
        return new ReportFixture(QUESTIONS, "{format: 1, reports: {r: {title: 'FAKE report', " + body + "}}}", media, folder);
    }

    private byte[] print(ReportFixture form, Map<String, Object> answers) throws ReportRefused {
        return renderer.render(form.request("r", null, answers));
    }

    private static byte[] png(int width, int height, Color colour) throws IOException {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < width; x++) for (int y = 0; y < height; y++) image.setRGB(x, y, y < height / 2 ? colour.getRGB() : Color.WHITE.getRGB());
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    /** A page of 200 by 100 points with a red block in the lower left quarter of the unrotated page. */
    private static byte[] pdf(int rotation) throws IOException {
        try (var document = new PDDocument()) {
            var page = new PDPage(new PDRectangle(200, 100));
            page.setRotation(rotation);
            document.addPage(page);
            try (var content = new PDPageContentStream(document, page)) {
                content.setNonStrokingColor(Color.RED);
                content.addRect(0, 0, 100, 50);
                content.fill();
            }
            var bytes = new ByteArrayOutputStream();
            document.save(bytes);
            return bytes.toByteArray();
        }
    }

    /** Stable stamps every page of a form with the statement of the clinic, the day of printing and the number of the page. */
    @Nested
    class Foot {
        private static final String LONG_STATEMENT = "The information transmitted is intended only for the person to whom it is addressed and may contain confidential, proprietary and/or privileged material. "
                + "Any unauthorized review, distribution or other use of or the taking of any action in reliance upon this information is prohibited. The contents of this message may be subject to privilege "
                + "and all rights to that privilege are expressly claimed and not waived. If you receive this in error, please contact the sender  and delete or destroy this message and any copies. Thank you";
        private static final String PAGES = "sheets: [{id: 'a', size: [600, 800], marks: []}, {id: 'b'}, {id: 'c', body: [{kind: 'element', tag: 'p', items: ['FAKE ']}]}, {id: 'd', size: [600, 800], marks: []}]";

        /** Letter page that is black from this height up. */
        private static byte[] art(int from) throws IOException {
            try (var document = new PDDocument()) {
                var page = new PDPage(PDRectangle.LETTER);
                document.addPage(page);
                try (var content = new PDPageContentStream(document, page)) {
                    content.addRect(0, from, 612, 792);
                    content.fill();
                }
                var bytes = new ByteArrayOutputStream();
                document.save(bytes);
                return bytes.toByteArray();
            }
        }

        private ReportFixture over(byte[] art, String marks) {
            return report("sheets: [{id: 'full', background: {asset: 'assets/a.pdf'}, marks: [" + marks + "]}]", Map.of("assets/a.pdf", art));
        }

        private static List<Run> foot(byte[] pdf, int page) {
            return PrintedPdf.runs(pdf).stream().filter(run -> run.page() == page && run.y() < 48).toList();
        }

        @Test
        void shouldStandOnEveryPage_ofEveryKind() throws Exception {
            statement = " FAKE Clinic: \n CONFIDENTIAL ";
            var pages = PrintedPdf.pages(print(report(PAGES.replace("{id: 'd',", "{id: 'd', background: {asset: 'assets/p.png'},"), Map.of("assets/p.png", png(60, 80, Color.RED))),
                    Map.of("name", "FAKE-Doe", "note", "FAKE ".repeat(9000))));
            assertThat(pages).hasSizeGreaterThan(5);
            for (int i = 0; i < pages.size(); i++) assertThat(pages.get(i)).as("page %s", i + 1).contains("FAKE Clinic: CONFIDENTIAL", "Page " + (i + 1) + " of " + pages.size(), "printed 2026-12-22");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " \n"})
        void shouldNumberPages_withoutAStatement(String nothing) throws Exception {
            statement = nothing.isEmpty() ? null : nothing;
            assertThat(PrintedPdf.pages(print(sheet(""), Map.of()))).singleElement().asString().isEqualToIgnoringWhitespace(FOOT);
        }

        @Test
        void shouldWrapLongStatement_insideThePage() throws Exception {
            statement = LONG_STATEMENT;
            byte[] pdf = print(sheet(""), Map.of());
            assertThat(PrintedPdf.pages(pdf)).singleElement().asString().isEqualToIgnoringWhitespace(LONG_STATEMENT + " \u00b7 " + FOOT);
            assertThat(foot(pdf, 1)).hasSizeBetween(3, 5).allSatisfy(run -> {
                assertThat(run.x()).isGreaterThan(17);
                assertThat(run.x() + run.width()).isLessThan(583);
                assertThat(run.size()).isEqualTo(6.5f);
            });
        }

        @ParameterizedTest
        @CsvSource({"40, 6.5", "22, 6.5", "17, 5"})
        void shouldGetSmaller_untilItFitsBelowTheForm(int free, float size) throws Exception {
            statement = LONG_STATEMENT;
            byte[] pdf = print(over(art(free), ""), Map.of());
            assertThat(PrintedPdf.pages(pdf)).singleElement().asString().containsIgnoringWhitespaces("confidential", "Thank you \u00b7 " + FOOT);
            assertThat(foot(pdf, 1)).allSatisfy(run -> {
                assertThat(run.size()).isLessThanOrEqualTo(size).isGreaterThanOrEqualTo(4.5f);
                assertThat(run.y() + 0.7f * run.size()).isLessThan(free);
                assertThat(run.y()).isGreaterThan(2);
            });
        }

        /** Many printers cut off the last 4 mm of the paper. */
        @Test
        void shouldGetSmaller_beforeItStandsAtTheEdgeOfTheSheet() throws Exception {
            statement = LONG_STATEMENT;
            byte[] pdf = print(report("sheets: [{id: 'a', size: [396, 612], marks: []}]"), Map.of("name", "FAKE-Doe"));
            assertThat(PrintedPdf.pages(pdf)).hasSize(2);
            for (int page = 1; page <= 2; page++) {
                assertThat(foot(pdf, page)).hasSizeGreaterThan(2).allSatisfy(run -> assertThat(run.y()).isGreaterThan(12));
            }
        }

        @Test
        void shouldPrintWholeSentences_whereTheStatementHasNoRoom() throws Exception {
            statement = LONG_STATEMENT;
            String first = LONG_STATEMENT.substring(0, LONG_STATEMENT.indexOf(" Any "));
            String three = LONG_STATEMENT.substring(0, LONG_STATEMENT.indexOf(" If you"));
            try (var log = LogCapture.forLogger(PdfReportRenderer.class)) {
                // No page is added for the statement alone.
                assertThat(PrintedPdf.pages(print(over(art(9), ""), Map.of()))).singleElement().asString().isEqualToIgnoringWhitespace(first + " \u00b7 " + FOOT);
                byte[] more = print(over(art(13), ""), Map.of());
                assertThat(PrintedPdf.pages(more)).singleElement().asString().isEqualToIgnoringWhitespace(three + " \u00b7 " + FOOT);
                assertThat(foot(more, 1)).allSatisfy(run -> assertThat(run.size()).isGreaterThanOrEqualTo(4.5f));
                var pages = PrintedPdf.pages(print(over(art(13), ""), Map.of("name", "FAKE-Doe")));
                assertThat(pages).hasSize(2);
                assertThat(pages.getFirst()).containsIgnoringWhitespaces(three + " \u00b7 Complete statement on page 2", "Page 1 of 2");
                assertThat(pages.getLast()).containsIgnoringWhitespaces(LONG_STATEMENT, "Page 2 of 2").doesNotContain("Complete statement");
                assertThat(log.messages()).isEmpty();
            }
        }

        /** The page that the sheets name for the complete statement has it, however little room is left there. */
        @ParameterizedTest
        @CsvSource({"false, FAKE-Doe", "true, FAKE-Doe", "false, FAKE \ud83e\uddb6", "true, FAKE \ud83e\uddb6"})
        void shouldNameThePage_onlyWhenItHasTheCompleteStatement(boolean unsaved, String name) throws Exception {
            var form = report("shows: 'current', sheets: [{id: 'full', background: {asset: 'assets/a.pdf'}, marks: []}]", Map.of("assets/a.pdf", art(9)));
            var told = new ArrayList<Boolean>();
            for (int letters = 1300; letters <= 2000; letters += 20) {
                statement = "FAKE Clinic, confidential. FAKE words " + "of a statement ".repeat(letters).substring(0, letters - 50).strip() + " end.";
                var pages = PrintedPdf.pages(renderer.render(form.request("r", null, Map.of("name", name), List.of(), unsaved, "en")));
                assertThat(pages).hasSize(2);
                told.add(pages.getFirst().replaceAll("\\s", "").contains("Completestatementonpage2"));
                if (told.getLast()) assertThat(pages.getLast()).as("%d letters", statement.length()).containsIgnoringWhitespaces(statement);
            }
            assertThat(told).as("lengths on both sides of the limit").contains(true, false);
        }

        /** Half a sentence can say the opposite, and the full stop of an abbreviation ends none. */
        @ParameterizedTest
        @ValueSource(strings = {"This is only for the person to whom it is addressed ", "Do not read this without a word from Dr. Fake or Prof. Doe "})
        void shouldSayConfidential_whenNoWholeSentenceHasRoom(String sentence) throws Exception {
            statement = sentence.repeat(6);
            try (var log = LogCapture.forLogger(PdfReportRenderer.class)) {
                byte[] pdf = print(over(art(9), ""), Map.of("name", "FAKE-Doe"));
                assertThat(PrintedPdf.pages(pdf).getFirst()).containsIgnoringWhitespaces("Confidential \u00b7 Complete statement on page 2", "Page 1 of 2").doesNotContain("person", "read");
                assertThat(PrintedPdf.pages(pdf).getLast()).containsIgnoringWhitespaces(statement.strip());
                assertThat(log.messages()).singleElement().asString().contains("full").doesNotContain("FAKE-Doe");
            }
        }

        @ParameterizedTest
        @CsvSource(nullValues = "none", value = {"FAKE Clinic: CONFIDENTIAL", "none"})
        void shouldPrintShortStatement_whereverTheNumberHasRoom(String words) throws Exception {
            statement = words;
            try (var log = LogCapture.forLogger(PdfReportRenderer.class)) {
                assertThat(PrintedPdf.pages(print(over(art(9), ""), Map.of()))).singleElement().asString().isEqualToIgnoringWhitespace(words == null ? FOOT : words + " \u00b7 " + FOOT);
                assertThat(log.messages()).isEmpty();
            }
        }

        @Test
        void shouldNotStand_whereAnAnswerIsPrinted() throws Exception {
            // Too long for the paper on either side of the answer.
            statement = "FAKE Clinic: CONFIDENTIAL and only for the person to whom it is addressed, also when it is found in another chart";
            byte[] pdf = print(sheet("{kind: 'text', value: {item: 'name'}, x: 300, y: 14, align: 'center', font: {size: 9}}, {kind: 'line', x: 0, y: 30, x2: 600, y2: 30}"), Map.of("name", "FAKE-Doe"));
            Run answer = PrintedPdf.run(pdf, "FAKE-Doe");
            assertThat(foot(pdf, 1)).hasSize(2).filteredOn(run -> !run.equals(answer)).singleElement().satisfies(run -> {
                assertThat(run.text()).isEqualTo(statement + " \u00b7 " + FOOT);
                assertThat(run.y() + 0.7f * run.size()).isLessThan(answer.y() - 2);
                assertThat(run.y()).isGreaterThan(2);
            });
        }

        /** A person may write into an empty box for an answer, but not where the program itself adds a sentence in rare cases. */
        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {"{item: 'name'} | false", "{result: 'list', field: 'added'} | true"})
        void shouldUseTheRoom_ofASentenceThatIsNotPrinted(String value, boolean whole) throws Exception {
            statement = LONG_STATEMENT;
            String mark = "{kind: 'text', value: " + value + ", x: 0, y: 9, width: 612, height: 31, anchor: 'bottom', when: {answered: " + value + "}}";
            var form = over(art(40), mark);
            String empty = PrintedPdf.pages(print(form, Map.of())).getFirst();
            if (whole) assertThat(empty).isEqualToIgnoringWhitespace(LONG_STATEMENT + " \u00b7 " + FOOT);
            else assertThat(empty.replaceAll("\\s", "")).doesNotContain("Thankyou");
            form.results.put("list", List.of(Map.of("added", "FAKE sentence")));
            String filled = PrintedPdf.pages(print(form, Map.of("name", "FAKE-Doe"))).getFirst();
            assertThat(filled).contains(whole ? "FAKE sentence" : "FAKE-Doe");
            assertThat(filled.replaceAll("\\s", "")).doesNotContain("Thankyou");
        }

        /** An empty line of the form is a place to write, not its margin. */
        @Test
        void shouldNotStand_betweenTheLinesOfTheForm() throws Exception {
            byte[] pdf = print(sheet("{kind: 'line', x: 0, y: 10, x2: 600, y2: 10}, {kind: 'line', x: 0, y: 40, x2: 600, y2: 40}"), Map.of());
            assertThat(foot(pdf, 1)).singleElement().satisfies(run -> assertThat(run.y() + 0.7f * run.size()).isLessThan(10));
        }
    }

    @Nested
    class Coordinates {
        @Test
        void shouldPlaceBaseline_fromBottomLeft() throws Exception {
            Run run = PrintedPdf.run(print(sheet("{kind: 'text', value: {item: 'name'}, x: 72, y: 700, font: {size: 9}}"), Map.of("name", "FAKE-Doe")), "FAKE-Doe");
            assertThat(run).extracting(Run::x, Run::y, Run::size).containsExactly(72f, 700f, 9f);
        }

        @Test
        void shouldMeasureDown_whenOriginIsTop() throws Exception {
            var form = report("origin: 'top', sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'text', value: {item: 'name'}, x: 72, y: 100}]}]");
            assertThat(PrintedPdf.run(print(form, Map.of("name", "FAKE-Doe")), "FAKE-Doe").y()).isEqualTo(700f);
        }

        @Test
        void shouldScalePixelCoordinates_toThePage() throws Exception {
            var form = report("origin: 'top', unit: 'px', sheets: [{id: 'a', size: [612, 792], background: {asset: 'assets/p.png', size: [1700, 2200]},"
                    + " marks: [{kind: 'text', value: {item: 'name'}, x: 850, y: 550, font: {size: 25}}]}]", Map.of("assets/p.png", png(17, 22, Color.WHITE)));
            Run run = PrintedPdf.run(print(form, Map.of("name", "FAKE-Doe")), "FAKE-Doe");
            assertThat(run.x()).isCloseTo(306f, within(0.01f));
            assertThat(run.y()).isCloseTo(594f, within(0.01f));
            assertThat(run.size()).isCloseTo(9f, within(0.01f));
        }

        /**
         * The art has a red frame of its own around the place of the mark, so the finished page itself shows whether a tick stands in its
         * box: on a sheet in the size of its art, on a scaled one, and on one that is stretched.
         */
        @ParameterizedTest
        @CsvSource({"check, 612, 792, pt, top", "cross, 612, 792, pt, bottom", "x, 612, 792, pt, top", "dot, 612, 792, pt, bottom", "circle, 612, 792, pt, top",
            "check, 1700, 2200, px, top", "cross, 1700, 2200, px, top", "x, 1700, 2200, px, bottom", "dot, 1700, 2200, px, top", "circle, 1700, 2200, px, bottom",
            "check, 1224, 1980, px, top", "dot, 1224, 1980, px, top", "circle, 1224, 1980, px, bottom"})
        void shouldPlaceMark_inTheFrameOfTheArt(String symbol, int wide, int high, String unit, String origin) throws Exception {
            // Far from the middle of the page, so that a turned or shifted sheet cannot give the same place.
            int x = wide / 5;
            int y = high / 4;
            int size = high / 80;
            byte[] art = framed(wide, high, x, y, size);
            var form = report("origin: '%s', unit: '%s', sheets: [{id: 'a', size: [612, 792], background: {asset: 'assets/p.png'%s}, marks: [{kind: 'mark', when: {item: 'well'}, symbol: '%s', x: %d, y: %d, size: %d, align: 'center', anchor: 'middle'}]}]"
                    .formatted(origin, unit, "px".equals(unit) ? ", size: [" + wide + ", " + high + "]" : "", symbol, x, "top".equals(origin) ? y : high - y, size), Map.of("assets/p.png", art));
            byte[] pdf = print(form, Map.of("well", "true"));
            assertThat(PrintedPdf.pages(pdf)).hasSize(1);
            BufferedImage page = PrintedPdf.image(pdf, 1, 4);
            Rectangle frame = bounds(page, colour -> colour.getRed() > 200 && colour.getGreen() < 100);
            Rectangle mark = bounds(page.getSubimage(0, 0, page.getWidth(), page.getHeight() * 3 / 4), colour -> colour.getRed() < 100);
            assertThat(frame.getCenterX() / page.getWidth()).isCloseTo(.2, within(.002));
            assertThat(frame.getCenterY() / page.getHeight()).isCloseTo(.25, within(.002));
            assertThat(frame.contains(mark)).as("%s within %s", mark, frame).isTrue();
            // One point of the paper. The letters are not exactly in the middle of their own line.
            assertThat(mark.getCenterX()).isCloseTo(frame.getCenterX(), within(4.0));
            assertThat(mark.getCenterY()).isCloseTo(frame.getCenterY(), within(4.0));
        }

        /** Without an alignment of its own a mark begins at its place and stands on it, like a text. */
        @ParameterizedTest
        @CsvSource({"pt, 0.2", "px, 0.2"})
        void shouldBeginMark_atItsPlace(String unit, double part) throws Exception {
            double scale = "px".equals(unit) ? 1700 / 612.0 : 1;
            String place = "x: %s, size: %s".formatted(612 * part * scale, 9 * scale);
            var form = report("origin: 'top', unit: '%s', sheets: [{id: 'a', size: [612, 792], background: {asset: 'assets/p.png'%s}, marks: [{kind: 'mark', when: {item: 'well'}, %s, y: %s}, {kind: 'mark', when: {item: 'well'}, symbol: 'dot', %s, y: %s}]}]"
                    .formatted(unit, "px".equals(unit) ? ", size: [1700, 2200]" : "", place, 198 * scale, place, 396 * scale), Map.of("assets/p.png", png(17, 22, Color.WHITE)));
            byte[] pdf = print(form, Map.of("well", "true"));
            Run check = PrintedPdf.run(pdf, "\u2713");
            assertThat(check.x()).isCloseTo(122.4f, within(.01f));
            assertThat(check.y()).isCloseTo(594f, within(.01f));
            assertThat(check.size()).isCloseTo(9f, within(.01f));
            Rectangle dot = bounds(PrintedPdf.image(pdf, 1, 4).getSubimage(0, 4 * 380, 4 * 612, 4 * 40), colour -> colour.getRed() < 100);
            assertThat(dot.x / 4.0).isCloseTo(122.4, within(.4));
            assertThat(380 + dot.getMaxY() / 4).isCloseTo(396, within(.4));
            assertThat(dot.width / 4.0).isCloseTo(9, within(.6));
            assertThat(dot.height / 4.0).isCloseTo(9, within(.6));
        }

        /** White art with a red frame around a place, a quarter larger than the mark on every side. */
        private static byte[] framed(int width, int height, int x, int y, int size) throws IOException {
            var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            var pen = image.createGraphics();
            pen.setColor(Color.WHITE);
            pen.fillRect(0, 0, width, height);
            pen.setColor(Color.RED);
            int half = size * 3 / 4;
            int line = Math.max(1, height / 800);
            pen.fillRect(x - half - line, y - half - line, 2 * (half + line), 2 * (half + line));
            pen.setColor(Color.WHITE);
            pen.fillRect(x - half, y - half, 2 * half, 2 * half);
            pen.dispose();
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(image, "png", bytes);
            return bytes.toByteArray();
        }

        /** The smallest rectangle around all pixels of a colour. */
        private static Rectangle bounds(BufferedImage image, Predicate<Color> wanted) {
            var found = new Rectangle(-1, -1);
            for (int x = 0; x < image.getWidth(); x++) for (int y = 0; y < image.getHeight(); y++) if (wanted.test(new Color(image.getRGB(x, y)))) found.add(new Rectangle(x, y, 1, 1));
            assertThat(found.isEmpty()).as("Nothing of this colour is printed").isFalse();
            return found;
        }

        @Test
        void shouldWritePageLine_whereTheSheetHasRoom() throws Exception {
            String second = ", {id: 'b', size: [600, 800], marks: []}]";
            String marks = "marks: [{kind: 'text', value: {item: 'name'}, x: 50, y: 700}]";
            var usual = print(report("sheets: [{id: 'a', size: [600, 800], " + marks + "}" + second), Map.of("name", "FAKE-Doe", "note", "FAKE"));
            var moved = print(report("origin: 'top', sheets: [{id: 'a', size: [600, 800], foot: {x: 580, y: 30, align: 'right'}, " + marks + "}" + second), Map.of("name", "FAKE-Doe", "note", "FAKE"));
            Run centred = PrintedPdf.runs(usual).stream().filter(run -> run.text().startsWith("Page 1 of 3")).findFirst().orElseThrow();
            assertThat(centred.x() + centred.width() / 2).isCloseTo(300f, within(0.5f));
            Run right = PrintedPdf.runs(moved).stream().filter(run -> run.text().startsWith("Page 1 of 3")).findFirst().orElseThrow();
            assertThat(right.x() + right.width()).isCloseTo(580f, within(0.5f));
            assertThat(right.y()).isCloseTo(770f, within(0.01f));
            // The place belongs to its own sheet only.
            assertThat(PrintedPdf.runs(moved)).anySatisfy(run -> {
                assertThat(run.text()).startsWith("Page 2 of 3");
                assertThat(run.x() + run.width() / 2).isCloseTo(300f, within(0.5f));
            });
        }

        @Test
        void shouldAlignAndAnchor_aroundThePoint() throws Exception {
            byte[] pdf = print(sheet("""
                    {kind: 'text', value: {item: 'name'}, x: 300, y: 700, align: 'right'}, {kind: 'text', value: {item: 'weight'}, x: 300, y: 600, align: 'center'},
                    {kind: 'text', value: {item: 'level'}, x: 300, y: 500, anchor: 'top', font: {size: 20}},
                    {kind: 'text', value: {item: 'seen'}, x: 300, y: 400, anchor: 'bottom', font: {size: 20}}"""),
                    Map.of("name", "FAKE-Doe", "weight", "72.5", "level", "1", "seen", "2026-01-31"));
            Run right = PrintedPdf.run(pdf, "FAKE-Doe");
            Run centre = PrintedPdf.run(pdf, "72.5");
            assertThat(right.x() + right.width()).isCloseTo(300f, within(0.05f));
            assertThat(centre.x() + centre.width() / 2).isCloseTo(300f, within(0.05f));
            // Below the top edge by the ascent of the face, above the bottom edge by its descent.
            assertThat(PrintedPdf.run(pdf, "1").y()).isBetween(478f, 486f);
            assertThat(PrintedPdf.run(pdf, "2026-01-31").y()).isBetween(402f, 407f);
        }

        @Test
        void shouldRotateText_counterClockwise() throws Exception {
            BufferedImage image = PrintedPdf.image(print(sheet("{kind: 'text', value: {item: 'name'}, x: 300, y: 400, rotate: 90, font: {size: 20}}"), Map.of("name", "FAKE-Doe-FAKE")), 1);
            assertThat(ink(image, 280, 250, 305, 400)).isPositive();
            assertThat(ink(image, 306, 250, 599, 420)).isZero();
        }

        @Test
        void shouldDrawLinesAndBoxes_inTheirColours() throws Exception {
            BufferedImage image = PrintedPdf.image(print(sheet("{kind: 'box', x: 100, y: 100, width: 50, height: 40, fill: '#00ff00'}, {kind: 'line', x: 200, y: 300, x2: 300, y2: 300, weight: 4, colour: '#0000ff'}"),
                    Map.of()), 1);
            assertThat(new Color(image.getRGB(125, 800 - 120))).isEqualTo(Color.GREEN);
            assertThat(new Color(image.getRGB(125, 800 - 145))).isEqualTo(Color.WHITE);
            assertThat(new Color(image.getRGB(250, 800 - 300))).isEqualTo(Color.BLUE);
        }

        @Test
        void shouldStretchImage_overThePage() throws Exception {
            BufferedImage image = PrintedPdf.image(print(report("sheets: [{id: 'a', size: [300, 400], background: {asset: 'assets/p.png'}, marks: []}]",
                    Map.of("assets/p.png", png(30, 40, Color.RED))), Map.of()), 1);
            assertThat(image.getWidth()).isEqualTo(300);
            assertThat(new Color(image.getRGB(150, 100))).isEqualTo(Color.RED);
            assertThat(new Color(image.getRGB(150, 300))).isEqualTo(Color.WHITE);
        }

        /** The compiler lets in a Letter page of 600 dpi, so it must be possible to print one. */
        @Test
        void shouldPrintImage_ofTheLargestSize() throws Exception {
            var page = new BufferedImage(5000, 6800, BufferedImage.TYPE_BYTE_BINARY);
            for (int x = 0; x < 2500; x++) for (int y = 0; y < 3400; y++) page.setRGB(x, y, 0xffffff);
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(page, "png", bytes);
            BufferedImage image = PrintedPdf.image(print(report("sheets: [{id: 'a', size: [500, 680], background: {asset: 'assets/p.png'}, marks: []}]",
                    Map.of("assets/p.png", bytes.toByteArray())), Map.of()), 1);
            assertThat(new Color(image.getRGB(100, 100))).isEqualTo(Color.WHITE);
            assertThat(new Color(image.getRGB(400, 100))).isEqualTo(Color.BLACK);
        }

        /** Page art from a print shop can hold the four colours of printing instead of red, green and blue. With the marker of Adobe, 255 is no ink instead of full ink. */
        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        void shouldPrintPhoto_inTheColoursOfPrinting(boolean adobe) throws Exception {
            int full = adobe ? 0 : 255;
            var inks = Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE, 80, 160, 4, null);
            for (int x = 0; x < 80; x++) {
                for (int y = 0; y < 160; y++) inks.setPixel(x, y, y < 80 ? new int[] {255 - full, full, full, 255 - full} : new int[] {255 - full, 255 - full, 255 - full, 255 - full});
            }
            var bytes = new ByteArrayOutputStream();
            var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            try (var output = ImageIO.createImageOutputStream(bytes)) {
                writer.setOutput(output);
                writer.write(new IIOImage(inks, null, null));
            } finally {
                writer.dispose();
            }
            byte[] plain = bytes.toByteArray();
            if (adobe) {
                bytes.reset();
                bytes.write(plain, 0, 2);
                bytes.write(new byte[] {(byte) 0xff, (byte) 0xee, 0, 14, 'A', 'd', 'o', 'b', 'e', 0, 100, 0, 0, 0, 0, 0});
                bytes.write(plain, 2, plain.length - 2);
            }
            BufferedImage image = PrintedPdf.image(print(report("sheets: [{id: 'a', size: [300, 600], background: {asset: 'assets/p.jpg'}, marks: []}]",
                    Map.of("assets/p.jpg", bytes.toByteArray())), Map.of()), 1);
            Color printed = new Color(image.getRGB(150, 100));
            assertThat(printed.getRed() - Math.max(printed.getGreen(), printed.getBlue())).isGreaterThan(100);
            assertThat(ink(image, 100, 400, 200, 500)).as("the lower half has no ink").isLessThan(20);
        }

        @Test
        void shouldShowPdfPage_asItIsRotated() throws Exception {
            // The block stands in the lower left quarter; a clockwise turn moves it to the upper left, then upper right, then lower right.
            int[][] centres = {{50, 75, 200, 100}, {25, 50, 100, 200}, {150, 25, 200, 100}, {75, 150, 100, 200}};
            for (int turn = 0; turn < 4; turn++) {
                var form = report("sheets: [{id: 'a', background: {asset: 'assets/p.pdf'}, marks: []}]", Map.of("assets/p.pdf", pdf(turn * 90)));
                BufferedImage image = PrintedPdf.image(print(form, Map.of()), 1);
                assertThat(new int[] {image.getWidth(), image.getHeight()}).containsExactly(centres[turn][2], centres[turn][3]);
                assertThat(new Color(image.getRGB(centres[turn][0], centres[turn][1]))).as("turned by %d", turn * 90).isEqualTo(Color.RED);
                // Every point of the block, without the grey of the page line below it.
                assertThat(IntStream.range(0, image.getWidth() * image.getHeight()).map(at -> image.getRGB(at % image.getWidth(), at / image.getWidth())).filter(colour -> (colour >> 16 & 255) - (colour & 255) > 100).count()).isBetween(4900L, 5200L);
            }
        }
    }

    private static int ink(BufferedImage image, int left, int top, int right, int bottom) {
        return (int) IntStream.range(left, right).mapToLong(x -> IntStream.range(top, bottom).filter(y -> (image.getRGB(x, y) & 0xffffff) != 0xffffff).count()).sum();
    }

    @Nested
    class Fitting {
        private static final String LONG = "FAKE one two three four five six seven eight nine ten";

        @Test
        void shouldShrinkText_onlyAsFarAsNeeded() throws Exception {
            byte[] pdf = print(sheet("{kind: 'text', value: {item: 'name'}, x: 50, y: 700, width: 200, minSize: 5}"), Map.of("name", LONG));
            Run run = PrintedPdf.run(pdf, LONG);
            assertThat(PrintedPdf.pages(pdf)).hasSize(1);
            assertThat(run.width()).isBetween(190f, 200.1f);
            assertThat(run.size()).isBetween(5f, 9.9f);
        }

        @Test
        void shouldContinueCompleteText_whenItDoesNotFit() throws Exception {
            byte[] pdf = print(sheet("{kind: 'text', value: {item: 'name'}, x: 50, y: 700, width: 60, minSize: 8, overflow: 'continue'}"), Map.of("name", LONG));
            List<String> pages = PrintedPdf.pages(pdf);
            assertThat(pages).hasSize(2);
            assertThat(pages.get(0)).contains("See (a)").contains("Continued on page 2").doesNotContain("FAKE one");
            assertThat(pages.get(1)).contains("The form shows the letter in its place.", "(a) Name").contains(LONG).contains("Page 2 of 2");
        }

        /** The box itself says that there is more. A reader of a list of allergies may never look at the foot of the page. */
        @Test
        void shouldSayInTheBox_thatTheTextGoesOn() throws Exception {
            String list = IntStream.rangeClosed(1, 12).mapToObj(i -> "FAKE allergy " + i).collect(Collectors.joining("\n"));
            String box = "{kind: 'text', value: {item: 'note'}, x: 50, y: 700, width: 200, height: %d, anchor: 'top', leading: 12}";

            byte[] high = print(sheet(box.formatted(60)), Map.of("note", list));
            assertThat(PrintedPdf.form(high)).filteredOn(run -> run.page() == 1).extracting(Run::text).containsExactly("FAKE allergy 1", "FAKE allergy 2", "FAKE allergy 3", "FAKE allergy 4", "More: see (a) on the added page");
            assertThat(PrintedPdf.form(high)).filteredOn(run -> run.page() == 1).allSatisfy(run -> assertThat(run.y()).isBetween(640f, 700f));
            assertThat(PrintedPdf.pages(high)).hasSize(2).last().asString().contains("(a) Note FAKE allergy 1").contains("FAKE allergy 12");

            assertThat(PrintedPdf.form(print(sheet(box.formatted(26)), Map.of("note", list)))).filteredOn(run -> run.page() == 1).extracting(Run::text).containsExactly("FAKE allergy 1", "More: see (a) on the added page");
            // One line has no room for a beginning.
            assertThat(PrintedPdf.form(print(sheet(box.formatted(14)), Map.of("note", list)))).filteredOn(run -> run.page() == 1).extracting(Run::text).containsExactly("See (a) on the added page");
        }

        /** Without line breaks a text is one line, however high its box is. */
        @ParameterizedTest
        @ValueSource(ints = {14, 24, 40, 200})
        void shouldSayWhereTheTextStands_whenItsBoxIsHighAndDoesNotWrap(int height) throws Exception {
            byte[] pdf = print(sheet("{kind: 'text', value: {item: 'name'}, x: 50, y: 700, width: 120, height: " + height + ", wrap: false, anchor: 'top'}"), Map.of("name", LONG));
            assertThat(PrintedPdf.form(pdf)).filteredOn(run -> run.page() == 1).extracting(Run::text).containsExactly("See (a) on the added page");
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString().contains("(a) Name " + LONG);
        }

        /** Three drugs on three lines came out as one long drug. */
        @Test
        void shouldKeepLinesApart_inABoxForOneLine() throws Exception {
            var form = sheet("{kind: 'text', value: {item: 'note'}, x: 50, y: 700, width: 480}, {kind: 'text', value: {item: 'name'}, x: 50, y: 600, width: 480, height: 40}");
            String note = "FAKE-methyldopa 250 mg bid \r\n\r\n\t \n  FAKE-insulin NPH 10 units hs,\nFAKE-iron;\nFAKE-labetalol";
            assertThat(PrintedPdf.pages(print(form, Map.of("note", note, "name", "FAKE one\nFAKE two")))).singleElement().asString()
                    .contains("FAKE-methyldopa 250 mg bid; FAKE-insulin NPH 10 units hs, FAKE-iron; FAKE-labetalol\n").containsPattern("FAKE one\\s*\n\\s*FAKE two");
            // Where the box is too small, the answer stands behind the form with the lines that somebody wrote.
            String more = note + " 100 mg bid with a meal, and no other drug without a call first";
            assertThat(PrintedPdf.pages(print(form, Map.of("note", more)))).hasSize(2).last().asString().containsPattern("bid\\s*\n").containsPattern("FAKE-iron;\\s*\n\\s*FAKE-labetalol").doesNotContain("bid; ");
        }

        @Test
        void shouldKeepLineBreaks_onTheContinuation() throws Exception {
            byte[] pdf = print(sheet("{kind: 'text', value: {item: 'note'}, x: 50, y: 700, width: 30}"), Map.of("note", "FAKE one\nFAKE two"));
            assertThat(PrintedPdf.pages(pdf)).last().asString().contains("(a) Note FAKE one").containsPattern("FAKE one\\s*\n\\s*FAKE two");
        }

        /** "*1" beside a printed "kg" was read as a weight of 1 kg. */
        @Test
        void shouldNameContinuation_withLettersOnly() throws Exception {
            byte[] pdf = print(sheet("{kind: 'rows', from: {rows: 'drugs'}, step: 25, marks: [{kind: 'text', value: {item: 'drug'}, x: 50, y: 50, width: 9}, {kind: 'caption', text: 'kg', x: 70, y: 50}]}"),
                    Map.of("drugs", Collections.nCopies(28, Map.of("drug", LONG))));
            var signs = PrintedPdf.runs(pdf).stream().filter(run -> run.page() == 1 && run.x() < 60 && run.y() > 45).map(run -> run.text().replace(" kg", "").strip()).toList();
            assertThat(signs).hasSize(28).doesNotHaveDuplicates().contains("(a)", "(b)", "(z)", "(aa)", "(ab)").allSatisfy(sign -> assertThat(sign).matches("\\([a-z]{1,2}\\)"));
            assertThat(String.join("\n", PrintedPdf.pages(pdf).subList(1, PrintedPdf.pages(pdf).size())))
                    .contains("(a) Drug (row 1) " + LONG, "(z) Drug (row 26) " + LONG, "(aa) Drug (row 27) " + LONG, "(ab) Drug (row 28) " + LONG);
        }

        /** The mother's telephone number stands on every part of an antenatal record. */
        @Test
        void shouldListALongAnswerOnce_whenSeveralSheetsShowIt() throws Exception {
            String name = "{kind: 'text', value: {item: 'name'}, x: 50, y: 700, width: 60}";
            var form = report("sheets: [{id: 'a', marks: [" + name + "]}, {id: 'b', marks: [{kind: 'text', value: {item: 'note'}, x: 50, y: 600, width: 60}, " + name + "]}]");
            var pages = PrintedPdf.pages(print(form, Map.of("name", LONG, "note", LONG)));
            assertThat(pages).hasSize(3);
            assertThat(pages.get(0)).contains("See (a)");
            assertThat(pages.get(1)).contains("See (a)", "See (b)");
            assertThat(pages.get(2)).contains("(a) Name " + LONG, "(b) Note " + LONG).doesNotContain("(c)");
        }

        /** Smaller letters are better than a broken word, and a break after a hyphen is better than one inside a syllable. */
        @ParameterizedTest
        @CsvSource({"30, 5.5, C-section, 6", "26, 5.5, C-section, 5.5", "25, 5.5, C-|section, 6", "15, 6, C-|secti|on, 6", "60, 5.5, C-section|2019-03-04, 6", "30, 6, C-section|2019-03-|04, 6"})
        void shouldBreakWords_onlyAsLastResort(float width, float minSize, String lines, float size) throws Exception {
            String text = lines.replace("C-|", "C-").replace("secti|on", "section").replace("03-|", "03-").replace('|', ' ');
            byte[] pdf = print(sheet("{kind: 'text', value: {item: 'name'}, x: 50, y: 700, width: " + width + ", height: 40, font: {size: 6}, minSize: " + minSize + "}"), Map.of("name", text));
            assertThat(PrintedPdf.form(pdf)).extracting(Run::text).containsExactly(lines.split("\\|"));
            assertThat(PrintedPdf.form(pdf)).allSatisfy(run -> assertThat(run.size()).isCloseTo(size, within(0.26f)));
        }

        /** A separator line or a web address is broken where the line ends, as in the original print, and does not make the note small. */
        @ParameterizedTest
        @ValueSource(ints = {97, 98, 146, 147, 300})
        void shouldKeepTheSize_besideALongRowOfDashes(int length) throws Exception {
            byte[] pdf = print(sheet("{kind: 'text', value: {item: 'note'}, x: 40, y: 700, width: 528, height: 100, anchor: 'top', leading: 9, wrap: true, font: {family: 'mono', size: 9}, minSize: 6}"),
                    Map.of("note", "FAKE first\n" + "-".repeat(length) + "\nFAKE last"));
            assertThat(PrintedPdf.form(pdf)).isNotEmpty().allSatisfy(run -> assertThat(run.size()).isEqualTo(9));
            assertThat(PrintedAnswers.compact(PrintedPdf.pages(pdf).getFirst())).contains("FAKEfirst" + "-".repeat(length) + "FAKElast");
        }

        @Test
        void shouldRefuseWithQuestion_whenTextMustFit() {
            var form = sheet("{kind: 'text', value: {item: 'name'}, x: 50, y: 700, width: 60, overflow: 'refuse'}");
            var refused = catchThrowableOfType(ReportRefused.class, () -> print(form, Map.of("name", LONG)));
            assertThat(refused.items()).containsExactly("name");
            assertThat(refused).hasMessageContaining("Name").message().doesNotContain("FAKE");
        }

        @Test
        void shouldWrapWithoutLosingLines_insideTheBox() throws Exception {
            byte[] pdf = print(sheet("{kind: 'text', value: {item: 'note'}, x: 50, y: 700, width: 120, height: 100, anchor: 'top', leading: 12}"),
                    Map.of("note", "FAKE first\n\nsecond line that is wider than the box\nPneumonoultramicroscopicsilicovolcanoconiosis"));
            assertThat(PrintedPdf.pages(pdf)).hasSize(1);
            assertThat(PrintedAnswers.compact(PrintedPdf.pages(pdf).getFirst())).contains("FAKEfirstsecondlinethatiswiderthantheboxPneumonoultramicroscopicsilicovolcanoconiosis");
            assertThat(PrintedPdf.form(pdf)).allSatisfy(run -> assertThat(run.x() + run.width()).isLessThanOrEqualTo(170.1f));
            // An empty line keeps its height.
            assertThat(PrintedPdf.run(pdf, "FAKE first").y() - PrintedPdf.runs(pdf).get(1).y()).isCloseTo(24f, within(0.01f));
        }

        @Test
        void shouldFitExactly_atTheBoundary() throws Exception {
            // Two lines need ascent + descent + one leading; a box lower by one point holds only one.
            float two = PrintedPdf.form(print(sheet("{kind: 'text', value: {item: 'note'}, x: 50, y: 700, width: 100, height: 24, leading: 12}"), Map.of("note", "a\nb"))).size();
            assertThat(two).isEqualTo(2);
            assertThat(PrintedPdf.pages(print(sheet("{kind: 'text', value: {item: 'note'}, x: 50, y: 700, width: 100, height: 20, leading: 12}"), Map.of("note", "a\nb")))).hasSize(2);
        }

        @Test
        void shouldPrintEveryScript_withBundledFaces() throws Exception {
            String text = "FAKE \u00c9lo\u00efse \u738b\u5c0f\u660e \u2713 \u0141\u00f3d\u017a \uD83D\uDC8A";
            byte[] pdf = print(sheet("{kind: 'text', value: {item: 'name'}, x: 50, y: 700}"), Map.of("name", text));
            assertThat(PrintedPdf.pages(pdf)).hasSize(1).first().asString().contains("\u738b\u5c0f\u660e").contains("\u0141\u00f3d\u017a").contains("\uD83D\uDC8A").doesNotContain("\ufffd");
        }
    }

    /** The same defaults as in the browser: "-" for a date question, "/" for a text that is read as a date. */
    @ParameterizedTest
    @CsvSource({"year-first,,2026-01-31", "day-first,,31-01-2026", "month-first,,01-31-2026", "day-first,/,31/01/2026"})
    void shouldWriteDate_asTheScreenDoes(String order, String separator, String expected) throws Exception {
        var form = new ReportFixture("{seen: {type: 'date', text: 'Seen on', source: {date: {order: '" + order + "'" + (separator == null ? "" : ", separator: '" + separator + "'") + "}}}}",
                "{reports: {r: {title: 'FAKE report', sheets: [{id: 'a'}]}}}", Map.of(), folder);
        assertThat(PrintedPdf.pages(print(form, Map.of("seen", "2026-01-31"))).getFirst()).contains("Seen on " + expected);
    }

    @Nested
    class Completeness {
        @Test
        void shouldListAnswers_withoutAPlace() throws Exception {
            var form = report("""
                    sheets: [{id: 'a', marks: [{kind: 'text', value: {item: 'name'}, x: 50, y: 700}]}],
                    unplaced: [{item: 'note', label: 'Remark'}], continuation: {title: 'More answers', header: [{label: 'Patient', value: {item: 'name'}}]}""");
            var answers = new LinkedHashMap<String, Object>(Map.of("name", "FAKE-Doe", "note", "FAKE note", "weight", "0", "level", "2", "seen", "2026-02-28", "smokes", "false"));
            answers.put("drugs", List.of(Map.of("drug", "FAKEcillin", "dose", "250"), Map.of("drug", "FAKEprofen")));
            List<String> pages = PrintedPdf.pages(print(form, answers));
            assertThat(pages).hasSize(2);
            assertThat(pages.get(1)).contains("More answers", "Patient: FAKE-Doe", "Recorded 2026-12-03", "Remark FAKE note", "Weight 0", "Level High", "Seen on 2026-02-28",
                    "Smokes No", "Drug (row 1) FAKEcillin", "Dose (row 1) 250", "Drug (row 2) FAKEprofen").doesNotContain("Dose (row 2)");
        }

        @Test
        void shouldStayOnePage_whenNothingElseIsRecorded() throws Exception {
            var answers = new LinkedHashMap<String, Object>(Map.of("name", "FAKE-Doe", "note", "", "well", "false"));
            answers.put("weight", null);
            assertThat(PrintedPdf.pages(print(sheet("{kind: 'text', value: {item: 'name'}, x: 50, y: 700}"), answers))).hasSize(1);
        }

        @Test
        void shouldShowStoredText_whenItIsNoValueOfTheQuestion() throws Exception {
            byte[] pdf = print(sheet("{kind: 'text', value: {item: 'weight'}, x: 50, y: 700}, {kind: 'mark', when: {item: 'well'}, x: 50, y: 600}"), Map.of("weight", "raw:72,5 kg", "well", "raw:maybe"));
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString().contains("Weight 72,5 kg", "Well maybe");
        }

        /** The place of a question can take the text of an old record that is no date. Then nothing has to be added. */
        @ParameterizedTest
        @ValueSource(strings = {"{written: 'seen'}", "{first: [{format: [{item: 'seen'}, 'yyyy/MM/dd']}, {written: 'seen'}]}", "{concat: ['Seen ', {written: 'seen'}]}",
                "{if: [{missing: {item: 'seen'}}, {written: 'seen'}, {text: {item: 'seen'}}]}", "{if: [{answered: {written: 'seen'}}, {written: 'seen'}, 'none']}"})
        void shouldCountText_thatIsNoValueOfTheQuestion(String value) throws Exception {
            var form = sheet("{kind: 'text', value: " + value + ", x: 50, y: 700}");
            assertThat(PrintedPdf.pages(print(form, Map.of("seen", "raw:spring 2020")))).singleElement().asString().contains("spring 2020");
            assertThat(PrintedPdf.pages(print(form, Map.of("seen", "raw: \t")))).as("white space is no answer").hasSize(1);
            assertThat(PrintedPdf.pages(print(form, Map.of("seen", "2020-03-04")))).as("the date itself has its place").hasSize(1);
            // A database date without a day is nothing for an expression, so it did not reach the place.
            assertThat(PrintedPdf.pages(print(form, Map.of("seen", "raw:0000-00-00")))).hasSize(2).last().asString().contains("Seen on no valid date stored");
        }

        @Test
        void shouldCountTick_forACodeAsItIsStored() throws Exception {
            var form = sheet("{kind: 'mark', when: {eq: [{written: 'level'}, '9']}, x: 50, y: 700}, {kind: 'text', value: {map: [{written: 'level'}, {'8': 'Highest'}]}, x: 90, y: 700}");
            assertThat(PrintedPdf.pages(print(form, Map.of("level", "raw:9")))).hasSize(1);
            assertThat(PrintedPdf.pages(print(form, Map.of("level", "raw:8")))).singleElement().asString().contains("Highest");
            assertThat(PrintedPdf.pages(print(form, Map.of("level", "raw:7")))).hasSize(2).last().asString().contains("Level 7");
        }

        @Test
        void shouldNotTrustMark_beyondTheEdge() throws Exception {
            byte[] pdf = print(sheet("{kind: 'text', value: {item: 'name'}, x: 50, y: 851}, {kind: 'mark', when: {item: 'well'}, x: 700, y: 500}"), Map.of("name", "FAKE-Doe", "well", "true"));
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString().contains("Name FAKE-Doe", "Well \u2612");
        }

        @Test
        void shouldNotTakeATotal_forItsParts() throws Exception {
            var form = sheet("{kind: 'text', value: {count: {items: ['well', 'smokes']}}, x: 50, y: 700}, {kind: 'text', value: {length: {item: 'name'}}, x: 50, y: 600}");
            assertThat(PrintedPdf.pages(print(form, Map.of("well", "true", "smokes", "true", "name", "FAKE-Doe")))).last().asString().contains("Well \u2612", "Smokes Yes", "Name FAKE-Doe");
        }

        @Test
        void shouldListItem_whoseDigitIsPartOfTheTotal() throws Exception {
            var form = sheet("{kind: 'text', value: {add: [{item: 'weight'}, {item: 'rate'}]}, x: 50, y: 700}");
            assertThat(PrintedPdf.pages(print(form, Map.of("weight", "1", "rate", "10")))).hasSize(2).last().asString().contains("Weight 1", "Rate 10");
            // A total of one answer and nothing is still a total.
            assertThat(PrintedPdf.pages(print(form, Map.of("weight", "1", "rate", "0")))).hasSize(2).last().asString().contains("Weight 1", "Rate 0");
        }

        @Test
        void shouldListBothAnswers_ofATickForEither() throws Exception {
            var form = sheet("{kind: 'mark', when: {or: [{item: 'well'}, {item: 'smokes'}]}, x: 50, y: 700}");
            assertThat(PrintedPdf.pages(print(form, Map.of("well", "true", "smokes", "false")))).hasSize(2).last().asString().contains("Well \u2612");
        }

        /** Record 1 of formLabReq10 in the demo data: the page stored the indentation of its source for an empty box. */
        @ParameterizedTest
        @ValueSource(strings = {"\t\t\t\t\t\r\n\t\t\t\t\t", "\t\t\t\t\t\n\t\t\t\t\t", " ", "\n", "\u00a0"})
        void shouldNotTakeWhiteSpace_forAnAnswer(String stored) throws Exception {
            for (var form : List.of(sheet("{kind: 'text', value: {item: 'note'}, x: 22, y: 210, width: 216, height: 29.41, leading: 10, minSize: 6}, {kind: 'text', value: {item: 'name'}, x: 50, y: 700}"),
                    sheet("{kind: 'text', value: {item: 'name'}, x: 50, y: 700}"))) {
                byte[] with = print(form, Map.of("name", "FAKE-Doe", "note", stored));
                assertThat(PrintedPdf.pages(with)).hasSize(1);
                assertThat(PrintedPdf.runs(with)).isEqualTo(PrintedPdf.runs(print(form, Map.of("name", "FAKE-Doe"))));
            }
        }

        /** A column without a question can hold the same indentation. */
        @Test
        void shouldNotListAStoredValue_ofWhiteSpaceOnly() throws Exception {
            var form = sheet("{kind: 'text', value: {item: 'name'}, x: 50, y: 700}");
            var blank = new ReportRequest.Kept("Other test", "\t\t\t\t\t\r\n\t\t\t\t\t", false);
            var text = new ReportRequest.Kept("Last test", " FAKE-Iron \n", false);
            assertThat(PrintedPdf.pages(renderer.render(form.request("r", null, Map.of("name", "FAKE-Doe"), List.of(blank), false, "en")))).hasSize(1);
            assertThat(PrintedPdf.pages(renderer.render(form.request("r", null, Map.of("name", "FAKE-Doe"), List.of(blank, text), false, "en")))).hasSize(2).last().asString()
                    .contains("Last test FAKE-Iron").doesNotContain("Other test");
        }

        /** Four lines fit at the smallest size, a fifth empty one would not. */
        @Test
        void shouldTakeNoRoom_forWhiteSpaceAroundAText() throws Exception {
            var form = sheet("{kind: 'text', value: {item: 'note'}, x: 22, y: 210, width: 216, height: 29.41, leading: 10, minSize: 6, wrap: true, font: {size: 8}}");
            String lines = "FAKE one\nFAKE two\nFAKE three\nFAKE four";
            byte[] stored = print(form, Map.of("note", "\t\t\t\t\t" + lines + "\r\n\t\t\t\t\t"));
            assertThat(PrintedPdf.pages(stored)).hasSize(1);
            assertThat(PrintedPdf.runs(stored)).isEqualTo(PrintedPdf.runs(print(form, Map.of("note", lines))));
        }

        /** The label of a tick can be its option, or lack it by mistake: with a "Yes" behind it the paper would say the opposite of the answer. */
        @ParameterizedTest
        @CsvSource({"plain, checkbox", "plain, radio", "remarked, radio", "row, radio"})
        void shouldPrintABoxAndNoYes_forATickWithoutAPlace(String kind, String control) throws Exception {
            String group = "row".equals(kind) ? "', group: 'visits', control: '" : "', control: '";
            String flags = "{milkYes: {type: 'boolean', text: 'Milk: yes" + group + control + "'}, milkNo: {type: 'boolean', text: 'Milk: no" + group + control + "'}, milkOpen: {type: 'boolean', text: 'Milk: not discussed" + group + control + "'}}";
            var form = new ReportFixture(flags, "{reports: {r: {title: 'FAKE report', sheets: [{id: 'a', marks: []}], unplaced: [{item: 'milkNo', label: 'Milk'}]}}}", Map.of(), folder);
            if ("remarked".equals(kind)) form.remarks.put(new Cell("milkNo", null), "FAKE words");
            var pages = PrintedPdf.pages(print(form, "row".equals(kind) ? Map.of("visits", List.of(Map.of("milkNo", "true"))) : Map.of("milkNo", "true")));
            assertThat(pages).hasSize(2).last().asString().contains("row".equals(kind) ? "Milk (row 1) \u2612" : "Milk" + " \u2612").doesNotContain("Yes", "not discussed");
        }

        /** A saved form has a zero for every box that nobody ticked. "Hips: No" would say that somebody had looked. */
        @ParameterizedTest
        @CsvSource(delimiter = '|', quoteCharacter = '"', value = {"checkbox | {id: 'a'}", "radio | {id: 'a'}", "checkbox | {id: 'a', marks: []}", "radio | {id: 'a', marks: []}", "hidden | {id: 'a', marks: []}",
            "checkbox | {id: 'a', marks: [{kind: 'text', value: {item: 'hips'}, x: 50, y: 700}, {kind: 'text', value: {item: 'heart'}, x: 50, y: 600}]}",
            "radio | {id: 'a', body: [{kind: 'value', value: {item: 'hips'}}, {kind: 'value', value: {item: 'heart'}}, {kind: 'each', from: {rows: 'visits'}, as: 'row', items: [{kind: 'value', value: {var: 'row', field: 'seen'}}]}]}"})
        void shouldSayNothing_aboutABoxThatNobodyTicked(String control, String sheet) throws Exception {
            var form = new ReportFixture("{hips: {type: 'boolean', text: 'Hips', control: '" + control + "'}, heart: {type: 'boolean', text: 'Heart', control: '" + control + "'}, smokes: {type: 'boolean', text: 'Smokes', control: 'yesno'}, seen: {type: 'boolean', text: 'Seen', group: 'visits', control: '" + control + "'}}",
                    "{reports: {r: {title: 'FAKE report', sheets: [" + sheet + "]}}}", Map.of(), folder);
            var visits = List.of(Map.of("seen", "false"), Map.of("seen", "false"));
            String one = String.join("\n", PrintedPdf.pages(print(form, Map.of("hips", "true", "heart", "false", "visits", visits))));
            assertThat(one).containsOnlyOnce("\u2612").doesNotContain("\u2610", "Heart", "Yes").doesNotContainPattern("\\bNo\\b(?! rows)");
            // The answer of a yes/no question is one of its two words, and somebody chose it.
            String answered = String.join("\n", PrintedPdf.pages(print(form, Map.of("hips", "false", "heart", "false", "smokes", "false", "visits", visits))));
            assertThat(answered).contains("Smokes No").doesNotContain("\u2612", "\u2610", "Heart", "Hips");
        }

        /** One tick that needs two answers says nothing about the only one that was given. */
        @Test
        void shouldListTheOnlyAnswer_ofATickForBoth() throws Exception {
            String both = "{kind: 'mark', when: {and: [{item: 'well'}, {item: 'smokes'}]}, x: 50, y: 700}";
            assertThat(PrintedPdf.pages(print(sheet(both), Map.of("well", "true")))).hasSize(2).last().asString().contains("Well \u2612");
            assertThat(PrintedPdf.pages(print(sheet(both), Map.of("well", "true", "smokes", "true")))).hasSize(1);
            assertThat(PrintedPdf.pages(print(sheet(both + ", {kind: 'mark', when: {item: 'well'}, x: 50, y: 600}"), Map.of("well", "true")))).hasSize(1);
        }

        @Test
        void shouldListAnswer_whenOnlyAPartIsPrinted() throws Exception {
            // Naming the question beside the mark does not put the rest of the name on the paper.
            var form = sheet("{kind: 'text', value: {slice: [{item: 'name'}, 0, 4]}, item: ['name'], x: 50, y: 700}");
            assertThat(PrintedPdf.pages(print(form, Map.of("name", "FAKE-Doe")))).hasSize(2).last().asString().contains("Name FAKE-Doe");
        }

        @Test
        void shouldCountAnswer_besideOtherText() throws Exception {
            var form = sheet("{kind: 'text', value: {join: ['; ', {concat: ['Name: ', {item: 'name'}]}, {first: [{item: 'note'}, {fact: 'remark'}]}, {fixed: [{item: 'weight'}, 1]}]}, x: 50, y: 700}");
            assertThat(PrintedPdf.pages(print(form, Map.of("name", "FAKE-Doe", "note", "FAKE", "weight", "70.50")))).hasSize(1).first().asString().contains("Name: FAKE-Doe; FAKE; 70.5");
            assertThat(PrintedPdf.pages(print(form, Map.of("weight", "70.25")))).hasSize(2).last().asString().contains("Weight 70.25");
        }

        @Test
        void shouldListAnswer_behindTheOneThatWasChosen() throws Exception {
            var form = sheet("{kind: 'text', value: {first: [{item: 'name'}, {item: 'level'}]}, x: 50, y: 700}");
            assertThat(PrintedPdf.pages(print(form, Map.of("name", "1", "level", "1")))).hasSize(2).last().asString().contains("Level Low").doesNotContain("Name");
            assertThat(PrintedPdf.pages(print(form, Map.of("level", "1")))).hasSize(1);
        }

        @Test
        void shouldCountDate_whenAllThreePartsArePrinted() throws Exception {
            String month = "{kind: 'text', value: {format: [{item: 'seen'}, 'MM']}, x: 80, y: 700}, {kind: 'text', value: {format: [{item: 'seen'}, 'dd']}, x: 100, y: 700}";
            var complete = sheet("{kind: 'text', value: {format: [{item: 'seen'}, 'yyyy']}, x: 50, y: 700}, " + month);
            assertThat(PrintedPdf.pages(print(complete, Map.of("seen", "2026-03-12")))).hasSize(1);
            // 26 can be 1926.
            var century = sheet("{kind: 'text', value: {format: [{item: 'seen'}, 'yy']}, x: 50, y: 700}, " + month);
            assertThat(PrintedPdf.pages(print(century, Map.of("seen", "2026-03-12")))).hasSize(2).last().asString().contains("Seen on 2026-03-12");
        }

        @Test
        void shouldListCode_whenAnotherOneHasTheSameWords() throws Exception {
            var form = sheet("{kind: 'text', value: {map: [{item: 'level'}, {'1': 'known', '2': 'known'}]}, x: 50, y: 700}");
            assertThat(PrintedPdf.pages(print(form, Map.of("level", "1")))).hasSize(2).last().asString().contains("Level Low");
            var fallback = sheet("{kind: 'text', value: {map: [{item: 'name'}, {A: 'known'}, {item: 'name'}]}, x: 50, y: 700}");
            assertThat(PrintedPdf.pages(print(fallback, Map.of("name", "B")))).hasSize(1);
            assertThat(PrintedPdf.pages(print(fallback, Map.of("name", "known")))).hasSize(2);
        }

        @Test
        void shouldCountTick_ofAnAnswerWithAConditionOfTheRecord() throws Exception {
            var form = sheet("{kind: 'mark', when: {and: [{item: 'well'}, {answered: {record: 'edited'}}]}, x: 50, y: 700}, {kind: 'mark', when: {in: [{item: 'level'}, ['1', '2']]}, x: 50, y: 600}");
            assertThat(PrintedPdf.pages(print(form, Map.of("well", "true", "level", "1")))).hasSize(2).last().asString().contains("Level Low").doesNotContain("Well");
        }

        @Test
        void shouldCountAnswer_insideWordsThatNeedIt() throws Exception {
            var form = sheet("{kind: 'text', value: {join: [' ', {if: [{answered: {item: 'name'}}, {concat: ['Name: ', {item: 'name'}]}, null]}, {if: [{gt: [{item: 'weight'}, 50]}, {concat: ['Weight: ', {text: {item: 'weight'}}]}, null]}]}, x: 50, y: 700}");
            assertThat(PrintedPdf.pages(print(form, Map.of("name", "FAKE-Doe")))).hasSize(1).first().asString().contains("Name: FAKE-Doe").doesNotContain("Weight");
            // Nothing tells here which branch was printed, so the answer is listed as well.
            assertThat(PrintedPdf.pages(print(form, Map.of("weight", "70")))).hasSize(2).last().asString().contains("Weight 70");
        }

        /** White space is no answer. The paper took one branch and the proof the other, so nobody was told of the note. */
        @ParameterizedTest
        @ValueSource(strings = {"sheets: [{id: 'a', marks: [{kind: 'text', value: %s, x: 50, y: 700}]}]", "sheets: [{id: 'a', body: [{kind: 'value', value: %s}]}]"})
        void shouldListTheAnswer_ofABranchThatIsNotPrinted(String sheets) throws Exception {
            var form = report(sheets.formatted("{if: [{answered: {item: 'name'}}, {concat: ['Note: ', {item: 'note'}]}, 'No name']}"));
            for (String blank : List.of("\t\t\r\n \t", "\ufeff", "\u00a0")) {
                assertThat(PrintedPdf.pages(print(form, Map.of("name", blank, "note", "FAKE-Diabetes")))).hasSize(2).first().asString().contains("No name").doesNotContain("FAKE-Diabetes");
            }
            assertThat(PrintedPdf.pages(print(form, Map.of("name", "FAKE-Doe", "note", "FAKE-Diabetes")))).first().asString().contains("Note: FAKE-Diabetes");
        }

        /** The name of an "other" test is printed behind its tick, and must not come a second time on an additional page that the laboratory may not get. */
        @ParameterizedTest
        @CsvSource({"'{and: [{item: ''well''}, {answered: {item: ''name''}}]}', true, true, true", "'{and: [{item: ''well''}, {answered: {item: ''name''}}]}', false, true, false",
                "'{or: [{item: ''well''}, {item: ''smokes''}]}', false, true, true", "'{or: [{item: ''well''}, {item: ''smokes''}]}', false, false, false",
                "'{and: [{item: ''well''}, {not: [{item: ''smokes''}]}]}', true, false, true", "'{and: [{item: ''well''}, {not: [{item: ''smokes''}]}]}', true, true, false",
                "'{not: [{item: ''smokes''}]}', true, , true", "'{not: [{answered: {item: ''smokes''}}]}', true, true, false", "'{missing: {item: ''smokes''}}', true, , true"})
        void shouldCountAnswer_behindAConditionOfAnswers(String condition, String well, String smokes, boolean shown) throws Exception {
            var form = sheet("{kind: 'text', value: {if: [" + condition + ", {concat: ['Other: ', {item: 'name'}]}, 'none']}, x: 50, y: 700}, {kind: 'mark', when: {item: 'well'}, x: 50, y: 600}, "
                    + "{kind: 'mark', when: {item: 'smokes'}, x: 50, y: 500}, {kind: 'mark', when: {eq: [{item: 'well'}, false]}, x: 80, y: 600}, {kind: 'mark', when: {eq: [{item: 'smokes'}, false]}, x: 80, y: 500}");
            var answers = new LinkedHashMap<String, Object>(Map.of("name", "FAKE-X", "well", well));
            if (smokes != null) answers.put("smokes", smokes);
            List<String> pages = PrintedPdf.pages(print(form, answers));
            assertThat(pages).hasSize(shown ? 1 : 2);
            assertThat(pages.getFirst()).contains(shown ? "Other: FAKE-X" : "none");
            if (!shown) assertThat(pages.getLast()).contains("Name FAKE-X");
        }

        @Test
        void shouldLeaveOutAnswer_onlyWhileItsConditionHolds() throws Exception {
            var form = report("sheets: [{id: 'a', marks: [{kind: 'text', value: {item: 'name'}, x: 50, y: 700}]}], "
                    + "unplaced: [{item: 'note', print: 'omit', reason: 'Repeats the name.', when: {eq: [{item: 'note'}, {item: 'name'}]}}]");
            assertThat(PrintedPdf.pages(print(form, Map.of("name", "FAKE-Doe", "note", "FAKE-Doe")))).hasSize(1);
            assertThat(PrintedPdf.pages(print(form, Map.of("name", "FAKE-Doe", "note", "FAKE-Roe")))).hasSize(2).last().asString().contains("Note FAKE-Roe");
        }

        @Test
        void shouldCountWords_thatStandForOneAnswer() throws Exception {
            var form = sheet("{kind: 'text', value: 'Obesity', when: {item: 'well'}, x: 50, y: 700}, {kind: 'caption', text: 'High risk', when: {eq: [{item: 'level'}, '2']}, x: 50, y: 600}, {kind: 'text', value: 'Recorded', when: {answered: {item: 'level'}}, x: 50, y: 500}");
            assertThat(PrintedPdf.pages(print(form, Map.of("well", "true", "level", "2")))).hasSize(1).first().asString().contains("Obesity", "High risk");
            assertThat(PrintedPdf.pages(print(form, Map.of("level", "1")))).hasSize(2).last().asString().contains("Level Low");
        }

        @Test
        void shouldNotCountText_inTheColourOfThePaper() throws Exception {
            var form = sheet("{kind: 'text', value: {item: 'name'}, x: 50, y: 700, font: {colour: '#ffffff'}}, {kind: 'mark', when: {item: 'well'}, x: 50, y: 600, colour: '#FFFFFF'}");
            assertThat(PrintedPdf.pages(print(form, Map.of("name", "FAKE-Doe", "well", "true")))).hasSize(2).last().asString().contains("Name FAKE-Doe", "Well \u2612");
        }

        /** An earlier program printed the boxes from the full name, also for records without the two parts. */
        @Test
        void shouldPrintPartsOfTheFullName_whenTheirOwnAnswersAreMissing() throws Exception {
            String last = "{at: [{split: [{item: 'full'}, ',']}, 0]}";
            String first = "{slice: [{item: 'full'}, {add: [{length: [" + last + "]}, 1]}]}";
            var form = new ReportFixture("{last: {text: 'Last'}, first: {text: 'First'}, full: {text: 'Full name'}}", "{format: 1, reports: {r: {title: 'FAKE', "
                    + "unplaced: [{item: 'full', print: 'omit', reason: 'FAKE', when: {eq: [{replace: [{item: 'full'}, ' ', '']}, {concat: [{first: [{item: 'last'}, {trim: " + last + "}]}, ',', {first: [{item: 'first'}, {trim: "
                    + first + "}]}]}]}}], sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'text', value: {first: [{item: 'last'}, {trim: " + last + "}]}, x: 50, y: 700}, "
                    + "{kind: 'text', value: {first: [{item: 'first'}, {trim: " + first + "}]}, x: 50, y: 650}]}]}}}", Map.of(), folder);
            for (Map<String, Object> answers : List.<Map<String, Object>>of(Map.of("full", "FAKE-Doe, Jane"), Map.of("full", "FAKE-Doe, Jane", "last", "", "first", ""),
                    Map.of("full", "FAKE-Doe, Jane", "last", "FAKE-Doe"), Map.of("full", "FAKE-Doe, Jane", "last", "FAKE-Doe", "first", "Jane"))) {
                byte[] pdf = print(form, answers);
                assertThat(PrintedPdf.pages(pdf)).as("%s", answers.keySet()).hasSize(1);
                assertThat(PrintedPdf.run(pdf, "FAKE-Doe").y()).isEqualTo(700f);
                assertThat(PrintedPdf.run(pdf, "Jane").y()).isEqualTo(650f);
            }
            byte[] different = print(form, Map.of("full", "FAKE-Doe, Jane", "last", "FAKE-Roe", "first", "Jane"));
            assertThat(PrintedPdf.pages(different)).hasSize(2).last().asString().contains("Full name FAKE-Doe, Jane");
        }

        /** Only the first drug is on the sheet, so the others are listed. */
        @ParameterizedTest
        @ValueSource(strings = {"{first: [{item: 'name'}, {column: 'drug'}]}", "{first: {column: 'drug'}}"})
        void shouldListEveryRow_whenOnlyTheFirstOfAListIsShown(String value) throws Exception {
            var pages = PrintedPdf.pages(print(sheet("{kind: 'text', value: " + value + ", x: 50, y: 700}"), Map.of("drugs", List.of(Map.of("drug", "FAKE-A"), Map.of("drug", "FAKE-B"), Map.of("drug", "FAKE-C")))));
            assertThat(pages).hasSize(2);
            assertThat(pages.getFirst()).contains("FAKE-A").doesNotContain("FAKE-B");
            assertThat(pages.getLast()).contains("FAKE-B", "FAKE-C");
        }

        @Test
        void shouldListEveryItem_whenOnlyTheFirstOfThemIsShown() throws Exception {
            var pages = PrintedPdf.pages(print(sheet("{kind: 'text', value: {first: [{items: ['name', 'note']}]}, x: 50, y: 700}"), Map.of("name", "FAKE-Doe", "note", "FAKE remark")));
            assertThat(pages).hasSize(2);
            assertThat(pages.getLast()).contains("Note FAKE remark");
        }

        @Test
        void shouldAcceptWording_ofExactlyThisCode() throws Exception {
            var form = sheet("{kind: 'text', value: {map: [{item: 'level'}, {'1': 'mild'}, 'other']}, x: 50, y: 700}");
            assertThat(PrintedPdf.pages(print(form, Map.of("level", "1")))).hasSize(1);
            assertThat(PrintedPdf.pages(print(form, Map.of("level", "2")))).hasSize(2).last().asString().contains("Level High");
        }

        @Test
        void shouldCountTick_onlyForTheCodeItStandsFor() throws Exception {
            var form = sheet("{kind: 'mark', when: {eq: [{item: 'level'}, '1']}, x: 50, y: 700}, {kind: 'mark', when: {answered: {item: 'name'}}, x: 50, y: 600}");
            assertThat(PrintedPdf.pages(print(form, Map.of("level", "1")))).hasSize(1);
            assertThat(PrintedPdf.pages(print(form, Map.of("level", "2", "name", "FAKE-Doe")))).last().asString().contains("Level High", "Name FAKE-Doe");
        }

        @Test
        void shouldRefuse_whenAnAnswerMustHaveAPlace() {
            var form = report("sheets: [{id: 'a', marks: []}], unplaced: [{item: 'note', print: 'refuse'}, {item: 'name', print: 'omit', reason: 'FAKE'}]");
            var refused = catchThrowableOfType(ReportRefused.class, () -> print(form, Map.of("note", "FAKE secret", "name", "FAKE-Doe")));
            assertThat(refused.items()).containsExactly("note");
            assertThat(refused).message().contains("Note").doesNotContain("secret");
        }

        @Test
        void shouldLeaveOut_whatTheReviewAccepted() throws Exception {
            var form = report("sheets: [{id: 'a', marks: []}], unplaced: [{item: 'name', print: 'omit', reason: 'FAKE'}]");
            assertThat(PrintedPdf.pages(print(form, Map.of("name", "FAKE-Doe")))).hasSize(1);
        }

        @Test
        void shouldListAnswer_onlyWithTheSheetsItBelongsTo() throws Exception {
            var form = report("""
                    sheets: [{id: 'a', marks: []}, {id: 'b', marks: []}], selections: {first: {label: 'One', sheets: ['a']}, second: {label: 'Two', sheets: ['b']}},
                    unplaced: [{item: 'note', sheets: ['b']}, {item: 'name', sheets: ['b'], print: 'refuse'}, {item: 'weight'}]""");
            var answers = Map.<String, Object>of("note", "FAKE remark", "weight", "12");
            assertThat(PrintedPdf.pages(renderer.render(form.request("r", "first", answers)))).last().asString().contains("Weight 12").doesNotContain("FAKE remark");
            assertThat(PrintedPdf.pages(renderer.render(form.request("r", "second", answers)))).last().asString().contains("Weight 12", "FAKE remark");
            assertThat(PrintedPdf.pages(renderer.render(form.request("r", null, answers)))).last().asString().contains("FAKE remark");
            assertThat(renderer.render(form.request("r", "first", Map.of("name", "FAKE-Doe")))).isNotEmpty();
            assertThat(catchThrowableOfType(ReportRefused.class, () -> renderer.render(form.request("r", "second", Map.of("name", "FAKE-Doe")))).items()).containsExactly("name");
        }

        @Test
        void shouldCountTick_ofAFilledBox() throws Exception {
            var filled = sheet("{kind: 'box', x: 50, y: 700, width: 8, height: 8, fill: '#000000', when: {item: 'well'}}");
            assertThat(PrintedPdf.pages(print(filled, Map.of("well", "true")))).hasSize(1);
            var white = sheet("{kind: 'box', x: 50, y: 700, width: 8, height: 8, fill: '#ffffff', when: {item: 'well'}}");
            assertThat(PrintedPdf.pages(print(white, Map.of("well", "true")))).hasSize(2);
            var beyond = sheet("{kind: 'box', x: 700, y: 700, width: 8, height: 8, fill: '#000000', when: {item: 'well'}}");
            assertThat(PrintedPdf.pages(print(beyond, Map.of("well", "true")))).hasSize(2);
        }

        @Test
        void shouldListValues_withoutAQuestion() throws Exception {
            var kept = List.of(new Kept("clinic", "FAKE clinic", true), new Kept("old_column", "FAKE value", false), new Kept("old_date", "0000-00-00 00:00:00", false));
            String page = PrintedPdf.pages(renderer.render(sheet("").request("r", null, Map.of(), kept, false, "en"))).getLast();
            assertThat(page).containsSubsequence("Stored values without a question", "old_column FAKE value", "old_date no valid date stored").doesNotContain("0000", "clinic");
        }

        /** The same zeros can be the answer of a question. A damaged date can still be read, so it stays as it is. */
        @ParameterizedTest
        @CsvSource({"0000-00-00, no valid date stored", "0000-00-00 00:00:00, no valid date stored", "2020-00-15, 2020-00-15"})
        void shouldSayInWords_thatAnAnswerHasNoDate(String stored, String words) throws Exception {
            assertThat(PrintedPdf.pages(print(sheet(""), Map.of("seen", "raw:" + stored)))).last().asString().contains("Seen on " + words);
            assertThat(PrintedPdf.pages(print(report("sheets: [{id: 'a', body: ['Day ', {kind: 'field', item: 'seen'}]}]"), Map.of("seen", "raw:" + stored)))).singleElement().asString().contains("Day " + words);
        }

        @Test
        void shouldListHiddenAnswer_thoughThePackageLeavesItOut() throws Exception {
            String hidden = "{origin: {text: 'Origin', control: 'hidden'}, clinic: {text: 'Clinic', control: 'hidden', source: {group: 'details'}}, seenBy: {text: 'Seen by'}}";
            var form = new ReportFixture(hidden, """
                    {reports: {r: {title: 'FAKE report', sheets: [{id: 'a', marks: []}],
                     unplaced: [{item: 'origin', print: 'omit', reason: 'FAKE'}, {item: 'clinic', print: 'omit', reason: 'FAKE'}, {item: 'seenBy', print: 'omit', reason: 'FAKE'}]}}}""", Map.of(), folder);
            assertThat(PrintedPdf.pages(print(form, Map.of("origin", "FAKE-A", "clinic", "FAKE-B", "seenBy", "FAKE-C")))).last().asString()
                    .containsSubsequence("Stored values without a question", "Origin FAKE-A").doesNotContain("FAKE-B", "FAKE-C");
        }

        @Test
        void shouldNotListHiddenAnswer_thatMeansNothingWasRecorded() throws Exception {
            var form = new ReportFixture("{older: {type: 'boolean', text: 'Older tick', control: 'hidden', source: {default: false}}, plain: {type: 'boolean', text: 'Plain tick', control: 'hidden'}}",
                    "{reports: {r: {title: 'FAKE report', sheets: [{id: 'a', marks: []}]}}}", Map.of(), folder);
            assertThat(PrintedPdf.pages(print(form, Map.of("older", "false")))).hasSize(1);
            assertThat(PrintedPdf.pages(print(form, Map.of("older", "true", "plain", "false")))).last().asString().contains("Older tick \u2612").doesNotContain("Plain tick");
        }

        /** A letter that leaves the clinic carries no technical details, unless the report has a place for them. */
        @Test
        void shouldKeepDetailsOffThePaper_unlessThePackageAsksForThem() throws Exception {
            String questions = "{clinic: {text: 'Clinic', control: 'hidden', source: {group: 'details'}}, origin: {text: 'Origin', control: 'hidden'}}";
            String sheet = "{reports: {r: {title: 'FAKE report', sheets: [{id: 'a', size: [600, 800], marks: [%s]}], unplaced: [%s]}}}";
            var details = Map.<String, Object>of("clinic", "FAKE-B");
            var quiet = new ReportFixture(questions, sheet.formatted("", ""), Map.of(), folder);
            assertThat(PrintedPdf.pages(renderer.render(quiet.request("r", null, details, List.of(new Kept("ref", "FAKE-D", true)), false, "en")))).hasSize(1).first().asString().isEqualToIgnoringWhitespace(FOOT);
            assertThat(PrintedPdf.pages(print(quiet, Map.of("clinic", "FAKE-B", "origin", "FAKE-A")))).hasSize(2).last().asString().contains("Origin FAKE-A").doesNotContain("FAKE-B");
            var placed = new ReportFixture(questions, sheet.formatted("{kind: 'text', value: {item: 'clinic'}, x: 50, y: 700}", ""), Map.of(), folder);
            assertThat(PrintedPdf.pages(print(placed, details))).hasSize(1).first().asString().contains("FAKE-B");
            var asked = new ReportFixture(questions, sheet.formatted("", "{item: 'clinic', print: 'list'}"), Map.of(), folder);
            assertThat(PrintedPdf.pages(print(asked, details))).hasSize(2).last().asString().contains("Clinic FAKE-B");
            var must = new ReportFixture(questions, sheet.formatted("", "{item: 'clinic', print: 'refuse'}"), Map.of(), folder);
            assertThatThrownBy(() -> print(must, details)).isInstanceOf(ReportRefused.class);
        }

        /** The last line of a full table says how many rows follow, so that nobody takes the table for the whole list. */
        @Test
        void shouldPrintRows_untilThePaperIsFull() throws Exception {
            var form = sheet("""
                    {kind: 'rows', from: {rows: 'drugs'}, step: -20, max: 3, marks: [{kind: 'text', value: {item: 'drug'}, x: 50, y: 700}, {kind: 'text', value: {item: 'dose'}, x: 200, y: 700}]}""");
            var rows = new ArrayList<Map<String, Object>>(List.of(Map.of("drug", "FAKE-A", "dose", "1"), Map.of("drug", "FAKE-B"), Map.of("drug", "FAKE-C", "dose", "3")));
            byte[] full = print(form, Map.of("drugs", rows));
            assertThat(PrintedPdf.pages(full)).hasSize(1).first().asString().contains("FAKE-A", "FAKE-B", "FAKE-C").doesNotContain("more row");

            rows.add(Map.of("drug", "FAKE-D", "dose", "4"));
            byte[] pdf = print(form, Map.of("drugs", rows));
            assertThat(PrintedPdf.run(pdf, "FAKE-A").y()).isEqualTo(700f);
            assertThat(PrintedPdf.run(pdf, "FAKE-B").y()).isEqualTo(680f);
            assertThat(PrintedPdf.run(pdf, "2 more rows on the added page").y()).isEqualTo(660f);
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString().contains("Drug (row 3) FAKE-C", "Dose (row 3) 3", "Drug (row 4) FAKE-D").doesNotContain("FAKE-A", "FAKE-B");
        }

        /** The inner rows show the drug of the outer row. That is no proof for the drug that has no line on the sheet. */
        @ParameterizedTest
        @ValueSource(strings = {"{kind: 'text', value: {item: 'drug'}, x: 50, y: 700}", "{kind: 'caption', text: 'FAKE-A', when: {answered: {item: 'drug'}}, x: 50, y: 700}"})
        void shouldListOuterRow_thatOnlyInnerRowsShow(String mark) throws Exception {
            var form = sheet("{kind: 'rows', from: {rows: 'drugs'}, step: -100, max: 2, marks: [{kind: 'rows', from: {result: 'list'}, step: -20, marks: [" + mark + "]}]}");
            form.results.put("list", List.of(Map.of("name", "FAKE-1", "dose", "1 mg")));
            var pages = PrintedPdf.pages(print(form, Map.of("drugs", List.of(Map.of("drug", "FAKE-A"), Map.of("drug", "FAKE-B"), Map.of("drug", "FAKE-C")))));
            assertThat(pages).hasSize(2);
            assertThat(pages.getFirst()).contains("FAKE-A").doesNotContain("FAKE-C");
            assertThat(pages.getLast()).contains("Drug (row 3) FAKE-C");
        }

        /** The condition reads the rows of a group, but the lines are those of the list. */
        @Test
        void shouldPrintRowsOfAnOperation_whoseConditionReadsAGroup() throws Exception {
            var form = sheet("{kind: 'rows', from: {where: [{result: 'list'}, {gt: [{countRows: [{rows: 'drugs'}]}, 0]}]}, step: -20, marks: [{kind: 'text', value: {'var': 'row', field: 'name'}, x: 50, y: 700}]}, "
                    + "{kind: 'rows', from: {where: [{rows: 'drugs'}, {gt: [{countRows: [{result: 'list'}]}, 0]}]}, step: -20, marks: [{kind: 'text', value: {item: 'drug'}, x: 50, y: 500}]}");
            form.results.put("list", List.of(Map.of("name", "FAKE-1"), Map.of("name", "FAKE-2")));
            assertThat(PrintedPdf.pages(print(form, Map.of("drugs", List.of(Map.of("drug", "FAKE-A")))))).singleElement().asString().contains("FAKE-1", "FAKE-2", "FAKE-A");
        }

        /** A vaccine that was refused must not read like one that was given. */
        @Test
        void shouldContinueCaptionsOfARow_withItsTexts() throws Exception {
            var form = sheet("{kind: 'rows', from: {result: 'list'}, step: -20, max: 1, marks: [{kind: 'text', value: {'var': 'row', field: 'name'}, x: 50, y: 700}, "
                    + "{kind: 'caption', text: 'refused', when: {eq: [{'var': 'row', field: 'dose'}, 'no']}, x: 200, y: 700}]}");
            form.results.put("list", List.of(Map.of("name", "FAKE-A", "dose", "no"), Map.of("name", "FAKE-B", "dose", "no"), Map.of("name", "FAKE-C", "dose", "yes")));
            assertThat(PrintedPdf.pages(print(form, Map.of()))).last().asString().contains("FAKE-B \u00b7 refused", "FAKE-C").doesNotContain("FAKE-C \u00b7");
        }

        /** Results of the chart are no answers of the form, so nothing else would notice that they are missing. */
        @Test
        void shouldContinueRows_belowTheEdgeOfTheSheet() throws Exception {
            var form = sheet("{kind: 'rows', from: {result: 'list'}, step: -20, marks: [{kind: 'text', value: {'var': 'row', field: 'name'}, x: 50, y: 701}]}");
            form.results.put("list", IntStream.rangeClosed(1, 40).mapToObj(i -> Map.<String, Object>of("name", "FAKE-" + i + ".")).toList());
            var pages = PrintedPdf.pages(print(form, Map.of()));
            assertThat(pages).hasSize(2);
            // Row 36 would stand at y 1. The last line of the sheet says how many are missing on it.
            assertThat(pages.getFirst()).contains("FAKE-35.", "5 more rows on the added page").doesNotContain("FAKE-36.");
            assertThat(IntStream.rangeClosed(1, 40)).allSatisfy(i -> assertThat(String.join("\n", pages)).containsOnlyOnce("FAKE-" + i + "."));
        }

        /** One row whose text hangs over the edge is not on the paper either. */
        @Test
        void shouldContinueText_thatIsCutByTheEdge() throws Exception {
            var form = sheet("{kind: 'rows', from: {result: 'list'}, step: -20, marks: [{kind: 'text', value: {'var': 'row', field: 'name'}, x: 50, y: 0.5}]}");
            form.results.put("list", List.of(Map.of("name", "FAKE-A", "dose", "1")));
            assertThat(PrintedPdf.pages(print(form, Map.of()))).hasSize(2).last().asString().contains("FAKE-A");
        }

        @Test
        void shouldKeepRowsApart_whenAConditionSelectsThem() throws Exception {
            var form = sheet("{kind: 'rows', from: {where: [{rows: 'drugs'}, {gt: [{item: 'dose'}, 2]}]}, step: -20, marks: [{kind: 'text', value: {item: 'drug'}, x: 50, y: 700}, {kind: 'text', value: {item: 'dose'}, x: 200, y: 700}]}");
            byte[] pdf = print(form, Map.of("drugs", List.of(Map.of("drug", "FAKE-A", "dose", "1"), Map.of("drug", "FAKE-B", "dose", "5"))));
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString().contains("Drug (row 1) FAKE-A").doesNotContain("FAKE-B");
        }

        @Test
        void shouldPrintOperationRows_andContinueTheRest() throws Exception {
            var form = sheet("{kind: 'rows', from: {result: 'list'}, step: -20, max: 1, marks: [{kind: 'text', value: {'var': 'row', field: 'name'}, x: 50, y: 700}, {kind: 'text', value: {'var': 'row', field: 'dose'}, x: 200, y: 700}]}");
            form.results.put("list", List.of(Map.of("name", "FAKE-A", "dose", "1 mg"), Map.of("name", "FAKE-B", "dose", "2 mg")));
            List<String> pages = PrintedPdf.pages(print(form, Map.of()));
            assertThat(pages.get(0)).contains("FAKE-A", "1 mg").doesNotContain("FAKE-B");
            assertThat(pages.get(1)).contains("FAKE-B \u00b7 2 mg");
        }
    }

    /** A read that failed or was not allowed is not the same as "none". */
    @Nested
    class NotRead {
        private static final String REASON = "FAKE list: not allowed.";
        private static final String WORDS = "could not be read";

        private byte[] failed(ReportFixture form, Map<String, Object> answers) throws ReportRefused {
            form.unavailable.put("list", REASON);
            return print(form, answers);
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "{kind: 'rows', from: {result: 'list'}, step: -20, marks: [{kind: 'text', value: {'var': 'row', field: 'name'}, x: 50, y: 700}]}",
                "{kind: 'text', value: {countRows: [{result: 'list'}]}, x: 50, y: 700}",
                "{kind: 'caption', text: 'No known FAKE', when: {eq: [{countRows: [{result: 'list'}]}, 0]}, x: 50, y: 700}",
                "{kind: 'mark', when: {gt: [{countRows: [{result: 'list'}]}, 0]}, x: 50, y: 700}"})
        void shouldSayIt_atThePlaceOfAMark(String mark) throws Exception {
            List<String> pages = PrintedPdf.pages(failed(sheet(mark), Map.of()));
            assertThat(pages.getFirst().lines().toList()).contains(WORDS).noneSatisfy(line -> assertThat(line).containsAnyOf("No known FAKE", "0").doesNotContain("printed"));
            assertThat(pages).hasSize(2).last().asString().contains("Information that could not be read when this was printed", REASON);
            assertThat(PrintedPdf.run(failed(sheet(mark), Map.of()), WORDS)).extracting(Run::x, Run::y).containsExactly(50f, 700f);
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "{kind: 'each', from: {result: 'list'}, as: 'row', items: [{kind: 'value', value: {'var': 'row', field: 'name'}}], empty: ['No medication']}",
                "{kind: 'element', tag: 'table', items: [{kind: 'element', tag: 'tbody', items: [{kind: 'each', from: {result: 'list'}, as: 'row', items: [], empty: ['No medication']}]}]}",
                "{kind: 'value', value: {countRows: [{result: 'list'}]}, empty: 'No medication'}",
                "{kind: 'element', tag: 'p', when: {eq: [{countRows: [{result: 'list'}]}, 0]}, items: ['No medication']}"})
        void shouldSayIt_inADocument(String node) throws Exception {
            var form = report("sheets: [{id: 'a', body: [" + node + "]}]");
            List<String> pages = PrintedPdf.pages(failed(form, Map.of()));
            assertThat(pages.getFirst()).contains(WORDS).doesNotContain("No medication");
            assertThat(pages).hasSize(2).last().asString().contains(REASON);
        }

        @Test
        void shouldSayNone_whenTheListWasReadAndIsEmpty() throws Exception {
            var form = report("sheets: [{id: 'a', body: [{kind: 'each', from: {result: 'list'}, as: 'row', items: [], empty: ['No medication']}]}]");
            form.results.put("list", List.of());
            form.unavailable.put("other", REASON);
            assertThat(PrintedPdf.pages(print(form, Map.of()))).hasSize(1).first().asString().contains("No medication").doesNotContain(WORDS);
        }

        /** The wording of the paper depends on the edition that the record began with. */
        @Test
        void shouldSayIt_whenTheFirstReleaseIsUnknown() throws Exception {
            String before = "{record: 'savedBefore', release: '1.0.0'}";
            var form = sheet("{kind: 'caption', text: 'Earlier FAKE', when: " + before + ", x: 50, y: 700}, {kind: 'caption', text: 'Later FAKE', when: {not: " + before + "}, x: 50, y: 600}");
            form.firstRelease = "1.0.0";
            assertThat(PrintedPdf.pages(print(form, Map.of()))).hasSize(1).first().asString().contains("Later FAKE").doesNotContain("Earlier", WORDS);
            form.firstRelease = "";
            assertThat(PrintedPdf.pages(print(form, Map.of()))).hasSize(1).first().asString().contains("Earlier FAKE").doesNotContain("Later", WORDS);
            form.firstRelease = null;
            List<String> pages = PrintedPdf.pages(print(form, Map.of()));
            assertThat(pages.getFirst()).contains(WORDS).doesNotContain("Earlier", "Later");
            assertThat(pages.getLast().replace('\n', ' ')).contains("It could not be read with which version of the form this record began.");
        }

        @Test
        void shouldPrintAnswer_thatStandsBeforeTheChart() throws Exception {
            var form = sheet("{kind: 'text', value: {first: [{item: 'weight'}, {countRows: [{result: 'list'}]}]}, x: 50, y: 700}");
            assertThat(PrintedPdf.pages(failed(form, Map.of("weight", "70"))).getFirst()).contains("70").doesNotContain(WORDS);
            assertThat(PrintedPdf.pages(failed(form, Map.of())).getFirst()).contains(WORDS);
        }

        @Test
        void shouldSayIt_onAChart() throws Exception {
            var form = new ReportFixture(QUESTIONS, """
                    {reports: {r: {title: 'FAKE report', sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'plot', plot: 'p'}]}]}},
                     plots: {p: {x: {min: 0, max: 10, from: 100, to: 300}, y: {min: 0, max: 50, from: 400, to: 200}, series: [{points: {from: {result: 'list'}, x: 1, y: 2}}]}}}""", Map.of(), folder);
            byte[] pdf = failed(form, Map.of());
            assertThat(PrintedPdf.pages(pdf)).hasSize(2);
            assertThat(PrintedPdf.pages(pdf).getFirst().replace('\n', ' ')).contains("This chart is not complete: some values could not be read.");
            assertThat(PrintedPdf.runs(pdf)).filteredOn(run -> run.page() == 1 && run.text().startsWith("This chart")).singleElement()
                    .satisfies(run -> assertThat(run.y()).as("above the chart, not over its points").isBetween(601f, 628f));
            assertThat(PrintedPdf.pages(pdf)).last().asString().contains(REASON);
        }

        /** A curve with missing points must never look complete, also when others could be read. Two charts that overlap say it once. */
        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldSayWhy_onAChartWithoutThePointsOfWithheldRecords(boolean some) throws Exception {
            String plot = "{x: {min: 0, max: 10, from: 100, to: 500}, y: {min: 0, max: 50, from: LOW, to: HIGH}, series: [{points: POINTS}]}";
            String read = plot.replace("POINTS", "{from: {result: 'list'}, x: 1, y: 2}");
            var form = new ReportFixture(QUESTIONS, """
                    {reports: {r: {title: 'FAKE report', sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'plot', plot: 'below'}, {kind: 'plot', plot: 'above'}]},
                      {id: 'c', size: [600, 800], marks: [{kind: 'plot', plot: 'above'}, {kind: 'plot', plot: 'apart'}]},
                      {id: 'b', size: [600, 800], marks: [{kind: 'plot', plot: 'other'}]}]}}, plots: {above: ABOVE, below: BELOW, apart: APART, other: OTHER}}"""
                    .replace("ABOVE", read.replace("LOW", "300").replace("HIGH", "100"))
                    .replace("BELOW", read.replace("LOW", "700").replace("HIGH", "250"))
                    .replace("APART", read.replace("LOW", "700").replace("HIGH", "500"))
                    .replace("OTHER", plot.replace("LOW", "300").replace("HIGH", "100").replace("POINTS", "[{x: 1, y: 2, label: 'FAKE point'}]")), Map.of(), folder);
            if (some) form.results.put("list", List.of(Map.of("name", "FAKE")));
            else form.unavailable.put("list", REASON);
            form.unavailable.put(ReportRequest.unshown("list"), "FAKE Some measurements are not shown.");

            byte[] pdf = print(form, Map.of());

            List<String> pages = PrintedPdf.pages(pdf);
            assertThat(pages.getFirst()).containsOnlyOnce("FAKE Some measurements are not shown.").doesNotContain(WORDS);
            assertThat(pages.get(2)).doesNotContain("FAKE Some", WORDS);
            assertThat(PrintedPdf.runs(pdf)).filteredOn(run -> run.text().equals("FAKE Some measurements are not shown.")).allSatisfy(run -> assertThat(run.x()).isEqualTo(100))
                    .extracting(Run::y).satisfiesExactly(overlapping -> assertThat(overlapping).isBetween(700f, 710f),
                            above -> assertThat(above).isBetween(700f, 710f), apart -> assertThat(apart).isBetween(300f, 310f));
            assertThat(pages).hasSize(some ? 3 : 4);
        }

        /** A plot inside another one is covered by the words above the outer one, also when it names the two reads the other way round. */
        @Test
        void shouldSayBothReasonsOnce_whenAPlotInsideAnotherNamesTheReadsInReverse() throws Exception {
            String series = "{points: {from: {result: 'OF'}, x: 1, y: 2}}";
            String list = series.replace("OF", "list");
            String readings = series.replace("OF", "readings");
            var form = new ReportFixture(QUESTIONS, """
                    {reports: {r: {title: 'FAKE report', sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'plot', plot: 'outer'}, {kind: 'plot', plot: 'inner'}]}]}},
                     plots: {outer: {x: {min: 0, max: 10, from: 100, to: 500}, y: {min: 0, max: 50, from: 600, to: 200}, series: [OUTER]},
                             inner: {x: {min: 0, max: 10, from: 100, to: 300}, y: {min: 0, max: 50, from: 600, to: 400}, series: [INNER]}}}"""
                    .replace("OUTER", list + ", " + readings).replace("INNER", readings + ", " + list), Map.of(), folder);
            form.unavailable.put(ReportRequest.unshown("list"), "FAKE Some measurements are not shown.");
            form.unavailable.put(ReportRequest.unshown("readings"), "WT: The reading in the chart is in lbs. This form uses kg, so the reading is not offered here.");
            var unread = new ReportContext.Unread(form.unavailable, form.plan);
            var expressions = List.copyOf(form.plan.reports().expressions().values());

            assertThat(unread.unshown(expressions)).containsExactly("FAKE Some measurements are not shown.", "WT: The reading in the chart is in lbs. This form uses kg, so the reading is not offered here.")
                    .isEqualTo(unread.unshown(expressions.reversed()));
            assertThat(PrintedPdf.pages(print(form, Map.of())).getFirst().replace('\n', ' ')).containsOnlyOnce("FAKE Some measurements are not shown.")
                    .containsOnlyOnce("WT: The reading in the chart is in lbs. This form uses kg, so the reading is not offered here.");
        }

        private static final String FIRST = "FAKE Some measurements are not shown.";
        private static final String SECOND = "WT: The reading in the chart is in lbs. This form uses kg, so the reading is not offered here.";
        private static final String CHART = "x: {min: 0, max: 10, from: 100, to: 500}, y: {min: 0, max: 50, from: 700, to: 200}, series: [{points: {from: {result: 'list'}, x: 1, y: 2}}, {points: {from: {result: 'readings'}, x: 1, y: 2}}]";

        /**
         * A sheet whose charts lack points for two reasons.
         * @param free places that the art leaves white; without one all of it is white
         */
        private ReportFixture lacking(String marks, String plots, int[]... free) throws IOException {
            String names = plots.contains("q: {") ? "{kind: 'plot', plot: 'p'}, {kind: 'plot', plot: 'q'}" : "{kind: 'plot', plot: 'p'}";
            var art = new BufferedImage(600, 800, BufferedImage.TYPE_INT_RGB);
            var graphics = art.createGraphics();
            graphics.setColor(free.length == 0 ? Color.WHITE : Color.GRAY);
            graphics.fillRect(0, 0, 600, 800);
            graphics.setColor(Color.WHITE);
            for (int[] place : free) graphics.fillRect(place[0], place[1], place[2], place[3]);
            graphics.dispose();
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(art, "png", bytes);
            var form = new ReportFixture(QUESTIONS, "{reports: {r: {title: 'FAKE report', origin: 'top', sheets: [{id: 'a', size: [600, 800], background: {asset: 'assets/a.png'}, marks: [" + marks + names + "]}]}}, plots: {"
                    + plots + "}}", Map.of("assets/a.png", bytes.toByteArray()), folder);
            form.results.put("list", List.of());
            form.results.put("readings", List.of());
            form.unavailable.put(ReportRequest.unshown("list"), FIRST);
            form.unavailable.put(ReportRequest.unshown("readings"), SECOND);
            return form;
        }

        private static List<Run> onSheet(byte[] pdf) {
            return PrintedPdf.form(pdf).stream().filter(run -> run.page() == 1).toList();
        }

        /** Two charts name one box. A conditional line of the package is in it. */
        @Test
        void shouldStackSentencesOnce_inTheBoxOfTwoCharts() throws Exception {
            String box = ", notices: {x: 72, y: 4, width: 460, height: 50}}";
            byte[] pdf = print(lacking("{kind: 'caption', text: 'FAKE line of the form', x: 72, y: 24, size: 8}, ", "p: {title: 'FAKE length', " + CHART + box + ", q: {title: 'FAKE weight', " + CHART.replace("to: 200", "to: 400") + box), Map.of());
            assertThat(PrintedPdf.pages(pdf)).hasSize(1);
            assertThat(onSheet(pdf)).extracting(Run::text).containsExactlyInAnyOrder("FAKE line of the form", FIRST, SECOND);
            List<Run> down = onSheet(pdf).stream().sorted(Comparator.comparing(Run::y).reversed()).toList();
            assertThat(down).allSatisfy(run -> assertThat(run.y()).isBetween(746f, 796f));
            for (int i = 1; i < down.size(); i++) assertThat(down.get(i - 1).y() - down.get(i).y()).as("no line touches the next").isGreaterThanOrEqualTo(8f);
        }

        /** The place directly above a chart often has the numbers of its axis. */
        @Test
        void shouldLeadToTheAddedPage_whenTheArtLeavesNoPlaceAboveTheChart() throws Exception {
            byte[] pdf = print(lacking("", "p: {title: 'FAKE length', " + CHART + "}", new int[] {100, 200, 400, 500}, new int[] {20, 150, 70, 30}), Map.of());
            assertThat(onSheet(pdf)).extracting(Run::text).containsExactlyInAnyOrder("See (a)", "See (b)");
            assertThat(onSheet(pdf)).allSatisfy(run -> {
                assertThat(run.x()).as("in the free place beside the chart").isBetween(20f, 90f - run.width());
                assertThat(run.y()).as("in the free place beside the chart").isBetween(620f, 650f);
            });
            assertThat(Math.abs(onSheet(pdf).getFirst().y() - onSheet(pdf).getLast().y())).isGreaterThanOrEqualTo(7f);
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last(STRING).satisfies(page -> assertThat(page.replace('\n', ' ')).contains("(a)", FIRST, "(b)", SECOND, "FAKE length"));
        }

        /** A sheet that is printed all over still says that its curve is not complete, beside the chart and with one sign beside the other. */
        @Test
        void shouldSayWhereItIs_whenNothingOnTheSheetIsFree() throws Exception {
            byte[] pdf = print(lacking("", "p: {title: 'FAKE length', " + CHART + "}", new int[] {100, 200, 400, 500}), Map.of());
            List<Run> signs = onSheet(pdf);
            assertThat(signs).extracting(Run::text).containsExactlyInAnyOrder("See (a)", "See (b)");
            assertThat(signs).allSatisfy(run -> assertThat(run.x() + run.width() < 100 || run.y() > 600).isTrue());
            assertThat(Math.hypot(signs.getFirst().x() - signs.getLast().x(), signs.getFirst().y() - signs.getLast().y())).isGreaterThanOrEqualTo(7);
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last(STRING).satisfies(page -> assertThat(page.replace('\n', ' ')).contains(FIRST, SECOND));
        }

        /** Without a place beside the chart the paper is still printed, and its signs can be read one by one. */
        @Test
        void shouldPrintTheSigns_whenAChartCoversTheSheet() throws Exception {
            String whole = CHART.replace("from: 100, to: 500", "from: 0, to: 600").replace("from: 700, to: 200", "from: 800, to: 0");
            byte[] pdf = print(lacking("", "p: {title: 'FAKE length', " + whole + "}"), Map.of());
            List<Run> signs = onSheet(pdf);
            assertThat(signs).extracting(Run::text).containsExactlyInAnyOrder("See (a)", "See (b)");
            assertThat(signs).allSatisfy(run -> {
                assertThat(run.x()).isBetween(0f, 60f);
                assertThat(run.y()).as("near the upper left corner").isBetween(740f, 795f);
            });
            assertThat(Math.hypot(signs.getFirst().x() - signs.getLast().x(), signs.getFirst().y() - signs.getLast().y())).isGreaterThanOrEqualTo(7);
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last(STRING).satisfies(page -> assertThat(page.replace('\n', ' ')).contains(FIRST, SECOND));
        }

        @Test
        void shouldKeepWhatFits_andLeadToTheRest() throws Exception {
            var form = lacking("", "p: {title: 'FAKE length', " + CHART + ", notices: {x: 72, y: 4, width: 460, height: 22}}");
            form.unavailable.put(ReportRequest.unshown("readings"), (SECOND + " ").repeat(14) + "FAKE end.");
            byte[] pdf = print(form, Map.of());
            assertThat(onSheet(pdf)).extracting(Run::text).containsExactlyInAnyOrder(FIRST, "See (a) on the added page");
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString().contains("(a)", "FAKE end.");
        }

        @Test
        void shouldPrintNothingMore_whenTheChartLacksNothing() throws Exception {
            var form = lacking("", "p: {title: 'FAKE length', " + CHART + ", notices: {x: 72, y: 4, width: 460, height: 22}}");
            form.unavailable.clear();
            byte[] pdf = print(form, Map.of());
            assertThat(onSheet(pdf)).isEmpty();
            assertThat(PrintedPdf.pages(pdf)).hasSize(1);
        }

        /** Hidden records and a reading in another unit are two reasons, and neither of them takes the place of the other or of a failed read. */
        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldSayBothReasons_onAChartOfTwoReads(boolean failed) throws Exception {
            String series = "{points: {from: {result: 'OF'}, x: 1, y: 2}}";
            var form = new ReportFixture(QUESTIONS, """
                    {reports: {r: {title: 'FAKE report', sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'plot', plot: 'p'}]}]}},
                     plots: {p: {x: {min: 0, max: 10, from: 100, to: 500}, y: {min: 0, max: 50, from: 400, to: 200}, series: [SERIES]}}}"""
                    .replace("SERIES", series.replace("OF", "readings") + ", " + series.replace("OF", "list")), Map.of(), folder);
            form.unavailable.put("list", REASON);
            form.unavailable.put(ReportRequest.unshown("list"), "FAKE Some measurements are not shown.");
            if (failed) form.unavailable.put("readings", "FAKE failure");
            else {
                form.results.put("readings", List.of(Map.of("name", "FAKE")));
                form.unavailable.put(ReportRequest.unshown("readings"), "WT: The reading in the chart is in lbs. This form uses kg, so the reading is not offered here.");
            }

            String page = PrintedPdf.pages(print(form, Map.of())).getFirst().replace('\n', ' ');

            assertThat(page).containsOnlyOnce("FAKE Some measurements are not shown.");
            if (failed) assertThat(page).containsOnlyOnce(WORDS).doesNotContain("lbs");
            else assertThat(page).containsOnlyOnce("WT: The reading in the chart is in lbs. This form uses kg, so the reading is not offered here.").doesNotContain(WORDS);
        }

        @ParameterizedTest
        @ValueSource(strings = {"requires: ['list'], sheets: [{id: 'a', marks: []}]",
                "checks: [{refuseWhen: {gt: [{countRows: [{result: 'list'}]}, 3]}, message: 'FAKE limit'}], sheets: [{id: 'a', marks: []}]",
                "sheets: [{id: 'a', marks: []}, {id: 'b', marks: [], when: {gt: [{countRows: [{result: 'list'}]}, 0]}}]"})
        void shouldRefuse_whenThePaperDependsOnIt(String report) {
            assertThatThrownBy(() -> failed(report(report), Map.of())).isInstanceOf(ReportRefused.class).hasMessageContaining("could not be read").hasMessageContaining(REASON);
        }

        /** The record holds a list whose text is damaged. An empty table would say that there is nothing. */
        @ParameterizedTest
        @ValueSource(strings = {
                "{id: 'a', size: [600, 800], marks: [{kind: 'rows', from: {rows: 'drugs'}, step: -20, marks: [{kind: 'text', value: {item: 'drug'}, x: 50, y: 700}]}]}",
                "{id: 'a', size: [600, 800], marks: [{kind: 'text', value: {join: [', ', {column: 'drug'}]}, x: 50, y: 700}]}",
                "{id: 'a', size: [600, 800], marks: [{kind: 'caption', text: 'No medication', when: {eq: [{countRows: [{rows: 'drugs'}]}, 0]}, x: 50, y: 700}]}",
                "{id: 'a', body: [{kind: 'repeat', group: 'drugs', items: [{kind: 'field', item: 'drug'}], empty: ['No medication']}]}",
                "{id: 'a', body: [{kind: 'element', tag: 'p', when: {eq: [{countRows: [{rows: 'drugs'}]}, 0]}, items: ['No medication']}]}",
                "{id: 'a'}"})
        void shouldSayIt_forADamagedListOfTheRecord(String sheet) throws Exception {
            var form = report("sheets: [" + sheet + "]");
            form.unavailable.put(ReportRequest.stored("drugs"), REASON);
            List<String> pages = PrintedPdf.pages(print(form, Map.of()));
            assertThat(pages.getFirst()).contains(WORDS).doesNotContain("No medication", "No rows");
            assertThat(pages).last().asString().contains(REASON);
        }

        /** The text of the answer is there, so an expression that shows only this text lacks nothing. */
        @Test
        void shouldPrintText_ofAnAnswerThatIsNoValue() throws Exception {
            var form = report("sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'text', value: {written: 'weight'}, x: 50, y: 700}]}]");
            form.unavailable.put(ReportRequest.stored("weight"), REASON);
            assertThat(PrintedPdf.pages(print(form, Map.of("weight", "raw:72,5 kg")))).singleElement().asString().contains("72,5 kg").doesNotContain(WORDS);
            assertThat(PrintedPdf.pages(print(form, Map.of()))).hasSize(2).first().asString().contains(WORDS);
        }

        /** One line for the list, not one for each of its questions as well. */
        @Test
        void shouldSayOnce_thatAListIsDamaged() throws Exception {
            var form = report("sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'rows', from: {rows: 'drugs'}, step: -20, marks: [{kind: 'text', value: {item: 'drug'}, x: 50, y: 700}]}]}]");
            form.unavailable.put(ReportRequest.stored("drugs"), REASON);
            for (String question : List.of("drug", "dose")) form.remarks.put(new Cell(question, null), "FAKE damaged");
            assertThat(PrintedPdf.pages(print(form, Map.of()))).last().asString().contains(REASON).doesNotContain("FAKE damaged");
            var elsewhere = report("sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'text', value: {item: 'name'}, x: 50, y: 700}]}]");
            elsewhere.unavailable.putAll(form.unavailable);
            elsewhere.remarks.putAll(form.remarks);
            assertThat(PrintedPdf.pages(print(elsewhere, Map.of()))).as("no place on the form asks for it").last().asString().contains("Drug FAKE damaged");
        }

        @Test
        void shouldRefuse_whenACheckNeedsADamagedAnswer() {
            for (String condition : List.of("{gt: [{countRows: [{rows: 'drugs'}]}, 3]}", "{answered: {item: 'weight'}}")) {
                var form = report("checks: [{refuseWhen: " + condition + ", message: 'FAKE limit'}], sheets: [{id: 'a', marks: []}]");
                form.unavailable.put(ReportRequest.stored("drugs"), REASON);
                form.unavailable.put(ReportRequest.stored("weight"), REASON);
                assertThatThrownBy(() -> print(form, Map.of())).isInstanceOf(ReportRefused.class).hasMessageContaining(REASON);
            }
        }
    }

    @Nested
    class Notes {
        @Test
        void shouldSignMark_withWordsOnTheLastPage() throws Exception {
            var form = sheet("{kind: 'mark', when: {item: 'well'}, x: 50, y: 700}, {kind: 'note', text: 'Well \u2013 answered as: FAKE', when: {item: 'well'}, x: 90, y: 700, size: 6}, "
                    + "{kind: 'note', text: 'Well \u2013 answered as: FAKE', when: {item: 'well'}, x: 58, y: 600}");
            byte[] pdf = print(form, Map.of("well", "true"));
            assertThat(PrintedPdf.runs(pdf)).filteredOn(run -> run.text().equals("\u2020") && run.page() == 1).extracting(Run::x, Run::y)
                    .containsExactlyInAnyOrder(tuple(90f, 700f), tuple(58f, 600f));
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString().contains("Notes about answers").containsOnlyOnce("Well \u2013 answered as: FAKE");
            assertThat(PrintedPdf.pages(print(form, Map.of("well", "false")))).as("An empty box says No").hasSize(1).first().asString().isEqualToIgnoringWhitespace(FOOT);
        }
    }

    /** Words that the engine has to say about one answer: an earlier result, a suggestion, a place that this site lacks. */
    @Nested
    class Remarks {
        private static final String WORDS = "FAKE not recalculated";

        private List<String> pages(ReportFixture form, Map<String, Object> answers, Cell... cells) throws ReportRefused {
            for (Cell cell : cells) form.remarks.put(cell, WORDS);
            return PrintedPdf.pages(print(form, answers));
        }

        @Test
        void shouldSignValue_atItsPlace() throws Exception {
            var form = sheet("""
                    {kind: 'text', value: {item: 'weight'}, x: 50, y: 700, width: 14, overflow: 'refuse'}, {kind: 'text', value: {item: 'name'}, x: 50, y: 600}, {kind: 'mark', when: {item: 'well'}, x: 50, y: 500},
                    {kind: 'mark', when: {eq: [{item: 'level'}, '1']}, x: 50, y: 400}, {kind: 'mark', when: {eq: [{item: 'level'}, '2']}, x: 50, y: 300}""");
            var pages = pages(form, Map.of("weight", "70", "name", "FAKE-Doe", "well", "true", "level", "2"), new Cell("weight", null), new Cell("well", null), new Cell("level", null));
            assertThat(pages.getFirst().split("\u2020", -1)).hasSize(4);
            assertThat(pages.getFirst()).contains("70 \u2020").doesNotContain("FAKE-Doe \u2020");
            assertThat(pages).hasSize(2).last().asString().contains("\u2020 Notes about answers", "Weight 70 \u2013 " + WORDS, "Well \u2612 \u2013 " + WORDS, "Level High \u2013 " + WORDS).doesNotContain("Name");
        }

        @Test
        void shouldSignPlace_whereTheAnswerCannotBeStored() throws Exception {
            var form = sheet("{kind: 'text', value: {item: 'weight'}, x: 50, y: 700}, {kind: 'mark', when: {item: 'well'}, x: 50, y: 600}, {kind: 'text', value: {item: 'name'}, x: 50, y: 500}");
            byte[] pdf = print(form, Map.of());
            assertThat(PrintedPdf.pages(pdf)).hasSize(1).first().asString().doesNotContain("\u2020");
            var pages = pages(form, Map.of(), new Cell("weight", null), new Cell("well", null), new Cell("note", null));
            assertThat(pages.getFirst().split("\u2020", -1)).hasSize(3);
            assertThat(pages).hasSize(2).last().asString().contains("Weight " + WORDS, "Well " + WORDS, "Note " + WORDS);
        }

        @Test
        void shouldSayRemark_inADocumentAndInAList() throws Exception {
            var body = report("sheets: [{id: 'a', body: [{kind: 'field', item: 'weight'}, ' kg, ', {kind: 'field', item: 'name'}, ', ', {kind: 'field', item: 'note'}]}]");
            var pages = pages(body, Map.of("weight", "70", "name", "FAKE-Doe"), new Cell("name", null), new Cell("note", null));
            assertThat(pages).hasSize(1);
            assertThat(pages.getFirst().replaceAll("\\s+", " ")).contains("FAKE-Doe (" + WORDS + ")").containsOnlyOnce("70").doesNotContain("70 (");
            assertThat(pages(report("sheets: [{id: 'a'}]"), Map.of("weight", "70"), new Cell("weight", null), new Cell("level", null))).hasSize(1).first().asString()
                    .contains("Weight 70 (" + WORDS + ")", "Level (" + WORDS + ")");
            assertThat(pages(report("sheets: [{id: 'a', marks: []}]"), Map.of("weight", "70"), new Cell("weight", null)).getLast()).contains("Weight 70 (" + WORDS + ")").doesNotContain("Notes about");
        }

        /** A site without the table of the medicines has not recorded "no medicines". */
        @Test
        void shouldSayRemark_ofAQuestionInEveryRow() throws Exception {
            var cell = new Cell("dose", null);
            var marks = "sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'rows', from: {rows: 'drugs'}, step: -20, marks: [{kind: 'text', value: {item: 'drug'}, x: 50, y: 700}, {kind: 'text', value: {item: 'dose'}, x: 200, y: 700}]}]}]";
            var none = pages(report(marks), Map.of(), cell);
            assertThat(none.getFirst()).contains("\u2020");
            assertThat(none).hasSize(2).last().asString().contains("\u2020 Notes about answers").containsOnlyOnce("Dose " + WORDS);
            var some = pages(report(marks), Map.of("drugs", List.of(Map.of("drug", "FAKE-A"), Map.of("drug", "FAKE-B"))), cell);
            assertThat(some.getFirst().split("\u2020", -1)).as("a sign in both rows").hasSize(3);
            assertThat(some).hasSize(2).last().asString().containsOnlyOnce("Dose " + WORDS);

            String body = "sheets: [{id: 'a', body: [{kind: 'element', tag: 'table', items: [{kind: 'element', tag: 'tbody', items: [{kind: 'repeat', group: 'drugs', items: [{kind: 'element', tag: 'tr', items: "
                    + "[{kind: 'element', tag: 'td', items: [{kind: 'field', item: 'drug'}]}, {kind: 'element', tag: 'td', items: [{kind: 'field', item: 'dose'}]}]}]}]}]}]}]";
            assertThat(pages(report(body), Map.of(), cell)).hasSize(1).first().asString().containsOnlyOnce("Dose (" + WORDS + ")");
            assertThat(pages(report(body), Map.of("drugs", List.of(Map.of("drug", "FAKE-A"))), cell)).hasSize(1).first().asString().containsOnlyOnce("(" + WORDS + ")");
            assertThat(pages(report("sheets: [{id: 'a'}]"), Map.of(), cell)).hasSize(1).first().asString().containsOnlyOnce("Dose (" + WORDS + ")").doesNotContain("No rows");
            assertThat(pages(report("sheets: [{id: 'a'}]"), Map.of("drugs", List.of(Map.of("drug", "FAKE-A"))), cell)).hasSize(1).first().asString().contains("(" + WORDS + ")");
        }

        /** The earlier program let a record keep both. Each one is marked, and the paper says that they contradict each other. */
        @Test
        void shouldPrintBothMarks_ofAChoiceThatExcludesOne() throws Exception {
            String choices = "{format: 1, choices: [{members: ['well', 'smokes']}, {members: ['well', 'spare'], mirror: true}], reports: {r: {title: 'FAKE report', sheets: [{id: 'a', %s}]}}}";
            String questions = "{well: {type: 'boolean', text: 'Yes box'}, smokes: {type: 'boolean', text: 'No box'}, spare: {type: 'boolean', text: 'Copy'}}";
            var marks = new ReportFixture(questions, choices.formatted("size: [600, 800], marks: [{kind: 'mark', when: {item: 'well'}, x: 50, y: 700}, {kind: 'mark', when: {item: 'smokes'}, x: 90, y: 700}, {kind: 'mark', when: {item: 'spare'}, x: 50, y: 600}]"), Map.of(), folder);
            byte[] both = print(marks, Map.of("well", "true", "smokes", "true", "spare", "true"));
            assertThat(PrintedPdf.pages(both).getFirst().split("\u2020", -1)).as("a sign at both marks and not at the copy").hasSize(3);
            assertThat(PrintedPdf.pages(both)).hasSize(2).last().asString().contains("Yes box \u2612 \u2013 Contradicts: No box. Printed as recorded.", "No box \u2612 \u2013 Contradicts: Yes box. Printed as recorded.")
                    .doesNotContain("Copy", "itself does not show");
            for (var one : List.of(Map.<String, Object>of("well", "true", "smokes", "false", "spare", "true"), Map.<String, Object>of("smokes", "true"), Map.<String, Object>of())) {
                assertThat(PrintedPdf.pages(print(marks, one))).hasSize(1).first().asString().doesNotContain("\u2020");
            }
            var body = new ReportFixture(questions, choices.formatted("body: [{kind: 'field', item: 'well'}, ' yes, ', {kind: 'field', item: 'smokes'}, ' no']"), Map.of(), folder);
            assertThat(PrintedPdf.pages(print(body, Map.of("well", "true", "smokes", "true")))).singleElement().asString()
                    .contains("\u2612 (Contradicts: No box. Printed as recorded.) yes", "\u2612 (Contradicts: Yes box. Printed as recorded.) no");
        }

        /** The two marks have to stand in the same row. */
        @Test
        void shouldNameTheRow_whoseMarksExcludeEachOther() throws Exception {
            String questions = "{taken: {type: 'boolean', text: 'Taken', group: 'drugs'}, stopped: {type: 'boolean', text: 'Stopped', group: 'drugs'}}";
            var form = new ReportFixture(questions, "{format: 1, choices: [{members: ['taken', 'stopped']}], reports: {r: {title: 'FAKE report', sheets: [{id: 'a', size: [600, 800], marks: ["
                    + "{kind: 'rows', from: {rows: 'drugs'}, step: -20, marks: [{kind: 'mark', when: {item: 'taken'}, x: 50, y: 700}, {kind: 'mark', when: {item: 'stopped'}, x: 90, y: 700}]}]}]}}}",
                    Map.of(), folder);
            byte[] pdf = print(form, Map.of("drugs", List.of(Map.of("taken", "true"), Map.of("taken", "true", "stopped", "true"), Map.of("stopped", "true"))));
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString()
                    .contains("Taken (row 2) \u2612 \u2013 Contradicts: Stopped. Printed as recorded.", "Stopped (row 2) \u2612 \u2013 Contradicts: Taken. Printed as recorded.")
                    .doesNotContain("row 1", "row 3");
        }

        @Test
        void shouldSignOnlyTheRow_thatIsMeant() throws Exception {
            var form = sheet("{kind: 'rows', from: {rows: 'drugs'}, step: -20, marks: [{kind: 'text', value: {item: 'dose'}, x: 50, y: 700}]}");
            var pages = pages(form, Map.of("drugs", List.of(Map.of("dose", "5"), Map.of("dose", "6"))), new Cell("dose", "k1"));
            assertThat(pages.getFirst()).contains("6 \u2020").doesNotContain("5 \u2020");
            assertThat(pages).last().asString().contains("Dose (row 2) 6 \u2013 " + WORDS);
        }
    }

    @Nested
    class Sheets {
        private ReportFixture two() {
            return report("""
                    shows: 'current', sheets: [{id: 'a', marks: [{kind: 'text', value: {item: 'name'}, x: 50, y: 700}]},
                    {id: 'b', when: {item: 'well'}, marks: [{kind: 'text', value: {item: 'note'}, x: 50, y: 700}, {kind: 'mark', when: {item: 'well'}, x: 50, y: 600}]}],
                    selections: {front: {label: 'Front', sheets: ['a']}, back: {label: 'Back', sheets: ['b']}, never: {label: 'Never', sheets: ['a'], when: {item: 'smokes'}}}""");
        }

        @Test
        void shouldPrintOnlyTheSelection_withoutListingTheOtherSheet() throws Exception {
            byte[] pdf = renderer.render(two().request("r", "front", Map.of("name", "FAKE-Doe", "note", "FAKE note", "well", "true", "weight", "70")));
            // The weight has no place on any sheet, so every print names it.
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString().contains("Weight 70").doesNotContain("FAKE note");
        }

        /** A value that the chosen page names but could not draw was dropped, because another page names the question as well. */
        @Test
        void shouldListAnswer_thatTheChosenSheetCouldNotDraw() throws Exception {
            var form = report("""
                    sheets: [{id: 'a', marks: [{kind: 'text', value: {item: 'seen'}, x: 50, y: 700}, {kind: 'text', value: {item: 'weight'}, x: 50, y: 600}]},
                     {id: 'b', marks: [{kind: 'text', value: {item: 'seen'}, x: 50, y: 700}, {kind: 'text', value: {item: 'weight'}, x: 50, y: 600}, {kind: 'text', value: {item: 'note'}, x: 50, y: 500}]}],
                    selections: {one: {label: 'One', sheets: ['a']}, two: {label: 'Two', sheets: ['b']}}""");
            form.remarks.put(new Cell("weight", null), "FAKE not recalculated");
            var answers = Map.<String, Object>of("seen", "raw:1/5/2021", "weight", "70", "note", "FAKE remark");
            for (String selection : List.of("one", "two")) {
                var pages = PrintedPdf.pages(renderer.render(form.request("r", selection, answers)));
                assertThat(pages).as(selection).hasSize(2);
                assertThat(pages.getFirst()).contains("70 \u2020").doesNotContain("1/5/2021");
                assertThat(pages.getLast()).contains("Seen on 1/5/2021", "Weight 70 \u2013 FAKE not recalculated").doesNotContain("FAKE remark");
            }
        }

        /** The label was finished with the size of the page behind it, so half of its warning and its number were cut off. */
        @Test
        void shouldFinishEveryPage_withItsOwnSize() throws Exception {
            var form = report("shows: 'current', sheets: [{id: 'a', size: [288, 432], marks: [{kind: 'text', value: {item: 'name'}, x: 50, y: 300}]}]");
            byte[] pdf = renderer.render(form.request("r", null, Map.of("name", "FAKE-Doe", "weight", "70"), List.of(), true, "en"));
            assertThat(PrintedPdf.pages(pdf)).hasSize(2);
            assertThat(PrintedPdf.runs(pdf)).filteredOn(run -> run.page() == 1).isNotEmpty().allSatisfy(run -> {
                assertThat(run.x()).isBetween(0f, 288f);
                assertThat(run.y()).isBetween(0f, 432f);
            });
            assertThat(PrintedPdf.runs(pdf)).filteredOn(run -> run.page() == 1 && run.text().contains("Page 1 of 2")).singleElement().satisfies(run -> assertThat(run.x() + run.width()).isLessThan(288f));
            // The words for unsaved answers begin left of the middle at both edges.
            assertThat(PrintedPdf.runs(pdf)).filteredOn(run -> run.page() == 1 && run.text().startsWith("U")).isNotEmpty().first().satisfies(run -> {
                assertThat(run.x()).isLessThan(144f);
                assertThat(run.y()).isLessThan(216f);
            });
        }

        /** The clinician chooses any pages. What stands on another page is not printed anywhere. */
        @Test
        void shouldPrintEveryChosenSheet_inTheOrderOfTheForm() throws Exception {
            var form = report("""
                    sheets: [{id: 'a', marks: [{kind: 'text', value: {item: 'name'}, x: 50, y: 700}]}, {id: 'b', marks: [{kind: 'text', value: {item: 'note'}, x: 50, y: 700}]},
                    {id: 'c', marks: [{kind: 'text', value: {item: 'weight'}, x: 50, y: 700}]}],
                    selections: {one: {label: 'One', sheets: ['a']}, two: {label: 'Two', sheets: ['b']}, three: {label: 'Three', sheets: ['c']}, never: {label: 'Never', sheets: ['a'], when: {item: 'smokes'}}}""");
            var answers = Map.<String, Object>of("name", "FAKE-Doe", "note", "FAKE note", "weight", "70");
            var pages = PrintedPdf.pages(renderer.render(form.request("r", "three,one", answers)));
            assertThat(pages).hasSize(2).noneMatch(page -> page.contains("FAKE note"));
            assertThat(pages.getFirst()).contains("FAKE-Doe");
            assertThat(pages.getLast()).contains("70");
            assertThatThrownBy(() -> renderer.render(form.request("r", "one,unknown", answers))).isInstanceOf(IllegalArgumentException.class);
            var usual = report("defaultSelection: 'two', sheets: [{id: 'a', marks: [{kind: 'text', value: {item: 'name'}, x: 50, y: 700}]}, {id: 'b', marks: [{kind: 'text', value: {item: 'note'}, x: 50, y: 700}]}], selections: {two: {label: 'Two', sheets: ['b']}}");
            assertThat(PrintedPdf.pages(renderer.render(usual.request("r", null, Map.of("name", "FAKE-Doe", "note", "FAKE note"))))).singleElement().asString().contains("FAKE note").doesNotContain("FAKE-Doe");
            assertThatThrownBy(() -> renderer.render(form.request("r", "two,never", answers))).isInstanceOf(ReportRefused.class);
        }

        @Test
        void shouldListAnswers_ofASheetWhoseConditionFails() throws Exception {
            assertThat(PrintedPdf.pages(print(two(), Map.of("name", "FAKE-Doe", "note", "FAKE note")))).hasSize(2).last().asString().contains("Note FAKE note");
        }

        @Test
        void shouldRefuse_whenNoSheetApplies() {
            assertThatThrownBy(() -> renderer.render(two().request("r", "back", Map.of()))).isInstanceOf(ReportRefused.class);
            assertThatThrownBy(() -> renderer.render(two().request("r", "never", Map.of()))).isInstanceOf(ReportRefused.class);
            assertThatThrownBy(() -> renderer.render(two().request("r", "unknown", Map.of()))).isInstanceOf(IllegalArgumentException.class);
        }

        private byte[] unsaved(String body, Map<String, Object> answers) throws ReportRefused {
            return renderer.render(report("shows: 'current', " + body).request("r", null, answers, List.of(), true, "en"));
        }

        /** Distances from the upper edge at which the bold words stand. */
        private static List<Float> warnings(byte[] pdf, int page) {
            return PrintedPdf.boldWords(pdf).stream().filter(word -> word.page() == page && word.text().equals("UNSAVED")).map(Run::y).sorted().toList();
        }

        /** Never across the form: it can be an official sheet, and a fax turns pale grey into dots over the answers. */
        @Test
        void shouldSayAtBothEdgesOfEveryPage_thatAnswersAreNotSaved() throws Exception {
            statement = "FAKE Clinic: CONFIDENTIAL";
            byte[] pdf = unsaved("sheets: [{id: 'a', size: [600, 792], marks: []}, {id: 'b'}, {id: 'c', body: [{kind: 'element', tag: 'p', items: ['" + "FAKE ".repeat(3000) + "']}]}]",
                    Map.of("name", "FAKE-Doe", "note", "FAKE ".repeat(9000)));
            var pages = PrintedPdf.pages(pdf);
            assertThat(pages).hasSizeGreaterThan(6);
            for (int i = 0; i < pages.size(); i++) {
                assertThat(warnings(pdf, i + 1)).as("page %s", i + 1).satisfiesExactly(top -> assertThat(top).isBetween(12f, 36f), foot -> assertThat(foot).isBetween(744f, 790f));
                assertThat(pages.get(i)).contains("UNSAVED ANSWERS \u00b7 ", "Page " + (i + 1) + " of " + pages.size());
            }
        }

        /** An empty box is a place to write. */
        @ParameterizedTest
        @ValueSource(strings = {
                "{kind: 'box', x: 0, y: 740, width: 600, height: 60, fill: '#cccccc'}",
                "{kind: 'text', value: {item: 'name'}, x: 0, y: 740, width: 600, height: 60, anchor: 'bottom'}",
                "{kind: 'text', value: {item: 'name'}, x: 600, y: 800, width: 600, height: 60, anchor: 'top', align: 'right'}"})
        void shouldSayItAtTheFootOnly_whereTheUpperMarginIsUsed(String mark) throws Exception {
            assertThat(warnings(unsaved("sheets: [{id: 'a', size: [600, 800], marks: [" + mark + "]}]", Map.of()), 1)).singleElement(as(FLOAT)).isGreaterThan(752);
        }

        @Test
        void shouldSayItBesideABox_atTheUpperEdge() throws Exception {
            byte[] pdf = unsaved("sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'text', value: {item: 'name'}, x: 200, y: 740, width: 390, height: 60, anchor: 'bottom'}]}]", Map.of());
            assertThat(warnings(pdf, 1)).hasSize(2);
            assertThat(PrintedPdf.boldWords(pdf)).filteredOn(word -> word.y() < 48).hasSize(2).allSatisfy(word -> assertThat(word.x() + word.width()).isLessThan(199));
        }

        /** A form without room at its foot can have the line with the number at the top. Both stood over each other there. */
        @ParameterizedTest
        @CsvSource({"0, 2", "260, 1"})
        void shouldSayItBesideTheNumber_whereThePackageHasThatAtTheTop(int box, int times) throws Exception {
            String mark = box == 0 ? "" : "{kind: 'text', value: {item: 'name'}, x: 0, y: 740, width: " + box + ", height: 60, anchor: 'bottom'}";
            byte[] pdf = unsaved("sheets: [{id: 'a', size: [600, 800], foot: {x: 590, y: 790, align: 'right'}, marks: [" + mark + "]}]", Map.of());
            assertThat(warnings(pdf, 1)).hasSize(times).allSatisfy(top -> assertThat(top).isLessThan(48));
            var words = PrintedPdf.boldWords(pdf);
            for (Run one : words) {
                assertThat(words).filteredOn(other -> other != one).noneSatisfy(other -> {
                    assertThat(other.x()).isLessThan(one.x() + one.width());
                    assertThat(one.x()).isLessThan(other.x() + other.width());
                    assertThat(Math.abs(other.y() - one.y())).isLessThan(5);
                });
            }
        }

        /** Many printers leave the edge of the paper white. */
        @ParameterizedTest
        @CsvSource({"14, 5", "17, 8", "25, 12"})
        void shouldSayItInSmallerLetters_beforeItComesNearerToTheEdge(int free, int distance) throws Exception {
            byte[] pdf = unsaved("sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'box', x: 0, y: 700, width: 600, height: " + (100 - free) + ", fill: '#cccccc'}]}]", Map.of());
            var words = PrintedPdf.boldWords(pdf).stream().filter(word -> word.y() < 48).toList();
            assertThat(words).hasSize(2).allSatisfy(word -> assertThat(word.y() - .76f * word.size()).isBetween(distance - 1f, (float) free));
        }

        /** A paper without these words would be taken for the record. */
        @Test
        void shouldSayItAtTheEdge_whenTheSheetHasNoRoomAtAll() throws Exception {
            assertThat(warnings(unsaved("sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'box', x: 0, y: 0, width: 600, height: 800, colour: '#cccccc'}]}]", Map.of()), 1)).singleElement(as(FLOAT)).isLessThan(9);
        }

        private static final String TWO = """
                {id: 'a', marks: [{kind: 'text', value: {item: 'name'}, x: 50, y: 700}]}, {id: 'b', marks: [{kind: 'text', value: {item: 'note'}, x: 50, y: 700}]}],
                selections: {one: {label: 'One', sheets: ['a']}, two: {label: 'Two', sheets: ['b']}}""";

        private List<String> marked(ReportFixture form, String selection, Set<String> unsaved, Set<String> suggested) throws ReportRefused {
            for (String item : suggested) form.remarks.put(new Cell(item, null), "FAKE suggested");
            ReportRequest all = form.request("r", selection, Map.of("name", "FAKE-Doe", "note", "FAKE note", "drugs", List.of(Map.of("drug", "FAKE drug"))));
            return PrintedPdf.pages(renderer.render(new ReportRequest(all.plan(), "r", selection, all.answers(), all.context(), List.of(), Map.of(), all.remarks(), unsaved, suggested, "en")));
        }

        /** A suggestion that waits on another page says nothing about this paper. */
        @Test
        void shouldMarkThePaper_onlyWhenSomethingOnItIsNotSaved() throws Exception {
            String current = "shows: 'current', unplaced: [{item: 'weight', print: 'omit'}, {item: 'drug', print: 'omit', when: {item: 'well'}}], sheets: [" + TWO;
            assertThat(marked(report(current), "one", Set.of("note"), Set.of())).as("on the other sheet").first().asString().doesNotContain("UNSAVED");
            assertThat(marked(report(current), "one", Set.of("weight"), Set.of())).as("left out by the package").first().asString().doesNotContain("UNSAVED");
            assertThat(marked(report(current), "one", Set.of("note"), Set.of("note"))).as("suggested on the other sheet").first().asString().doesNotContain("UNSAVED");
            assertThat(marked(report(current), "one", Set.of("name"), Set.of("name"))).as("suggested on this sheet").noneMatch(page -> page.contains("UNSAVED"))
                    .last().asString().contains("FAKE-Doe \u2013 FAKE suggested");
            assertThat(marked(report(current), "one", Set.of("name"), Set.of())).as("on this sheet").allMatch(page -> page.contains("UNSAVED ANSWERS"));
            assertThat(marked(report(current), "one", Set.of("seen"), Set.of())).as("without a place").allMatch(page -> page.contains("UNSAVED ANSWERS"));
            assertThat(marked(report(current), "one", Set.of("drug"), Set.of())).as("left out only under a condition").allMatch(page -> page.contains("UNSAVED ANSWERS"));
        }

        /** The clinician cannot see behind a number which answers it was made of. */
        @ParameterizedTest
        @ValueSource(strings = {
                "{id: 'a', marks: [{kind: 'text', value: {countRows: [{rows: 'drugs'}]}, x: 50, y: 700}]}",
                "{id: 'a', body: [{kind: 'element', tag: 'p', when: {gt: [{countRows: [{rows: 'drugs'}]}, 0]}, items: ['FAKE']}]}"})
        void shouldMarkThePaper_whenAValueIsMadeOfAnUnsavedAnswer(String sheet) throws Exception {
            String report = "shows: 'current', sheets: [" + sheet + ", {id: 'b', marks: [{kind: 'rows', from: {rows: 'drugs'}, step: -20, marks: [{kind: 'text', value: {item: 'drug'}, x: 50, y: 700}]}]}],"
                    + " selections: {one: {label: 'One', sheets: ['a']}, two: {label: 'Two', sheets: ['b']}}";
            assertThat(marked(report(report), "one", Set.of("drug"), Set.of())).allMatch(page -> page.contains("UNSAVED ANSWERS"));
            assertThat(marked(report(report), "one", Set.of("note"), Set.of("note"))).as("another answer").noneMatch(page -> page.contains("UNSAVED"));
        }

        /** A point of a chart has no name. The other sheet, which names its answer, is not on this paper. */
        @ParameterizedTest
        @ValueSource(strings = {"size: [600, 800], marks: [{kind: 'plot', plot: 'p'}]", "body: [{kind: 'element', tag: 'p', items: ['FAKE']}, {kind: 'plot', plot: 'p'}]"})
        void shouldMarkThePaper_whenAChartDrawsAnUnsavedAnswer(String chart) throws Exception {
            String report = """
                    {reports: {r: {title: 'FAKE report', SHOWS sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'text', value: {item: 'weight'}, x: 50, y: 700}, {kind: 'text', value: {item: 'rate'}, x: 50, y: 600}]},
                      {id: 'b', CHART}, {id: 'c', size: [600, 800], marks: [{kind: 'plot', plot: 'other'}]}],
                      selections: {one: {label: 'One', sheets: ['a']}, two: {label: 'Two', sheets: ['b']}, three: {label: 'Three', sheets: ['c']}}}},
                     plots: {p: {x: {min: 0, max: 10, from: 100, to: 500}, y: {min: 0, max: 50, from: 400, to: 200}, series: [{points: [{x: 5, y: {item: 'weight'}}]}]},
                             other: {x: {min: 0, max: 10, from: 100, to: 500}, y: {min: 0, max: 50, from: 400, to: 200}, series: [{points: [{x: 5, y: {item: 'rate'}}]}]}}}""".replace("CHART", chart);
            var current = new ReportFixture(QUESTIONS, report.replace("SHOWS", "shows: 'current',"), Map.of(), folder);

            assertThat(charted(current, "two", "weight")).as("drawn as a point").hasSize(chart.startsWith("body") ? 2 : 1).allMatch(page -> page.contains("UNSAVED ANSWERS")).noneMatch(page -> page.contains("23.5"));
            assertThat(charted(current, "one", "weight")).as("named").allMatch(page -> page.contains("UNSAVED ANSWERS"));
            assertThat(charted(current, "three", "weight")).as("on neither").noneMatch(page -> page.contains("UNSAVED"));
            assertThat(charted(current, "two", "rate")).as("in the chart of another sheet").noneMatch(page -> page.contains("UNSAVED"));

            var saved = new ReportFixture(QUESTIONS, report.replace("SHOWS", ""), Map.of(), folder);
            assertThatThrownBy(() -> charted(saved, "two", "weight")).isInstanceOf(ReportRefused.class).hasMessageContaining("Save the form first");
            assertThat(charted(saved, "three", "weight")).hasSize(1);
        }

        private List<String> charted(ReportFixture form, String selection, String unsaved) throws ReportRefused {
            ReportRequest all = form.request("r", selection, Map.of("weight", "23.5", "rate", "7.5"));
            return PrintedPdf.pages(renderer.render(new ReportRequest(all.plan(), "r", selection, all.answers(), all.context(), List.of(), Map.of(), Map.of(), Set.of(unsaved), Set.of(), "en")));
        }

        /** A report of saved records has no place for a suggestion, but one on another sheet does not prevent it. */
        @Test
        void shouldPrintSavedRecords_whileASuggestionWaitsElsewhere() throws Exception {
            assertThat(marked(report("sheets: [" + TWO), "one", Set.of("note"), Set.of("note"))).first().asString().contains("FAKE-Doe").doesNotContain("UNSAVED");
            assertThatThrownBy(() -> marked(report("sheets: [" + TWO), "two", Set.of("note"), Set.of("note"))).isInstanceOf(ReportRefused.class).hasMessageContaining("Save the form first");
        }

        @Test
        void shouldRefuseUnsavedAnswers_whenOnlySavedOnesArePrinted() {
            assertThatThrownBy(() -> renderer.render(sheet("").request("r", null, Map.of(), List.of(), true, "en"))).isInstanceOf(ReportRefused.class).hasMessageContaining("Save the form first");
        }

        @Test
        void shouldRefuseForCheck_andNameItsQuestions() {
            var form = report("checks: [{refuseWhen: {gt: [{item: 'weight'}, 100]}, message: 'FAKE limit'}], sheets: [{id: 'a'}]");
            var refused = catchThrowableOfType(ReportRefused.class, () -> print(form, Map.of("weight", "100.1")));
            assertThat(refused).hasMessage("FAKE limit");
            assertThat(refused.items()).containsExactly("weight");
        }

        @Test
        void shouldPrint_whenCheckIsMissingItsValue() throws Exception {
            var form = report("checks: [{refuseWhen: {gt: [{item: 'weight'}, 100]}, message: 'FAKE limit'}], sheets: [{id: 'a'}]");
            assertThat(print(form, Map.of())).startsWith("%PDF".getBytes());
            assertThat(print(form, Map.of("weight", "100"))).startsWith("%PDF".getBytes());
        }

        @Test
        void shouldMarkSample_whenThePackageIsASample() throws Exception {
            assertThat(PrintedPdf.pages(print(report("sampleMark: true, sheets: [{id: 'a', marks: []}]"), Map.of())).getFirst()).contains("SAMPLE");
        }

        @Test
        void shouldSpeakTheLanguage_ofTheForm() throws Exception {
            var form = new ReportFixture(QUESTIONS, "{format: 1, reports: {r: {title: {text: 'title'}, sheets: [{id: 'a', marks: [{kind: 'caption', text: {text: 'hello', with: {who: {item: 'name'}}}, x: 50, y: 700}]}]}}}",
                    Map.of(), folder, Map.of("en", Map.of("title", "Report", "hello", "Hello {who}"), "fr", Map.of("hello", "Bonjour {who}\u00a0!")));
            List<String> pages = PrintedPdf.pages(renderer.render(form.request("r", null, Map.of("name", "FAKE-Doe", "smokes", "false"), List.of(), false, "fr")));
            assertThat(pages.get(0)).contains("Bonjour FAKE-Doe").contains("Page 1 de 2", "Suite \u00e0 la page 2");
            assertThat(pages.get(1)).contains("Report \u2013 page suppl\u00e9mentaire", "Smokes Non", "Enregistr\u00e9 2026-12-03");
        }
    }

    @Nested
    class Lists {
        @Test
        void shouldListEveryQuestion_withoutMarksOrBody() throws Exception {
            var answers = new LinkedHashMap<String, Object>(Map.of("name", "FAKE-Doe", "level", "2", "well", "false", "weight", "0"));
            answers.put("drugs", List.of(Map.of("drug", "FAKEcillin", "dose", "250"), Map.of("drug", "FAKEprofen")));
            List<String> pages = PrintedPdf.pages(print(report("sheets: [{id: 'a'}]"), answers));
            assertThat(pages).hasSize(1).noneMatch(page -> page.contains("Well"));
            assertThat(pages.getFirst()).contains("FAKE report", "Name FAKE-Doe", "Note", "Weight 0", "Seen on", "Smokes", "Level High", "Boxes that are not ticked are not listed.", "Group drugs", "Drug Dose", "FAKEcillin 250", "FAKEprofen", "Page 1 of 1");
        }

        @Test
        void shouldRunOverPages_withHeadingAndCompleteText() throws Exception {
            String text = IntStream.rangeClosed(1, 400).mapToObj(line -> "FAKE line " + line + ".").reduce((a, b) -> a + "\n" + b).orElseThrow();
            List<String> pages = PrintedPdf.pages(print(report("sheets: [{id: 'a'}]"), Map.of("note", text)));
            assertThat(pages).hasSizeGreaterThan(5).allSatisfy(page -> assertThat(page).contains("FAKE report", "Recorded 2026-12-03"));
            assertThat(String.join("\n", pages).lines().filter(line -> line.contains("FAKE line")).map(line -> line.substring(line.indexOf("FAKE")))).containsExactlyElementsOf(text.lines().toList());
        }

        /** The name in the chart can be another one than the form was saved with. */
        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {"FAKE-ann  fake-DOE|", "FAKE-Roe, FAKE-Ann|Patient: FAKE-Roe, FAKE-Ann "})
        void shouldSayWhoseItIs_onEveryPage(String saved, String added) throws Exception {
            var form = report("continuation: {header: [{label: 'Patient', value: {item: 'name'}}, {label: 'Seen', value: {item: 'seen'}}]}, sheets: [{id: 'a'}]");
            form.facts.putAll(Map.of("patient.fullName", "FAKE-Doe, FAKE-Ann", "patient.hinVersion", "AB", "patient.chartNo", "FAKE-77"));
            var pages = PrintedPdf.pages(print(form, Map.of("name", saved, "note", "FAKE line\n".repeat(150))));
            assertThat(pages).hasSizeGreaterThan(2).allSatisfy(page -> assertThat(page)
                    .containsIgnoringWhitespaces("Chart of FAKE-Doe, FAKE-Ann chart no. FAKE-77 " + Objects.requireNonNullElse(added, "") + "Recorded 2026-12-03"));
        }

        /** Day and month in the wrong order are the usual mistake in a date of birth, and the same digits. */
        @ParameterizedTest
        @CsvSource({"2024-03-04, ''", "2024-04-03, 'Birth: 2024-04-03 '", "2024-03-05, 'Birth: 2024-03-05 '"})
        void shouldNameTheOtherBirthDate_ofTheForm(LocalDate saved, String added) throws Exception {
            var form = report("continuation: {header: [{label: 'Birth', value: {item: 'seen'}}]}, sheets: [{id: 'a'}]");
            form.facts.put("patient.birthDate", LocalDate.of(2024, 3, 4));
            assertThat(PrintedPdf.pages(print(form, Map.of("seen", saved.toString())))).first().asString().containsIgnoringWhitespaces("born 2024-03-04 " + added + "Recorded 2026-12-03");
        }

        @Test
        void shouldRefuse_whenThereAreTooManyPages() {
            String text = "FAKE\n".repeat(40_000);
            assertThatThrownBy(() -> print(report("sheets: [{id: 'a'}]"), Map.of("note", text))).isInstanceOf(ReportRefused.class).hasMessageContaining("300 pages");
        }
    }

    @Nested
    class Reprints {
        @Test
        void shouldGiveTheSameBytes_forTheSameRevision() throws Exception {
            var form = report("""
                    sheets: [{id: 'a', background: {asset: 'assets/a.pdf'}, marks: [{kind: 'text', value: {item: 'name'}, x: 5, y: 50, font: {family: 'serif'}}]},
                    {id: 'b', background: {asset: 'assets/b.pdf'}, marks: [{kind: 'mark', when: {item: 'well'}, x: 5, y: 50}]},
                    {id: 'c', body: [{kind: 'element', tag: 'p', items: ['FAKE ', {kind: 'field', item: 'note'}]}]}, {id: 'd', background: {asset: 'assets/c.png'}, marks: []}]""",
                    Map.of("assets/a.pdf", pdf(0), "assets/b.pdf", pdf(90), "assets/c.png", png(10, 10, Color.RED)));
            Map<String, Object> answers = Map.of("name", "FAKE-Doe \u738b", "well", "true", "note", "FAKE note", "weight", "70");
            byte[] first = print(form, answers);
            assertThat(print(form, answers)).isEqualTo(first);
            assertThat(PrintedPdf.pages(first)).hasSize(5);
        }

        @Test
        void shouldChangeTheFileId_whenAnAnswerDiffers() throws Exception {
            var form = sheet("{kind: 'text', value: {item: 'name'}, x: 5, y: 50}");
            assertThat(print(form, Map.of("name", "FAKE-A"))).isNotEqualTo(print(form, Map.of("name", "FAKE-B")));
        }

        @Test
        void shouldRefuseArt_thatIsNotTheReviewedFile() throws Exception {
            var form = report("sheets: [{id: 'a', background: {asset: 'assets/p.png'}, marks: []}]", Map.of("assets/p.png", png(10, 10, Color.RED)));
            Files.write(form.plan.assets().get("assets/p.png").file(), png(10, 10, Color.BLUE));
            assertThatThrownBy(() -> print(form, Map.of())).isInstanceOf(IllegalStateException.class).hasMessageContaining("assets/p.png");
        }
    }

    @Nested
    class Documents {
        private byte[] body(String nodes, String styles, Map<String, Object> answers) throws ReportRefused {
            return print(report("sheets: [{id: 'a', body: [" + nodes + "], styles: [" + styles + "]}]"), answers);
        }

        @Test
        void shouldPrintAnswersAndMarks_asADocument() throws Exception {
            byte[] pdf = body("""
                    {kind: 'element', tag: 'table', items: [{kind: 'element', tag: 'tr', items: [{kind: 'element', tag: 'td', items: ['Name ', {kind: 'field', item: 'name'}]},
                     {kind: 'element', tag: 'td', items: [{kind: 'field', item: 'well'}, ' Well ', {kind: 'field', item: 'smokes', option: 'yes'}, ' yes ', {kind: 'field', item: 'smokes', option: 'no'}, ' no']}]}]},
                    {kind: 'field', item: 'level'}, {kind: 'field', item: 'note'}, {kind: 'value', value: {concat: ['Total ', {text: {item: 'weight'}}]}},
                    {kind: 'repeat', group: 'drugs', items: [{kind: 'element', tag: 'p', items: [{kind: 'field', item: 'drug'}, ' / ', {kind: 'field', item: 'dose'}]}]},
                    {kind: 'button', command: 'print', label: 'FAKE button'}, {kind: 'button', command: 'print', appearance: 'link', label: 'FAKE wording'}""", "",
                    Map.of("name", "FAKE-Doe", "well", "true", "smokes", "false", "level", "2", "note", "FAKE one\n\nFAKE two", "weight", "70.5",
                            "drugs", List.of(Map.of("drug", "FAKE-A", "dose", "1"), Map.of("drug", "FAKE-B", "dose", "2"))));
            assertThat(PrintedPdf.pages(pdf)).hasSize(1).first().asString().contains("FAKE-Doe", "\u2612", "\u25cb", "\u25c9", "High", "FAKE one", "FAKE two", "Total 70.5", "FAKE-A", "/ 1", "FAKE-B", "/ 2", "FAKE wording", "Page 1 of 1")
                    .doesNotContain("FAKE button");
        }

        private static final String HEAD = "{kind: 'element', tag: 'thead', classes: ['head'], items: [{kind: 'element', tag: 'tr', items: [{kind: 'element', tag: 'th', items: ['Name of the drug']}, {kind: 'element', tag: 'th', items: ['Dose']}]}]}";
        private static final String ENDING = "{kind: 'element', tag: 'tfoot', items: [{kind: 'element', tag: 'tr', items: [{kind: 'element', tag: 'td', items: ['FAKE ending']}, {kind: 'element', tag: 'td', items: [{kind: 'field', item: 'rate'}]}]}]}";
        private static final String ROWS = "{kind: 'element', tag: 'tbody', items: [{kind: 'repeat', group: 'drugs', items: [{kind: 'element', tag: 'tr', items: [{kind: 'element', tag: 'td', items: [{kind: 'field', item: 'drug'}]}, "
                + "{kind: 'element', tag: 'td', items: [{kind: 'field', item: 'dose'}], styleWhen: [{when: {eq: [{item: 'dose'}, 7.5]}, classes: ['gone']}]}]}]}]}";

        /** The renderer repeats head and foot of a table on each page. The answers around a page break were then taken for missing. */
        @ParameterizedTest(name = "{0} rows, {1}")
        @CsvSource({"10, head, 1", "100, head, 2", "100, head and foot, 2", "100, foot in front, 2", "300, head and foot, 0", "100, capitals, 2", "100, table in a table, 2"})
        void shouldPrintEveryRowOnce_whenATableRunsOverAPage(int count, String shape, int expected) throws Exception {
            String inside = switch (shape) {
                case "head and foot" -> HEAD + ", " + ROWS + ", " + ENDING;
                case "foot in front" -> HEAD + ", " + ENDING + ", " + ROWS;
                default -> HEAD + ", " + ROWS;
            };
            String table = "{kind: 'element', tag: 'table', items: [" + inside + "]}";
            if ("table in a table".equals(shape)) {
                table = "{kind: 'element', tag: 'table', items: [{kind: 'element', tag: 'thead', items: [{kind: 'element', tag: 'tr', items: [{kind: 'element', tag: 'th', items: ['Outer head']}]}]}, "
                        + "{kind: 'element', tag: 'tbody', items: [{kind: 'element', tag: 'tr', items: [{kind: 'element', tag: 'td', items: ['Before ', {kind: 'field', item: 'name'}, " + table + "]}]}]}]}";
            }
            var answers = new HashMap<String, Object>(Map.of("name", "FAKE-Doe", "weight", "70", "drugs", IntStream.rangeClosed(1, count).mapToObj(row -> Map.of("drug", "FAKE drug " + row + ".", "dose", String.valueOf(row))).toList()));
            boolean foot = shape.contains("foot");
            if (foot) answers.put("rate", "33");
            if (!shape.startsWith("table")) answers.remove("name");

            var pages = PrintedPdf.pages(body("'Drugs of the patient', " + table + ", {kind: 'element', tag: 'p', items: ['Weight ', {kind: 'field', item: 'weight'}]}", "{select: '.head', set: {'text-transform': '" + ("capitals".equals(shape) ? "uppercase" : "none") + "'}}", answers));

            if (expected > 0) assertThat(pages).hasSize(expected);
            assertThat(pages).allSatisfy(page -> assertThat(page).containsIgnoringCase("Name of the drug").doesNotContain("does not show"));
            if (foot) assertThat(pages).allSatisfy(page -> assertThat(page).containsOnlyOnce("FAKE ending"));
            String all = String.join("\n", pages);
            for (int row = 1; row <= count; row++) assertThat(all).containsOnlyOnce("FAKE drug " + row + ".");
        }

        /** What the head repeats must not hide that an answer is missing. */
        @Test
        void shouldListTheMissingAnswer_ofATableOverTwoPages() throws Exception {
            var rows = IntStream.rangeClosed(1, 100).mapToObj(row -> Map.of("drug", "FAKE drug " + row + ".", "dose", row == 80 ? "7.5" : String.valueOf(row))).toList();
            var pages = PrintedPdf.pages(body("{kind: 'element', tag: 'table', items: [" + HEAD + ", " + ROWS + "]}", "{select: '.gone span, .gone', set: {display: 'none'}}", Map.of("drugs", rows)));
            assertThat(pages).hasSize(3).last().asString().contains("does not show", "Dose (row 80) 7.5").doesNotContain("Dose (row 79)", "Dose (row 81)", "Drug");
        }

        /** Half of an entry on the next page could be read as an entry of its own. */
        @Test
        void shouldKeepTheLinesOfARow_onOnePage() throws Exception {
            var rows = IntStream.rangeClosed(1, 30).mapToObj(row -> Map.of("drug", "FAKE drug " + row + ".\nin the morning\nand at noon\nend " + row + ".", "dose", String.valueOf(row))).toList();
            var pages = PrintedPdf.pages(body("{kind: 'element', tag: 'table', items: [" + HEAD + ", " + ROWS + "]}", "", Map.of("drugs", rows)));
            assertThat(pages).hasSizeGreaterThan(1);
            for (int row = 1; row <= 30; row++) {
                String first = "drug " + row + ".";
                String last = "end " + row + ".";
                assertThat(pages).filteredOn(page -> page.contains(first)).singleElement().asString().contains(last);
            }
        }

        /** With the circle at the end of a line, the word "No" below it is read with the next circle. */
        @ParameterizedTest
        @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "behind | {kind: 'field', item: 'smokes'}",
            "behind | {kind: 'field', item: 'smokes', option: 'yes'}, ' Yes ', {kind: 'field', item: 'smokes', option: 'no'}, ' No, never at all'",
            "behind | {kind: 'field', item: 'level'}, {kind: 'field', item: 'well'}, ' Well'",
            "in front | 'Yes ', {kind: 'field', item: 'smokes', option: 'yes'}, ' No, never at all ', {kind: 'field', item: 'smokes', option: 'no'}",
            "in front | {kind: 'element', tag: 'label', items: ['He is well ', {kind: 'field', item: 'well'}]}, {kind: 'element', tag: 'label', items: [' and smokes ', {kind: 'field', item: 'smokes', option: 'yes'}]}",
        })
        void shouldKeepTheCircle_besideItsWord(String words, String nodes) throws Exception {
            var form = new ReportFixture(QUESTIONS.replace("text: 'Level',", "text: 'Level', control: 'radio',"), "{reports: {r: {title: 'FAKE report', sheets: [{id: 'a', body: [" + IntStream.rangeClosed(20, 60)
                    .mapToObj(width -> "{kind: 'element', tag: 'div', style: {width: '" + 3 * width + "pt'}, items: ['Pain when walking? ', " + nodes + "]}").collect(Collectors.joining(", ")) + "]}]}}}", Map.of(), folder);
            var answers = new HashMap<String, Object>(Map.of("smokes", "true", "well", "true", "level", "1"));
            answers.keySet().removeIf(question -> !nodes.contains("'" + question + "'"));
            var lines = PrintedPdf.pages(print(form, answers)).stream().flatMap(String::lines).map(String::strip).toList();
            assertThat(lines).filteredOn(line -> line.contains("\u25c9") || line.contains("\u2612")).hasSizeGreaterThanOrEqualTo(41);
            assertThat(lines).noneMatch(line -> line.matches("behind".equals(words) ? ".*[\u25c9\u25cb\u2612\u2610]" : "[\u25c9\u25cb\u2612\u2610].*")).noneMatch(line -> line.contains("does not show"));
        }

        /** The numbers of a list are drawn before its text. */
        @ParameterizedTest
        @CsvSource({"ol, '', 1", "ul, '', 1", "ol, '', 60", "ol, 'start: 98,', 60", "ol, 'type: ''a'',', 60", "ol, 'type: ''I'', start: 3,', 15"})
        void shouldCountAnswers_ofAList(String tag, String numbers, int count) throws Exception {
            var rows = IntStream.rangeClosed(1, count).mapToObj(row -> Map.of("drug", "FAKE drug " + row, "dose", String.valueOf(row))).toList();
            var pages = PrintedPdf.pages(body("{kind: 'element', tag: '" + tag + "', attributes: {" + numbers + " lang: 'en'}, items: [{kind: 'repeat', group: 'drugs', items: [{kind: 'element', tag: 'li', items: [{kind: 'field', item: 'drug'}]}, {kind: 'element', tag: 'li', items: [{kind: 'field', item: 'dose'}]}]}]}",
                    "", Map.of("drugs", rows)));
            assertThat(pages).noneMatch(page -> page.contains("does not show")).hasSize(count < 60 ? 1 : 2);
            if (!numbers.isEmpty()) assertThat(pages.getFirst()).contains(numbers.contains("a") && !numbers.contains("start") ? "ab." : numbers.contains("I") ? "XVIII." : "150.");
        }

        /** Usual answers with a sign for which there is no letter: it was replaced without a word, and the whole answer came again on a second page. */
        @ParameterizedTest
        @ValueSource(strings = {"sheets: [{id: 'a', body: ['Note ', {kind: 'field', item: 'note'}, {kind: 'value', value: {item: 'name'}}]}]", "sheets: [{id: 'a'}]",
            "sheets: [{id: 'a', marks: [{kind: 'text', value: {item: 'note'}, x: 50, y: 700, width: 300, height: 90}, {kind: 'text', value: {item: 'name'}, x: 50, y: 500, width: 300}]}]"})
        void shouldExplainTheSign_forACharacterWithoutALetter(String sheets) throws Exception {
            String explained = "\ufffd stands for a character that cannot be printed";
            assertThat(PrintedPdf.pages(print(report(sheets), Map.of("note", "FAKE one\nfoot \ud83e\uddb6 sore", "name", "FAKE\u200d-Doe")))).singleElement().asString().contains("foot \ufffd sore").containsOnlyOnce(explained);
            assertThat(PrintedPdf.pages(print(report(sheets), Map.of("note", "FAKE one\nfoot sore", "name", "FAKE-Doe \u738b \u2764\ufe0f")))).singleElement().asString().doesNotContain(explained);
        }

        /** The renderer looks for files in this directory, so nobody else may put one there. */
        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        void shouldGiveRenderer_aDirectoryOfItsOwn(boolean used) throws Exception {
            HtmlPdfRenderService real = HtmlPdfTestServices.newService();
            var directory = new AtomicReference<Path>();
            var rights = new AtomicReference<String>();
            HtmlPdfRenderService watched = mock(HtmlPdfRenderService.class, delegatesTo(real));
            doAnswer(call -> {
                HtmlPdfRenderRequest request = call.getArgument(0);
                directory.set(request.baseDirectory());
                rights.set(PosixFilePermissions.toString(Files.getPosixFilePermissions(request.baseDirectory())));
                if (used) Files.createFile(request.baseDirectory().resolve("FAKE"));
                return real.render(request);
            }).when(watched).render(any());
            var form = report("sheets: [{id: 'a', body: [{kind: 'field', item: 'name'}]}]");
            try (var log = LogCapture.forLogger(DocumentSheet.class)) {
                byte[] pdf = new PdfReportRenderer(watched, () -> null, Clock.systemUTC()).render(form.request("r", null, Map.of("name", "FAKE-Doe")));
                assertThat(PrintedPdf.pages(pdf)).singleElement().asString().contains("FAKE-Doe");
                assertThat(rights.get()).isEqualTo("rwx------");
                assertThat(Files.exists(directory.get())).isEqualTo(used);
                assertThat(log.messages()).hasSize(used ? 1 : 0).noneMatch(message -> message.contains(directory.get().toString()));
            } finally {
                Files.deleteIfExists(directory.get().resolve("FAKE"));
                Files.deleteIfExists(directory.get());
            }
        }

        /** The paper of an older version can have boxes that the page on the screen no longer asks for. */
        @Test
        void shouldPrintHiddenQuestion_thatASheetNames() throws Exception {
            var form = new ReportFixture("{older: {type: 'boolean', text: 'Older tick', control: 'hidden', source: {default: false}}, told: {type: 'text', text: 'Older words', control: 'hidden'}}",
                    "{reports: {r: {title: 'FAKE report', sheets: [{id: 'a', body: [{kind: 'field', item: 'older'}, ' Box, ', {kind: 'field', item: 'told'}]}]}}}", Map.of(), folder);
            assertThat(PrintedPdf.pages(print(form, Map.of("older", "true", "told", "FAKE one\nFAKE two")))).singleElement().asString().contains("\u2612 Box", "FAKE one", "FAKE two");
            assertThat(PrintedPdf.pages(print(form, Map.of("older", "false")))).singleElement().asString().contains("\u2610 Box");
        }

        /** The page can have shorter words for an option than the definition, and help that only a screen shows. */
        @Test
        void shouldUseTheWordsOfThePage_forAnOption() throws Exception {
            var questions = "{level: {type: 'choice', text: 'Level', options: {'1': 'Low', '2': 'High', '3': 'Other'}, control: '%s', source: {choices: {'1': 'not much', '2': {text: 'page.much'}}}}}";
            var body = "{reports: {r: {title: 'FAKE report', sheets: [{id: 'a', body: [{kind: 'element', tag: 'p', attributes: {title: {text: 'page.help'}, 'aria-label': 'FAKE label'}, items: ['Level: ', {kind: 'field', item: 'level'}]}]}]}}}";
            var locales = Map.of("en", Map.of("page.much", "very much", "page.help", "FAKE help"));
            var radio = new ReportFixture(questions.formatted("radio"), body, Map.of(), folder, locales);
            assertThat(PrintedPdf.pages(print(radio, Map.of("level", "2")))).singleElement().asString().contains("\u25cb not much", "\u25c9 very much", "\u25cb Other").doesNotContain("FAKE help", "FAKE label", "High");
            var select = new ReportFixture(questions.formatted("select"), body, Map.of(), folder, locales);
            for (var shown : Map.of("1", "Level: not much", "2", "Level: very much", "3", "Level: Other", "raw:9", "Level: 9").entrySet()) {
                assertThat(PrintedPdf.pages(print(select, Map.of("level", shown.getKey())))).singleElement().asString().contains(shown.getValue());
            }
            // The list of all answers has the wording of the definition, as the export and the history.
            var list = new ReportFixture(questions.formatted("select"), "{reports: {r: {title: 'FAKE report', sheets: [{id: 'a'}]}}}", Map.of(), folder, locales);
            assertThat(PrintedPdf.pages(print(list, Map.of("level", "2")))).singleElement().asString().contains("Level High");
        }

        @Test
        void shouldListAnswer_thatAStyleHides() throws Exception {
            byte[] pdf = body("{kind: 'element', tag: 'p', classes: ['gone'], items: [{kind: 'field', item: 'name'}]}, {kind: 'field', item: 'weight'}",
                    "{select: '.gone', set: {display: 'none'}}", Map.of("name", "FAKE-Doe", "weight", "70"));
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString().contains("Name FAKE-Doe").doesNotContain("Weight");
        }

        @Test
        void shouldIgnoreScreenStyles_onPaper() throws Exception {
            byte[] pdf = body("{kind: 'element', tag: 'p', classes: ['gone'], items: [{kind: 'field', item: 'name'}]}", "{select: '.gone', set: {display: 'none'}, media: 'screen'}", Map.of("name", "FAKE-Doe"));
            assertThat(PrintedPdf.pages(pdf)).hasSize(1);
        }

        @Test
        void shouldPrintMarkup_asText() throws Exception {
            String hostile = "FAKE \"><script>alert(1)</script><img src='file:///etc/passwd'/>&amp;</textarea>";
            byte[] pdf = body("{kind: 'field', item: 'name'}, {kind: 'field', item: 'note'}, {kind: 'value', value: {item: 'name'}}", "", Map.of("name", hostile, "note", hostile));
            assertThat(PrintedPdf.pages(pdf)).hasSize(1);
            assertThat(PrintedAnswers.compact(PrintedPdf.pages(pdf).getFirst()).split("<script>alert\\(1\\)</script>", -1)).hasSize(4);
        }

        @Test
        void shouldNotCountAShortAnswer_thatOnlyStandsElsewhere() throws Exception {
            byte[] pdf = body("'Item 7 of the FAKE list', {kind: 'element', tag: 'p', classes: ['gone'], items: [{kind: 'field', item: 'weight'}]}", "{select: '.gone', set: {display: 'none'}}", Map.of("weight", "71"));
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString().contains("Weight 71");
        }

        @Test
        void shouldNotCountHiddenAnswer_whoseWordsStandInTheWording() throws Exception {
            byte[] pdf = body("'Ask about FAKE-Diabetes and more', {kind: 'element', tag: 'p', classes: ['gone'], items: [{kind: 'field', item: 'name'}]}, 'FAKE-Diabetes is common', {kind: 'field', item: 'weight'}",
                    "{select: '.gone', set: {display: 'none'}}", Map.of("name", "FAKE-Diabetes", "weight", "70"));
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString().contains("Name FAKE-Diabetes").doesNotContain("Weight");
        }

        @Test
        void shouldCountNeither_whenOneOfTwoEqualAnswersIsHidden() throws Exception {
            String nodes = "{kind: 'element', tag: 'p', classes: ['gone'], items: [{kind: 'field', item: 'name'}]}, {kind: 'field', item: 'weight'}, {kind: 'field', item: 'rate'}";
            var pages = PrintedPdf.pages(body(nodes, "{select: '.gone', set: {display: 'none'}}", Map.of("name", "70", "weight", "70", "rate", "80")));
            assertThat(pages).hasSize(2).last().asString().contains("Name 70", "Weight 70");
        }

        @Test
        void shouldCountAnswers_aroundHiddenWording() throws Exception {
            byte[] pdf = body("{kind: 'element', tag: 'ul', items: [{kind: 'element', tag: 'li', items: ['Weight ', {kind: 'field', item: 'weight'}]}]}, {kind: 'element', tag: 'p', classes: ['gone'], items: ['Internal FAKE hint']}, "
                    + "{kind: 'field', item: 'name'}, ' is the name'", "{select: '.gone', set: {display: 'none'}}", Map.of("name", "FAKE-Doe", "weight", "70"));
            assertThat(PrintedPdf.pages(pdf)).hasSize(1);
        }

        @Test
        void shouldListAnswer_thatItsBoxCutsOff() throws Exception {
            byte[] pdf = body("{kind: 'element', tag: 'div', classes: ['narrow'], items: [{kind: 'field', item: 'note'}]}", "{select: '.narrow', set: {height: '20pt', overflow: 'hidden'}}",
                    Map.of("note", "FAKE first\nsecond\nthird\nfourth\nfifth FAKE end"));
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString().contains("Note FAKE first", "fifth FAKE end");
        }

        @Test
        void shouldPrintLongText_overSeveralPages() throws Exception {
            String text = IntStream.rangeClosed(1, 200).mapToObj(line -> "FAKE line " + line + ".").reduce((a, b) -> a + "\n" + b).orElseThrow();
            byte[] pdf = body("{kind: 'field', item: 'note'}", "", Map.of("note", text));
            assertThat(PrintedPdf.pages(pdf)).hasSize(3);
            // Every line once and in its order, wherever a page ends.
            assertThat(Pattern.compile("FAKEline\\d+\\.").matcher(String.join("", VisibleText.of(pdf))).results().map(MatchResult::group))
                    .containsExactly(IntStream.rangeClosed(1, 200).mapToObj(line -> "FAKEline" + line + ".").toArray(String[]::new));
        }

        /** The box moved to the second page as a whole, and there a line was cut where that page ended. */
        @ParameterizedTest
        @ValueSource(strings = {"'Remarks: ', {kind: 'field', item: 'note'}", "{kind: 'element', tag: 'table', items: [{kind: 'element', tag: 'tr', items: [{kind: 'element', tag: 'td', items: ['Remarks: ']}, {kind: 'element', tag: 'td', items: [{kind: 'field', item: 'note'}]}]}]}"})
        void shouldBeginLongAnswer_onThePageOfItsWording(String nodes) throws Exception {
            String text = IntStream.rangeClosed(1, 180).mapToObj(line -> "FAKE line " + line + ".").collect(Collectors.joining("\n"));
            byte[] pdf = body(nodes, "", Map.of("note", text));
            var pages = PrintedPdf.pages(pdf);
            assertThat(pages).hasSize(3).noneMatch(page -> page.contains("does not show"));
            assertThat(pages.getFirst()).contains("Remarks:", "FAKE line 1.", "FAKE line 50.");
            assertThat(Pattern.compile("FAKEline\\d+\\.").matcher(String.join("", VisibleText.of(pdf))).results().map(MatchResult::group)).containsExactly(text.replace(" ", "").split("\n"));
        }

        @Test
        void shouldStartLongAnswer_besideItsWording() throws Exception {
            byte[] pdf = body("{kind: 'element', tag: 'p', items: ['Remarks: ', {kind: 'field', item: 'note'}]}", "", Map.of("note", "FAKE one\n" + "FAKE line\n".repeat(20)));
            // The reader of the PDF gives one run for what stands on one line.
            assertThat(PrintedPdf.runs(pdf)).filteredOn(run -> run.text().startsWith("Remarks: ")).singleElement().satisfies(wording ->
                    assertThat(PrintedPdf.runs(pdf)).filteredOn(run -> run.text().endsWith("FAKE one")).singleElement()
                            .satisfies(answer -> assertThat(answer.y()).isCloseTo(wording.y(), within(6f))));
        }

        /** The original pages stored the white space of their source around a text. Inside the text a line stays empty. */
        @ParameterizedTest
        @ValueSource(strings = {"{kind: 'field', item: 'note'}", "{kind: 'value', value: {item: 'note'}, lines: true}"})
        void shouldTakeNoRoom_forWhiteSpaceAroundAnAnswer(String place) throws Exception {
            String form = "{kind: 'element', tag: 'div', items: [" + place + "]}, {kind: 'element', tag: 'p', items: ['Below']}";
            byte[] plain = body(form, "", Map.of("note", "FAKE one\n\nFAKE two"));
            byte[] stored = body(form, "", Map.of("note", "\t\t\r\n\tFAKE one\n\nFAKE two\r\n\t\t"));
            assertThat(PrintedPdf.runs(stored)).isEqualTo(PrintedPdf.runs(plain));
            assertThat(PrintedPdf.run(plain, "FAKE one").y() - PrintedPdf.run(plain, "FAKE two").y()).isGreaterThan(18);
        }

        /** A loose second sheet must not end in the wrong chart. */
        @Test
        void shouldNamePatientOnce_onEachOfThreePages() throws Exception {
            var form = report("continuation: {header: [{label: 'Patient', value: {item: 'name'}}]}, sheets: [{id: 'a', body: [{kind: 'field', item: 'name'}, {kind: 'field', item: 'note'}]}]");
            form.facts.putAll(Map.of("patient.fullName", "FAKE-Doe, FAKE-Ann", "patient.birthDate", LocalDate.of(1992, 3, 14), "patient.hin", "1000002020", "patient.hinVersion", "AB", "patient.chartNo", "FAKE-77"));
            var pages = PrintedPdf.pages(print(form, Map.of("name", "FAKE-Doe, FAKE-Ann", "note", "FAKE line\n".repeat(180) + "FAKE end")));
            assertThat(pages).hasSize(3).allSatisfy(page -> assertThat(page).containsOnlyOnce("FAKE-Doe, FAKE-Ann"));
            assertThat(pages.subList(1, 3)).allSatisfy(page -> assertThat(page).containsIgnoringWhitespaces("Chart of FAKE-Doe, FAKE-Ann born 1992-03-14 health number 1000002020 AB Recorded 2026-12-03").doesNotContain("FAKE-77"));
        }

        /** The renderer of documents keeps 10 mm free at the edge. */
        @ParameterizedTest
        @CsvSource({"1, 1, 8", "12, 2, 8", "300, 3, 5"})
        void shouldKeepTheHead_outOfTheText(int names, int lines, float size) throws Exception {
            var form = report("continuation: {header: [{label: 'Patient', value: {item: 'name'}}]}, sheets: [{id: 'a', body: [{kind: 'field', item: 'note'}]}]");
            byte[] pdf = print(form, Map.of("name", String.join(" ", Collections.nCopies(names, "FAKE-Person")), "note", "FAKE line\n".repeat(180) + "FAKE end"));
            List<Run> head = PrintedPdf.runs(pdf).stream().filter(run -> run.y() > 792 - 28.3f).toList();
            assertThat(head).extracting(Run::page).containsOnly(2, 3).filteredOn(page -> page == 3).hasSize(lines);
            assertThat(head).allSatisfy(run -> {
                assertThat(run.size()).isEqualTo(size);
                assertThat(run.y()).isBetween(792 - 26f, 792 - 10f);
                assertThat(run.x() + run.width()).isLessThan(612 - 30);
            });
            assertThat(head.getFirst().text()).startsWith("Patient: FAKE-Person");
            assertThat(head.getLast().text().endsWith("\u2026")).as("what is left out is said").isEqualTo(names == 300);
        }
    }

    @Nested
    class Plots {
        private static final String AXES = "x: {min: 0, max: 10, from: 100, to: 300, label: 'Week'}, y: {min: 0, max: 50, from: 400, to: 200, label: 'Height'}";

        private ReportFixture plot(String definition) {
            return new ReportFixture(QUESTIONS, "{format: 1, reports: {r: {title: 'FAKE report', sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'plot', plot: 'p'}]}]}}, plots: {p: {title: 'FAKE chart', "
                    + definition + "}}}", Map.of(), folder);
        }

        @Test
        void shouldDrawPoint_fromTheTopOfTheArt() throws Exception {
            // Week 5 is in the middle of 100 to 300. Height 40 is four fifths of the way up from 400 to 200.
            byte[] pdf = print(plot(AXES + ", series: [{label: 'Height', points: [{x: 5, y: {item: 'weight'}}], size: 9}]"), Map.of("weight", "40"));
            BufferedImage image = PrintedPdf.image(pdf, 1);
            assertThat(new Color(image.getRGB(200, 240))).isEqualTo(Color.BLACK);
            assertThat(ink(image, 0, 0, 600, 780)).isBetween(50, 90);
            // A dot is not the number, so the exact value is listed.
            assertThat(PrintedPdf.pages(pdf)).hasSize(2).last().asString().contains("Weight 40");
        }

        @Test
        void shouldDiscloseValue_beyondTheAxis() throws Exception {
            for (String beyond : List.of("50.01", "-0.01")) {
                byte[] pdf = print(plot(AXES + ", series: [{label: 'Height', points: [{x: 5, y: {item: 'weight'}, label: 'first visit'}]}]"), Map.of("weight", beyond));
                // Only the sign in the upper left corner of the chart, which the last page explains.
                assertThat(PrintedPdf.runs(pdf)).filteredOn(run -> run.page() == 1 && run.text().equals("\u2020")).singleElement()
                        .satisfies(sign -> assertThat(List.of(sign.x(), sign.y())).satisfies(at -> {
                            assertThat(at.get(0)).isBetween(100f, 110f);
                            assertThat(at.get(1)).isBetween(585f, 600f);
                        }));
                assertThat(ink(PrintedPdf.image(pdf, 1), 110, 0, 600, 780)).isZero();
                assertThat(PrintedPdf.pages(pdf)).last().asString().contains("\u2020 Values that are not drawn on the chart", "FAKE chart \u00b7 Height \u00b7 first visit Week 5, Height " + beyond);
            }
        }

        @Test
        void shouldDrawValue_onTheEndOfTheAxis() throws Exception {
            BufferedImage image = PrintedPdf.image(print(plot(AXES + ", series: [{points: [{x: 10, y: {item: 'weight'}}], size: 9}]"), Map.of("weight", "50")), 1);
            assertThat(new Color(image.getRGB(300, 200))).isEqualTo(Color.BLACK);
        }

        @Test
        void shouldDisclosePoint_whenTheOtherAxisIsMissing() throws Exception {
            byte[] pdf = print(plot(AXES + ", series: [{points: [{x: {item: 'weight'}, y: 20}]}]"), Map.of());
            assertThat(PrintedPdf.pages(pdf)).last().asString().contains("Week missing, Height 20");
        }

        @Test
        void shouldDisclosePoint_whenItsAnswerIsNoNumber() throws Exception {
            var form = plot(AXES + ", series: [{label: 'Height', points: [{x: 5, y: {number: {item: 'name'}}}]}]");
            assertThat(PrintedPdf.pages(print(form, Map.of("name", "about 40")))).last().asString().contains("Week 5, Height about 40 (not usable here)");
            assertThat(PrintedPdf.pages(print(plot(AXES + ", series: [{label: 'Height', points: [{x: 5, y: {item: 'weight'}}]}]"), Map.of("weight", "raw:about 40")))).last().asString()
                    .contains("Week 5, Height about 40 (not usable here)", "Weight about 40");
            assertThat(PrintedPdf.pages(print(form, Map.of()))).hasSize(1);
        }

        @ParameterizedTest
        @ValueSource(strings = {"{item: 'dose'}", "{var: 'row', field: 'dose'}"})
        void shouldNamePoint_ofARowWhoseAnswerIsNoNumber(String height) throws Exception {
            var form = plot(AXES + ", series: [{points: {from: {rows: 'drugs'}, x: 3, y: " + height + ", label: {value: {item: 'drug'}}}}]");
            List<Map<String, Object>> rows = List.of(Map.of("drug", "FAKE-one", "dose", "raw:12 lb"), Map.of("drug", "FAKE-two"), Map.of("drug", "FAKE-three", "dose", "20"));
            assertThat(PrintedPdf.pages(print(form, Map.of("drugs", rows)))).last().asString()
                    .contains("FAKE chart \u00b7 FAKE-one Week 3, Height 12 lb (not usable here)").doesNotContain("FAKE-two Week", "FAKE-three Week");
        }

        /** Nothing else on the paper has this text, because it belongs to another form or to the chart. */
        @ParameterizedTest
        @CsvSource(delimiter = '|', quoteCharacter = '~', value = {
            "{x: 5, y: {number: {result: 'list', field: 'weight'}}} | Week 5, Height 12 lb (not usable here)",
            "{x: {number: {result: 'list', field: 'weight'}}, y: 20} | Week 12 lb (not usable here), Height 20",
            "{x: {number: {result: 'list', field: 'none'}}, y: 20} | Week missing, Height 20",
            "{x: 5, y: {add: [{number: {result: 'list', field: 'weight'}}, {number: {result: 'list', field: 'more'}}]}} | Week 5, Height not usable here",
            "{x: {derived: 'read'}, y: 20} | Week not usable here, Height 20",
            "{x: 5, y: {number: {first: [{result: 'list', field: 'none'}, {result: 'list', field: 'weight'}]}}} | Week 5, Height 12 lb (not usable here)",
            "{x: 5, y: {number: {first: [{item: 'name'}, {result: 'list', field: 'weight'}]}}} | Week 5, Height 12 lb (not usable here)",
            "{x: 5, y: {first: [{item: 'weight'}, {derived: 'read'}]}} | Week 5, Height not usable here",
            "{x: 5, y: {number: {if: [{answered: [{item: 'name'}]}, {item: 'name'}, {result: 'list', field: 'weight'}]}}} | Week 5, Height 12 lb (not usable here)",
            "{x: 5, y: {number: {cases: [[{answered: [{item: 'name'}]}, {result: 'list', field: 'more'}], {result: 'list', field: 'weight'}]}}} | Week 5, Height 12 lb (not usable here)",
            "{x: 5, y: {number: {if: [{eq: [{item: 'name'}, 'FAKE']}, {result: 'list', field: 'weight'}, {result: 'list', field: 'none'}]}}} | Week 5, Height not usable here"})
        void shouldNamePoint_whenATextOfAnOperationIsNoNumber(String point, String named) throws Exception {
            var form = new ReportFixture(QUESTIONS, "{reports: {r: {title: 'FAKE report', sheets: [{id: 'a', size: [600, 800], marks: [{kind: 'plot', plot: 'p'}]}]}}, derived: {read: {value: {number: {result: 'list', field: 'weight'}}}}, plots: {p: {title: 'FAKE chart', "
                    + AXES + ", series: [{points: [" + point + "]}]}}}", Map.of(), folder);
            form.results.put("list", List.of(Map.of("weight", "12 lb", "more", "2")));
            List<String> pages = PrintedPdf.pages(print(form, Map.of()));
            assertThat(pages).hasSize(2).last().asString().contains("Values that are not drawn on the chart", named);
            assertThat(pages.getFirst()).contains(PrintedAnswers.REMARK);
        }

        @Test
        void shouldRoundCalculation_butNeverAnAnswer() throws Exception {
            String series = ", series: [{label: 'Height', points: [{x: 5, y: %s}]}]";
            assertThat(PrintedPdf.pages(print(plot(AXES + series.formatted("{item: 'weight'}")), Map.of("weight", "50.1255")))).last().asString().contains("Height 50.1255");
            // 50.1255 × 2.54 = 127.31877
            assertThat(PrintedPdf.pages(print(plot(AXES + series.formatted("{mul: [{item: 'weight'}, 2.54]}")), Map.of("weight", "50.1255")))).last().asString()
                    .contains("Height 127.32").doesNotContain("Height 127.31877");
            // The zeros that somebody wrote stay, also when a calculation gives the same number without them or with more.
            for (String recorded : List.of("50.500", "50.1250")) {
                assertThat(PrintedPdf.pages(print(plot(AXES + series.formatted("{item: 'weight'}")), Map.of("weight", recorded)))).last().asString().contains("Height " + recorded + "\n");
            }
            for (String recorded : List.of("50.1250", "50.500", "50.5", "51")) {
                assertThat(PrintedPdf.pages(print(plot(AXES + series.formatted("{mul: [{item: 'weight'}, 1.000]}")), Map.of("weight", recorded)))).last().asString().contains("Height " + recorded + "\n");
            }
        }

        @Test
        void shouldNotDrawPoint_inAnAreaOutsideTheChart() throws Exception {
            var form = plot(AXES + ", outside: [{area: [[0, 0], [5, 0], [5, 50], [0, 50]]}], series: [{points: [{x: {item: 'weight'}, y: 25}], size: 9}]");
            assertThat(ink(PrintedPdf.image(print(form, Map.of("weight", "4")), 1), 110, 0, 600, 780)).isZero();
            assertThat(ink(PrintedPdf.image(print(form, Map.of("weight", "5")), 1), 110, 0, 600, 780)).isZero();
            assertThat(ink(PrintedPdf.image(print(form, Map.of("weight", "5.1")), 1), 110, 0, 600, 780)).isPositive();
        }

        @Test
        void shouldInterruptLine_atAVisitWithoutAValue() throws Exception {
            var form = plot(AXES + ", series: [{join: true, size: 3, points: [{x: 0, y: 25}, {x: 4, y: {item: 'weight'}}, {x: 10, y: 25}]}]");
            assertThat(ink(PrintedPdf.image(print(form, Map.of("weight", "25")), 1), 230, 295, 260, 305)).isPositive();
            assertThat(ink(PrintedPdf.image(print(form, Map.of()), 1), 110, 200, 290, 400)).isZero();
        }

        @Test
        void shouldInterruptLine_whereAPointIsMissing() throws Exception {
            String series = ", series: [{join: true, size: 3, points: [{x: 0, y: 25}, {x: 4, y: %s}, {x: 10, y: 25}]}]";
            BufferedImage joined = PrintedPdf.image(print(plot(AXES + series.formatted("25")), Map.of()), 1);
            BufferedImage broken = PrintedPdf.image(print(plot(AXES + series.formatted("51")), Map.of()), 1);
            assertThat(ink(joined, 230, 295, 260, 305)).isPositive();
            assertThat(ink(broken, 110, 200, 290, 400)).isZero();
        }

        @Test
        void shouldPlaceDates_byCalendarDays() throws Exception {
            var form = plot("x: {type: 'date', min: '2026-01-01', max: '2026-04-11', from: 100, to: 300}, y: {min: 0, max: 50, from: 400, to: 200}, series: [{points: [{x: {item: 'seen'}, y: 25}], size: 9}]");
            // 100 days lie between the ends; 2 March is 60 days after the first.
            BufferedImage image = PrintedPdf.image(print(form, Map.of("seen", "2026-03-02")), 1);
            assertThat(new Color(image.getRGB(220, 300))).isEqualTo(Color.BLACK);
        }

        @Test
        void shouldPlotRows_ofAGroup() throws Exception {
            var form = plot(AXES + ", series: [{label: 'Dose', points: {from: {rows: 'drugs'}, x: 5, y: {item: 'dose'}}, size: 9}]");
            byte[] pdf = print(form, Map.of("drugs", List.of(Map.of("dose", "10"), Map.of("dose", "60"), Map.of("drug", "FAKE"))));
            assertThat(new Color(PrintedPdf.image(pdf, 1).getRGB(200, 360))).isEqualTo(Color.BLACK);
            assertThat(PrintedPdf.pages(pdf)).last().asString().contains("Dose \u00b7 row 2 Week 5, Height 60").doesNotContain("row 1 Week").doesNotContain("row 3 Week");
        }
    }

    @Nested
    @DisplayName("Reporting edge-case hardening")
    class Hardening {
        @Test
        void shouldRestoreLogicalOrder_forVisualRtlAndMixedBidiLines() {
            assertThat(VisibleText.visualToLogical("Hello 123")).isEqualTo("Hello 123");
            // Logical "שלום" drawn visually left-to-right as "םולש"
            assertThat(VisibleText.visualToLogical("\u05dd\u05d5\u05dc\u05e9")).isEqualTo("\u05e9\u05dc\u05d5\u05dd");
            // Mixed LTR prefix + RTL word
            assertThat(VisibleText.visualToLogical("Name: \u05dd\u05d5\u05dc\u05e9")).isEqualTo("Name: \u05e9\u05dc\u05d5\u05dd");
            // RTL + digits + RTL
            assertThat(VisibleText.visualToLogical("\u05dd\u05dc\u05d5\u05e2 42 \u05dd\u05d5\u05dc\u05e9"))
                    .isEqualTo("\u05e9\u05dc\u05d5\u05dd 42 \u05e2\u05d5\u05dc\u05dd");
        }

        @Test
        void shouldProveTableAnswers_withoutTheadAndAcrossPageBreaks() {
            var proven = new ArrayList<String>();
            var proof = new DocumentProof();
            proof.open("table");
            proof.expect("Label", null);
            proof.expect("ValueOne", () -> proven.add("one"));
            proof.expect("End", null);
            proof.close("table");
            proof.check(List.of("LabelValueOne", "End"));
            assertThat(proven).containsExactly("one");
        }

        @Test
        void shouldFallbackToSeeReference_whenWrappedTextOverflowsOnlyWidth() throws Exception {
            // Single glyph wider than the 2 pt box inside a tall (height: 60) wrapped box: whole.lines().size() == 1 < lines - 1
            var form = sheet("{kind: 'text', value: {item: 'note'}, x: 50, y: 700, width: 2, height: 60, wrap: true, minSize: 5, overflow: 'continue'}");
            byte[] pdf = print(form, Map.of("note", "W"));
            List<String> pages = PrintedPdf.pages(pdf);
            assertThat(pages).hasSize(2);
            assertThat(pages.getFirst()).contains("(a)");
            assertThat(pages.getLast()).contains("W");
        }

        @Test
        void shouldFillUpscaledPixelSpans_inPageInkOfImage() throws Exception {
            var tiny = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
            tiny.setRGB(0, 0, Color.BLACK.getRGB());
            tiny.setRGB(1, 0, Color.WHITE.getRGB());
            tiny.setRGB(0, 1, Color.WHITE.getRGB());
            tiny.setRGB(1, 1, Color.WHITE.getRGB());
            var bytes = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(tiny, "png", bytes);
            PageInk ink = PageInk.ofImage(bytes.toByteArray(), 100f, 100f, PageInk.Edge.UPPER);
            // Pixel (0,0) covers [0..50pt] horizontally and [0..50pt] from the upper edge (strip height is 48pt).
            assertThat(ink.isFree(20f, 20f, 30f, 30f)).isFalse();
            assertThat(ink.isFree(60f, 20f, 80f, 30f)).isTrue();
        }
    }
}
