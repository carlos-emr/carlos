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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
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
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;

/**
 * Clean-room collaborator executing consultation fax validation, PDF rendering and promotion,
 * cover-page preparation, transactional queuing, uncertain-commit preservation, and post-commit
 * cleanup/audit.
 *
 * @since 2026-12-18
 */
public class ConsultationFaxSubmissionService {

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final FaxConfigDao faxConfigDao;
    private final FaxManager faxManager;
    private final ClinicDAO clinicDao;
    private final DocumentAttachmentManager documentAttachmentManager;
    private final NioFileManager nioFileManager;
    private final ConsultationManager consultationManager;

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
     * Immutable submission payload captured from validated Struts parameters.
     */
    public record SubmissionInput(
            int requestId,
            int demographicNo,
            String recipient,
            String recipientFaxNumber,
            String from,
            String sendersPhone,
            String senderFaxNumber,
            String comments,
            String transType,
            String[] faxRecipients,
            boolean coverpage) {
    }

    public String submit(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            HttpServletResponse response,
            SubmissionInput input) {
        String reqIdStr = String.valueOf(input.requestId());
        String demoStr = String.valueOf(input.demographicNo());

        request.setAttribute("reqId", reqIdStr);
        request.setAttribute("demographicId", demoStr);

        FaxAccount sender = buildSenderAccount(input);

        List<FaxConfig> rawAccounts = faxConfigDao.findAll(null, null);
        List<FaxConfig> supportedAccounts = FaxRouting.supportedAccounts(
                rawAccounts == null ? List.of() : rawAccounts);

        List<FaxRecipient> copies;
        try {
            copies = parseCopyRecipients(request, input.faxRecipients());
        } catch (IllegalArgumentException e) {
            logger.warn("Aborting consultation fax batch: malformed copy-to recipient JSON");
            request.setAttribute("errorMessage", "Invalid copy-to fax recipient entry.");
            return ActionSupport.ERROR;
        }

        FaxConfig matchedConfig = findMatchingActiveAccount(supportedAccounts, input.senderFaxNumber());
        if (matchedConfig == null) {
            logger.warn("Aborting consultation fax batch: no active supported fax account matched");
            request.setAttribute("errorMessage", "No active fax account is configured for the selected sender number.");
            return ActionSupport.ERROR;
        }

        Map<String, FaxRecipient> deduplicatedDestinations = new LinkedHashMap<>();
        List<FaxRecipient> allCandidates = new ArrayList<>();
        allCandidates.add(new FaxRecipient(input.recipient(), input.recipientFaxNumber()));
        allCandidates.addAll(copies);

        for (FaxRecipient candidate : allCandidates) {
            try {
                PhoneNumber typed = FaxDestination.readTyped(candidate.getRawFax());
                String queuedDestination = FaxDestination.forQueue(typed, matchedConfig.getProviderType());
                deduplicatedDestinations.putIfAbsent(
                        queuedDestination, FaxRecipient.typed(candidate.getName(), typed));
            } catch (FaxNumberRefusedException refused) {
                request.setAttribute("phoneFaxError", refused.getMessage());
                return enterCorrectionWorkflow(
                        request, loggedInInfo, reqIdStr, demoStr, input,
                        refused.getMessage(), supportedAccounts, copies);
            } catch (FaxProviderException providerEx) {
                return enterCorrectionWorkflow(
                        request, loggedInInfo, reqIdStr, demoStr, input,
                        FaxCoverForm.providerRefusal(request), supportedAccounts, copies);
            }
        }

        Path renderedSource;
        try {
            renderedSource = documentAttachmentManager.renderConsultationFormWithAttachments(request, response);
        } catch (PDFGenerationException | RuntimeException e) {
            logger.error("Consultation fax PDF rendering failed ({})", e.getClass().getSimpleName());
            request.setAttribute("errorMessage", "Unable to render consultation request PDF for faxing.");
            return ActionSupport.ERROR;
        }

        Path faxPdf;
        try {
            faxPdf = nioFileManager.promoteApplicationTempFile(renderedSource);
        } catch (FilePromotionException | RuntimeException e) {
            logger.error("Consultation fax PDF promotion failed ({})", e.getClass().getSimpleName());
            request.setAttribute("errorMessage", "Unable to store consultation request PDF for faxing.");
            return ActionSupport.ERROR;
        } finally {
            deleteResidualApplicationTemp(renderedSource);
        }

        Set<Path> attemptFiles = new LinkedHashSet<>();
        if (faxPdf != null) {
            attemptFiles.add(faxPdf);
        }

        String noteParam = request.getParameter("note");
        String coverNote = (noteParam != null && !noteParam.isEmpty())
                ? noteParam
                : (input.comments() == null ? "" : input.comments());

        List<FaxJob> builtFaxJobs = new ArrayList<>();
        try {
            for (Map.Entry<String, FaxRecipient> entry : deduplicatedDestinations.entrySet()) {
                Path pdfToFax = faxPdf;
                if (input.coverpage()) {
                    Path coveredPdf = faxManager.addCoverPage(
                            loggedInInfo, coverNote, entry.getValue(), sender, faxPdf);
                    if (coveredPdf == null || coveredPdf.getFileName() == null) {
                        throw new IOException("Cover page PDF was not generated");
                    }
                    attemptFiles.add(coveredPdf);
                    pdfToFax = coveredPdf;
                }

                if (pdfToFax == null || pdfToFax.getFileName() == null) {
                    throw new IOException("Prepared fax PDF filename is missing");
                }
                int pageCount = EDocUtil.getPDFPageCount(pdfToFax.toString());
                if (pageCount <= 0) {
                    throw new IOException("Prepared fax PDF has no readable pages");
                }

                FaxJob job = new FaxJob();
                job.setDestination(entry.getKey());
                job.setRecipient(entry.getValue().getName());
                job.setFile_name(pdfToFax.getFileName().toString());
                job.setNumPages(pageCount);
                job.setFax_line(matchedConfig.getFaxNumber());
                job.setStamp(new Date());
                job.setOscarUser(loggedInInfo.getLoggedInProviderNo());
                job.setDemographicNo(input.demographicNo());
                job.setStatus(FaxJob.STATUS.WAITING);
                job.setUser(matchedConfig.getFaxUser());
                job.setDirection(FaxJob.Direction.OUT);
                job.setSenderEmail(matchedConfig.getSenderEmail());
                job.setFaxAccount(sender);
                builtFaxJobs.add(job);
            }
        } catch (IOException | RuntimeException e) {
            logger.error("Consultation fax batch preparation failed ({})", e.getClass().getSimpleName());
            deleteAttemptFiles(attemptFiles, Set.of());
            request.setAttribute("printError", Boolean.TRUE);
            return ActionSupport.ERROR;
        }

        try {
            faxManager.persistAndLogConsultationFaxJobs(loggedInInfo, builtFaxJobs, input.requestId());
        } catch (RuntimeException e) {
            // CRITICAL: Never delete any file in attemptFiles on commit uncertainty.
            logger.error("Consultation fax commit outcome uncertain ({})", e.getClass().getSimpleName());
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return "faxUncertain";
        }

        Set<String> retainedFilenames = builtFaxJobs.stream()
                .map(FaxJob::getFile_name)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        deleteAttemptFiles(attemptFiles, retainedFilenames);

        try {
            LogAction.addLog(
                    loggedInInfo.getLoggedInProviderNo(),
                    LogConst.SENT,
                    LogConst.CON_FAX,
                    "CONSULT " + input.requestId());
        } catch (RuntimeException auditFailure) {
            logger.warn("Post-commit consultation fax legacy audit failed ({})",
                    auditFailure.getClass().getSimpleName());
        }

        request.setAttribute("faxSuccessful", true);
        return ActionSupport.SUCCESS;
    }

