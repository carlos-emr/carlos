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

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Iterator;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.logging.log4j.Logger;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.pdf.PdfWriter;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Converts standard raster image files (JPEG, PNG, GIF, BMP) and multi-page TIFF files
 * confined to {@code DOCUMENT_DIR} into Letter-sized PDF documents.
 *
 * <p>Enforces path confinement via {@link PathValidationUtils} and strict file-size, pixel,
 * and frame-count limits prior to raster decoding to prevent decompression-bomb DoS.</p>
 *
 * @since 2026-12-18
 */
public class ImagePDFCreator {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private static final long MAX_FILE_BYTES = 50L * 1024L * 1024L;
    private static final int MAX_DIMENSION_PX = 20_000;
    private static final long MAX_TOTAL_PIXELS = 100_000_000L;
    private static final int MAX_TIFF_PAGES = 200;
    private static final float MAX_IMAGE_WIDTH_PT = 500f;
    private static final float MAX_IMAGE_HEIGHT_PT = 700f;
    private static final float IMAGE_OFFSET_X = 20f;
    private static final float IMAGE_OFFSET_Y = 20f;
    private static final String PDF_CREATOR = "CARLOS EMR";

    private final String imagePath;
    private final String imageTitle;
    private final OutputStream outputStream;

    /**
     * Constructs an image-to-PDF converter for a document stored in {@code DOCUMENT_DIR}.
     *
     * @param imagePath  filesystem path to the source image
     * @param imageTitle display caption used on multi-page TIFF pages
     * @param os         destination PDF output stream
     */
    public ImagePDFCreator(String imagePath, String imageTitle, OutputStream os) {
        this.imagePath = imagePath;
        this.imageTitle = imageTitle;
        this.outputStream = os;
    }

