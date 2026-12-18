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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.Locale;
import java.util.Set;
import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Pure black-box PDFBox Unicode rendering tests for {@link ConsultationPDFCreator}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
class ConsultationPdfUnicodeUnitTest {

    @Test
    void shouldPreserveCjkAndAccentedUnicodeGlyphsAndOmitFaxFooter_whenPrintingDtoLetter() throws Exception {
        byte[] sigPng = samplePng(40, 20);
        ConsultationLetterDto letter = buildLetter(true, sigPng, true, null, null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Set<ConsultationPDFCreator.Omission> omissions = new ConsultationPDFCreator(letter, out).printLetter();

        // Requested logo with absent logoFile and null bytes must NOT report Omission.LOGO.
        assertThat(omissions).isEmpty();

        try (PDDocument pdf = Loader.loadPDF(out.toByteArray())) {
            assertThat(pdf.getNumberOfPages()).isGreaterThanOrEqualTo(1);
            String text = new PDFTextStripper().getText(pdf);
            assertThat(text).contains("Clinique Montréal");
            assertThat(text).contains("患者姓名 測試");
            assertThat(text).contains("臨床症狀 頭痛");
            assertThat(text).contains("3:05 PM");
            assertThat(text).contains("Dr. Referrer (12345)");
            assertThat(text).doesNotContain("received this telecopy in error");
        }
    }

    @Test
    void shouldGuardConstructionModes_whenInvokingWrongPrintMethod() {
        ConsultationLetterDto letter = buildLetter(false, null, false, null, null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        ConsultationPDFCreator dtoCreator = new ConsultationPDFCreator(letter, out);
        assertThatThrownBy(() -> dtoCreator.printPdf(new LoggedInInfo()))
                .isInstanceOf(IllegalStateException.class);

        ConsultationPDFCreator reqCreator = new ConsultationPDFCreator(new MockHttpServletRequest(), out);
        assertThatThrownBy(reqCreator::printLetter)
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRenderWideBannerLogoWithoutOmission_whenSuppliedValidLogoBytes() throws Exception {
        byte[] wideBanner = samplePng(800, 120);
        ConsultationLetterDto letter = buildLetter(false, null, true, new File("/nonexistent/logo.png"), wideBanner);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Set<ConsultationPDFCreator.Omission> omissions = new ConsultationPDFCreator(letter, out).printLetter();

        assertThat(omissions).isEmpty();
        try (PDDocument pdf = Loader.loadPDF(out.toByteArray())) {
            assertThat(pdf.getNumberOfPages()).isGreaterThanOrEqualTo(1);
        }
    }

    private static ConsultationLetterDto buildLetter(
            boolean sigRequested, byte[] sigBytes, boolean logoRequested, File logoFile, byte[] logoBytes) {
        return new ConsultationLetterDto(
                Locale.ENGLISH,
                new ConsultationLetterDto.Letterhead(
                        "Clinique Montréal", "100 Rue Sainte-Catherine", "514-555-0100", "514-555-0101",
                        "Clinique Montréal", "100 Rue Sainte-Catherine", "Montréal", "QC", "H3B 1A1",
                        "514-555-0100", "514-555-0101"),
                new ConsultationLetterDto.Request(
                        "0", "2026-12-18", "1", "Neurology", "Bring prior MRI", true, false),
                new ConsultationLetterDto.Specialist(
                        "Dr. José García", "514-555-0199", "514-555-0198", "200 Ave<br/>Montréal&nbsp;QC"),
                new ConsultationLetterDto.Patient(
                        "患者姓名 測試", "300 Blvd", "514-555-0111", "514-555-0112", "514-555-0113",
                        "test@example.invalid", "1975-06-10", "M", "QC", "9876543210", "01",
                        "2027-02-01", "3", "5", "PM", "CH-42"),
                new ConsultationLetterDto.Clinical(
                        "FAKE referral reason", "臨床症狀 頭痛", "Hypertension", "ASA 81mg", "Penicillin",
                        "", ""),
                new ConsultationLetterDto.Footer(
                        true, "Dr. Referrer", "12345", true, "Dr. Family", ""),
                new ConsultationLetterDto.Images(
                        sigRequested, sigBytes, logoRequested, logoFile, logoBytes));
    }

    private static byte[] samplePng(int width, int height) throws Exception {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.DARK_GRAY);
        g.fillRect(0, 0, width, height);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }
}
