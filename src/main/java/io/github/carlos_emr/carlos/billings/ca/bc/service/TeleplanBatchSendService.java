/*
 * Copyright (c) 2026 CARLOS Contributors.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongConsumer;

import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends one Teleplan claim file to MSP at most once (issue #7011).
 *
 * <p>Send on the BC Teleplan submission page used to read the batch, upload its claim file and only then mark it
 * sent, with nothing held in between. A double click, a second window or a second billing clerk sending the same
 * batch while the first upload was on its way uploaded the claims again, and MSP received every claim twice.</p>
 *
 * <p>{@link #sendOnce} locks every batch naming the export's claim file and commits a numbered upload record
 * for each. These records guard the file while CARLOS logs on and sends it, without holding a database connection
 * or row locks during the exchange (#7129). A second Send is refused immediately, even if it names a different
 * provider's batch in the same export. A second short transaction locks the batches again and settles the reply
 * only if the file still belongs to this attempt.</p>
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
 * between and find the batch unsent without it.</p>
 *
 * <p>While the upload may still be on its way the submission page shows it as under way, with no Send, and any Send
 * of the file is refused with {@link Outcome#UPLOAD_IN_PROGRESS}. Once it has ended without a settled outcome
 * ({@link UnconfirmedSend#ended}) the page shows the warning beside the batch and offers Send again for that numbered
 * upload. Any other Send of the file is refused with {@link Outcome#EARLIER_SEND_UNCONFIRMED}: a window opened before
 * the upload, a reload that posts Send again, or a Send again offered for an earlier unconfirmed upload. Nothing that
 * has not shown the user the warning can upload the claims a second time.</p>
 *
 * @since 2026-12-08
 */
@Service
public class TeleplanBatchSendService {

    private static final Logger log = MiscUtils.getLogger();

    /** Teleplan's result for an accepted upload ({@code TeleplanResponse#isSuccess}). */
    static final String TELEPLAN_SUCCESS = "SUCCESS";

    /** Teleplan's result for a refused upload ({@code TeleplanResponse#isFailure}). */
    static final String TELEPLAN_REFUSAL = "FAILURE";

    /**
     * Upload numbers are drawn below 2<sup>53</sup>, so a number survives the page's script unchanged were it ever
     * read as a JavaScript number.
     */
    static final long ATTEMPT_BOUND = 1L << 53;

    /**
     * How long after it started an upload not marked ended is taken to have ended. A Send marks its upload ended
     * when the outcome is unknown, and the action does when settling it failed; a record left unmarked means CARLOS
     * stopped during the upload or could not settle it. The two exchange deadlines (login and upload) together
     * are well inside this window. Until then even Send again is refused.
     */
    public static final Duration ENDED_AFTER = Duration.ofMinutes(15);

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    /** The uploads not yet settled, in the database. */
    private final TeleplanUnconfirmedSendDao records;

    /** Finds the other batches that name a batch's claim file. */
    private final BillActivityDao batches;

    /**
     * Numbers uploads at random, so a page's Send again cannot match a later upload of the batch, also one made after
     * CARLOS restarted.
     */
    private final SecureRandom attempts = new SecureRandom();

    private final TransactionTemplate transactions;

    public TeleplanBatchSendService(TeleplanUnconfirmedSendDao records, BillActivityDao batches,
            PlatformTransactionManager manager) {
        transactions = new TransactionTemplate(manager);
        // See the latest committed records under the batch locks, including on MariaDB 11.8 with
        // innodb_snapshot_isolation enabled (a stale repeatable-read snapshot can fail with error 1020).
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.records = records;
        this.batches = batches;
    }

    /** What one Send did with a batch. */
    public enum Outcome {
        /** Teleplan accepted the upload and the batch is now marked sent, with every batch naming its claim file. */
        SENT,
        /** The batch, or another batch naming its claim file, was already marked sent; nothing was uploaded. */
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
         * An earlier upload of the claim file has an unknown outcome, and this Send was not made after the page
         * warned about that upload; nothing was uploaded.
         */
        EARLIER_SEND_UNCONFIRMED,
        /**
         * An earlier upload of the claim file has not been settled and may still be on its way to Teleplan; nothing
         * was uploaded.
         */
        UPLOAD_IN_PROGRESS
    }

    /**
     * An upload of a batch's claim file whose outcome is unknown.
     *
     * @param attempt this upload's number, drawn at random, so a Send again offered for it is not taken as
     *        reconciling a later one
     * @param at when the upload started
     * @param ended whether the upload is over: marked ended, or started at least {@link #ENDED_AFTER} ago. Until it
     *        is, it may still be on its way to Teleplan, and no Send of the file is accepted.
     */
    public record UnconfirmedSend(long attempt, Instant at, boolean ended) {
        public UnconfirmedSend {
            Objects.requireNonNull(at, "at");
        }
    }

