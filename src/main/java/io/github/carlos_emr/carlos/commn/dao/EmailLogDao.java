/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.EmailLog;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Set;

/**
 * Data Access Object for managing email log records in OpenO EMR.
 * <p>
 * This DAO provides operations for tracking outbound email communications sent from the EMR system,
 * including patient notifications, consultation requests, eForm submissions, and tickler alerts.
 * Email logs maintain audit trails for compliance with healthcare privacy regulations (PIPEDA/HIPAA)
 * and support troubleshooting email delivery issues.
 * </p>
 * <p>
 * Email logs track:
 * <ul>
 *   <li>Email delivery status (SUCCESS, FAILED, RESOLVED)</li>
 *   <li>Transaction context (EFORM, CONSULTATION, TICKLER, DIRECT)</li>
 *   <li>Associated patient demographics and healthcare provider</li>
 *   <li>Encryption status for PHI-containing emails</li>
 *   <li>Error messages for failed delivery attempts</li>
 * </ul>
 * </p>
 * <p>
 * This interface extends {@link AbstractDao} to inherit standard CRUD operations and adds
 * specialized query methods for email status tracking and reporting.
 * </p>
 *
 * @see EmailLog
 * @see AbstractDao
 * @see io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus
 * @see io.github.carlos_emr.carlos.commn.model.EmailLog.TransactionType
 * @since 2026-01-23
 */
public interface EmailLogDao extends AbstractDao<EmailLog> {

    /** The patient address list changed before outbox insertion. */
    final class RecipientsChangedException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /** Recheck the current patient address list under lock and record the outbox entry atomically. */
    void persistForCurrentRecipients(EmailLog log);

    /** Return only the requested IDs that exist, without loading message bodies or attachments. */
    Set<Integer> findExistingIds(Collection<Integer> ids);

    /**
     * Retrieves email log records filtered by date range, patient, sender, and delivery status.
     * <p>
     * This method supports comprehensive email audit queries for healthcare compliance and troubleshooting.
     * All parameters are optional (nullable) to allow flexible filtering. Passing null for a parameter
     * excludes that criterion from the query.
     * </p>
     * <p>
     * Common use cases:
     * <ul>
     *   <li>Audit all emails sent to a specific patient within a date range</li>
     *   <li>Find failed email deliveries for troubleshooting</li>
     *   <li>Track emails sent from a specific provider's email address</li>
     *   <li>Generate compliance reports for email communications</li>
     * </ul>
     * </p>
     *
     * @param dateBegin Date the start of the date range filter (inclusive); null to ignore start date
     * @param dateEnd Date the end of the date range filter (inclusive); null to ignore end date
     * @param demographicNo Integer the patient demographic number to filter by; null to include all patients
     * @param senderEmailAddress String the sender's email address to filter by; blank to include all senders
     * @param emailStatus EmailStatus the delivery status to filter by; null to include all statuses
     * @return List&lt;EmailLog&gt; list of email log records matching the specified criteria, ordered by timestamp
     */
    public List<EmailLog> getEmailStatusByDateDemographicSenderStatus(Date dateBegin, Date dateEnd,
            Integer demographicNo, String senderEmailAddress, EmailLog.EmailStatus emailStatus);

    /**
     * Updates the delivery status and error information for an email log record.
     * <p>
     * This method is used by email sending services to update the status of email delivery attempts.
     * It supports tracking both successful deliveries and failed attempts with error diagnostics.
     * For failed emails, the errorMessage parameter should contain specific SMTP error codes or
     * exception messages to aid in troubleshooting.
     * </p>
     * <p>
     * Typical workflow:
     * <ol>
     *   <li>Email log created with initial status (typically FAILED for new records)</li>
     *   <li>Email sending service attempts delivery</li>
     *   <li>This method updates status to SUCCESS or maintains FAILED with error details</li>
     *   <li>Status may be updated to RESOLVED when issues are addressed</li>
     * </ol>
     * </p>
     *
     * @param id Integer the unique identifier of the email log record to update
     * @param status EmailLog.EmailStatus the new delivery status (SUCCESS, FAILED, or RESOLVED)
     * @param errorMessage String the error message for failed deliveries; null for successful deliveries
     * @param timestamp Date the timestamp of the transport outcome; ignored for RESOLVED to preserve stored send time
     * @return int 1 if updated; 0 if the ID is missing or a RESOLVED transition was rejected
     *         because the stored status is neither FAILED nor UNCONFIRMED older than
     *         {@link EmailLog#SENDING_TIME}
     */
    public int updateEmailStatus(Integer id, EmailLog.EmailStatus status, String errorMessage, Date timestamp);

    /**
     * Returns the current stored log, bypassing a stale persistence-context snapshot.
     * <p>
     * The implementation evicts any first-level cached {@link EmailLog} for the ID and selects the
     * row directly under a pessimistic read lock within the same DAO transaction, so the result
     * reflects the latest committed state without locking joined patient rows. The DAO starts or
     * joins the transaction for this read.
     * </p>
     *
     * @param id Integer the unique identifier of the email log record to reload
     * @return EmailLog the current stored log record, or {@code null} if no row exists for the ID
     */
    EmailLog findFresh(Integer id);
}
