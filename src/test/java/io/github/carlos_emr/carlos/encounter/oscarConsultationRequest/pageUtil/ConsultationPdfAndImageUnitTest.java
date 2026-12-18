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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import javax.imageio.ImageIO;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Image;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Clean-room unit tests for {@link ImagePDFCreator} and {@link ConsultationPDFCreator}.
 *
 * @since 2026-12-18
 */
@DisplayName("ConsultationPDFCreator and ImagePDFCreator Clean-Room Unit Tests")
@Tag("unit")
@Tag("consultation")
class ConsultationPdfAndImageUnitTest {

    @Test
    void shouldScaleOversizedPngAndSupportRequestAttributes_inImagePdfCreator(@TempDir Path docDir)
            throws Exception {
        Path pngFile = docDir.resolve("oversized.png");
        BufferedImage large = new BufferedImage(1200, 1600, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = large.createGraphics();
        g.setColor(Color.LIGHT_GRAY);
        g.fillRect(0, 0, 1200, 1600);
        g.dispose();
        ImageIO.write(large, "png", pngFile.toFile());

        String previous = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setAttribute("imagePath", pngFile.toString());
            request.setAttribute("imageTitle", "FAKE Oversized");

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            new ImagePDFCreator(request, out).printPdf();
            try (PdfReader reader = new PdfReader(out.toByteArray())) {
                assertThat(reader.getNumberOfPages()).isEqualTo(1);
            }
        } finally {
            restoreProperty("DOCUMENT_DIR", previous);
        }
    }

    @Test
    void shouldRejectBlankDocumentDir_inImagePdfCreator(@TempDir Path docDir) throws Exception {
        Path pngFile = docDir.resolve("sample.png");
        ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "png", pngFile.toFile());

