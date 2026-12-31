/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Derived from ManageDocument2Action.java.
 */
package io.github.carlos_emr.carlos.documentManager;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Draws pages of PDF documents as PNG pictures. Only a few pages are drawn at a time; while all places are taken,
 * {@link BoundedPdfTask.BusyException} says that nothing was started and the browser may ask again.
 *
 * @since 2026-12-31
 */
@Service
public class DocumentPagePictureService {

    private static final int SECONDS_TO_DRAW = 30;

    /**
     * The largest picture. A PDF can declare a page of any size: 200 by 200 inches at 144 dpi are more than 800
     * megapixels, which would fill the memory of the server.
     */
    private static final long MAX_PIXELS = 30_000_000L;

    /**
     * A page of a stored document. A picture that was drawn is kept, and used until the page is changed.
     *
     * @param page counted from 1
     * @param dpi  one of {@link DocumentPageCache#ALLOWED_RENDER_DPI}
     * @return the picture, or empty if the document has no such page
     * @throws IOException if the page cannot be drawn
     */
    // FindSecBugs PATH_TRAVERSAL_IN: the stored name is checked against the document directory before the file is opened
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public Optional<byte[]> ofStoredDocument(Document document, int page, int dpi) throws IOException {
        if (!DocumentPageCache.ALLOWED_RENDER_DPI.contains(dpi)) {
            throw new IllegalArgumentException("Pages are not drawn at this resolution");
        }
        File pictures = PathValidationUtils.resolveConfiguredDirectory(DocumentPageCache.getDocumentCacheDir(),
                "DOCUMENT_CACHE_DIR");
        String name = PathValidationUtils.validateGeneratedFileName(DocumentPageCache.cacheName(document, page, dpi));
        Path kept = PathValidationUtils.validateGeneratedChildPath(name, pictures).toPath();
        if (Files.exists(kept)) {
            return Optional.of(Files.readAllBytes(kept));
        }
        File documents = PathValidationUtils.resolveConfiguredDirectory(
                CarlosProperties.getInstance().getDocumentDirectory(), "DOCUMENT_DIR");
        File pdf = PathValidationUtils.validateExistingPath(new File(documents, document.getDocfilename()), documents);
        return BoundedPdfTask.runWithin(SECONDS_TO_DRAW, "document-page-render", () -> {
            try (IncomingDocumentMutationLock.Lease _ = IncomingDocumentMutationLock.acquireForRender(pdf, documents)) {
                return drawAndKeep(pdf, page, dpi, kept);
            }
        });
    }

    /**
     * A page of a document that waits to be filed. It is drawn each time, because the file can be changed meanwhile.
     *
     * @param pdf  an existing file, already found to lie in its queue
     * @param page counted from 1
     * @return the picture, or empty if the document has no such page
     * @throws IOException if the page cannot be drawn
     */
    public Optional<byte[]> ofIncomingDocument(File pdf, int page) throws IOException {
        File pictures = DocumentPageCache.getDocumentCacheDir(pdf.getParent());
        String title = pdf.getName().substring(0, pdf.getName().lastIndexOf('.'));
        Path kept = PathValidationUtils.validatePath(title + "_" + page + ".png", pictures).toPath();
        return BoundedPdfTask.runWithin(SECONDS_TO_DRAW, "incoming-document-page-render",
                () -> drawAndKeep(pdf, page, DocumentPageCache.DEFAULT_RENDER_DPI, kept));
    }

    private static Optional<byte[]> drawAndKeep(File pdf, int page, int dpi, Path kept) throws IOException {
        Optional<byte[]> picture = draw(pdf, page, dpi);
        if (picture.isPresent()) {
            // Another request may read the picture at this moment, so it appears complete or not at all.
            Path unfinished = Files.createTempFile(kept.getParent(), "page-render-", ".png");
            try {
                Files.write(unfinished, picture.get());
                Files.move(unfinished, kept, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(unfinished);
            }
        }
        return picture;
    }

    private static Optional<byte[]> draw(File pdf, int page, int dpi) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf, IOUtils.createTempFileOnlyStreamCache())) {
            if (page < 1 || page > document.getNumberOfPages()) {
                return Optional.empty();
            }
            if (!isSmallEnough(document.getPage(page - 1).getCropBox(), dpi)) {
                throw new IOException("The page is too large to be drawn");
            }
            BufferedImage image = new PDFRenderer(document).renderImageWithDPI(page - 1, dpi, ImageType.RGB);
            try (ByteArrayOutputStream png = new ByteArrayOutputStream()) {
                if (!ImageIO.write(image, "png", png)) {
                    throw new IOException("PNG writer unavailable");
                }
                return Optional.of(png.toByteArray());
            } finally {
                image.flush();
            }
        }
    }

    /** Rounds as {@link PDFRenderer} does, which takes the scale as a {@code float} and draws at least one pixel. */
    static boolean isSmallEnough(PDRectangle page, int dpi) {
        float scale = dpi / 72f;
        double width = page.getWidth() * scale;
        double height = page.getHeight() * scale;
        // NaN and Infinity fail these comparisons as well.
        if (!(width > 0 && width <= MAX_PIXELS && height > 0 && height <= MAX_PIXELS)) {
            return false;
        }
        return Math.max(1, (long) width) * Math.max(1, (long) height) <= MAX_PIXELS;
    }
}
