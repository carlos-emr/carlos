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

import java.time.Instant;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.google.common.collect.Lists;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;
import org.hibernate.engine.spi.EntityKey;
import org.hibernate.engine.spi.PersistenceContext;
import org.hibernate.engine.spi.SessionImplementor;
import org.hibernate.persister.entity.EntityPersister;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.model.EmailLog;

/**
 * Data Access Object implementation for managing EmailLog entities in the OpenO EMR system.
 *
 * <p>This DAO provides database operations for email communication logs within the healthcare context,
 * supporting patient-provider communication tracking, audit trails, and email status management.
 * Email logs capture critical metadata about communications including sender, recipient, status,
 * encryption details, and transaction context (e-forms, consultations, ticklers, or direct emails).</p>
 *
 * <p>Key features include:</p>
 * <ul>
 *   <li>Advanced filtering of email logs by date range, demographic, sender, and status</li>
 *   <li>Efficient status updates without loading Large Object (LOB) fields</li>
 *   <li>Support for encrypted patient communications with PHI protection</li>
 *   <li>Integration with EmailConfig, Demographic, and Provider entities</li>
 *   <li>Comprehensive audit tracking for healthcare compliance (HIPAA/PIPEDA)</li>
 * </ul>
 *
 * <p>This implementation is used primarily from the Admin > Emails > Manage Emails interface
 * to provide administrators with visibility into email communication history and troubleshooting
 * capabilities for failed email deliveries.</p>
 *
 * @see EmailLog
 * @see EmailLogDao
 * @see io.github.carlos_emr.carlos.commn.model.EmailConfig
 * @see io.github.carlos_emr.carlos.commn.model.Demographic
 * @see io.github.carlos_emr.carlos.commn.model.Provider
 * @since 2026-01-24
 */
@Repository
public class EmailLogDaoImpl extends AbstractDaoImpl<EmailLog> implements EmailLogDao {

    private static final int BATCH_SIZE = 500;

