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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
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
import java.util.Objects;
import java.util.Set;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Orchestrates validation, PDF rendering, clinic document-store promotion, and
 * transactional queuing for outbound consultation request faxes.
 *
 * @since 2026-12-19
 */
@Service
public class ConsultationFaxSubmissionService {

    static final int MAX_RECIPIENTS_PER_SUBMISSION = 50;
    static final String RESULT_PREVIEW = "preview";
    static final String RESULT_FAX_UNCERTAIN = "faxUncertain";
    static final String RESULT_ERROR = PageSupport.ERROR;
    static final String RESULT_SUCCESS = PageSupport.SUCCESS;

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();
    private static final String MISSING_CON_PRIVILEGE = "missing required sec object (_con)";
    private static final String MISSING_FAX_PRIVILEGE = "missing required sec object (_fax)";
    private static final String SENDER_NOT_CONFIGURED_MESSAGE =
            "The fax could not be sent because the selected sender fax account is not configured or inactive.";

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationRequestDao consultationRequestDao;
    private final FaxConfigDao faxConfigDao;
    private final FaxManager faxManager;
    private final ClinicDAO clinicDao;
    private final DocumentAttachmentManager documentAttachmentManager;
    private final NioFileManager nioFileManager;
    private final ConsultationManager consultationManager;

