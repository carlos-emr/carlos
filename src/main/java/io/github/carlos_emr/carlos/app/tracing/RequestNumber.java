/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.tracing;

import java.util.UUID;

import org.apache.logging.log4j.CloseableThreadContext;
import org.apache.logging.log4j.ThreadContext;

/**
 * The number of the request that a thread is working for.
 *
 * <p>{@code log4j2.xml} puts it into every line, so nobody has to log it. An error page shows it to the user,
 * and the answers for programs carry it as {@code X-Correlation-ID}. All of these take it from
 * {@link #current()} instead of making up a reference of their own.</p>
 *
 * <p>The number is a random UUID that CARLOS makes. One that a client sends is never used: it could be the
 * number of somebody else's request, or text that was made to be read in the log.</p>
 *
 * @since 2026-12-31
 */
public final class RequestNumber {

    /** The name in the log context, which {@code log4j2.xml} uses as well. */
    public static final String KEY = "requestNumber";

    private RequestNumber() {
    }

    /**
     * @return the number of the request; outside a request, for example in a job that runs at night, a new one
     *         with every call, which still ties a message to its line in the log
     */
    public static String current() {
        String number = ThreadContext.get(KEY);
        return number == null ? newNumber() : number;
    }

    /**
     * Makes a task that another thread will run belong to the request that starts it. The two common executors
     * and the audit log do this already; it is for an executor of one's own.
     */
    public static Runnable carry(Runnable task) {
        String number = ThreadContext.get(KEY);
        if (number == null) {
            return task;
        }
        return () -> {
            try (var _ = CloseableThreadContext.put(KEY, number)) {
                task.run();
            }
        };
    }

    /** Replaces a number that an earlier request may have left in the thread. */
    static void begin() {
        ThreadContext.put(KEY, newNumber());
    }

    static void end() {
        ThreadContext.remove(KEY);
    }

    private static String newNumber() {
        return UUID.randomUUID().toString();
    }
}