    /**
     * Thrown by {@link TeleplanBatchSendService#sendOnce} when another Send holds the batch, or another batch naming
     * its claim file: nothing was uploaded, and the other Send's own page reports what happened to the file. Any other
     * failure before the upload (the database unavailable, say) is thrown as it is, so the page does not blame a Send
     * that is not there.
     */
    public static final class BatchBusyException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public BatchBusyException(Throwable cause) {
            super("Another Send of this Teleplan batch or claim file holds it", cause);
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
     * Uploads batch {@code batchId}'s claim file unless it is already sent, and marks it sent, with every batch the
     * same export wrote into that file, when Teleplan accepts it.
     *
     * <p>Call outside a transaction. Claiming the file takes its row locks without waiting. Only after that
     * transaction commits does the upload start. A failure to settle its reply leaves the durable records in
     * place. The caller can then use {@link #settleFailedSend} to report an unknown outcome immediately.</p>
     *
     * <p>While an earlier upload of the file is unsettled, only a Send that names it in {@code reconciledAttempt}
     * uploads, and only once that upload has {@linkplain UnconfirmedSend#ended ended}; any other is
     * {@link Outcome#EARLIER_SEND_UNCONFIRMED}, or {@link Outcome#UPLOAD_IN_PROGRESS} while it has not ended.
     * The upload callback includes login so the claim covers the whole exchange.</p>
     *
     * @param batchId the batch's {@code billactivity} id
     * @param reconciledAttempt the {@link UnconfirmedSend#attempt} the page warned about when the user chose Send
     *        again, or {@code null} for a plain Send
     * @param upload sends the claim file; called at most once, and only for an unsent batch
     * @return what happened; never {@code null}
     * @throws BatchBusyException when another Send holds the batch or another batch naming its claim file; nothing was
     *         uploaded
     */
    @Transactional(propagation = Propagation.NEVER)
    public SendResult sendOnce(int batchId, Long reconciledAttempt, BatchUpload upload) {
        return sendOnce(batchId, reconciledAttempt, upload, attempt -> { });
    }

    /**
     * {@link #sendOnce(int, Long, BatchUpload)}, telling {@code recorded} this Send's upload number once its records
     * are committed, before {@code upload} is called: a caller whose Send then fails settles that upload, and no other
     * ({@link #settleFailedSend}).
     */
    @Transactional(propagation = Propagation.NEVER)
    public SendResult sendOnce(int batchId, Long reconciledAttempt, BatchUpload upload, LongConsumer recorded) {
        ClaimResult result = transactions.execute(status -> claim(batchId, reconciledAttempt));
        if (result instanceof Rejected(Outcome outcome)) {
            return SendResult.of(outcome);
        }
        Claim claim = (Claim) result;
        recorded.accept(claim.upload().getFirst().attempt());
        SendResult reply = exchange(upload);
        return transactions.execute(status -> settle(claim, reply));
    }

    private sealed interface ClaimResult { }

    private record Rejected(Outcome outcome) implements ClaimResult { }

    /** Only values cross the transaction boundary, never managed batch entities. */
    private record Claim(String filename, List<TeleplanUnconfirmedSendDao.Row> earlier,
            List<TeleplanUnconfirmedSendDao.Row> upload) implements ClaimResult { }

    private ClaimResult claim(int batchId, Long reconciledAttempt) {
        BillActivity batch = lock(batchId);
        // Every read of this transaction comes after the batch's lock is held, and sees every record that any Send of
        // this claim file committed (read committed): each such Send commits its records holding this lock too.
        if (batch == null || !isSentOrUnsent(batch)) {
            // Missing, or deleted (D), which the submission page no longer lists.
            records.delete(ids(records.findByBatch(batchId)));
            return new Rejected(Outcome.NOT_FOUND);
        }
        List<BillActivity> file = lockClaimFile(batch);
        List<TeleplanUnconfirmedSendDao.Row> earlier = records.findByBatches(batchIds(file));
        BillActivity sent = firstSent(file);
        if (sent != null) {
            // The claim file went to Teleplan with this batch or another that names it: the claims are at MSP.
            markSent(file, sent.getSentDate() != null ? sent.getSentDate() : new Date());
            records.delete(ids(earlier));
            return new Rejected(Outcome.ALREADY_SENT);
        }
        Outcome refused = earlierUploadRefusal(earlier, reconciledAttempt, Instant.now());
        if (refused != null) {
            return new Rejected(refused);
        }

        long attempt = attempts.nextLong(1, ATTEMPT_BOUND);
        return new Claim(batch.getOhipFilename(), earlier, records.add(batchIds(file), attempt, Instant.now()));
    }

    private static SendResult exchange(BatchUpload upload) {
        TeleplanResponse response;
        try {
            response = upload.upload();
        } catch (TeleplanNotSentException e) {
            log.warn("Nothing reached Teleplan and the batch stays unsent: {}", LogSafe.exceptionTrace(e));
            return SendResult.of(Outcome.NOT_SENT);
        } catch (IOException | RuntimeException e) {
            // The request may have reached Teleplan before it failed (a timeout waiting for the reply), so this is
            // not a refusal: the batch stays unsent and the user is asked to check with MSP.
            log.warn("Teleplan upload failed; whether Teleplan received the batch is unknown: {}",
                    LogSafe.exceptionTrace(e));
            return SendResult.of(Outcome.OUTCOME_UNKNOWN);
        }

        String result = response == null ? null : response.getResult();
        if (result == null) {
            // TeleplanAPI returns null when the HTTP exchange failed, and a reply without a Result line was not read.
            log.warn("Teleplan gave no readable reply to an upload; whether it received the batch is unknown");
            return SendResult.of(Outcome.OUTCOME_UNKNOWN);
        }
        if (TELEPLAN_REFUSAL.equals(result)) {
            return new SendResult(Outcome.REFUSED_BY_TELEPLAN, response.getMsgs());
        }
        if (!TELEPLAN_SUCCESS.equals(result)) {
            // Any other result (a blank one, one Teleplan does not give for an upload) confirms nothing: taken as a
            // refusal, its record went, and a plain Send could upload claims Teleplan may have accepted.
            log.warn("Teleplan answered an upload with a result that neither accepts nor refuses it; whether it "
                    + "received the batch is unknown");
            return SendResult.of(Outcome.OUTCOME_UNKNOWN);
        }

        return SendResult.of(Outcome.SENT);
    }

    private SendResult settle(Claim claim, SendResult reply) {
        // Lock precisely the original batches, in a consistent order. We can wait for a competing short claim
        // check here. BatchBusyException is reserved for contention BEFORE anything was uploaded.
        List<Integer> batchIds = claim.upload().stream().map(TeleplanUnconfirmedSendDao.Row::batchId).sorted().toList();
        List<BillActivity> file = new ArrayList<>();
        for (int id : batchIds) {
            BillActivity batch = entityManager.find(BillActivity.class, id, LockModeType.PESSIMISTIC_WRITE);
            if (batch == null || !Billactivity.NOTSENT.equals(batch.getStatus())
                    || !Objects.equals(claim.filename(), batch.getOhipFilename())) {
                return SendResult.of(Outcome.OUTCOME_UNKNOWN);
            }
            file.add(batch);
        }

        // A late reply must never settle a replacement upload. Check all rows, including their ids and
        // attempt numbers, in insertion order. A retry can coexist with the records it reconciles.
        var expected = new ArrayList<>(claim.earlier());
        expected.addAll(claim.upload());
        if (!records.findByBatches(batchIds).equals(expected)) {
            return SendResult.of(Outcome.OUTCOME_UNKNOWN);
        }

        if (reply.outcome() == Outcome.SENT) {
            markSent(file, new Date());
            records.delete(ids(expected));
        } else if (reply.outcome() == Outcome.OUTCOME_UNKNOWN) {
            records.markEnded(ids(claim.upload()), Instant.now());
            records.delete(ids(claim.earlier()));
        } else {
            // Refusal or nothing sent: keep any earlier warning the user reconciled.
            records.delete(ids(claim.upload()));
        }
        return reply;
    }

    /**
     * Why an earlier upload of the claim file that CARLOS could not confirm refuses this Send: one still under way
     * ({@link Outcome#UPLOAD_IN_PROGRESS}), or one that has ended and that the user has not reconciled by naming it
     * ({@link Outcome#EARLIER_SEND_UNCONFIRMED}).
     *
     * @param earlier the claim file's unconfirmed upload records, oldest first
     * @param reconciledAttempt the attempt the user confirmed MSP did not receive, or {@code null} for a plain Send
     * @param now the time to judge whether the latest upload has ended
     * @return the refusal, or {@code null} when nothing refuses the Send
     */
    private static Outcome earlierUploadRefusal(List<TeleplanUnconfirmedSendDao.Row> earlier, Long reconciledAttempt,
            Instant now) {
        if (earlier.isEmpty()) {
            return null;
        }
        TeleplanUnconfirmedSendDao.Row latest = earlier.getLast();
        if (!ended(latest, now)) {
            return Outcome.UPLOAD_IN_PROGRESS;
        }
        if (reconciledAttempt == null || reconciledAttempt.longValue() != latest.attempt()) {
            return Outcome.EARLIER_SEND_UNCONFIRMED;
        }
        return null;
    }

    /**
     * Settles upload {@code attempt} of batch {@code batchId}'s claim file after the Send that made it failed once
     * its records were committed (the commit that marks the batches sent failed, say). When the claim file may have
     * gone out ({@code uploadStarted}), the records are marked ended, so the page shows the warning and Send again at
     * once rather than the upload as under way until {@link #ENDED_AFTER} has passed. When it never went out (the
     * login failed), they are removed, and the batch can be sent as before. Only that upload's records are touched: by
     * the time this runs, another Send of the file may have reconciled it and be uploading.
     *
     * @param batchId the batch the failed Send was for
     * @param attempt the failed Send's upload number, as {@link #sendOnce(int, Long, BatchUpload, LongConsumer)} told it
     * @param uploadStarted whether the failed Send started sending the claim file
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void settleFailedSend(int batchId, long attempt, boolean uploadStarted) {
        List<Integer> file = new ArrayList<>();
        file.add(batchId);
        BillActivity batch = entityManager.find(BillActivity.class, batchId);
        if (batch != null) {
            file.addAll(batches.findSameExportClaimFileIds(batch));
        }
        List<Integer> own = new ArrayList<>();
        for (TeleplanUnconfirmedSendDao.Row row : records.findByBatches(file)) {
            if (row.attempt() == attempt && (!uploadStarted || row.endedAt() == null)) {
                own.add(row.id());
            }
        }
        if (uploadStarted) {
            records.markEnded(own, Instant.now());
        } else {
            records.delete(own);
        }
    }

    /** The batch, locked without waiting; {@link BatchBusyException} when another transaction holds it. */
    private BillActivity lock(int batchId) {
        try {
            return entityManager.find(BillActivity.class, batchId, LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT);
        } catch (RuntimeException e) {
            if (isLockConflict(e)) {
                throw new BatchBusyException(e);
            }
            throw e;
        }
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
     * The batch and every other batch its export wrote into the same claim file, each locked, the others lowest id
     * first. They are locked one at a time by id: billactivity has no index on the file name in every province, and
     * a locking read by name would lock every batch.
     */
    private List<BillActivity> lockClaimFile(BillActivity batch) {
        List<BillActivity> file = new ArrayList<>();
        file.add(batch);
        for (Integer id : batches.findSameExportClaimFileIds(batch)) {
            BillActivity other = lock(id);
            if (other != null && isSentOrUnsent(other)) {
                file.add(other);
            }
        }
        return file;
    }

    private static boolean isSentOrUnsent(BillActivity batch) {
        return Billactivity.SENT.equals(batch.getStatus()) || Billactivity.NOTSENT.equals(batch.getStatus());
    }

    private static BillActivity firstSent(List<BillActivity> file) {
        for (BillActivity batch : file) {
            if (Billactivity.SENT.equals(batch.getStatus())) {
                return batch;
            }
        }
        return null;
    }

    private static void markSent(List<BillActivity> file, Date sentDate) {
        for (BillActivity batch : file) {
            if (Billactivity.NOTSENT.equals(batch.getStatus())) {
                batch.setStatus(Billactivity.SENT);
                batch.setSentDate(sentDate);
            }
        }
    }

    /** Whether an unsettled upload is over: marked ended, or started at least {@link #ENDED_AFTER} before {@code now}. */
    static boolean ended(TeleplanUnconfirmedSendDao.Row row, Instant now) {
        return row.endedAt() != null || !row.at().plus(ENDED_AFTER).isAfter(now);
    }

    private static List<Integer> batchIds(List<BillActivity> file) {
        List<Integer> ids = new ArrayList<>(file.size());
        for (BillActivity batch : file) {
            ids.add(batch.getId());
        }
        return ids;
    }

    private static List<Integer> ids(Collection<TeleplanUnconfirmedSendDao.Row> rows) {
        List<Integer> ids = new ArrayList<>(rows.size() + 1);
        for (TeleplanUnconfirmedSendDao.Row row : rows) {
            ids.add(row.id());
        }
        return ids;
    }

    /**
     * The batches with an upload not yet settled, for the submission page's warnings: the newest upload of each.
     * An upload still on its way is listed too, not {@linkplain UnconfirmedSend#ended ended}; its outcome is not known
     * yet either.
     *
     * @return by batch id; empty when there are none
     */
    public Map<Integer, UnconfirmedSend> unconfirmedSends() {
        Instant now = Instant.now();
        Map<Integer, UnconfirmedSend> latest = new HashMap<>();
        // Oldest first, so the newest record of each batch is the one kept.
        for (TeleplanUnconfirmedSendDao.Row row : records.findAll()) {
            latest.put(row.batchId(), new UnconfirmedSend(row.attempt(), row.at(), ended(row, now)));
        }
        return Map.copyOf(latest);
    }
}
