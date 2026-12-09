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

    /**
     * Off unless {@code true}: a re-enrolment by emailed code then needs staff too, as under {@code code_and_staff},
     * whatever {@link PortalMyCarlosApprovalPolicy#PROPERTY} says. The chart email alone is weaker proof for a patient
     * who already had a device than for a first one, so a clinic turns this on only once it chose to accept that.
     * First devices are unaffected.
     */
    static final String ALLOW_CODE_ONLY_PROPERTY = "mycarlos.reenrolment.allow_code_only";

    private PortalMyCarlosReenrolmentLimit() {}

    /** Whether {@link #ALLOW_CODE_ONLY_PROPERTY} is {@code true}; anything else, unset included, is off. */
    static boolean codeOnlyAllowed(java.util.function.Function<String, String> lookup) {
        String raw = lookup.apply(ALLOW_CODE_ONLY_PROPERTY);
        return raw != null && "true".equals(raw.trim());
    }

    static boolean codeOnlyAllowed() {
        return codeOnlyAllowed(PatientPortalSettings::rawProperty);
    }

    /**
     * The policy a new emailed code is stored under: the clinic's, except that a re-enrolment (a code challenge on
     * the patient's existing binding) under {@code code} becomes {@code code_and_staff} unless code-only is allowed.
     */
    static PortalMyCarlosApprovalPolicy codePolicy(PortalMyCarlosApprovalPolicy clinic, boolean reenrolment,
            boolean codeOnlyAllowed) {
        if (clinic == PortalMyCarlosApprovalPolicy.CODE && reenrolment && !codeOnlyAllowed) {
            return PortalMyCarlosApprovalPolicy.CODE_AND_STAFF;
        }
        return clinic;
    }

    /** Whether this many code re-enrolments in the window closes the emailed route for the patient. */
    static boolean reached(long reenrolments) {
        return reenrolments >= MAX_CODE_REENROLMENTS;
    }

    /** The start of the window that ends at {@code now}. */
    static Instant windowStart(Instant now) {
        return now.minus(WINDOW);
    }
}
