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

import io.github.carlos_emr.carlos.form.util.JasperTextGuard.RenderingFailure;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("form")
@Tag("unit")
class BcarPdfTest {
    @Test void classpathResourcesProduceEveryPageIncludingLastVisitAndAttachments() throws Exception {
        byte[] bytes = BcarPdf.render(List.of(1, 2, 3, 4, 5, 6), page -> {
            var values = new Properties();
            values.setProperty("t_patientSurname", "Synthetic");
            if (page == 3) values.setProperty("t_prenatalVisitComments42", "LastRow");
            if (page == 6) {
                values.setProperty("c_attAdditionalInfo", "X");
                values.setProperty("mt_attAdditionalInfo", "Attached");
            }
            return values;
        });
        try (var document = Loader.loadPDF(bytes)) {
            assertThat(document.getNumberOfPages()).isEqualTo(6);
            assertThat(new PDFTextStripper().getText(document))
                    .contains("Synthetic", "LastRow", "Attached", "Privacy Statement");
        }
    }

    @Test void selectedPagesOnlyPrintInOrderAndAllAttachmentLinesFlowBeforePrivacyStatement() throws Exception {
        var loaded = new ArrayList<Integer>();
        var expected = new ArrayList<String>();
        byte[] bytes = BcarPdf.render(List.of(3, 1, 6), page -> {
            loaded.add(page);
            var values = new Properties();
            values.setProperty("t_patientSurname", "TestPage" + page);
            if (page == 6) {
                // Leave allergies unchecked. Its text must neither print nor block the selected sections.
                values.setProperty("mt_attAllergies", "Hidden月");
                for (String section : List.of("Medications", "AdditionalInfo")) {
                    var lines = IntStream.rangeClosed(1, 150).mapToObj(i -> section + "-" + i + "-é").toList();
                    expected.addAll(lines);
                    values.setProperty("c_att" + section, "X");
                    values.setProperty("mt_att" + section, String.join("\n", lines));
                }
            }
            return values;
        });
        assertThat(loaded).containsExactly(3, 1, 6);
        try (var document = Loader.loadPDF(bytes)) {
            assertThat(document.getNumberOfPages()).isGreaterThan(3);
            String text = new PDFTextStripper().getText(document);
            assertThat(text).containsSubsequence("TestPage3", "TestPage1", "Medications-1-é",
                    "AdditionalInfo-150-é", "Privacy Statement", "V5Z 3X7").doesNotContain("Hidden");
            assertThat(text.lines().filter(line -> line.endsWith("-é")).toList()).containsExactlyElementsOf(expected);
        }
    }

    @Test void pageOnePrintsRecordedUltrasoundGestationalAgeBetweenItsDates() throws Exception {
        byte[] pdf = BcarPdf.render(List.of(1), page -> {
            var values = new Properties();
            values.setProperty("d_datingUS", "01/05/2026");
            values.setProperty("t_GAByUS", "20w/3d");
            values.setProperty("d_EDDByUS", "15/09/2026");
            return values;
        });
        try (var document = Loader.loadPDF(pdf)) {
            assertThat(document.getNumberOfPages()).isOne();
            assertThat(new PDFTextStripper().getText(document))
                    .containsSubsequence("01/05/2026", "20w/3d", "15/09/2026")
                    .containsOnlyOnce("20w/3d");
        }
    }

    @Test void importedReferralHospitalRemainsWholeAndLinkedToItsBoxOnPageTwo() throws Exception {
        for (String hospital : List.of("          ", "WWWWWW", "Example Community Hospital")) {
            byte[] pdf = BcarPdf.render(List.of(2), page -> {
                var values = new Properties();
                values.setProperty("t_patientSurname", "Synthetic");
                values.setProperty("t_plannedBirthReferralHospital", hospital);
                values.setProperty("t_plannedBirthAt20Wks", "First");
                values.setProperty("t_plannedBirthAt36Wks", "Second");
                return values;
            });
            try (var document = Loader.loadPDF(pdf)) {
                assertThat(document.getNumberOfPages()).isOne();
                String text = new PDFTextStripper().getText(document);
                assertThat(text).contains("Synthetic", "First", "Second");
                if (!hospital.isBlank()) assertThat(text).containsOnlyOnce(hospital);
                if (!hospital.isBlank() && hospital.length() > 6) {
                    assertThat(text).contains("Referral hospital: " + hospital, "See above");
                } else {
                    assertThat(text).doesNotContain("Referral hospital:", "See above");
                }
            }
        }
    }