        String previous = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", "   ");
        try {
            assertThatThrownBy(() -> new ImagePDFCreator(
                    pngFile.toString(), "FAKE", new ByteArrayOutputStream()).printPdf())
                    .isInstanceOf(DocumentException.class);
        } finally {
            restoreProperty("DOCUMENT_DIR", previous);
        }
    }

    @Test
    void shouldEnforceSignaturePrecedence_suppressOverOverrideOverStoredId() {
        byte[] override = new byte[] {1, 2, 3};
        assertThat(ConsultationPDFCreator.shouldRenderSignature(true, override, "10")).isFalse();
        assertThat(ConsultationPDFCreator.shouldRenderSignature(false, override, null)).isTrue();
        assertThat(ConsultationPDFCreator.shouldRenderSignature(false, null, "42")).isTrue();
        assertThat(ConsultationPDFCreator.shouldRenderSignature(false, null, "   ")).isFalse();
        assertThat(ConsultationPDFCreator.shouldRenderSignature(false, new byte[0], null)).isFalse();
    }

    @Test
    void shouldVerifyOwnershipAndModuleType_inResolveSignatureBytes() {
        DigitalSignatureManager mgr = mock(DigitalSignatureManager.class);

        // Override wins without touching DigitalSignatureManager
        byte[] override = new byte[] {9, 8, 7};
        assertThat(ConsultationPDFCreator.resolveSignatureBytes(override, "bad", "42", null))
                .containsExactly(9, 8, 7);

        // Non-numeric ID fails closed
        assertThatThrownBy(() -> ConsultationPDFCreator.resolveSignatureBytes(null, "abc", "42", mgr))
                .isInstanceOf(ConsultationPDFCreator.SignatureRenderingException.class);

        // Wrong ModuleType fails closed
        DigitalSignature rxMeta = new DigitalSignature();
        rxMeta.setModuleType(ModuleType.PRESCRIPTION);
        rxMeta.setDemographicId(42);
        when(mgr.getDigitalSignatureMetadata(10)).thenReturn(rxMeta);
        assertThatThrownBy(() -> ConsultationPDFCreator.resolveSignatureBytes(null, "10", "42", mgr))
                .isInstanceOf(ConsultationPDFCreator.SignatureRenderingException.class);

        // Wrong demographic ID fails closed
        DigitalSignature wrongDemo = new DigitalSignature();
        wrongDemo.setModuleType(ModuleType.CONSULTATION);
        wrongDemo.setDemographicId(99);
        when(mgr.getDigitalSignatureMetadata(11)).thenReturn(wrongDemo);
        assertThatThrownBy(() -> ConsultationPDFCreator.resolveSignatureBytes(null, "11", "42", mgr))
                .isInstanceOf(ConsultationPDFCreator.SignatureRenderingException.class);

        // Empty stored image bytes fails closed
        DigitalSignature validMeta = new DigitalSignature();
        validMeta.setModuleType(ModuleType.CONSULTATION);
        validMeta.setDemographicId(42);
        when(mgr.getDigitalSignatureMetadata(12)).thenReturn(validMeta);
        DigitalSignature emptyFull = new DigitalSignature();
        emptyFull.setSignatureImage(new byte[0]);
        when(mgr.getDigitalSignature(12)).thenReturn(emptyFull);
        assertThatThrownBy(() -> ConsultationPDFCreator.resolveSignatureBytes(null, "12", "42", mgr))
                .isInstanceOf(ConsultationPDFCreator.SignatureRenderingException.class);

        // Valid stored consultation signature returns bytes
        DigitalSignature okFull = new DigitalSignature();
        okFull.setSignatureImage(new byte[] {4, 5, 6});
        when(mgr.getDigitalSignature(12)).thenReturn(okFull);
        assertThat(ConsultationPDFCreator.resolveSignatureBytes(null, "12", "42", mgr))
                .containsExactly(4, 5, 6);
    }

    @Test
    void shouldScaleSignatureWithinBounds_andFormatAppointmentTimeCorrectly() throws Exception {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(800, 300, BufferedImage.TYPE_INT_RGB), "png", png);
        Image scaled = ConsultationPDFCreator.createScaledSignatureImage(png.toByteArray());
        assertThat(scaled.getScaledWidth()).isLessThanOrEqualTo(200.1f);
        assertThat(scaled.getScaledHeight()).isLessThanOrEqualTo(60.1f);

        assertThat(ConsultationPDFCreator.formatAppointmentTime("3", "5", "PM")).isEqualTo("3:05 PM");
        assertThat(ConsultationPDFCreator.formatAppointmentTime("", "5", "PM")).isEmpty();
        assertThat(ConsultationPDFCreator.formatAppointmentTime(null, "5", "PM")).isEmpty();
        assertThat(ConsultationPDFCreator.formatAppointmentTime("25", "75", "PM")).isEqualTo("25:75 PM");
    }

    @Test
    void shouldSetErrorMessageOnRequest_whenReportSignaturePrintFailureCalled() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        ConsultationPDFCreator.SignatureRenderingException cause =
                new ConsultationPDFCreator.SignatureRenderingException("bad sig", null);

        DocumentException result = ConsultationPDFCreator.reportSignaturePrintFailure(request, cause);
        assertThat(result).hasCause(cause);
        assertThat(request.getAttribute("errorMessage"))
                .isEqualTo("The consultation request could not be printed because "
                        + "its stored signature could not be verified or rendered.");
    }

    @Test
    void shouldRejectPrintLetterOnRequestConstructor_andAllowUninstalledLogoWithoutOmission() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        ConsultationPDFCreator reqCreator = new ConsultationPDFCreator(request, new ByteArrayOutputStream());
        assertThatThrownBy(reqCreator::printLetter).isInstanceOf(IllegalStateException.class);

        ConsultationLetterDto dto = new ConsultationLetterDto(
                Locale.ENGLISH,
                new ConsultationLetterDto.Letterhead(
                        "FAKE Clinic", "", "", "", "FAKE Clinic", "1 Main", "Toronto", "ON", "M5V 1A1", "555-0100", ""),
                new ConsultationLetterDto.Request("1", "2026-12-18", null, "Cardiology", "", false, false),
                null,
                new ConsultationLetterDto.Patient(
                        "FAKE Patient", "123 St", "555-0111", "", "", "", "1985-05-05", "M",
                        "ON", "1112223334", "AB", "", "", "", "", "C1"),
                new ConsultationLetterDto.Clinical("FAKE reason", "", "", "", "", "", ""),
                new ConsultationLetterDto.Footer(true, "Dr. FAKE Ref", "12345", true, "Dr. FAKE MRP", ""),
                new ConsultationLetterDto.Images(false, null, true, null, null));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConsultationPDFCreator dtoCreator = new ConsultationPDFCreator(dto, out);
        Set<ConsultationPDFCreator.Omission> omissions = dtoCreator.printLetter();

        assertThat(omissions).isEmpty();
        try (PdfReader reader = new PdfReader(out.toByteArray())) {
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertThat(text).contains("Patient Will Book");
            assertThat(text).contains("Dr. FAKE Ref (12345)");
            assertThat(text).contains("Dr. FAKE MRP");
        }
    }

    private static void restoreProperty(String key, String previousValue) {
        if (previousValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previousValue);
        }
    }
}
