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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.apache.logging.log4j.Logger;
import org.openpdf.text.BadElementException;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfWriter;

/**
 * Converts a stored raster image (JPEG, PNG, GIF, BMP) or multi-page TIFF file
 * located inside {@code DOCUMENT_DIR} into a US Letter PDF document.
 *
 * <p>All paths are confined to {@code DOCUMENT_DIR} via {@link PathValidationUtils}
 * and image inputs are checked against file size, pixel dimension, total pixel, and
 * TIFF frame count bounds prior to decoding. An image over the pixel bounds is decoded at a
 * reduced size that fits them, and is refused only beyond the {@code MAX_SOURCE} bounds.
 * JPEG 2000 is refused: neither this class nor the fax preview has a reader for it.</p>
 *
 * @since 2026-12-19
 */
public class ImagePDFCreator {

    private static final Logger logger = MiscUtils.getLogger();

    /** A larger file is never read into memory whole. */
    private static final long MAX_EMBEDDED_FILE_BYTES = 50L * 1024L * 1024L;
    /** The most pixels that one decoded or embedded page may hold. */
    private static final int MAX_IMAGE_DIMENSION_PX = 16_384;
    private static final long MAX_IMAGE_TOTAL_PIXELS = 100_000_000L;
    /** The largest stored image: a 200-megapixel photograph, uncompressed. */
    private static final int MAX_SOURCE_DIMENSION_PX = 65_535;
    private static final long MAX_SOURCE_TOTAL_PIXELS = 200_000_000L;
    private static final long MAX_IMAGE_FILE_BYTES = MAX_SOURCE_TOTAL_PIXELS * 3L;
    private static final int MAX_TIFF_FRAMES = 500;
    private static final byte[] JPEG_2000_FILE = jpeg2000FileSignature();
    private static final byte[] JPEG_2000_CODESTREAM = {(byte) 0xFF, 0x4F, (byte) 0xFF, 0x51};

    @SuppressFBWarnings(
            value = "HARD_CODE_KEY",
            justification = "ISO/IEC 15444-1 JPEG 2000 file signature magic bytes, not a cryptographic key")
    private static byte[] jpeg2000FileSignature() {
        return new byte[] {0, 0, 0, 12, 'j', 'P', ' ', ' ', '\r', '\n', (byte) 0x87, '\n'};
    }

    private static final float PAGE_MARGIN_PT = 36f;
    private static final float HEADER_RESERVED_HEIGHT_PT = 28f;
    private static final String DOCUMENT_CREATOR = "CARLOS EMR";

    private final String imagePath;
    private final String imageTitle;
    private final OutputStream outputStream;

    /**
     * Creates a converter for a stored document image.
     *
     * @param imagePath  String path to the image file within {@code DOCUMENT_DIR}
     * @param imageTitle String optional human-readable title rendered on each page
     * @param os         OutputStream destination stream for the generated PDF
     */
    public ImagePDFCreator(String imagePath, String imageTitle, OutputStream os) {
        this.imagePath = imagePath;
        this.imageTitle = imageTitle;
        this.outputStream = os;
    }

    /**
     * Validates the image path and resource bounds, decodes the raster or TIFF image,
     * and writes a Letter-sized PDF document to the configured {@link OutputStream}.
     *
     * @throws IOException       if an underlying I/O error occurs while reading or writing
     * @throws DocumentException if the path is invalid or outside {@code DOCUMENT_DIR},
     *                           the image exceeds safety bounds, no renderable pages exist,
     *                           or OpenPDF fails to render the document
     */
    public void printPdf() throws IOException, DocumentException {
        if (outputStream == null) {
            throw new DocumentException("Output stream is required");
        }
        File validatedFile = resolveAndValidateImageFile();
        Path filePath = validatedFile.toPath();
        long fileSize = Files.size(filePath);
        if (fileSize <= 0L || fileSize > MAX_IMAGE_FILE_BYTES) {
            throw new DocumentException("Image file size is outside permitted bounds");
        }
        if (isJpeg2000(filePath)) {
            throw new UnsupportedImageFormatException(
                    imageTitle == null || imageTitle.isBlank() ? validatedFile.getName() : imageTitle.trim(), "JPEG 2000");
        }

        if (isTiffFile(validatedFile.getName())) {
            renderMultiPageTiff(validatedFile);
        } else {
            renderSingleRasterImage(validatedFile, fileSize);
        }
    }

