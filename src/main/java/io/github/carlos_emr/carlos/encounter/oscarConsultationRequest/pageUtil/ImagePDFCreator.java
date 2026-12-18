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
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.logging.log4j.Logger;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfWriter;

/**
 * Converts a stored image document (JPEG, PNG, GIF, BMP, or multi-page TIFF) confined within
 * {@code DOCUMENT_DIR} into a Letter-sized OpenPDF document.
 *
 * @since 2026-12-18
 */
public class ImagePDFCreator extends PdfPageEventHelper {

    private static final Logger logger = MiscUtils.getLogger();
    private static final float MAX_IMAGE_WIDTH = 500f;
    private static final float MAX_IMAGE_HEIGHT = 700f;
    private static final float IMAGE_OFFSET_X = 20f;
    private static final float IMAGE_OFFSET_Y = 20f;

    private final String imagePath;
    private final String imageTitle;
    private final OutputStream os;

    public ImagePDFCreator(HttpServletRequest request, OutputStream os) {
        this(
                request == null ? null : (String) request.getAttribute("imagePath"),
                request == null ? null : (String) request.getAttribute("imageTitle"),
                os);
    }

    public ImagePDFCreator(String imagePath, String imageTitle, OutputStream os) {
        this.imagePath = imagePath;
        this.imageTitle = imageTitle;
        this.os = os;
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "Image path is validated for containment inside DOCUMENT_DIR via PathValidationUtils.validateExistingPath before opening")
    public void printPdf() throws IOException, DocumentException {
        if (imagePath == null || imagePath.isEmpty()) {
            throw new DocumentException("Image path is required");
        }
        String documentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        if (documentDir == null || documentDir.isBlank()) {
            throw new DocumentException("DOCUMENT_DIR is not configured");
        }

        File validatedImage;
        try {
            validatedImage = PathValidationUtils.validateExistingPath(
                    new File(imagePath), new File(documentDir));
        } catch (SecurityException e) {
            logger.error("Rejected image PDF path outside DOCUMENT_DIR");
            throw new DocumentException("Invalid image path");
        }

        String lowerName = validatedImage.getName().toLowerCase(Locale.ROOT);
        boolean isTiff = lowerName.endsWith(".tif") || lowerName.endsWith(".tiff");

        Document document = new Document(PageSize.LETTER);
        PdfWriter writer = null;
        try {
            writer = PdfWriter.getInstance(document, os);
            document.addCreator("CARLOS EMR");
            if (isTiff) {
                renderMultiPageTiff(validatedImage, document, writer);
            } else {
                renderSingleImage(validatedImage, document, writer);
            }
        } finally {
            try {
                if (document.isOpen()) {
                    document.close();
                }
            } finally {
                if (writer != null) {
                    writer.close();
                }
            }
        }
    }

    private void renderMultiPageTiff(File tiffFile, Document document, PdfWriter writer)
            throws IOException, DocumentException {
        try (ImageInputStream iis = ImageIO.createImageInputStream(tiffFile)) {
            if (iis == null) {
                throw new DocumentException("Unable to open TIFF image stream");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                throw new DocumentException("No ImageReader available for TIFF image");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, false, true);
                int numImages = reader.getNumImages(true);
                if (numImages <= 0) {
                    throw new DocumentException("TIFF image contains no pages");
                }
                document.open();
                Font titleFont = PdfFonts.getFont(FontFactory.HELVETICA, 12);
                String titlePrefix = imageTitle == null ? "" : imageTitle;
                for (int pageIdx = 0; pageIdx < numImages; pageIdx++) {
                    BufferedImage buffered = reader.read(pageIdx);
                    if (buffered == null) {
                        logger.warn("Skipping unreadable null TIFF page index={}", pageIdx);
                        continue;
                    }
                    Image image = Image.getInstance(buffered, null);
                    scaleAndPosition(image);
                    document.newPage();
                    document.add(PdfFonts.paragraph(titlePrefix + " - page " + (pageIdx + 1), titleFont));
                    writer.getDirectContent().addImage(image);
                }
            } finally {
                reader.dispose();
            }
        }
    }

    private void renderSingleImage(File imageFile, Document document, PdfWriter writer)
            throws DocumentException {
        Image image;
        try {
            image = Image.getInstance(imageFile.getAbsolutePath());
        } catch (Exception e) {
            throw new DocumentException(e);
        }
        document.open();
        scaleAndPosition(image);
        writer.getDirectContent().addImage(image);
    }

    private static void scaleAndPosition(Image image) {
        if (image.getScaledWidth() > MAX_IMAGE_WIDTH || image.getScaledHeight() > MAX_IMAGE_HEIGHT) {
            image.scaleToFit(MAX_IMAGE_WIDTH, MAX_IMAGE_HEIGHT);
        }
        image.setAbsolutePosition(IMAGE_OFFSET_X, IMAGE_OFFSET_Y);
    }
}