    private FaxAccount buildSenderAccount(SubmissionInput input) {
        FaxAccount sender = new FaxAccount();
        sender.setFax(input.senderFaxNumber());
        sender.setLetterheadName(input.from());
        sender.setPhone(input.sendersPhone());
        Clinic clinic = clinicDao.getClinic();
        if (clinic != null) {
            sender.setFacilityName(clinic.getClinicName());
            sender.setAddress(clinic.getClinicAddress());
        }
        return sender;
    }

    static List<FaxRecipient> parseCopyRecipients(HttpServletRequest request, String[] rawFragments) {
        List<FaxRecipient> copies = new ArrayList<>(FaxCoverForm.nativeCopies(request));
        if (rawFragments == null) {
            return copies;
        }
        for (String fragment : rawFragments) {
            if (fragment == null) {
                throw new IllegalArgumentException("Null fax recipient fragment");
            }
            try {
                JsonNode parsed = OBJECT_MAPPER.readTree("{" + fragment + "}");
                if (!(parsed instanceof ObjectNode objectNode)) {
                    throw new IllegalArgumentException("Fax recipient fragment did not parse as JSON object");
                }
                copies.add(new FaxRecipient(objectNode));
            } catch (IOException | RuntimeException e) {
                throw new IllegalArgumentException("Failed to parse fax recipient JSON fragment", e);
            }
        }
        return copies;
    }