    /**
     * Validates, decodes, and writes the image into a Letter-sized PDF on the configured stream.
     *
     * @throws IOException       if an underlying I/O error occurs
     * @throws DocumentException if the path is invalid, bounds are exceeded, or no page can be rendered
     */
    @SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification = "ASCII lowercase check of image filename extension (.tif/.tiff)")
    public void printPdf() throws IOException, DocumentException {
        if (outputStream == null) {
            throw new DocumentException("Output stream is required");
        }
        File validatedFile = resolveAndValidateImageFile();
        validateFileSize(validatedFile);

        String lowerName = validatedFile.getName().toLowerCase(Locale.ROOT);
        boolean isTiff = lowerName.endsWith(".tif") || lowerName.endsWith(".tiff");

        Document document = new Document(PageSize.LETTER);
        PdfWriter writer = PdfWriter.getInstance(document, outputStream);
        document.addCreator(PDF_CREATOR);

        int pagesWritten = 0;
        Throwable primaryError = null;
        try {
            if (isTiff) {
                pagesWritten = renderTiff(validatedFile, document, writer);
            } else {
                pagesWritten = renderSingleImage(validatedFile, document, writer);
            }
            if (pagesWritten == 0) {
                throw new DocumentException("Image produced no renderable PDF pages");
            }
        } catch (IOException | DocumentException ex) {
            primaryError = ex;
            throw ex;
        } catch (RuntimeException ex) {
            primaryError = ex;
            throw new DocumentException("Failed to render image PDF");
        } finally {
            closeSafely(document, writer, primaryError != null || pagesWritten == 0);
        }
    }

    private File resolveAndValidateImageFile() throws DocumentException {
        if (imagePath == null || imagePath.isBlank()) {
            throw new DocumentException("Invalid image path");
        }
        String documentDirProp = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        if (documentDirProp == null || documentDirProp.isBlank()) {
            throw new DocumentException("DOCUMENT_DIR is not configured");
        }
        File documentDir = new File(documentDirProp);
        try {
            return PathValidationUtils.validateExistingPath(new File(imagePath), documentDir);
        } catch (SecurityException ex) {
            LOGGER.error("Rejected image PDF path outside DOCUMENT_DIR (cause={})", ex.getClass().getName());
            throw new DocumentException("Invalid image path");
        }
    }

    private static void validateFileSize(File file) throws DocumentException {
        long length = file.length();
        if (length <= 0L) {
            throw new DocumentException("Image file is empty");
        }
        if (length > MAX_FILE_BYTES) {
            throw new DocumentException("Image file exceeds maximum permitted size");
        }
    }

    private int renderTiff(File validatedFile, Document document, PdfWriter writer)
            throws IOException, DocumentException {
        int pagesWritten = 0;
        Font captionFont = PdfFonts.getFont(FontFactory.HELVETICA, 12f);
        String safeTitle = imageTitle == null ? "" : imageTitle;

        try (ImageInputStream input = ImageIO.createImageInputStream(validatedFile)) {
            if (input == null) {
                throw new DocumentException("Unable to open TIFF image stream");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new DocumentException("No TIFF image reader available");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int numPages = reader.getNumImages(true);
                if (numPages <= 0 || numPages > MAX_TIFF_PAGES) {
                    throw new DocumentException("Unsupported TIFF page count");
                }
                for (int pageIndex = 0; pageIndex < numPages; pageIndex++) {
                    validateImageDimensions(reader.getWidth(pageIndex), reader.getHeight(pageIndex));
                    BufferedImage frame = reader.read(pageIndex);
                    if (frame == null) {
                        LOGGER.warn("Skipping unreadable TIFF frame index={}", pageIndex);
                        continue;
                    }
                    Image pdfImage = Image.getInstance(frame, null);
                    scaleAndPosition(pdfImage);

                    if (!document.isOpen()) {
                        document.open();
                    } else {
                        document.newPage();
                    }
                    pagesWritten++;
                    String caption = safeTitle + " - page " + pagesWritten;
                    document.add(PdfFonts.paragraph(caption, captionFont));
                    writer.getDirectContent().addImage(pdfImage);
                }
            } finally {
                reader.dispose();
            }
        }
        return pagesWritten;
    }

    private int renderSingleImage(File validatedFile, Document document, PdfWriter writer)
            throws IOException, DocumentException {
        inspectRasterBounds(validatedFile);

        Image pdfImage;
        try {
            pdfImage = Image.getInstance(validatedFile.getAbsolutePath());
        } catch (IOException | DocumentException ex) {
            throw new DocumentException("Unable to decode image file");
        } catch (RuntimeException ex) {
            throw new DocumentException("Unable to decode image file");
        }

        validateImageDimensions(Math.round(pdfImage.getPlainWidth()), Math.round(pdfImage.getPlainHeight()));
        scaleAndPosition(pdfImage);

        document.open();
        writer.getDirectContent().addImage(pdfImage);
        return 1;
    }

    private static void inspectRasterBounds(File validatedFile) throws IOException, DocumentException {
        try (ImageInputStream input = ImageIO.createImageInputStream(validatedFile)) {
            if (input == null) {
                throw new DocumentException("Unable to open image stream");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new DocumentException("Unsupported image format");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                validateImageDimensions(reader.getWidth(0), reader.getHeight(0));
            } finally {
                reader.dispose();
            }
        }
    }

    private static void validateImageDimensions(int width, int height) throws DocumentException {
        if (width <= 0 || height <= 0 || width > MAX_DIMENSION_PX || height > MAX_DIMENSION_PX) {
            throw new DocumentException("Image dimensions exceed allowed limits");
        }
        long totalPixels = (long) width * (long) height;
        if (totalPixels > MAX_TOTAL_PIXELS) {
            throw new DocumentException("Image pixel count exceeds allowed limits");
        }
    }

    private static void scaleAndPosition(Image image) {
        if (image.getPlainWidth() > MAX_IMAGE_WIDTH_PT || image.getPlainHeight() > MAX_IMAGE_HEIGHT_PT) {
            image.scaleToFit(MAX_IMAGE_WIDTH_PT, MAX_IMAGE_HEIGHT_PT);
        }
        image.setAbsolutePosition(IMAGE_OFFSET_X, IMAGE_OFFSET_Y);
    }

    private static void closeSafely(Document document, PdfWriter writer, boolean suppressCloseErrors) {
        if (document.isOpen()) {
            try {
                document.close();
            } catch (RuntimeException ex) {
                if (!suppressCloseErrors) {
                    throw ex;
                }
                LOGGER.debug("Suppressed PDF document close error during failure unwinding ({})",
                        ex.getClass().getName());
            }
        }
        try {
            writer.close();
        } catch (RuntimeException ex) {
            if (!suppressCloseErrors) {
                LOGGER.warn("Error closing PDF writer ({})", ex.getClass().getName());
            }
        }
    }
}
