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
package io.github.carlos_emr.carlos.form.util;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.util.LanguageUtil;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.PDFTextStripperByArea;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

/**
 * A text that is wider than its box leaves the form for a sheet behind it. That is right for a long note, but the choices of the
 * page itself and the ordinary data of a chart have to stand in their own box. Every expected text is read from inside that box.
 */
@Tag("unit")
@Tag("form")
@DisplayName("Boxes of the printed BC-AR 2020 pages")
class BcarPdfTextFitUnitTest {
    private static final Path PAGE_ONE = Path.of("src/main/webapp/WEB-INF/jsp/form/formBCAR2020pg1.jsp");

    private static byte[] pdf(int number, Map<String, String> answers) {
        var values = new Properties();
        values.putAll(answers);
        return BcarPdf.render(List.of(number), page -> values);
    }

    private static String text(int number, Map<String, String> answers) throws IOException {
        try (var document = Loader.loadPDF(pdf(number, answers))) {
            return new PDFTextStripper().getText(document);
        }
    }

    /** Prints one page and reads the text of each box; lines of one box are joined with a space. */
    private static List<String> print(int number, Map<String, String> answers, List<Rectangle2D> boxes) throws IOException {
        try (var document = Loader.loadPDF(pdf(number, answers))) {
            assertThat(document.getNumberOfPages()).as("pages; an added one means that a box was too small").isOne();
            var reader = new PDFTextStripperByArea();
            reader.setSortByPosition(true);
            IntStream.range(0, boxes.size()).forEach(at -> reader.addRegion("box" + at, boxes.get(at)));
            reader.extractRegions(document.getPage(0));
            return IntStream.range(0, boxes.size()).mapToObj(at -> reader.getTextForRegion("box" + at).strip().replaceAll("\\s+", " ")).toList();
        }
    }

    private static Rectangle2D box(double x, double y, double width, double height) {
        return new Rectangle2D.Double(x, y, width, height);
    }

    /** The choices as the page offers them, so that a choice that is added later is tested as well. */
    private static List<String> choices(String list) throws IOException {
        var options = Pattern.compile("<(?:select name|datalist id)=\"" + list + "\".*?</(?:select|datalist)>", Pattern.DOTALL).matcher(Files.readString(PAGE_ONE));
        assertThat(options.find()).as(list).isTrue();
        return Pattern.compile("<option value=\"([^\"]+)\"").matcher(options.group()).results().map(found -> found.group(1)).toList();
    }

    @Test
    void shouldPrintCompleteWords_ofEveryLanguage() throws Exception {
        List<String> languages = choices("s_languagePreferred");
        assertThat(languages).hasSizeGreaterThan(150).contains("ASE", "YUE", "SWA");
        // Printing all of them takes a minute. The shortest of the thirty longest has 9 letters, which the box takes at the full size.
        var longest = languages.stream().sorted(Comparator.comparingInt((String code) -> LanguageUtil.getLanguage(code).length()).reversed()).limit(30).toList();
        assertThat(longest).contains("ASE", "YUE", "SWA");
        assertThat(LanguageUtil.getLanguage(longest.getLast())).hasSizeLessThan(11);
        for (String language : longest) {
            assertThat(print(1, Map.of("s_languagePreferred", language), List.of(box(207.5, 86, 76.5, 15)))).containsExactly(LanguageUtil.getLanguage(language));
        }
    }

    @Test
    void shouldPrintCompleteWords_ofEveryLevelOfEducation() throws Exception {
        var words = Map.of("LH", "Less than high school", "HS", "High school diploma", "TD", "Trade or other certificate/ diploma (not Bachelors)",
                "UD", "Undergraduate university degree(s)", "PD", "Postgraduate university degree(s)", "UN", "Unknown");
        assertThat(choices("s_highestEducation")).containsExactlyInAnyOrderElementsOf(words.keySet());
        for (var choice : words.entrySet()) {
            assertThat(print(1, Map.of("s_highestEducation", choice.getKey()), List.of(box(54, 109, 153, 13)))).containsExactly(choice.getValue());
        }
    }

