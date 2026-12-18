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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.openpdf.text.DocumentException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.gate.FormShortcutRouteResolver;
import io.github.carlos_emr.carlos.form.util.FormTransportContainer;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMPDFCreator;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabPDFCreator;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.util.ConcatPDF;

/**
 * Assembles a fail-closed combined consultation print packet containing the consultation letter,
 * localized non-included notice pages, and all patient-owned attachments.
 *
 * <p>Uses direct {@link ImagePDFCreator} and {@link LabPDFCreator} constructors exclusively
 * (zero {@link HttpServletRequest} attribute tunneling) and guarantees cleanup of every opened
 * {@link InputStream}, application-temp file, and unique per-render temporary subdirectory.</p>
 *
 * @since 2026-12-18
 */
@Service
public class ConsultationPrintPacketService {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final Pattern ASCII_DIGITS = Pattern.compile("^[0-9]+$");

    private final ConsultationManager consultationManager;
    private final AttachmentOwnershipService ownershipService;
    private final FaxManager faxManager;
    private final NioFileManager nioFileManager;

    @Autowired
    public ConsultationPrintPacketService(
            ConsultationManager consultationManager,
            AttachmentOwnershipService ownershipService,
            FaxManager faxManager,
            NioFileManager nioFileManager) {
        this.consultationManager = consultationManager;
        this.ownershipService = ownershipService;
        this.faxManager = faxManager;
        this.nioFileManager = nioFileManager;
    }

    /**
     * Assembles the complete consultation PDF packet into an in-memory byte array.
     *
     * @param loggedInInfo       authenticated clinician
     * @param request            HTTP request (with {@code reqId} pinned to {@code requestId})
     * @param response           HTTP response (used only for encounter-form transport wrapping)
     * @param requestId          verified consultation request ID
     * @param ownerDemographicNo verified owning patient demographic ID
     * @return concatenated PDF bytes
     * @throws IOException            if document resolution, file access, or concatenation fails
     * @throws DocumentException      if PDF generation fails
     * @throws PDFGenerationException if attachment rendering fails
     */
    public byte[] assemblePacket(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            HttpServletResponse response,
            int requestId,
            int ownerDemographicNo) throws IOException, DocumentException, PDFGenerationException {

        String reqIdStr = Integer.toString(requestId);
        String demoIdStr = Integer.toString(ownerDemographicNo);
        Locale readerLocale = LocaleUtils.resolveBundleLocale(request);

        List<Object> parts = new ArrayList<>();
        List<InputStream> streamsToClose = new ArrayList<>();
        List<Path> tempFilesToDelete = new ArrayList<>();
        List<Path> uniqueTempDirsToDelete = new ArrayList<>();

        try {
            // 1. Consultation letter PDF
            ByteArrayOutputStream letterOut = new ByteArrayOutputStream();
            new ConsultationPDFCreator(request, letterOut).printPdf(loggedInInfo);
            addByteArrayPart(parts, streamsToClose, letterOut.toByteArray());

            // Fetch & ownership-filter attachments
            List<EDoc> rawDocs = EDocUtil.listDocs(loggedInInfo, demoIdStr, reqIdStr, EDocUtil.ATTACHED);
            List<EDoc> ownedDocs = filterOwned(DocumentType.DOC, ownerDemographicNo, rawDocs, EDoc::getDocId);

            List<LabResultData> listedLabs = new CommonLabResultData()
                    .populateLabResultsData(loggedInInfo, demoIdStr, reqIdStr, CommonLabResultData.ATTACHED);
            List<LabResultData> renderableLabs = AttachmentOwnershipService.renderableLabsOnly(
                    listedLabs == null ? List.of() : listedLabs);
            List<LabResultData> ownedLabs = filterOwned(
                    DocumentType.LAB, ownerDemographicNo, renderableLabs, LabResultData::getSegmentID);

            List<EFormData> rawEForms = consultationManager.getAttachedEForms(reqIdStr);
            List<EFormData> ownedEForms = filterOwned(
                    DocumentType.EFORM,
                    ownerDemographicNo,
                    rawEForms,
                    eForm -> eForm == null || eForm.getId() == null ? null : eForm.getId().toString());

            // 2. Non-included labs notice page
            List<String> labsNotIncluded = ConsultationLabsNotIncluded.describe(
                    listedLabs == null ? List.of() : listedLabs, readerLocale);
            if (!labsNotIncluded.isEmpty()) {
                byte[] labNotice = ConsultationLabsNotIncluded.noticePage(labsNotIncluded, readerLocale);
                if (labNotice != null && labNotice.length > 0) {
                    addByteArrayPart(parts, streamsToClose, labNotice);
                }
            }

            List<HashMap<String, ? extends Object>> hrmDocs =
                    consultationManager.getAttachedHRMDocuments(loggedInInfo, demoIdStr, reqIdStr);
            List<EctFormData.PatientForm> forms =
                    consultationManager.getAttachedForms(loggedInInfo, requestId, ownerDemographicNo);

            // 3. Non-included attachments notice page
            List<String> attachmentsNotIncluded = ConsultationAttachmentsNotIncluded.describe(
                    consultationManager,
                    loggedInInfo,
                    requestId,
                    forms == null ? List.of() : forms,
                    hrmDocs == null ? List.of() : hrmDocs,
                    readerLocale);
            if (!attachmentsNotIncluded.isEmpty()) {
                byte[] attachNotice = ConsultationAttachmentsNotIncluded.noticePage(
                        attachmentsNotIncluded, readerLocale);
                if (attachNotice != null && attachNotice.length > 0) {
                    addByteArrayPart(parts, streamsToClose, attachNotice);
                }
            }

            // 4. Owned attached eForms
            appendAttachedEForms(loggedInInfo, ownerDemographicNo, ownedEForms, parts, streamsToClose, tempFilesToDelete);

            // 5. Owned attached printable documents (lazy DOCUMENT_DIR resolution + isDirectory())
            appendAttachedDocuments(ownedDocs, parts, streamsToClose);

            // 6. Owned renderable HL7 labs (direct constructor, zero request-attribute tunneling)
            appendAttachedLabs(loggedInInfo, ownedLabs, parts, streamsToClose, tempFilesToDelete);

            // 7. Attached HRM reports
            appendAttachedHrmReports(loggedInInfo, hrmDocs, parts, streamsToClose);

            // 8. Attached encounter forms
            appendAttachedEncounterForms(
                    loggedInInfo, request, response, ownerDemographicNo, forms, parts, streamsToClose, tempFilesToDelete);

            // Concatenate fail-closed: any skipped input aborts before writing headers/bytes.
            ByteArrayOutputStream combined = new ByteArrayOutputStream();
            int skipped = ConcatPDF.concat(parts, combined);
            if (skipped > 0) {
                throw new IOException("Consultation PDF concatenation skipped " + skipped + " part(s)");
            }
            return combined.toByteArray();
        } catch (SecurityException | IOException | DocumentException | PDFGenerationException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new PDFGenerationException("Unexpected failure assembling consultation print packet", ex);
        } finally {
            cleanupResources(streamsToClose, tempFilesToDelete, uniqueTempDirsToDelete);
        }
    }

