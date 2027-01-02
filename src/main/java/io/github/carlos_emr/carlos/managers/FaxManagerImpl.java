/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * Originally written for The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia.
 * Portions contributed by Magenta Health.
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.FaxClientLog;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.FaxJob.STATUS;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.annotation.DocumentPatientLink;
import io.github.carlos_emr.carlos.fax.core.FaxAccount;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.fax.core.FaxSchedulerJob;
import io.github.carlos_emr.carlos.fax.core.FaxSender;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import io.github.carlos_emr.carlos.form.util.FormTransportContainer;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.util.ConcatPDF;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.LogSafe;

/**
 * Default {@link FaxManager} implementation.
 *
 * <p><strong>Stubbed render paths:</strong> the deprecated {@code renderFaxDocument} dispatch only
 * has live implementations for EFORM, FORM and DOCUMENT. The CONSULTATION/RX branches
 * ({@code renderConsultationRequest}, {@code renderPrescription}) are unreachable stubs that
 * return {@code null} — live rendering for those flows goes through
 * {@code DocumentAttachmentManager} (and the consultation fax action renders its own PDF). Do not
 * call {@code renderFaxDocument} for those transaction types.</p>
 */
@Service
public class FaxManagerImpl implements FaxManager {

    @Autowired
    private FaxConfigDao faxConfigDao;

    @Autowired
    private FaxClientLogDao faxClientLogDao;

    @Autowired
    private FaxJobDao faxJobDao;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    @Autowired
    private FaxDocumentManager faxDocumentManager;

    @Autowired
    private NioFileManager nioFileManager;

    @Autowired
    private ClinicDAO clinicDAO;

    @Autowired
    private FaxSchedulerJob faxSchedulerJob;

    private Logger logger = MiscUtils.getLogger();

    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static final int FAX_SOURCE_BUFFER_BYTES = 64 * 1024;

    @Override
    public Path renderFaxDocument(LoggedInInfo loggedInInfo, TransactionType transactionType, FormTransportContainer formTransportContainer) throws PDFGenerationException {
        return renderFaxDocument(loggedInInfo, transactionType, 0, 0, formTransportContainer);
    }

    @Override
    public Path renderFaxDocument(LoggedInInfo loggedInInfo, TransactionType transactionType, int transactionId, int demographicNo) throws PDFGenerationException {
        return renderFaxDocument(loggedInInfo, transactionType, transactionId, demographicNo, null);
    }

    /**
     * Renders a fax document for the specified transaction type.
     *
     * @deprecated Move rendering methods into DocumentManager.
     * @return Path to the rendered document, or null if rendering is not implemented for the transaction type
     * @throws PDFGenerationException when an EFORM or FORM document cannot be rendered
     */
    @Override
    @Deprecated
    public Path renderFaxDocument(LoggedInInfo loggedInInfo, TransactionType transactionType, int transactionId, int demographicNo, FormTransportContainer formTransportContainer) throws PDFGenerationException {

        Path renderedDocument;

        switch (transactionType) {
            case CONSULTATION:
                renderedDocument = renderConsultationRequest(loggedInInfo, transactionId, demographicNo);
                break;
            case DOCUMENT:
                renderedDocument = renderDocument(loggedInInfo, transactionId, demographicNo);
                break;
            case EFORM:
                renderedDocument = renderEform(loggedInInfo, transactionId, demographicNo);
                break;
            case FORM:
                renderedDocument = renderForm(loggedInInfo, formTransportContainer);
                break;
            case RX:
                renderedDocument = renderPrescription(loggedInInfo, transactionId, demographicNo);
                break;
            default:
                renderedDocument = null;
                break;
        }

        return renderedDocument;
    }

