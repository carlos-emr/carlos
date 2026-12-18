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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.FaxJob.Direction;
import io.github.carlos_emr.carlos.commn.model.FaxJob.STATUS;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.fax.core.FaxAccount;
import io.github.carlos_emr.carlos.fax.core.FaxCoverForm;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.fax.provider.FaxNumberRefusedException;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.FilePromotionException;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Coordinates consultation fax validation, PDF rendering, promotion, cover-page assembly,
 * transactional queuing, and safe attempt-file cleanup.
 *
 * @since 2026-12-18
 */
@Service
public class ConsultationFaxSubmissionService {

    static final int MAX_RECIPIENTS = 50;
    static final String MISSING_SENDER_ERROR =
            "The consultation fax could not be sent because the selected sender fax account is not configured or active.";
    static final String RESULT_ERROR = "error";
    static final String RESULT_FAX_UNCERTAIN = "faxUncertain";

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final FaxConfigDao faxConfigDao;
    private final FaxManager faxManager;
    private final ClinicDAO clinicDao;
    private final DocumentAttachmentManager documentAttachmentManager;
    private final NioFileManager nioFileManager;
    private final ConsultationManager consultationManager;

    @Autowired
    public ConsultationFaxSubmissionService(
            FaxConfigDao faxConfigDao,
            FaxManager faxManager,
            ClinicDAO clinicDao,
            DocumentAttachmentManager documentAttachmentManager,
            NioFileManager nioFileManager,
            ConsultationManager consultationManager) {
        this.faxConfigDao = faxConfigDao;
        this.faxManager = faxManager;
        this.clinicDao = clinicDao;
        this.documentAttachmentManager = documentAttachmentManager;
        this.nioFileManager = nioFileManager;
        this.consultationManager = consultationManager;
    }