    /** The narrow column takes one hyphenated word. A longer choice stands beside it, in front of the comments. */
    @Test
    void shouldPrintEveryModeOfBirth_inItsOwnRow() throws Exception {
        assertThat(choices("birthmode2")).contains("C-section", "Vacuum and Forceps", "Forceps Trial and C-section");
        // The rules of the paper stand at 270.2, 286, 317.9 and 333.9 points.
        var rows = List.of(box(207.5, 270.2, 26.5, 15.8), box(235, 270.2, 232, 15.8), box(207.5, 317.9, 26.5, 16), box(235, 317.9, 232, 16));
        for (String mode : choices("birthmode2")) {
            boolean fits = mode.length() <= 9;
            String narrow = fits ? mode.replace("-", "- ") : "See right";
            String before = fits ? "" : "Mode of birth: " + mode + ".";
            assertThat(print(1, Map.of("t_obHistoryBirthMode2", mode, "t_obHistoryComments2", "FAKE comment", "t_obHistoryBirthMode5", mode), rows))
                    .containsExactly(narrow, (before + " FAKE comment").strip(), narrow, before);
        }
    }

    @Test
    void shouldPrintCompleteChartData_onEveryPageWithAHeader() throws Exception {
        var chart = Map.of("t_patientAddress", "12345 Saint Christopher Boulevard Northwest, Apartment 1204", "t_patientCity", "District of North Vancouver",
                "t_patientPhone", "604-555-0199x12", "t_patientPhoneWork", "604-555-0198x34", "t_patientPhoneCell", "604-555-0197",
                "t_patientProvince", "Newfoundland and Labrador", "t_patientPostal", "V0V 0V0", "t_patientHIN", "9999999999");
        for (int page : List.of(1, 2, 3, 6)) {
            assertThat(print(page, chart, List.of(box(364, 52, 229, 13), box(364, 73, 76, 15), box(364, 97, 229, 13), box(440, 73, 76, 15)))).as("page %d", page).containsExactly(
                    "12345 Saint Christopher Boulevard Northwest, Apartment 1204", "District of North Vancouver", "H: 604-555-0199x12 W: 604-555-0198x34 C: 604-555-0197", "Newfoundland and Labrador");
        }
    }

    @Test
    void shouldPrintCompleteNames_ofThePractitioners() throws Exception {
        String longest = "Dr. Alexandra-Catherine Vandenberg-Rodriguez";
        String comment = IntStream.rangeClosed(1, 9).mapToObj(line -> "FAKE line " + line).collect(Collectors.joining("\n"));
        var answers = Map.of("t_primaryCareProvider", longest, "t_familyPhysician", longest, "t_commentsCareProvider", "Jacqueline Vandenberg", "t_comments", comment);

        assertThat(text(1, answers).split(Pattern.quote(longest), -1)).hasSize(3);
        assertThat(print(1, answers, List.of(box(482, 740, 49, 14), box(419, 660, 173, 80)))).containsExactly("Jacqueline Vandenberg", comment.replace('\n', ' '));
    }

    /** A visit with a high blood pressure is the one that has to be printable. */
    @Test
    void shouldPrintOrdinaryValues_inTheNarrowColumns() throws Exception {
        assertThat(text(2, Map.of("t_prenatalVisitBP1", "160/110", "t_prenatalVisitWt1", "102.5", "t_prenatalVisitGA1", "38w+4", "t_prenatalVisitUrine1", "++++")))
                .contains("160/110", "102.5", "38w+4", "++++");
        assertThat(text(1, Map.of("t_initialExamWT", "102.5", "t_initialExamBMI", "32.45", "t_initialExamBP", "160/110", "t_initialExamHT", "162.5 cm",
                "t_biologicalFatherEthnicity", "Caucasian", "t_substance3MoCannabisNumUsed", "2/day")))
                .contains("102.5", "32.45", "160/110", "162.5 cm", "Caucasian", "2/day");
    }

    /** A box with a fixed font loses its answer to the added sheet although smaller letters would fit. */
    @Test
    void shouldShrinkTheText_ofEveryBoxWithAnAnswer() throws Exception {
        var factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var fixed = new ArrayList<String>();
        int boxes = 0;
        for (int page = 1; page <= 6; page++) {
            try (var template = BcarPdf.class.getResourceAsStream("/oscar/form/bcar2020/BCAR2020_pg" + page + ".jrxml")) {
                var elements = factory.newDocumentBuilder().parse(template).getElementsByTagName("element");
                for (int at = 0; at < elements.getLength(); at++) {
                    var element = (Element) elements.item(at);
                    var expressions = element.getElementsByTagName("expression");
                    if (!"textField".equals(element.getAttribute("kind")) || expressions.getLength() == 0) continue;
                    boxes++;
                    if (element.getAttribute("textAdjust").isEmpty()) fixed.add("page " + page + ": " + expressions.item(0).getTextContent());
                }
            }
        }
        assertThat(boxes).isGreaterThan(700);
        assertThat(fixed).isEmpty();
    }
}