    @Test void longChartNamesRemainCompleteInBothPageOneBoxesAndEachSelectedHeader() throws Exception {
        String surname = "Rodriguez-Hernandez";
        String given = "Christodoulopoulos";
        byte[] bytes = BcarPdf.render(List.of(1, 2, 3, 6), page -> {
            var values = new Properties();
            values.setProperty("t_patientSurname", surname);
            values.setProperty("t_patientGivenName", given);
            if (page == 1) {
                values.setProperty("t_patientSurnameAtBirth", "Hernandez-Rodriguez");
                values.setProperty("t_patientPreferredName", "Alexandra-Catherine");
            }
            return values;
        });
        try (var document = Loader.loadPDF(bytes)) {
            assertThat(document.getNumberOfPages()).isEqualTo(4);
            var reader = new PDFTextStripper();
            for (int index = 1; index <= 4; index++) {
                reader.setStartPage(index);
                reader.setEndPage(index);
                String text = reader.getText(document).replaceAll("\\s+", "");
                assertThat(text).contains(surname, given);
                if (index == 1) {
                    assertThat(text).contains("Hernandez-Rodriguez", "Alexandra-Catherine");
                    assertThat(text.indexOf(surname)).isLessThan(text.lastIndexOf(surname));
                    assertThat(text.indexOf(given)).isLessThan(text.lastIndexOf(given));
                }
            }
        }
    }

    /** A text without room neither loses a word nor refuses the print: its box names a sign, and the text stands behind the form. */
    @ParameterizedTest
    @CsvSource({"1,t_patientSurname,200", "2,t_plannedBirthReferralHospital,255", "3,t_prenatalVisitComments42,192"})
    void shouldPrintTheCompleteText_onAnAddedSheet(int number, String field, int length) throws Exception {
        String answer = "FAKE" + "W".repeat(length);
        byte[] pdf = BcarPdf.render(List.of(number), page -> {
            var values = new Properties();
            values.setProperty("t_patientGivenName", "FAKE-GIVEN");
            values.setProperty("t_patientDOB", "1992-03-14");
            values.setProperty(field, answer);
            return values;
        });

        try (var document = Loader.loadPDF(pdf)) {
            assertThat(document.getNumberOfPages()).isEqualTo(2);
            // The name keeps its beginning, so that the pages of two patients can be told apart.
            assertThat(text(document, 1)).contains("(a)").doesNotContain("t_patientSurname".equals(field) ? "W".repeat(30) : "WWW");
            assertThat(text(document, 2).replaceAll("\\s+", "")).contains("BCAntenatalRecord2020—textthatcontinues", "FAKE-GIVEN", "Dateofbirth:1992-03-14", "(a)Page" + number, answer);
        }
    }

    @Test void shouldNameEveryLongText_withItsOwnSignAndPage() throws Exception {
        byte[] pdf = BcarPdf.render(List.of(3, 1), page -> {
            var values = new Properties();
            values.setProperty(page == 3 ? "t_prenatalVisitComments42" : "t_comments", ("FAKE note of page " + page + "\n").repeat(40).strip());
            return values;
        });

        try (var document = Loader.loadPDF(pdf)) {
            assertThat(text(document, 1)).contains("See (a) on the added page");
            assertThat(text(document, 2)).contains("See (b) on the added page");
            var added = new StringBuilder();
            for (int page = 3; page <= document.getNumberOfPages(); page++) added.append(text(document, page));
            assertThat(added.toString().split("FAKE note of page 3", -1)).hasSize(41);
            assertThat(added.toString().split("FAKE note of page 1", -1)).hasSize(41);
            assertThat(added).containsSubsequence("(a) Page 3", "(b) Page 1");
        }
    }

    private static String text(PDDocument document, int page) throws IOException {
        var reader = new PDFTextStripper();
        reader.setStartPage(page);
        reader.setEndPage(page);
        return reader.getText(document);
    }

    @Test void shouldRefuseTheWholePrint_whenACharacterIsMissing() {
        var requestedPages = List.of(1, 3);
        assertThatThrownBy(() -> BcarPdf.render(requestedPages, page -> {
            var values = new Properties();
            if (page == 3) values.setProperty("t_prenatalVisitComments42", "Subject 月");
            return values;
        })).isInstanceOf(RenderingFailure.class).hasMessage("UNSUPPORTED_CHARACTER");
    }

    @Test void rejectsInvalidRequestsAndAbortsOnReadFailure() {
        for (var pages : List.of(List.<Integer>of(), List.of(0), List.of(7), List.of(1, 1),
                List.of(1, 2, 3, 4, 5, 6, 7), java.util.Arrays.asList(1, null))) {
            assertThatThrownBy(() -> BcarPdf.render(pages, page -> new Properties()))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        var requestedPages = List.of(1);
        assertThatThrownBy(() -> BcarPdf.render(requestedPages, page -> { throw new SQLException(); }))
                .isInstanceOf(IllegalStateException.class).hasCauseInstanceOf(SQLException.class);
    }
}
