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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfRenderService;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.gate.FormShortcutRouteResolver;
import io.github.carlos_emr.carlos.form.util.FormTransportContainer;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMPDFCreator;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabPDFCreator;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.ServletContext;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.apache.logging.log4j.Logger;
import org.openpdf.text.DocumentException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Assembles and streams a combined inline consultation print PDF containing the
 * consultation letter, localized non-included attachment notices, and all patient-owned
 * attachments (eForms, documents, renderable HL7 labs, HRM reports, and encounter forms).
 *
 * <p>Uses direct constructor invocation for {@link ImagePDFCreator} and
 * {@link LabPDFCreator} with zero {@link HttpServletRequest} attribute tunneling, and
 * fails closed prior to committing the HTTP response if any attachment cannot be rendered
 * or concatenated.</p>
 *
 * @since 2026-12-19
 */
@Service
public class ConsultationPacketAssemblerService {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String MISSING_CON_PRIVILEGE = "missing required sec object (_con)";
    private static final String APPLICATION_TEMP_ROOT_SEGMENT = "carlos-temp";

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationRequestDao consultationRequestDao;
    private final ConsultationManager consultationManager;
    private final AttachmentOwnershipService attachmentOwnershipService;
    private final FaxManager faxManager;

    @Autowired
    private ProgramDao programDao;
    @Autowired
    private ClinicDAO clinicDao;
    @Autowired
    private ProviderDao providerDao;
    @Autowired
    private DemographicManager demographicManager;
    @Autowired
    private DigitalSignatureManager digitalSignatureManager;
    @Autowired
    private LookupListManager lookupListManager;
    @Autowired
    private ConsultationRequestDetailsFactory consultationRequestDetailsFactory;
    @Autowired
    private Hl7TextMessageDao hl7TextMessageDao;
    @Autowired
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    @Autowired
    private HRMDocumentDao hrmDocumentDao;
    @Autowired
    private NioFileManager nioFileManager;
    @Autowired
    private HtmlPdfRenderService htmlPdfRenderService;
    @Autowired(required = false)
    private ServletContext servletContext;