    @Override
    @Transactional(readOnly = true)
    public Set<Integer> findExistingIds(Collection<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return Set.of();
        }
        List<Integer> distinctIds = ids.stream().filter(Objects::nonNull).distinct().toList();
        Set<Integer> existing = new HashSet<>();
        for (List<Integer> batch : Lists.partition(distinctIds, BATCH_SIZE)) {
            existing.addAll(entityManager.createQuery(
                            "select e.id from EmailLog e where e.id in (:ids)", Integer.class)
                    .setParameter("ids", batch)
                    .getResultList());
        }
        return existing;
    }

    /** Serialize the final address check with patient edits. Release the row before SMTP. */
    @Override
    @Transactional
    public void persistForCurrentRecipients(EmailLog log) {
        if (log == null || log.getDemographic() == null || log.getDemographic().getDemographicNo() == null) {
            throw new RecipientsChangedException();
        }
        // Lock only the patient row and read its current email directly; a hydrated PESSIMISTIC_WRITE
        // find on Demographic would also lock joined provider and demographic_merged rows.
        @SuppressWarnings("unchecked")
        List<String> rows = entityManager.createNativeQuery(
                        "SELECT email FROM demographic WHERE demographic_no = ?1 FOR UPDATE", String.class)
                .setParameter(1, log.getDemographic().getDemographicNo())
                .getResultList();
        if (rows.isEmpty()) {
            throw new RecipientsChangedException();
        }
        String addresses = rows.get(0);
        if (addresses == null || addresses.isBlank()) {
            throw new RecipientsChangedException();
        }
        var approved = java.util.Arrays.asList(addresses.split("[,;\\s()]+"));
        String[] requested = log.getToEmail();
        if (requested == null || requested.length == 0 || java.util.Arrays.stream(requested)
                .anyMatch(address -> address == null || address.isBlank() || !approved.contains(address))) {
            throw new RecipientsChangedException();
        }
        entityManager.persist(log);
        entityManager.flush();
    }

    /**
     * Constructs a new EmailLogDaoImpl with the EmailLog entity class.
     *
     * <p>This constructor initializes the AbstractDaoImpl superclass with the EmailLog
     * entity type, enabling standard CRUD operations and custom query methods for
     * email log management.</p>
     */
    public EmailLogDaoImpl() {
        super(EmailLog.class);
    }

    /**
     * Retrieves email logs based on multiple filter criteria including date range, demographic,
     * sender email address, and email status.
     *
     * <p>This method executes a complex JPQL query joining EmailLog with related entities
     * (EmailConfig, Demographic, Provider) to provide comprehensive filtering capabilities.
     * Optional filter parameters treat null, blank, and invalid demographic/status values as
     * wildcards that match all records for that criterion.</p>
     *
     * <p>Primary use case: Administrative email management interface at
     * 'Admin > Emails > Manage Emails' for troubleshooting failed deliveries,
     * auditing patient communications, and tracking email history by provider or patient.</p>
     *
     * <p>Query behavior:</p>
     * <ul>
     *   <li>Date filtering: Matches DATE portion only (time component ignored)</li>
     *   <li>Demographic filtering: Uses DemographicNo for patient identification</li>
     *   <li>Status filtering: Matches EmailStatus enum (SUCCESS, FAILED, RESOLVED)</li>
     *   <li>Sender filtering: Matches fromEmail field exactly</li>
     *   <li>Results ordered by timestamp descending (newest first)</li>
     * </ul>
     *
     * @param dateBegin Date the start date for filtering email logs (required, matches DATE portion only)
     * @param dateEnd Date the end date for filtering email logs (required, matches DATE portion only)
     * @param demographicNo String the demographic number for filtering by patient (null, blank, or invalid matches all)
     * @param senderEmailAddress String the sender email address for filtering (null matches all)
     * @param emailStatus String the email status for filtering (SUCCESS/FAILED/RESOLVED; null, blank, or invalid matches all)
     * @return List&lt;EmailLog&gt; list of email logs matching the specified filters, ordered by timestamp descending;
     *         empty list if no matches found
     */
    @Override
    @SuppressWarnings("unchecked")
    public List<EmailLog> getEmailStatusByDateDemographicSenderStatus(Date dateBegin, Date dateEnd, String demographicNo, String senderEmailAddress, String emailStatus) {
        String hql = "SELECT el FROM EmailLog el LEFT JOIN el.emailConfig ec LEFT JOIN el.demographic d LEFT JOIN el.provider p " +
                "WHERE 1=1 " +
                "AND (?1 IS NULL OR d.demographicNo = ?1) " +
                "AND (?2 IS NULL OR el.status = ?2) " +
                "AND (?3 IS NULL OR el.fromEmail = ?3) " +
                "AND el.timestamp >= ?4 AND el.timestamp < ?5 " +
                "ORDER BY el.timestamp DESC";

        Date startDate = org.apache.commons.lang3.time.DateUtils.truncate(dateBegin, Calendar.DAY_OF_MONTH);
        Date exclusiveEndDate = org.apache.commons.lang3.time.DateUtils.addDays(
                org.apache.commons.lang3.time.DateUtils.truncate(dateEnd, Calendar.DAY_OF_MONTH), 1);
        Integer demographicId = parseDemographicNo(demographicNo);
        EmailLog.EmailStatus status = parseEmailStatus(emailStatus);

        Query query = entityManager.createQuery(hql);
        query.setParameter(1, demographicId);
        query.setParameter(2, status);
        query.setParameter(3, senderEmailAddress);
        query.setParameter(4, startDate);
        query.setParameter(5, exclusiveEndDate);

        return query.getResultList();
    }

    private Integer parseDemographicNo(String demographicNo) {
        if (demographicNo == null || demographicNo.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(demographicNo.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private EmailLog.EmailStatus parseEmailStatus(String emailStatus) {
        if (emailStatus == null || emailStatus.isBlank()) {
            return null;
        }
        try {
            return EmailLog.EmailStatus.valueOf(emailStatus.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Updates the status, error message, and timestamp of an email log without loading or modifying
     * Large Object (LOB) fields.
     *
     * <p>This method provides an optimized update operation that avoids loading large binary fields
     * (email body, encrypted message, internal comments, attachments) into memory. This is critical
     * for performance when processing email status changes in bulk or when email bodies contain
     * large amounts of PHI (Protected Health Information).</p>
     *
     * <p>The update executes directly via JPQL UPDATE statement, bypassing the entity lifecycle
     * and avoiding LOB field hydration. This makes it suitable for:</p>
     * <ul>
     *   <li>Batch status updates after email processing jobs</li>
     *   <li>Error recording for failed email deliveries</li>
     *   <li>Status transitions (e.g., FAILED to RESOLVED after manual intervention)</li>
     *   <li>Timestamp corrections for audit purposes</li>
     * </ul>
     *
     * <p><strong>Important:</strong> Setting errorMessage to {@code null} will explicitly clear
     * any existing error message in the database (setting the column to NULL). This is useful
     * when resolving previously failed emails.</p>
     * <p>Resolution updates only rows still in FAILED status, or in UNCONFIRMED status for longer than
     * {@link EmailLog#SENDING_TIME}. Transport outcomes remain
     * authoritative if an email is resolved while its send attempt is still running.
     * Resolution never writes the timestamp, preserving the latest stored send time.</p>
     *
     * @param id Integer the unique identifier of the EmailLog record to update
     * @param status EmailLog.EmailStatus the new email status (SUCCESS, FAILED, or RESOLVED)
     * @param errorMessage String the error message to record, or {@code null} to clear existing error message
     * @param timestamp Date the timestamp to set for transport outcomes; ignored for RESOLVED
     * @return int 1 if updated; 0 if missing or a RESOLVED transition was rejected because of the row's status or age
     */
    @Override
    public int updateEmailStatus(Integer id, EmailLog.EmailStatus status, String errorMessage, Date timestamp) {
        String hql = "UPDATE EmailLog e SET e.status = :status, e.errorMessage = :msg";
        if (status != EmailLog.EmailStatus.RESOLVED) {
            hql += ", e.timestamp = :ts";
        }
        hql += " WHERE e.id = :id";
        if (status == EmailLog.EmailStatus.RESOLVED) {
            hql += " AND (e.status = :failed OR (e.status = :unconfirmed AND e.timestamp <= :sendingEnded))";
        }
        Query query = entityManager.createQuery(hql);
        query.setParameter("id", id);
        query.setParameter("status", status);
        query.setParameter("msg", errorMessage);
        if (status != EmailLog.EmailStatus.RESOLVED) {
            query.setParameter("ts", timestamp);
        }
        if (status == EmailLog.EmailStatus.RESOLVED) {
            query.setParameter("failed", EmailLog.EmailStatus.FAILED);
            query.setParameter("unconfirmed", EmailLog.EmailStatus.UNCONFIRMED);
            query.setParameter("sendingEnded", Date.from(Instant.now().minus(EmailLog.SENDING_TIME)));
        }
        return query.executeUpdate();
    }

    @Override
    public EmailLog findFresh(Integer id) {
        if (id == null) {
            return null;
        }
        // Evict any L1-cached EmailLog for this id before the locking query so Hibernate hydrates the fresh
        // committed row directly from the single-table locking read instead of keeping a stale L1 snapshot or
        // running an unlocked refresh that would read an older REPEATABLE READ view and join demographic.
        detachIfManaged(id);
        List<EmailLog> logs = entityManager.createQuery("SELECT e FROM EmailLog e WHERE e.id = :id", EmailLog.class)
                .setParameter("id", id).setLockMode(LockModeType.PESSIMISTIC_READ).getResultList();
        return logs.isEmpty() ? null : logs.get(0);
    }

    private void detachIfManaged(Integer id) {
        SessionImplementor session;
        try {
            session = entityManager.unwrap(SessionImplementor.class);
        } catch (PersistenceException | UnsupportedOperationException ignored) {
            return;
        }
        if (session == null || session.getFactory() == null) {
            return;
        }
        var metamodel = session.getFactory().getMappingMetamodel();
        PersistenceContext persistenceContext = session.getPersistenceContextInternal();
        if (metamodel == null || persistenceContext == null) {
            return;
        }
        EntityPersister persister = metamodel.getEntityDescriptor(EmailLog.class);
        if (persister == null) {
            return;
        }
        EntityKey key = session.generateEntityKey(id, persister);
        Object proxy = persistenceContext.getProxy(key);
        if (proxy != null) {
            entityManager.detach(proxy);
        }
        Object cached = persistenceContext.getEntity(key);
        if (cached != null) {
            entityManager.detach(cached);
        }
    }
}
