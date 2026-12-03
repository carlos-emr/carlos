/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import java.time.Duration;
import java.time.Instant;

/**
 * Limits how often a patient can replace a lost device with an emailed code (re-enrolment, issue #6475
 * item 7.4).
 *
 * <p>A patient with no device left that can receive may ask for a new one and get the same emailed code a
 * first device gets (see {@link PortalMyCarlosApprovalPolicy}). That makes the patient's chart email the only
 * proof, where the first device had no earlier device to take over. This keeps the harm of a stolen mailbox
 * to one device a month: once a device was replaced by code in the last {@link #WINDOW}, the next request is
 * left for staff, as for an email that cannot be sent. Staff approval is unaffected. The count is read from the
 * accepted-device rows, so it needs no column of its own.
 */
final class PortalMyCarlosReenrolmentLimit {
    /** Code re-enrolments, over {@link #WINDOW}, after which the next one is left for staff. */
    static final int MAX_CODE_REENROLMENTS = 1;
    /** How far back a code re-enrolment counts. */
    static final Duration WINDOW = Duration.ofDays(30);
    /** Why a request goes to staff, as the job's log line says it (no patient or address). */
    static final String REASON = "device already replaced by code lately";
    /** The audit action (under the device approval job's prefix) for a request left for staff by this limit. */
    static final String AUDIT_LIMITED = "code.limited_reenrol";
    /** The audit action for a device accepted by code on a patient's existing binding. */
    static final String AUDIT_REENROLLED = "code.reenrolled";
    /** The audit action for a device a staff member accepted in person on a patient's existing binding. */
    static final String AUDIT_STAFF_REENROLLED = "staff.reenrolled";

    private PortalMyCarlosReenrolmentLimit() {}

    /** Whether this many code re-enrolments in the window closes the emailed route for the patient. */
    static boolean reached(long reenrolments) {
        return reenrolments >= MAX_CODE_REENROLMENTS;
    }

    /** The start of the window that ends at {@code now}. */
    static Instant windowStart(Instant now) {
        return now.minus(WINDOW);
    }
}
