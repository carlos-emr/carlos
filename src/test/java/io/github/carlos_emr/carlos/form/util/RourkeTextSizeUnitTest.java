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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.w3c.dom.Element;

/** The pages of the fixed guides are 1700 units wide and are printed on paper of 612 points, so a size in units says little about the paper. */
@Tag("unit")
@Tag("form")
@DisplayName("Size of the letters on the printed Rourke guides")
class RourkeTextSizeUnitTest {
    private static final double UNITS_OF_SIX_POINTS = 6 * 1700 / 612.0;
    private static final double USUAL_SIZE = 16;

    /** Every answer is made of its own word, so that its words can be counted and measured. */
    private static final class Words extends PDFTextStripper {
        private static final Pattern WORD = Pattern.compile("Q\\d\\dq");
        final Map<String, Integer> count = new HashMap<>();
        final Map<String, Float> smallest = new HashMap<>();

        @Override
        protected void writeString(String text, List<TextPosition> letters) {
            for (var word = WORD.matcher(text); word.find(); ) {
                count.merge(word.group(), 1, Integer::sum);
                letters.subList(word.start(), word.end()).forEach(letter -> smallest.merge(word.group(), letter.getFontSizeInPt(), Math::min));
            }
        }

        static Words of(byte[] pdf, int first, int last) throws IOException {
            var words = new Words();
            words.setStartPage(first);
            words.setEndPage(last);
            try (var document = Loader.loadPDF(pdf)) {
                words.getText(document);
            }
            return words;
        }
    }

    /** Text fields of a page with the size that the form gives them. The two boxes for the sex take one letter. */
    private static Map<String, Double> fields(String edition, int page) throws Exception {
        var factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var fields = new LinkedHashMap<String, Double>();
        try (var template = Rourke2020PdfReport.class.getResourceAsStream("/oscar/form/rourke" + edition + "/page" + page + ".jrxml")) {
            var elements = factory.newDocumentBuilder().parse(template).getElementsByTagName("element");
            for (int at = 0; at < elements.getLength(); at++) {
                var element = (Element) elements.item(at);
                if (!"textField".equals(element.getAttribute("kind")) || Integer.parseInt(element.getAttribute("width")) <= 20) continue;
                var name = Pattern.compile("\\$P\\{(\\w+)}").matcher(element.getElementsByTagName("expression").item(0).getTextContent());
                assertThat(name.find()).isTrue();
                fields.put(name.group(1), element.getAttribute("fontSize").isEmpty() ? USUAL_SIZE : Double.parseDouble(element.getAttribute("fontSize")));
            }
        }
        return fields;
    }

    /** With one word every answer stands in its box, with 60 hardly any does. In between the letters get smaller first. */
    @ParameterizedTest(name = "{0}, {1} words")
    @CsvSource({"2017, 1", "2017, 12", "2017, 60", "2020, 1", "2020, 12", "2020, 60"})
    void shouldPrintEveryAnswerCompletely_inLettersThatCanBeRead(String edition, int length) throws Exception {
        for (int page = 1; page <= 4; page++) {
            var fields = fields(edition, page);
            assertThat(fields).hasSizeGreaterThan(20);
            var values = new Properties();
            var words = new LinkedHashMap<String, String>();
            for (String field : fields.keySet()) {
                words.put(field, "Q%02dq".formatted(words.size()));
                values.setProperty(field, String.join(" ", Collections.nCopies(length, words.get(field))));
            }
            var pdf = new ByteArrayOutputStream();
            if ("2017".equals(edition)) Rourke2017PdfReport.write(pdf, values, List.of(page));
            else Rourke2020PdfReport.write(pdf, values, List.of(page));

            var guide = Words.of(pdf.toByteArray(), 1, 1);
            var added = Words.of(pdf.toByteArray(), 2, Integer.MAX_VALUE);
            for (var field : fields.entrySet()) {
                String word = words.get(field.getKey());
                String place = "page " + page + " " + field.getKey();
                boolean inside = guide.count.getOrDefault(word, 0) == length;
                if (inside) assertThat(guide.smallest.get(word)).as(place).isGreaterThanOrEqualTo((float) Math.min(field.getValue(), UNITS_OF_SIX_POINTS) - 0.01f);
                // The name of the patient stands above the added answers as well, on each page.
                else assertThat(added.count.getOrDefault(word, 0)).as(place).satisfies(count -> assertThat(count % length).isZero()).isPositive();
                if (!inside && !"c_pName".equals(field.getKey())) assertThat(guide.count).as(place).doesNotContainKey(word);
                if (length == 1) assertThat(inside).as(place).isTrue();
            }
            assertThat(added.smallest.values()).allSatisfy(size -> assertThat(size).isGreaterThanOrEqualTo(6));
        }
    }
}