    private static boolean isJpeg2000(Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            byte[] start = input.readNBytes(JPEG_2000_FILE.length);
            return Arrays.equals(start, JPEG_2000_FILE)
                    || Arrays.equals(Arrays.copyOf(start, JPEG_2000_CODESTREAM.length), JPEG_2000_CODESTREAM);
        }
    }

    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "DOCUMENT_DIR is resolved via PathValidationUtils.resolveConfiguredDirectory and imagePath is contained via PathValidationUtils.validateExistingPath")
    private File resolveAndValidateImageFile() throws DocumentException {
        if (imagePath == null || imagePath.isBlank()) {
            throw new DocumentException("Image path is required");
        }
        String configuredDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        if (configuredDocDir == null || configuredDocDir.isBlank()) {
            throw new DocumentException("Document directory is not configured");
        }

        final File validated;
        try {
            File allowedDir = PathValidationUtils.resolveConfiguredDirectory(configuredDocDir, "DOCUMENT_DIR");
            validated = PathValidationUtils.validateExistingPath(new File(imagePath), allowedDir);
        } catch (SecurityException e) {
            logger.error("Rejected image PDF conversion outside configured document directory");
            throw new DocumentException("Image path is outside the permitted document directory");
        }

        Path path = validated.toPath();
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            throw new DocumentException("Image file is not readable");
        }
        return validated;
    }

    private static boolean isTiffFile(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        return lower.endsWith(".tif") || lower.endsWith(".tiff");
    }

    private void renderMultiPageTiff(File tiffFile) throws IOException, DocumentException {
        Document document = null;
        int pagesWritten = 0;
        Throwable primaryFailure = null;
        ImageReader reader = null;

        try (ImageInputStream input = ImageIO.createImageInputStream(tiffFile)) {
            if (input == null) {
                throw new DocumentException("Unable to open image input stream for TIFF document");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new DocumentException("No TIFF image reader available");
            }
            reader = readers.next();
            reader.setInput(input, false, true);

            int frameCount = reader.getNumImages(true);
            if (frameCount <= 0) {
                throw new DocumentException("TIFF image contains no renderable frames");
            }
            if (frameCount > MAX_TIFF_FRAMES) {
                throw new DocumentException("TIFF image exceeds maximum permitted page count");
            }

            for (int frameIndex = 0; frameIndex < frameCount; frameIndex++) {
                BufferedImage decodedFrame = readWithinBounds(reader, frameIndex);
                if (decodedFrame == null) {
                    logger.warn("Skipping null TIFF frame at index {}", frameIndex);
                    continue;
                }
                validateDimensions(decodedFrame.getWidth(), decodedFrame.getHeight());
                Image pdfImage = toOpenPdfImage(decodedFrame);

                if (document == null) {
                    document = openLetterDocument();
                } else {
                    document.newPage();
                }
                appendPageContent(document, pdfImage, pagesWritten + 1, frameCount);
                pagesWritten++;
            }

            if (pagesWritten == 0) {
                throw new DocumentException("TIFF image produced zero renderable pages");
            }
        } catch (IOException | RuntimeException e) {
            primaryFailure = e;
            if (e instanceof IOException ioe) {
                throw ioe;
            }
            if (e instanceof DocumentException de) {
                throw de;
            }
            throw new DocumentException("Failed to render TIFF image to PDF");
        } finally {
            if (reader != null) {
                reader.dispose();
            }
            closeDocumentSafely(document, primaryFailure);
        }
    }

    private void renderSingleRasterImage(File imageFile, long fileSize) throws IOException, DocumentException {
        BufferedImage reduced = decodeUnlessEmbeddable(imageFile, fileSize);

        Image pdfImage;
        if (reduced != null) {
            pdfImage = toOpenPdfImage(reduced);
        } else {
            byte[] rawBytes = Files.readAllBytes(imageFile.toPath());
            try {
                pdfImage = Image.getInstance(rawBytes);
            } catch (IOException | RuntimeException e) {
                throw new DocumentException("Unable to decode image content for PDF conversion");
            }
        }
        validateDimensions(Math.round(pdfImage.getPlainWidth()), Math.round(pdfImage.getPlainHeight()));

        Document document = null;
        Throwable primaryFailure = null;
        try {
            document = openLetterDocument();
            appendPageContent(document, pdfImage, 1, 1);
        } catch (RuntimeException e) {
            primaryFailure = e;
            if (e instanceof DocumentException de) {
                throw de;
            }
            throw new DocumentException("Failed to write image PDF document");
        } finally {
            closeDocumentSafely(document, primaryFailure);
        }
    }

    /** Decodes an image that is too large to embed as it is stored; null when it can be embedded. */
    private static BufferedImage decodeUnlessEmbeddable(File imageFile, long fileSize)
            throws IOException, DocumentException {
        ImageReader reader = null;
        try (ImageInputStream input = ImageIO.createImageInputStream(imageFile)) {
            if (input == null) {
                throw new DocumentException("Unable to open image input stream");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new DocumentException("Unsupported or unreadable image format");
            }
            reader = readers.next();
            reader.setInput(input, true, true);
            if (fileSize <= MAX_EMBEDDED_FILE_BYTES && subsamplingFor(reader.getWidth(0), reader.getHeight(0)) == 1) {
                return null;
            }
            return readWithinBounds(reader, 0);
        } catch (IOException | DocumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new DocumentException("Unable to read image metadata or content");
        } finally {
            if (reader != null) {
                reader.dispose();
            }
        }
    }

    private static BufferedImage readWithinBounds(ImageReader reader, int index) throws IOException, DocumentException {
        int step = subsamplingFor(reader.getWidth(index), reader.getHeight(index));
        ImageReadParam param = reader.getDefaultReadParam();
        param.setSourceSubsampling(step, step, 0, 0);
        return reader.read(index, param);
    }

    /** The smallest step at which every step-th row and column keeps the decoded image within its bounds. */
    private static int subsamplingFor(int width, int height) throws DocumentException {
        if (width <= 0 || height <= 0) {
            throw new DocumentException("Image dimensions must be positive");
        }
        if (width > MAX_SOURCE_DIMENSION_PX || height > MAX_SOURCE_DIMENSION_PX
                || (long) width * height > MAX_SOURCE_TOTAL_PIXELS) {
            throw new DocumentException("Image dimensions exceed maximum permitted bounds");
        }
        int step = 1;
        while (!fitsBounds(Math.ceilDiv(width, step), Math.ceilDiv(height, step))) {
            step++;
        }
        return step;
    }

    private static boolean fitsBounds(int width, int height) {
        return width <= MAX_IMAGE_DIMENSION_PX && height <= MAX_IMAGE_DIMENSION_PX
                && (long) width * height <= MAX_IMAGE_TOTAL_PIXELS;
    }

    private static void validateDimensions(int width, int height) throws DocumentException {
        if (width <= 0 || height <= 0) {
            throw new DocumentException("Image dimensions must be positive");
        }
        if (!fitsBounds(width, height)) {
            throw new DocumentException("Image dimensions exceed maximum permitted bounds");
        }
    }

    private static Image toOpenPdfImage(BufferedImage frame) throws IOException, DocumentException {
        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        // PNG holds no CMYK and has no writer for it; such a frame is drawn again in RGB.
        if (!ImageIO.write(frame, "png", pngOut) && !ImageIO.write(inRgb(frame), "png", pngOut)) {
            throw new DocumentException("Unable to encode image frame for PDF embedding");
        }
        try {
            return Image.getInstance(pngOut.toByteArray());
        } catch (BadElementException e) {
            throw new DocumentException("Unable to construct PDF image element from decoded frame");
        }
    }

    private static BufferedImage inRgb(BufferedImage frame) {
        BufferedImage rgb = new BufferedImage(frame.getWidth(), frame.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D canvas = rgb.createGraphics();
        try {
            canvas.drawImage(frame, 0, 0, null);
        } finally {
            canvas.dispose();
        }
        return rgb;
    }

    private Document openLetterDocument() throws DocumentException {
        Document document = new Document(
                PageSize.LETTER, PAGE_MARGIN_PT, PAGE_MARGIN_PT, PAGE_MARGIN_PT, PAGE_MARGIN_PT);
        PdfWriter.getInstance(document, outputStream);
        document.addCreator(DOCUMENT_CREATOR);
        if (imageTitle != null && !imageTitle.isBlank()) {
            document.addTitle(imageTitle.trim());
        }
        document.open();
        return document;
    }

    private void appendPageContent(Document document, Image pdfImage, int pageNumber, int totalPages)
            throws DocumentException {
        boolean hasHeader = imageTitle != null && !imageTitle.isBlank();
        float reservedHeaderHeight = 0f;
        if (hasHeader) {
            Font headerFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 10, Font.NORMAL, Color.DARK_GRAY);
            String headerText = totalPages > 1
                    ? imageTitle.trim() + " (" + pageNumber + " / " + totalPages + ")"
                    : imageTitle.trim();
            Paragraph header = PdfFonts.paragraph(headerText, headerFont);
            header.setAlignment(Element.ALIGN_LEFT);
            header.setSpacingAfter(8f);
            document.add(header);
            int estimatedLines = Math.max(1, (int) Math.ceil(headerText.length() / 75.0));
            reservedHeaderHeight = Math.min(200f, HEADER_RESERVED_HEIGHT_PT + (estimatedLines - 1) * 14f);
        }

        float printableWidth = PageSize.LETTER.getWidth() - (PAGE_MARGIN_PT * 2f);
        float printableHeight = Math.max(
                72f,
                PageSize.LETTER.getHeight() - (PAGE_MARGIN_PT * 2f) - reservedHeaderHeight);
        pdfImage.scaleToFit(printableWidth, printableHeight);
        pdfImage.setAlignment(Element.ALIGN_CENTER);
        document.add(pdfImage);
    }

    private static void closeDocumentSafely(Document document, Throwable primaryFailure) {
        if (document == null || !document.isOpen()) {
            return;
        }
        try {
            document.close();
        } catch (RuntimeException closeError) {
            if (primaryFailure != null) {
                primaryFailure.addSuppressed(closeError);
            } else {
                throw closeError;
            }
        }
    }
}
