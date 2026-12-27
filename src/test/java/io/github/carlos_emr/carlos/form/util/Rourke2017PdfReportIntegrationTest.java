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

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Tag("report")
class Rourke2017PdfReportIntegrationTest {
    private record Answer(String field, int x, int y) {
        int[] pixels(BufferedImage sheet) {
            return sheet.getRGB(x, y, 20, 24, null, 0, 20);
        }
    }

    // The coordinates are anchored on the printed questions, independently of the JRXML.
    private record Sheet(int guide, List<Answer> selected, List<Answer> untouched) {}

    private static Stream<Sheet> sheets() {
        var bath = new Answer("p1_hotWater", 73, 987);
        var pacifier = new Answer("p1_pacifier", 73, 1036);
        var formula = new Answer("p2_formulaFeeding2m", 73, 738);
        var nutrition = List.of(new Answer("p4_breastFeeding18m", 72, 645),
                new Answer("p4_breastFeeding24m", 598, 645), new Answer("p4_foodguide24m", 913, 645));
        var first = List.of(new Answer("p4_points2body18m", 72, 1402),
                new Answer("p4_feedsSelf18m", 72, 1577), new Answer("p4_eyes48m", 1131, 1702));
        var second = List.of(new Answer("p4_recsName18m", 72, 1441),
                new Answer("p4_walksbackAlone18m", 382, 1577), new Answer("p4_hearing48m", 1431, 1702));
        return Stream.of(
                new Sheet(1, List.of(bath), List.of(pacifier)),
                new Sheet(1, List.of(pacifier), List.of(bath)),
                new Sheet(2, List.of(formula), List.of()),
                new Sheet(4, nutrition, List.of()),
                new Sheet(4, first, second),
                new Sheet(4, second, first));
    }

    @ParameterizedTest
    @MethodSource("sheets")
    void shouldMarkOnlyTheSelectedQuestionsForBothAnswers(Sheet sheet) throws Exception {
        var blank = render(sheet, null);
        var check = render(sheet, "Ok");
        var cross = render(sheet, "OkConcerns");
        for (var answer : sheet.selected()) {
            assertThat(answer.pixels(check)).as(answer.field()).isNotEqualTo(answer.pixels(blank));
            assertThat(answer.pixels(cross)).as(answer.field())
                    .isNotEqualTo(answer.pixels(blank)).isNotEqualTo(answer.pixels(check));
        }
        for (var answer : sheet.untouched()) {
            assertThat(answer.pixels(check)).as(answer.field()).isEqualTo(answer.pixels(blank));
            assertThat(answer.pixels(cross)).as(answer.field()).isEqualTo(answer.pixels(blank));
        }
    }

    /** The column holds 60 letters. The name of the chart cannot be edited on the form, so it must never stop a print. */
    @Test
    void shouldTellThePagesApart_whenTheNameFillsItsColumn() throws Exception {
        String name = "FAKE-WOLFESCHLEGELSTEINHAUSENBERGERDORFF, MARGARET WILHELMINA".substring(0, 60);
        var properties = new Properties();
        properties.setProperty("c_pName", name);
        var bytes = new ByteArrayOutputStream();
        Rourke2017PdfReport.write(bytes, properties, List.of(1, 2, 3, 4));
        try (var pdf = Loader.loadPDF(bytes.toByteArray())) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(5);
            for (int page = 1; page <= 5; page++) {
                var text = new PDFTextStripper();
                text.setStartPage(page);
                text.setEndPage(page);
                // 30 letters are 460 units wide at the size of the form; the sign behind them leads to the complete name.
                if (page < 5) assertThat(text.getText(pdf)).as("page %s", page).containsPattern("FAKE-WOLFESCHLEGELSTEIN[A-Z]*\u2026 \\(" + (char) ('a' + page - 1) + "\\)");
                else assertThat(text.getText(pdf)).contains(name);
            }
        }
    }

    /** Usual words stay in their own box; only an answer that no legible size can hold goes behind the guide. */
    @Test
    void shouldKeepUsualAnswersOnTheGuide_andContinueALongNote() throws Exception {
        String signature = "Dr. Alexandra-Catherine Vandenberg-Rodriguez, NP-PHC";
        var properties = new Properties();
        properties.setProperty("c_pName", "FAKE-CHILD, FAKE-ONE");
        properties.setProperty("p4_nippisingattained", "Attained at 18 months with some help");
        properties.setProperty("p4_signature48m", signature);
        properties.setProperty("p4_wt48m", "102.5");
        properties.setProperty("p4_problems24m", "FAKE plan line\n".repeat(60).strip());
        var bytes = new ByteArrayOutputStream();
        Rourke2017PdfReport.write(bytes, properties, List.of(4));
        try (var pdf = Loader.loadPDF(bytes.toByteArray())) {
            var text = new PDFTextStripper();
            text.setEndPage(1);
            assertThat(text.getText(pdf)).contains(signature, "102.5", "(a)", "See (b) on the added page")
                    .doesNotContain("FAKE plan line", "Attained");
            text.setStartPage(2);
            text.setEndPage(pdf.getNumberOfPages());
            assertThat(text.getText(pdf)).contains("Rourke Baby Record 2017", "FAKE-CHILD, FAKE-ONE", "(a) Page 4", "Attained at 18 months with some help", "(b) Page 4")
                    .satisfies(added -> assertThat(added.split("FAKE plan line", -1)).hasSize(61));
        }
    }

    private static BufferedImage render(Sheet sheet, String choice) throws Exception {
        var properties = new Properties();
        if (choice != null) {
            for (var answer : sheet.selected()) {
                properties.setProperty(answer.field() + choice, "checked='checked'");
            }
        }
        var bytes = new ByteArrayOutputStream();
        Rourke2017PdfReport.write(bytes, properties, List.of(sheet.guide()));
        try (var pdf = Loader.loadPDF(bytes.toByteArray())) {
            assertThat(pdf.getNumberOfPages()).isOne();
            return new PDFRenderer(pdf).renderImageWithDPI(0, 72);
        }
    }
}
