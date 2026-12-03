/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Jdbc;
import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Limits guessing of the emailed device code across requests (clinic code v1, carlos-emr/mycarlos#141).
 *
 * <p>A code's secret part is six digits and one request allows five wrong tries, so a limit on one request
 * alone is five chances in a million per request, and a patient could be asked for new requests without end
 * (the portal's own limits are the only other brake, and they do not bind a portal that is itself
 * hostile). This counts the wrong codes on all of a patient's code requests over a rolling day. Once the
 * count reaches {@link #MAX_WRONG_CODES}:
 * <ul>
 * <li>the patient's next first-device request is left for staff, as for an email that cannot be sent;</li>
 * <li>a code submitted for a request still open is not accepted, even a right one, and counts as wrong.</li>
 * </ul>
 * Staff approval is unaffected. The count is read from the code table (each request's
 * {@code wrong_attempts}), so it needs no column, table or index of its own.
 */
final class PortalMyCarlosCodeGuessLimit {
    /** Wrong codes, over {@link #WINDOW}, after which a patient's codes stop being accepted. */
    static final int MAX_WRONG_CODES = 10;
    /** How far back wrong codes count, measured from when each request was issued. */
    static final Duration WINDOW = Duration.ofHours(24);
    /** Why a first device goes to staff, as the job's log line says it (no patient or address). */
    static final String REASON = "too many wrong codes lately";

    private final EntityManagerFactory factory;

    PortalMyCarlosCodeGuessLimit(EntityManagerFactory factory) {
        this.factory = Objects.requireNonNull(factory);
    }

    /** Whether this many wrong codes in the window closes the patient's codes. */
    static boolean reached(long wrongCodes) {
        return wrongCodes >= MAX_WRONG_CODES;
    }

    /** The start of the window that ends at {@code now}. */
    static Instant windowStart(Instant now) {
        return now.minus(WINDOW);
    }

    /**
     * Wrong codes on this patient's code requests issued after {@code since}, summed over them.
     * Read-only. A request lives 10 minutes, so counting from issue time is the rolling window to within that.
     * Call it inside the caller's approval transaction when the answer decides a state change.
     */
    long wrongCodesSince(String clinicId, int patient, Instant since) {
        Objects.requireNonNull(clinicId);
        Objects.requireNonNull(since);
        return Jdbc.owned(factory, c -> {
            try (var q = c.prepareStatement("SELECT COALESCE(SUM(k.wrong_attempts),0) FROM mycarlos_device_approval_code k"
                    + " JOIN mycarlos_device_approval_challenge h ON h.challenge_id=k.challenge_id"
                    + " WHERE BINARY k.clinic_id=BINARY ? AND h.demographic_no=? AND k.issued_at>?")) {
                q.setString(1, clinicId);
                q.setInt(2, patient);
                Jdbc.timestamp(q, 3, since);
                try (var rows = q.executeQuery()) {
                    return rows.next() ? rows.getLong(1) : 0L;
                }
            }
        });
    }
}
