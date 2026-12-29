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
package io.github.carlos_emr.carlos.integration.olis.config;

/**
 * Fail-closed validation exception raised when an OLIS query parameter, nomenclature upload,
 * consent justification, or endpoint specification violates provincial or security constraints.
 *
 * <p>Messages MUST NEVER contain patient health information (names, HINs, DOBs, raw clinical data).</p>
 *
 * @since 2026-12-20
 */
public class OlisValidationException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /**
     * Constructs an OLIS validation exception with a PHI-free diagnostic message.
     *
     * @param message String PHI-free validation reason
     */
    public OlisValidationException(String message) {
        super(message);
    }

    /**
     * Constructs an OLIS validation exception with a PHI-free message and root cause.
     *
     * @param message String PHI-free validation reason
     * @param cause   Throwable underlying cause
     */
    public OlisValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
