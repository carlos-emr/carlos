/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

/**
 * Sets {@link PhoneStorageState} for a test. The state is process-wide, so every test that sets
 * it calls {@link #reset()} in {@code @AfterEach}, and its class holds the {@link #LOCK} resource
 * lock so a parallel JUnit run cannot interleave two such tests.
 */
public final class PhoneStorageStateTestSupport {

    /** The {@code @ResourceLock} name of the process-wide state. */
    public static final String LOCK = "io.github.carlos_emr.carlos.phone.PhoneStorageState";

    private PhoneStorageStateTestSupport() {
    }

    /** A conversion on record and nothing waiting: the converter stores readable numbers. */
    public static void activate() {
        PhoneStorageState.set(PhoneStorageState.Status.ACTIVE, 0);
    }

    /**
     * @param status the status to set
     * @param waitingCount the count of values not in the stored form
     */
    public static void set(PhoneStorageState.Status status, long waitingCount) {
        PhoneStorageState.set(status, waitingCount);
    }

    /** Back to the default: no conversion on record, so the converter passes every value through. */
    public static void reset() {
        PhoneStorageState.set(PhoneStorageState.Status.NO_RUN_RECORD, 0);
    }
}
