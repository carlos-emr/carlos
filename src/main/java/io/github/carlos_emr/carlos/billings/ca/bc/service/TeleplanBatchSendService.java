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

import java.util.Date;

import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanNotSentException;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanResponse;
import io.github.carlos_emr.carlos.entities.Billactivity;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.apache.logging.log4j.Logger;
import org.hibernate.Timeouts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
 * @since 2026-12-08
 */
@Service
public class TeleplanBatchSendService {

    private static final Logger log = MiscUtils.getLogger();

    /** Teleplan's result for an accepted upload ({@code TeleplanResponse#isSuccess}). */
    static final String TELEPLAN_SUCCESS = "SUCCESS";

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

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
        OUTCOME_UNKNOWN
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
     * {@link TeleplanNotSentException} only when nothing reached Teleplan.
     */
    @FunctionalInterface
    public interface BatchUpload {
        TeleplanResponse upload() throws Exception;
    }

    /**
     * Uploads batch {@code batchId} unless it is already sent, and marks it sent when Teleplan accepts it.
     *
     * <p>The row lock is taken before the status is read and released when this transaction ends. It is taken
     * without waiting: a second call for the same batch while the first holds it fails at once. A failure before
     * {@code upload} is called (the batch held by another Send, the database unavailable) is thrown, and nothing was
     * uploaded. A failure of the upload
     * itself is never thrown: it is {@link Outcome#NOT_SENT} when the upload says nothing reached Teleplan
     * ({@link TeleplanNotSentException}), and {@link Outcome#OUTCOME_UNKNOWN} otherwise, because the request may have
     * reached Teleplan. An exception thrown after this method returns {@link Outcome#SENT} comes from the commit: the upload
     * was accepted but the batch could not be marked sent, which the caller must also treat as unknown.</p>
     *
     * @param batchId the batch's {@code billactivity} id
     * @param upload sends the claim file; called at most once, and only for an unsent batch
     * @return what happened; never {@code null}
     */
    @Transactional
    public SendResult sendOnce(int batchId, BatchUpload upload) {
        // NO_WAIT: a Send queued behind one whose upload ends with an unknown outcome would find the batch unsent and
        // upload it again (for update nowait, accepted by MariaDB and MySQL 8).
        BillActivity batch = entityManager.find(BillActivity.class, batchId, LockModeType.PESSIMISTIC_WRITE,
                Timeouts.NO_WAIT);
        if (batch != null && Billactivity.SENT.equals(batch.getStatus())) {
            return SendResult.of(Outcome.ALREADY_SENT);
        }
        if (batch == null || !Billactivity.NOTSENT.equals(batch.getStatus())) {
            // Missing, or deleted (D), which the submission page no longer lists.
            return SendResult.of(Outcome.NOT_FOUND);
        }

        TeleplanResponse response;
        try {
            response = upload.upload();
        } catch (TeleplanNotSentException e) {
            log.warn("Teleplan could not be reached; nothing was sent and the batch stays unsent: {}",
                    LogSafe.exceptionTrace(e));
            return SendResult.of(Outcome.NOT_SENT);
        } catch (Exception e) {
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
        if (!TELEPLAN_SUCCESS.equals(result)) {
            return new SendResult(Outcome.REFUSED_BY_TELEPLAN, response.getMsgs());
        }

        batch.setStatus(Billactivity.SENT);
        batch.setSentDate(new Date());
        return SendResult.of(Outcome.SENT);
    }
}
