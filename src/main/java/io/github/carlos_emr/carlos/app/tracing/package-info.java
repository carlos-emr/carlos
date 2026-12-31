/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/**
 * How a request can be followed: a number for each one, and the times and errors of each address.
 *
 * <p>{@link io.github.carlos_emr.carlos.app.tracing.RequestNumber} is the number. It stands in every line
 * that the request writes to the log, and a user who gets an error page sees the same one.</p>
 *
 * <p>{@link io.github.carlos_emr.carlos.app.tracing.RequestTimings} adds up how often each address was asked
 * for, how that ended and how long it took. It knows an address only as a page declares it. The address that
 * was asked for, its parameters and who asked can all lead to a patient; none of them belongs here.</p>
 */
package io.github.carlos_emr.carlos.app.tracing;
