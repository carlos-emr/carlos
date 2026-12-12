/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.managers;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.fax.core.FaxAccount;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.form.util.FormTransportContainer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public interface FaxManager {

    enum TransactionType {CONSULTATION, EFORM, FORM, RX, DOCUMENT}

    Path renderFaxDocument(LoggedInInfo loggedInInfo, TransactionType transactionType, FormTransportContainer formTransportContainer) throws PDFGenerationException;

    Path renderFaxDocument(LoggedInInfo loggedInInfo, TransactionType transactionType, int transactionId, int demographicNo) throws PDFGenerationException;

    /**
     * @deprecated Move these rendering methods into a more generic class like the DocumentManager
     *
     * @return Path to the rendered document, or {@code null} if rendering is not implemented for
     *         the transaction type
     * @throws PDFGenerationException when an EFORM or FORM document cannot be rendered; the message
     *         carries the render diagnosis so callers fail with a real cause rather than a
     *         context-free NullPointerException on a null return
     */
    @Deprecated
    Path renderFaxDocument(LoggedInInfo loggedInInfo, TransactionType transactionType, int transactionId, int demographicNo, FormTransportContainer formTransportContainer) throws PDFGenerationException;

    Path renderConsultationRequest(LoggedInInfo loggedInInfo, int requestId, int demographicNo);

    Path renderDocument(LoggedInInfo loggedInInfo, int documentNo, int demographicNo);

    Path renderEform(LoggedInInfo loggedInInfo, int eformId, int demographicNo) throws PDFGenerationException;

    Path renderPrescription(LoggedInInfo loggedInInfo, int rxId, int demographicNo);

    Path renderForm(LoggedInInfo loggedInInfo, int formId, int demographicNo);

    Path renderForm(LoggedInInfo loggedInInfo, FormTransportContainer formTransportContainer) throws PDFGenerationException;

    /**
     * 1.) Creates the faxJob
     * 2.) duplicates the faxJob for each recipient
     * 3.) saves all the faxJobs to be sent.
     * Map should contain values for:
     * faxFilePath
     * recipient
     * recipientFaxNumber
     * comments (for cover page)
     * coverpage
     * senderFaxNumber
     * demographicNo
     * copyToRecipients (as String[])
     * <p>
     * The FaxJob list that is returned contains persisted FaxJob Objects
     */
    List<FaxJob> createAndSaveFaxJob(LoggedInInfo loggedInInfo, Map<String, Object> faxJobMap);

    /**
     * The beginning of a new Fax job from the parameters in the given Map.
     * Map should contain values for:
     * faxFilePath
     * recipient
     * recipientFaxNumber
     * comments (for cover page)
     * coverpage
     * senderFaxNumber
     * demographicNo
     * copyToRecipients (as String[])
     * The FaxJob returned is NEW UN-PERSISTED FaxJob Object with a single recipient
     */
    FaxJob createFaxJob(LoggedInInfo loggedInInfo, Map<String, Object> faxJobMap);

    /**
     * Add recipients from an indexed array of JSON formatted strings
     * name:<recipient>
     * fax:<recipient fax number>
     */
    List<FaxJob> addRecipients(LoggedInInfo loggedInInfo, FaxJob faxJob, String[] faxRecipients);

    /**
     * Create 1 faxJob copy for each fax recipient. Status is inherited from the original faxJob.
     */
    List<FaxJob> addRecipients(LoggedInInfo loggedInInfo, FaxJob faxJob, List<FaxRecipient> faxRecipients);

    /**
     * Persist to the database for transmission later if the fax account is valid.
     * <p>
     * The given faxjob must contain a valid sender fax number and username.
     */
    List<FaxJob> saveFaxJob(LoggedInInfo loggedInInfo, List<FaxJob> faxJobList);

    /**
     * Create new or update fax job.
     */
    FaxJob saveFaxJob(LoggedInInfo loggedInInfo, FaxJob faxJob);

    /**
     * prepend a fax cover page to the given existing PDF document.
     */
    Path addCoverPage(LoggedInInfo loggedInInfo, String note, Path currentDocument) throws IOException;

    Path addCoverPage(LoggedInInfo loggedInInfo, String note, FaxRecipient recipient, FaxAccount sender, Path currentDocument) throws IOException;

    /**
     * Overload
     * Get preview image by specific page number.
     */
    Path getFaxPreviewImage(LoggedInInfo loggedInInfo, String filePath, int pageNumber);

    /**
     * Overload
     * Get a preview image of the documents being faxed.  Default is
     * the first page only
     */
    Path getFaxPreviewImage(LoggedInInfo loggedInInfo, String filePath);

    /**
     * Get a preview image of the documents being faxed.  Default is
     * the first page only
     */
    Path getFaxPreviewImage(LoggedInInfo loggedInInfo, Path filePath);

    /**
     * Get preview image by specific page number.
     */
    Path getFaxPreviewImage(LoggedInInfo loggedInInfo, Path filePath, int pageNumber);

    /**
     * Sets both the global user log and the fax job log.
     */
    void logFaxJob(LoggedInInfo loggedInInfo, FaxJob faxJob, TransactionType transactionType, int transactionId);

    /**
     * Persists a pre-built batch of consultation {@link FaxJob}s and writes each one's audit log in a
     * single transaction. If persisting or logging any recipient fails, the whole batch is rolled back
     * so no recipient is left as a sendable {@code WAITING} row while the caller reports failure. The
     * caller is responsible for building each job (including cover pages and page counts) beforehand;
     * those filesystem side effects are not covered by this transaction.
     */
    void persistAndLogConsultationFaxJobs(LoggedInInfo loggedInInfo, List<FaxJob> faxJobs, int requestId);

    /**
     * Persists one pre-built fax job and its audit row in the same transaction. This is for
     * call sites that construct the job themselves but must not leave a sendable WAITING row
     * behind when audit logging fails.
     */
    void persistAndLogFaxJob(LoggedInInfo loggedInInfo, FaxJob faxJob,
            TransactionType transactionType, int transactionId);

    /**
     * Creates, persists, and audit-logs a fax batch (primary + copy-to recipients) in a single
     * transaction. Equivalent to {@link #createAndSaveFaxJob} followed by {@link #logFaxJob} for each
     * persisted job, but bundled so a log failure rolls the persisted jobs back — otherwise the jobs
     * commit, the clinician sees an error when the post-commit log throws, and a retry queues a second
     * sendable set (the PHI fax transmits twice). Returns the job list (persisted WAITING jobs and
     * un-persisted ERROR jobs) for the caller to render per-job status.
     */
    List<FaxJob> persistAndLogFaxJobs(LoggedInInfo loggedInInfo, java.util.Map<String, Object> faxJobMap,
            TransactionType transactionType, Integer transactionId);

    /**
     * Update the transaction logs with a new status.
     */
    void updateFaxLog(LoggedInInfo loggedInInfo, FaxJob faxJob);

    /**
     * Returns all the active sender accounts in this system.
     */
    List<FaxConfig> getFaxGatewayAccounts(LoggedInInfo loggedInInfo);

    List<FaxConfig> getFaxConfigurationAccounts(LoggedInInfo loggedInInfo);

    /**
     * Get all fax jobs with a waiting to be sent status by
     * sender fax number.
     */
    List<FaxJob> getOutGoingFaxes(LoggedInInfo loggedInInfo, String senderFaxNumber);

    /**
     * Clear the preview cache and temp directory.
     */
    boolean flush(LoggedInInfo loggedInInfo, String filePath);

    FaxJob getFaxJob(LoggedInInfo loggedInInfo, int jobId);

    /**
     * Returns the actual page count of this PDF document instead of
     * depending on the value that is placed in the database table.
     * Important for when faxes are merged or when a cover page is added.
     */
    int getPageCount(LoggedInInfo loggedInInfo, int jobId);

    /**
     * Faxes can be resent by the user if the fax contains a status of
     * ERROR or COMPLETE.  The fax status of the original fax will be changed to
     * RESENT and cannot be resent again.
     */
    boolean resendFax(LoggedInInfo loggedInInfo, String jobId, String destination);

    /** Records an independently verified delivery outcome without queuing a resend. */
    boolean verifyOutboundFax(LoggedInInfo loggedInInfo, int jobId, boolean delivered);

    public void restartFaxScheduler(LoggedInInfo loggedInInfo);

    void startFaxSchedulerIfNotRunning(LoggedInInfo loggedInInfo);

    public ObjectNode getFaxSchedularStatus(LoggedInInfo loggedInInfo);

    /**
     * Validates that a file path is safe and within allowed directories.
     * Prevents path traversal attacks by checking for malicious patterns and
     * validating the path is within whitelisted directories.
     *
     * @param filePath the file path to validate
     * @throws SecurityException if the path is invalid or outside allowed directories
     */
    void validateFilePath(String filePath);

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
    Path resolveAndValidateFilePath(String filePath) throws IOException;

    /**
     * Validates a fax number format.
     * Ensures the fax number contains only valid characters: digits, spaces, hyphens, plus sign, and parentheses.
     *
     * @param faxNumber the fax number to validate
     * @param fieldName the name of the field being validated (for error messages)
     * @throws SecurityException if the fax number format is invalid
     */
    void validateFaxNumber(String faxNumber, String fieldName);

    /**
     * Check if fax services are enabled.
     */
    public static boolean isEnabled() {

        FaxConfigDao faxConfigDao = SpringUtils.getBean(FaxConfigDao.class);
        List<FaxConfig> accounts = faxConfigDao.findAll(0, null);
        for (FaxConfig account : accounts) {
            if (account.isActive()) {
                return Boolean.TRUE;
            }

        }
        return Boolean.FALSE;
    }
}
