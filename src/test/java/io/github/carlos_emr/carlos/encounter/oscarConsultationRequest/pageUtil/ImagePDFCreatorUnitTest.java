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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.withinPercentage;

import io.github.carlos_emr.CarlosProperties;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HexFormat;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

    @ParameterizedTest
    @CsvSource({"C", "RCR"})
    void shouldRenderCmykTiffPages_inTheirOwnColour(String pages, @TempDir Path docDir) throws Exception {
        Path tiff = docDir.resolve("cmyk.tif");
        writeTiff(tiff, 40, 30, pages);

        try (PDDocument pdf = convert(docDir, tiff)) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(pages.length());
            for (int page = 0; page < pages.length(); page++) {
                Color middle = new Color(new PDFRenderer(pdf).renderImage(page).getRGB(306, 300));
                boolean cyan = middle.getRed() < 100 && middle.getBlue() > 150;
                assertThat(cyan).as("page %d is %s", page + 1, middle).isEqualTo(pages.charAt(page) == 'C');
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"wide.png, 20000, 400", "wide.jpg, 20000, 400", "long-fax.tif, 1728, 17000", "photo.png, 12032, 9024"})
    void shouldRenderAReducedImage_whenItHasTooManyPixels(String name, int width, int height, @TempDir Path docDir)
            throws Exception {
        Path stored = docDir.resolve(name);
        BufferedImage image = new BufferedImage(width, height,
                name.endsWith("jpg") ? BufferedImage.TYPE_BYTE_GRAY : BufferedImage.TYPE_BYTE_BINARY);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(width / 2, 0, width - width / 2, height);
        g.dispose();
        String extension = name.substring(name.lastIndexOf('.') + 1);
        assertThat(ImageIO.write(image, "tif".equals(extension) ? "tiff" : extension, stored.toFile())).isTrue();

        try (PDDocument pdf = convert(docDir, stored)) {
            PDImageXObject drawn = onlyImage(pdf);
            assertThat(drawn.getWidth()).isLessThanOrEqualTo(16_384);
            assertThat(drawn.getHeight()).isLessThanOrEqualTo(16_384);
            assertThat((long) drawn.getWidth() * drawn.getHeight()).isBetween(1L, 100_000_000L);
            assertThat((double) drawn.getWidth() / drawn.getHeight())
                    .isCloseTo((double) width / height, withinPercentage(2));
            BufferedImage page = new PDFRenderer(pdf).renderImage(0);
            assertThat(darkestIn(page, 290)).as("the black left half").isGreaterThan(200);
            assertThat(darkestIn(page, 322)).as("the white right half").isLessThan(20);
        }
    }

    @Test
    void shouldRenderAPageScan_whenItsFileIsLargerThanFiftyMegabytes(@TempDir Path docDir) throws Exception {
        Path tiff = docDir.resolve("uncompressed.tif");
        writeTiff(tiff, 5000, 3600, "R");
        assertThat(Files.size(tiff)).isGreaterThan(50L * 1024 * 1024);

        try (PDDocument pdf = convert(docDir, tiff)) {
            assertThat(onlyImage(pdf).getWidth()).isEqualTo(5000);
        }
    }

    @Test
    void shouldRefuseAnImage_beyondTheLargestStoredSize(@TempDir Path docDir) throws Exception {
        Path png = docDir.resolve("endless.png");
        writeImage(png, "png", 70_000, 4);

        assertThatThrownBy(() -> convert(docDir, png)).isInstanceOf(DocumentException.class).hasMessageContaining("exceed");
    }

    @ParameterizedTest
    @CsvSource({"0000000C6A5020200D0A870A00000014667479706A7032", "FF4FFF51002F0000"})
    void shouldNameTheFormatButNotTheDocument_whenTheImageIsJpeg2000(String start, @TempDir Path docDir) throws Exception {
        Path jp2 = docDir.resolve("scan.jp2");
        Files.write(jp2, HexFormat.of().parseHex(start));

        assertThatThrownBy(() -> convert(docDir, jp2)).isInstanceOf(DocumentException.class)
                .hasMessageContaining("JPEG 2000").hasMessageNotContaining("FAKE");
    }

    private static PDDocument convert(Path docDir, Path stored) throws Exception {
        String previous = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            new ImagePDFCreator(stored.toString(), "FAKE scan", out).printPdf();
            return Loader.loadPDF(out.toByteArray());
        } finally {
            restoreDocDir(previous);
        }
    }

    private static PDImageXObject onlyImage(PDDocument pdf) throws Exception {
        assertThat(pdf.getNumberOfPages()).isEqualTo(1);
        PDResources resources = pdf.getPage(0).getResources();
        return (PDImageXObject) resources.getXObject(resources.getXObjectNames().iterator().next());
    }

    /** How dark, from 0 to 255, the darkest point of a column of the drawn page is. */
    private static int darkestIn(BufferedImage page, int column) {
        int darkest = 0;
        for (int y = 0; y < page.getHeight(); y++) {
            darkest = Math.max(darkest, 255 - new Color(page.getRGB(column, y)).getGreen());
        }
        return darkest;
    }

    /** An uncompressed TIFF with one page for each letter: R is a grey RGB page, C a cyan page stored as CMYK. */
    private static void writeTiff(Path target, int width, int height, String pages) throws Exception {
        try (FileChannel file = FileChannel.open(target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            file.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
                    .put((byte) 'I').put((byte) 'I').putShort((short) 42).putInt(8).flip());
            for (int page = 0; page < pages.length(); page++) {
                boolean cmyk = pages.charAt(page) == 'C';
                int samples = cmyk ? 4 : 3;
                int start = (int) file.position();
                int bits = start + 2 + 9 * 12 + 4;
                int pixels = bits + samples * 2;
                int end = pixels + width * height * samples;
                end += end % 2;
                ByteBuffer directory = ByteBuffer.allocate(pixels - start).order(ByteOrder.LITTLE_ENDIAN).putShort((short) 9);
                int[][] fields = {{256, width}, {257, height}, {258, bits}, {259, 1}, {262, cmyk ? 5 : 2}, {273, pixels},
                        {277, samples}, {278, height}, {279, width * height * samples}};
                for (int[] field : fields) {
                    boolean isShort = field[0] == 258 || field[0] == 259 || field[0] == 262 || field[0] == 277;
                    directory.putShort((short) field[0]).putShort((short) (isShort ? 3 : 4))
                            .putInt(field[0] == 258 ? samples : 1).putInt(field[1]);
                }
                directory.putInt(page + 1 < pages.length() ? end : 0);
                for (int sample = 0; sample < samples; sample++) {
                    directory.putShort((short) 8);
                }
                file.write(directory.flip());
                byte[] row = new byte[width * samples];
                for (int i = 0; i < row.length; i++) {
                    row[i] = (byte) (cmyk ? (i % 4 == 0 ? 255 : 0) : 180);
                }
                for (int y = 0; y < height; y++) {
                    file.write(ByteBuffer.wrap(row));
                }
                file.position(end);
            }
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