    private static FaxConfig findMatchingActiveAccount(
            List<FaxConfig> supportedAccounts, String senderFaxNumber) {
        for (FaxConfig account : supportedAccounts) {
            if (account != null
                    && account.isActive()
                    && FaxDestination.sameAccount(account.getFaxNumber(), senderFaxNumber)) {
                return account;
            }
        }
        return null;
    }

    private String enterCorrectionWorkflow(
            HttpServletRequest request,
            LoggedInInfo loggedInInfo,
            String reqIdStr,
            String demoStr,
            SubmissionInput input,
            String message,
            List<FaxConfig> supportedAccounts,
            List<FaxRecipient> copies) {
        if ("consultRequest".equals(input.transType())) {
            EctConsultationFormRequest2Action.describeFaxCoverAttachments(
                    request, loggedInInfo, reqIdStr, demoStr, consultationManager);
        }
        request.setAttribute("transactionType", "CONSULTATION");
        request.setAttribute("demographicNo", demoStr);
        request.setAttribute("transType", input.transType());
        List<FaxConfig> activeAccounts = supportedAccounts.stream()
                .filter(FaxConfig::isActive)
                .toList();
        request.setAttribute("accounts", activeAccounts);
        return FaxCoverForm.correction(
                request, message, input.recipient(), input.recipientFaxNumber(),
                input.senderFaxNumber(), copies);
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "Residual temp deletion is confined via PathValidationUtils.validateApplicationTempPath")
    private void deleteResidualApplicationTemp(Path renderedSource) {
        if (renderedSource == null) {
            return;
        }
        try {
            File validated = PathValidationUtils.validateApplicationTempPath(renderedSource.toFile());
            Files.deleteIfExists(validated.toPath());
        } catch (SecurityException | IOException e) {
            logger.warn("Unable to remove residual consultation fax temp PDF ({})",
                    e.getClass().getSimpleName());
        }
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "Every deletion target is resolved via NioFileManager.getOscarDocument and validated via PathValidationUtils.validateExistingPath")
    private void deleteAttemptFiles(Set<Path> attemptFiles, Set<String> retainedFilenames) {
        for (Path attemptFile : attemptFiles) {
            if (attemptFile == null || attemptFile.getFileName() == null) {
                continue;
            }
            if (retainedFilenames.contains(attemptFile.getFileName().toString())) {
                continue;
            }
            try {
                Path docPath = nioFileManager.getOscarDocument(attemptFile);
                if (docPath == null || docPath.getParent() == null) {
                    continue;
                }
                File validated = PathValidationUtils.validateExistingPath(
                        docPath.toFile(), docPath.getParent().toFile());
                Files.deleteIfExists(validated.toPath());
            } catch (SecurityException | IOException e) {
                logger.warn("Unable to clean up unreferenced consultation fax attempt file ({})",
                        e.getClass().getSimpleName());
            }
        }
    }
}