    /**
     * Constructs the consultation fax submission service with required collaborators.
     *
     * @param securityInfoManager       SecurityInfoManager authorization checker
     * @param consultationRequestDao    ConsultationRequestDao consultation lookup DAO
     * @param faxConfigDao              FaxConfigDao fax gateway configuration DAO
     * @param faxManager                FaxManager cover-page and transactional queue service
     * @param clinicDao                 ClinicDAO clinic metadata DAO
     * @param documentAttachmentManager DocumentAttachmentManager consultation packet renderer
     * @param nioFileManager            NioFileManager temp-to-document promotion manager
     * @param consultationManager       ConsultationManager consultation attachment metadata manager
     */
    @Autowired
    public ConsultationFaxSubmissionService(
            SecurityInfoManager securityInfoManager,
            ConsultationRequestDao consultationRequestDao,
            FaxConfigDao faxConfigDao,
            FaxManager faxManager,
            ClinicDAO clinicDao,
            DocumentAttachmentManager documentAttachmentManager,
            NioFileManager nioFileManager,
            ConsultationManager consultationManager) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager);
        this.consultationRequestDao = Objects.requireNonNull(consultationRequestDao);
        this.faxConfigDao = Objects.requireNonNull(faxConfigDao);
        this.faxManager = Objects.requireNonNull(faxManager);
        this.clinicDao = Objects.requireNonNull(clinicDao);
        this.documentAttachmentManager = Objects.requireNonNull(documentAttachmentManager);
        this.nioFileManager = Objects.requireNonNull(nioFileManager);
        this.consultationManager = Objects.requireNonNull(consultationManager);
    }

    /**
     * Validates, renders, promotes, and transactionally queues outbound fax jobs for a
     * consultation request.
     *
     * <p><strong>Preconditions &amp; Authorization Invariants:</strong></p>
     * <ul>
     *   <li>Caller holds {@code _con} READ, {@code _fax} READ, and {@code _fax} WRITE privileges.</li>
     *   <li>HTTP request method is {@code POST}; non-POST callers receive HTTP 405 with {@code Allow: POST}
     *       and Struts result {@link ActionSupport#NONE}.</li>
     *   <li>Consultation faxing is enabled in {@link CarlosProperties#isConsultationFaxEnabled()};
     *       otherwise {@link SecurityException} ({@code "consultation fax is disabled"}) is thrown.</li>
     *   <li>The target {@link ConsultationRequest} is loaded once via {@link ConsultationRequestDao#find(Object)},
     *       verified to exist and belong to the posted {@code demographicNo}, and the caller must hold
     *       both {@link SecurityInfoManager#isAllowedAccessToPatientRecord(LoggedInInfo, Integer)} and
     *       patient-scoped {@code _con} WRITE. Any conflicting {@code reqId} parameter alias throws
     *       {@link SecurityException}.</li>
     *   <li>All copy-to JSON fragments are parsed strictly all-or-nothing, the sender fax account is
     *       matched against active supported {@link FaxConfig} rows, every recipient destination is
     *       validated and deduplicated within the {@value #MAX_RECIPIENTS_PER_SUBMISSION}-recipient cap
     *       before PDF rendering begins.</li>
     * </ul>
     *
     * <p><strong>Transactional Commit &amp; Uncertain-Outcome Invariants:</strong></p>
     * <ul>
     *   <li>All prepared {@link FaxJob}s are persisted and logged atomically via
     *       {@link FaxManager#persistAndLogConsultationFaxJobs(LoggedInInfo, List, int)}.</li>
     *   <li>If {@code persistAndLogConsultationFaxJobs} throws any non-security {@link RuntimeException},
     *       the commit outcome is uncertain (a lost commit acknowledgement may have left {@code WAITING}
     *       jobs referencing the promoted/cover-page PDFs). In this state, this method <strong>MUST NOT</strong>
     *       delete any attempt file in {@code DOCUMENT_DIR}, sets HTTP status {@code 503}
     *       ({@link HttpServletResponse#SC_SERVICE_UNAVAILABLE}), and returns {@code "faxUncertain"}.</li>
     *   <li>{@link SecurityException} is never swallowed anywhere in this workflow and always propagates.</li>
     *   <li>Post-commit {@link LogAction} auditing executes inside a non-fatal catch block so a secondary
     *       audit failure logs a warning and never converts a committed fax into an error.</li>
     * </ul>
     *
     * <p><strong>File-Cleanup Guarantees:</strong></p>
     * <ul>
     *   <li>Any residual application-temp PDF produced by {@link DocumentAttachmentManager} is always
     *       cleaned up in {@code finally} after validation via
     *       {@link PathValidationUtils#validateApplicationTempPath(File)}.</li>
     *   <li>Before deleting any attempt file in {@code DOCUMENT_DIR} (either all attempt files on
     *       pre-commit failure or unreferenced base files after commit success), containment within
     *       canonical {@code DOCUMENT_DIR} is verified via
     *       {@link PathValidationUtils#validateExistingPath(File, File)} AND canonical path equality
     *       ({@link Path#toRealPath(java.nio.file.LinkOption...)}) is checked against the resolved
     *       {@code DOCUMENT_DIR} entry so filename collisions can never delete unrelated documents.</li>
     * </ul>
     *
     * @param loggedInInfo LoggedInInfo authenticated session context
     * @param request      HttpServletRequest incoming HTTP request
     * @param response     HttpServletResponse outgoing HTTP response
     * @param input        ConsultationFaxSubmissionInput immutable snapshot of posted cover-page fields
     * @return String Struts result code ({@code "success"}, {@code "preview"}, {@code "faxUncertain"},
     *         {@code "error"}, or {@link ActionSupport#NONE})
     * @throws SecurityException if privileges, feature flags, patient access, ownership, or anti-alias
     *                           invariants fail
     */
    public String submit(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            HttpServletResponse response,
            ConsultationFaxSubmissionInput input) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null)
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException(MISSING_FAX_PRIVILEGE);
        }

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return PageSupport.NONE;
        }

        if (!CarlosProperties.getInstance().isConsultationFaxEnabled()) {
            throw new SecurityException("consultation fax is disabled");
        }

        int demographicNo = parseRequiredPositiveInt(input.demographicNo(), MISSING_CON_PRIVILEGE);
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, Integer.valueOf(demographicNo))
                || !securityInfoManager.hasPrivilege(
                        loggedInInfo, "_con", SecurityInfoManager.WRITE, Integer.toString(demographicNo))) {
            throw new SecurityException(MISSING_CON_PRIVILEGE);
        }

        int verifiedReqId = parseRequiredPositiveInt(input.requestId(), MISSING_CON_PRIVILEGE);
        validateAntiAliasRequestId(input.reqIdAlias(), verifiedReqId);

        ConsultationRequest consultation = consultationRequestDao.find(Integer.valueOf(verifiedReqId));
        if (consultation == null
                || consultation.getDemographicId() == null
                || consultation.getDemographicId().intValue() != demographicNo) {
            throw new SecurityException(MISSING_CON_PRIVILEGE);
        }

        String verifiedReqIdStr = Integer.toString(verifiedReqId);
        String verifiedDemoStr = Integer.toString(demographicNo);
        request.setAttribute("reqId", verifiedReqIdStr);
        request.setAttribute("demographicId", verifiedDemoStr);
        request.setAttribute("demographicNo", verifiedDemoStr);
        request.setAttribute("transType", input.transType());
        request.setAttribute("transactionType", FaxManager.TransactionType.CONSULTATION.name());

        List<FaxConfig> supportedAccounts = FaxRouting.supportedAccounts(faxConfigDao.findAll(null, null));
        List<FaxConfig> activeAccounts = supportedAccounts.stream()
                .filter(Objects::nonNull)
                .filter(FaxConfig::isActive)
                .toList();

        List<FaxRecipient> parsedCopies;
        try {
            parsedCopies = parseAllCopiesStrict(input);
        } catch (IllegalArgumentException parseError) {
            logger.warn("Aborting consultation fax submission due to malformed copy-to recipient payload");
            request.setAttribute("errorMessage", "One or more copy-to fax recipients could not be parsed.");
            return RESULT_ERROR;
        }

        FaxConfig matchedConfig = findMatchingActiveSender(activeAccounts, input.senderFaxNumber());
        if (matchedConfig == null) {
            request.setAttribute("errorMessage", SENDER_NOT_CONFIGURED_MESSAGE);
            return RESULT_ERROR;
        }

        FaxAccount senderAccount = buildSenderAccount(matchedConfig, input);

        Map<String, ValidatedRecipient> deduplicatedRecipients;
        try {
            deduplicatedRecipients = validateAndDeduplicateRecipients(
                    input, parsedCopies, matchedConfig.getProviderType());
        } catch (FaxNumberRefusedException refused) {
            request.setAttribute("phoneFaxError", refused.getMessage());
            return enterCorrectionWorkflow(
                    loggedInInfo, request, verifiedReqIdStr, verifiedDemoStr, input,
                    activeAccounts, parsedCopies, refused.userMessage(request));
        } catch (FaxProviderException providerRefused) {
            return enterCorrectionWorkflow(
                    loggedInInfo, request, verifiedReqIdStr, verifiedDemoStr, input,
                    activeAccounts, parsedCopies, FaxCoverForm.providerRefusal(request));
        } catch (RecipientCapExceededException capExceeded) {
            request.setAttribute("errorMessage",
                    "Too many fax recipients specified (maximum " + MAX_RECIPIENTS_PER_SUBMISSION + ").");
            return RESULT_ERROR;
        }

        String noteRefusal = input.coverpage() ? FaxCoverForm.noteRefusal(request, input.effectiveCoverNote()) : null;
        if (noteRefusal != null) {
            return enterCorrectionWorkflow(
                    loggedInInfo, request, verifiedReqIdStr, verifiedDemoStr, input,
                    activeAccounts, parsedCopies, noteRefusal);
        }

        request.setAttribute(ConsultationLetterDataAssembler.FAX_TRANSMISSION_ATTRIBUTE, Boolean.TRUE);
        request.setAttribute(ConsultationLetterDataAssembler.FAX_COPY_TO_ATTRIBUTE, parsedCopies);

        Path tempCombinedPdf = null;
        List<Path> attemptFiles = new ArrayList<>();
        try {
            tempCombinedPdf = renderCombinedPdf(request, response);
            if (tempCombinedPdf == null) {
                request.setAttribute("errorMessage", "Unable to generate consultation fax document.");
                return RESULT_ERROR;
            }

            Path promotedPdf = promoteCombinedPdf(tempCombinedPdf);
            if (promotedPdf == null || promotedPdf.getFileName() == null) {
                request.setAttribute("errorMessage", "Unable to store consultation fax document.");
                return RESULT_ERROR;
            }
            attemptFiles.add(promotedPdf);

            List<FaxJob> faxJobs = buildFaxJobs(
                    loggedInInfo,
                    demographicNo,
                    input,
                    matchedConfig,
                    senderAccount,
                    deduplicatedRecipients,
                    promotedPdf,
                    attemptFiles);

            return commitAndAuditBatch(loggedInInfo, request, response, verifiedReqId, faxJobs, attemptFiles);
        } catch (SecurityException se) {
            deleteValidatedAttemptFiles(attemptFiles, Set.of());
            throw se;
        } catch (PDFGenerationException | FilePromotionException e) {
            logger.error("Consultation fax rendering or promotion failed ({})", e.getClass().getSimpleName());
            deleteValidatedAttemptFiles(attemptFiles, Set.of());
            String unsupportedImage = UnsupportedImageFormatException.describe(e, request);
            request.setAttribute("errorMessage",
                    unsupportedImage != null ? unsupportedImage : "Unable to prepare consultation fax document.");
            return RESULT_ERROR;
        } catch (IOException | RuntimeException e) {
            logger.error("Consultation fax batch preparation failed ({})", e.getClass().getSimpleName());
            deleteValidatedAttemptFiles(attemptFiles, Set.of());
            request.setAttribute("printError", Boolean.TRUE);
            request.setAttribute("errorMessage", "Unable to prepare consultation fax jobs.");
            return RESULT_ERROR;
        } finally {
            cleanupApplicationTempFileSafely(tempCombinedPdf);
        }
    }

    private record ValidatedRecipient(FaxRecipient recipient, String queuedDestination) {
    }

    private static final class RecipientCapExceededException extends Exception {
        private static final long serialVersionUID = 1L;
    }

    private static int parseRequiredPositiveInt(String raw, String securityMessage) {
        if (raw == null || raw.isBlank()) {
            throw new SecurityException(securityMessage);
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            if (parsed <= 0) {
                throw new SecurityException(securityMessage);
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new SecurityException(securityMessage);
        }
    }

    private static void validateAntiAliasRequestId(String reqIdAlias, int verifiedReqId) {
        if (reqIdAlias == null || reqIdAlias.isBlank()) {
            return;
        }
        if (!reqIdAlias.trim().equals(Integer.toString(verifiedReqId))) {
            throw new SecurityException("conflicting consultation request id alias");
        }
    }

    private static List<FaxRecipient> parseAllCopiesStrict(ConsultationFaxSubmissionInput input) {
        List<FaxRecipient> copies = new ArrayList<>(input.nativeCopies());
        for (String fragment : input.faxRecipientFragments()) {
            if (fragment == null || fragment.isBlank()) {
                throw new IllegalArgumentException("Blank copy-to recipient fragment");
            }
            try {
                JsonNode parsed = JSON_MAPPER.readTree("{" + fragment + "}");
                if (!(parsed instanceof ObjectNode objectNode)) {
                    throw new IllegalArgumentException("Copy-to recipient fragment must be a JSON object");
                }
                copies.add(new FaxRecipient(objectNode));
            } catch (IOException | RuntimeException e) {
                throw new IllegalArgumentException("Malformed copy-to recipient JSON fragment", e);
            }
        }
        return copies;
    }

    private static FaxConfig findMatchingActiveSender(List<FaxConfig> activeAccounts, String submittedSenderFax) {
        if (submittedSenderFax == null || submittedSenderFax.isBlank()) {
            return null;
        }
        for (FaxConfig account : activeAccounts) {
            if (account.isActive() && FaxDestination.sameAccount(account.getFaxNumber(), submittedSenderFax)) {
                return account;
            }
        }
        return null;
    }

    private FaxAccount buildSenderAccount(FaxConfig matchedConfig, ConsultationFaxSubmissionInput input) {
        FaxAccount senderAccount = new FaxAccount(matchedConfig);
        senderAccount.setFax(matchedConfig.getFaxNumber());
        senderAccount.setFaxNumberOwner(matchedConfig.getAccountName());
        senderAccount.setName(input.from());
        senderAccount.setLetterheadName(input.from());
        senderAccount.setPhone(input.sendersPhone());

        Clinic clinic = clinicDao.getClinic();
        if (clinic != null) {
            senderAccount.setFacilityName(clinic.getClinicName());
            senderAccount.setSubText(clinic.getClinicName());
            senderAccount.setAddress(clinic.getClinicAddress());
            if (senderAccount.getFaxNumberOwner() == null || senderAccount.getFaxNumberOwner().isBlank()) {
                senderAccount.setFaxNumberOwner(clinic.getClinicName());
            }
            if (senderAccount.getPhone() == null || senderAccount.getPhone().isBlank()) {
                senderAccount.setPhone(clinic.getClinicPhone());
            }
        }
        return senderAccount;
    }

    private static Map<String, ValidatedRecipient> validateAndDeduplicateRecipients(
            ConsultationFaxSubmissionInput input,
            List<FaxRecipient> copies,
            FaxConfig.ProviderType providerType)
            throws FaxProviderException, RecipientCapExceededException {
        Map<String, ValidatedRecipient> deduplicated = new LinkedHashMap<>();

        addValidatedRecipient(deduplicated, input.recipient(), input.recipientFaxNumber(), providerType);
        for (FaxRecipient copy : copies) {
            String rawFax = copy.getRawFax() != null ? copy.getRawFax() : copy.getFax();
            addValidatedRecipient(deduplicated, copy.getName(), rawFax, providerType);
        }
        return deduplicated;
    }

    private static void addValidatedRecipient(
            Map<String, ValidatedRecipient> deduplicated,
            String name,
            String rawFax,
            FaxConfig.ProviderType providerType)
            throws FaxProviderException, RecipientCapExceededException {
        PhoneNumber typed = FaxDestination.readTyped(rawFax);
        String queued = FaxDestination.forQueue(typed, providerType);
        if (!deduplicated.containsKey(queued) && deduplicated.size() >= MAX_RECIPIENTS_PER_SUBMISSION) {
            throw new RecipientCapExceededException();
        }
        FaxRecipient typedRecipient = FaxRecipient.typed(name == null ? "" : name.trim(), typed);
        deduplicated.putIfAbsent(queued, new ValidatedRecipient(typedRecipient, queued));
    }

    private String enterCorrectionWorkflow(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            String verifiedReqIdStr,
            String verifiedDemoStr,
            ConsultationFaxSubmissionInput input,
            List<FaxConfig> activeAccounts,
            List<FaxRecipient> copies,
            String correctionMessage) {
        if ("consultRequest".equals(input.transType())) {
            EctConsultationFormRequestController.describeFaxCoverAttachments(
                    request, loggedInInfo, verifiedReqIdStr, verifiedDemoStr, consultationManager);
        }
        request.setAttribute("transactionType", FaxManager.TransactionType.CONSULTATION.name());
        request.setAttribute("demographicNo", verifiedDemoStr);
        request.setAttribute("transType", input.transType());
        request.setAttribute("accounts", activeAccounts);
        return FaxCoverForm.correction(
                request,
                correctionMessage,
                input.recipient(),
                input.recipientFaxNumber(),
                input.senderFaxNumber(),
                copies);
    }

    private Path renderCombinedPdf(HttpServletRequest request, HttpServletResponse response)
            throws PDFGenerationException {
        return documentAttachmentManager.renderConsultationFormWithAttachments(request, response);
    }

    private Path promoteCombinedPdf(Path tempCombinedPdf) throws FilePromotionException {
        return nioFileManager.promoteApplicationTempFile(tempCombinedPdf);
    }

    private List<FaxJob> buildFaxJobs(
            LoggedInInfo loggedInInfo,
            int demographicNo,
            ConsultationFaxSubmissionInput input,
            FaxConfig matchedConfig,
            FaxAccount senderAccount,
            Map<String, ValidatedRecipient> recipients,
            Path promotedPdf,
            List<Path> attemptFiles) throws IOException {
        List<FaxJob> jobs = new ArrayList<>(recipients.size());
        String coverNote = input.effectiveCoverNote();
        Date now = new Date();

        for (ValidatedRecipient entry : recipients.values()) {
            Path finalPdf = promotedPdf;
            if (input.coverpage()) {
                finalPdf = faxManager.addCoverPage(
                        loggedInInfo, coverNote, entry.recipient(), senderAccount, promotedPdf);
                if (finalPdf == null) {
                    throw new IOException("Cover page generation returned no document path");
                }
                attemptFiles.add(finalPdf);
            }

            Path finalFileNamePath = finalPdf.getFileName();
            if (finalFileNamePath == null || finalFileNamePath.toString().isBlank()) {
                throw new IOException("Fax document has no usable filename");
            }

            int pageCount = EDocUtil.getPDFPageCount(finalPdf.toString());
            if (pageCount <= 0) {
                throw new IOException("Fax document has zero renderable pages");
            }

            FaxJob job = new FaxJob();
            job.setFile_name(finalFileNamePath.toString());
            job.setDocumentPath(finalPdf);
            job.setFax_line(matchedConfig.getFaxNumber());
            job.setDestination(entry.queuedDestination());
            job.setRecipient(entry.recipient().getName());
            job.setStatus(FaxJob.STATUS.WAITING);
            job.setDocument("Consultation Request");
            job.setUser(matchedConfig.getFaxUser());
            job.setPassword(matchedConfig.getFaxPasswd());
            job.setSenderEmail(matchedConfig.getSenderEmail());
            job.setNumPages(Integer.valueOf(pageCount));
            job.setStamp(now);
            job.setOscarUser(loggedInInfo.getLoggedInProviderNo());
            job.setDemographicNo(Integer.valueOf(demographicNo));
            job.setDirection(FaxJob.Direction.OUT);
            job.setFaxAccount(senderAccount);
            jobs.add(job);
        }
        return jobs;
    }

    private String commitAndAuditBatch(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            HttpServletResponse response,
            int verifiedReqId,
            List<FaxJob> faxJobs,
            List<Path> attemptFiles) {
        try {
            faxManager.persistAndLogConsultationFaxJobs(loggedInInfo, faxJobs, verifiedReqId);
        } catch (SecurityException se) {
            throw se;
        } catch (RuntimeException commitFailure) {
            // Uncertain commit outcome: DO NOT delete any attempt file.
            logger.error("Consultation fax transactional commit outcome is uncertain ({})",
                    commitFailure.getClass().getSimpleName());
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return RESULT_FAX_UNCERTAIN;
        }

        Set<Path> referencedRealPaths = collectReferencedRealPaths(faxJobs);
        deleteValidatedAttemptFiles(attemptFiles, referencedRealPaths);

        try {
            LogAction.addLog(
                    loggedInInfo.getLoggedInProviderNo(),
                    LogConst.SENT,
                    LogConst.CON_FAX,
                    "CONSULT " + verifiedReqId);
        } catch (RuntimeException auditFailure) {
            logger.warn("Post-commit consultation fax audit log failed ({})",
                    auditFailure.getClass().getSimpleName());
        }

        request.setAttribute("faxSuccessful", Boolean.TRUE);
        return RESULT_SUCCESS;
    }

    private Set<Path> collectReferencedRealPaths(List<FaxJob> faxJobs) {
        Set<Path> retained = new HashSet<>();
        for (FaxJob job : faxJobs) {
            Path path = job.getDocumentPath();
            if (path == null) {
                continue;
            }
            try {
                retained.add(path.toRealPath());
            } catch (IOException ignored) {
                retained.add(path.toAbsolutePath().normalize());
            }
        }
        return retained;
    }

    private void deleteValidatedAttemptFiles(List<Path> attemptFiles, Set<Path> retainedRealPaths) {
        if (attemptFiles.isEmpty()) {
            return;
        }
        String docDirProp = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        if (docDirProp == null || docDirProp.isBlank()) {
            return;
        }
        File docDir;
        Path canonicalDocDir;
        try {
            docDir = PathValidationUtils.resolveConfiguredDirectory(docDirProp, "DOCUMENT_DIR");
            canonicalDocDir = docDir.toPath().toRealPath();
        } catch (IOException | SecurityException e) {
            logger.warn("Cannot resolve canonical DOCUMENT_DIR during fax attempt cleanup");
            return;
        }

        for (Path candidate : attemptFiles) {
            if (candidate == null || candidate.getFileName() == null) {
                continue;
            }
            try {
                File validated = PathValidationUtils.validateExistingPath(candidate.toFile(), docDir);
                Path candidateReal = validated.toPath().toRealPath();
                if (retainedRealPaths.contains(candidateReal)) {
                    continue;
                }
                Path expectedInDocDir = canonicalDocDir.resolve(candidate.getFileName().toString()).toRealPath();
                if (!candidateReal.equals(expectedInDocDir)) {
                    logger.warn("Skipping attempt file deletion: canonical path mismatch in DOCUMENT_DIR");
                    continue;
                }
                Files.deleteIfExists(candidateReal);
            } catch (SecurityException | IOException e) {
                logger.warn("Skipping cleanup of consultation fax attempt file ({})", e.getClass().getSimpleName());
            }
        }
    }

    private static void cleanupApplicationTempFileSafely(Path tempFile) {
        if (tempFile == null) {
            return;
        }
        try {
            File validated = PathValidationUtils.validateApplicationTempPath(tempFile.toFile());
            Files.deleteIfExists(validated.toPath());
        } catch (SecurityException | IOException e) {
            logger.warn("Unable to clean up consultation fax temporary file ({})", e.getClass().getSimpleName());
        }
    }
}
