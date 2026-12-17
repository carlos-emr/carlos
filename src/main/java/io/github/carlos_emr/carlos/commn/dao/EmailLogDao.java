package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.EmailLog;

import java.util.Date;
import java.util.List;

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
 *   <li>Email delivery status (PENDING, SUCCESS, FAILED, RESOLVED)</li>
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
     * @param demographicNo String the patient demographic number to filter by; null to include all patients
     * @param senderEmailAddress String the sender's email address to filter by; null to include all senders
     * @param emailStatus String the delivery status to filter by (PENDING, SUCCESS, FAILED, RESOLVED); null to include all statuses
     * @return List&lt;EmailLog&gt; list of email log records matching the specified criteria, ordered by timestamp
     */
    public List<EmailLog> getEmailStatusByDateDemographicSenderStatus(Date dateBegin, Date dateEnd, String demographicNo, String senderEmailAddress, String emailStatus);

    /**
     * As {@link #getEmailStatusByDateDemographicSenderStatus}, keeping only emails of {@code transactionType}
     * (Manage Emails' Type filter, #5887). A {@code null} type keeps every email.
     */
    public List<EmailLog> getEmailStatusByDateDemographicSenderStatusType(Date dateBegin, Date dateEnd, String demographicNo,
            String senderEmailAddress, String emailStatus, EmailLog.TransactionType transactionType);

    /**
     * Replaces the stored body of one email, in its own transaction.
     *
     * <p>Used to drop a one-time credential from the outbox once it can no longer be needed: the row
     * stays as the record that the email existed, without keeping what it carried. Only the body column
     * is written, so a status change made at the same time by another request is never overwritten.
     *
     * @return the number of rows matched: 0 when the row is missing
     */
    public int replaceBody(Integer id, String replacement);

    /**
     * Lists at most {@code limit} uncleared emails of {@code type}, after the id, whose invitation code
     * is no longer needed. An email qualifies in either of two ways.
     *
     * <ul>
     *   <li><b>Settled</b>, and unchanged since before {@code changedBefore}: SUCCESS proves transport
     *   returned; BLOCKED proves consent refused it before dispatch. FAILED counts only when the portal
     *   invitation attempt naming the email recorded a definite "not sent" after its code went live
     *   (terminal state SEND_FAILED, outcome SEND_REFUSED), and RESOLVED only when it ended NOT_ARRIVED
     *   (staff confirmed it never arrived once the portal showed its code dead). Other FAILED and RESOLVED
     *   rows, such as staff abandonment, which can be written while the original send is still running,
     *   and PENDING ones, do not count as settled.</li>
     *   <li><b>Aged</b>, whatever its status: its code is past its life plus a margin. When every attempt
     *   naming the email recorded the portal's expiry, that expiry must be before {@code expiredBefore};
     *   when none did, the email row's last change must be before {@code agedBefore}.</li>
     * </ul>
     */
    List<Integer> findIdsByTransactionTypeChangedBeforeWithOtherBody(EmailLog.TransactionType type,
            Date changedBefore, Date expiredBefore, Date agedBefore, String body, int afterId, int limit);

    /** Rechecks the same rule atomically before replacing only the body. */
    int replaceBodyIfUnchangedBefore(Integer id, EmailLog.TransactionType type, Date changedBefore,
            Date expiredBefore, Date agedBefore, String replacement);

    /**
     * Atomically changes an email status only when the persisted row is still in the expected
     * state. Callers must check the returned row count: zero means the record was removed or a
     * concurrent request won the transition.
     *
     * @param id the email log identifier
     * @param expectedStatus the only status from which the transition is allowed
     * @param newStatus the target status
     * @param errorMessage the status detail to persist
     * @param timestamp the timestamp to persist
     * @return one when the transition was applied, otherwise zero
     */
    public int transitionEmailStatus(Integer id, EmailLog.EmailStatus expectedStatus,
            EmailLog.EmailStatus newStatus, String errorMessage, Date timestamp);

    /** Updates transport status, retaining stored send time for manual resolution. */
    public int updateEmailStatus(Integer id, EmailLog.EmailStatus status, String errorMessage, Date timestamp);

    /**
     * Returns the current stored log, bypassing a stale persistence-context snapshot.
     * <p>
     * The implementation selects the row under a pessimistic read lock and refreshes it within
     * the same DAO transaction, so the result reflects stored state rather than an earlier
     * first-level cache snapshot. The DAO starts or joins the transaction for this read.
     * </p>
     *
     * @param id Integer the unique identifier of the email log record to reload
     * @return EmailLog the current stored log record, or {@code null} if no row exists for the ID
     */
    EmailLog findFresh(Integer id);
}
