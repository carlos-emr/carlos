/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.olis.crypto;

/**
 * Exception raised when OLIS credential vault validation, encryption, decryption, or keystore
 * parsing fails. Messages are strictly free of secret material and PHI.
 *
 * @since 2026-12-20
 */
public class OlisCredentialVaultException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Constructs a vault exception with a secret-free diagnostic message.
     *
     * @param message String non-secret error message
     */
    public OlisCredentialVaultException(String message) {
        super(message);
    }

    /**
     * Constructs a vault exception with a non-secret message and root cause.
     *
     * @param message String non-secret error message
     * @param cause   Throwable underlying cause
     */
    public OlisCredentialVaultException(String message, Throwable cause) {
        super(message, cause);
    }
}
