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

import io.github.carlos_emr.CarlosProperties;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openpdf.text.DocumentException;

/**
 * Unit tests for {@link ImagePDFCreator} covering path confinement, format validation,
 * Unicode titles, and multi-page TIFF rendering.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("ImagePDFCreator clean-room unit tests")
class ImagePDFCreatorUnitTest {

    @Test
    void shouldThrowDocumentException_whenDocumentDirNotConfigured(@TempDir Path dir) throws Exception {
        Path png = dir.resolve("img.png");
        writeImage(png, "png", 20, 20);
        String previous = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        try {
            assertThatThrownBy(() -> new ImagePDFCreator(png.toString(), "FAKE", new ByteArrayOutputStream()).printPdf())
                    .isInstanceOf(DocumentException.class)
                    .hasMessageNotContaining(png.toString());
        } finally {
            restoreDocDir(previous);
        }
    }

    @Test
    void shouldThrowSafeDocumentException_whenPathEscapesDocumentDir(@TempDir Path root) throws Exception {
        Path docDir = Files.createDirectories(root.resolve("docs"));
        Path outside = Files.createDirectories(root.resolve("secret"));
        Path outsideImg = outside.resolve("leak.png");
        writeImage(outsideImg, "png", 16, 16);

        String previous = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try {
            String traversal = docDir.resolve("../secret/leak.png").toString();
            assertThatThrownBy(() -> new ImagePDFCreator(traversal, "FAKE", new ByteArrayOutputStream()).printPdf())
                    .isInstanceOf(DocumentException.class)
                    .hasMessageNotContaining("secret")
                    .hasMessageNotContaining("leak.png");
        } finally {
            restoreDocDir(previous);
        }
    }

    @Test
    void shouldThrowDocumentException_whenImagePayloadIsCorrupt(@TempDir Path docDir) throws Exception {
        Path corrupt = docDir.resolve("corrupt.png");
        Files.writeString(corrupt, "not-valid-image-bytes", StandardCharsets.UTF_8);

        String previous = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try {
            assertThatThrownBy(() -> new ImagePDFCreator(corrupt.toString(), "FAKE", new ByteArrayOutputStream()).printPdf())
                    .isInstanceOf(DocumentException.class);
        } finally {
            restoreDocDir(previous);
        }
    }

    @Test
    void shouldRenderJpegWithUnicodeTitle_whenInsideDocumentDir(@TempDir Path docDir) throws Exception {
        Path jpeg = docDir.resolve("scan.jpg");
        writeImage(jpeg, "jpg", 800, 600);

        String previous = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            new ImagePDFCreator(jpeg.toString(), "FAKE Rapport Échographie 影像", out).printPdf();
            try (PDDocument pdf = Loader.loadPDF(out.toByteArray())) {
                assertThat(pdf.getNumberOfPages()).isEqualTo(1);
                assertThat(pdf.getDocumentInformation().getCreator()).isEqualTo("CARLOS EMR");
                String text = new PDFTextStripper().getText(pdf);
                assertThat(text).contains("FAKE Rapport Échographie 影像");
            }
        } finally {
            restoreDocDir(previous);
        }
    }

    @Test
    void shouldRenderEveryTiffFrameWithHeader_whenTiffHasThreePages(@TempDir Path docDir) throws Exception {
        Path tiff = docDir.resolve("three-pages.TIF");
        writeMultiPageTiff(tiff, 3);

        String previous = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            new ImagePDFCreator(tiff.toString(), "FAKE Multi TIFF", out).printPdf();
            try (PDDocument pdf = Loader.loadPDF(out.toByteArray())) {
                assertThat(pdf.getNumberOfPages()).isEqualTo(3);
                for (int page = 1; page <= 3; page++) {
                    PDFTextStripper stripper = new PDFTextStripper();
                    stripper.setStartPage(page);
                    stripper.setEndPage(page);
                    assertThat(stripper.getText(pdf)).contains("FAKE Multi TIFF");
                }
            }
        } finally {
            restoreDocDir(previous);
        }
    }

    private static void writeImage(Path path, String format, int width, int height) throws Exception {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.LIGHT_GRAY);
        g.fillRect(0, 0, width, height);
        g.dispose();
        ImageIO.write(img, format, path.toFile());
    }

    private static void writeMultiPageTiff(Path target, int pages) throws Exception {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("tiff");
        assertThat(writers.hasNext()).isTrue();
        ImageWriter writer = writers.next();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(target.toFile())) {
            writer.setOutput(ios);
            writer.prepareWriteSequence(null);
            for (int i = 0; i < pages; i++) {
                BufferedImage img = new BufferedImage(32, 24, BufferedImage.TYPE_INT_RGB);
                writer.writeToSequence(new IIOImage(img, null, null), null);
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
    }

    private static void restoreDocDir(String previous) {
        if (previous == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previous);
        }
    }
}
