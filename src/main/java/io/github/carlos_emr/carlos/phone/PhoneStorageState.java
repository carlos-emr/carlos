/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

/**
 * Whether a conversion is on record for this database, as {@link PhoneConversionStateLoader}
 * found when the application started (spec "If the conversion did not run").
 *
 * <p>Until the loader says {@link Status#ACTIVE}, {@link StoredPhoneNumberConverter} passes every
 * value through, so no legacy value is rewritten on save without its original archived first.
 * The state is process-wide and read on every write of a contact column, so it is one volatile
 * reference to an immutable snapshot: a reader never sees a status with another status's count.
 */
public final class PhoneStorageState {

    /** What the check at start found. */
    public enum Status {
        /** No conversion run is recorded, or the check could not run. The default. */
        NO_RUN_RECORD,
        /** A run is recorded, but values not in the stored form remain: {@code carlos-ctl phone-convert}. */
        VALUES_WAITING,
        /** A run is recorded and every contact value is empty or in the stored form. */
        ACTIVE
    }

    private record Snapshot(Status status, long waitingCount) {
    }

    private static final java.util.concurrent.atomic.AtomicReference<Snapshot> current =
            new java.util.concurrent.atomic.AtomicReference<>(new Snapshot(Status.NO_RUN_RECORD, 0));

    private PhoneStorageState() {
    }

    /** @return true only when a conversion is on record and nothing was waiting at start */
    public static boolean active() {
        return current.get().status() == Status.ACTIVE;
    }

    /** @return what the check at start found; {@link Status#NO_RUN_RECORD} until it has run */
    public static Status status() {
        return current.get().status();
    }

    /** @return how many contact values the check at start found not in the stored form */
    public static long waitingCount() {
        return current.get().waitingCount();
    }

    /**
     * Records what the check at start found. Called by the loader, and by tests through
     * {@code PhoneStorageStateTestSupport}, which resets it afterwards.
     *
     * @param status the status; never null
     * @param waitingCount values not in the stored form
     */
    static void set(Status status, long waitingCount) {
        if (status == null) {
            throw new IllegalArgumentException("status");
        }
        current.set(new Snapshot(status, waitingCount));
    }
}