    /**
     * Validates recipients and sender account, renders and promotes the consultation packet,
     * attaches optional cover pages, and transactionally persists outbound {@link FaxJob} entries.
     *
     * <p><b>Preconditions:</b> The caller MUST have already verified {@code _con} READ,
     * {@code _fax} READ and WRITE, HTTP POST method, consultation fax enablement, patient record
     * access, patient-scoped {@code _con} WRITE, single-load consultation ownership, and
     * anti-alias {@code reqId} consistency.</p>
     *
     * <p><b>Transactional &amp; Uncertain-Commit Invariants:</b> All copy-to JSON parsing,
     * sender resolution, recipient normalization/deduplication, and recipient-cap enforcement
     * complete before any temporary or promoted file is created. If
     * {@link FaxManager#persistAndLogConsultationFaxJobs} throws a non-security
     * {@link RuntimeException}, the commit outcome is uncertain: NO attempt file is deleted,
     * HTTP {@code 503 Service Unavailable} is set on {@code response}, and
     * {@value #RESULT_FAX_UNCERTAIN} is returned so queued jobs never point at deleted files.</p>
     *
     * <p><b>File-Cleanup Guarantees:</b> Residual application-temp rendered PDFs are always
     * validated via {@link PathValidationUtils#validateApplicationTempPath} and deleted in
     * {@code finally}. Promoted or cover-page attempt files are deleted ONLY on confirmed
     * pre-commit failure or (for unreferenced intermediates) after confirmed commit success,
     * and every deletion verifies canonical {@code DOCUMENT_DIR} containment plus
     * {@link Path#toRealPath} equality against the original attempt path.</p>
     *
     * @param loggedInInfo     authenticated clinician context
     * @param request          HTTP servlet request
     * @param response         HTTP servlet response
     * @param submission       immutable POST parameter capture
     * @param verifiedReqId    verified consultation request ID
     * @param verifiedDemoId   verified patient demographic ID
     * @return Struts result name ({@code "success"}, {@code "preview"}, {@code "faxUncertain"}, or {@code "error"})
     */
    public String submit(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            HttpServletResponse response,
            ConsultationFaxSubmissionRequest submission,
            int verifiedReqId,
            int verifiedDemoId) {

        String reqIdStr = Integer.toString(verifiedReqId);
        String demoIdStr = Integer.toString(verifiedDemoId);
        request.setAttribute("reqId", reqIdStr);
        request.setAttribute("demographicId", demoIdStr);
        request.setAttribute(ConsultationLetterAssembler.FAX_CONTEXT_ATTRIBUTE, Boolean.TRUE);

        List<FaxConfig> supportedAccounts = FaxRouting.supportedAccounts(faxConfigDao.findAll(null, null));
        List<FaxConfig> activeAccounts = supportedAccounts.stream()
                .filter(FaxConfig::isActive)
                .toList();

        // 1. Parse all copy-to entries strictly all-or-nothing before any file creation.
        List<FaxRecipient> allCopies = new ArrayList<>(submission.nativeCopies());
        for (String fragment : submission.faxRecipients()) {
            if (fragment == null || fragment.isBlank()) {
                continue;
            }
            try {
                String trimmed = fragment.trim();
                String json = trimmed.startsWith("{") ? trimmed : "{" + trimmed + "}";
                if (!(OBJECT_MAPPER.readTree(json) instanceof ObjectNode node)) {
                    throw new IllegalArgumentException("Expected JSON object");
                }
                allCopies.add(new FaxRecipient(node));
            } catch (Exception ex) {
                LOGGER.warn("Aborted consultation fax due to malformed copy-to recipient fragment ({})",
                        ex.getClass().getName());
                request.setAttribute("errorMessage", "One or more copy-to fax recipients could not be parsed.");
                return RESULT_ERROR;
            }
        }

        // 2. Match active sender FaxConfig.
        FaxConfig matchedConfig = activeAccounts.stream()
                .filter(cfg -> FaxDestination.sameAccount(cfg.getFaxNumber(), submission.senderFaxNumber()))
                .findFirst()
                .orElse(null);
        if (matchedConfig == null) {
            request.setAttribute("errorMessage", MISSING_SENDER_ERROR);
            return RESULT_ERROR;
        }

        // 3. Populate cover-page FaxAccount from matched active FaxConfig and ClinicDAO.
        FaxAccount senderAccount = buildSenderAccount(matchedConfig, submission);

        // 4. Validate and deduplicate primary recipient + copies in insertion order.
        Map<String, FaxRecipient> destinations = new LinkedHashMap<>();
        try {
            addValidatedDestination(
                    destinations,
                    submission.recipient(),
                    submission.recipientFaxNumber(),
                    matchedConfig.getProviderType());
            for (FaxRecipient copy : allCopies) {
                String rawFax = copy.getRawFax() != null ? copy.getRawFax() : copy.getFax();
                addValidatedDestination(destinations, copy.getName(), rawFax, matchedConfig.getProviderType());
            }
        } catch (FaxNumberRefusedException refused) {
            request.setAttribute("phoneFaxError", refused.getMessage());
            return enterCorrectionWorkflow(
                    loggedInInfo, request, submission, reqIdStr, demoIdStr,
                    refused.userMessage(request), activeAccounts, allCopies);
        } catch (FaxProviderException providerEx) {
            return enterCorrectionWorkflow(
                    loggedInInfo, request, submission, reqIdStr, demoIdStr,
                    FaxCoverForm.providerRefusal(request), activeAccounts, allCopies);
        }

        if (destinations.size() > MAX_RECIPIENTS) {
            request.setAttribute("errorMessage",
                    "The consultation fax could not be sent because the number of recipients exceeds the maximum limit.");
            return RESULT_ERROR;
        }

        request.setAttribute("copyToRecipients", allCopies);

        // 5. Render consultation packet PDF (never swallowing SecurityException).
        Path renderedSource;
        try {
            renderedSource = documentAttachmentManager.renderConsultationFormWithAttachments(request, response);
        } catch (SecurityException secEx) {
            throw secEx;
        } catch (PDFGenerationException | RuntimeException ex) {
            LOGGER.error("Consultation fax PDF rendering failed ({})", ex.getClass().getName());
            request.setAttribute("errorMessage", "The consultation fax PDF could not be generated.");
            return RESULT_ERROR;
        }

        List<Path> attemptFiles = new ArrayList<>();
        List<FaxJob> builtJobs = new ArrayList<>();
        try {
            // 6. Promote temp file into clinic document store with null/filename checks.
            Path promotedPdf;
            try {
                promotedPdf = nioFileManager.promoteApplicationTempFile(renderedSource);
            } catch (FilePromotionException ex) {
                LOGGER.error("Consultation fax PDF promotion failed ({})", ex.getClass().getName());
                request.setAttribute("errorMessage", "The consultation fax document could not be stored.");
                return RESULT_ERROR;
            }
            if (promotedPdf == null || promotedPdf.getFileName() == null) {
                LOGGER.error("Consultation fax PDF promotion returned null path or missing filename");
                request.setAttribute("errorMessage", "The consultation fax document could not be stored.");
                return RESULT_ERROR;
            }
            attemptFiles.add(promotedPdf);

            // 7. Build FaxJob batch and optional cover pages.
            String noteText = !isBlank(submission.note()) ? submission.note() : safe(submission.comments());
            String oscarUser = loggedInInfo.getLoggedInProviderNo();
            for (Map.Entry<String, FaxRecipient> entry : destinations.entrySet()) {
                String queueNumber = entry.getKey();
                FaxRecipient recipient = entry.getValue();

                Path pdfToFax = promotedPdf;
                if (submission.coverpage()) {
                    pdfToFax = faxManager.addCoverPage(
                            loggedInInfo, noteText, recipient, senderAccount, promotedPdf);
                    if (pdfToFax == null || pdfToFax.getFileName() == null) {
                        throw new IOException("Cover page generation produced no file");
                    }
                    attemptFiles.add(pdfToFax);
                }

                if (pdfToFax.getFileName() == null) {
                    throw new IOException("Fax PDF path has no filename");
                }
                int pageCount = EDocUtil.getPDFPageCount(pdfToFax.toString());
                if (pageCount <= 0) {
                    throw new IOException("Fax PDF has zero pages");
                }

                FaxJob job = new FaxJob();
                job.setDestination(queueNumber);
                job.setRecipient(safe(recipient.getName()));
                job.setFile_name(pdfToFax.getFileName().toString());
                job.setNumPages(pageCount);
                job.setStamp(new Date());
                job.setStatus(STATUS.WAITING);
                job.setDirection(Direction.OUT);
                job.setFax_line(matchedConfig.getFaxNumber());
                job.setUser(matchedConfig.getFaxUser());
                job.setOscarUser(oscarUser);
                job.setDemographicNo(verifiedDemoId);
                job.setFaxAccount(senderAccount);
                builtJobs.add(job);
            }

            // 8. Transactional commit — uncertain outcome must NOT delete any attempt file.
            try {
                faxManager.persistAndLogConsultationFaxJobs(loggedInInfo, builtJobs, verifiedReqId);
            } catch (SecurityException secEx) {
                deleteValidatedAttemptFiles(attemptFiles, Set.of());
                throw secEx;
            } catch (RuntimeException uncertainEx) {
                LOGGER.error("Consultation fax commit outcome uncertain for reqId={} ({})",
                        verifiedReqId, uncertainEx.getClass().getName());
                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                return RESULT_FAX_UNCERTAIN;
            }

            // 9. Post-commit cleanup of unreferenced attempt files only.
            Set<String> referencedFilenames = new HashSet<>();
            for (FaxJob job : builtJobs) {
                if (job.getFile_name() != null) {
                    referencedFilenames.add(job.getFile_name());
                }
            }
            deleteValidatedAttemptFiles(attemptFiles, referencedFilenames);

            // 10. Best-effort legacy audit — never flips a committed fax into an error.
            try {
                LogAction.addLog(oscarUser, LogConst.SENT, LogConst.CON_FAX, "CONSULT " + reqIdStr);
            } catch (RuntimeException auditEx) {
                LOGGER.warn("Secondary consultation fax audit log failed after commit ({})",
                        auditEx.getClass().getName());
            }

            request.setAttribute("faxSuccessful", true);
            return ActionSupport.SUCCESS;

        } catch (SecurityException secEx) {
            throw secEx;
        } catch (IOException | RuntimeException prepEx) {
            LOGGER.error("Consultation fax pre-commit preparation failed ({})", prepEx.getClass().getName());
            deleteValidatedAttemptFiles(attemptFiles, Set.of());
            request.setAttribute("printError", Boolean.TRUE);
            request.setAttribute("errorMessage", "The consultation fax could not be prepared.");
            return RESULT_ERROR;
        } finally {
            deleteValidatedTempFile(renderedSource);
        }
    }

