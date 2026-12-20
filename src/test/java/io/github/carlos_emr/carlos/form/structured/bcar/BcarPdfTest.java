/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.bcar;

import io.github.carlos_emr.carlos.form.util.JasperTextGuard.RenderingFailure;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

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

    @Test void oversizedIdentityStillRefusesAnIncompleteOrUnreadablePrint() {
        var requested = List.of(1);
        assertThatThrownBy(() -> BcarPdf.render(requested, page -> {
            var values = new Properties();
            values.setProperty("t_patientSurname", "W".repeat(200));
            return values;
        })).isInstanceOf(RenderingFailure.class).hasMessage("TEXT_OVERFLOW");
    }

    @Test void anOverlongHospitalNameCannotShrinkBelowTheClinicalMinimum() {
        var requestedPages = List.of(2);
        assertThatThrownBy(() -> BcarPdf.render(requestedPages, page -> {
            var values = new Properties();
            values.setProperty("t_plannedBirthReferralHospital", "W".repeat(255));
            return values;
        })).isInstanceOf(RenderingFailure.class).hasMessage("TEXT_OVERFLOW");
    }

    @Test void unsupportedGlyphOrClippedFixedFieldAbortsEntireExportWithoutRepeatingClinicalText() {
        for (String value : List.of("Subject 月", "lookback".repeat(24))) {
            var requestedPages = List.of(1, 3);
            assertThatThrownBy(() -> BcarPdf.render(requestedPages, page -> {
                var values = new Properties();
                if (page == 3) values.setProperty("t_prenatalVisitComments42", value);
                return values;
            })).isInstanceOf(RenderingFailure.class)
                    .hasMessage(value.contains("月") ? "UNSUPPORTED_CHARACTER" : "TEXT_OVERFLOW");
        }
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