    @Override
    public Path renderConsultationRequest(LoggedInInfo loggedInInfo, int requestId, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo)) {
            throw new RuntimeException("missing required sec object (_con)");
        }

        logger.info("Rendering consultation request document number {} for fax preview.", requestId);

        return null;
    }

    @Override
    // Sonar S2629: error level is always enabled here, and LogSafe.sanitize is a cheap CRLF/length
    // guard. Gating it behind isErrorEnabled() adds a branch that is never false and makes a
    // security control conditional.
    @SuppressWarnings("java:S2629") // error level is always enabled; LogSafe.sanitize is required, not optional
    // PATH_TRAVERSAL_IN: the stored path is confined to DOCUMENT_DIR by
    // PathValidationUtils.validateExistingPath below before anything reads it; a traversal attempt
    // is refused there and this method returns null.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path confined to the document directory by PathValidationUtils before any read")
    public Path renderDocument(LoggedInInfo loggedInInfo, int documentNo, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, demographicNo)) {
            throw new RuntimeException("missing required sec object (_edoc)");
        }

        logger.info("Rendering document number {} for fax preview.", documentNo);

        EDoc doc = EDocUtil.getDoc(String.valueOf(documentNo));
        if (doc == null) {
            logger.error("renderDocument: document not found for documentNo={}", documentNo);
            return null;
        }

        // The privilege check above authorises the caller for the demographic they SENT. It says
        // nothing about whether this document belongs to that patient, so without this a caller
        // authorised for patient A could name patient B's documentNo and receive its path. The
        // document's own module link is the authority; the request parameter is not.
        // module_id is only a demographic number when ctl_document.module is "demographic".
        // Parsing it unconditionally, as this did, compared a PROVIDER number (or any other
        // module's numeric id) against a demographic number: a provider-scoped document whose
        // module_id happened to equal the requested demographicNo passed the check, and one that
        // did not was refused for the wrong reason. DocumentPatientLink.demographicNoOf applies
        // the module test and the positive-integer test together, and is the same helper the
        // other five call sites in this slice use.
        int documentDemographicNo = DocumentPatientLink.demographicNoOf(doc);
        if (documentDemographicNo != 0 && documentDemographicNo != demographicNo) {
            logger.error("renderDocument: refusing documentNo={} which is not linked to the requested patient",
                    documentNo);
            return null;
        }

        String filePath = doc.getFilePath();
        if (filePath == null) {
            logger.error("renderDocument: no file path for documentNo={}", documentNo);
            return null;
        }

        Path path;
        try {
            path = Paths.get(filePath);
        } catch (java.nio.file.InvalidPathException e) {
            logger.error("renderDocument: malformed file path for documentNo={}", documentNo);
            return null;
        }
        if (!Files.exists(path) || !Files.isRegularFile(path)) {
            logger.error("renderDocument: file not found on disk for documentNo={}", documentNo);
            return null;
        }

        // Validate path is within allowed directories
        java.io.File documentDir = new java.io.File(
                CarlosProperties.getInstance().getProperty("DOCUMENT_DIR", "/var/lib/OscarDocument/"));
        try {
            PathValidationUtils.validateExistingPath(path.toFile(), documentDir);
        } catch (SecurityException e) {
            // File not in document dir, check if it's in allowed temp directories
            if (!PathValidationUtils.isInAllowedTempDirectory(path.toFile())) {
                logger.error("renderDocument: path validation failed for documentNo={}", documentNo);
                return null;
            }
        }

        return path;
    }

    @Override
    public Path renderEform(LoggedInInfo loggedInInfo, int eformId, int demographicNo) throws PDFGenerationException {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.WRITE, demographicNo)) {
            throw new RuntimeException("missing required sec object (_eform)");
        }
        logger.info("Rendering eform number {} for fax preview.", eformId);
        return faxDocumentManager.getEformFaxDocument(loggedInInfo, eformId);
    }

    @Override
    public Path renderPrescription(LoggedInInfo loggedInInfo, int rxId, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.WRITE, demographicNo)) {
            throw new RuntimeException("missing required sec object (_rx)");
        }
        logger.info("Rendering prescription number {} for fax preview.", rxId);

        return null;
    }

    @Override
    public Path renderForm(LoggedInInfo loggedInInfo, int formId, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.WRITE, demographicNo)) {
            throw new RuntimeException("missing required sec object (_form)");
        }

        // Not implemented: this (formId, demographicNo) overload has no renderer wired up. Returning
        // null silently handed callers an NPE; fail fast and unambiguously instead. Use the
        // FormTransportContainer overload below, which is the supported form-fax render path.
        throw new UnsupportedOperationException(
                "renderForm(loggedInInfo, formId, demographicNo) is not implemented; "
                + "use renderForm(loggedInInfo, FormTransportContainer)");
    }

    @Override
    public Path renderForm(LoggedInInfo loggedInInfo, FormTransportContainer formTransportContainer) throws PDFGenerationException {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.WRITE, formTransportContainer.getDemographicNo())) {
            throw new RuntimeException("missing required sec object (_form)");
        }

        logger.info("Rendering form number {} for fax preview.", LogSafe.sanitize(formTransportContainer.getFormName()));

        return faxDocumentManager.getFormFaxDocument(loggedInInfo, formTransportContainer);
    }

    /**
     * Builds and persists an all-or-none recipient batch. Recipient parsing and file preparation
     * complete before persistence; any failed job rejects the batch. A confirmed database
     * rollback removes attempt files; an unknown commit outcome must retain them.
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    @Transactional
    @Override
    public List<FaxJob> createAndSaveFaxJob(LoggedInInfo loggedInInfo, Map<String, Object> faxJobMap) {

        // Recipient parsing is side-effect free and applies to the complete batch.
        List<FaxRecipient> parsedRecipients = faxRecipients(faxJobMap);

        String sourcePath = (String) faxJobMap.get("faxFilePath");
        boolean promotedForAttempt = sourcePath != null
                && PathValidationUtils.isInApplicationTempDirectory(new File(sourcePath));
        Set<Path> attemptFiles = new LinkedHashSet<>();

        FaxJob faxJob = createFaxJob(loggedInInfo, faxJobMap);
        List<FaxJob> faxJobList = new ArrayList<FaxJob>();
        boolean isCoverpage = Boolean.parseBoolean((String) faxJobMap.get("coverpage"));

        // Add the first job that contains the original recipient.
        faxJobList.add(faxJob);

        // A job that failed validation has no file to duplicate, cover, or transmit. Return it
        // un-persisted so the preview screen renders the per-job failure status; FaxSender only
        // picks up WAITING jobs, so an ERROR job can never be transmitted.
        if (STATUS.ERROR.equals(faxJob.getStatus())) {
            return faxJobList;
        }
        if (promotedForAttempt) {
            attemptFiles.add(nioFileManager.getOscarDocument(Path.of(faxJob.getFile_name())));
        }

        // Keep the validated display values only for cover rendering; the queued jobs hold dial destinations.
        if (faxJobMap.get("recipientFaxNumber") instanceof PhoneNumber typed) {
            faxJob.rememberCoverRecipient(FaxRecipient.typed(faxJob.getRecipient(), typed));
        }
        // Duplicate the fax job for each copy-to recipient; the original receiver is already in the list.
        if (!parsedRecipients.isEmpty()) {
            List<FaxJob> faxJobRecipients = addRecipients(loggedInInfo, faxJob, parsedRecipients);
            faxJobList.addAll(faxJobRecipients);
        }

        // Create a cover page for each fax job if requested by the user.
        if (isCoverpage) {
            String comments = (String) faxJobMap.get("comments");

            for (FaxJob faxJobObject : faxJobList) {
                // Never touch a job already in ERROR: its file_name may be unset, and there is
                // nothing meaningful to prepend a cover page to.
                if (STATUS.ERROR.equals(faxJobObject.getStatus())) {
                    continue;
                }
                Path faxDocument = Paths.get(faxJobObject.getFile_name());
                try {
                    Path coveredDocument = addCoverPage(
                            loggedInInfo, comments, faxJobObject.coverRecipient(),
                            faxJobObject.getFaxAccount(), faxDocument);
                    Path coveredFileName = coveredDocument.getFileName();
                    if (coveredFileName == null) {
                        throw new IOException("The fax cover page was not created.");
                    }
                    faxDocument = coveredDocument;
                    attemptFiles.add(faxDocument);
                    int coveredPages = EDocUtil.getPDFPageCount(coveredDocument.toString());
                    if (coveredPages <= 0) throw new IOException("The covered fax document has no readable pages.");
                    faxJobObject.setNumPages(coveredPages);
                    faxJobObject.setFile_name(coveredFileName.toString());
                } catch (IOException | RuntimeException e) {
                    logger.error("Fax cover-page preparation failed ({}); batch will not be queued",
                            e.getClass().getSimpleName());
                    faxJobObject.setStatus(STATUS.ERROR);
                    faxJobObject.setStatusString("Cover page creation failed. Fax not sent. Check disk space and logs.");
                    // Do NOT set file_name - leave job in ERROR state and do not transmit
                    break;
                }
            }
        }

        // ERROR jobs remain unpersisted and make every otherwise-sendable job non-sendable.
        boolean batchFailed = faxJobList.stream().anyMatch(job -> STATUS.ERROR.equals(job.getStatus()));
        if (batchFailed) {
            for (FaxJob job : faxJobList) {
                if (!STATUS.ERROR.equals(job.getStatus())) {
                    job.setStatus(STATUS.ERROR);
                    job.setStatusString("The fax batch was not queued because another recipient could not be prepared.");
                }
            }
            cleanupFaxAttemptFiles(attemptFiles, List.of());
            return faxJobList;
        }

        boolean cleanupDeferred = registerFaxAttemptCompletionCleanup(attemptFiles, faxJobList);
        // Only the transaction completion callback can establish a known rollback.
        // A persistence exception alone is not proof that no WAITING row committed.
        saveFaxJob(loggedInInfo, faxJobList);
        if (!cleanupDeferred) {
            cleanupFaxAttemptFiles(attemptFiles, faxJobList);
        }
        return faxJobList;
    }

    private boolean registerFaxAttemptCompletionCleanup(Set<Path> attemptFiles, List<FaxJob> retainedJobs) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return false;
        }
        Set<Path> files = Set.copyOf(attemptFiles);
        List<FaxJob> jobs = List.copyOf(retainedJobs);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == TransactionSynchronization.STATUS_ROLLED_BACK) {
                    cleanupFaxAttemptFiles(files, List.of());
                } else if (status == TransactionSynchronization.STATUS_COMMITTED) {
                    cleanupFaxAttemptFiles(files, jobs);
                } else if (status == TransactionSynchronization.STATUS_UNKNOWN) {
                    logger.error("Fax queue transaction outcome is unknown; retaining prepared documents");
                }
            }
        });
        return true;
    }

    private void cleanupFaxAttemptFiles(Set<Path> attemptFiles, List<FaxJob> retainedJobs) {
        Set<String> retainedNames = retainedJobs.stream()
                .map(FaxJob::getFile_name)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        for (Path attemptFile : attemptFiles) {
            if (attemptFile == null) {
                continue;
            }
            Path attemptFileName = attemptFile.getFileName();
            if (attemptFileName == null || retainedNames.contains(attemptFileName.toString())) {
                continue;
            }
            try {
                Files.deleteIfExists(attemptFile);
            } catch (IOException e) {
                logger.warn("Unable to clean an unqueued fax attempt file ({})",
                        e.getClass().getSimpleName());
            }
        }
    }

    /**
     * The beginning of a new Fax job from the parameters in the given Map.
     * Map should contain values for:
     * faxFilePath
     * recipient
     * recipientFaxNumber (PhoneNumber for typed destinations, String for existing callers)
     * comments (for cover page)
     * coverpage
     * senderFaxNumber
     * demographicNo
     * copyToRecipients (validated FaxRecipient[] or legacy String[] of JSON members)
     * The FaxJob returned is NEW UN-PERSISTED FaxJob Object with a single recipient
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    @Override
    public FaxJob createFaxJob(LoggedInInfo loggedInInfo, Map<String, Object> faxJobMap) {

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)) {
            throw new RuntimeException("missing required sec object (_fax)");
        }

        String faxFilePath = (String) faxJobMap.get("faxFilePath");
        String recipient = (String) faxJobMap.get("recipient");
        Object destination = faxJobMap.get("recipientFaxNumber");
        String senderFaxNumber = (String) faxJobMap.get("senderFaxNumber");
        Integer demographicNo = (Integer) faxJobMap.get("demographicNo");

        String recipientFaxNumber = destination instanceof PhoneNumber number ? number.dialDigits()
                : destination == null ? "" : ((String) destination).replaceAll("\\D", "");

        // Build the job shell before any validation so every ERROR return below is display-ready:
        // CoverPage.jsp renders recipient/destination/status/statusString per job on the preview.
        FaxJob faxJob = new FaxJob();
        faxJob.setStamp(new Date());
        faxJob.setDirection(FaxJob.Direction.OUT);
        faxJob.setOscarUser(loggedInInfo.getLoggedInProviderNo());
        faxJob.setDemographicNo(demographicNo);
        faxJob.setRecipient(recipient);
        faxJob.setDestination(recipientFaxNumber);

        // Reject a primary recipient with no usable (digit) fax number: an all-non-digit input (e.g.
        // "-------") normalized to "" above and would otherwise queue a WAITING job with an empty
        // destination. The
        // copy-to recipients already enforce this via FaxRecipient.hasUsableFax — apply it to the
        // primary too. Display-ready ERROR return, same as the account/promotion failures below.
        if (recipientFaxNumber.isEmpty()) {
            faxJob.setStatus(STATUS.ERROR);
            faxJob.setStatusString("The recipient fax number is missing or contains no digits.");
            return faxJob;
        }

        //TODO Possible that this could be multiple accounts using the same return fax line.
        FaxConfig faxConfig = faxConfigDao.getActiveConfigByNumber(senderFaxNumber);

        // No valid account means no fax can be sent.
        if (!FaxRouting.supported(faxConfig)) {
            logger.error("Fax account is not found, invalid, or inactive");
            faxJob.setStatus(STATUS.ERROR);
            faxJob.setStatusString("Fax account " + senderFaxNumber + " is not found, invalid, or inactive");
            return faxJob;
        }

        faxJob.setFax_line(faxConfig.getFaxNumber());
        try {
            faxJob.setDestination(destination instanceof PhoneNumber number
                    ? FaxDestination.forQueue(number, faxConfig.getProviderType())
                    : FaxDestination.forQueue((String) destination, faxConfig.getProviderType()));
            for (FaxRecipient copy : faxRecipients(faxJobMap)) {
                queueDestination(copy, faxConfig.getProviderType());
            }
        } catch (io.github.carlos_emr.carlos.fax.provider.FaxProviderException | IllegalArgumentException invalidDestination) {
            faxJob.setStatus(STATUS.ERROR);
            faxJob.setStatusString("The recipient fax number is invalid for the selected fax provider.");
            return faxJob;
        }
        faxJob.setUser(faxConfig.getFaxUser());

        // Create the sender profile, defaulting to the clinic address.
        FaxAccount faxAccount = new FaxAccount(faxConfig);
        Clinic clinic = clinicDAO.getClinic();
        faxAccount.setSubText(clinic.getClinicName());
        faxAccount.setAddress(clinic.getClinicAddress());
        faxAccount.setFacilityName(clinic.getClinicName());
        faxJob.setFaxAccount(faxAccount);

        // Validate the complete path before creating a document-store copy.
        Path faxDocument;
        try {
            faxDocument = resolveAndValidateFilePath(faxFilePath);
        } catch (SecurityException | IOException e) {
            logger.error("Invalid or inaccessible fax file path ({})", e.getClass().getSimpleName());
            faxJob.setStatus(STATUS.ERROR);
            faxJob.setStatusString("File missing on local storage or invalid file path.");
            return faxJob;
        }

        // Only application-owned temporary files may be promoted; the source remains available for
        // retry until the normal preview cleanup path removes it.
        boolean promotedForAttempt = PathValidationUtils.isInApplicationTempDirectory(faxDocument.toFile());
        if (promotedForAttempt) {
            try {
                faxDocument = nioFileManager.promoteApplicationTempFile(faxDocument);
            } catch (FilePromotionException e) {
                logger.error("Fax document promotion failed ({})", e.getClass().getSimpleName());
                faxJob.setStatus(STATUS.ERROR);
                faxJob.setStatusString("The fax document could not be stored for sending. Please retry or contact your administrator.");
                return faxJob;
            }
        }

        Path faxFileName = faxDocument.getFileName();
        if (faxFileName == null) {
            if (promotedForAttempt) cleanupFaxAttemptFiles(Set.of(faxDocument), List.of());
            faxJob.setStatus(STATUS.ERROR);
            faxJob.setStatusString("The fax document has no usable file name.");
            return faxJob;
        }
        faxJob.setFile_name(faxFileName.toString());
        int pages = EDocUtil.getPDFPageCount(faxDocument.toString());
        if (pages <= 0) {
            if (promotedForAttempt) cleanupFaxAttemptFiles(Set.of(faxDocument), List.of());
            faxJob.setStatus(STATUS.ERROR);
            faxJob.setStatusString("The fax document has no readable pages. Fax not sent.");
            return faxJob;
        }
        faxJob.setNumPages(pages);
        faxJob.setStatus(FaxJob.STATUS.WAITING);

        return faxJob;

    }

    /**
     * Add recipients from an indexed array of JSON formatted strings
     * name:<recipient>
     * fax:<recipient fax number>
     */
    @Override
    public List<FaxJob> addRecipients(LoggedInInfo loggedInInfo, FaxJob faxJob, String[] faxRecipients) {
        return addRecipients(loggedInInfo, faxJob, parseFaxRecipients(faxRecipients));
    }

    private List<FaxRecipient> faxRecipients(Map<String, Object> params) {
        Object copies = params.get("copyToRecipients");
        if (copies instanceof FaxRecipient[] typed) return List.of(typed);
        return copies == null ? List.of() : parseFaxRecipients((String[]) copies);
    }

    private String queueDestination(FaxRecipient recipient, FaxConfig.ProviderType provider)
            throws io.github.carlos_emr.carlos.fax.provider.FaxProviderException {
        return recipient.getTypedNumber() == null ? FaxDestination.forQueue(recipient.getRawFax(), provider)
                : FaxDestination.forQueue(recipient.getTypedNumber(), provider);
    }

    /**
     * Parses the indexed JSON recipient entries, failing fast when any entry is null, blank, or
     * unparseable. This method has no filesystem or persistence side effects.
     *
     * @throws IllegalArgumentException naming the failed entry count when any entry cannot be
     *         parsed into a {@link FaxRecipient}
     */
    private List<FaxRecipient> parseFaxRecipients(String[] faxRecipients) {

        List<FaxRecipient> faxRecipientArray = new ArrayList<FaxRecipient>();
        int failedRecipients = 0;

        for (String copytoRecipient : faxRecipients) {
            // Null/blank entries (e.g. a sparse Struts index array) are shape failures too:
            // silently skipping one is exactly the dropped-recipient bug the fail-fast below
            // exists to prevent.
            if (copytoRecipient == null || copytoRecipient.trim().isEmpty()) {
                failedRecipients++;
                continue;
            }
            // Assumes that the recipient entry is a JSONObject
            copytoRecipient = "{" + copytoRecipient + "}";
            try {
                ObjectNode copytoRecipientJson = (ObjectNode) objectMapper.readTree(copytoRecipient);
                FaxRecipient faxRecipient = new FaxRecipient(copytoRecipientJson);
                if (!faxRecipient.hasUsableFax()) {
                    // A parseable entry without a usable fax number invalidates the whole batch.
                    logger.error("Fax recipient entry has no usable fax number; batch will not be queued");
                    failedRecipients++;
                    continue;
                }
                faxRecipientArray.add(faxRecipient);
            } catch (Exception e) {
                logger.error("Fax recipient parsing failed ({}); batch will not be queued", e.getClass().getSimpleName());
                failedRecipients++;
            }
        }

        // Fail fast if any recipients couldn't be parsed - don't send partial fax
        if (failedRecipients > 0) {
            throw new FaxPreparationException(
                    String.format("Failed to parse %d recipient(s). Fax not sent. Contact support if this persists.",
                            failedRecipients)
            );
        }
        return faxRecipientArray;
    }

    /**
     * Create 1 faxJob copy for each fax recipient. Status is inherited from the original faxJob.
     */
    @Override
    public List<FaxJob> addRecipients(LoggedInInfo loggedInInfo, FaxJob faxJob, List<FaxRecipient> faxRecipients) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)) {
            throw new RuntimeException("missing required sec object (_fax)");
        }

        List<FaxJob> faxJobList = new ArrayList<FaxJob>();

        outer:
        for (FaxRecipient faxRecipient : faxRecipients) {
            String destination;
            try {
                destination = queueDestination(faxRecipient, faxJob.getFaxAccount() == null ? null
                        : faxJob.getFaxAccount().getProviderType());
            } catch (io.github.carlos_emr.carlos.fax.provider.FaxProviderException invalidDestination) {
                // createAndSaveFaxJob validates this same complete recipient list in
                // createFaxJob before publishing files and returns a displayable ERROR there.
                // This defensive guard protects direct Java callers from building an invalid batch.
                throw new IllegalArgumentException("Invalid copy-to fax destination", invalidDestination);
            }
            // Avoid duplicate fax numbers.
            if (Objects.equals(faxJob.getDestination(), destination)) {
                continue;
            }

            for (FaxJob faxJobItem : faxJobList) {
                if (Objects.equals(faxJobItem.getDestination(), destination)) {
                    continue outer;
                }
            }

            FaxJob faxJobCopy = new FaxJob(faxJob);
            faxJobCopy.setDestination(destination);
            faxJobCopy.setRecipient(faxRecipient.getName());
            if (faxRecipient.getTypedNumber() != null) {
                faxJobCopy.rememberCoverRecipient(faxRecipient);
            }
            faxJobList.add(faxJobCopy);
        }
        return faxJobList;
    }

    /**
     * Persist to the database for transmission later if the fax account is valid.
     * <p>
     * The given faxjob must contain a valid sender fax number and username.
     */
    @Override
    public List<FaxJob> saveFaxJob(LoggedInInfo loggedInInfo, List<FaxJob> faxJobList) {

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)) {
            throw new RuntimeException("missing required sec object (_fax)");
        }

        List<FaxJob> savedFaxJobs = new ArrayList<FaxJob>();

        for (FaxJob faxJob : faxJobList) {
            saveFaxJob(loggedInInfo, faxJob);
            savedFaxJobs.add(faxJob);
        }
        return savedFaxJobs;
    }

    /**
     * Create new or update fax job.
     */
    @Override
    public FaxJob saveFaxJob(LoggedInInfo loggedInInfo, FaxJob faxJob) {

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)) {
            throw new RuntimeException("missing required sec object (_fax)");
        }

        Integer faxJobId = faxJob.getId();

        if (faxJobId == null) {
            faxJobDao.persist(faxJob);
        } else {
            faxJobDao.merge(faxJob);
        }

        if (faxJob.getId() == null || faxJob.getId() < 1) {
            throw new RuntimeException("Failed to persist fax job - database did not generate an ID. "
                    + "Check database connectivity and constraints.");
        }

        return faxJob;
    }

    /**
     * prepend a fax cover page to the given existing PDF document.
     */
    @Override
    public Path addCoverPage(LoggedInInfo loggedInInfo, String note, Path currentDocument) throws IOException {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)) {
            throw new RuntimeException("missing required sec object (_fax)");
        }
        Path currentFileName = currentDocument == null ? null : currentDocument.getFileName();
        if (currentFileName == null) {
            throw new IOException("The fax document has no usable file name.");
        }
        int numberpages = EDocUtil.getPDFPageCount(currentFileName.toString());
        byte[] coverPage = faxDocumentManager.createCoverPage(loggedInInfo, note, numberpages);
        return addCoverPage(coverPage, currentDocument);
    }

    @Override
    public Path addCoverPage(LoggedInInfo loggedInInfo, String note, FaxRecipient recipient, FaxAccount sender, Path currentDocument) throws IOException {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)) {
            throw new RuntimeException("missing required sec object (_fax)");
        }
        // Resolve to full path before getting page count to avoid security validation errors
        currentDocument = nioFileManager.getOscarDocument(currentDocument);
        if (currentDocument == null) {
            throw new IOException("The fax document could not be resolved.");
        }
        int numberpages = EDocUtil.getPDFPageCount(currentDocument.toString());
        byte[] coverPage = faxDocumentManager.createCoverPage(loggedInInfo, note, recipient, sender, numberpages);
        return addCoverPage(coverPage, currentDocument);
    }

    private Path addCoverPage(byte[] coverPage, Path currentDocument) throws IOException {
        if (coverPage == null) {
            throw new IOException("The fax cover page could not be generated.");
        }
        currentDocument = nioFileManager.getOscarDocument(currentDocument);
        Path parent = currentDocument == null ? null : currentDocument.getParent();
        Path currentFileName = currentDocument == null ? null : currentDocument.getFileName();
        if (parent == null || currentFileName == null) {
            throw new IOException("The fax document path is incomplete.");
        }
        String coverFileName = "Cover_" + UUID.randomUUID() + "_" + currentFileName;
        Path newCurrentDocument = parent.resolve(coverFileName);
        Files.createFile(newCurrentDocument);
        try (InputStream currentDocumentStream =
                     new BufferedInputStream(Files.newInputStream(currentDocument), FAX_SOURCE_BUFFER_BYTES);
             OutputStream newDocumentStream = Files.newOutputStream(newCurrentDocument);
             ByteArrayInputStream coverPageStream = new ByteArrayInputStream(coverPage)) {
            ConcatPDF.concatRequired(List.of(coverPageStream, currentDocumentStream), newDocumentStream);
        } catch (IOException | RuntimeException e) {
            // The cover target lives in the permanent document store; a failed concat must not
            // leave a partial PHI-bearing Cover_* file behind.
            try {
                Files.deleteIfExists(newCurrentDocument);
            } catch (IOException cleanupFailure) {
                logger.warn("Unable to remove partial cover page after failed concat ({})",
                        cleanupFailure.getClass().getSimpleName());
            }
            if (e instanceof IllegalStateException) {
                throw new IOException("The fax cover and all clinical pages are required.", e);
            }
            throw e;
        }
        return newCurrentDocument;
    }

    /**
     * Overload
     * Get preview image by specific page number.
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    @Override
    public Path getFaxPreviewImage(LoggedInInfo loggedInInfo, String filePath, int pageNumber) {
        String file = EDocUtil.resolvePath(filePath);
        return getFaxPreviewImage(loggedInInfo, Paths.get(file), pageNumber);
    }

    /**
     * Overload
     * Get a preview image of the documents being faxed.  Default is
     * the first page only
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    @Override
    public Path getFaxPreviewImage(LoggedInInfo loggedInInfo, String filePath) {
        String file = EDocUtil.resolvePath(filePath);
        return getFaxPreviewImage(loggedInInfo, Paths.get(file), 1);
    }

    /**
     * Get a preview image of the documents being faxed.  Default is
     * the first page only
     */
    @Override
    public Path getFaxPreviewImage(LoggedInInfo loggedInInfo, Path filePath) {
        return getFaxPreviewImage(loggedInInfo, filePath, 1);
    }

    /**
     * Get preview image by specific page number.
     */
    @Override
    public Path getFaxPreviewImage(LoggedInInfo loggedInInfo, Path filePath, int pageNumber) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null)) {
            throw new RuntimeException("missing required sec object (_fax)");
        }

        Path outfile = null;

        if (filePath != null && Files.exists(filePath)) {
            outfile = nioFileManager.createCacheVersion2(loggedInInfo, filePath.getParent().toString(), filePath.getFileName().toString(), pageNumber);
        } else {
            // No source PDF on disk means no preview can be generated; surface it rather than returning
            // a silent null the caller may render as a broken image. The basename (a server-generated
            // temp/document name, not PHI) is what lets a busy system correlate this with its request.
            logger.warn("Fax preview source is missing; no preview image generated (page {})", pageNumber);
        }
        return outfile;
    }

    /**
     * Sets both the global user log and the fax job log.
     */
    @Override
    public void logFaxJob(LoggedInInfo loggedInInfo, FaxJob faxJob, TransactionType transactionType, int transactionId) {

        persistFaxLog(loggedInInfo, faxJob, transactionType.name(), transactionId);
    }

    private void persistFaxLog(LoggedInInfo loggedInInfo, FaxJob faxJob, String transactionType, Integer transactionId) {
        FaxClientLog faxClientLog = new FaxClientLog();
        faxClientLog.setFaxId(faxJob.getId());
        faxClientLog.setProviderNo(loggedInInfo.getLoggedInProviderNo());
        faxClientLog.setStartTime(new Date(System.currentTimeMillis()));
        faxClientLog.setRequestId(transactionId);
        faxClientLog.setTransactionType(transactionType);

        faxClientLogDao.persist(faxClientLog);
    }

    /**
     * Persists a pre-built consultation fax batch and its audit logs atomically. {@code @Transactional}
     * so the per-recipient {@code faxJobDao.persist} + {@code logFaxJob} calls commit together: if any
     * recipient fails, the earlier recipients roll back rather than surviving as {@code WAITING} rows
     * the {@code FaxSender} would transmit while the action shows the user an error page. Cover-page
     * files created by the caller's build phase are filesystem side effects and are NOT rolled back
     * (same documented limitation as {@link #createAndSaveFaxJob}).
     */
    @Transactional
    @Override
    public void persistAndLogConsultationFaxJobs(LoggedInInfo loggedInInfo, List<FaxJob> faxJobs, int requestId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_fax)");
        }
        for (FaxJob faxJob : faxJobs) {
            faxJobDao.persist(faxJob);
            logFaxJob(loggedInInfo, faxJob, TransactionType.CONSULTATION, requestId);
        }
    }

    /**
     * Persists one fax job and its clinical audit record in the same transaction.
     * @param loggedInInfo authenticated caller, who must hold _fax write privilege
     * @param faxJob prepared job to persist
     * @param transactionType originating clinical module
     * @param transactionId originating clinical record identifier
     * @throws SecurityException when fax write privilege is absent
     * @throws RuntimeException when persistence or audit fails; the transaction rolls back
     */
    @Transactional
    @Override
    public void persistAndLogFaxJob(LoggedInInfo loggedInInfo, FaxJob faxJob,
            TransactionType transactionType, int transactionId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_fax)");
        }
        faxJobDao.persist(faxJob);
        logFaxJob(loggedInInfo, faxJob, transactionType, transactionId);
    }

    @Transactional
    @Override
    public List<FaxJob> persistAndLogFaxJobs(LoggedInInfo loggedInInfo, Map<String, Object> faxJobMap,
            TransactionType transactionType, Integer transactionId) {
        // Self-invocation of createAndSaveFaxJob joins THIS transaction (its own @Transactional advice
        // is bypassed on the in-bean call), so the persist and the per-job audit log below commit
        // together — a log failure rolls the persisted WAITING jobs back rather than leaving a
        // sendable set behind that a retry would duplicate.
        List<FaxJob> faxJobList = createAndSaveFaxJob(loggedInInfo, faxJobMap);
        for (FaxJob faxJob : faxJobList) {
            // ERROR jobs come back un-persisted (no id): nothing to correlate a FaxClientLog row with.
            if (faxJob.getId() != null) {
                logFaxJob(loggedInInfo, faxJob, transactionType, transactionId);
            }
        }
        return faxJobList;
    }

    /**
     * Update the transaction logs with a new status.
     */
    @Override
    public void updateFaxLog(LoggedInInfo loggedInInfo, FaxJob faxJob) {

        FaxClientLog faxClientLog = faxClientLogDao.findClientLogbyFaxId(faxJob.getId());
        if (faxClientLog == null) {
            logger.warn("No FaxClientLog found for fax id {} - cannot update fax log entry", faxJob.getId());
            return;
        }
        LogAction.addLogSynchronous(loggedInInfo, faxJob.getStatus().name(), faxClientLog.getTransactionType() + ":" + faxClientLog.getRequestId());
        faxClientLog.setResult(faxJob.getStatus().name());
        faxClientLog.setEndTime(new Date(System.currentTimeMillis()));
        faxClientLogDao.merge(faxClientLog);

    }

    /**
     * Returns all the active sender accounts in this system.
     */
    @Override
    public List<FaxConfig> getFaxGatewayAccounts(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null)) {
            throw new RuntimeException("missing required sec object (_fax)");
        }

        List<FaxConfig> accounts = FaxRouting.supportedAccounts(faxConfigDao.findAll(0, null));
        List<FaxConfig> sanitizedAccounts = new ArrayList<FaxConfig>();
        for (FaxConfig account : accounts) {
            if (account.isActive()) {
                FaxConfig sanitized = new FaxConfig();
                sanitized.setId(account.getId());
                sanitized.setFaxNumber(account.getFaxNumber());
                sanitized.setAccountName(account.getAccountName());
                sanitized.setSenderEmail(account.getSenderEmail());
                sanitized.setFaxUser(account.getFaxUser());
                sanitized.setActive(account.isActive());
                sanitized.setProviderType(account.getProviderType());
                sanitized.setQueue(account.getQueue());
                sanitized.setDownload(account.isDownload());
                sanitized.setUrl(account.getUrl());
                // Passwords deliberately omitted to avoid exposing credentials
                sanitizedAccounts.add(sanitized);
            }
        }

        return sanitizedAccounts;
    }

    @Override
    public List<FaxConfig> getFaxConfigurationAccounts(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null)) {
            throw new RuntimeException("missing required sec object (_fax)");
        }

        return faxConfigDao.findAll(0, null);
    }

    /**
     * Get all fax jobs with a waiting to be sent status by
     * sender fax number.
     */
    @Override
    public List<FaxJob> getOutGoingFaxes(LoggedInInfo loggedInInfo, String senderFaxNumber) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null)) {
            throw new RuntimeException("missing required sec object (_fax)");
        }

        return faxJobDao.getReadyToSendFaxes(senderFaxNumber);
    }

    /**
     * Clear the preview cache and temp directory.
     *
     * <p>When {@code filePath} is the original document path (e.g. a direct-to-cover-page
     * flow where no annotation temp file was created), it will not be in an approved temp
     * directory. In that case the temp-deletion step is skipped — only the preview cache
     * is cleared. This avoids a SecurityException from {@code NioFileManagerImpl.deleteTempFile}
     * when cancel is triggered on an unannotated fax-ready document.
     */
    // FindSecBugs PATH_TRAVERSAL_IN: the File is only used to test the application-temp boundary via
    // PathValidationUtils.isInApplicationTempDirectory before deletion; nioFileManager.deleteTempFile
    // re-validates the path independently.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    @Override
    public boolean flush(LoggedInInfo loggedInInfo, String filePath) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null)) {
            throw new RuntimeException("missing required sec object (_fax)");
        }

        // Preview page images are cached per source PDF as "<boundedName>_<sourceKey>_<page>.png", so
        // clearing them requires the same source-scoped prefix, not the raw PDF name — remove every page
        // for this source. With the multi-page CoverPage preview this can be many PNGs. The cached
        // pages are rendered images of the fax document (PHI): a removal failure must fail the
        // flush, not be reported as success with the images still on disk.
        File previewSource = (filePath == null || filePath.isBlank()) ? null : new File(filePath);
        int cachePagesRemoved = 0;
        boolean cacheCleared = true;
        if (previewSource != null && previewSource.getParent() != null) {
            try {
                cachePagesRemoved = nioFileManager.removeCacheVersions(loggedInInfo, previewSource.getParent(), previewSource.getName());
            } catch (IOException e) {
                // Per-page failures were already logged with their exceptions by removeCacheVersions.
                logger.error("Fax preview cache flush left cached page image(s) on disk ({})", e.getClass().getSimpleName());
                cacheCleared = false;
            } catch (IllegalArgumentException e) {
                // The preview source could not be keyed to an allowed preview location, so the
                // source-scoped page prefix is underivable and we cannot confirm the PHI preview
                // pages were removed. Treat an unkeyable source as an uncleared cache, never success.
                logger.error("Fax preview cache flush could not key its source directory ({})", e.getClass().getSimpleName());
                cacheCleared = false;
            }
        }

        // Only a CARLOS-owned temp artifact is eligible for temp deletion here. Guarding on the
        // application temp boundary keeps a non-temp filePath (e.g. a DOCUMENT_DIR path passed by the
        // fax cancel flow) from raising a SecurityException out of deleteTempFile. The validated
        // canonical path is what gets deleted, so the checked file and the deleted file cannot
        // diverge through a symlink.
        File validatedTemp = null;
        boolean tempResolutionFailed = false;
        if (filePath != null && !filePath.isBlank()) {
            File candidateTemp = new File(filePath);
            try {
                validatedTemp = PathValidationUtils.validateApplicationTempPath(candidateTemp);
            } catch (SecurityException e) {
                // validateApplicationTempPath folds two different failures into the same
                // SecurityException type: (a) a path legitimately outside every CARLOS-owned temp
                // subtree (e.g. a DOCUMENT_DIR document — nothing to delete here, safe to report
                // success) versus (b) a canonicalization failure (e.g. a broken/looping symlink) on
                // a path that could be a REAL temp artifact we simply could not verify. Reporting
                // success for (b) would leave PHI on disk. File.exists() cannot distinguish these:
                // a DOCUMENT_DIR fax source is a real, persisted patient document and routinely
                // exists on disk, so "does the file exist" would misclassify the common, benign
                // case (a) as an unverifiable artifact and fail every such flush. Re-resolving the
                // canonical path here — independent of validateApplicationTempPath's internal
                // prefix check — tells us which failure actually occurred: if it succeeds now, the
                // original failure was the boundary check (a); if it also throws, canonicalization
                // itself is the problem (b).
                boolean canonicalizes;
                try {
                    candidateTemp.getCanonicalPath();
                    canonicalizes = true;
                } catch (IOException canonicalizationError) {
                    canonicalizes = false;
                }
                if (!canonicalizes) {
                    tempResolutionFailed = true;
                    logger.warn("Fax flush could not canonicalize a path to verify it as a temp artifact ({})", e.getClass().getSimpleName());
                } else {
                    logger.debug("Fax flush skipped non-temp path ({})", e.getClass().getSimpleName());
                }
            }
        }
        boolean tempExisted = validatedTemp != null && validatedTemp.exists();
        boolean tempDeleted = tempExisted && nioFileManager.deleteTempFile(validatedTemp.getPath());

        if (logger.isDebugEnabled()) {
            logger.debug("Fax preview flush: cachePagesRemoved={} cacheCleared={} tempExisted={} tempDeleted={} tempResolutionFailed={}",
                    cachePagesRemoved, cacheCleared, tempExisted, tempDeleted, tempResolutionFailed);
        }
        // Success means everything that existed was removed — cached PHI preview pages included.
        // "Nothing to clear" — the preview was never rendered, was already flushed, or the path is
        // a DOCUMENT_DIR document with no temp artifact — is success, not an error for the
        // fax-cancel flow to alarm the user about. But a still-existing path we could not verify as
        // a temp artifact must NOT report success: that would leave an unverified PHI preview image
        // on disk while telling the caller the flush succeeded.
        return cacheCleared && !tempResolutionFailed && (!tempExisted || tempDeleted);
    }


    @Override
    public FaxJob getFaxJob(LoggedInInfo loggedInInfo, int jobId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null)) {
            throw new RuntimeException("missing required sec object (_fax)");
        }

        FaxJob job = faxJobDao.find(jobId);
        if (job != null) requireFaxAccess(loggedInInfo, job, SecurityInfoManager.READ);
        return job;
    }

    private void requireFaxAccess(LoggedInInfo login, FaxJob job, String right) {
        // Incoming jobs belong to the shared inbox. Outgoing jobs belong to their sender.
        boolean legacyInbox = job.getDirection() == null
                && (job.getOscarUser() == null || job.getOscarUser().isBlank())
                && (job.getStatus() == FaxJob.STATUS.RECEIVED || job.getStatus() == FaxJob.STATUS.RESOLVED);
        if (job.getDirection() != FaxJob.Direction.IN && !legacyInbox
                && (job.getOscarUser() == null || !job.getOscarUser().equals(login.getLoggedInProviderNo()))
                && !securityInfoManager.hasPrivilege(login, "_admin.fax", right, null)
                && !securityInfoManager.hasPrivilege(login, "_admin", right, null)) {
            throw new SecurityException("Fax access denied");
        }
        Integer patient = job.getDemographicNo();
        if (patient != null && patient > 0
                && !ReportCohortAccessResolver.withSecurityManager(securityInfoManager)
                        .filterAllowedDemographics(login, List.of(patient), "_fax", right).contains(patient)) {
            throw new SecurityException("Fax patient access denied");
        }
    }

    /**
     * Returns the actual page count of this PDF document instead of
     * depending on the value that is placed in the database table.
     * Important for when faxes are merged or when a cover page is added.
     */
    @Override
    public int getPageCount(LoggedInInfo loggedInInfo, int jobId) {
        FaxJob faxJob = getFaxJob(loggedInInfo, jobId);
        if (faxJob != null) {
            return EDocUtil.getPDFPageCount(faxJob.getFile_name());
        }
        return 0;
    }

    /**
     * Faxes can be resent by the user if the fax contains a status of
     * ERROR or COMPLETE.  The fax status of the original fax will be changed to
     * RESENT and cannot be resent again.
     */
    @Transactional
    @Override
    public boolean resendFax(LoggedInInfo loggedInInfo, String jobId, String destination) {

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null)
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_fax)");
        }

        boolean success = false;
        FaxJob faxJob = null;

        if (jobId != null && !jobId.isEmpty()) {
            try {
                faxJob = faxJobDao.findForUpdate(Integer.parseInt(jobId));
            } catch (NumberFormatException e) {
                logger.error("Invalid fax job ID format");
                return false;
            }
        }

        if (faxJob != null) {
            requireFaxAccess(loggedInInfo, faxJob, SecurityInfoManager.WRITE);
            Integer patient = faxJob.getDemographicNo();
            if (patient != null && patient > 0
                    && (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, patient)
                    || !securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, patient.toString())
                    || !securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, patient.toString()))) {
                throw new SecurityException("Fax patient access denied");
            }
            // The row lock and outer transaction make concurrent/repeated submissions
            // observe RESENT after the first commit, rather than queueing a second clone.
            if (faxJob.getDirection() == FaxJob.Direction.IN
                    || !(faxJob.getStatus() == STATUS.ERROR || faxJob.getStatus() == STATUS.COMPLETE)) {
                return false;
            }
            FaxConfig account = faxConfigDao.getActiveConfigByNumber(faxJob.getFax_line());
            if (!FaxRouting.supported(account)) return false;

            FaxJob reSentFaxJob = new FaxJob(faxJob);
            reSentFaxJob.setFax_line(account.getFaxNumber());
            reSentFaxJob.setUser(account.getFaxUser());

            // Validate both unchanged and replacement destinations using the actual account.
            try {
                reSentFaxJob.setDestination(destination == null || destination.isEmpty()
                        ? FaxDestination.forQueue(faxJob.getDestination(), account.getProviderType())
                        : FaxDestination.forQueue(FaxDestination.readTyped(destination), account.getProviderType()));
            } catch (io.github.carlos_emr.carlos.fax.provider.FaxProviderException invalidDestination) {
                return false;
            }

            reSentFaxJob.setStamp(new Date());
            reSentFaxJob.setJobId(null);
            reSentFaxJob.setOscarUser(loggedInInfo.getLoggedInProviderNo());
            reSentFaxJob.setStatus(STATUS.WAITING);
            reSentFaxJob.setStatusString("Fax RE-SENT by provider " + loggedInInfo.getLoggedInProviderNo());

            FaxJob reSent = saveFaxJob(loggedInInfo, reSentFaxJob);

            // Update the status of the source re-sent fax job.
            if (reSent != null) {
                // The copy carries the same consultation, eForm, document or prescription. Its own log row
                // gives it that type in Manage Faxes and keeps it in the consultation's fax history.
                // Older faxes have no row to copy, or one without a type.
                FaxClientLog sourceLog = faxClientLogDao.findClientLogbyFaxId(faxJob.getId());
                if (sourceLog != null) {
                    persistFaxLog(loggedInInfo, reSent, sourceLog.getTransactionType(), sourceLog.getRequestId());
                }
                faxJob.setStatus(STATUS.RESENT);
                faxJob.setStatusString("Fax RE-SENT as fax id " + reSent.getId() + " by provider " + loggedInInfo.getLoggedInProviderNo());
                saveFaxJob(loggedInInfo, faxJob);
                success = true;
            }

            success = success && !reSentFaxJob.getStatus().equals(STATUS.ERROR);

        } else {
            logger.error("Cannot resend fax: no fax job found for id {}", LogSafe.sanitize(jobId)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        }

        return success;
    }

    /**
     * Record the operator's check with the service separately from the decision to
     * resend. The existing locked resend path still owns creation of a single clone.
     */
    @Override
    @Transactional
    public boolean verifyOutboundFax(LoggedInInfo loggedInInfo, int jobId, boolean delivered) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null)
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_fax)");
        }
        FaxJob job = faxJobDao.findForUpdate(jobId);
        if (job == null || job.getStatus() != STATUS.UNKNOWN || job.getJobId() != null
                || job.getDirection() == FaxJob.Direction.IN || job.getFax_line() == null
                || FaxSender.isDispatching(jobId)) {
            return false;
        }
        job.setStatus(delivered ? STATUS.COMPLETE : STATUS.ERROR);
        String outcome = delivered ? "Delivered" : "Not delivered";
        job.setStatusString(outcome + " - verified by provider " + loggedInInfo.getLoggedInProviderNo());
        LogAction.addLogStrict(loggedInInfo, "VERIFY", "FaxJob", Integer.toString(jobId),
                java.util.Objects.toString(job.getDemographicNo(), null), outcome);
        updateFaxLog(loggedInInfo, job);
        return true;
    }

    public void restartFaxScheduler(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.fax.restart", SecurityInfoManager.WRITE, null)) {
            throw new RuntimeException("missing required sec object (_admin.fax.restart)");
        }
        faxSchedulerJob.restartTask();
    }

    @Override
    public void startFaxSchedulerIfNotRunning(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.fax.restart", SecurityInfoManager.WRITE, null)) {
            throw new RuntimeException("missing required sec object (_admin.fax.restart)");
        }
        faxSchedulerJob.startIfNotRunning();
    }

    public ObjectNode getFaxSchedularStatus(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.fax.restart", SecurityInfoManager.READ, null)) {
            throw new RuntimeException("missing required sec object (_admin.fax.restart)");
        }
        boolean running = faxSchedulerJob.isRunning();
        long lastRun = faxSchedulerJob.getLastSuccessfulRunEpochMs();
        String lastError = faxSchedulerJob.getLastError();

        // Not running without a recorded error is the benign startup state (no active fax
        // account configured yet) — reporting it as a fatal error sent admins chasing a
        // failure that never happened. The fatal label is reserved for a recorded lastError.
        String status;
        if (running) {
            status = "Scheduler Running";
        } else if (lastError == null || lastError.isEmpty()) {
            status = "Scheduler Idle (No Active Fax Accounts)";
        } else {
            status = "Scheduler Stopped (Fatal Error)";
        }

        ObjectNode jsonObject = objectMapper.createObjectNode();
        jsonObject.put("faxSchedularStatus", status);
        jsonObject.put("isRunning", running);
        jsonObject.put("lastSuccessfulRunEpochMs", lastRun);
        jsonObject.put("lastError", lastError == null ? "" : lastError);
        return jsonObject;
    }

    /**
     * The document-store root that fax file paths are contained within. When {@code DOCUMENT_DIR}
     * is set it is used verbatim (the operator's configured store); when it is unset the boundary
     * is derived as {@code BASE_DOCUMENT_DIR/document} rather than the broader store base, so an
     * unset {@code DOCUMENT_DIR} does not silently widen containment to let non-document paths
     * under the base pass validation. Falls back to the literal {@code /var/lib/CarlosDocument/}
     * only when the directory cannot be resolved to a non-blank path at all — a present-but-blank
     * {@code DOCUMENT_DIR} (where {@code getDocumentDirectory()} also yields blank), or neither
     * property set — which never happens in a real deployment but keeps this from making the
     * current working directory the containment base.
     */
    // FindSecBugs PATH_TRAVERSAL_IN: root derived from trusted server config (DOCUMENT_DIR / getDocumentDirectory()), not request input; used only as the containment root for subsequent PathValidationUtils checks
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "root derived from trusted server config (DOCUMENT_DIR / getDocumentDirectory()), not request input; used only as the containment root for subsequent PathValidationUtils checks")
    private File documentRootForValidation() {
        CarlosProperties properties = CarlosProperties.getInstance();
        String documentDir = properties.getProperty("DOCUMENT_DIR");
        if (documentDir == null || documentDir.trim().isEmpty()) {
            try {
                documentDir = properties.getDocumentDirectory();
            } catch (RuntimeException e) {
                documentDir = null;
            }
        }
        // getDocumentDirectory() only derives a path when DOCUMENT_DIR is null, not when it is
        // present-but-blank, so it can hand back an empty string for a blank DOCUMENT_DIR. Re-check
        // and pin the literal default rather than let new File("") make the current working
        // directory the containment base (a review finding) — that would widen the boundary.
        if (documentDir == null || documentDir.trim().isEmpty()) {
            documentDir = "/var/lib/CarlosDocument/";
        }
        return new File(documentDir);
    }

    /**
     * Validates that a file path is safe and within allowed directories.
     * Prevents path traversal attacks by checking for malicious patterns and
     * validating the path is within whitelisted directories.
     *
     * @param filePath the file path to validate
     * @throws SecurityException if the path is invalid or outside allowed directories
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    @Override
    public void validateFilePath(String filePath) {
        if (filePath == null || filePath.trim().isEmpty()) {
            throw new IllegalArgumentException("File path must not be null or empty");
        }

        // Check for path traversal patterns
        if (filePath.contains("..") || filePath.contains("~")) {
            logger.error("Path traversal attempt detected"); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            throw new SecurityException("Invalid file path detected: path traversal patterns not allowed");
        }

        File file = new File(filePath);
        // Accept CARLOS-owned temp previews only, not the entire shared temp root, so a caller
        // cannot name an unrelated temp file for preview/fax.
        if (PathValidationUtils.isInApplicationTempDirectory(file)) {
            return;
        }

        // Use PathValidationUtils for document-root validation only after the temp-root fast path.
        File documentDir = documentRootForValidation();
        PathValidationUtils.validateExistingPath(file, documentDir);
    }

    /**
     * Resolves and validates a file path with robust path containment checking.
     * This method performs comprehensive security validation including:
     * - Path traversal pattern detection
     * - Path normalization
     * - Containment verification within allowed base directories
     * - File existence and type validation
     *
     * @param filePath the file path to resolve and validate
     * @return the resolved and validated Path object
     * @throws SecurityException if the path is invalid, outside allowed directories, or fails security checks
     * @throws IOException if the file does not exist or is not a regular file
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    @Override
    public Path resolveAndValidateFilePath(String filePath) throws IOException {
        // First validate with existing security checks
        validateFilePath(filePath);

        File file = new File(filePath);
        Path resolvedPath;
        // Accept CARLOS-owned temp previews only, not the entire shared temp root.
        if (PathValidationUtils.isInApplicationTempDirectory(file)) {
            resolvedPath = file.getCanonicalFile().toPath();
        } else {
            File documentDir = documentRootForValidation();
            resolvedPath = PathValidationUtils.validateExistingPath(file, documentDir).toPath();
        }

        resolvedPath = resolvedPath.normalize();

        // Ensure the file exists and is a regular file
        if (!Files.exists(resolvedPath) || !Files.isRegularFile(resolvedPath)) {
            logger.error("File not found or is not a regular file"); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            throw new IOException("File not found or is not a regular file");
        }

        return resolvedPath;
    }

}
