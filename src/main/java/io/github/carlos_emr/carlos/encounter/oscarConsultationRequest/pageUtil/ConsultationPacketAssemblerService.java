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
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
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
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.openpdf.text.DocumentException;

/**
 * Clean-room collaborator assembling and streaming combined inline PDF packets for consultation
 * print requests, enforcing ownership filtering, localized omission notice pages, lazy
 * {@code DOCUMENT_DIR} validation, fail-closed {@link ConcatPDF#concat}, and guaranteed cleanup.
 *
 * @since 2026-12-18
 */
public class ConsultationPacketAssemblerService {

    private static final Logger logger = MiscUtils.getLogger();
    private static final DateTimeFormatter FILENAME_TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd.hh.mm.ss", Locale.ROOT);

    private final ConsultationManager consultationManager;
    private final AttachmentOwnershipService attachmentOwnershipService;
    private final FaxManager faxManager;
    private final NioFileManager nioFileManager;

    public ConsultationPacketAssemblerService(
            ConsultationManager consultationManager,
            AttachmentOwnershipService attachmentOwnershipService,
            FaxManager faxManager,
            NioFileManager nioFileManager) {
        this.consultationManager = consultationManager;
        this.attachmentOwnershipService = attachmentOwnershipService;
        this.faxManager = faxManager;
        this.nioFileManager = nioFileManager;
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "Stored documents are validated via PathValidationUtils.validatePathComponent and validateExistingPath inside DOCUMENT_DIR; temp files are validated via validateApplicationTempPath")
    public String assembleAndStream(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            HttpServletResponse response,
            int requestId,
            int ownerDemographicNo) {
        String reqIdStr = String.valueOf(requestId);
        String demoStr = String.valueOf(ownerDemographicNo);
        request.setAttribute("reqId", reqIdStr);

        List<Object> parts = new ArrayList<>();
        List<InputStream> openedStreams = new ArrayList<>();
        List<Path> tempFiles = new ArrayList<>();
        List<Path> tempDirs = new ArrayList<>();

        try {
            // Ownership-filtered attachment listings
            List<EDoc> listedDocs = EDocUtil.listDocs(loggedInInfo, demoStr, reqIdStr, EDocUtil.ATTACHED);
            List<EDoc> ownedDocs = attachmentOwnershipService.retainOwned(
                    DocumentType.DOC, ownerDemographicNo, listedDocs, EDoc::getDocId);
            logOmittedCount(DocumentType.DOC, listedDocs, ownedDocs);

            List<LabResultData> listedLabs = listAttachedLabs(loggedInInfo, demoStr, reqIdStr);
            List<LabResultData> renderableLabs = AttachmentOwnershipService.renderableLabsOnly(listedLabs);
            List<LabResultData> ownedLabs = attachmentOwnershipService.retainOwned(
                    DocumentType.LAB, ownerDemographicNo, renderableLabs, LabResultData::getSegmentID);
            logOmittedCount(DocumentType.LAB, renderableLabs, ownedLabs);

            List<EFormData> listedEForms = consultationManager.getAttachedEForms(reqIdStr);
            List<EFormData> ownedEForms = attachmentOwnershipService.retainOwned(
                    DocumentType.EFORM,
                    ownerDemographicNo,
                    listedEForms,
                    eForm -> eForm.getId() == null ? null : String.valueOf(eForm.getId()));
            logOmittedCount(DocumentType.EFORM, listedEForms, ownedEForms);

            ArrayList<HashMap<String, ? extends Object>> attachedHrms =
                    consultationManager.getAttachedHRMDocuments(loggedInInfo, demoStr, reqIdStr);
            if (attachedHrms == null) {
                attachedHrms = new ArrayList<>();
            }
            List<EctFormData.PatientForm> attachedForms =
                    consultationManager.getAttachedForms(loggedInInfo, requestId, ownerDemographicNo);
            if (attachedForms == null) {
                attachedForms = List.of();
            }

            Locale readerLocale = LocaleUtils.resolveBundleLocale(request);
            List<String> labsNotIncluded = ConsultationLabsNotIncluded.describe(
                    AttachmentOwnershipService.labsNotRenderable(listedLabs), readerLocale);
            List<String> attachmentsNotIncluded = ConsultationAttachmentsNotIncluded.describe(
                    consultationManager, loggedInInfo, requestId, attachedForms, attachedHrms, readerLocale);

            // 1. Consultation letter
            ByteArrayOutputStream letterBuf = new ByteArrayOutputStream();
            renderConsultationLetter(loggedInInfo, request, letterBuf);
            addBytesPart(letterBuf.toByteArray(), parts, openedStreams);

            // 2. Labs not included notice page
            if (!labsNotIncluded.isEmpty()) {
                addBytesPart(ConsultationLabsNotIncluded.noticePage(labsNotIncluded, readerLocale),
                        parts, openedStreams);
            }

            // 3. Attachments not included notice page
            if (!attachmentsNotIncluded.isEmpty()) {
                addBytesPart(ConsultationAttachmentsNotIncluded.noticePage(attachmentsNotIncluded, readerLocale),
                        parts, openedStreams);
            }

            // 4. Attached owned eForms
            for (EFormData eForm : ownedEForms) {
                attachEFormPart(loggedInInfo, ownerDemographicNo, eForm, parts, openedStreams, tempFiles);
            }

            // 5. Attached owned printable documents (lazy DOCUMENT_DIR resolution)
            File resolvedDocDir = null;
            for (EDoc doc : ownedDocs) {
                if (doc == null || !doc.isPrintable()) {
                    continue;
                }
                if (resolvedDocDir == null) {
                    String docDirProp = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
                    if (docDirProp == null || docDirProp.isBlank()) {
                        throw new IOException("DOCUMENT_DIR is not configured");
                    }
                    resolvedDocDir = new File(docDirProp);
                }
                File validatedDocFile = resolveStoredDocumentFile(doc.getFileName(), resolvedDocDir);
                if (doc.isImage()) {
                    request.setAttribute("imagePath", validatedDocFile.getAbsolutePath());
                    request.setAttribute("imageTitle", doc.getDescription());
                    ByteArrayOutputStream imgBuf = new ByteArrayOutputStream();
                    new ImagePDFCreator(request, imgBuf).printPdf();
                    addBytesPart(imgBuf.toByteArray(), parts, openedStreams);
                } else if (doc.isPDF()) {
                    InputStream pdfStream = Files.newInputStream(validatedDocFile.toPath());
                    openedStreams.add(pdfStream);
                    parts.add(pdfStream);
                }
            }

            // 6. Attached owned renderable HL7 labs
            for (LabResultData lab : ownedLabs) {
                attachLabPart(request, lab, parts, openedStreams, tempFiles, tempDirs);
            }

            // 7. Attached HRM reports
            for (HashMap<String, ? extends Object> report : attachedHrms) {
                if (report == null) {
                    continue;
                }
                Object idObj = report.get("id");
                if (idObj instanceof Integer hrmId) {
                    ByteArrayOutputStream hrmBuf = new ByteArrayOutputStream();
                    new HRMPDFCreator(hrmBuf, hrmId, loggedInInfo).printPdf();
                    addBytesPart(hrmBuf.toByteArray(), parts, openedStreams);
                }
            }

            // 8. Attached encounter forms
            for (EctFormData.PatientForm form : attachedForms) {
                attachEncounterFormPart(
                        loggedInInfo, request, response, demoStr, form, parts, openedStreams, tempFiles);
            }

            // Fail-closed concatenation BEFORE setting any response headers or writing bytes
            ByteArrayOutputStream combinedPdf = new ByteArrayOutputStream();
            int skipped = concatParts(parts, combinedPdf);
            if (skipped > 0) {
                throw new IOException("Consultation PDF packet concatenation skipped " + skipped + " part(s)");
            }

            if (!response.isCommitted()) {
                String timestamp = FILENAME_TIMESTAMP.format(LocalDateTime.now());
                response.setContentType("application/pdf");
                response.setHeader("Content-Disposition",
                        "inline; filename=\"combinedPDF-" + timestamp + ".pdf\"");
                combinedPdf.writeTo(response.getOutputStream());
                response.getOutputStream().flush();
            }
            return ActionSupport.NONE;
        } catch (DocumentException | IOException | PDFGenerationException e) {
            logger.error("Consultation print packet assembly failed ({})", e.getClass().getSimpleName());
            if (response.isCommitted()) {
                return ActionSupport.NONE;
            }
            request.setAttribute("printError", Boolean.TRUE);
            return ActionSupport.ERROR;
        } finally {
            closeStreamsSafely(openedStreams);
            cleanupTempArtifacts(tempFiles, tempDirs);
        }
    }

