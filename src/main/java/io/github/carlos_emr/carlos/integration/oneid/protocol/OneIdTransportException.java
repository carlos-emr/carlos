/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import java.util.Objects;

/**
 * Typed transport failure distinguishing pre-send rejections (for example unapproved origins,
 * private IP resolution, or busy concurrency semaphore) from ambiguous post-send socket timeouts
 * or resets where a one-time authorization code may already have been consumed by the broker.
 *
 * @since 2026-12-05
 */
public final class OneIdTransportException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Structured transport failure category.
     */
    public enum Category {
        /** URL failed trust-root origin, HTTPS scheme, userinfo/query/fragment, or public-IP checks. */
        ENDPOINT_REJECTED,
        /** Local concurrency semaphore saturated or transport already closed before opening socket. */
        BUSY_OR_CLOSED,
        /** TLS/mTLS handshake or certificate/hostname verification failed before HTTP request completed. */
        TLS_FAILURE,
        /** Socket timeout, deadline exceeded, or connection reset after request bytes may have left. */
        AMBIGUOUS_NETWORK_TIMEOUT,
        /** Response exceeded configured body byte limit or contained invalid UTF-8. */
        RESPONSE_SIZE_OR_ENCODING,
        /** Unexpected I/O failure during HTTP exchange. */
        IO_FAILURE
    }

    private final Category category;
    private final boolean requestMayHaveBeenSent;

    /**
     * Creates a transport exception without an underlying cause.
     *
     * @param category               Category structured error category
     * @param requestMayHaveBeenSent boolean true if request bytes may have reached the remote broker
     * @param message                String sanitized non-secret diagnostic message
     */
    public OneIdTransportException(Category category, boolean requestMayHaveBeenSent, String message) {
        super(message);
        this.category = Objects.requireNonNull(category, "category");
        this.requestMayHaveBeenSent = requestMayHaveBeenSent;
    }

    /**
     * Creates a transport exception wrapping an underlying cause.
     *
     * @param category               Category structured error category
     * @param requestMayHaveBeenSent boolean true if request bytes may have reached the remote broker
     * @param message                String sanitized non-secret diagnostic message
     * @param cause                  Throwable underlying failure
     */
    public OneIdTransportException(
            Category category, boolean requestMayHaveBeenSent, String message, Throwable cause) {
        super(message, cause);
        this.category = Objects.requireNonNull(category, "category");
        this.requestMayHaveBeenSent = requestMayHaveBeenSent;
    }

    /**
     * Returns the failure category.
     *
     * @return Category transport failure category
     */
    public Category getCategory() {
        return category;
    }

    /**
     * Returns whether request bytes may already have been transmitted to the remote endpoint.
     *
     * @return boolean true when callers must treat a one-time code exchange as {@code EXCHANGE_UNKNOWN}
     */
    public boolean isRequestMayHaveBeenSent() {
        return requestMayHaveBeenSent;
    }
}
