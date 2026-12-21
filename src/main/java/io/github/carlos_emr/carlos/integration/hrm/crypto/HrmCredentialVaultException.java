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
 * Typed, secret-free exception thrown when HRM credential vault validation, encryption,
 * or decryption fails closed.
 *
 * @since 2026-12-20
 */
public class HrmCredentialVaultException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Constructs a vault exception with a fixed secret-free diagnostic message.
     *
     * @param message String fixed message
     */
    public HrmCredentialVaultException(String message) {
        super(message);
    }

    /**
     * Constructs a vault exception with a fixed secret-free diagnostic message and cause.
     *
     * @param message String fixed message
     * @param cause   Throwable underlying error
     */
    public HrmCredentialVaultException(String message, Throwable cause) {
        super(message, cause);
    }
}