    protected List<LabResultData> listAttachedLabs(
            LoggedInInfo loggedInInfo, String demographicNo, String reqId) {
        CommonLabResultData labResultData = new CommonLabResultData();
        List<LabResultData> labs = labResultData.populateLabResultsData(
                loggedInInfo, demographicNo, reqId, CommonLabResultData.ATTACHED);
        return labs == null ? List.of() : labs;
    }

    protected void renderConsultationLetter(
            LoggedInInfo loggedInInfo, HttpServletRequest request, ByteArrayOutputStream buffer)
            throws DocumentException {
        new ConsultationPDFCreator(request, buffer).printPdf(loggedInInfo);
    }

    protected int concatParts(List<Object> parts, ByteArrayOutputStream combinedPdf) {
        return ConcatPDF.concat(parts, combinedPdf);
    }

    private void attachEFormPart(
            LoggedInInfo loggedInInfo,
            int ownerDemographicNo,
            EFormData eForm,
            List<Object> parts,
            List<InputStream> openedStreams,
            List<Path> tempFiles) throws PDFGenerationException, IOException {
        if (eForm == null || eForm.getId() == null) {
            return;
        }
        String formName = eForm.getFormName() == null ? "" : eForm.getFormName();
        Path rendered;
        try {
            rendered = faxManager.renderFaxDocument(
                    loggedInInfo, FaxManager.TransactionType.EFORM, eForm.getId(), ownerDemographicNo);
        } catch (PDFGenerationException e) {
            throw new PDFGenerationException("Unable to render attached eForm: " + formName, e);
        }
        if (rendered == null) {
            throw new PDFGenerationException("Unable to render attached eForm: " + formName);
        }
        File validatedTemp = PathValidationUtils.validateApplicationTempPath(rendered.toFile());
        tempFiles.add(validatedTemp.toPath());
        InputStream stream = Files.newInputStream(validatedTemp.toPath());
        openedStreams.add(stream);
        parts.add(stream);
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "Filename validated as single path component and confined inside DOCUMENT_DIR via PathValidationUtils")
    private static File resolveStoredDocumentFile(String storedFileName, File documentDir) throws IOException {
        try {
            String component = PathValidationUtils.validatePathComponent(storedFileName, "document filename");
            return PathValidationUtils.validateExistingPath(new File(documentDir, component), documentDir);
        } catch (SecurityException | IllegalArgumentException e) {
            logger.error("Rejected unsafe attached consultation document path ({})", e.getClass().getSimpleName());
            throw new IOException("Attached consultation document path could not be validated");
        }
    }

