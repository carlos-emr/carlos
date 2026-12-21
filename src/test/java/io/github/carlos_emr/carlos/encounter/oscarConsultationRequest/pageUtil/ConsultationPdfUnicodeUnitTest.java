/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.util.Locale;
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Black-box PDFBox verification of Unicode, accented Latin, and CJK glyph rendering
 * through {@link ConsultationPDFCreator#printLetter()}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("Consultation PDF Unicode and CJK rendering")
class ConsultationPdfUnicodeUnitTest {

    @Test
    void shouldPreserveAccentedAndCjkGlyphs_whenRenderingDtoLetter() throws Exception {
        ConsultationLetterDto letter = new ConsultationLetterDto(
                Locale.ENGLISH,
                new ConsultationLetterDto.Letterhead(
                        "Clinique Santé Montréal 醫療中心",
                        "100 Rue Saint-François",
                        "555-0100",
                        "555-0101",
                        "Clinique Santé Montréal",
                        "100 Rue Saint-François",
                        "Montréal",
                        "QC",
                        "H2Y 1A1",
                        "555-0100",
                        "555-0101"),
                new ConsultationLetterDto.Request(
                        "0", "2026-12-19", "1", "Cardiologie 心臟科", "Répondre par télécopieur", true, false),
                new ConsultationLetterDto.Specialist(
                        "Dr. Renée Côté 陳醫生", "555-0190", "555-0191", "200 Ave Université<br/>Montréal"),
                new ConsultationLetterDto.Patient(
                        "Élodie Tremblay 王小明",
                        "300 Boul René-Lévesque",
                        "555-0120",
                        "555-0121",
                        "555-0122",
                        "fake.unicode@example.invalid",
                        "1985-06-14",
                        "F",
                        "QC",
                        "1234567890",
                        "AA",
                        "2027-02-10",
                        "4",
                        "5",
                        "PM",
                        "CH-UNICODE-1"),
                new ConsultationLetterDto.Clinical(
                        "Évaluation cardiaque 心臟評估",
                        "Antécédents médicaux 臨床摘要",
                        "Hypertension 高血壓",
                        "Médicaments actuels 藥物清單",
                        "Pénicilline 青黴素過敏",
                        "Problèmes concomitants 併發症",
                        "Médication courante 目前用藥"),
                new ConsultationLetterDto.Footer(
                        true, "Dr. José Núñez 李醫師", "777888", true, "Dr. Chloé Gagnon 張醫師", "999000"),
                new ConsultationLetterDto.Images(false, null, false, null, null));

        ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
        Set<ConsultationPDFCreator.Omission> omissions = new ConsultationPDFCreator(letter, pdfOut).printLetter();

        assertThat(omissions).isEmpty();
        try (PDDocument doc = Loader.loadPDF(pdfOut.toByteArray())) {
            assertThat(doc.getNumberOfPages()).isGreaterThanOrEqualTo(1);
            String extracted = new PDFTextStripper().getText(doc);
            assertThat(extracted)
                    .contains("Clinique Santé Montréal 醫療中心")
                    .contains("Dr. Renée Côté 陳醫生")
                    .contains("Élodie Tremblay 王小明")
                    .contains("Évaluation cardiaque 心臟評估")
                    .contains("Antécédents médicaux 臨床摘要")
                    .contains("Hypertension 高血壓")
                    .contains("Médicaments actuels 藥物清單")
                    .contains("Pénicilline 青黴素過敏")
                    .contains("Dr. José Núñez 李醫師")
                    .contains("Dr. Chloé Gagnon 張醫師")
                    .contains("4:05 PM")
                    .doesNotContain("telecopy in error");
        }
    }

    @Test
    void shouldRenderSingleCharacterClinicalFields_whenContentIsOneChar() throws Exception {
        ConsultationLetterDto letter = new ConsultationLetterDto(
                Locale.ENGLISH,
                new ConsultationLetterDto.Letterhead(
                        "FAKE Clinic", "1 FAKE Way", "555-0100", "555-0101",
                        "FAKE Clinic", "1 FAKE Way", "Toronto", "ON", "M5V 1A1", "555-0100", "555-0101"),
                new ConsultationLetterDto.Request("0", "2026-12-19", "2", "General", "", false, false),
                new ConsultationLetterDto.Specialist("Dr. FAKE One", "555-0102", "555-0103", "2 FAKE Way"),
                new ConsultationLetterDto.Patient(
                        "FAKE Patient", "3 FAKE St", "555-0104", "", "", "",
                        "1990-01-01", "M", "ON", "1112223334", "AB", "2027-01-05", "9", "0", "AM", "C1"),
                new ConsultationLetterDto.Clinical("R", "A", "B", "C", "D", "", ""),
                new ConsultationLetterDto.Footer(false, "", "", false, "", ""),
                new ConsultationLetterDto.Images(false, null, false, null, null));

        ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
        new ConsultationPDFCreator(letter, pdfOut).printLetter();

        try (PDDocument doc = Loader.loadPDF(pdfOut.toByteArray())) {
            String extracted = new PDFTextStripper().getText(doc);
            assertThat(extracted)
                    .contains("Pertinent Clinical Information:")
                    .contains("Significant Concurrent Problems:")
                    .contains("Current Medications:")
                    .contains("Allergies:")
                    .contains("9:00 AM");
        }
    }
}