    private <T> List<T> filterOwned(
            DocumentType type,
            int ownerDemographicNo,
            List<T> items,
            java.util.function.Function<T, String> idExtractor) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<T> owned = ownershipService.retainOwned(type, ownerDemographicNo, items, idExtractor);
        int omitted = items.size() - owned.size();
        if (omitted > 0) {
            LOGGER.warn("Omitted {} unowned consultation attachment(s) of type {}", omitted, type);
        }
        return owned;
    }

    private void appendAttachedEForms(
            LoggedInInfo loggedInInfo,
            int ownerDemographicNo,
            List<EFormData> ownedEForms,
            List<Object> parts,
            List<InputStream> streamsToClose,
            List<Path> tempFilesToDelete) throws IOException, PDFGenerationException {
        for (EFormData eForm : ownedEForms) {
            if (eForm == null || eForm.getId() == null) {
                throw new PDFGenerationException("Attached eForm entry is missing or malformed");
            }
            String formLabel = eForm.getFormName() == null ? "eForm" : eForm.getFormName();
            Path renderedPath;
            try {
                renderedPath = faxManager.renderFaxDocument(
                        loggedInInfo, TransactionType.EFORM, eForm.getId(), ownerDemographicNo);
            } catch (PDFGenerationException ex) {
                throw new PDFGenerationException("Failed to render attached eForm: " + formLabel, ex);
            } catch (RuntimeException ex) {
                throw new PDFGenerationException("Failed to render attached eForm: " + formLabel, ex);
            }
            if (renderedPath == null) {
                throw new PDFGenerationException("Attached eForm produced no PDF: " + formLabel);
            }
            File validated = validateTempAttachment(renderedPath, "Attached eForm path validation failed");
            tempFilesToDelete.add(validated.toPath());
            InputStream in = new FileInputStream(validated);
            streamsToClose.add(in);
            parts.add(in);
        }
    }

    private void appendAttachedDocuments(
            List<EDoc> ownedDocs,
            List<Object> parts,
            List<InputStream> streamsToClose) throws IOException, DocumentException {
        File resolvedDocDir = null;
        for (EDoc doc : ownedDocs) {
            if (doc == null) {
                throw new IOException("Attached consultation document entry is null");
            }
            if (!doc.isPrintable()) {
                continue;
            }
            if (resolvedDocDir == null) {
                resolvedDocDir = resolveValidatedDocumentDir();
            }
            String rawFilename = doc.getFileName();
            if (rawFilename == null || rawFilename.isBlank()) {
                throw new IOException("Attached printable document is missing filename");
            }
            File validatedFile;
            try {
                String safeComponent = PathValidationUtils.validatePathComponent(rawFilename, "document filename");
                validatedFile = PathValidationUtils.validateExistingPath(
                        new File(resolvedDocDir, safeComponent), resolvedDocDir);
            } catch (SecurityException ex) {
                throw new IOException("Attached printable document failed path confinement check");
            }

            if (doc.isImage()) {
                ByteArrayOutputStream imgPdfOut = new ByteArrayOutputStream();
                new ImagePDFCreator(validatedFile.getAbsolutePath(), doc.getDescription(), imgPdfOut).printPdf();
                addByteArrayPart(parts, streamsToClose, imgPdfOut.toByteArray());
            } else if (doc.isPDF()) {
                InputStream pdfStream = new FileInputStream(validatedFile);
                streamsToClose.add(pdfStream);
                parts.add(pdfStream);
            } else {
                throw new IOException("Unsupported printable consultation document type");
            }
        }
    }

    private static File resolveValidatedDocumentDir() throws IOException {
        String docDirProp = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        if (docDirProp == null || docDirProp.isBlank()) {
            throw new IOException("DOCUMENT_DIR is not configured");
        }
        File dir = new File(docDirProp);
        if (!dir.isDirectory()) {
            throw new IOException("DOCUMENT_DIR is not an accessible directory");
        }
        return dir;
    }

    private void appendAttachedLabs(
            LoggedInInfo loggedInInfo,
            List<LabResultData> ownedLabs,
            List<Object> parts,
            List<InputStream> streamsToClose,
            List<Path> tempFilesToDelete) throws IOException, DocumentException {
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        for (LabResultData lab : ownedLabs) {
            if (lab == null || lab.getSegmentID() == null || lab.getSegmentID().isBlank()) {
                throw new IOException("Attached lab entry is missing segment identifier");
            }
            // P0 Anti-Exfiltration: direct constructor ONLY — never pass HttpServletRequest.
            ByteArrayOutputStream labOut = new ByteArrayOutputStream();
            LabPDFCreator labCreator = new LabPDFCreator(labOut, lab.getSegmentID(), providerNo);
            labCreator.printPdf();

            Path tempLabPdf = nioFileManager.saveTempFile("consultLab_" + lab.getSegmentID(), labOut);
            File validatedTempLab = validateTempAttachment(tempLabPdf, "Rendered lab temp file failed validation");
            tempFilesToDelete.add(validatedTempLab.toPath());

            ByteArrayOutputStream mergedLabOut = new ByteArrayOutputStream();
            labCreator.addEmbeddedDocuments(validatedTempLab, mergedLabOut);
            byte[] finalLabBytes = mergedLabOut.size() > 0 ? mergedLabOut.toByteArray() : labOut.toByteArray();
            addByteArrayPart(parts, streamsToClose, finalLabBytes);
        }
    }

    private void appendAttachedHrmReports(
            LoggedInInfo loggedInInfo,
            List<HashMap<String, ? extends Object>> hrmDocs,
            List<Object> parts,
            List<InputStream> streamsToClose) throws IOException, PDFGenerationException {
        if (hrmDocs == null) {
            return;
        }
        for (HashMap<String, ? extends Object> report : hrmDocs) {
            if (report == null) {
                throw new IOException("Attached HRM report entry is null");
            }
            Integer hrmId = coerceHrmId(report.get("id"));
            ByteArrayOutputStream hrmOut = new ByteArrayOutputStream();
            new HRMPDFCreator(hrmOut, hrmId, loggedInInfo).printPdf();
            addByteArrayPart(parts, streamsToClose, hrmOut.toByteArray());
        }
    }

    static Integer coerceHrmId(Object rawId) throws IOException {
        if (rawId instanceof Number num) {
            long longVal = num.longValue();
            if (longVal <= 0L || longVal > Integer.MAX_VALUE || num.doubleValue() != (double) longVal) {
                throw new IOException("Attached HRM report id is out of range");
            }
            return Integer.valueOf((int) longVal);
        }
        if (rawId instanceof String str) {
            String trimmed = str.trim();
            if (!ASCII_DIGITS.matcher(trimmed).matches()) {
                throw new IOException("Attached HRM report id is not numeric");
            }
            try {
                int parsed = Integer.parseInt(trimmed);
                if (parsed <= 0) {
                    throw new IOException("Attached HRM report id must be positive");
                }
                return Integer.valueOf(parsed);
            } catch (NumberFormatException ex) {
                throw new IOException("Attached HRM report id overflows 32-bit integer");
            }
        }
        throw new IOException("Attached HRM report id is missing or unsupported");
    }

    private void appendAttachedEncounterForms(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            HttpServletResponse response,
            int ownerDemographicNo,
            List<EctFormData.PatientForm> forms,
            List<Object> parts,
            List<InputStream> streamsToClose,
            List<Path> tempFilesToDelete) throws IOException, PDFGenerationException {
        if (forms == null) {
            return;
        }
        String demoIdStr = Integer.toString(ownerDemographicNo);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        for (EctFormData.PatientForm form : forms) {
            if (form == null || form.getFormName() == null || form.getFormName().isBlank()
                    || form.getFormId() == null || form.getFormId().isBlank()) {
                throw new PDFGenerationException("Attached encounter form entry is missing or malformed");
            }
            String formName = form.getFormName();
            try {
                String resolvedPath = FormShortcutRouteResolver.resolve(
                        demoIdStr, formName, form.getFormId(), null, providerNo);
                FormTransportContainer container = new FormTransportContainer(response, request, resolvedPath);
                container.setDemographicNo(demoIdStr);
                container.setProviderNo(providerNo);
                container.setFormName(formName);

                Path renderedPath = faxManager.renderFaxDocument(loggedInInfo, TransactionType.FORM, container);
                if (renderedPath == null) {
                    throw new PDFGenerationException("Attached encounter form produced no PDF: " + formName);
                }
                File validated = validateTempAttachment(renderedPath, "Attached form path validation failed");
                tempFilesToDelete.add(validated.toPath());
                InputStream in = new FileInputStream(validated);
                streamsToClose.add(in);
                parts.add(in);
            } catch (PDFGenerationException ex) {
                throw ex;
            } catch (ServletException | IOException | java.sql.SQLException | RuntimeException ex) {
                throw new PDFGenerationException("Failed to render attached encounter form: " + formName, ex);
            }
        }
    }

    private static File validateTempAttachment(Path path, String errorMessage) throws IOException {
        if (path == null) {
            throw new IOException(errorMessage);
        }
        try {
            return PathValidationUtils.validateApplicationTempPath(path.toFile());
        } catch (SecurityException ex) {
            throw new IOException(errorMessage);
        }
    }

    private static void addByteArrayPart(
            List<Object> parts, List<InputStream> streamsToClose, byte[] data) {
        InputStream in = new ByteArrayInputStream(data);
        streamsToClose.add(in);
        parts.add(in);
    }

    private static void cleanupResources(
            List<InputStream> streams, List<Path> tempFiles, List<Path> uniqueTempDirs) {
        for (InputStream in : streams) {
            try {
                in.close();
            } catch (IOException ex) {
                LOGGER.warn("Failed to close consultation PDF stream ({})", ex.getClass().getName());
            }
        }
        for (Path tempFile : tempFiles) {
            try {
                File validated = PathValidationUtils.validateApplicationTempPath(tempFile.toFile());
                Files.deleteIfExists(validated.toPath());
            } catch (SecurityException | IOException ex) {
                LOGGER.warn("Failed to delete consultation temp attachment ({})", ex.getClass().getName());
            }
        }
        for (Path dir : uniqueTempDirs) {
            try {
                File validated = PathValidationUtils.validateApplicationTempPath(dir.toFile());
                if (validated.isDirectory()) {
                    Files.deleteIfExists(validated.toPath());
                }
            } catch (SecurityException | IOException ex) {
                LOGGER.warn("Failed to remove empty consultation temp subdir ({})", ex.getClass().getName());
            }
        }
    }
}