    private void attachLabPart(
            HttpServletRequest request,
            LabResultData lab,
            List<Object> parts,
            List<InputStream> openedStreams,
            List<Path> tempFiles,
            List<Path> tempDirs) throws IOException, DocumentException {
        if (lab == null) {
            return;
        }
        request.setAttribute("segmentID", lab.getSegmentID());
        ByteArrayOutputStream labBuf = new ByteArrayOutputStream();
        LabPDFCreator creator = new LabPDFCreator(request, labBuf);
        creator.printPdf();
        Path savedTemp = nioFileManager.saveTempFile("consultLab" + System.nanoTime(), labBuf);
        if (savedTemp == null) {
            throw new IOException("Unable to write temporary lab PDF");
        }
        File validatedTemp = PathValidationUtils.validateApplicationTempPath(savedTemp.toFile());
        Path tempPath = validatedTemp.toPath();
        tempFiles.add(tempPath);
        if (tempPath.getParent() != null) {
            tempDirs.add(tempPath.getParent());
        }
        ByteArrayOutputStream labWithEmbedded = new ByteArrayOutputStream();
        creator.addEmbeddedDocuments(validatedTemp, labWithEmbedded);
        addBytesPart(labWithEmbedded.toByteArray(), parts, openedStreams);
    }

    private void attachEncounterFormPart(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            HttpServletResponse response,
            String demographicNo,
            EctFormData.PatientForm form,
            List<Object> parts,
            List<InputStream> openedStreams,
            List<Path> tempFiles) throws PDFGenerationException {
        if (form == null) {
            return;
        }
        String formName = form.getFormName() == null ? "" : form.getFormName();
        try {
            String formRoute = FormShortcutRouteResolver.resolve(
                    demographicNo, formName, form.getFormId(), null, null);
            FormTransportContainer container = new FormTransportContainer(response, request, formRoute);
            container.setDemographicNo(demographicNo);
            container.setProviderNo(loggedInInfo.getLoggedInProviderNo());
            container.setSubject(formName + " Form ID " + form.getFormId());
            container.setFormName(formName);
            if (request.getServletContext() != null) {
                container.setRealPath(request.getServletContext().getRealPath(File.separator));
            }
            Path rendered = faxManager.renderFaxDocument(
                    loggedInInfo, FaxManager.TransactionType.FORM, container);
            if (rendered == null) {
                throw new PDFGenerationException("Unable to render attached encounter form: " + formName);
            }
            File validatedTemp = PathValidationUtils.validateApplicationTempPath(rendered.toFile());
            tempFiles.add(validatedTemp.toPath());
            InputStream stream = Files.newInputStream(validatedTemp.toPath());
            openedStreams.add(stream);
            parts.add(stream);
        } catch (PDFGenerationException e) {
            throw new PDFGenerationException("Unable to render attached encounter form: " + formName, e);
        } catch (SQLException | IllegalArgumentException | ServletException | IOException e) {
            throw new PDFGenerationException("Unable to render attached encounter form: " + formName, e);
        }
    }

