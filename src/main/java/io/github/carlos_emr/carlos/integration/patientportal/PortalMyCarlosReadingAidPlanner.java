/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.Objects;
import java.util.Optional;
import org.apache.logging.log4j.Logger;

/**
 * Decides, at send time, whether an original travels with its reading aid (carlos-portal delivery
 * contract, "Reading aids"; the maintainer's answers 1, 2 and 3). The decision never holds the
 * original back: every outcome lets the original go, and only the aid is included, left out or
 * dropped. Persistence and the audit log are adapters, so this stays a pure, unit-testable rule.
 *
 * <ul>
 *   <li>Answer 2: an aid is sent only for an approval that names the same original hash and the
 *       same summary version as the one being sent now; anything else drops the aid.
 *   <li>Answer 3: when an approved summary exists the aid is included by default, and staff may
 *       tick it out; either choice leaves an audit row (INCLUDED only once staging accepted the aid). With no approved summary nothing is offered
 *       and nothing is audited.
 * </ul>
 *
 * <p>An approval store or audit log that fails never stops the original: a failed approval lookup
 * offers nothing, a failed approval check drops the aid, and a failed audit write is logged (by
 * exception class only) without changing the plan.
 */
final class PortalMyCarlosReadingAidPlanner {
    private static final Logger LOGGER = MiscUtils.getLogger();

    /** The stored clinician approval a send may use. Implemented over ReadingAidApprovalStore. */
    interface Approvals {
        /** The newest approval for this document whose original hash equals {@code originalSha256}, if any. */
        Optional<Offer> current(int demographicNo, int documentNo, String originalSha256);

        /**
         * Throws {@link NoLongerMatches} unless {@code approvalId} exists and names exactly this
         * patient, document, original hash and summary version. Any other exception means the store
         * could not answer, not that the approval changed.
         */
        void requireMatching(String approvalId, int demographicNo, int documentNo, String originalSha256, String summaryVersion);
    }

    /**
     * The approval does not cover what is being sent now. Its own type, so that an infrastructure
     * {@link IllegalStateException} from the store (this package uses several) is audited as the store
     * being unavailable, not as a changed approval.
     */
    static final class NoLongerMatches extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        NoLongerMatches() {
            super("reading-aid approval no longer matches");
        }
    }

    /** One audit row per send that had an offer. Carries ids only: no reviewer, model or document text. */
    interface Audit {
        void readingAid(int demographicNo, int documentNo, String approvalId, Action action);
    }

    enum Action { INCLUDED, LEFT_OUT, NOT_INCLUDED_APPROVAL_CHANGED, NOT_INCLUDED_APPROVAL_UNAVAILABLE, NOT_INCLUDED_STAGING_REFUSED }

    /** What the send form shows: an approval and the summary version it covers. */
    record Offer(String approvalId, String summaryVersion) {
        Offer {
            if (approvalId == null || approvalId.isBlank() || summaryVersion == null || summaryVersion.isBlank()) {
                throw new IllegalArgumentException("approval and summary version are required");
            }
        }
        @Override public String toString() { return "ReadingAidOffer[REDACTED]"; }
    }

    enum Outcome { NO_APPROVED_SUMMARY, INCLUDE, LEFT_OUT, APPROVAL_NO_LONGER_MATCHES, APPROVAL_UNAVAILABLE }

    record Plan(Outcome outcome, String approvalId) {
        boolean includesAid() { return outcome == Outcome.INCLUDE; }
    }

    private final Approvals approvals;
    private final Audit audit;

    PortalMyCarlosReadingAidPlanner(Approvals approvals, Audit audit) {
        this.approvals = Objects.requireNonNull(approvals);
        this.audit = Objects.requireNonNull(audit);
    }

    /**
     * For the send form: the offer to show with its tick on by default, or empty when there is none,
     * including when the approval store cannot answer (the form then offers no aid and the original
     * can still be sent).
     */
    Optional<Offer> offer(int demographicNo, int documentNo, String originalSha256) {
        try {
            return approvals.current(demographicNo, documentNo, originalSha256);
        } catch (RuntimeException unavailable) {
            // Log the exception class only: its message or cause may name the patient or the document.
            LOGGER.warn("myCarlos reading-aid approval lookup failed; no aid is offered; exceptionClass={}",
                    unavailable.getClass().getName());
            return Optional.empty();
        }
    }

    /**
     * @param shown the offer the form displayed, or null when it displayed none
     * @param leaveOut true when staff ticked the aid out; the default (false) includes it
     * @param originalSha256 the hash of the original being sent now, not of the one shown earlier
     */
    Plan plan(int demographicNo, int documentNo, String originalSha256, Offer shown, boolean leaveOut) {
        if (shown == null) return new Plan(Outcome.NO_APPROVED_SUMMARY, null);
        if (leaveOut) {
            writeAudit(demographicNo, documentNo, shown.approvalId(), Action.LEFT_OUT);
            return new Plan(Outcome.LEFT_OUT, null);
        }
        try {
            approvals.requireMatching(shown.approvalId(), demographicNo, documentNo, originalSha256, shown.summaryVersion());
        } catch (NoLongerMatches noLongerMatches) {
            // The document or its summary changed after the form was shown. The original still goes.
            writeAudit(demographicNo, documentNo, shown.approvalId(), Action.NOT_INCLUDED_APPROVAL_CHANGED);
            return new Plan(Outcome.APPROVAL_NO_LONGER_MATCHES, null);
        } catch (RuntimeException unavailable) {
            // The approval store could not answer (a database failure, say): no aid, and the original still goes.
            // Log the exception class only: its message or cause may name the patient or the document.
            LOGGER.warn("myCarlos reading-aid approval check failed; the aid is not included; exceptionClass={}",
                    unavailable.getClass().getName());
            writeAudit(demographicNo, documentNo, shown.approvalId(), Action.NOT_INCLUDED_APPROVAL_UNAVAILABLE);
            return new Plan(Outcome.APPROVAL_UNAVAILABLE, null);
        }
        // INCLUDED is audited by included(), once staging has accepted the aid.
        return new Plan(Outcome.INCLUDE, shown.approvalId());
    }

    /**
     * Call after staging: the audit row says the aid was included only if it was staged. A failed
     * audit write is logged and does not throw, since the original (and the aid, if staged) are
     * already staged by then.
     */
    void included(int demographicNo, int documentNo, Plan plan, boolean staged) {
        if (!plan.includesAid()) throw new IllegalArgumentException("plan does not include an aid");
        writeAudit(demographicNo, documentNo, plan.approvalId(),
                staged ? Action.INCLUDED : Action.NOT_INCLUDED_STAGING_REFUSED);
    }

    /** Writes the audit row; a failed write never reaches the send. */
    private void writeAudit(int demographicNo, int documentNo, String approvalId, Action action) {
        try {
            audit.readingAid(demographicNo, documentNo, approvalId, action);
        } catch (RuntimeException failed) {
            // Log the exception class and the action only: the message or cause may carry the patient or document.
            LOGGER.warn("myCarlos reading-aid audit write failed; the send goes on; action={} exceptionClass={}",
                    action, failed.getClass().getName());
        }
    }
}
