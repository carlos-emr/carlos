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
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/** The fallback print must retain the selected guides, then their own notes with patient identifiers. */
@Tag("integration")
@Tag("report")
class RourkeVisitNotesIntegrationTest {
    private static final String NAME = "DEMO, Łucja";
    private static final String BIRTH = "01/01/2026";
    private static final List<String> CAPTIONS = List.of("Page I notes", "Page II notes", "Page III notes", "Page IV notes");
    private static final List<String> MAIN_FIELDS = List.of("p1_pConcern1w", "p2_pConcern2m", "p3_pConcern9m", "p4_pConcern18m");
    // Independent inventory of the textareas without a placement on the respective primary template.
    private static final List<String> NOTES = List.of(
            "p1_pNutrition1w", "p1_pNutrition2w", "p1_pNutrition1m",
            "p1_education1w", "p1_education2w", "p1_education1m",
            "p1_development1w", "p1_development2w", "p1_development1m",
            "p1_pPhysical1w", "p1_pPhysical2w", "p1_pPhysical1m",
            "p1_immunization1w", "p1_immunization2w", "p1_immunization1m",
            "p2_nutrition2m", "p2_nutrition4m", "p2_nutrition6m",
            "p2_education2m", "p2_education4m", "p2_education6m",
            "p2_development2m", "p2_development4m", "p2_development6m",
            "p2_physical2m", "p2_physical4m", "p2_physical6m", "p2_immunization6m",
            "p3_nutrition9m", "p3_nutrition12m", "p3_nutrition15m",
            "p3_education9m", "p3_education12m", "p3_education15m",
            "p3_development9m", "p3_development12m", "p3_development15m",
            "p3_physical9m", "p3_physical12m", "p3_physical15m",
            "p4_nutrition18m", "p4_nutrition24m", "p4_nutrition48m",
            "p4_education18m", "p4_education24m", "p4_education48m",
            "p4_development18m", "p4_development24m", "p4_development36m", "p4_development48m", "p4_development60m",
            "p4_physical18m", "p4_physical24m", "p4_physical48m",
            "p3_immunization", "p4_immunization");

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void shouldRenderEveryOffSheetAnswerExactlyOnceWithItsGuide(int edition) throws Exception {
        var values = example();
        NOTES.forEach(key -> values.setProperty(key, "QA-" + key + "!"));
        var order = List.of(3, 1, 4, 2);
        try (var pdf = render(edition, values, order)) {
            for (int i = 0; i < order.size(); i++) {
                assertThat(page(pdf, i + 1)).contains("MAIN" + order.get(i)).doesNotContain("QA-", "notes");
            }
            String full = new PDFTextStripper().getText(pdf);
            for (int guide : order) assertThat(full).containsOnlyOnce("MAIN" + guide);
            for (String key : NOTES) assertThat(full).containsOnlyOnce(values.getProperty(key));
            verifyContinuationPages(pdf, edition, order);
        }
    }

    private static void verifyContinuationPages(PDDocument pdf, int edition, List<Integer> order) throws IOException {
        int guideIndex = -1;
        for (int page = 5; page <= pdf.getNumberOfPages(); page++) {
            String text = page(pdf, page);
            if (guideIndex < 0 || !text.contains(CAPTIONS.get(order.get(guideIndex) - 1))) guideIndex++;
            int guide = order.get(guideIndex);
            assertThat(text).contains("Rourke Baby Record " + edition, CAPTIONS.get(guide - 1), NAME, BIRTH,
                    "QA-p" + guide + "_").doesNotContain("MAIN", "Hysical");
            for (int other : order) {
                if (guide != other) assertThat(text).doesNotContain("QA-p" + other + "_");
            }
        }
        assertThat(guideIndex).isEqualTo(order.size() - 1);
    }

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void shouldSkipUnselectedBlankAndUnsupportedNotes(int edition) throws Exception {
        var values = example();
        values.setProperty("p1_education1w", "UNSELECTED");
        values.setProperty("p2_physical2m", "UNSELECTED");
        values.setProperty("p3_physical12m", "one\nClinical ≥ 5 kg");
        values.setProperty("p4_physical24m", " \t ");
        values.setProperty("p4_unrecognized", "UNSUPPORTED");
        try (var pdf = render(edition, values, List.of(4, 3))) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(3);
            assertThat(page(pdf, 1)).contains("MAIN4");
            assertThat(page(pdf, 2)).contains("MAIN3");
            assertThat(page(pdf, 3)).contains(NAME, BIRTH, "Page III notes", "12 months — Physical examination",
                    "one", "Clinical ≥ 5 kg");
            assertThat(new PDFTextStripper().getText(pdf)).doesNotContain("MAIN1", "MAIN2", "UNSELECTED",
                    "UNSUPPORTED", "Page IV notes");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void shouldPrintOnlyTheSelectedLaterImmunizationOnItsOwnNoteSheet(int edition) throws Exception {
        var values = example();
        values.setProperty("p3_immunization", "III <clinical> & café");
        values.setProperty("p4_immunization", "IV > clinical");
        for (int guide : List.of(3, 4)) {
            try (var pdf = render(edition, values, List.of(guide))) {
                assertThat(pdf.getNumberOfPages()).isEqualTo(2);
                String answer = values.getProperty("p" + guide + "_immunization");
                String other = values.getProperty("p" + (guide == 3 ? 4 : 3) + "_immunization");
                assertThat(page(pdf, 1)).contains("MAIN" + guide).doesNotContain(answer, other);
                assertThat(page(pdf, 2)).contains(NAME, BIRTH, CAPTIONS.get(guide - 1), "Immunization")
                        .containsOnlyOnce(answer).doesNotContain(other);
            }
        }
    }

    private static Properties example() {
        var values = new Properties();
        values.setProperty("c_pName", NAME);
        values.setProperty("c_birthDate", BIRTH);
        for (int i = 0; i < MAIN_FIELDS.size(); i++) values.setProperty(MAIN_FIELDS.get(i), "MAIN" + (i + 1));
        return values;
    }

    private static PDDocument render(int edition, Properties values, List<Integer> pages) throws Exception {
        var bytes = new ByteArrayOutputStream();
        if (edition == 2017) Rourke2017PdfReport.write(bytes, values, pages);
        else Rourke2020PdfReport.write(bytes, values, pages);
        return Loader.loadPDF(bytes.toByteArray());
    }

    private static String page(PDDocument pdf, int number) throws IOException {
        var text = new PDFTextStripper();
        text.setStartPage(number);
        text.setEndPage(number);
        return text.getText(pdf);
    }
}
