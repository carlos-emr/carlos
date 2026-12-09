/*
 * Copyright (c) 2026 CARLOS Contributors.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.data.TeleplanUnconfirmedSendDao;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanNotSentException;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanResponse;
import io.github.carlos_emr.carlos.entities.Billactivity;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PessimisticLockException;
import org.apache.logging.log4j.Logger;
import org.hibernate.Timeouts;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Sends one Teleplan claim batch to MSP at most once (issue #7011).
 *
 * <p>Send on the BC Teleplan submission page used to read the batch, upload its claim file and only then mark it
 * sent, with nothing held in between. A double click, a second window or a second billing clerk sending the same
 * batch while the first upload was on its way uploaded the claims again, and MSP received every claim twice.</p>
 *
 * <p>{@link #sendOnce} holds the batch's {@code billactivity} row locked from the status check until the batch is
 * marked sent. The upload runs inside that lock, and the batch is marked sent in the same transaction once Teleplan
 * reports success. A second Send of the same batch while the first holds it is refused at once rather than queued
 * behind it: had it waited, it would have found the batch still unsent after a first upload whose outcome was unknown
 * and uploaded the claims again. Other batches are not held.</p>
 *
 * <p>No new status is introduced: a batch is unsent ({@code A}) or sent ({@code S}), as in OSCAR 19. When the
 * upload started but CARLOS cannot tell whether Teleplan accepted it (no reply, an unreadable reply, an error after
 * the request went out), the batch stays unsent and {@link Outcome#OUTCOME_UNKNOWN} tells the page to ask the user
 * to check with MSP before sending it again; marking it sent there could leave claims MSP never received.</p>
 *
 * <p>Only the window that sent such an upload is told. So every upload is also recorded, as a numbered
 * {@link UnconfirmedSend}, before it starts, and the record is removed only once the upload is settled: Teleplan
 * accepted it and the batch is marked sent, Teleplan refused it, or it never reached Teleplan. The record is
 * committed in a transaction of its own ({@link TeleplanUnconfirmedSendDao}, in the existing {@code property} table,
 * no schema change), so it outlives a restart of CARLOS during the upload and a failed commit after Teleplan
 * accepted it; in both cases the batch stays unsent with the record in place, and no other Send can take the lock in
 * between and find the batch unsent without it. The submission page shows the warning beside the batch and offers
 * Send again for that numbered upload. Any other Send of the batch is refused with
 * {@link Outcome#EARLIER_SEND_UNCONFIRMED}: a window opened before the upload, a reload that posts Send again, or a
 * Send again offered for an earlier unconfirmed upload. Nothing that has not shown the user the warning can upload
 * the claims a second time.</p>
 *
 * <p>An upload still on its way has a record too, and its outcome is not known yet either; but it is not unconfirmed,
 * and a page opened meanwhile must not ask the user to check with MSP and offer Send again for it.
 * {@link #batchesBeingSent()} names the batches this CARLOS is uploading until each upload's transaction ends, so the
 * page shows them as being sent instead. It is kept in memory on purpose: after a restart of CARLOS nothing is being
 * sent, and the record left behind is an upload whose outcome is unknown.</p>
 *
 * @since 2026-12-08
 */
@Service
public class TeleplanBatchSendService {

    private static final Logger log = MiscUtils.getLogger();

    /** Teleplan's result for an accepted upload ({@code TeleplanResponse#isSuccess}). */
    static final String TELEPLAN_SUCCESS = "SUCCESS";

    /**
     * Upload numbers are drawn below 2<sup>53</sup>, so a number survives the page's script unchanged were it ever
     * read as a JavaScript number.
     */
    static final long ATTEMPT_BOUND = 1L << 53;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    /** The uploads not yet settled, in the database. */
    private final TeleplanUnconfirmedSendDao records;

    /**
     * Numbers uploads at random, so a page's Send again cannot match a later upload of the batch, also one made after
     * CARLOS restarted.
     */
    private final SecureRandom attempts = new SecureRandom();

    /**
     * The uploads under way in this CARLOS: batch id to upload number, from just before the upload starts until its
     * transaction ends. Only the lock holder of a batch adds to it, so a batch has at most one entry.
     */
    private final Map<Integer, Long> uploading = new ConcurrentHashMap<>();

    public TeleplanBatchSendService(TeleplanUnconfirmedSendDao records) {
        this.records = records;
    }

    /** What one Send did with a batch. */
    public enum Outcome {
        /** Teleplan accepted the upload and the batch is now marked sent. */
        SENT,
        /** The batch was already marked sent; nothing was uploaded. */
        ALREADY_SENT,
        /** No batch has that id, or it was deleted; nothing was uploaded. */
        NOT_FOUND,
        /** Teleplan answered and did not accept the upload; the batch stays unsent so it can be sent again. */
        REFUSED_BY_TELEPLAN,
        /**
         * The upload failed before any of it reached Teleplan (Teleplan could not be reached); the batch stays unsent
         * and can be sent again.
         */
        NOT_SENT,
        /**
         * The upload started but CARLOS cannot tell whether Teleplan received it; the batch stays unsent and the
         * user must check with MSP before sending it again.
         */
        OUTCOME_UNKNOWN,
        /**
         * An earlier upload of the batch has an unknown outcome, and this Send was not made after the page warned
         * about that upload; nothing was uploaded.
         */
        EARLIER_SEND_UNCONFIRMED
    }

