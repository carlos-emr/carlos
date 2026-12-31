/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.service;

/** A tickler was not changed, for a reason that the user can be told. */
public class TicklerEditRefusedException extends RuntimeException {

    /** Why the tickler was not changed. */
    public enum Reason {
        /** There is no such tickler, or its record is incomplete. */
        UNUSABLE,
        /** Somebody else has changed the tickler since the form was shown. */
        CHANGED_BY_OTHERS,
        /** An attachment does not belong to the patient, or the user may not use it. */
        ATTACHMENTS
    }

    private static final long serialVersionUID = 1L;

    private final Reason reason;

    TicklerEditRefusedException(Reason reason) {
        super("The tickler was not changed: " + reason);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