    /**
     * Constructs the consultation print packet assembler service.
     *
     * @param securityInfoManager        SecurityInfoManager authorization checker
     * @param consultationRequestDao     ConsultationRequestDao consultation lookup DAO
     * @param consultationManager        ConsultationManager attached clinical items provider
     * @param attachmentOwnershipService AttachmentOwnershipService patient-ownership filter
     * @param faxManager                 FaxManager eForm and clinical form PDF renderer
     */
    @Autowired
    public ConsultationPacketAssemblerService(
            SecurityInfoManager securityInfoManager,
            ConsultationRequestDao consultationRequestDao,
            ConsultationManager consultationManager,
            AttachmentOwnershipService attachmentOwnershipService,
            FaxManager faxManager) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager);
        this.consultationRequestDao = Objects.requireNonNull(consultationRequestDao);
        this.consultationManager = Objects.requireNonNull(consultationManager);
        this.attachmentOwnershipService = Objects.requireNonNull(attachmentOwnershipService);
        this.faxManager = Objects.requireNonNull(faxManager);
    }

    /**
     * Authorizes, assembles, concatenates, and streams the combined consultation print PDF.
     *
     * @param loggedInInfo LoggedInInfo authenticated session context
     * @param request      HttpServletRequest incoming request carrying {@code reqId}
     * @param response     HttpServletResponse outgoing response for inline PDF streaming
     * @return true when the PDF was streamed or the response is already committed,
     *         false on pre-commit failure, with {@code printError} on the request
     * @throws SecurityException when patient record access or patient-scoped {@code _con} READ is denied
     */
    public boolean assembleAndStream(
            LoggedInInfo loggedInInfo, HttpServletRequest request, HttpServletResponse response) {
        Integer consultationId = parseConsultationRequestId(resolveRequestId(request));
        if (consultationId == null) {
            return failPreCommit(request, response, "Invalid or missing consultation request id");
        }

        ConsultationRequest consultation = consultationRequestDao.find(consultationId);
        if (consultation == null || consultation.getDemographicId() == null) {
            return failPreCommit(request, response, "Consultation request not found");
        }

        Integer demographicId = consultation.getDemographicId();
        String demographicStr = demographicId.toString();
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicId)
                || !securityInfoManager.hasPrivilege(
                        loggedInInfo, "_con", SecurityInfoManager.READ, demographicStr)) {
            throw new SecurityException(MISSING_CON_PRIVILEGE);
        }

        String verifiedReqIdStr = consultationId.toString();
        LogAction.addLog(
                loggedInInfo,
                LogConst.READ,
                LogConst.CON_DOCUMENT,
                "CONSULT " + verifiedReqIdStr,
                demographicStr,
                "consultation print packet");

        request.setAttribute("reqId", verifiedReqIdStr);

        List<Object> pdfParts = new ArrayList<>();
        List<InputStream> openedStreams = new ArrayList<>();
        List<Path> tempFilesToDelete = new ArrayList<>();
        List<Path> perRenderTempDirs = new ArrayList<>();

        try {
            // 1. Consultation letter
            ByteArrayOutputStream letterBuffer = new ByteArrayOutputStream();
            new ConsultationPDFCreator(request, letterBuffer, new ConsultationLetterDataAssembler.Dependencies(
                    programDao, clinicDao, providerDao, demographicManager, digitalSignatureManager,
                    lookupListManager, consultationRequestDetailsFactory)).printPdf(loggedInInfo);
            addBytePart(letterBuffer.toByteArray(), pdfParts, openedStreams);

            // Load and ownership-filter attachments
            List<EDoc> rawDocs = EDocUtil.listDocs(loggedInInfo, demographicStr, verifiedReqIdStr, EDocUtil.ATTACHED);
            List<EDoc> ownedDocs = retainOwnedWithAuditCount(
                    DocumentType.DOC, demographicId, rawDocs, EDoc::getDocId);

            List<LabResultData> rawLabs = new CommonLabResultData().populateLabResultsData(
                    loggedInInfo, demographicStr, verifiedReqIdStr, CommonLabResultData.ATTACHED);
            List<LabResultData> renderableLabs = AttachmentOwnershipService.renderableLabsOnly(rawLabs);
            List<LabResultData> ownedLabs = retainOwnedWithAuditCount(
                    DocumentType.LAB, demographicId, renderableLabs, LabResultData::getSegmentID);

            List<EFormData> rawEForms = consultationManager.getAttachedEForms(verifiedReqIdStr);
            List<EFormData> ownedEForms = retainOwnedWithAuditCount(
                    DocumentType.EFORM,
                    demographicId,
                    rawEForms,
                    ef -> (ef == null || ef.getId() == null) ? null : ef.getId().toString());

            ArrayList<HashMap<String, ? extends Object>> attachedHrms =
                    consultationManager.getAttachedHRMDocuments(loggedInInfo, demographicStr, verifiedReqIdStr);
            List<EctFormData.PatientForm> attachedForms =
                    consultationManager.getAttachedForms(loggedInInfo, consultationId.intValue(), demographicId.intValue());

            Locale locale = LocaleUtils.resolveBundleLocale(request);

            // 2. Non-included labs notice page
            List<String> labsNotIncluded = ConsultationLabsNotIncluded.describe(
                    AttachmentOwnershipService.labsNotRenderable(rawLabs), locale);
            if (!labsNotIncluded.isEmpty()) {
                addBytePart(ConsultationLabsNotIncluded.noticePage(labsNotIncluded, locale), pdfParts, openedStreams);
            }

            // 3. Non-included attachments notice page
            List<String> attachmentsNotIncluded = ConsultationAttachmentsNotIncluded.describe(
                    consultationManager, loggedInInfo, consultationId.intValue(),
                    ownedDocs.stream().filter(EDoc::isPrintable).toList(), ownedEForms,
                    attachedForms == null ? List.of() : attachedForms,
                    attachedHrms == null ? List.of() : attachedHrms,
                    locale);
            if (!attachmentsNotIncluded.isEmpty()) {
                addBytePart(
                        ConsultationAttachmentsNotIncluded.noticePage(attachmentsNotIncluded, locale),
                        pdfParts,
                        openedStreams);
            }

            // 4. Owned attached eForms
            appendAttachedEForms(loggedInInfo, demographicId.intValue(), ownedEForms,
                    pdfParts, openedStreams, tempFilesToDelete);

            // 5. Owned printable documents (lazy DOCUMENT_DIR validation)
            appendAttachedDocuments(ownedDocs, pdfParts, openedStreams);

            // 6. Owned renderable HL7 labs (direct LabPDFCreator constructor, zero request-attribute tunneling)
            appendAttachedLabs(loggedInInfo, ownedLabs, pdfParts, openedStreams, tempFilesToDelete, perRenderTempDirs);

            // 7. Attached HRM reports
            appendAttachedHrms(loggedInInfo, attachedHrms, pdfParts, openedStreams);

            // 8. Attached encounter forms
            appendAttachedForms(loggedInInfo, request, response, demographicStr, attachedForms,
                    pdfParts, openedStreams, tempFilesToDelete);

            // Concatenate into memory buffer and fail closed if any part was skipped
            ByteArrayOutputStream combinedPdf = new ByteArrayOutputStream();
            int skippedParts = ConcatPDF.concat(pdfParts, combinedPdf);
            if (skippedParts > 0) {
                throw new IOException("PDF packet concatenation skipped " + skippedParts + " attachment part(s)");
            }

            if (response.isCommitted()) {
                logger.warn("Consultation print response was already committed before PDF streaming");
                return true;
            }

            response.setContentType("application/pdf");
            response.setHeader("Content-Disposition",
                    "inline; filename=\"consultation-" + verifiedReqIdStr + ".pdf\"");
            OutputStream out = response.getOutputStream();
            combinedPdf.writeTo(out);
            out.flush();
            return true;
        } catch (SecurityException se) {
            throw se;
        } catch (IOException | PDFGenerationException | RuntimeException e) {
            logger.error("Consultation print packet assembly failed ({})", e.getClass().getSimpleName());
            if (response.isCommitted()) {
                logger.error("Cannot forward to consultation print error page because response is already committed");
                return true;
            }
            request.setAttribute("printError", Boolean.TRUE);
            String unsupportedImage = UnsupportedImageFormatException.describe(e, request);
            if (unsupportedImage != null) {
                request.setAttribute("errorMessage", unsupportedImage);
            }
            return false;
        } finally {
            closeStreamsSafely(openedStreams);
            cleanupTempFilesSafely(tempFilesToDelete);
            cleanupEmptyPerRenderDirsSafely(perRenderTempDirs);
        }
    }

    /**
     * Resolves {@code reqId} with fail-closed anti-IDOR precedence: server-set request
     * attribute takes precedence over client parameters, and a non-blank mismatch between
     * attribute and parameter is rejected with {@link SecurityException}.
     */
    static String resolveRequestId(HttpServletRequest request) {
        Object attr = request.getAttribute("reqId");
        String attrVal = attr == null ? null : attr.toString().trim();
        String param = request.getParameter("reqId");
        String paramVal = param == null ? null : param.trim();
        boolean hasAttr = attrVal != null && !attrVal.isEmpty();
        boolean hasParam = paramVal != null && !paramVal.isEmpty();
        if (hasAttr && hasParam && !attrVal.equals(paramVal)) {
            throw new SecurityException("Conflicting consultation request identifier");
        }
        return hasAttr ? attrVal : (hasParam ? paramVal : null);
    }

    private static Integer parseConsultationRequestId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            return value > 0 ? Integer.valueOf(value) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean failPreCommit(
            HttpServletRequest request, HttpServletResponse response, String logMessage) {
        logger.warn("{}", logMessage);
        if (response.isCommitted()) {
            logger.error("Consultation print response already committed during validation failure");
            return true;
        }
        request.setAttribute("printError", Boolean.TRUE);
        return false;
    }

    private <T> List<T> retainOwnedWithAuditCount(
            DocumentType type,
            Integer demographicId,
            List<T> candidates,
            java.util.function.Function<T, String> idExtractor) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<T> retained = attachmentOwnershipService.retainOwned(type, demographicId, candidates, idExtractor);
        int omittedCount = candidates.size() - (retained == null ? 0 : retained.size());
        if (omittedCount > 0) {
            logger.warn("Omitted {} non-owned {} attachment(s) from consultation print packet", omittedCount, type);
        }
        return retained == null ? List.of() : retained;
    }

    private void appendAttachedEForms(
            LoggedInInfo loggedInInfo,
            int demographicId,
            List<EFormData> ownedEForms,
            List<Object> pdfParts,
            List<InputStream> openedStreams,
            List<Path> tempFilesToDelete) throws PDFGenerationException, IOException {
        for (EFormData eForm : ownedEForms) {
            if (eForm == null || eForm.getId() == null) {
                throw new IOException("Attached eForm metadata is missing");
            }
            Path rendered = faxManager.renderFaxDocument(
                    loggedInInfo, FaxManager.TransactionType.EFORM, eForm.getId().intValue(), demographicId);
            appendValidatedTempPdf(rendered, pdfParts, openedStreams, tempFilesToDelete);
        }
    }

    private void appendAttachedDocuments(
            List<EDoc> ownedDocs, List<Object> pdfParts, List<InputStream> openedStreams)
            throws IOException, DocumentException {
        File verifiedDocDir = null;
        for (EDoc doc : ownedDocs) {
            if (doc == null) {
                throw new IOException("Attached document entry is null");
            }
            if (!doc.isPrintable()) {
                continue;
            }
            if (verifiedDocDir == null) {
                verifiedDocDir = resolveAndVerifyDocumentDir();
            }

            String validatedFileName;
            File validatedFile;
            try {
                validatedFileName = PathValidationUtils.validatePathComponent(doc.getFileName(), "document filename");
                validatedFile = PathValidationUtils.validatePath(validatedFileName, verifiedDocDir);
            } catch (SecurityException | IllegalArgumentException e) {
                throw new IOException("Attached document path failed validation");
            }

            if (doc.isImage()) {
                ByteArrayOutputStream imagePdf = new ByteArrayOutputStream();
                // Direct constructor invocation — zero HttpServletRequest attribute tunneling.
                new ImagePDFCreator(validatedFile.getAbsolutePath(), doc.getDescription(), imagePdf).printPdf();
                addBytePart(imagePdf.toByteArray(), pdfParts, openedStreams);
            } else if (doc.isPDF()) {
                InputStream fileStream = Files.newInputStream(validatedFile.toPath());
                openedStreams.add(fileStream);
                pdfParts.add(fileStream);
            } else {
                throw new IOException("Unsupported printable document attachment type");
            }
        }
    }

    private static File resolveAndVerifyDocumentDir() throws IOException {
        String configured = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        if (configured == null || configured.isBlank()) {
            throw new IOException("DOCUMENT_DIR is not configured");
        }
        try {
            File dir = PathValidationUtils.resolveConfiguredDirectory(configured, "DOCUMENT_DIR");
            if (!dir.isDirectory()) {
                throw new IOException("Configured DOCUMENT_DIR does not exist or is not a directory");
            }
            return dir;
        } catch (SecurityException e) {
            throw new IOException("Configured DOCUMENT_DIR is invalid", e);
        }
    }

    private void appendAttachedLabs(
            LoggedInInfo loggedInInfo,
            List<LabResultData> ownedLabs,
            List<Object> pdfParts,
            List<InputStream> openedStreams,
            List<Path> tempFilesToDelete,
            List<Path> perRenderTempDirs) throws IOException, DocumentException {
        if (ownedLabs.isEmpty()) {
            return;
        }
        Path renderDir = createUniqueRenderTempDir();
        perRenderTempDirs.add(renderDir);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        for (LabResultData lab : ownedLabs) {
            if (lab == null || lab.getSegmentID() == null || lab.getSegmentID().isBlank()) {
                throw new IOException("Attached HL7 lab has missing segment identifier");
            }
            Path baseLabPdf = Files.createTempFile(renderDir, "consult-lab-", ".pdf");
            File validatedBase = PathValidationUtils.validateApplicationTempPath(baseLabPdf.toFile());
            tempFilesToDelete.add(validatedBase.toPath());

            LabPDFCreator labPdfCreator;
            try (OutputStream labOut = Files.newOutputStream(validatedBase.toPath())) {
                // Direct 4-arg constructor — NEVER new LabPDFCreator(request, out) or attribute tunneling.
                labPdfCreator = new LabPDFCreator(labOut, lab.getSegmentID().trim(), providerNo, hl7TextMessageDao);
                labPdfCreator.printPdf();
            }

            ByteArrayOutputStream withEmbedded = new ByteArrayOutputStream();
            labPdfCreator.addEmbeddedDocuments(validatedBase, withEmbedded);
            addBytePart(withEmbedded.toByteArray(), pdfParts, openedStreams);
        }
    }

    private void appendAttachedHrms(
            LoggedInInfo loggedInInfo,
            List<? extends Map<String, ?>> attachedHrms,
            List<Object> pdfParts,
            List<InputStream> openedStreams) throws IOException, PDFGenerationException {
        if (attachedHrms == null) {
            return;
        }
        for (Map<String, ?> report : attachedHrms) {
            if (report == null) {
                throw new IOException("Attached HRM report entry is null");
            }
            Integer hrmId = coerceHrmId(report.get("id"));
            ByteArrayOutputStream hrmBuffer = new ByteArrayOutputStream();
            new HRMPDFCreator(hrmBuffer, hrmId, loggedInInfo, new HRMPDFCreator.Collaborators(
                    securityInfoManager, hrmDocumentToDemographicDao, hrmDocumentDao,
                    new ConvertToEdoc.Services(nioFileManager, htmlPdfRenderService, servletContext))).printPdf();
            addBytePart(hrmBuffer.toByteArray(), pdfParts, openedStreams);
        }
    }

    /**
     * Coerces an HRM report {@code "id"} from any integral {@link Number} or ASCII-digits
     * {@link String} into a positive {@link Integer}, failing closed on null, fractional,
     * non-numeric, or overflowing values.
     */
    static Integer coerceHrmId(Object rawId) throws IOException {
        if (rawId == null) {
            throw new IOException("Attached HRM report is missing an id");
        }
        if (rawId instanceof Integer i) {
            if (i.intValue() <= 0) {
                throw new IOException("Attached HRM report id must be positive");
            }
            return i;
        }
        if (rawId instanceof Number num) {
            if (num instanceof BigInteger bi) {
                try {
                    int val = bi.intValueExact();
                    if (val <= 0) {
                        throw new IOException("Attached HRM report id must be positive");
                    }
                    return Integer.valueOf(val);
                } catch (ArithmeticException e) {
                    throw new IOException("Attached HRM report id overflows integer range");
                }
            }
            if (num instanceof BigDecimal bd) {
                try {
                    int val = bd.intValueExact();
                    if (val <= 0) {
                        throw new IOException("Attached HRM report id must be positive");
                    }
                    return Integer.valueOf(val);
                } catch (ArithmeticException e) {
                    throw new IOException("Attached HRM report id is not an exact integer");
                }
            }
            if (num instanceof Double || num instanceof Float) {
                double d = num.doubleValue();
                if (!Double.isFinite(d) || d != Math.rint(d) || d <= 0d || d > Integer.MAX_VALUE) {
                    throw new IOException("Attached HRM report id is not a valid positive integer");
                }
                return Integer.valueOf((int) d);
            }
            long longVal = num.longValue();
            if (longVal <= 0L || longVal > Integer.MAX_VALUE) {
                throw new IOException("Attached HRM report id is out of integer range");
            }
            return Integer.valueOf((int) longVal);
        }
        if (rawId instanceof String str) {
            String trimmed = str.trim();
            if (trimmed.isEmpty() || !isAsciiDigits(trimmed)) {
                throw new IOException("Attached HRM report id is not a valid ASCII integer");
            }
            try {
                int parsed = Integer.parseInt(trimmed);
                if (parsed <= 0) {
                    throw new IOException("Attached HRM report id must be positive");
                }
                return Integer.valueOf(parsed);
            } catch (NumberFormatException e) {
                throw new IOException("Attached HRM report id overflows integer range");
            }
        }
        throw new IOException("Attached HRM report id has unsupported type");
    }

    private static boolean isAsciiDigits(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return true;
    }

    private void appendAttachedForms(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            HttpServletResponse response,
            String demographicStr,
            List<EctFormData.PatientForm> attachedForms,
            List<Object> pdfParts,
            List<InputStream> openedStreams,
            List<Path> tempFilesToDelete) throws IOException, PDFGenerationException {
        if (attachedForms == null) {
            return;
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        for (EctFormData.PatientForm form : attachedForms) {
            if (form == null || form.formId == null || form.getFormName() == null || form.getFormName().isBlank()) {
                throw new IOException("Attached encounter form entry is missing required fields");
            }
            try {
                String formPath = FormShortcutRouteResolver.resolve(
                        demographicStr, form.getFormName(), form.getFormId(), null, providerNo);
                FormTransportContainer container = new FormTransportContainer(response, request, formPath);
                container.setDemographicNo(demographicStr);
                container.setProviderNo(providerNo);
                container.setFormName(form.getFormName());
                Path rendered = faxManager.renderFaxDocument(
                        loggedInInfo, FaxManager.TransactionType.FORM, container);
                appendValidatedTempPdf(rendered, pdfParts, openedStreams, tempFilesToDelete);
            } catch (SQLException | ServletException | IllegalArgumentException e) {
                throw new IOException("Failed to render attached encounter form");
            }
        }
    }

    private static void appendValidatedTempPdf(
            Path renderedPath,
            List<Object> pdfParts,
            List<InputStream> openedStreams,
            List<Path> tempFilesToDelete) throws IOException {
        if (renderedPath == null) {
            throw new IOException("Attachment renderer returned no temporary PDF path");
        }
        File validated;
        try {
            validated = PathValidationUtils.validateApplicationTempPath(renderedPath.toFile());
        } catch (SecurityException e) {
            throw new IOException("Rendered temporary attachment path failed containment check");
        }
        tempFilesToDelete.add(validated.toPath());
        InputStream stream = Files.newInputStream(validated.toPath());
        openedStreams.add(stream);
        pdfParts.add(stream);
    }

    private static Path createUniqueRenderTempDir() throws IOException {
        Path appTempRoot = Paths.get(System.getProperty("java.io.tmpdir"), APPLICATION_TEMP_ROOT_SEGMENT);
        Files.createDirectories(appTempRoot);
        return Files.createTempDirectory(appTempRoot, "consult-print-");
    }

    private static void addBytePart(
            byte[] pdfBytes, List<Object> pdfParts, List<InputStream> openedStreams) {
        ByteArrayInputStream stream = new ByteArrayInputStream(pdfBytes);
        openedStreams.add(stream);
        pdfParts.add(stream);
    }

    private static void closeStreamsSafely(List<InputStream> streams) {
        for (InputStream stream : streams) {
            try {
                stream.close();
            } catch (IOException e) {
                logger.warn("Failed to close consultation print attachment stream ({})", e.getClass().getSimpleName());
            }
        }
    }

    private static void cleanupTempFilesSafely(List<Path> tempFiles) {
        for (Path path : tempFiles) {
            try {
                File validated = PathValidationUtils.validateApplicationTempPath(path.toFile());
                Files.deleteIfExists(validated.toPath());
            } catch (SecurityException | IOException e) {
                logger.warn("Failed to delete consultation print temp file ({})", e.getClass().getSimpleName());
            }
        }
    }

    private static void cleanupEmptyPerRenderDirsSafely(List<Path> dirs) {
        for (Path dir : dirs) {
            try {
                File validated = PathValidationUtils.validateApplicationTempPath(dir.toFile());
                // Files.deleteIfExists only removes a directory if it is empty; never touches shared roots.
                Files.deleteIfExists(validated.toPath());
            } catch (SecurityException | IOException e) {
                logger.warn("Failed to remove per-render consultation temp directory ({})",
                        e.getClass().getSimpleName());
            }
        }
    }
}