    /**
     * An upload of a batch whose outcome is unknown.
     *
     * @param attempt this upload's number, drawn at random, so a Send again offered for it is not taken as
     *        reconciling a later one
     * @param at when the upload started
     */
    public record UnconfirmedSend(long attempt, Date at) {
        public UnconfirmedSend {
            at = new Date(at.getTime());
        }

        @Override
        public Date at() {
            return new Date(at.getTime());
        }
    }

    /**
     * Thrown by {@link TeleplanBatchSendService#sendOnce} when another Send of the same batch holds it: nothing was
     * uploaded, and the other Send's own page reports what happened to the batch. Any other failure before the upload
     * (the database unavailable, say) is thrown as it is, so the page does not blame a Send that is not there.
     */
    public static final class BatchBusyException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public BatchBusyException(Throwable cause) {
            super("Another Send of this Teleplan batch holds it", cause);
        }
    }

    /**
     * The result of one Send.
     *
     * @param outcome what happened
     * @param teleplanMessages Teleplan's own messages when it refused the upload; {@code null} otherwise
     */
    public record SendResult(Outcome outcome, String teleplanMessages) {
        static SendResult of(Outcome outcome) {
            return new SendResult(outcome, null);
        }
    }

    /**
     * Uploads the batch's claim file to Teleplan and returns Teleplan's reply, or {@code null} for none. Throws
     * {@link TeleplanNotSentException} only when nothing reached Teleplan; any other {@link IOException} or runtime
     * failure leaves it unknown whether Teleplan received the batch.
     */
    @FunctionalInterface
    public interface BatchUpload {
        TeleplanResponse upload() throws IOException;
    }

    /**
     * Uploads batch {@code batchId} unless it is already sent, and marks it sent when Teleplan accepts it.
     *
     * <p>The row lock is taken before the status is read and released when this transaction ends. It is taken
     * without waiting: a second call for the same batch while the first holds it fails at once with
     * {@link BatchBusyException}. Any other failure before {@code upload} is called (the database unavailable, say) is
     * thrown as it is; in both cases nothing was uploaded. A failure of the upload
     * itself is never thrown: it is {@link Outcome#NOT_SENT} when the upload says nothing reached Teleplan
     * ({@link TeleplanNotSentException}), and {@link Outcome#OUTCOME_UNKNOWN} otherwise, because the request may have
     * reached Teleplan. An exception thrown once the upload started comes from settling it (removing its record,
     * marking the batch sent, the commit): the upload's record was committed before the upload and is not removed,
     * so the batch is left unsent with the warning in place, which the caller reports as an unknown outcome.</p>
     *
     * <p>While an earlier upload of the batch is unconfirmed, only a Send that names it in
     * {@code reconciledAttempt} uploads; any other is {@link Outcome#EARLIER_SEND_UNCONFIRMED}. {@code upload} should
     * do all of its slow work, logging in to Teleplan included, so that a second Send cannot wait outside the lock
     * and upload after this one's outcome turned out unknown.</p>
     *
     * @param batchId the batch's {@code billactivity} id
     * @param reconciledAttempt the {@link UnconfirmedSend#attempt} the page warned about when the user chose Send
     *        again, or {@code null} for a plain Send
     * @param upload sends the claim file; called at most once, and only for an unsent batch
     * @return what happened; never {@code null}
     * @throws BatchBusyException when another Send of the batch holds it; nothing was uploaded
     */
    @Transactional
    public SendResult sendOnce(int batchId, Long reconciledAttempt, BatchUpload upload) {
        // NO_WAIT: a Send queued behind one whose upload ends with an unknown outcome would find the batch unsent and
        // upload it again (for update nowait, accepted by MariaDB and MySQL 8).
        BillActivity batch;
        try {
            batch = entityManager.find(BillActivity.class, batchId, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT);
        } catch (RuntimeException e) {
            if (isLockConflict(e)) {
                throw new BatchBusyException(e);
            }
            throw e;
        }
        // Read under the row lock, so every record another Send of this batch added is already committed.
        List<TeleplanUnconfirmedSendDao.Row> earlier = records.findByBatch(batchId);
        if (batch != null && Billactivity.SENT.equals(batch.getStatus())) {
            records.delete(ids(earlier));
            return SendResult.of(Outcome.ALREADY_SENT);
        }
        if (batch == null || !Billactivity.NOTSENT.equals(batch.getStatus())) {
            // Missing, or deleted (D), which the submission page no longer lists.
            records.delete(ids(earlier));
            return SendResult.of(Outcome.NOT_FOUND);
        }
        if (!earlier.isEmpty()) {
            TeleplanUnconfirmedSendDao.Row latest = earlier.getLast();
            if (reconciledAttempt == null || reconciledAttempt.longValue() != latest.attempt()) {
                return SendResult.of(Outcome.EARLIER_SEND_UNCONFIRMED);
            }
        }

        // Committed before anything is uploaded: a restart of CARLOS during the upload, or a commit of this
        // transaction that fails after Teleplan accepted the claims, leaves the batch unsent with this record in
        // place, so the next Send of the batch is refused until the user has seen the warning.
        TeleplanUnconfirmedSendDao.Row thisUpload = records.addCommitted(batchId,
                attempts.nextLong(1, ATTEMPT_BOUND), new Date());
        markUploadingUntilTransactionEnds(batchId, thisUpload.attempt());

        TeleplanResponse response;
        try {
            response = upload.upload();
        } catch (TeleplanNotSentException e) {
            log.warn("Nothing reached Teleplan and the batch stays unsent: {}", LogSafe.exceptionTrace(e));
            // Settled: this upload sent nothing. An earlier unconfirmed upload stays on record.
            records.delete(List.of(thisUpload.id()));
            return SendResult.of(Outcome.NOT_SENT);
        } catch (IOException | RuntimeException e) {
            // The request may have reached Teleplan before it failed (a timeout waiting for the reply), so this is
            // not a refusal: the batch stays unsent and the user is asked to check with MSP.
            log.warn("Teleplan upload failed; whether Teleplan received the batch is unknown: {}",
                    LogSafe.exceptionTrace(e));
            return unknown(earlier);
        }

        String result = response == null ? null : response.getResult();
        if (result == null) {
            // TeleplanAPI returns null when the HTTP exchange failed, and a reply without a Result line was not read.
            log.warn("Teleplan gave no readable reply to an upload; whether it received the batch is unknown");
            return unknown(earlier);
        }
        if (!TELEPLAN_SUCCESS.equals(result)) {
            // Teleplan answered: this upload is settled. An earlier unconfirmed one stays on record until the batch
            // is sent, and the user who reconciled it can send again with the same number.
            records.delete(List.of(thisUpload.id()));
            return new SendResult(Outcome.REFUSED_BY_TELEPLAN, response.getMsgs());
        }

        batch.setStatus(Billactivity.SENT);
        batch.setSentDate(new Date());
        // In this transaction, so the records go only if the batch is marked sent.
        List<Integer> settled = ids(earlier);
        settled.add(thisUpload.id());
        records.delete(settled);
        return SendResult.of(Outcome.SENT);
    }

    /**
     * Whether {@code e} says the row lock is held by another transaction. Hibernate reports a refused
     * {@code for update nowait} as a pessimistic lock failure or a lock timeout, depending on the database and its
     * error code; Spring's translation of either is accepted too, should this ever be called through it.
     */
    static boolean isLockConflict(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof PessimisticLockException || cause instanceof LockTimeoutException
                    || cause instanceof org.hibernate.PessimisticLockException
                    || cause instanceof PessimisticLockingFailureException) {
                return true;
            }
        }
        return false;
    }

    /**
     * Lists the batch in {@link #batchesBeingSent()} until this transaction ends, committed or rolled back. Outside a
     * transaction (never the case through Spring's proxy) nothing is listed, since nothing would take it off again.
     */
    private void markUploadingUntilTransactionEnds(int batchId, long attempt) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        uploading.put(batchId, attempt);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                uploading.remove(batchId, attempt);
            }
        });
    }

    /** Keeps this upload's record as the batch's warning; the earlier ones it replaces are removed. */
    private SendResult unknown(List<TeleplanUnconfirmedSendDao.Row> earlier) {
        records.delete(ids(earlier));
        return SendResult.of(Outcome.OUTCOME_UNKNOWN);
    }

    private static List<Integer> ids(List<TeleplanUnconfirmedSendDao.Row> rows) {
        List<Integer> ids = new ArrayList<>(rows.size() + 1);
        for (TeleplanUnconfirmedSendDao.Row row : rows) {
            ids.add(row.id());
        }
        return ids;
    }

    /**
     * The batches with an upload not yet settled, for the submission page's warnings: the newest upload of each.
     * An upload still on its way is listed too, since its record is the same; the page checks
     * {@link #batchesBeingSent()} first and shows those batches as being sent instead.
     *
     * @return by batch id; empty when there are none
     */
    public Map<Integer, UnconfirmedSend> unconfirmedSends() {
        Map<Integer, UnconfirmedSend> latest = new HashMap<>();
        // Oldest first, so the newest record of each batch is the one kept.
        for (TeleplanUnconfirmedSendDao.Row row : records.findAll()) {
            latest.put(row.batchId(), new UnconfirmedSend(row.attempt(), row.at()));
        }
        return Map.copyOf(latest);
    }

    /**
     * The batches this CARLOS is uploading to Teleplan right now, until each upload's transaction ends. Their records
     * are in {@link #unconfirmedSends()} too, but their outcome is not unknown yet: the page shows them as being sent,
     * without a warning or Send again (a Send of a batch in this set is refused as busy anyway).
     *
     * @return the batch ids; empty when none is being sent
     */
    public Set<Integer> batchesBeingSent() {
        return Set.copyOf(uploading.keySet());
    }
}
