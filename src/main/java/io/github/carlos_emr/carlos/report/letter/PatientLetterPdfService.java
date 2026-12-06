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
 */
package io.github.carlos_emr.carlos.report.letter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderDegradation;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderRequest;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderResult;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderSource;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfRenderService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException.Reason;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import org.apache.logging.log4j.Level;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Isolated print boundary for HTML patient letters and template previews.
 *
 * <p>Hands each document to {@link HtmlPdfRenderService} with a fresh empty owner-only directory
 * as both {@code baseDirectory} and the only entry of {@code allowedDirectories}, bounds concurrent
 * letter rendering, refuses any non-{@code INFO} degradation, retries transient
 * {@code IMAGES_OMITTED_FOR_MEMORY} results up to {@value #RENDER_ATTEMPTS} times with short
 * backoff, and rejects PDFs exceeding {@value #MAX_PAGES_PER_LETTER} pages.</p>
 *
 * @since 2026-12-04
 */
@Service
public class PatientLetterPdfService {

    /** Maximum number of pages permitted in a single rendered patient letter. */
    public static final int MAX_PAGES_PER_LETTER = 20;

    static final int MAX_COMPOSED_CHARS = 4_000_000;
    static final int RENDER_ATTEMPTS = 3;
    static final int MAX_CONCURRENT_RENDERS = 2;
    static final long ACQUIRE_TIMEOUT_MS = 10_000L;
    static final long RETRY_BACKOFF_MS = 50L;

    private final HtmlPdfRenderService renderer;
    private final Semaphore renderSlots;
    private final long acquireTimeoutMs;
    private final long retryBackoffMs;

    /**
     * Creates a letter print service backed by the central HTML-to-PDF renderer.
     *
     * @param renderer HtmlPdfRenderService HTML-to-PDF engine
     */
    @Autowired
    public PatientLetterPdfService(HtmlPdfRenderService renderer) {
        this(renderer, MAX_CONCURRENT_RENDERS, ACQUIRE_TIMEOUT_MS, RETRY_BACKOFF_MS);
    }

    PatientLetterPdfService(HtmlPdfRenderService renderer, int maxConcurrentRenders,
                            long acquireTimeoutMs, long retryBackoffMs) {
        this.renderer = Objects.requireNonNull(renderer, "renderer");
        if (maxConcurrentRenders < 1) {
            throw new IllegalArgumentException("maxConcurrentRenders must be >= 1");
        }
        this.renderSlots = new Semaphore(maxConcurrentRenders);
        this.acquireTimeoutMs = Math.max(0L, acquireTimeoutMs);
        this.retryBackoffMs = Math.max(0L, retryBackoffMs);
    }

    /**
     * Renders one composed HTML patient letter to PDF bytes under strict degradation and page checks.
     *
     * @param letterHtml String composed HTML letter document
     * @return byte[] rendered US Letter PDF bytes
     * @throws PatientLetterRenderException if rendering fails, degrades materially, stays busy, or exceeds page limits
     */
    public byte[] render(String letterHtml) throws PatientLetterRenderException {
        if (letterHtml == null || letterHtml.length() > MAX_COMPOSED_CHARS || letterHtml.isBlank()) {
            throw new PatientLetterRenderException(Reason.NOT_PRINTABLE);
        }
        acquireRenderSlot();
        try {
            Path emptyPrivateDir = createPrivateDirectory();
            try {
                for (int attempt = 1; attempt <= RENDER_ATTEMPTS; attempt++) {
                    HtmlPdfRenderResult result;
                    try {
                        result = renderer.render(new HtmlPdfRenderRequest(
                                letterHtml,
                                emptyPrivateDir,
                                List.of(emptyPrivateDir),
                                HtmlPdfRenderSource.PATIENT_LETTER));
                    } catch (PDFGenerationException | RuntimeException _) {
                        throw new PatientLetterRenderException(Reason.NOT_PRINTABLE);
                    }

                    Set<HtmlPdfRenderDegradation> degradations = result.degradations();
                    if (hasNonMemoryBlockingDegradation(degradations)) {
                        throw new PatientLetterRenderException(Reason.NOT_PRINTABLE);
                    }
                    if (!degradations.contains(HtmlPdfRenderDegradation.IMAGES_OMITTED_FOR_MEMORY)) {
                        byte[] pdf = result.pdf();
                        validatePdf(pdf);
                        return pdf;
                    }
                    if (attempt < RENDER_ATTEMPTS) {
                        backoffBeforeRetry();
                    }
                }
                throw new PatientLetterRenderException(Reason.BUSY);
            } finally {
                deleteQuietly(emptyPrivateDir);
            }
        } finally {
            renderSlots.release();
        }
    }

    /**
     * Renders a validated canonical template as a preview PDF with {@code [token]} placeholders and
     * all conditional blocks kept visible.
     *
     * @param template PatientLetterTemplateDto canonical letter template
     * @return byte[] rendered preview PDF bytes
     * @throws PatientLetterRenderException if preview rendering fails or exceeds page limits
     */
    public byte[] preview(PatientLetterTemplateDto template) throws PatientLetterRenderException {
        Objects.requireNonNull(template, "template");
        String html = new PatientLetterHtmlComposer().composePreview(template);
        return render(html);
    }

    private void acquireRenderSlot() throws PatientLetterRenderException {
        try {
            if (!renderSlots.tryAcquire(acquireTimeoutMs, TimeUnit.MILLISECONDS)) {
                throw new PatientLetterRenderException(Reason.BUSY);
            }
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            throw new PatientLetterRenderException(Reason.BUSY);
        }
    }

    private void backoffBeforeRetry() throws PatientLetterRenderException {
        if (retryBackoffMs <= 0L) {
            return;
        }
        try {
            Thread.sleep(retryBackoffMs);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            throw new PatientLetterRenderException(Reason.BUSY);
        }
    }

    private static boolean hasNonMemoryBlockingDegradation(Set<HtmlPdfRenderDegradation> degradations) {
        for (HtmlPdfRenderDegradation degradation : degradations) {
            if (degradation != HtmlPdfRenderDegradation.IMAGES_OMITTED_FOR_MEMORY
                    && degradation.logLevel() != Level.INFO) {
                return true;
            }
        }
        return false;
    }

    private static void validatePdf(byte[] pdf) throws PatientLetterRenderException {
        if (pdf == null || pdf.length < 4
                || pdf[0] != '%' || pdf[1] != 'P' || pdf[2] != 'D' || pdf[3] != 'F') {
            throw new PatientLetterRenderException(Reason.NOT_PRINTABLE);
        }
        int pages;
        try (PDDocument document = Loader.loadPDF(pdf)) {
            pages = document.getNumberOfPages();
        } catch (IOException | RuntimeException _) {
            throw new PatientLetterRenderException(Reason.NOT_PRINTABLE);
        }
        if (pages < 1) {
            throw new PatientLetterRenderException(Reason.NOT_PRINTABLE);
        }
        if (pages > MAX_PAGES_PER_LETTER) {
            throw new PatientLetterRenderException(Reason.TOO_MANY_PAGES);
        }
    }

    private static Path createPrivateDirectory() throws PatientLetterRenderException {
        try {
            return Files.createTempDirectory(
                            "patient-letter-",
                            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
                    .toAbsolutePath()
                    .normalize();
        } catch (UnsupportedOperationException _) {
            return createAclPrivateDirectory();
        } catch (IOException | RuntimeException _) {
            throw new PatientLetterRenderException(Reason.NOT_PRINTABLE);
        }
    }

    static Path createAclPrivateDirectory() throws PatientLetterRenderException {
        Path directory = null;
        try {
            Path parent = Path.of(System.getProperty("java.io.tmpdir"));
            if (!Files.getFileStore(parent).supportsFileAttributeView(AclFileAttributeView.class)) {
                throw new PatientLetterRenderException(Reason.NOT_PRINTABLE);
            }

            var owner = parent.getFileSystem().getUserPrincipalLookupService()
                    .lookupPrincipalByName(System.getProperty("user.name"));
            AclEntry ownerGrant = AclEntry.newBuilder()
                    .setType(AclEntryType.ALLOW)
                    .setPrincipal(owner)
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                    .build();
            // Apply the ACL during creation. An empty sandbox must never be given to the renderer
            // if the provider could not create it without exposing it to other users.
            directory = Files.createTempDirectory(parent, "patient-letter-", new FileAttribute<List<AclEntry>>() {
                @Override
                public String name() {
                    return "acl:acl";
                }

                @Override
                public List<AclEntry> value() {
                    return List.of(ownerGrant);
                }
            });

            var view = Files.getFileAttributeView(directory, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
            if (view == null || !owner.equals(view.getOwner())) {
                throw new IOException("Cannot verify the patient letter sandbox owner");
            }
            List<AclEntry> acl = view.getAcl();
            if (!acl.contains(ownerGrant) || acl.stream().anyMatch(entry -> entry.type() == AclEntryType.ALLOW
                    && !owner.equals(entry.principal()))) {
                throw new IOException("Cannot verify owner-only access to the patient letter sandbox");
            }
            return directory.toAbsolutePath().normalize();
        } catch (IOException | RuntimeException _) {
            deleteQuietly(directory);
            throw new PatientLetterRenderException(Reason.NOT_PRINTABLE);
        }
    }

    private static void deleteQuietly(Path dir) {
        if (dir == null) {
            return;
        }
        try {
            Files.deleteIfExists(dir);
        } catch (IOException _) {
            // Best-effort cleanup of an empty temporary sandbox directory.
        }
    }
}