    private FaxAccount buildSenderAccount(FaxConfig matchedConfig, ConsultationFaxSubmissionRequest submission) {
        FaxAccount account = new FaxAccount(matchedConfig);
        Clinic clinic = clinicDao == null ? null : clinicDao.getClinic();
        String clinicName = clinic == null ? "" : safe(clinic.getClinicName());
        String owner = !isBlank(submission.from()) ? submission.from().trim() : clinicName;
        account.setFax(matchedConfig.getFaxNumber());
        account.setFaxNumberOwner(owner);
        account.setLetterheadName(owner);
        account.setName(!isBlank(submission.from()) ? submission.from().trim() : owner);
        account.setPhone(!isBlank(submission.sendersPhone())
                ? submission.sendersPhone().trim()
                : (clinic == null ? "" : safe(clinic.getClinicPhone())));
        account.setSubText(formatClinicSubText(clinic));
        return account;
    }

    private static String formatClinicSubText(Clinic clinic) {
        if (clinic == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        appendNonBlank(sb, clinic.getClinicAddress(), ", ");
        appendNonBlank(sb, clinic.getClinicCity(), ", ");
        appendNonBlank(sb, clinic.getClinicProvince(), " ");
        appendNonBlank(sb, clinic.getClinicPostal(), " ");
        return sb.toString().trim();
    }

    private static void appendNonBlank(StringBuilder sb, String value, String sep) {
        if (value != null && !value.isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(sep);
            }
            sb.append(value.trim());
        }
    }

