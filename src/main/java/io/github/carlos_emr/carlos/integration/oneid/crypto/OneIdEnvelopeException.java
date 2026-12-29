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
package io.github.carlos_emr.carlos.integration.oneid.crypto;

import java.util.Objects;

/**
 * Unchecked fail-closed exception raised when sealing, opening, or loading keys for a
 * {@code {ONEID1}} authenticated encryption envelope fails.
 *
 * <p>Exception messages never contain plaintext, ciphertext, or raw key material.</p>
 *
 * @since 2026-12-05
 */
public final class OneIdEnvelopeException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Structured failure category for deterministic handling and audit classification.
     */
    public enum Reason {
        /** Envelope input is null, blank, truncated, invalid Base64, or uses an unknown version/algorithm. */
        MALFORMED,
        /** Input lacks the {@code {ONEID1}} marker (for example plaintext or legacy {@code {ENC}}). */
        LEGACY_OR_UNMARKED,
        /** Required key identifier is missing from the keyring or keyring configuration is unavailable. */
        KEY_UNAVAILABLE,
        /** AES-256-GCM authentication tag verification failed (tampering or wrong context/key). */
        AUTHENTICATION_FAILED,
        /** Decrypted inner context header did not match the caller-supplied {@link OneIdCryptoContext}. */
        CONTEXT_MISMATCH,
        /** Underlying JCE encryption or key-derivation operation failed. */
        ENCRYPTION_FAILED
    }

    private final Reason reason;

    /**
     * Creates an exception with a structured reason and sanitized message.
     *
     * @param reason  Reason structured failure category
     * @param message String non-sensitive diagnostic description
     */
    public OneIdEnvelopeException(Reason reason, String message) {
        super(message);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    /**
     * Creates an exception with a structured reason, sanitized message, and underlying cause.
     *
     * @param reason  Reason structured failure category
     * @param message String non-sensitive diagnostic description
     * @param cause   Throwable underlying cryptographic or I/O failure
     */
    public OneIdEnvelopeException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    /**
     * Returns the structured failure category.
     *
     * @return Reason failure category
     */
    public Reason getReason() {
        return reason;
    }
}
