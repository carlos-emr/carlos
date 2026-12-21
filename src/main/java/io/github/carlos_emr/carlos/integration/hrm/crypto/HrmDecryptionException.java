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
package io.github.carlos_emr.carlos.integration.hrm.crypto;

/**
 * Typed, strictly PHI-free and secret-free exception thrown when OntarioMD HRM symmetric
 * payload decryption fails closed.
 *
 * @since 2026-12-20
 */
public class HrmDecryptionException extends Exception {

    private static final long serialVersionUID = 1L;

    /** Fixed failure categories suitable for operational logging and audit tables. */
    public enum FailureReason {
        MISSING_KEY,
        INVALID_KEY_FORMAT,
        EMPTY_CIPHERTEXT,
        INVALID_BLOCK_LENGTH,
        PAYLOAD_TOO_LARGE,
        DECRYPTION_FAILED,
        INVALID_UTF8
    }

    private final FailureReason reason;

    /**
     * Constructs a decryption failure with a fixed PHI-free reason and message.
     *
     * @param reason  FailureReason fixed classification
     * @param message String fixed PHI-free diagnostic text
     */
    public HrmDecryptionException(FailureReason reason, String message) {
        super(message);
        this.reason = reason;
    }

    /**
     * Constructs a decryption failure preserving the internal cause without leaking plaintext or keys.
     *
     * @param reason  FailureReason fixed classification
     * @param message String fixed PHI-free diagnostic text
     * @param cause   Throwable underlying JCE/charset failure
     */
    public HrmDecryptionException(FailureReason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    /**
     * Returns the fixed operational failure classification.
     *
     * @return FailureReason classification
     */
    public FailureReason getReason() {
        return reason;
    }
}
