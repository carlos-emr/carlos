/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendJobClient.Closed;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendJobClient.ClosedPage;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Records the upload requests that closed at the portal without a send (issue #282 slice 2a): the patient
 * declined one, or its time ran out. Each becomes {@code declined} or {@code expired} on the clinic's own row, so
 * staff see why nothing came and may ask again.
 *
 * <p>The portal numbers these per clinic ({@code seq}); the clinic keeps the last number it recorded
 * ({@link PortalUploadRequestDao#closedThrough}) and asks for the ones after it. The portal call is made outside
 * any transaction; the page is then applied and the cursor moved in one transaction, the cursor first, so a run
 * that lost a race to another changes nothing, and a page is never half recorded.
 *
 * <p>Only an open request is closed. One the clinic withdrew, or one a send already answered, keeps its state:
 * those are the clinic's own record. A close whose time does not fit the request (an expiry at another time than
 * the request's own, a decline after it) still ends the request as expired, at its own deadline, once that
 * deadline has passed on CARLOS's clock; before then it is counted and left open. A reference the clinic does not
 * hold is counted and left. The cursor moves past both, as the portal will not list them again. Counts are by
 * outcome only: no reference, patient or time is logged.
 *
 * @since 2026-12-16
 */
final class PortalUploadRequestClosingService {
    /** The route file's largest page. */
    static final int PAGE = PortalMyCarlosSendJobClient.CLOSED_LIMIT_MAX;
    /** Pages one run reads at most; the rest wait for the next run. */
    static final int PAGES_PER_RUN = 10;

    enum Outcome {
        /** An open request recorded as declined by the patient. */
        DECLINED,
        /** An open request recorded as expired. */
        EXPIRED,
        /** The request was no longer open (withdrawn, answered or already closed): left as it is. */
        ALREADY_CLOSED,
        /** The close's time does not fit the request, whose own deadline has not passed: left open. */
        MISMATCHED,
        /** No request of this clinic has the reference. */
        UNKNOWN
    }

    private final String clinicId;
    private final PortalMyCarlosSendJobClient client;
    private final PortalUploadRequestDao requests;
    private final PortalMyCarlosSendCollectionService.Transactions transactions;
    private final BooleanSupplier enabled;
    /** CARLOS's clock, in epoch seconds, as the request rows store their times. */
    private final LongSupplier now;

    PortalUploadRequestClosingService(String clinicId, PortalMyCarlosSendJobClient client,
            PortalUploadRequestDao requests, PortalMyCarlosSendCollectionService.Transactions transactions,
            BooleanSupplier enabled, LongSupplier now) {
        this.clinicId = Objects.requireNonNull(clinicId);
        this.client = Objects.requireNonNull(client);
        this.requests = Objects.requireNonNull(requests);
        this.transactions = Objects.requireNonNull(transactions);
        this.enabled = Objects.requireNonNull(enabled);
        this.now = Objects.requireNonNull(now);
    }

    /**
     * One run: reads pages until one is short, at most {@link #PAGES_PER_RUN}.
     *
     * @return how many listed requests had each outcome; empty when the feature is off or nothing closed
     * @throws IOException when the portal could not be reached
     * @throws PortalMyCarlosSendJobClient.JobRefused when the portal refuses the job
     * @throws PortalMyCarlosSendJobClient.ContractBroken when the portal answers off its route file
     */
    Map<Outcome, Integer> runOnce() throws IOException {
        Map<Outcome, Integer> counts = new EnumMap<>(Outcome.class);
        if (!enabled.getAsBoolean()) {
            return counts;
        }
        for (int read = 0; read < PAGES_PER_RUN; read++) {
            long after = transactions.inTransaction(() -> requests.closedThrough(clinicId));
            ClosedPage page = client.closed(after, PAGE);
            if (page.requests().isEmpty()) {
                break;
            }
            // Built inside the work: the owner may run it again after a rollback conflict.
            Optional<Map<Outcome, Integer>> applied = transactions.inTransaction(() -> apply(after, page));
            if (applied.isEmpty()) {
                break;
            }
            applied.get().forEach((outcome, count) -> counts.merge(outcome, count, Integer::sum));
            if (page.requests().size() < PAGE) {
                break;
            }
        }
        return counts;
    }

    private Optional<Map<Outcome, Integer>> apply(long after, ClosedPage page) {
        if (!requests.advanceClosedThrough(clinicId, after, page.after())) {
            return Optional.empty();
        }
        Map<Outcome, Integer> counts = new EnumMap<>(Outcome.class);
        for (Closed closed : page.requests()) {
            counts.merge(close(closed), 1, Integer::sum);
        }
        return Optional.of(counts);
    }

    private Outcome close(Closed closed) {
        Optional<PortalUploadRequestDao.Row> found = requests.findByRefForUpdate(clinicId, closed.requestRef());
        if (found.isEmpty()) {
            return Outcome.UNKNOWN;
        }
        PortalUploadRequestDao.Row row = found.get();
        if (!PortalUploadRequestDao.OPEN.equals(row.state())) {
            return Outcome.ALREADY_CLOSED;
        }
        boolean expired = PortalUploadRequestDao.EXPIRED.equals(closed.state());
        // The portal sends an expiry at the request's own time, and a decline only while it is open. A decline
        // has no lower bound: the portal cannot hold a request before CARLOS made it, so a decline "before"
        // createdAt is only the two clocks disagreeing, and it is recorded at createdAt.
        boolean fits = expired ? closed.closedAt() == row.expiresAt() : closed.closedAt() <= row.expiresAt();
        String state;
        long at;
        if (fits) {
            state = expired ? PortalUploadRequestDao.EXPIRED : PortalUploadRequestDao.DECLINED;
            at = expired ? closed.closedAt() : Math.max(closed.closedAt(), row.createdAt());
        } else if (row.expiresAt() <= now.getAsLong()) {
            // The report does not fit, but the request's own deadline has passed in CARLOS too, and the portal
            // has closed it, so the patient can no longer answer it: it ends as expired, at its own deadline,
            // rather than staying open for staff to wait on.
            state = PortalUploadRequestDao.EXPIRED;
            at = row.expiresAt();
        } else {
            return Outcome.MISMATCHED;
        }
        if (!requests.closeOpen(row, state, at)) {
            // Not reachable with the row locked above; kept so a change in locking cannot double-close.
            return Outcome.ALREADY_CLOSED;
        }
        return PortalUploadRequestDao.EXPIRED.equals(state) ? Outcome.EXPIRED : Outcome.DECLINED;
    }
}
