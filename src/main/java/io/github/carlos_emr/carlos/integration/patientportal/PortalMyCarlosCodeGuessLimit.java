/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Jdbc;
import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.function.Function;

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
 * A second, clinic-wide cap ({@link #DEFAULT_MAX_WRONG_CODES_PER_CLINIC} unless {@value #CLINIC_CAP_PROPERTY}
 * sets it, see {@link #clinicCap}) counts the same wrong codes over all of the clinic's patients: past it, no
 * code is accepted for anyone and every new first-device request goes to staff, so a source that tries many
 * patients is bounded too, not only one that tries one patient. While it holds, staff see a notice on the
 * patient's Portal page ({@code PortalMyCarlosStaffApprovalService.State#clinicCodesPaused}).
 * Staff approval is unaffected. The count is read from the code table (each request's
 * {@code wrong_attempts}), so it needs no column, table or index of its own.
 */
final class PortalMyCarlosCodeGuessLimit {
    /** Wrong codes, over {@link #WINDOW}, after which a patient's codes stop being accepted. */
    static final int MAX_WRONG_CODES = 10;
    /**
     * The default clinic-wide cap: wrong codes, over {@link #WINDOW}, after which no code is accepted for any
     * patient of the clinic and every new first-device request goes to staff. The per-patient limit alone does
     * not bound a source that tries many patients; this does. A clinic's patients mistype a code now and then,
     * so 100 is far above what ordinary use reaches in a day, and low enough to keep the chance of a guessed
     * code small for the clinic (about 1 in 10,000 a day). A clinic enrolling many patients at once can raise
     * it with {@value #CLINIC_CAP_PROPERTY}, within {@link #MIN_CLINIC_CAP} to {@link #MAX_CLINIC_CAP}.
     */
    static final int DEFAULT_MAX_WRONG_CODES_PER_CLINIC = 100;
    /** The CARLOS property that sets the clinic-wide cap; unset or blank is {@link #DEFAULT_MAX_WRONG_CODES_PER_CLINIC}. */
    static final String CLINIC_CAP_PROPERTY = "mycarlos.approval.clinic_wrong_code_cap";
    /**
     * The lowest cap accepted: twice the per-patient limit, so that one patient's typing is unlikely to close the
     * emailed route for the whole clinic (codes typed on requests still open past the patient's limit count too).
     */
    static final int MIN_CLINIC_CAP = 2 * MAX_WRONG_CODES;
    /**
     * The highest cap accepted. At 500 wrong codes a day the chance that some code is guessed is about 1 in
     * 2,000 a day for the clinic (six secret digits); higher would make the cap no longer a real bound.
     */
    static final int MAX_CLINIC_CAP = 500;
    /** How far back wrong codes count, measured from when each request was issued. */
    static final Duration WINDOW = Duration.ofHours(24);

    // The plain clinic_id compare lets MariaDB use an index that leads with clinic_id (the column is utf8mb4_bin, so
    // it is already exact); BINARY on the column alone would rule every index out and scan the whole table, which
    // never shrinks. The BINARY recheck keeps the match exact even if the column's collation ever changes. An index
    // on (clinic_id, issued_at) makes the window a range read (a migration patch for Ben, not in this commit).
    private static final String PATIENT_SUM = """
            SELECT COALESCE(SUM(k.wrong_attempts),0) FROM mycarlos_device_approval_code k
            JOIN mycarlos_device_approval_challenge h ON h.challenge_id=k.challenge_id
            WHERE k.clinic_id=? AND BINARY k.clinic_id=BINARY ? AND h.demographic_no=? AND k.issued_at>?""";
    private static final String CLINIC_SUM = """
            SELECT COALESCE(SUM(wrong_attempts),0) FROM mycarlos_device_approval_code
            WHERE clinic_id=? AND BINARY clinic_id=BINARY ? AND issued_at>?""";
    /** Why a first device goes to staff, as the job's log line says it (no patient or address). */
    static final String REASON = "too many wrong codes lately";
    /** The same for the clinic-wide cap. */
    static final String CLINIC_REASON = "too many wrong codes lately (clinic)";
    /** The audit action (under the device approval job's prefix) for a right code that a limit turned away. */
    static final String AUDIT_RIGHT_BUT_LIMITED = "code.right_but_limited";

    /** What a submitted code is taken as once the limits are applied. */
    enum Verdict {
        /** Accepted: the code is right and no limit is reached. */
        RIGHT,
        /** Counted as a wrong code: it does not match, whether or not a limit is reached. */
        WRONG,
        /** The code matched but a limit is reached, so it is counted as wrong and audited as turned away. */
        RIGHT_BUT_LIMITED
    }

    /**
     * What to make of a submitted code: {@code closed} is whether the patient's or the clinic's limit is
     * reached, {@code matches} whether the code is the one that was emailed.
     */
    static Verdict verdict(boolean closed, boolean matches) {
        if (!matches) return Verdict.WRONG;
        return closed ? Verdict.RIGHT_BUT_LIMITED : Verdict.RIGHT;
    }

    private final EntityManagerFactory factory;

    PortalMyCarlosCodeGuessLimit(EntityManagerFactory factory) {
        this.factory = Objects.requireNonNull(factory);
    }

    /** Whether this many wrong codes in the window closes the patient's codes. */
    static boolean reached(long wrongCodes) {
        return wrongCodes >= MAX_WRONG_CODES;
    }

    /**
     * Whether this many wrong codes in the window, over all the clinic's patients, closes the clinic's codes
     * under the cap {@code cap} (see {@link #clinicCap}).
     */
    static boolean clinicReached(long wrongCodes, int cap) {
        return wrongCodes >= cap;
    }

    /** The clinic-wide cap from the CARLOS properties. See {@link #clinicCap(Function)}. */
    static int clinicCapFromCarlosProperties() {
        return clinicCap(PatientPortalSettings::rawProperty);
    }

    /**
     * The clinic-wide cap set by {@value #CLINIC_CAP_PROPERTY}: unset or blank is the default, 100.
     *
     * @throws PatientPortalConfigurationException when the setting is not a whole number from
     *         {@link #MIN_CLINIC_CAP} to {@link #MAX_CLINIC_CAP}. The code job then issues and accepts no code
     *         (every request is left for staff), as for an unknown {@link PortalMyCarlosApprovalPolicy}; a typo
     *         never silently removes the bound.
     */
    static int clinicCap(Function<String, String> lookup) {
        String raw = lookup.apply(CLINIC_CAP_PROPERTY);
        if (raw == null || raw.isBlank()) return DEFAULT_MAX_WRONG_CODES_PER_CLINIC;
        String trimmed = raw.trim();
        // Digits only (no sign, no spaces, at most four): anything else is a mistake, not a number to round.
        if (trimmed.matches("[0-9]{1,4}")) {
            int value = Integer.parseInt(trimmed);
            if (value >= MIN_CLINIC_CAP && value <= MAX_CLINIC_CAP) return value;
        }
        throw new PatientPortalConfigurationException(CLINIC_CAP_PROPERTY + " must be a whole number from "
                + MIN_CLINIC_CAP + " to " + MAX_CLINIC_CAP);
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
            try (var q = c.prepareStatement(PATIENT_SUM)) {
                q.setString(1, clinicId);
                q.setString(2, clinicId);
                q.setInt(3, patient);
                Jdbc.timestamp(q, 4, since);
                try (var rows = q.executeQuery()) {
                    return rows.next() ? rows.getLong(1) : 0L;
                }
            }
        });
    }

    /**
     * Wrong codes on all of the clinic's code requests issued after {@code since}: the same sum with no
     * patient filter (so no join either). Read-only, in the caller's approval transaction like
     * {@link #wrongCodesSince}.
     */
    long wrongCodesInClinicSince(String clinicId, Instant since) {
        Objects.requireNonNull(clinicId);
        Objects.requireNonNull(since);
        return Jdbc.owned(factory, c -> {
            try (var q = c.prepareStatement(CLINIC_SUM)) {
                q.setString(1, clinicId);
                q.setString(2, clinicId);
                Jdbc.timestamp(q, 3, since);
                try (var rows = q.executeQuery()) {
                    return rows.next() ? rows.getLong(1) : 0L;
                }
            }
        });
    }
}