    private static void addValidatedDestination(
            Map<String, FaxRecipient> destinations,
            String name,
            String rawFax,
            FaxConfig.ProviderType providerType) throws FaxProviderException {
        var typed = FaxDestination.readTyped(rawFax);
        String queueKey = FaxDestination.forQueue(typed, providerType);
        destinations.putIfAbsent(queueKey, FaxRecipient.typed(safe(name), typed));
    }

    private String enterCorrectionWorkflow(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            ConsultationFaxSubmissionRequest submission,
            String reqIdStr,
            String demoIdStr,
            String localizedMessage,
            List<FaxConfig> activeAccounts,
            List<FaxRecipient> copies) {
        if ("consultRequest".equals(submission.transType())) {
            EctConsultationFormRequest2Action.describeFaxCoverAttachments(
                    request, loggedInInfo, reqIdStr, demoIdStr, consultationManager);
        }
        request.setAttribute("transactionType", "CONSULTATION");
        request.setAttribute("demographicNo", demoIdStr);
        request.setAttribute("transType", submission.transType());
        request.setAttribute("accounts", activeAccounts);
        return FaxCoverForm.correction(
                request,
                localizedMessage,
                submission.recipient(),
                submission.recipientFaxNumber(),
                submission.senderFaxNumber(),
                copies);
    }

    private static void deleteValidatedAttemptFiles(List<Path> attemptFiles, Set<String> retainFilenames) {
        if (attemptFiles.isEmpty()) {
            return;
        }
        String docDirProp = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        if (docDirProp == null || docDirProp.isBlank()) {
            return;
        }
        File documentDir = new File(docDirProp);
        for (Path attemptPath : attemptFiles) {
            if (attemptPath == null || attemptPath.getFileName() == null) {
                continue;
            }
            if (retainFilenames.contains(attemptPath.getFileName().toString())) {
                continue;
            }
            try {
                File validated = PathValidationUtils.validateExistingPath(attemptPath.toFile(), documentDir);
                if (Files.exists(attemptPath)
                        && attemptPath.toRealPath().equals(validated.toPath().toRealPath())) {
                    Files.deleteIfExists(attemptPath);
                }
            } catch (SecurityException | IOException ex) {
                LOGGER.warn("Skipped cleanup of unvalidated or unreadable fax attempt file ({})",
                        ex.getClass().getName());
            }
        }
    }

    private static void deleteValidatedTempFile(Path tempPath) {
        if (tempPath == null) {
            return;
        }
        try {
            File validated = PathValidationUtils.validateApplicationTempPath(tempPath.toFile());
            Files.deleteIfExists(validated.toPath());
        } catch (SecurityException | IOException ex) {
            LOGGER.warn("Unable to clean up rendered consultation temp file ({})", ex.getClass().getName());
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
