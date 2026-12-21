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
package io.github.carlos_emr.carlos.integration.launch.dto;

/**
 * Unchecked fail-closed exception carrying only a fixed non-PHI refusal category for OntarioMD
 * Contextual Launch errors.
 *
 * @since 2026-12-21
 */
public class ContextualLaunchException extends RuntimeException {

    private static final long serialVersionUID = 1L;
    private final String errorCategory;

    /**
     * Constructs a contextual launch refusal with a fixed non-PHI error category.
     *
     * @param errorCategory String non-PHI error code
     * @param message       String non-PHI diagnostic text
     */
    public ContextualLaunchException(String errorCategory, String message) {
        super(message);
        this.errorCategory = errorCategory;
    }

    /**
     * Returns the fixed non-PHI error category.
     *
     * @return String error category
     */
    public String getErrorCategory() {
        return errorCategory;
    }
}