    private static void addBytesPart(
            byte[] pdfBytes, List<Object> parts, List<InputStream> openedStreams) {
        ByteArrayInputStream bais = new ByteArrayInputStream(pdfBytes);
        openedStreams.add(bais);
        parts.add(bais);
    }

    private static void logOmittedCount(DocumentType type, List<?> before, List<?> after) {
        int beforeSize = before == null ? 0 : before.size();
        int afterSize = after == null ? 0 : after.size();
        int omitted = beforeSize - afterSize;
        if (omitted > 0) {
            logger.warn("Omitted {} unowned consultation attachment(s) of type {}", omitted, type);
        }
    }

    private static void closeStreamsSafely(List<InputStream> streams) {
        for (InputStream stream : streams) {
            if (stream == null) {
                continue;
            }
            try {
                stream.close();
            } catch (IOException e) {
                logger.warn("Failed to close consultation print input stream ({})",
                        e.getClass().getSimpleName());
            }
        }
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "Temporary file and directory cleanup is confined via PathValidationUtils.validateApplicationTempPath")
    private static void cleanupTempArtifacts(List<Path> tempFiles, List<Path> tempDirs) {
        for (Path file : tempFiles) {
            if (file == null) {
                continue;
            }
            try {
                File validated = PathValidationUtils.validateApplicationTempPath(file.toFile());
                Files.deleteIfExists(validated.toPath());
            } catch (SecurityException | IOException e) {
                logger.warn("Failed to clean up temporary consultation print file ({})",
                        e.getClass().getSimpleName());
            }
        }
        for (Path dir : tempDirs) {
            if (dir == null) {
                continue;
            }
            try {
                File validated = PathValidationUtils.validateApplicationTempPath(dir.toFile());
                if (validated.isDirectory() && validated.getName().startsWith("tempPDF")) {
                    Files.deleteIfExists(validated.toPath());
                }
            } catch (SecurityException | IOException e) {
                logger.warn("Failed to clean up temporary consultation print directory ({})",
                        e.getClass().getSimpleName());
            }
        }
    }
}
